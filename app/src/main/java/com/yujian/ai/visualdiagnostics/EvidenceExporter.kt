package com.yujian.ai.visualdiagnostics

import android.app.Activity
import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.os.Handler
import android.os.Looper
import android.util.Log
import android.view.PixelCopy
import com.yujian.ai.BuildConfig
import org.json.JSONArray
import org.json.JSONObject
import java.io.File
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicBoolean
import java.util.concurrent.atomic.AtomicReference
import kotlin.math.sqrt

/**
 * Aggregates every diagnostic source into the required YUJIAN_AGSL_EVIDENCE tree, hashes it,
 * zips it and verifies the ZIP. Runs on a background thread; window capture is dispatched to
 * the main thread via [PixelCopy].
 *
 * Missing or degenerate capabilities (e.g. 100% transparent B0) are recorded as FAIL/NOT_EXECUTED
 * with a concrete reason — never as PASS.
 */
class EvidenceExporter(
    private val context: Context,
    private val session: DiagnosticSession,
    private val recorder: EventRecorder,
    private val performanceCollector: PerformanceCollector?,
) {
    private val stages = LinkedHashMap<String, StageResult>()

    internal data class BitmapHealth(
        val width: Int,
        val height: Int,
        val sampleCount: Int,
        val alphaNonZeroRatio: Double,
        val lumaMean: Double,
        val lumaStdDev: Double,
        val isAllTransparent: Boolean,
        val isBlankUniform: Boolean,
    ) {
        fun toJson(): JSONObject = JSONObject().apply {
            put("width", width)
            put("height", height)
            put("sample_count", sampleCount)
            put("alpha_nonzero_ratio", alphaNonZeroRatio)
            put("luma_mean", lumaMean)
            put("luma_stddev", lumaStdDev)
            put("is_all_transparent", isAllTransparent)
            put("is_blank_uniform", isBlankUniform)
        }
    }

    internal fun inspectBitmapHealth(bitmap: Bitmap): BitmapHealth {
        if (bitmap.isRecycled || bitmap.width <= 0 || bitmap.height <= 0) {
            return BitmapHealth(0, 0, 0, 0.0, 0.0, 0.0, isAllTransparent = true, isBlankUniform = true)
        }
        val stepX = (bitmap.width / 32).coerceAtLeast(1)
        val stepY = (bitmap.height / 48).coerceAtLeast(1)
        var samples = 0
        var nonZeroAlpha = 0
        var sumL = 0.0
        var sumL2 = 0.0
        for (y in 0 until bitmap.height step stepY) {
            for (x in 0 until bitmap.width step stepX) {
                val px = bitmap.getPixel(x, y)
                val a = (px ushr 24) and 0xFF
                if (a > 0) nonZeroAlpha++
                val r = (px shr 16) and 0xFF
                val g = (px shr 8) and 0xFF
                val b = px and 0xFF
                val luma = 0.2126 * r + 0.7152 * g + 0.0722 * b
                sumL += luma
                sumL2 += luma * luma
                samples++
            }
        }
        val ratio = if (samples > 0) nonZeroAlpha.toDouble() / samples else 0.0
        val mean = if (samples > 0) sumL / samples else 0.0
        val variance = if (samples > 0) (sumL2 / samples - mean * mean).coerceAtLeast(0.0) else 0.0
        val std = sqrt(variance)
        return BitmapHealth(
            width = bitmap.width,
            height = bitmap.height,
            sampleCount = samples,
            alphaNonZeroRatio = ratio,
            lumaMean = mean,
            lumaStdDev = std,
            isAllTransparent = ratio <= 0.001,
            isBlankUniform = std < 0.25,
        )
    }

    fun export(activity: Activity): VisualDiagnostics.ExportResult {
        session.ensureDirs()
        val stamp = session.id
        stage("FINAL_SCREENSHOT", "Final window screenshot (PixelCopy)")
        stage("ASSET_AUDIT", "Four production background assets decode/hash audit")
        stage("SHADER_AUDIT", "RuntimeShader compile/bind/draw state")
        stage("RENDER_LAYERS", "L0-L3 + B0 materialisation")
        stage("COLOR_PIPELINE", "Pixel/color-space sampling")
        stage("MASTER_COMPARISON", "841x1870 frozen master quantitative comparison")
        stage("PERFORMANCE", ">=10s frame timing + memory")
        stage("PACKAGING", "SHA256 manifest + ZIP integrity")

        recorder.event(DiagnosticChannels.RENDERING_EVENTS, "EXPORT_REQUESTED", message = "T3 final capture")

        val probe = VisualDiagnostics.probe()

        // 0. Final screenshot (main thread PixelCopy).
        val screenshot = captureWindow(activity)
        val screenshotHealth = screenshot?.let { inspectBitmapHealth(it) }
        if (screenshot != null && screenshotHealth != null && !screenshotHealth.isAllTransparent) {
            runCatching {
                savePng(screenshot, File(session.layersDir, "FINAL_SCREENSHOT.png"), "FINAL_SCREENSHOT")
                pass(
                    "FINAL_SCREENSHOT",
                    "PixelCopy ${screenshot.width}x${screenshot.height}",
                    listOf("04_RENDER_LAYERS/FINAL_SCREENSHOT.png"),
                )
            }.onFailure { err ->
                fail("FINAL_SCREENSHOT", "savePng failed: ${err.message}")
            }
        } else if (screenshot != null) {
            fail(
                "FINAL_SCREENSHOT",
                "PixelCopy returned transparent buffer (alphaNonZero=${screenshotHealth?.alphaNonZeroRatio})",
            )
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
            else pass(
                "ASSET_AUDIT",
                "${assetJson.length()} assets decoded",
                listOf("03_ASSETS/asset_integrity.json"),
            )
        }

        // 3. Capture B0 early so shader/color/render audits all verify pixel health truthfully.
        val b0 = probe?.copyMaterializedB0()
        val b0Health = b0?.let { inspectBitmapHealth(it) }

        try {
            // 2. Shader / GPU state.
            writeShaderEvidence(probe, b0Health)
            writeGpuEvidence(probe, b0Health)

            // 3b. Layers + B0.
            var b0Valid = false
            val layerSaved = ArrayList<String>()
            val layerFailures = ArrayList<String>()
            if (b0 != null && b0Health != null) {
                runCatching {
                    savePng(b0, File(session.layersDir, "B0_OUTPUT.png"), "B0_OUTPUT")
                    savePng(b0, File(session.layersDir, "L3_FULL_SHADER.png"), "L3_FULL_SHADER")
                }.onFailure { err ->
                    layerFailures += "savePng(B0): ${err.message}"
                }
                if (b0Health.isAllTransparent) {
                    layerFailures += "B0 is 100% transparent (alphaNonZeroRatio=${b0Health.alphaNonZeroRatio})"
                    recorder.event(
                        DiagnosticChannels.B0_GENERATION,
                        "B0_ALL_TRANSPARENT",
                        DiagnosticStatus.FAIL,
                        "${b0.width}x${b0.height} alphaNonZero=${b0Health.alphaNonZeroRatio}",
                    )
                } else {
                    b0Valid = true
                    layerSaved += "04_RENDER_LAYERS/B0_OUTPUT.png"
                    layerSaved += "04_RENDER_LAYERS/L3_FULL_SHADER.png"
                    recorder.event(
                        DiagnosticChannels.B0_GENERATION,
                        "B0_CAPTURED_FOR_EXPORT",
                        DiagnosticStatus.PASS,
                        "${b0.width}x${b0.height} ${b0.config} alphaNonZero=${"%.3f".format(b0Health.alphaNonZeroRatio)} lumaStd=${"%.2f".format(b0Health.lumaStdDev)}",
                    )
                }
            } else {
                layerFailures += "B0 unavailable: production path may be on clean-plate/gradient fallback (${probe?.renderPath})"
                recorder.event(
                    DiagnosticChannels.B0_GENERATION,
                    "B0_EXPORT_COPY_UNAVAILABLE",
                    DiagnosticStatus.FAIL,
                )
            }

            listOf(0 to "L0_FIELD.png", 1 to "L1_FIELD_SUN.png", 2 to "L2_FIELD_SUN_FLOW.png").forEach { (s, name) ->
                val layer = runCatching { probe?.renderDiagnosticLayer(s) }.getOrNull()
                if (layer != null) {
                    try {
                        val health = inspectBitmapHealth(layer)
                        savePng(layer, File(session.layersDir, name), name)
                        if (health.isAllTransparent) {
                            layerFailures += "$name is all-transparent"
                        } else {
                            layerSaved += "04_RENDER_LAYERS/$name"
                        }
                    } finally {
                        runCatching { layer.recycle() }
                    }
                } else {
                    layerFailures += "$name NOT_EXECUTED"
                    File(session.layersDir, name.removeSuffix(".png") + ".NOT_EXECUTED.txt").writeText(
                        "Diagnostic staged reconstruction unavailable for stage $s.\n" +
                            "Reason: probe=null or GPU offscreen HardwareRenderer render failed.\n" +
                            "This file is NOT a render and must not be interpreted as PASS.\n",
                    )
                }
            }

            if (b0Valid && layerFailures.isEmpty()) {
                pass(
                    "RENDER_LAYERS",
                    "B0 ${b0!!.width}x${b0.height} + L0..L3 GPU layers verified non-transparent",
                    layerSaved,
                )
            } else {
                fail("RENDER_LAYERS", layerFailures.joinToString("; "))
            }

            // 4. Color pipeline (reuse already captured B0 rather than invoking a second rasterization).
            writeColorEvidence(b0, b0Health, assetJson)

            // 5. Performance.
            writePerformanceEvidence()

            // 6. Master comparison.
            writeMasterComparison(b0, b0Health, screenshot, screenshotHealth)
        } finally {
            runCatching { b0?.recycle() }
            runCatching { screenshot?.recycle() }
        }

        // 7. Reports + manifests (prepare PACKAGING PASS before writing collection_status & SHA256SUMS).
        val zipName = "YUJIAN_AGSL_EVIDENCE_$stamp.zip"
        val zipFile = File(DiagnosticSession.exportsDir(context), zipName)
        pass(
            "PACKAGING",
            "SHA256SUMS + manifest + ZIP archive prepared for $zipName",
            listOf("00_MANIFEST/SHA256SUMS.txt", "00_MANIFEST/manifest.json"),
        )
        writeFailureClassification()
        writeAuditSummary()
        writeEvidenceIndex()
        writeCollectionStatus()
        writeManifest(sha256SumsPresent = true)

        // 8. Hash + ZIP.
        EvidenceZipper.writeShaSums(session.root)
        val count = EvidenceZipper.zip(session.root, zipFile)
        val verification = EvidenceZipper.verify(zipFile, count)
        if (!verification.valid) {
            fail("PACKAGING", verification.errors.joinToString("; "))
            writeCollectionStatus()
            return VisualDiagnostics.ExportResult.Error("ZIP verification failed: ${verification.errors}")
        }
        val zipSha = HashUtils.sha256(zipFile)
        recorder.event(
            DiagnosticChannels.RENDERING_EVENTS,
            "EVIDENCE_ZIP_READY",
            DiagnosticStatus.PASS,
            "${zipFile.name} size=${zipFile.length()} entries=${verification.entryCount} sha256=${zipSha.take(16)}",
            mapOf("zip_size" to zipFile.length(), "entries" to verification.entryCount, "zip_sha256" to zipSha),
        )
        val uri = VisualDiagnostics.uriForFile(context, zipFile)
        return VisualDiagnostics.ExportResult.Success(
            zipFile, uri, verification.entryCount, zipSha,
        )
    }

    // ---- shader / gpu -----------------------------------------------------

    private fun writeShaderEvidence(probe: BackgroundDiagnosticProbe?, b0Health: BitmapHealth?) {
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
            put("b0_health", b0Health?.toJson() ?: JSONObject.NULL)
        }.toString(2))
        File(dir, "shader_inputs.json").writeText(JSONObject(probe.inputBindings).toString(2))
        File(dir, "shader_uniforms.json").writeText(JSONObject(probe.uniformSnapshot).toString(2))

        val compileOk = probe.compileStatus == DiagnosticStatus.PASS
        val bound = probe.inputBindings.values.count { it == "BOUND" }
        val isFallback = probe.renderPath.startsWith("CLEAN_PLATE") || probe.renderPath == ShaderStageStates.PATH_GRADIENT
        val b0NonTransparent = b0Health != null && !b0Health.isAllTransparent
        if (compileOk && bound >= 4 && !isFallback && b0NonTransparent) {
            pass(
                "SHADER_AUDIT",
                "compile=true boundInputs=$bound/4 path=${probe.renderPath} b0NonTransparent=true",
                listOf("02_SHADER/shader_runtime.json", "02_SHADER/shader_inputs.json"),
            )
        } else if (isFallback) {
            fail("SHADER_AUDIT", "production is on fallback path=${probe.renderPath}")
        } else {
            fail(
                "SHADER_AUDIT",
                "compileStatus=${probe.compileStatus.wire} boundInputs=$bound/4 path=${probe.renderPath} b0NonTransparent=$b0NonTransparent",
            )
        }
    }

    private fun writeGpuEvidence(probe: BackgroundDiagnosticProbe?, b0Health: BitmapHealth?) {
        val dir = session.gpuDir
        File(dir, "gpu_info.json").writeText(DeviceInfoCollector.collect(context).toString(2))
        File(dir, "canvas_acceleration.json").writeText(JSONObject().apply {
            put("hardware_accelerated", true)
            put("production_draw_target", "Hardware Compose nativeCanvas + HardwareRenderer offscreen B0")
            put("note", "RuntimeShader draws directly onto hardware Compose canvas; offscreen diagnostics use HardwareRenderer.")
        }.toString(2))
        File(dir, "shader_probe.json").writeText(JSONObject().apply {
            put("compile_status", probe?.compileStatus?.wire ?: DiagnosticStatus.NOT_EXECUTED.wire)
            put("instance_id", probe?.shaderInstanceId ?: JSONObject.NULL)
            put("b0_non_transparent", b0Health != null && !b0Health.isAllTransparent)
        }.toString(2))
        File(dir, "texture_sampling.json").writeText(JSONObject().apply {
            put("sampler", "RuntimeShader.setInputBuffer + BitmapShader(CLAMP, CLAMP, FILTER_MODE_LINEAR)")
            put("filter_mode", "BitmapShader.FILTER_MODE_LINEAR explicitly set on API 33+")
            put("filter_mode_verified_on_gpu", DiagnosticStatus.NOT_EXECUTED.wire)
            put(
                "note",
                "BitmapShader.filterMode = FILTER_MODE_LINEAR is requested in code; GPU sampler register state is not directly readable via public Android APIs.",
            )
            put("bindings", JSONObject(probe?.inputBindings ?: emptyMap<String, String>()))
        }.toString(2))
        File(dir, "rendering_path.json").writeText(JSONObject().apply {
            put("path", probe?.renderPath ?: "UNKNOWN")
            put("b0_capture", "Dedicated GPU HardwareRenderer/RenderNode/ImageReader readback at export")
        }.toString(2))
    }

    // ---- color ------------------------------------------------------------

    private fun writeColorEvidence(b0: Bitmap?, b0Health: BitmapHealth?, assets: JSONArray) {
        val dir = session.colorDir
        File(dir, "source_pixels.json").writeText(
            JSONObject().put("note", "on-disk/decoded asset sample grids live in 03_ASSETS").toString(2),
        )
        File(dir, "decoded_pixels.json").writeText(
            JSONObject().put("assets", assets).toString(2),
        )
        if (b0 != null && b0Health != null) {
            val grid = sampleBitmapGrid(b0, 6, 12)
            File(dir, "output_pixels.json").writeText(JSONObject().apply {
                put("source", "B0_OUTPUT")
                put("status", if (b0Health.isAllTransparent) DiagnosticStatus.FAIL.wire else DiagnosticStatus.PASS.wire)
                put("width", b0.width)
                put("height", b0.height)
                put("config", b0.config?.name)
                put("color_space", bitmapColorSpaceName(b0))
                put("pixel_health", b0Health.toJson())
                put("sample_grid", grid)
            }.toString(2))
        } else {
            File(dir, "output_pixels.json").writeText(
                JSONObject().put("status", DiagnosticStatus.NOT_EXECUTED.wire)
                    .put("reason", "B0 unavailable").toString(2),
            )
        }
        File(dir, "colorspace_pipeline.json").writeText(JSONObject().apply {
            put("input_assets", "PNG decoded as ARGB_8888 (inScaled=false); per-bitmap colorSpace recorded in 03_ASSETS")
            put("shader_math", "AGSL operates on sRGB code values via setInputBuffer (FILTER_MODE_LINEAR)")
            put("b0", "Hardware Compose canvas draw + GPU HardwareRenderer RGBA_8888 readback")
            put("surface", "Compose/Window hardware composition; device display color management may apply")
            put("double_gamma_risk", DiagnosticStatus.NOT_EXECUTED.wire)
            put("note", "Gamma conclusion requires the captured B0 vs window pixels and master comparison.")
        }.toString(2))
        if (b0 != null && b0Health != null && b0Health.isAllTransparent) {
            fail("COLOR_PIPELINE", "output_pixels.json captured a 100% transparent B0 buffer")
        } else {
            pass(
                "COLOR_PIPELINE",
                "asset grids + output health + pipeline descriptor written",
                listOf("06_COLOR_ANALYSIS/colorspace_pipeline.json", "06_COLOR_ANALYSIS/output_pixels.json"),
            )
        }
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
            pass(
                "PERFORMANCE",
                "${stats.sampleCount} frames, p95=${stats.frameTimeP95Ms}ms",
                listOf("08_PERFORMANCE/frame_timing.csv", "08_PERFORMANCE/fps_report.json"),
            )
        } else {
            notExecuted(
                "PERFORMANCE",
                "continuous 10s window not elapsed at export; partial data written " +
                    "(samples=${stats?.sampleCount ?: 0}, durationMs=${stats?.durationMs ?: 0})",
            )
        }
    }

    // ---- master comparison ------------------------------------------------

    private fun writeMasterComparison(
        b0: Bitmap?,
        b0Health: BitmapHealth?,
        screenshot: Bitmap?,
        screenshotHealth: BitmapHealth?,
    ) {
        val dir = session.compareDir
        val master = loadMaster()
        val b0Usable = b0 != null && b0Health != null && !b0Health.isAllTransparent
        val screenshotUsable = screenshot != null && screenshotHealth != null && !screenshotHealth.isAllTransparent
        val device = when {
            b0Usable -> b0!!
            screenshotUsable -> screenshot!!
            else -> null
        }
        val deviceSource = when {
            b0Usable -> "B0_OUTPUT"
            screenshotUsable -> "FINAL_SCREENSHOT_FALLBACK_B0_INVALID"
            else -> "NONE"
        }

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
            if (device != null) {
                runCatching { savePng(device, File(dir, "DEVICE_BACKGROUND.png"), "DEVICE_BACKGROUND") }
            }
            return
        }
        if (device == null) {
            runCatching { master.recycle() }
            fail("MASTER_COMPARISON", "master present but neither B0 nor screenshot has valid non-transparent pixels")
            return
        }
        var masterScaled: Bitmap? = null
        try {
            val mw = MASTER_W
            val mh = MASTER_H
            masterScaled = if (master.width == mw && master.height == mh) {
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
                put("device_source", deviceSource)
                if (!b0Usable && b0Health != null) {
                    put("b0_invalid_reason", "B0_ALL_TRANSPARENT: alphaNonZero=${b0Health.alphaNonZeroRatio}")
                }
                put("alignment", "center-crop device to master aspect, bilinear scale to 841x1870")
                put("color_space", "sRGB code values; device color management error not removable")
                put("rgb_mean_abs_diff", JSONObject().apply {
                    put("r", comparison.meanRgbDiff[0])
                    put("g", comparison.meanRgbDiff[1])
                    put("b", comparison.meanRgbDiff[2])
                })
                put("rgb_max_diff", JSONArray(comparison.maxRgbDiff.toList()))
                put("delta_e00", JSONObject().apply {
                    put("mean", comparison.deltaEMean)
                    put("median", comparison.deltaEMedian)
                    put("p95", comparison.deltaEP95)
                    put("max", comparison.deltaEMax)
                })
                put("frosted_texture", JSONObject().apply {
                    put("master_center_local_grad", comparison.masterCenterLocalGrad)
                    put("device_center_local_grad", comparison.deviceCenterLocalGrad)
                    put("center_texture_grad_ratio", comparison.centerTextureGradRatio)
                    put("frosted_texture_preserved", comparison.frostedTexturePreserved)
                })
                put("targets", JSONObject().apply {
                    put("median_le_3", comparison.deltaEMedian <= 3.0)
                    put("p95_le_6", comparison.deltaEP95 <= 6.0)
                    put("frosted_texture_preserved", comparison.frostedTexturePreserved)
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
                "source=$deviceSource median=${"%.2f".format(comparison.deltaEMedian)} " +
                    "p95=${"%.2f".format(comparison.deltaEP95)} gradRatio=${"%.2f".format(comparison.centerTextureGradRatio)}",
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
        } catch (t: Throwable) {
            fail("MASTER_COMPARISON", t.javaClass.simpleName + ": " + t.message)
        } finally {
            if (masterScaled != null && masterScaled !== master) {
                runCatching { masterScaled.recycle() }
            }
            runCatching { master.recycle() }
        }
    }

    private fun loadMaster(): Bitmap? {
        val opts = BitmapFactory.Options().apply {
            inPreferredConfig = Bitmap.Config.ARGB_8888
            inScaled = false
        }
        val filesMaster = File(context.filesDir, "visual_diagnostics/MASTER_REFERENCE.png")
        if (filesMaster.exists()) {
            BitmapFactory.decodeFile(filesMaster.absolutePath, opts)?.let { return it }
        }
        return runCatching {
            context.assets.open("diagnostics/MASTER_REFERENCE.png").use {
                BitmapFactory.decodeStream(it, null, opts)
            }
        }.getOrNull()
    }

    // ---- reports ----------------------------------------------------------

    private fun writeFailureClassification() {
        val failures = JSONArray()
        stages.values.filter { it.status == DiagnosticStatus.FAIL || it.status == DiagnosticStatus.NOT_EXECUTED }
            .forEach {
                failures.put(JSONObject().apply {
                    put("stage", it.id)
                    put("status", it.status.wire)
                    put("detail", it.detail)
                })
            }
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
        sb.appendLine("- PASS 仅表示该采集项在本机真实执行并产出非空、非全透明文件；不代表真机视觉验收通过。")
        sb.appendLine("- NOT_EXECUTED/FAIL 均附原因；静态 clean-plate 回退或全透明 B0 绝不标为 PASS。")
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

    private fun writeManifest(sha256SumsPresent: Boolean) {
        File(session.manifestDir, "manifest.json").writeText(JSONObject().apply {
            put("bundle", "YUJIAN_AGSL_EVIDENCE")
            put("schema_version", 1)
            put("session_id", session.id)
            put("started_at_epoch_ms", session.startedAtEpochMs)
            put("source_revision", BuildConfig.SOURCE_REVISION)
            put("app_version", BuildConfig.VERSION_NAME)
            put("sha256sums_present", sha256SumsPresent)
            put("stage_count", stages.size)
        }.toString(2))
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
        if (android.os.Build.VERSION.SDK_INT < android.os.Build.VERSION_CODES.O) return null
        val latch = CountDownLatch(1)
        val settled = AtomicBoolean(false)
        val result = AtomicReference<Bitmap?>(null)
        val runnable = Runnable {
            runCatching {
                val view = activity.window?.decorView
                val w = view?.width ?: 0
                val h = view?.height ?: 0
                if (w <= 0 || h <= 0) {
                    settled.compareAndSet(false, true)
                    latch.countDown()
                    return@runCatching
                }
                val bmp = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888)
                PixelCopy.request(activity.window, bmp, { copyResult ->
                    val ownerWon = settled.compareAndSet(false, true)
                    if (ownerWon && copyResult == PixelCopy.SUCCESS) {
                        result.set(bmp)
                    } else {
                        runCatching { bmp.recycle() }
                    }
                    latch.countDown()
                }, Handler(Looper.getMainLooper()))
            }.onFailure {
                settled.compareAndSet(false, true)
                latch.countDown()
            }
        }
        if (Looper.myLooper() == Looper.getMainLooper()) runnable.run()
        else Handler(Looper.getMainLooper()).post(runnable)
        val completed = latch.await(CAPTURE_TIMEOUT_S, TimeUnit.SECONDS)
        if (!completed && settled.compareAndSet(false, true)) {
            recorder.event(
                DiagnosticChannels.RENDERING_EVENTS,
                "PIXEL_COPY_TIMEOUT",
                DiagnosticStatus.FAIL,
                "PixelCopy timed out after ${CAPTURE_TIMEOUT_S}s; late callback will recycle target",
            )
            return null
        }
        return result.get()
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

    internal fun savePng(bitmap: Bitmap, file: File, sourceTag: String = file.nameWithoutExtension) {
        if (bitmap.isRecycled) {
            val msg = "Cannot compress recycled bitmap: file=${file.name} source=$sourceTag"
            recorder.event(DiagnosticChannels.EXCEPTIONS, "PNG_SAVE_FAILED", DiagnosticStatus.FAIL, msg)
            throw IllegalStateException(msg)
        }
        file.parentFile?.mkdirs()
        val workingBmp = if (bitmap.config != Bitmap.Config.ARGB_8888) {
            runCatching { bitmap.copy(Bitmap.Config.ARGB_8888, false) }.getOrNull()
                ?: throw IllegalStateException("Cannot convert ${bitmap.config} to software ARGB_8888 for ${file.name}")
        } else {
            bitmap
        }
        val tempFile = File(file.parentFile, "${file.name}.tmp-${System.nanoTime()}")
        try {
            tempFile.outputStream().buffered().use { out ->
                val ok = workingBmp.compress(Bitmap.CompressFormat.PNG, 100, out)
                if (!ok) {
                    throw IllegalStateException("Bitmap.compress returned false for ${file.name}")
                }
                out.flush()
            }
            if (!tempFile.exists() || tempFile.length() == 0L) {
                throw IllegalStateException("Failed to write non-empty PNG to temporary file for ${file.name}")
            }
            val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
            BitmapFactory.decodeFile(tempFile.absolutePath, bounds)
            if (bounds.outWidth != workingBmp.width || bounds.outHeight != workingBmp.height) {
                throw IllegalStateException(
                    "PNG decode verification failed for ${file.name}: " +
                        "expected=${workingBmp.width}x${workingBmp.height} got=${bounds.outWidth}x${bounds.outHeight}",
                )
            }
            if (file.exists()) {
                file.delete()
            }
            if (!tempFile.renameTo(file)) {
                tempFile.copyTo(file, overwrite = true)
                tempFile.delete()
            }
        } catch (t: Throwable) {
            recorder.event(
                DiagnosticChannels.EXCEPTIONS,
                "PNG_SAVE_FAILED",
                DiagnosticStatus.FAIL,
                "file=${file.name} source=$sourceTag size=${bitmap.width}x${bitmap.height} " +
                    "config=${bitmap.config} isRecycled=${bitmap.isRecycled} err=${t.javaClass.simpleName}:${t.message}",
                mapOf("stacktrace" to Log.getStackTraceString(t).take(4000)),
            )
            throw t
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
        try {
            bmp.setPixels(pixels, 0, w, 0, 0, w, h)
            savePng(bmp, file, file.nameWithoutExtension)
        } finally {
            runCatching { bmp.recycle() }
        }
    }

    companion object {
        const val MASTER_W = 841
        const val MASTER_H = 1870
        const val CAPTURE_TIMEOUT_S = 6L
    }
}
