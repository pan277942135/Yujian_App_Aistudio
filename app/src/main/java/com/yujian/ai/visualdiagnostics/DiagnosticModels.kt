package com.yujian.ai.visualdiagnostics

/**
 * Per-stage evidence status. A missing or unexecuted probe must never be reported as PASS.
 */
enum class DiagnosticStatus {
    PASS,
    FAIL,
    NOT_EXECUTED,
    RUNNING,
    SKIPPED,
    ;

    val wire: String get() = name
}

/**
 * One stage / probe result for [collection_status.json] and the final report.
 */
data class StageResult(
    val id: String,
    val title: String,
    var status: DiagnosticStatus,
    var detail: String? = null,
    var evidenceFiles: List<String> = emptyList(),
    var startedAtMs: Long? = null,
    var finishedAtMs: Long? = null,
) {
    fun toJson(): org.json.JSONObject = org.json.JSONObject().apply {
        put("id", id)
        put("title", title)
        put("status", status.wire)
        put("detail", detail ?: org.json.JSONObject.NULL)
        put("evidence_files", org.json.JSONArray(evidenceFiles))
        put("started_at_ms", startedAtMs ?: org.json.JSONObject.NULL)
        put("finished_at_ms", finishedAtMs ?: org.json.JSONObject.NULL)
    }
}

/**
 * Logical log channels. File names match the required 01_RUNTIME_LOGS layout.
 */
object DiagnosticChannels {
    const val APP_STARTUP = "app_startup"
    const val SHADER_COMPILE = "shader_compile"
    const val TEXTURE_BINDING = "texture_binding"
    const val B0_GENERATION = "b0_generation"
    const val CLEAN_PLATE_FALLBACK = "clean_plate_fallback"
    const val RENDERING_EVENTS = "rendering_events"
    const val UNIFORM_UPDATES = "uniform_updates"
    const val PERFORMANCE = "performance"
    const val EXCEPTIONS = "exceptions"

    val FILE_NAMES: Map<String, String> = linkedMapOf(
        APP_STARTUP to "app_startup.log",
        SHADER_COMPILE to "shader_compile.log",
        TEXTURE_BINDING to "texture_binding.log",
        B0_GENERATION to "b0_generation.log",
        CLEAN_PLATE_FALLBACK to "clean_plate_fallback.log",
        RENDERING_EVENTS to "rendering_events.log",
        UNIFORM_UPDATES to "uniform_updates.log",
        PERFORMANCE to "performance.log",
        EXCEPTIONS to "exceptions.log",
    )
}
