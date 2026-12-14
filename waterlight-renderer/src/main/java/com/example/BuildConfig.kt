package com.example

/** Compatibility constants used by the upstream Water World renderer sources. */
object BuildConfig {
    // AGP generates SOURCE_REVISION as a Java field, which Kotlin cannot treat as a
    // compile-time const initializer. Keep this as a regular read-only property.
    val BUILD_REVISION: String = com.yujian.ai.waterlight.BuildConfig.SOURCE_REVISION
    const val DEBUG: Boolean = com.yujian.ai.waterlight.BuildConfig.DEBUG
    const val ORB_GLYPH_PREWARM_TIMEOUT_MS: Long = 90_000L
}