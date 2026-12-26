package com.yujian.ai.ui.home

import com.yujian.ai.ui.home.R3ShutterPulse.Owner
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class R3ShutterPulseTest {
    @Test fun startsAtRestAndHasNoResidual() {
        for (camera in listOf(false, true)) {
            for (t in listOf(-999L, 0L, 540L, 999L)) {
                val pulse = R3ShutterPulse.sample(t, camera)
                assertEquals(0f, pulse.firstGain, 0f)
                assertEquals(0f, pulse.echoGain, 0f)
            }
        }
    }

    @Test fun twoOutwardFrontsWithFixedLaunchAndDecay() {
        for (camera in listOf(false, true)) {
            var prev = R3ShutterPulse.sample(0L, camera)
            for (ms in 1L..540L) {
                val p = R3ShutterPulse.sample(ms, camera)
                assertTrue(p.first >= prev.first && p.echo >= prev.echo)
                assertTrue(p.firstGain in 0f..1f && p.echoGain in 0f..0.77f)
                assertEquals(ms < 440L, p.firstGain > 0f)
                assertEquals(ms > 160L && ms < 540L, p.echoGain > 0f)
                if (ms in 161L..439L) assertTrue(p.first > p.echo)
                prev = p
            }
        }
        assertEquals(1.19f, R3ShutterPulse.sample(160L, false).echo, .00001f)
        assertEquals(1.04f, R3ShutterPulse.sample(160L, true).echo, .00001f)
    }

    @Test fun preservesFallbackPathsAndNavigationPrecedence() {
        assertEquals(Owner.NONE, R3ShutterPulse.resolve(false, true, false, false, true))
        assertEquals(Owner.NONE, R3ShutterPulse.resolve(true, true, true, false, true))
        assertEquals(Owner.NONE, R3ShutterPulse.resolve(true, true, false, false, false))
        assertEquals(Owner.NONE, R3ShutterPulse.resolve(true, false, false, false, true))
        assertEquals(Owner.NAVIGATION, R3ShutterPulse.resolve(true, true, false, true, true))
        assertEquals(Owner.CAMERA, R3ShutterPulse.resolve(true, false, true, true, true))
    }

    @Test fun everyOwnershipCombinationKeepsOnePath() {
        repeat(32) { flags ->
            val enabled = flags and 1 != 0
            val active = flags and 2 != 0
            val empty = flags and 4 != 0
            val pressed = flags and 8 != 0
            val valid = flags and 16 != 0
            val result = R3ShutterPulse.resolve(enabled, active, empty, pressed, valid)
            assertEquals(enabled && active && !empty && valid, result == Owner.NAVIGATION)
            assertEquals(enabled && !active && pressed && valid, result == Owner.CAMERA)
        }
    }

    @Test fun nonZeroLayerOriginsUseTheSameRestingDisc() {
        for ((x, y) in listOf(0f to 0f, 18f to 75f, -42.75f to 1354.25f)) {
            val g = requireNotNull(R3ShutterPulse.geometry(422f, 1629f, x, y, 80f, 2.4f))
            assertEquals(422f, g.x + x, .001f)
            assertEquals(1629f, g.y + y, .001f)
            assertEquals(96f, g.radius, .001f)
        }
        assertEquals(null, R3ShutterPulse.geometry(9f, 2f, 0f, Float.NaN, 80f, 3f))
        assertEquals(null, R3ShutterPulse.geometry(9f, 2f, 0f, 0f, 0f, 2f))
        assertEquals(null, R3ShutterPulse.geometry(Float.NaN, 2f, 0f, 0f, 80f, 3f))
    }

    @Test fun interruptedAndRepeatedSamplingNeverLaunchesANewCrest() {
        val expected = (0L..540L).map { R3ShutterPulse.sample(it, false) }
        assertEquals(1f, expected[42].firstGain, .00001f)
        assertEquals(1f, expected[187].firstGain, .00001f)
        assertEquals(.77f, expected[209].echoGain, .00001f)
        assertEquals(.77f, expected[292].echoGain, .00001f)
        for (back in listOf(80L, 210L, 400L, 540L)) {
            for (t in back downTo 0L) {
                repeat(2) { assertEquals(expected[t.toInt()], R3ShutterPulse.sample(t, false)) }
            }
        }
    }
}
