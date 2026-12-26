package com.yujian.ai.ui.fishguide

import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.async
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.util.concurrent.atomic.AtomicInteger

class FishGuideR2MathAndImageTest {

    @Test
    fun ringWindowHandlesZeroThroughTwentyWithoutTruncation() {
        assertTrue(buildRingWindow(0f, 0).isEmpty())
        assertEquals(listOf(0), buildRingWindow(0f, 1).map { it.speciesIndex })
        assertEquals(listOf(0, 1), buildRingWindow(0f, 2).map { it.speciesIndex })
        assertEquals((0 until 8).toList(), buildRingWindow(0f, 8).map { it.speciesIndex })
        assertEquals((0 until 15).toList(), buildRingWindow(0f, 15).map { it.speciesIndex })

        val win20At0 = buildRingWindow(0f, 20)
        assertEquals(15, win20At0.size)
        assertEquals(
            listOf(13, 14, 15, 16, 17, 18, 19, 0, 1, 2, 3, 4, 5, 6, 7),
            win20At0.map { it.speciesIndex },
        )
        assertEquals(0, win20At0.first { it.isFocused }.speciesIndex)

        // Exact check against kit qa/expected.json cases for N=20
        val win20At96 = buildRingWindow(96f, 20)
        assertEquals(16, win20At96.first { it.isFocused }.speciesIndex)
        assertEquals(
            listOf(9, 10, 11, 12, 13, 14, 15, 16, 17, 18, 19, 0, 1, 2, 3),
            win20At96.map { it.speciesIndex },
        )

        val win20AtNeg456 = buildRingWindow(-456f, 20)
        assertEquals(19, win20AtNeg456.first { it.isFocused }.speciesIndex)
        assertEquals(
            listOf(12, 13, 14, 15, 16, 17, 18, 19, 0, 1, 2, 3, 4, 5, 6),
            win20AtNeg456.map { it.speciesIndex },
        )
    }

    @Test
    fun snapGoalMatchesExpectedOracleAndRespectsFreshnessAndCancel() {
        assertEquals(0f, computeRingSnapGoalDeg(11f, 0f, 110L, 20), 0.001f)
        assertEquals(360f, computeRingSnapGoalDeg(359f, 0f, 0L, 20), 0.001f)
        assertEquals(-144f, computeRingSnapGoalDeg(-86f, -0.42f, 22L, 20), 0.001f)
        assertEquals(360f, computeRingSnapGoalDeg(290f, 0.73f, 88L, 20), 0.001f)
        // Stale move (>100ms) drops velocity projection
        assertEquals(720f, computeRingSnapGoalDeg(720f, 0.9f, 101L, 20), 0.001f)
        // Canceled gesture drops velocity projection
        assertEquals(-96f, computeRingSnapGoalDeg(-86f, -0.42f, 22L, 20, canceled = true), 0.001f)
        // Half-up rounding (never banker's rounding)
        assertEquals(1, roundHalfUp(0.5f))
        assertEquals(3, roundHalfUp(2.5f))
    }

    @Test
    fun unfoldTimingAndReduceMotionMatchFrozenCurve() {
        assertEquals(1528, ringUnfoldTotalMs(15))
        val slot0Start = evaluateRingUnfold(0, 0f, 0f, true, false)
        assertEquals(0f, slot0Start.alpha, 0.001f)
        assertEquals(0.29f, slot0Start.scale, 0.001f)

        val slot14End = evaluateRingUnfold(14, 14 * 24f, 1528f, false, false)
        assertEquals(1f, slot14End.alpha, 0.001f)
        assertEquals(127f, slot14End.radiusRef, 0.01f)
        assertEquals(1f, slot14End.scale, 0.001f)

        val reduced = evaluateRingUnfold(5, 120f, 0f, true, true)
        assertEquals(1f, reduced.alpha, 0.001f)
        assertEquals(FishGuideR2Tokens.RING_FOCUS_SCALE, reduced.scale, 0.001f)

        val (focusScale0, focusAlpha0) = evaluateFocusCenterReveal(770f, false)
        assertEquals(0.6f, focusScale0, 0.001f)
        assertEquals(0f, focusAlpha0, 0.001f)
        val (focusScaleEnd, focusAlphaEnd) = evaluateFocusCenterReveal(1190f, false)
        assertEquals(1f, focusScaleEnd, 0.001f)
        assertEquals(1f, focusAlphaEnd, 0.001f)
    }

    @Test
    fun hitTestUsesInverseRotationAndTopMostZOrder() {
        val back = RingCardPlacement(
            speciesIndex = 1,
            logicalStep = 1,
            centerX = 100f,
            centerY = 100f,
            width = 80f,
            height = 100f,
            rotationDeg = 0f,
            scale = 1f,
            alpha = 1f,
            cornerRadius = 12f,
            zIndex = 5f,
            isFocused = false,
        )
        val front = back.copy(speciesIndex = 0, logicalStep = 0, zIndex = 20f, isFocused = true, centerX = 110f)
        val hit = hitTestRingCard(105f, 100f, listOf(back, front))
        assertNotNull(hit)
        assertEquals(0, hit!!.speciesIndex)

        // Rotated card corner miss
        val rotOnly = listOf(back.copy(rotationDeg = 45f))
        assertNull(hitTestRingCard(100f + 40f, 100f + 40f, rotOnly))
    }

