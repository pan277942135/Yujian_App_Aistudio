package com.example.waterworld.host

import java.io.File
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class WaterWorldGlyphRuntimePathsTest {
    @Test
    fun runtimeCacheExistsIndependentlyWhenAttemptEvidenceDirectoryIsMissing() {
        val paths = WaterWorldGlyphRuntimePaths.forAttempt(
            appCacheDirectory = File("/cache"),
            sessionId = "session-1",
            attemptId = "attempt-2",
            diagnosticAttemptDirectory = null,
        )
        assertEquals(File("/cache/waterworld_runtime/session-1/attempt-2"), paths.runtimeAttemptDirectory)
        assertNull(paths.diagnosticAttemptDirectory)
        assertFalse(paths.diagnosticsAvailable)
        // File.path uses the platform separator ('\\' on Windows); normalize before asserting
        // the logical "/" suffix so this JVM test is OS-independent (Linux CI already passed).
        val normalizedTransitionPath = paths.runtimeTransitionDirectory("transition-1")
            .path.replace(File.separatorChar, '/')
        assertTrue(normalizedTransitionPath.endsWith("transition/glyph_runtime/transition-1"))
    }

    @Test
    fun diagnosticOutputTargetIsPinnedToTheAttemptAtCreation() {
        val paths = WaterWorldGlyphRuntimePaths.forAttempt(
            appCacheDirectory = File("/cache"),
            sessionId = "session-1",
            attemptId = "attempt-2",
            diagnosticAttemptDirectory = File("/evidence/session-1/attempt-2"),
        )
        assertEquals(
            File("/evidence/session-1/attempt-2/transition/glyph_runtime/transition-1"),
            paths.diagnosticTransitionDirectory("transition-1"),
        )
        assertTrue(paths.diagnosticsAvailable)
    }
}
