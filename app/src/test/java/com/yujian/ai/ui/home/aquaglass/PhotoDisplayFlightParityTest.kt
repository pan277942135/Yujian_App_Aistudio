package com.yujian.ai.ui.home.aquaglass

import androidx.compose.ui.geometry.Rect
import com.yujian.ai.ui.recognition.v3.PhotoDisplayPlanner
import com.yujian.ai.ui.recognition.v3.PhotoDisplayRequest
import com.yujian.ai.ui.recognition.v3.PhotoDisplayStage
import com.yujian.ai.ui.recognition.v3.ProtectedEnvelopeSource
import com.yujian.ai.ui.recognition.v3.ProtectedSubjectGeometry
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Verifies continuous zero-jump photo geometry between Result -> Detail -> Home -> Detail flights
 * using [PhotoEndpoint.fromPlan].
 */
class PhotoDisplayFlightParityTest {

    @Test
    fun photoEndpointFromPlan_matchesImageDrawRectAndAvoidsBlurMarginsAcrossFlights() {
        val subject = ProtectedSubjectGeometry(
            normalizedEnvelope = Rect(0.14f, 0.22f, 0.86f, 0.78f),
            source = ProtectedEnvelopeSource.REAL_MASK,
        )
        val resultPlan = PhotoDisplayPlanner.solve(
            PhotoDisplayRequest(
                photoIdentity = "catch_001",
                uprightWidthPx = 1080,
                uprightHeightPx = 1920,
                stage = PhotoDisplayStage.RESULT_A,
                availableWidthPx = 996f,
                maxAvailableHeightPx = 880f,
                minHeroHeightPx = 440f,
                protectedSubject = subject,
            ),
        )
        val detailPlan = PhotoDisplayPlanner.solve(
            PhotoDisplayRequest(
                photoIdentity = "catch_001",
                uprightWidthPx = 1080,
                uprightHeightPx = 1920,
                stage = PhotoDisplayStage.DETAIL_A,
                availableWidthPx = 996f,
                maxAvailableHeightPx = 960f,
                minHeroHeightPx = 440f,
                protectedSubject = subject,
            ),
        )

        val resultBox = Rect(42f, 180f, 42f + resultPlan.heroRect.width, 180f + resultPlan.heroRect.height)
        val detailBox = Rect(42f, 220f, 42f + detailPlan.heroRect.width, 220f + detailPlan.heroRect.height)

        val startPose = PhotoEndpoint.fromPlan(resultBox, radius = 64f, plan = resultPlan)
        val endPose = PhotoEndpoint.fromPlan(detailBox, radius = 72f, plan = detailPlan)

        // Endpoints must cover their full box horizontally & vertically with zero blur sidebars
        assertTrue(startPose.image.left <= startPose.box.left + 0.5f)
        assertTrue(startPose.image.right >= startPose.box.right - 0.5f)
        assertTrue(startPose.image.top <= startPose.box.top + 0.5f)
        assertTrue(startPose.image.bottom >= startPose.box.bottom - 0.5f)
        assertTrue(endPose.image.left <= endPose.box.left + 0.5f)
        assertTrue(endPose.image.right >= endPose.box.right - 0.5f)

        val expectedAspect = resultPlan.uprightWidthPx.toFloat() / resultPlan.uprightHeightPx.toFloat()
        for (ms in 0..320 step 16) {
            val t = SaveMotion.position(SaveMotion.elapsedProgress(ms.toLong()))
            val pose = startPose.toward(endPose, t)
            val aspect = pose.image.width / pose.image.height
            assertEquals("Aspect ratio must remain invariant throughout flight", expectedAspect, aspect, 0.002f)
            val hasGap = pose.image.left > pose.box.left + 0.5f ||
                pose.image.top > pose.box.top + 0.5f ||
                pose.image.right < pose.box.right - 0.5f ||
                pose.image.bottom < pose.box.bottom - 0.5f
            assertFalse("Interpolated flight frame at $ms ms must never expose blur gap", hasGap)
        }
    }

    @Test
    fun homeAndDetailEndpoints_interpolateWithoutStretching() {
        val homeBox = Rect(56f, 210f, 56f + 780f, 210f + 980f)
        val detailBox = Rect(42f, 180f, 42f + 996f, 180f + 747f)

        val detailPlan = PhotoDisplayPlanner.solve(
            PhotoDisplayRequest(
                photoIdentity = "catch_4_3",
                uprightWidthPx = 1600,
                uprightHeightPx = 1200,
                stage = PhotoDisplayStage.DETAIL_A,
                availableWidthPx = 996f,
                maxAvailableHeightPx = 960f,
                minHeroHeightPx = 440f,
            ),
        )
        val cardW = 265.4f
        val cardH = cardW / AquaGlassReference.HERO_RATIO
        val panel = AquaGlassBox(
            cardW * AquaGlassReference.PANEL_OFFSET_X_PX / AquaGlassReference.HERO_W_PX,
            cardH * AquaGlassReference.PANEL_OFFSET_Y_PX / AquaGlassReference.HERO_H_PX,
            cardW * (AquaGlassReference.PANEL_OFFSET_X_PX + AquaGlassReference.PANEL_W_PX) / AquaGlassReference.HERO_W_PX,
            cardH * (AquaGlassReference.PANEL_OFFSET_Y_PX + AquaGlassReference.PANEL_H_PX) / AquaGlassReference.HERO_H_PX,
        )
        val decision = decideAquaGlassPhoto(
            cardW,
            cardH,
            0f,
            panel,
            1600,
            1200,
            null,
            false,
        )
        val homePlan = decision.renderPlan!!
        val fromHome = PhotoEndpoint.home(homeBox, radius = 48f, plan = homePlan)
        val toDetail = PhotoEndpoint.fromPlan(detailBox, radius = 60f, plan = detailPlan)

        assertEquals(0f, fromHome.membraneAlpha, 0f)
        assertEquals(1f, toDetail.membraneAlpha, 0f)
        val mid = fromHome.toward(toDetail, 0.5f)
        assertEquals(0.5f, mid.membraneAlpha, 0.001f)
        assertEquals(1600f / 1200f, mid.image.width / mid.image.height, 0.002f)
    }
}
