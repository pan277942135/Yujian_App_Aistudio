package com.yujian.ai.visualdiagnostics

import org.json.JSONObject
import java.io.File
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import java.util.concurrent.ConcurrentHashMap

/**
 * Append-only JSONL event recorder.
 *
 * Production code should only call [event] on state transitions and first-frame milestones;
 * per-frame calls are intentionally not made by the production hooks. Every line is one JSON
 * object: {ts, elapsed_ms, session, channel, type, status, message, fields}.
 *
 * Sensitive keys and common token patterns are redacted before they hit disk. The recorder never
 * throws into production callers.
 */
class EventRecorder(
    private val logDir: File,
    private val sessionId: String,
    private val startElapsedMs: Long,
    private val nowElapsed: () -> Long = { android.os.SystemClock.elapsedRealtime() },
    private val wallClock: () -> Date = { Date() },
) {
    private val locks = ConcurrentHashMap<String, Any>()
    private val timeFormat = SimpleDateFormat("yyyy-MM-dd'T'HH:mm:ss.SSSXXX", Locale.US)

    init {
        logDir.mkdirs()
    }

    fun event(
        channel: String,
        type: String,
        status: DiagnosticStatus? = null,
        message: String? = null,
        fields: Map<String, Any?> = emptyMap(),
    ) {
        runCatching {
            val file = logFile(channel)
            val line = JSONObject().apply {
                put("ts", timeFormat.format(wallClock()))
                put("elapsed_ms", nowElapsed() - startElapsedMs)
                put("session_id", sessionId)
                put("channel", channel)
                put("type", type)
                if (status != null) put("status", status.wire)
                if (message != null) put("message", sanitize(message))
                if (fields.isNotEmpty()) {
                    put("fields", JSONObject(sanitizeMap(fields)))
                }
            }
            val lock = locks.getOrPut(channel) { Any() }
            synchronized(lock) {
                file.appendText(line.toString() + "\n", Charsets.UTF_8)
            }
        }
    }

    fun logFile(channel: String): File {
        val name = DiagnosticChannels.FILE_NAMES[channel] ?: "$channel.log"
        return File(logDir, name)
    }

    private fun sanitizeMap(map: Map<String, Any?>): Map<String, Any?> {
        val out = LinkedHashMap<String, Any?>(map.size)
        for ((key, value) in map) {
            val lowerKey = key.lowercase(Locale.ROOT)
            out[key] = when {
                SENSITIVE_KEY_PARTS.any { lowerKey.contains(it) } -> REDACTED
                value is Map<*, *> -> sanitizeMap(value.entries.associate { (k, v) ->
                    (k?.toString() ?: "?") to v
                })
                value is String -> sanitize(value)
                else -> value
            }
        }
        return out
    }

    private fun sanitize(text: String): String {
        var result = text
        TOKEN_PATTERNS.forEach { pattern ->
            result = pattern.replace(result) { match ->
                val prefix = match.groups[1]?.value ?: ""
                "$prefix$REDACTED"
            }
        }
        return result
    }

    companion object {
        const val REDACTED = "[REDACTED]"

        private val SENSITIVE_KEY_PARTS = listOf(
            "token", "authorization", "cookie", "password", "passwd", "secret",
            "apikey", "api_key", "ingest_key", "phone", "mobile", "id_card",
        )

        private val TOKEN_PATTERNS = listOf(
            Regex("(?i)(bearer\\s+)[A-Za-z0-9._\\-]+"),
            Regex("(?i)(token[=:]\\s*)[A-Za-z0-9._\\-]+"),
            Regex("(?i)(key[=:]\\s*)[A-Za-z0-9._\\-]{8,}"),
        )
    }
}
