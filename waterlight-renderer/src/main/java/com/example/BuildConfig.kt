package com.example

/** Compatibility constants used by the upstream Water World renderer sources. */
object BuildConfig {
    const val BUILD_REVISION: String = com.yujian.ai.waterlight.BuildConfig.SOURCE_REVISION
    const val DEBUG: Boolean = com.yujian.ai.waterlight.BuildConfig.DEBUG
    const val ORB_GLYPH_PREWARM_TIMEOUT_MS: Long = 90_000L
}
