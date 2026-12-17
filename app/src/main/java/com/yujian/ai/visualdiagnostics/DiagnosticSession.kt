package com.yujian.ai.visualdiagnostics

import android.content.Context
import android.os.SystemClock
import java.io.File
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

/**
 * One evidence collection session. All artifacts live under
 * cacheDir/diagnostics/<timestamp>/YUJIAN_AGSL_EVIDENCE so the pre-existing FileProvider
 * `cache-path path="diagnostics/"` can share the final ZIP.
 */
class DiagnosticSession internal constructor(
    val id: String,
    val root: File,
    val startedAtEpochMs: Long,
    val startElapsedMs: Long,
) {
    val manifestDir: File = File(root, "00_MANIFEST")
    val logsDir: File = File(root, "01_RUNTIME_LOGS")
    val shaderDir: File = File(root, "02_SHADER")
    val assetsDir: File = File(root, "03_ASSETS")
    val layersDir: File = File(root, "04_RENDER_LAYERS")
    val gpuDir: File = File(root, "05_GPU_DIAGNOSTICS")
    val colorDir: File = File(root, "06_COLOR_ANALYSIS")
    val compareDir: File = File(root, "07_MASTER_COMPARISON")
    val perfDir: File = File(root, "08_PERFORMANCE")
    val reportDir: File = File(root, "09_FINAL_REPORT")

    private val dirs = listOf(
        manifestDir, logsDir, shaderDir, assetsDir, layersDir, gpuDir,
        colorDir, compareDir, perfDir, reportDir,
    )

    fun ensureDirs() {
        dirs.forEach { it.mkdirs() }
    }

    fun relativePath(file: File): String = root.toURI().relativize(file.toURI()).path

    companion object {
        const val ROOT_DIR_NAME = "YUJIAN_AGSL_EVIDENCE"

        fun create(context: Context, nowEpochMs: Long = System.currentTimeMillis()): DiagnosticSession {
            val stamp = SimpleDateFormat("yyyyMMdd_HHmmss", Locale.US).format(Date(nowEpochMs))
            val base = File(context.cacheDir, "diagnostics/sessions/$stamp").apply { mkdirs() }
            val root = File(base, ROOT_DIR_NAME)
            root.mkdirs()
            return DiagnosticSession(
                id = stamp,
                root = root,
                startedAtEpochMs = nowEpochMs,
                startElapsedMs = SystemClock.elapsedRealtime(),
            ).also { it.ensureDirs() }
        }

        fun exportsDir(context: Context): File =
            File(context.cacheDir, "diagnostics/exports").apply { mkdirs() }
    }
}
