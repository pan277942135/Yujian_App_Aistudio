package com.yujian.ai.ui.screens

import org.junit.Assert.*
import org.junit.Test

class CaptureRequestTest {
    @Test fun timeoutOrDisposalRejectsBothLateCallbacksWithoutBlockingRetry() {
        val request = CaptureRequest("first")
        assertTrue(request.retire())
        val retry = CaptureRequest("second")
        assertFalse(request.complete())
        assertFalse(request.retire())
        assertTrue(request.retired)
        assertTrue(retry.complete())
        assertFalse(request.complete())
    }

    @Test fun onTimeCallbackOwnsTheOutputEvenIfTimerOrDuplicateArrives() {
        val request = CaptureRequest("capture")
        assertTrue(request.complete())
        assertFalse(request.retire())
        assertFalse(request.complete())
        assertFalse(request.retired)
    }
}
