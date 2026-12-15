package com.yujian.ai.magictouch.runtime

/** Metadata shared across the API 24-safe process boundary and the API 28 MediaPipe runtime. */
object MagicTouchModelSpec {
    const val MODEL_ASSET_PATH = "models/magic_touch_v2_int8.task"
    const val MODEL_VERSION = "MAGIC_TOUCH_V2_INT8_INTERACTIVE_SEGMENTER"
    const val MODEL_SHA256 = "38431bc66b883404e8397f74c3579404315b9b52b04a46c6346fe906a7309b03"
    const val MODEL_BYTES = 30_525_312L
    const val MINIMUM_API = 28
    const val ENGINE_CLASS_NAME = "com.yujian.ai.magictouch.runtime.MagicTouchSegmentationEngine"
}
