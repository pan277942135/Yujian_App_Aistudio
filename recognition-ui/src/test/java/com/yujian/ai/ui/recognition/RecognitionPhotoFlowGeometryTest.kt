package com.yujian.ai.ui.recognition

import com.yujian.ai.ui.identify.RecognitionContentScaleMode
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class RecognitionPhotoFlowGeometryTest {
    @Test
    fun galleryPortraitStartsContainedNearFortyFourPercentAndSettlesToCompactFit() {
        val plan = planRecognitionPhotoFlow(
            sourceWidth = 1200,
            sourceHeight = 1800,
            viewportWidthPx = 1080f,
            viewportHeightPx = 2340f,
            density = 3f,
            safeLeftPx = 0f,
            safeTopPx = 72f,
            safeRightPx = 0f,
            safeBottomPx = 72f,
            cameraSource = false,
        )
        val contentHeight = 2340f - 72f - 72f
        val initial = plan.startTransform.photoContentRect
        val target = plan.targetTransform.photoContentRect

        assertEquals(RecognitionContentScaleMode.FIT, plan.startTransform.contentScaleMode)
        assertEquals(RecognitionContentScaleMode.FIT, plan.targetTransform.contentScaleMode)
        assertEquals(1200, plan.targetTransform.sourceWidthPx)
        assertEquals(1800, plan.targetTransform.sourceHeightPx)
        assertTrue(initial.width <= (1080f - 96f) * .88f + 1f)
        assertTrue(initial.height <= contentHeight * .68f + 1f)
        assertEquals(72f + contentHeight * .44f, initial.center.y, 1f)
        assertEquals(540f, initial.center.x, 1f)
        assertTrue(target.height <= contentHeight * .56f + 1f)
        assertEquals(72f + 48f * 3f + 16f * 3f, target.top, 1f)
        assertEquals(0f, plan.targetTransform.visibleSourceRect.left, 0f)
        assertEquals(0f, plan.targetTransform.visibleSourceRect.top, 0f)
        assertEquals(1f, plan.targetTransform.visibleSourceRect.right, 0f)
        assertEquals(1f, plan.targetTransform.visibleSourceRect.bottom, 0f)
        assertTrue(plan.statusPanelTopPx >= target.bottom + 20f * 3f - 1f)
    }

    @Test
    fun cameraEntryUsesFullPreviewFillCropThenTransitionsToTheSameSourceFit() {
        val plan = planRecognitionPhotoFlow(
            sourceWidth = 1600,
            sourceHeight = 1200,
            viewportWidthPx = 1080f,
            viewportHeightPx = 2340f,
            density = 3f,
            safeLeftPx = 0f,
            safeTopPx = 72f,
            safeRightPx = 0f,
            safeBottomPx = 72f,
            cameraSource = true,
        )

        assertEquals(RecognitionContentScaleMode.CROP, plan.startTransform.contentScaleMode)
        assertEquals(1080f, plan.startTransform.photoContentRect.width, .5f)
        assertEquals(2340f, plan.startTransform.photoContentRect.height, .5f)
        assertEquals(RecognitionContentScaleMode.FIT, plan.targetTransform.contentScaleMode)
        assertEquals(0f, plan.targetTransform.visibleSourceRect.left, 0f)
        assertEquals(1f, plan.targetTransform.visibleSourceRect.right, 0f)
    }

    @Test
    fun entryGeometryInterpolatesOnePhotoContinuouslyThroughTheExactHalfwayFrame() {
        val plan = planRecognitionPhotoFlow(
            sourceWidth = 4000,
            sourceHeight = 3000,
            viewportWidthPx = 1080f,
            viewportHeightPx = 2340f,
            density = 3f,
            safeLeftPx = 0f,
            safeTopPx = 72f,
            safeRightPx = 0f,
            safeBottomPx = 72f,
            cameraSource = false,
        )
        val start = plan.startTransform
        val target = plan.targetTransform
        val halfway = interpolateRecognitionPhotoTransform(start, target, .5f)

        assertEquals((start.translationX + target.translationX) * .5f, halfway.translationX, .5f)
        assertEquals((start.translationY + target.translationY) * .5f, halfway.translationY, .5f)
        assertEquals((start.scale + target.scale) * .5f, halfway.scale, .0001f)
        assertEquals(start.translationX, interpolateRecognitionPhotoTransform(start, target, 0f).translationX, 0f)
        assertEquals(target.translationX, interpolateRecognitionPhotoTransform(start, target, 1f).translationX, 0f)
    }

    @Test
    fun orbCoreUsesResponsiveTiersAcrossScreenProfiles() {
        data class Profile(val width: Float, val height: Float, val density: Float, val expectedCoreDp: Float)
        val profiles = listOf(
            // compact phone -> 96dp
            Profile(680f, 1180f, 2f, 96f),
            // regular phone -> 112dp
            Profile(1080f, 1920f, 3f, 112f),
            // large phone -> 120dp
            Profile(1200f, 2700f, 3f, 120f),
        )
        profiles.forEach { profile ->
            val plan = planRecognitionPhotoFlow(
                sourceWidth = 1200,
                sourceHeight = 1800,
                viewportWidthPx = profile.width,
                viewportHeightPx = profile.height,
                density = profile.density,
                safeLeftPx = 0f,
                safeTopPx = 72f,
                safeRightPx = 0f,
                safeBottomPx = 72f,
                cameraSource = false,
            )
            assertEquals("unexpected Orb core for $profile", profile.expectedCoreDp * profile.density,
                plan.orbCoreSizePx, 1f)
            assertEquals(28f * profile.density, plan.orbOuterPaddingPx, 1f)
        }
    }

    @Test
    fun portraitOrbStaysInsideSafeAreaBelowStatusWithoutOverlappingPhoto() {
        data class Profile(val width: Float, val height: Float, val density: Float, val fontScale: Float,
                           val safeTop: Float, val safeBottom: Float)
        val profiles = listOf(
            Profile(680f, 1180f, 2f, 1f, 40f, 48f),
            Profile(1080f, 1920f, 3f, 1f, 72f, 72f),
            Profile(1200f, 2700f, 3f, 1.3f, 72f, 72f),
            Profile(1080f, 2340f, 3f, 1.5f, 72f, 72f),
        )
        profiles.forEach { profile ->
            val plan = planRecognitionPhotoFlow(
                sourceWidth = 1200,
                sourceHeight = 1800,
                viewportWidthPx = profile.width,
                viewportHeightPx = profile.height,
                density = profile.density,
                safeLeftPx = 0f,
                safeTopPx = profile.safeTop,
                safeRightPx = 0f,
                safeBottomPx = profile.safeBottom,
                cameraSource = false,
                fontScale = profile.fontScale,
            )
            val outer = plan.orbCoreSizePx + plan.orbOuterPaddingPx
            val statusHeightPx = (10f + 26f * profile.fontScale.coerceIn(1f, 2f)) * profile.density
            assertTrue("orb below status: $profile",
                plan.orbCenterYPx - outer * .5f >= plan.statusPanelTopPx + statusHeightPx - 1f)
            assertTrue("orb above bottom safe area: $profile",
                plan.orbCenterYPx + outer * .5f <= profile.height - profile.safeBottom + 1f)
            assertTrue("photo above status: $profile",
                plan.targetPhotoRect.bottom <= plan.statusPanelTopPx + 1f)
            assertTrue("orb core is dominant: $profile",
                plan.orbCoreSizePx >= 96f * profile.density - 1f)
        }
    }

    @Test
    fun diagnosticReservationKeepsOrbAboveControlsAcrossScreenProfiles() {
        data class Profile(val width: Float, val height: Float, val density: Float, val fontScale: Float,
                           val safeTop: Float, val safeBottom: Float)
        val profiles = listOf(
            Profile(1080f, 2340f, 3f, 1f, 72f, 72f),
            Profile(720f, 1280f, 2f, 1f, 40f, 48f),
            Profile(1080f, 2340f, 3f, 1.5f, 72f, 72f),
            Profile(1920f, 900f, 2f, 1f, 32f, 32f),
        )
        profiles.forEach { profile ->
            val reserved = 88f * profile.density
            val plan = planRecognitionPhotoFlow(
                sourceWidth = 1200,
                sourceHeight = 1800,
                viewportWidthPx = profile.width,
                viewportHeightPx = profile.height,
                density = profile.density,
                safeLeftPx = 0f,
                safeTopPx = profile.safeTop,
                safeRightPx = 0f,
                safeBottomPx = profile.safeBottom,
                cameraSource = false,
                diagnosticReservePx = reserved,
                fontScale = profile.fontScale,
            )
            val orbOuterDiameter = plan.orbCoreSizePx + plan.orbOuterPaddingPx
            val statusHeightPx = (10f + 26f * profile.fontScale.coerceIn(1f, 2f)) * profile.density
            assertTrue("orb overlaps diagnostic controls: $profile",
                plan.orbCenterYPx + orbOuterDiameter * .5f <= profile.height - profile.safeBottom - reserved + 1f)
            assertTrue("orb overlaps status text: $profile",
                plan.orbCenterYPx - orbOuterDiameter * .5f >= plan.statusPanelTopPx + statusHeightPx - 1f)

            val normalPlan = planRecognitionPhotoFlow(
                sourceWidth = 1200, sourceHeight = 1800,
                viewportWidthPx = profile.width, viewportHeightPx = profile.height,
                density = profile.density, safeLeftPx = 0f, safeTopPx = profile.safeTop,
                safeRightPx = 0f, safeBottomPx = profile.safeBottom, cameraSource = false,
                diagnosticReservePx = 0f, fontScale = profile.fontScale,
            )
            assertTrue("diagnostic toggle must move Orb away from the bottom controls: $profile",
                plan.orbCenterYPx < normalPlan.orbCenterYPx)
        }
    }
}
