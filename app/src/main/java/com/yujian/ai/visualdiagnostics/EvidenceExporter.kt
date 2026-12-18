package com.yujian.ai.visualdiagnostics

import android.app.Activity
import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.os.Handler
import android.os.Looper
import android.view.PixelCopy
import com.yujian.ai.BuildConfig
import org.json.JSONArray
import org.json.JSONObject
import java.io.ByteArrayOutputStream
import java.io.File
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit

/**
 * Aggregates every diagnostic source into the required YUJIAN_AGSL_EVIDENCE tree, hashes it,
 * zips it and verifies the ZIP. Runs on a background thread; window capture is dispatched to
 * the main thread via [PixelCopy].
 *
 * Missing capabilities are recorded as NOT_EXECUTED/FAIL with a reason — never as PASS.
 */
class EvidenceExporter(
    private val context: Context,
    private val session: DiagnosticSession,
    private val recorder: EventRecorder,
    private val performanceCollector: PerformanceCollector?,
) {
    private val stages = LinkedHashMap<String, StageResult>()

    fun export(activity: Activity): VisualDiagnostics.ExportResult {
        session.ensureDirs()
        val stamp = session.id
        stage("FINAL_SCREENSHOT", "Final window screenshot (PixelCopy)")
        stage("ASSET_AUDIT", "Four frozen background assets decode/hash audit")
        stage("SHADER_AUDIT", "RuntimeShader compile/bind/draw state")
        stage("RENDER_LAYERS", "L0-L3 + B0 materialisation")
        stage("COLOR_PIPELINE", "Pixel/color-space sampling")
        stage("MASTER_COMPARISON", "841x1870 frozen master quantitative comparison")
        stage("PERFORMANCE", ">=10s frame timing + memory")
        stage("PACKAGING", "SHA256 manifest + ZIP integrity")

        // T3 final state events.
        recorder.event(DiagnosticChannels.RENDERING_EVENTS, "EXPORT_REQUESTED", message = "T3 final capture")

        val probe = VisualDiagnostics.probe()

        // 0. Final screenshot (main thread PixelCopy).
        val screenshot = captureWindow(activity)
        if (screenshot != null) {
            savePng(screenshot, File(session.layersDir, "FINAL_SCREENSHOT.png"))
            pass("FINAL_SCREENSHOT", "PixelCopy ${screenshot.width}x${screenshot.height}",
                listOf("04_RENDER_LAYERS/FINAL_SCREENSHOT.png"))
        } else {
            fail("FINAL_SCREENSHOT", "PixelCopy unavailable or timed out; see rendering_events.log")
        }

        // 1. Assets.
        val assetJson = if (probe != null) {
            runCatching {
                AssetProbe.probeAll(context, probe.assetSpecs, session.assetsDir, recorder)
            }.onFailure {
                fail("ASSET_AUDIT", it.message ?: it.javaClass.simpleName)
                JSONArray()
            }.getOrDefault(JSONArray())
        } else {
            notExecuted("ASSET_AUDIT", "Background probe not registered (home screen not composed?)")
            JSONArray()
        }
        if (stages["ASSET_AUDIT"]?.status == DiagnosticStatus.RUNNING) {
            var failed = false
            for (i in 0 until assetJson.length()) {
                if (assetJson.optJSONObject(i)?.optString("decode_status") == "FAIL") failed = true
            }
            if (failed) fail("ASSET_AUDIT", "one or more assets failed decode; see *_info.json")
            else pass("ASSET_AUDIT", "${assetJson.length()} assets decoded",
                listOf("03_ASSETS/asset_integrity.json"))
        }

        // 2. Shader / GPU state.
        writeShaderEvidence(probe)
        writeGpuEvidence(probe)

        // 3. Layers + B0.
        val b0 = probe?.copyMaterializedB0()
        try {
            if (b0 != null) {
                savePng(b0, File(session.layersDir, "B0_OUTPUT.png"))
                savePng(b0, File(session.layersDir, "L3_FULL_SHADER.png"))
                pass("RENDER_LAYERS", "B0 copied ${b0.width}x${b0.height}; L3 is the production B0",
                    listOf("04_RENDER_LAYERS/B0_OUTPUT.png", "04_RENDER_LAYERS/L3_FULL_SHADER.png"))
                recorder.event(
                    DiagnosticChannels.B0_GENERATION, "B0_CAPTURED_FOR_EXPORT",
                    DiagnosticStatus.PASS, "${b0.width}x${b0.height} ${b0.config}",
                )
            } else {
                fail("RENDER_LAYERS", "B0 unavailable: production path may be on clean-plate/gradient fallback")
                recorder.event(
                    DiagnosticChannels.B0_GENERATION, "B0_EXPORT_COPY_UNAVAILABLE",
                    DiagnosticStatus.FAIL,
                )
            }
            listOf(0 to "L0_FIELD.png", 1 to "L1_FIELD_SUN.png", 2 to "L2_FIELD_SUN_FLOW.png").forEach { (s, name) ->
                val layer = runCatching { probe?.renderDiagnosticLayer(s) }.getOrNull()
                if (layer != null) {
                    savePng(layer, File(session.layersDir, name))
                    val st = stages["RENDER_LAYERS"]
                    st?.evidenceFiles = st.evidenceFiles + "04_RENDER_LAYERS/$name"
                    layer.recycle()
                } else {
                    File(session.layersDir, name.removeSuffix(".png") + ".NOT_EXECUTED.txt").writeText(
                        "Diagnostic staged reconstruction unavailable for stage $s.\n" +
                            "Reason: probe=null or diagnostic shader/offscreen render failed.\n" +
                            "This file is NOT a render and must not be interpreted as PASS.\n",
                    )
                }
            }

            // 4. Color pipeline.
            writeColorEvidence(probe, assetJson)

            // 5. Performance.
            writePerformanceEvidence()

            // 6. Master comparison.
            writeMasterComparison(b0, screenshot)
        } finally {
            runCatching { b0?.recycle() }
            runCatching { screenshot?.recycle() }
        }

        // 7. Reports + manifests.
        writeFailureClassification()
        writeAuditSummary()
        writeEvidenceIndex()
        writeCollectionStatus()
        writeManifest()

        // 8. Hash + ZIP.
        val entries = EvidenceZipper.writeShaSums(session.root)
        val zipName = "YUJIAN_AGSL_EVIDENCE_$stamp.zip"
        val zipFile = File(DiagnosticSession.exportsDir(context), zipName)
        val count = EvidenceZipper.zip(session.root, zipFile)
        val verification = EvidenceZipper.verify(zipFile, count)
        if (!verification.valid) {
            fail("PACKAGING", verification.errors.joinToString("; "))
            return VisualDiagnostics.ExportResult.Error("ZIP verification failed: ${verification.errors}")
        }
        pass(
            "PACKAGING",
            "${verification.entryCount} entries, zipSha256=${HashUtils.sha256(zipFile).take(16)}",
        )
        // Re-write collection status after packaging? Keep manifest stable: packaging result goes to log.
        recorder.event(
            DiagnosticChannels.RENDERING_EVENTS, "EVIDENCE_ZIP_READY",
            DiagnosticStatus.PASS,
            "${zipFile.name} size=${zipFile.length()} entries=${verification.entryCount}",
            mapOf("zip_size" to zipFile.length(), "entries" to verification.entryCount),
        )
        val uri = VisualDiagnostics.uriForFile(context, zipFile)
        return VisualDiagnostics.ExportResult.Success(
            zipFile, uri, verification.entryCount, HashUtils.sha256(zipFile),
        )
    }

    // ---- shader / gpu -----------------------------------------------------

    private fun writeShaderEvidence(probe: BackgroundDiagnosticProbe?) {
        val dir = session.shaderDir
        if (probe == null) {
            notExecuted("SHADER_AUDIT", "probe not registered")
            File(dir, "SHADER_PROBE_NOT_EXECUTED.txt").writeText("Background probe unavailable.\n")
            return
        }
        probe.shaderSource?.let { src ->
            File(dir, "production_shader.agsl").writeText(src)
            File(dir, "shader_sha256.txt").writeText(HashUtils.sha256Text(src) + "\n")
        }
        File(dir, "shader_runtime.json").writeText(JSONObject().apply {
            put("instance_id", probe.shaderInstanceId ?: JSONObject.NULL)
            put("compile_status", probe.compileStatus.wire)
            put("source_sha256", probe.shaderSourceSha256 ?: JSONObject.NULL)
            put("stage_model", JSONArray(listOf(
                ShaderStageStates.CREATED,
                ShaderStageStates.COMPILE_PASS,
                ShaderStageStates.INPUTS_BOUND,
                ShaderStageStates.DRAW_SUBMITTED,
                ShaderStageStates.OUTPUT_CAPTURED,
                ShaderStageStates.PRESENTED,
            )))
            put("render_path", probe.renderPath)
        }.toString(2))
        File(dir, "shader_inputs.json").writeText(JSONObject(probe.inputBindings).toString(2))
        File(dir, "shader_uniforms.json").writeText(JSONObject(probe.uniformSnapshot).toString(2))

        val compileOk = probe.compileStatus == DiagnosticStatus.PASS
        val bound = probe.inputBindings.values.count { it == "BOUND" }
        if (compileOk && bound >= 4) {
            pass("SHADER_AUDIT", "compile=$compileOk boundInputs=$bound/4 path=${probe.renderPath}",
                listOf("02_SHADER/shader_runtime.json", "02_SHADER/shader_inputs.json"))
        } else if (probe.renderPath.startsWith("CLEAN_PLATE") || probe.renderPath == ShaderStageStates.PATH_GRADIENT) {
            fail("SHADER_AUDIT", "production is on fallback path=${probe.renderPath}")
        } else {
            fail("SHADER_AUDIT", "compile=$compileOk boundInputs=$bound/4")
        }
    }

    private fun writeGpuEvidence(probe: BackgroundDiagnosticProbe?) {
        val dir = session.gpuDir
        File(dir, "gpu_info.json").writeText(DeviceInfoCollector.collect(context).toString(2))
        File(dir, "canvas_acceleration.json").writeText(JSONObject().apply {
            put("hardware_accelerated", true) // Application/activity hardware acceleration; verified via window capture.
            put("note", "Android manifest enables hardware acceleration by default; PixelCopy success is the device-side proof.")
        }.toString(2))
        File(dir, "shader_probe.json").writeText(JSONObject().apply {
            put("compile_status", probe?.compileStatus?.wire ?: DiagnosticStatus.NOT_EXECUTED.wire)
            put("instance_id", probe?.shaderInstanceId ?: JSONObject.NULL)
        }.toString(2))
        File(dir, "texture_sampling.json").writeText(JSONObject().apply {
            put("sampler", "RuntimeShader.setInputBuffer + BitmapShader(CLAMP, CLAMP)")
            put("filter_mode", "production Paint default; no explicit LINEAR request in frozen background program")
            put("filter_mode_verified_on_gpu", DiagnosticStatus.NOT_EXECUTED.wire)
            put("note", "GPU sampler state cannot be read back through public Android APIs; " +
                "input-change experiments and captured output are the available evidence.")
            put("bindings", JSONObject(probe?.inputBindings ?: emptyMap<String, String>()))
        }.toString(2))
        File(dir, "rendering_path.json").writeText(JSONObject().apply {
            put("path", probe?.renderPath ?: "UNKNOWN")
            put("b0_registry", "weak-reference materialised B0 copy at export")
        }.toString(2))
    }

    // ---- color ------------------------------------------------------------

    private fun writeColorEvidence(probe: BackgroundDiagnosticProbe?, assets: JSONArray) {
        val dir = session.colorDir
        File(dir, "source_pixels.json").writeText(
            JSONObject().put("note", "on-disk/decoded asset sample grids live in 03_ASSETS").toString(2),
        )
        File(dir, "decoded_pixels.json").writeText(
            JSONObject().put("assets", assets).toString(2),
        )
        val b0 = probe?.copyMaterializedB0()
        if (b0 != null) {
            val grid = sampleBitmapGrid(b0, 6, 12)
            File(dir, "output_pixels.json").writeText(JSONObject().apply {
                put("source", "B0_OUTPUT")
                put("width", b0.width)
                put("height", b0.height)
                put("config", b0.config?.name)
                put("color_space", bitmapColorSpaceName(b0))
                put("sample_grid", grid)
            }.toString(2))
            b0.recycle()
        } else {
            File(dir, "output_pixels.json").writeText(
                JSONObject().put("status", DiagnosticStatus.NOT_EXECUTED.wire)
                    .put("reason", "B0 unavailable").toString(2),
            )
        }
        File(dir, "colorspace_pipeline.json").writeText(JSONObject().apply {
            put("input_assets", "PNG decoded as ARGB_8888; per-bitmap colorSpace recorded in 03_ASSETS")
            put("shader_math", "frozen AGSL operates on sRGB code values (see shader header comment); " +
                "no explicit linearization in production source")
            put("b0", "software Canvas(Bitmap ARGB_8888) drawRect; premultiplication handled by Skia")
            put("surface", "Compose/Window hardware composition; device display color management may apply")
            put("double_gamma_risk", DiagnosticStatus.NOT_EXECUTED.wire)
            put("note", "Gamma conclusion requires the captured B0 vs window pixels and master comparison; " +
                "this file records the static chain only.")
        }.toString(2))
        pass("COLOR_PIPELINE", "asset grids + output grid + pipeline descriptor written",
            listOf("06_COLOR_ANALYSIS/colorspace_pipeline.json"))
    }

    // ---- performance ------------------------------------------------------

    private fun writePerformanceEvidence() {
        val stats = performanceCollector?.currentStats()
        val dir = session.perfDir
        File(dir, "fps_report.json").writeText(
            (stats?.toJson() ?: JSONObject().put("status", DiagnosticStatus.NOT_EXECUTED.wire)
                .put("reason", "no frame samples")).toString(2),
        )
        File(dir, "memory_report.json").writeText(DeviceInfoCollector.collectMemorySnapshot().toString(2))
        File(dir, "runtime_performance.json").writeText(JSONObject().apply {
            put("sampling_window_target_ms", PerformanceCollector.DEFAULT_WINDOW_MS)
            put("choreographer_based", true)
            put("memory", DeviceInfoCollector.collectMemorySnapshot())
        }.toString(2))
        val enough = stats != null && stats.durationMs >= 9_500
        if (enough) {
            pass("PERFORMANCE", "${stats.sampleCount} frames, p95=${stats.frameTimeP95Ms}ms",
                listOf("08_PERFORMANCE/frame_timing.csv", "08_PERFORMANCE/fps_report.json"))
        } else {
            notExecuted(
                "PERFORMANCE",
                "continuous 10s window not elapsed at export; partial data written " +
                    "(samples=${stats?.sampleCount ?: 0}, durationMs=${stats?.durationMs ?: 0})",
            )
        }
    }

    // ---- master comparison ------------------------------------------------

    private fun writeMasterComparison(b0: Bitmap?, screenshot: Bitmap?) {
        val dir = session.compareDir
        val master = loadMaster()
        val device = b0 ?: screenshot
        if (master == null) {
            notExecuted(
                "MASTER_COMPARISON",
                "841x1870 master not bundled. Place it at " +
                    "filesDir/visual_diagnostics/MASTER_REFERENCE.png or " +
                    "assets/diagnostics/MASTER_REFERENCE.png and re-export.",
            )
            File(dir, "MASTER_MISSING.txt").writeText(
                "MASTER_REFERENCE.png unavailable in this build.\n" +
                    "Comparison NOT_EXECUTED. No reference pixels were fabricated.\n",
            )
            // Still expose the device background we do have.
            if (device != null) savePng(device, File(dir, "DEVICE_BACKGROUND.png"))
            return
        }
        if (device == null) {
            fail("MASTER_COMPARISON", "master present but no device background (B0/screenshot) captured")
            return
        }
        runCatching {
            val mw = MASTER_W
            val mh = MASTER_H
            val masterScaled = if (master.width == mw && master.height == mh) {
                master
            } else {
                Bitmap.createScaledBitmap(master, mw, mh, true)
            }
            val masterPx = IntArray(mw * mh)
            masterScaled.getPixels(masterPx, 0, mw, 0, 0, mw, mh)

            val aligned = ColorMetrics.centerCropScale(
                bitmapPixels(device), device.width, device.height, mw, mh,
            )
            val comparison = ColorMetrics.compare(masterPx, aligned, mw, mh)

            savePixels(masterPx, mw, mh, File(dir, "MASTER_REFERENCE.png"))
            savePixels(aligned, mw, mh, File(dir, "DEVICE_BACKGROUND.png"))
            savePixels(
                ColorMetrics.sideBySide(masterPx, aligned, mw, mh),
                mw * 2, mh, File(dir, "COMPARE_SIDE_BY_SIDE.png"),
            )
            savePixels(
                ColorMetrics.overlay50(masterPx, aligned),
                mw, mh, File(dir, "COMPARE_OVERLAY_50.png"),
            )
            savePixels(
                ColorMetrics.rgbDifferenceMap(masterPx, aligned),
                mw, mh, File(dir, "RGB_DIFFERENCE.png"),
            )
            savePixels(
                ColorMetrics.deltaEHeatmap(comparison.deltaEByPixel),
                mw, mh, File(dir, "LAB_DIFFERENCE.png"),
            )
            val report = JSONObject().apply {
                put("master_size", "$mw x $mh")
                put("device_source", if (b0 != null) "B0_OUTPUT" else "FINAL_SCREENSHOT")
                put("alignment", "center-crop device to master aspect, bilinear scale to 841x1870")
                put("color_space", "sRGB code values; device color management error not removable")
                put("rgb_mean_abs_diff", JSONObject().apply {
                    put("r", comparison.meanRgbDiff[0]); put("g", comparison.meanRgbDiff[1]); put("b", comparison.meanRgbDiff[2])
                })
                put("rgb_max_diff", JSONArray(comparison.maxRgbDiff.toList()))
                put("delta_e00", JSONObject().apply {
                    put("mean", comparison.deltaEMean)
                    put("median", comparison.deltaEMedian)
                    put("p95", comparison.deltaEP95)
                    put("max", comparison.deltaEMax)
                })
                put("targets", JSONObject().apply {
                    put("median_le_3", comparison.deltaEMedian <= 3.0)
                    put("p95_le_6", comparison.deltaEP95 <= 6.0)
                })
                put("regions", JSONArray(comparison.regions.map { r ->
                    JSONObject().apply {
                        put("id", r.id)
                        put("pixels", r.pixelCount)
                        put("mean_rgb_signed", JSONArray(listOf(r.meanR, r.meanG, r.meanB)))
                        put("mean_abs_rgb", r.meanAbsRgb)
                        put("delta_e_mean", r.deltaEMean)
                        put("delta_e_median", r.deltaEMedian)
                        put("delta_e_p95", r.deltaEP95)
                        put("delta_e_max", r.deltaEMax)
                    }
                }))
                put("roi_note", "sun/water/bottom_flow rectangles are heuristic normalized regions")
            }
            File(dir, "REGIONAL_COLOR_REPORT.json").writeText(report.toString(2))
            pass(
                "MASTER_COMPARISON",
                "median=${"%.2f".format(comparison.deltaEMedian)} " +
                    "p95=${"%.2f".format(comparison.deltaEP95)}",
                listOf(
                    "07_MASTER_COMPARISON/MASTER_REFERENCE.png",
                    "07_MASTER_COMPARISON/DEVICE_BACKGROUND.png",
                    "07_MASTER_COMPARISON/COMPARE_SIDE_BY_SIDE.png",
                    "07_MASTER_COMPARISON/COMPARE_OVERLAY_50.png",
                    "07_MASTER_COMPARISON/RGB_DIFFERENCE.png",
                    "07_MASTER_COMPARISON/LAB_DIFFERENCE.png",
                    "07_MASTER_COMPARISON/REGIONAL_COLOR_REPORT.json",
                ),
            )
            if (masterScaled != master) masterScaled.recycle()
            master.recycle()
        }.onFailure {
            fail("MASTER_COMPARISON", it.javaClass.simpleName + ": " + it.message)
        }
    }

    private fun loadMaster(): Bitmap? {
        val filesMaster = File(context.filesDir, "visual_diagnostics/MASTER_REFERENCE.png")
        if (filesMaster.exists()) {
            BitmapFactory.decodeFile(filesMaster.absolutePath)?.let { return it }
        }
        return runCatching {
            context.assets.open("diagnostics/MASTER_REFERENCE.png").use {
                BitmapFactory.decodeStream(it)
            }
        }.getOrNull()
    }

    // ---- reports ----------------------------------------------------------

    private fun writeFailureClassification() {
        val failures = JSONArray()
        stages.values.filter { it.status == DiagnosticStatus.FAIL || it.status == DiagnosticStatus.NOT_EXECUTED }
            .forEach { failures.put(JSONObject().apply {
                put("stage", it.id)
                put("status", it.status.wire)
                put("detail", it.detail)
            }) }
        File(session.reportDir, "failure_classification.json").writeText(
            JSONObject().put("items", failures).toString(2),
        )
    }

    private fun writeAuditSummary() {
        val sb = StringBuilder()
        sb.appendLine("# YUJIAN AGSL Evidence Audit Summary")
        sb.appendLine()
        sb.appendLine("Session: ${session.id}")
        sb.appendLine("Source revision: ${BuildConfig.SOURCE_REVISION}")
        sb.appendLine()
        sb.appendLine("| Stage | Status | Detail |")
        sb.appendLine("| --- | --- | --- |")
        stages.values.forEach {
            sb.appendLine("| ${it.title} | ${it.status.wire} | ${it.detail.orEmpty().replace("|", "/")} |")
        }
        sb.appendLine()
        sb.appendLine("状态口径：")
        sb.appendLine("- PASS 仅表示该采集项在本机真实执行并产出文件；不代表视觉验收通过。")
        sb.appendLine("- NOT_EXECUTED/FAIL 均附原因；静态 clean-plate 回退不得视为动态 Shader PASS。")
        sb.appendLine("- 视觉结论需结合 04_RENDER_LAYERS、07_MASTER_COMPARISON 与真机截图人工复核。")
        File(session.reportDir, "audit_summary.md").writeText(sb.toString())
    }

    private fun writeEvidenceIndex() {
        val files = session.root.walkTopDown().filter { it.isFile }.sortedBy { it.name }
        val arr = JSONArray()
        files.forEach {
            arr.put(JSONObject().apply {
                put("path", session.relativePath(it))
                put("size", it.length())
            })
        }
        File(session.reportDir, "evidence_index.json").writeText(
            JSONObject().put("file_count", arr.length()).put("files", arr).toString(2),
        )
    }

    private fun writeCollectionStatus() {
        val arr = JSONArray()
        stages.values.forEach { arr.put(it.toJson()) }
        val hasFail = stages.values.any { it.status == DiagnosticStatus.FAIL }
        val hasMissing = stages.values.any {
            it.status == DiagnosticStatus.NOT_EXECUTED || it.status == DiagnosticStatus.SKIPPED
        }
        val overall = when {
            hasFail -> "COMPLETED_WITH_FAILURES"
            hasMissing -> "COMPLETED_WITH_NOT_EXECUTED"
            else -> "ALL_STAGES_PASS"
        }
        File(session.manifestDir, "collection_status.json").writeText(
            JSONObject().apply {
                put("session_id", session.id)
                put("generated_at_ms", System.currentTimeMillis())
                put("overall", overall)
                put("stages", arr)
            }.toString(2),
        )
    }

    private fun writeManifest() {
        val shaLines = File(session.manifestDir, "SHA256SUMS.txt").takeIf { it.exists() }?.readText()
        File(session.manifestDir, "manifest.json").writeText(JSONObject().apply {
            put("bundle", "YUJIAN_AGSL_EVIDENCE")
            put("schema_version", 1)
            put("session_id", session.id)
            put("started_at_epoch_ms", session.startedAtEpochMs)
            put("source_revision", BuildConfig.SOURCE_REVISION)
            put("app_version", BuildConfig.VERSION_NAME)
            put("sha256sums_present", shaLines != null)
            put("stage_count", stages.size)
        }.toString(2))
        // Recommended actions are static guidance, not fabricated findings.
        File(session.reportDir, "recommended_next_actions.md").writeText(
            """
            # Recommended Next Actions

            1. 先看 `09_FINAL_REPORT/audit_summary.md` 与 `00_MANIFEST/collection_status.json`。
            2. SHADER_AUDIT 非 PASS 时，查看 `01_RUNTIME_LOGS/shader_compile.log` 与
               `clean_plate_fallback.log`，确认华为真机是否走了 clean plate / 渐变兜底。
            3. 对比 `04_RENDER_LAYERS/L0..L3` 与 `07_MASTER_COMPARISON`：
               - L3 与 FINAL_SCREENSHOT 不一致 → 合成后段（波浪/卡片/气泡）问题；
               - L0/L1 已偏色 → 基础场/阳光资产或采样问题；
               - L2 才出现差异 → 水流法线/residual 绑定或 UV 问题。
            4. 颜色结论必须在几何对齐与色彩空间说明之后；截图系统色差见
               `06_COLOR_ANALYSIS/colorspace_pipeline.json`。
            5. 性能以 `08_PERFORMANCE/frame_timing.csv` 的 P95/P99 为准，不以平均 FPS 代替。
            6. 本 ZIP 不含用户鱼获原图、Token 或身份信息；如发现敏感字段请反馈后再转发。
            """.trimIndent(),
        )
    }

    // ---- helpers ----------------------------------------------------------

    private fun stage(id: String, title: String) {
        stages[id] = StageResult(id, title, DiagnosticStatus.RUNNING, "started")
    }

    private fun pass(id: String, detail: String, files: List<String> = emptyList()) {
        stages[id]?.apply {
            status = DiagnosticStatus.PASS
            this.detail = detail
            evidenceFiles = evidenceFiles + files
            finishedAtMs = System.currentTimeMillis()
        }
    }

    private fun fail(id: String, detail: String) {
        stages[id]?.apply {
            status = DiagnosticStatus.FAIL
            this.detail = detail
            finishedAtMs = System.currentTimeMillis()
        }
        recorder.event(DiagnosticChannels.EXCEPTIONS, "STAGE_FAILED", DiagnosticStatus.FAIL, "$id: $detail")
    }

    private fun notExecuted(id: String, detail: String) {
        stages[id]?.apply {
            status = DiagnosticStatus.NOT_EXECUTED
            this.detail = detail
            finishedAtMs = System.currentTimeMillis()
        }
    }

    private fun captureWindow(activity: Activity): Bitmap? {
        // Window + Bitmap PixelCopy overload is API 26+. On API 24/25 the stage is reported
        // NOT_EXECUTED by the caller instead of crashing.
        if (android.os.Build.VERSION.SDK_INT < android.os.Build.VERSION_CODES.O) return null
        val latch = CountDownLatch(1)
        var result: Bitmap? = null
        val runnable = Runnable {
            runCatching {
                val view = activity.window?.decorView
                val w = view?.width ?: 0
                val h = view?.height ?: 0
                if (w <= 0 || h <= 0) return@runCatching
                val bmp = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888)
                PixelCopy.request(activity.window, bmp, { copyResult ->
                    if (copyResult == PixelCopy.SUCCESS) result = bmp
                    else bmp.recycle()
                    latch.countDown()
                }, Handler(Looper.getMainLooper()))
            }.onFailure { latch.countDown() }
        }
        if (Looper.myLooper() == Looper.getMainLooper()) runnable.run()
        else Handler(Looper.getMainLooper()).post(runnable)
        latch.await(CAPTURE_TIMEOUT_S, TimeUnit.SECONDS)
        return result
    }

    private fun bitmapPixels(bitmap: Bitmap): IntArray {
        val w = bitmap.width; val h = bitmap.height
        val px = IntArray(w * h)
        bitmap.getPixels(px, 0, w, 0, 0, w, h)
        return px
    }

    private fun sampleBitmapGrid(bitmap: Bitmap, cols: Int, rows: Int): JSONArray {
        val grid = JSONArray()
        for (row in 0 until rows) {
            val arr = JSONArray()
            val y = ((row + 0.5) / rows * bitmap.height).toInt().coerceIn(0, bitmap.height - 1)
            for (col in 0 until cols) {
                val x = ((col + 0.5) / cols * bitmap.width).toInt().coerceIn(0, bitmap.width - 1)
                arr.put(String.format("#%08X", bitmap.getPixel(x, y)))
            }
            grid.put(arr)
        }
        return grid
    }

    private fun savePng(bitmap: Bitmap, file: File) {
        if (bitmap.isRecycled) {
            throw IllegalStateException("Cannot compress recycled bitmap for ${file.name}")
        }
        file.parentFile?.mkdirs()
        val workingBmp = if (bitmap.config != Bitmap.Config.ARGB_8888) {
            runCatching { bitmap.copy(Bitmap.Config.ARGB_8888, false) }.getOrNull() ?: bitmap
        } else {
            bitmap
        }
        val tempFile = File(file.parentFile, "${file.name}.tmp-${System.nanoTime()}")
        try {
            ByteArrayOutputStream().use { out ->
                val ok = workingBmp.compress(Bitmap.CompressFormat.PNG, 100, out)
                if (!ok) {
                    throw IllegalStateException("Bitmap.compress returned false for ${file.name}")
                }
                tempFile.writeBytes(out.toByteArray())
            }
            if (!tempFile.exists() || tempFile.length() == 0L) {
                throw IllegalStateException("Failed to write non-empty PNG to temporary file for ${file.name}")
            }
            if (file.exists()) {
                file.delete()
            }
            if (!tempFile.renameTo(file)) {
                tempFile.copyTo(file, overwrite = true)
                tempFile.delete()
            }
        } finally {
            if (workingBmp !== bitmap) {
                runCatching { workingBmp.recycle() }
            }
            if (tempFile.exists()) {
                tempFile.delete()
            }
        }
    }

    private fun savePixels(pixels: IntArray, w: Int, h: Int, file: File) {
        val bmp = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888)
        bmp.setPixels(pixels, 0, w, 0, 0, w, h)
        savePng(bmp, file)
        bmp.recycle()
    }

    companion object {
        const val MASTER_W = 841
        const val MASTER_H = 1870
        const val CAPTURE_TIMEOUT_S = 6L
    }
}
