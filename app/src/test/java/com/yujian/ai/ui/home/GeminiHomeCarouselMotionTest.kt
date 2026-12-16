package com.yujian.ai.ui.home

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.math.abs

/**
 * KF00 V2.0 micro-motion contract.
 *
 * These cases fail on the previous implementation: `translationY`/`alpha` used to be a binary
 * `isActive` switch, so any progress between 0 and 1 produced identical (jumping) values.
 */
class GeminiHomeCarouselMotionTest {

    private val sideScaleX = 0.82f
    private val sideScaleY = 0.66f

    private fun motion(signedDistance: Float) =
        geminiHomeCardMotion(signedDistance, sideScaleX = sideScaleX, sideScaleY = sideScaleY)

    @Test
    fun activeCardIsFullyFocusedAndUndimmed() {
        val active = motion(0f)
        assertEquals(1f, active.scaleX, 1e-4f)
        assertEquals(1f, active.scaleY, 1e-4f)
        assertEquals(0f, active.translationYFactor, 1e-4f)
        assertEquals(1f, active.cardAlpha, 1e-4f)
        assertEquals(1f, active.overlayAlpha, 1e-4f)
    }

    @Test
    fun sideCardMatchesFrozenNeighbourGeometry() {
        val side = motion(1f)
        assertEquals(sideScaleX, side.scaleX, 1e-4f)
        assertEquals(sideScaleY, side.scaleY, 1e-4f)
        assertEquals(1f, side.translationYFactor, 1e-4f)
        assertEquals(GeminiHomeSideCardMinAlpha, side.cardAlpha, 1e-4f)
        assertEquals(0f, side.overlayAlpha, 1e-4f)
    }

    @Test
    fun sideCardScalesUniformlySoThePhotoIsNeverSquashed() {
        // KF00 V2.1: the solved x/y neighbour scales differ, which squashed the photo. The
        // production path feeds one uniform value into both axes; this pins that contract.
        val uniform = 0.82f
        listOf(0f, 0.25f, 0.5f, 0.75f, 1f, 1.7f, -0.4f).forEach { distance ->
            val m = geminiHomeCardMotion(distance, sideScaleX = uniform, sideScaleY = uniform)
            assertEquals("scale must stay uniform at distance $distance", m.scaleX, m.scaleY, 1e-5f)
        }
    }

    @Test
    fun everyPropertyIsContinuousAndMonotonicAcrossTheDrag() {
        val samples = listOf(0f, 0.25f, 0.5f, 0.75f, 1f).map(::motion)
        samples.zipWithNext { nearer, farther ->
            assertTrue("scaleX must not grow as the card leaves centre", farther.scaleX < nearer.scaleX)
            assertTrue("scaleY must not grow as the card leaves centre", farther.scaleY < nearer.scaleY)
            assertTrue("drop must increase monotonically", farther.translationYFactor > nearer.translationYFactor)
            assertTrue("card alpha must fade monotonically", farther.cardAlpha < nearer.cardAlpha)
            assertTrue("overlay must fade monotonically", farther.overlayAlpha < nearer.overlayAlpha)
        }
    }

    @Test
    fun noPropertyJumpsMoreThanAQuarterStepAtHalfDrag() {
        // A binary isActive switch would produce a full-range jump between 0.49 and 0.51.
        val before = motion(0.49f)
        val after = motion(0.51f)
        assertTrue(abs(before.scaleX - after.scaleX) < 0.01f)
        assertTrue(abs(before.translationYFactor - after.translationYFactor) < 0.05f)
        assertTrue(abs(before.cardAlpha - after.cardAlpha) < 0.01f)
        assertTrue(abs(before.overlayAlpha - after.overlayAlpha) < 0.05f)
    }

    @Test
    fun bothDragDirectionsAreSymmetric() {
        listOf(0.1f, 0.3f, 0.6f, 0.9f).forEach { progress ->
            val left = motion(progress)
            val right = motion(-progress)
            assertEquals(left.scaleX, right.scaleX, 1e-5f)
            assertEquals(left.scaleY, right.scaleY, 1e-5f)
            assertEquals(left.translationYFactor, right.translationYFactor, 1e-5f)
            assertEquals(left.cardAlpha, right.cardAlpha, 1e-5f)
            assertEquals(left.overlayAlpha, right.overlayAlpha, 1e-5f)
        }
    }

    @Test
    fun cancelledDragReturnsToTheOriginalActiveCard() {
        val cancelled = motion(0f)
        assertEquals(1f, cancelled.overlayAlpha, 1e-4f)
        assertEquals(1f, cancelled.cardAlpha, 1e-4f)
        assertEquals(1f, cancelled.scaleX, 1e-4f)
        assertEquals(0f, cancelled.translationYFactor, 1e-4f)
    }

    @Test
    fun overscrollIsClampedInsteadOfExtrapolated() {
        val clampedRight = motion(1.7f)
        val clampedLeft = motion(-1.7f)
        assertEquals(1f, clampedRight.distance, 1e-4f)
        assertEquals(clampedRight.scaleX, clampedLeft.scaleX, 1e-5f)
        assertEquals(GeminiHomeSideCardMinAlpha, clampedRight.cardAlpha, 1e-4f)
    }

    @Test
    fun nonFiniteProgressCannotCorruptRendering() {
        val broken = motion(Float.NaN)
        assertEquals(1f, broken.scaleX, 1e-4f)
        assertEquals(0f, broken.translationYFactor, 1e-4f)
    }
}