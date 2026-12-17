package com.yujian.ai.ui.home.aquaglass

import com.yujian.ai.ai.NormalizedFishBox
import com.yujian.ai.ui.imagery.FishPhotoBoundingBox
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test

/**
 * R3 FINAL closure guards that run on the JVM (no emulator):
 *  - F01 requestId-level commit arbitration (slow old request cannot win a lane);
 *  - F03 explicit draw blocker reasons for null/invalid plan, crop, density and bitmap size;
 *  - F04 text floor is unchanged at 0.85.
 *
 * The bitmap-pixel halves of F01/F03 (real Bitmap commit, recycled bitmap draw) live in the
 * androidTest suite and are only *compiled* in CI; they are not claimed as executed here.
 */
class AquaGlassR3ClosureTest {

    private val cardW = 237.6f
    private val cardH = cardW / AquaGlassReference.HERO_RATIO
    private val inset = cardW * 10f / 555f
    private val panel = AquaGlassBox(
        cardW * AquaGlassReference.PANEL_OFFSET_X_PX / AquaGlassReference.HERO_W_PX,
        cardH * AquaGlassReference.PANEL_OFFSET_Y_PX / AquaGlassReference.HERO_H_PX,
        cardW * (AquaGlassReference.PANEL_OFFSET_X_PX + AquaGlassReference.PANEL_W_PX) /
            AquaGlassReference.HERO_W_PX,
        cardH * (AquaGlassReference.PANEL_OFFSET_Y_PX + AquaGlassReference.PANEL_H_PX) /
            AquaGlassReference.HERO_H_PX,
    )

    private fun validPlan(): AquaGlassRenderPlan {
        val bbox = FishPhotoBoundingBox(NormalizedFishBox(0.1f, 0.08f, 0.9f, 0.92f), 0.9f)
        return decideAquaGlassPhoto(cardW, cardH, inset, panel, 3000, 4000, bbox, false).renderPlan!!
    }

    @Before fun setUp() {
        AquaGlassResourceGeneration.resetForTest()
        AquaGlassRequestArbiter.resetForTest()
    }

    @After fun tearDown() {
        AquaGlassResourceGeneration.resetForTest()
        AquaGlassRequestArbiter.resetForTest()
    }

    // ---------------- F01 ----------------

    @Test fun newerRequestCommitsAndOlderSlowRequestIsRejectedWithinSameGeneration() {
        val slow = newAquaGlassRenderToken() // requestId 1
        val fast = newAquaGlassRenderToken() // requestId 2
        assertEquals(slow.generation, fast.generation)
        assertEquals(slow.sessionEpoch, fast.sessionEpoch)

        assertTrue(AquaGlassRequestArbiter.tryCommit(fast, "optics:card-1"))
        assertFalse(
            "the slow older request must not overwrite the fast request",
            AquaGlassRequestArbiter.tryCommit(slow, "optics:card-1"),
        )
        assertEquals(fast.requestId, AquaGlassRequestArbiter.latestRequestId("optics:card-1"))
    }

    @Test fun sameRequestCanCommitTwiceForCacheThenUiWrite() {
        val token = newAquaGlassRenderToken()
        assertTrue(AquaGlassRequestArbiter.tryCommit(token, "source:c"))
        // cache put followed by Compose state publication uses the same id and must both pass.
        assertTrue(AquaGlassRequestArbiter.tryCommit(token, "source:c"))
    }

    @Test fun lanesAndCardsDoNotBlockEachOther() {
        val a = newAquaGlassRenderToken()
        val b = newAquaGlassRenderToken()
        assertTrue(AquaGlassRequestArbiter.tryCommit(a, "source:card-A"))
        assertTrue(AquaGlassRequestArbiter.tryCommit(b, "optics:card-A"))
        val other = newAquaGlassRenderToken()
        assertTrue(AquaGlassRequestArbiter.tryCommit(other, "source:card-B"))
    }

    @Test fun generationBumpRejectsAllOldTokensEvenWithHighRequestId() {
        val old = newAquaGlassRenderToken()
        AquaGlassResourceGeneration.bump("low_memory_release")
        val next = newAquaGlassRenderToken()
        assertFalse(AquaGlassRequestArbiter.tryCommit(old, "optics:c"))
        assertTrue(AquaGlassRequestArbiter.tryCommit(next, "optics:c"))
    }

    @Test fun newSessionRejectsPreviousAccountTokens() {
        val oldSession = newAquaGlassRenderToken()
        AquaGlassResourceGeneration.newSession("account_switch")
        val newSession = newAquaGlassRenderToken()
        assertFalse(AquaGlassRequestArbiter.tryCommit(oldSession, "source:c"))
        assertTrue(AquaGlassRequestArbiter.tryCommit(newSession, "source:c"))
    }

    // ---------------- F03 ----------------

    @Test fun drawBlockerRejectsNullPlanAndBadInputs() {
        assertEquals("NULL_PLAN", aquaGlassDrawBlocker(null, 100, 100, 1f)?.reason)
        assertEquals("BAD_DENSITY", aquaGlassDrawBlocker(validPlan(), 100, 100, 0f)?.reason)
        assertEquals("BITMAP_INVALID_SIZE", aquaGlassDrawBlocker(validPlan(), 0, 100, 1f)?.reason)
    }

    @Test fun drawBlockerRejectsInvalidCropAndSourceSize() {
        val plan = validPlan()
        val zeroCrop = plan.copy(cropWidthPx = 0f)
        assertEquals("INVALID_CROP", aquaGlassDrawBlocker(zeroCrop, 3000, 4000, 1f)?.reason)

        val zeroSource = plan.copy(sourceWidthPx = 0)
        assertEquals("INVALID_SOURCE_SIZE", aquaGlassDrawBlocker(zeroSource, 3000, 4000, 1f)?.reason)
    }

    @Test fun drawBlockerReturnsNullForDrawablePlan() {
        val plan = validPlan()
        // bitmap at sampled media size: validation itself does not require exact source size.
        assertEquals(null, aquaGlassDrawBlocker(plan, 830, 1107, 2.75f))
    }

    // ---------------- F04 text floor unchanged ----------------

    @Test fun textFloorRemains085() {
        assertEquals(0.85f, AquaGlassTextFit.FLOOR, 0f)
        val fit = AquaGlassTextFit.solveFit(10f) { 10_000f * it }
        assertEquals(0.85f, fit, 0f)
    }
}