    @Test
    fun detailFiveCardContinuousMathMatchesOracle() {
        assertEquals(listOf(3, 4, 0, 1, 2), detailFanOrder(0f))
        assertEquals(listOf(4, 0, 1, 2, 3), detailFanOrder(1f))
        assertEquals(listOf(2, 3, 4, 0, 1), detailFanOrder(-1f))
        assertEquals(0, detailActiveIndex(0.49f))
        assertEquals(1, detailActiveIndex(0.50f))
        assertEquals(0, detailActiveIndex(4.51f))
        assertEquals(0, detailActiveIndex(5f))
        assertEquals(4, detailActiveIndex(-0.6f))

        // Release threshold 0.14
        assertEquals(0f, detailReleaseTarget(0f, 0.10f), 0.001f)
        assertEquals(1f, detailReleaseTarget(0f, 0.20f), 0.001f)
        assertEquals(-1f, detailReleaseTarget(0f, -0.20f), 0.001f)
        assertEquals(2f, detailReleaseTarget(0f, 1.80f), 0.001f)

        // Shortest arc tap across 0 <-> 4 seam
        assertEquals(-1f, detailShortestTapTarget(0, 4), 0.001f)
        assertEquals(5f, detailShortestTapTarget(4, 0), 0.001f)
        assertEquals(2f, detailShortestTapTarget(0, 2), 0.001f)
    }

    @Test
    fun responsiveLayoutsKeepBoundsAndTouchTargetsAcrossWidths() {
        listOf(
            320f to 640f,
            360f to 780f,
            390f to 866f,
            412f to 915f,
            430f to 932f,
            844f to 390f, // landscape
        ).forEach { (w, h) ->
            val ring = resolveFishGuideRingLayout(w, h, fontScale = 1f)
            assertTrue("ring fits width $w: diameter=${ring.ringDiameterDp}", ring.ringDiameterDp <= w)
            assertTrue("ring CTA >= 48dp", ring.ctaHeightDp >= 48f)

            val detail = resolveFishGuideDetailLayout(w, h, fontScale = 1f)
            assertTrue("detail thumb >= 48dp", detail.thumbWidthDp >= 48f)
            assertTrue("detail CTA >= 48dp", detail.ctaHeightDp >= 48f)
        }
        val largeFont = resolveFishGuideRingLayout(360f, 780f, fontScale = 1.4f)
        assertTrue(largeFont.needsVerticalScroll)
    }

    @Test
    fun imageKeyPolicyBucketsDownsamplesAndIsolatesVersionsAndAuth() {
        assertEquals(64, FishGuideImageKeyPolicy.quantizeTargetPx(50))
        assertEquals(256, FishGuideImageKeyPolicy.quantizeTargetPx(231))
        assertEquals(2048, FishGuideImageKeyPolicy.quantizeTargetPx(4096))

        assertEquals(8, FishGuideImageKeyPolicy.computeInSampleSize(1600, 1600, 200, 200))
        assertEquals(1, FishGuideImageKeyPolicy.computeInSampleSize(300, 400, 300, 400))

        val k1 = FishGuideImageKeyPolicy.buildDiskKey("https://cdn.example/a.webp#frag", "v1", "user-a")
        val k2 = FishGuideImageKeyPolicy.buildDiskKey("https://cdn.example/a.webp", "v2", "user-a")
        val k3 = FishGuideImageKeyPolicy.buildDiskKey("https://cdn.example/a.webp", "v1", "user-b")
        val kSame = FishGuideImageKeyPolicy.buildDiskKey("https://cdn.example/a.webp", "v1", "user-a")
        assertEquals(k1, kSame)
        assertNotEquals(k1, k2)
        assertNotEquals(k1, k3)

        val mThumb = FishGuideImageKeyPolicy.buildMemoryKey("https://cdn.example/a.webp", "v1", "ring_thumb", 256, 320, null)
        val mPoster = FishGuideImageKeyPolicy.buildMemoryKey("https://cdn.example/a.webp", "v1", "detail_poster", 960, 1088, null)
        assertNotEquals(mThumb, mPoster)

        assertEquals(0L, FishGuideImageKeyPolicy.parseMaxAgeSeconds("no-store"))
        assertEquals(3600L, FishGuideImageKeyPolicy.parseMaxAgeSeconds("public, max-age=3600"))
        assertNull(FishGuideImageKeyPolicy.parseMaxAgeSeconds(null))
    }

    @Test
    fun singleFlightDeduplicatesAndSurvivesSingleWaiterCancel() = runBlocking {
        val registry = FishGuideSingleFlight<String, String>(this)
        val executions = AtomicInteger(0)
        val dedups = AtomicInteger(0)

        val j1 = async {
            registry.getOrStart("k1", onDedupHit = { dedups.incrementAndGet() }) {
                executions.incrementAndGet()
                delay(80)
                "ok"
            }
        }
        val j2 = async {
            delay(10)
            registry.getOrStart("k1", onDedupHit = { dedups.incrementAndGet() }) {
                executions.incrementAndGet()
                "should-not-run"
            }
        }
        val j3 = launch {
            delay(15)
            try {
                registry.getOrStart("k1", onDedupHit = { dedups.incrementAndGet() }) {
                    executions.incrementAndGet()
                    "should-not-run"
                }
            } catch (_: CancellationException) {
            }
        }
        delay(25)
        j3.cancel()
        assertEquals("ok", j1.await())
        assertEquals("ok", j2.await())
        assertEquals(1, executions.get())
        assertTrue(dedups.get() >= 1)
        assertEquals(0, registry.activeCount)
        assertFalse(j1.isCancelled)
    }
}
