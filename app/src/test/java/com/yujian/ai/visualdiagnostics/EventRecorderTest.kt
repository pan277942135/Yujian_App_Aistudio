package com.yujian.ai.visualdiagnostics

import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.util.Date

class EventRecorderTest {

    @get:Rule
    val tmp = TemporaryFolder()

    @Test
    fun `events are JSONL with elapsed time and redact secrets`() {
        var now = 1_000L
        val recorder = EventRecorder(
            logDir = tmp.root,
            sessionId = "s1",
            startElapsedMs = 500L,
            nowElapsed = { now },
            wallClock = { Date(0) },
        )
        recorder.event(
            DiagnosticChannels.SHADER_COMPILE,
            "SHADER_CREATED",
            DiagnosticStatus.RUNNING,
            message = "token=abcdef123456 and Bearer zzz.yyy",
            fields = mapOf("ingest_key" to "secret-value", "width" to 1080),
        )
        now = 1_500L
        recorder.event(DiagnosticChannels.B0_GENERATION, "B0_GENERATED", DiagnosticStatus.PASS)

        val file = recorder.logFile(DiagnosticChannels.SHADER_COMPILE)
        val lines = file.readLines().filter { it.isNotBlank() }
        assertEquals(1, lines.size)
        val json = JSONObject(lines.single())
        assertEquals("s1", json.getString("session_id"))
        assertEquals(500L, json.getLong("elapsed_ms"))
        assertEquals("SHADER_CREATED", json.getString("type"))
        assertEquals("RUNNING", json.getString("status"))
        assertFalse(json.getString("message").contains("abcdef123456"))
        assertFalse(json.getString("message").contains("zzz.yyy"))
        assertTrue(json.getString("message").contains("[REDACTED]"))
        assertEquals(
            "[REDACTED]",
            json.getJSONObject("fields").getString("ingest_key"),
        )
        assertEquals(1080, json.getJSONObject("fields").getInt("width"))

        val b0 = recorder.logFile(DiagnosticChannels.B0_GENERATION).readText()
        assertTrue(b0.contains("B0_GENERATED"))
    }
}
