package com.yujian.ai.ui.screens

/** CameraX callbacks, disposal and the deadline are all dispatched on the main thread. */
internal class CaptureRequest(val id: String) {
    private enum class State { WAITING, FINISHED, RETIRED }
    private var state = State.WAITING
    val retired get() = state == State.RETIRED

    fun complete(): Boolean {
        if (state != State.WAITING) return false
        state = State.FINISHED
        return true
    }

    fun retire(): Boolean {
        if (state != State.WAITING) return false
        state = State.RETIRED
        return true
    }

    companion object {
        // Only covers the still-image callback. Decoding and recognition have separate owners.
        const val CALLBACK_TIMEOUT_MS = 15_000L
    }
}
