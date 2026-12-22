package com.yujian.ai.ui.screens

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class CameraBindingSlotTest {
    @Test fun lateDisposalCannotUnbindTheReplacementPreview() {
        val camera = CameraBindingSlot()
        val transitions = mutableListOf<String>()
        val previous = camera.claim(true) { transitions += "release old" }!!
        transitions += "bind old"
        val next = camera.claim(true) { transitions += "release new" }!!
        transitions += "bind new"
        previous.close()
        assertEquals(listOf("bind old", "release old", "bind new"), transitions)
        assertFalse(previous.active)
        assertTrue(next.active)
        next.close()
        next.close()
        assertEquals(1, transitions.count { it == "release new" })
        assertFalse(next.active)
    }

    @Test fun anOutgoingEntryComposedDuringPopNeverClaimsTheCamera() {
        val camera = CameraBindingSlot()
        var releases = 0
        val current = camera.claim(true) { releases++ }!!
        assertNull(camera.claim(false) { releases++ })
        assertTrue(current.active)
        assertEquals(0, releases)
        current.close()
        assertEquals(1, releases)
    }
}
