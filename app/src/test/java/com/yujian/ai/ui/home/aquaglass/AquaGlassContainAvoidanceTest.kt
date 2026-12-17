package com.yujian.ai.ui.home.aquaglass

import com.yujian.ai.ai.NormalizedFishBox
import com.yujian.ai.ui.imagery.FishPhotoBoundingBox
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test

/** Verifies the production photo decision carries the maximum safe geometry into its render plan. */
class AquaGlassContainAvoidanceTest {
    @Test fun safePlacementIsTheScaleActuallySentToTheRenderer() {
        val panel = AquaGlassBox(0f, 150f, 240f, 320f)
        val bounds = FishPhotoBoundingBox(NormalizedFishBox(0f, 0f, 1f, 1f), 0.9f)
        val decision = decideAquaGlassPhoto(
            cardWidthDp = 240f,
            cardHeightDp = 320f,
            photoInsetDp = 0f,
            panelRectCardDp = panel,
            sourceWidthPx = 1000,
            sourceHeightPx = 1500,
            boundingBox = bounds,
            coverageThreshold = 1f,
        )

        assertEquals(AquaGlassPhotoMode.FIT_WITH_FROSTED_BANDS, decision.mode)
        val subject = decision.plan!!.orientedBoundingBox
        assertNotNull(subject)
        val largestSafe = aquaGlassMaximumSafePlacement(
            1000, 1500, 0f, 0f, 240f, 320f, subject, panel,
        )
        assertNotNull(largestSafe)
        assertEquals(largestSafe!!.scale, decision.renderPlan!!.scale, 0.00001f)
        assertEquals(largestSafe.offsetX, decision.renderPlan!!.offsetXDp, 0f)
        assertEquals(largestSafe.offsetY, decision.renderPlan!!.offsetYDp, 0f)
        assertTrue(decision.renderPlan!!.reason.endsWith("|MAX_SAFE_AREA"))
        assertEquals(0f, decision.panelOcclusionAfterAvoidance!!, 0f)
    }
}
