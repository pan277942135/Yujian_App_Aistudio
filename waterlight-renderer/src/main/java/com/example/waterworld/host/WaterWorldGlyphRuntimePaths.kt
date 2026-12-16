package com.example.waterworld.host

import java.io.File

internal data class WaterWorldGlyphRuntimePaths(
    val runtimeAttemptDirectory: File,
    val diagnosticAttemptDirectory: File?,
) {
    val diagnosticsAvailable: Boolean get() = diagnosticAttemptDirectory != null

    fun runtimeTransitionDirectory(transitionId: String): File =
        File(runtimeAttemptDirectory, "transition/glyph_runtime/${safeSegment(transitionId)}")

    fun diagnosticTransitionDirectory(transitionId: String): File? = diagnosticAttemptDirectory?.let {
        File(it, "transition/glyph_runtime/${safeSegment(transitionId)}")
    }

    companion object {
        fun forAttempt(
            appCacheDirectory: File,
            sessionId: String,
            attemptId: String,
            diagnosticAttemptDirectory: File?,
        ): WaterWorldGlyphRuntimePaths {
            require(sessionId.isNotBlank() && attemptId.isNotBlank()) { "GLYPH_RUNTIME_IDENTITY_MISSING" }
            return WaterWorldGlyphRuntimePaths(
                runtimeAttemptDirectory = File(
                    appCacheDirectory,
                    "waterworld_runtime/${safeSegment(sessionId)}/${safeSegment(attemptId)}",
                ),
                diagnosticAttemptDirectory = diagnosticAttemptDirectory,
            )
        }

        private fun safeSegment(value: String): String = value
            .replace(Regex("[^A-Za-z0-9_.-]"), "_")
            .take(96)
            .ifBlank { "unknown" }
    }
}
