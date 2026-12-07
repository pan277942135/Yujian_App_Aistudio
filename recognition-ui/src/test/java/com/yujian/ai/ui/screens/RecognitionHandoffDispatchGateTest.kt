package com.yujian.ai.ui.screens

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class RecognitionHandoffDispatchGateTest {
    @Test
    fun dispatchIsOneShotUntilExplicitDiagnosticReplay() {
        val gate = RecognitionHandoffDispatchGate()
        assertTrue(gate.tryBegin())
        assertTrue(gate.hasAttempted())
        assertFalse(gate.tryBegin())

        gate.resetForDiagnosticReplay()
        assertFalse(gate.hasAttempted())
        assertTrue(gate.tryBegin())
        assertFalse(gate.tryBegin())
    }
}
