package com.yujian.ai.ui.screens

/** One business handoff callback per scene/result; App callbacks own later recovery. */
internal class RecognitionHandoffDispatchGate {
    private var attempted = false

    @Synchronized
    fun tryBegin(): Boolean {
        if (attempted) return false
        attempted = true
        return true
    }

    @Synchronized
    fun hasAttempted(): Boolean = attempted

    /** Manual diagnostic replay is a new presentation request within the same scene. */
    @Synchronized
    fun resetForDiagnosticReplay() {
        attempted = false
    }
}
