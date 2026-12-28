package com.yujian.ai.ui.home.aquaglass

import com.yujian.ai.ai.NormalizedFishBox
import com.yujian.ai.ui.imagery.FishPhotoBoundingBox
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * R2-06B/D: the renderer executes the immutable [AquaGlassRenderPlan] verbatim and the plan
 * protects whole-fish contours (large fish such as yellow catfish keep head + tail + fins).
 *
 * The tests never touch Android graphics: they assert the pure plan-draw math and the plan's
 * crop/retention numbers produced by the single planner.
 */
class AquaGlassRenderPlanExecutorTest {
    private val cardW = 265.4f
    private val cardH = cardW / AquaGlassReference.HERO_RATIO
    private val inset = 0f
    private val panel = AquaGlassBox(
        cardW * AquaGlassReference.PANEL_OFFSET_X_PX / AquaGlassReference.HERO_W_PX,
        cardH * AquaGlassReference.PANEL_OFFSET_Y_PX / AquaGlassReference.HERO_H_PX,
        cardW * (AquaGlassReference.PANEL_OFFSET_X_PX + AquaGlassReference.PANEL_W_PX) / AquaGlassReference.HERO_W_PX,
        cardH * (AquaGlassReference.PANEL_OFFSET_Y_PX + AquaGlassReference.PANEL_H_PX) / AquaGlassReference.HERO_H_PX,
    )
    private fun bbox(x1: Float, y1: Float, x2: Float, y2: Float) =
        FishPhotoBoundingBox(NormalizedFishBox(x1, y1, x2, y2), 0.9f)
    private fun decide(w: Int, h: Int, box: FishPhotoBoundingBox?, ambiguous: Boolean = false) =
        decideAquaGlassPhoto(cardW, cardH, inset, panel, w, h, box, ambiguous)

    @Test fun planDrawUsesPlanCropVerbatimNeverReinfers() {
        val plan = decide(3000, 4000, bbox(0.08f, 0.06f, 0.92f, 0.94f)).renderPlan!!
        val draw = aquaGlassPlanDraw(plan, density = 2.75f)!!
        // crop window comes verbatim from the plan (no re-derivation)
        assertEquals(plan.cropLeftPx, draw.cropLeftPx, 0f)
        assertEquals(plan.cropTopPx, draw.cropTopPx, 0f)
        assertEquals(plan.cropWidthPx, draw.cropWidthPx, 0f)
        assertEquals(plan.cropHeightPx, draw.cropHeightPx, 0f)
        // destination is the media viewport in px at the current density
        assertEquals(plan.mediaLeftDp * 2.75f, draw.dstLeftPx, 0.01f)
        assertEquals(plan.mediaTopDp * 2.75f, draw.dstTopPx, 0.01f)
        assertEquals(plan.mediaWidthDp * 2.75f, draw.dstWidthPx, 0.01f)
        assertEquals(plan.mediaHeightDp * 2.75f, draw.dstHeightPx, 0.01f)
        // mutating only the crop in a copied plan changes only the draw crop (executor follows plan)
        val shifted = plan.copy(cropLeftPx = plan.cropLeftPx + 17f, cropWidthPx = plan.cropWidthPx - 34f)
        val draw2 = aquaGlassPlanDraw(shifted, density = 2.75f)!!
        assertEquals(plan.cropLeftPx + 17f, draw2.cropLeftPx, 0f)
        assertEquals(plan.cropWidthPx - 34f, draw2.cropWidthPx, 0f)
        assertEquals(draw.dstWidthPx, draw2.dstWidthPx, 0f)
    }

    @Test fun degeneratePlanNeverThrowsAndReportsNullDraw() {
        val plan = decide(3000, 4000, bbox(0.1f, 0.1f, 0.9f, 0.9f)).renderPlan!!
        assertEquals(null, aquaGlassPlanDraw(plan.copy(mediaWidthDp = 0f), 2.75f))
        assertEquals(null, aquaGlassPlanDraw(plan.copy(cropWidthPx = 0f), 2.75f))
        assertEquals(null, aquaGlassPlanDraw(plan, density = 0f))
    }

    @Test fun scaleInPlanIsDensityIndependentSoSamePlanDrawsIdenticallyAcrossDensities() {
        val plan = decide(3000, 4000, bbox(0.08f, 0.06f, 0.92f, 0.94f)).renderPlan!!
        val x1 = aquaGlassPlanDraw(plan, 2.0f)!!
        val x2 = aquaGlassPlanDraw(plan, 3.0f)!!
        // scale is in dp -> px conversion: px scale is proportional to density
        assertEquals(x1.scale / 2.0f, x2.scale / 3.0f, 1e-4f)
        // pure crop values are density independent
        assertEquals(x1.cropWidthPx, x2.cropWidthPx, 0f)
    }

    @Test fun largeYellowCatfishKeepsWholeContourAndHeadTailFins() {
        // A long, thick, near-edge body: yellow catfish / 黄骨鱼 is the hardest case.
        val longBody = decide(4000, 3000, bbox(0.02f, 0.30f, 0.98f, 0.72f))
        val rp = longBody.renderPlan!!
        assertNotNull(rp.cropWidthPx > 0f)
        assertTrue("retention must keep the whole body", (longBody.subjectRetention ?: 0f) >= AquaGlassReference.SUBJECT_RETENTION_THRESHOLD - 1e-3f ||
            longBody.mode == AquaGlassPhotoMode.FIT_WITH_FROSTED_BANDS)
        // The plan's crop window must cover the subject box horizontally (head + tail kept).
        val sb = rp.subjectBox!!
        val sbLeft = sb.left * rp.sourceWidthPx
        val sbRight = sb.right * rp.sourceWidthPx
        val sbTop = sb.top * rp.sourceHeightPx
        val sbBottom = sb.bottom * rp.sourceHeightPx
        if (rp.fillMode == AquaGlassPhotoMode.FULL_BLEED.name) {
            assertTrue("crop left ${rp.cropLeftPx} <= box left $sbLeft", rp.cropLeftPx <= sbLeft + 2f)
            assertTrue("crop right ${rp.cropLeftPx + rp.cropWidthPx} >= box right $sbRight", rp.cropLeftPx + rp.cropWidthPx >= sbRight - 2f)
            assertTrue("crop top ${rp.cropTopPx} <= box top $sbTop", rp.cropTopPx <= sbTop + 2f)
            assertTrue("crop bottom ${rp.cropTopPx + rp.cropHeightPx} >= box bottom $sbBottom", rp.cropTopPx + rp.cropHeightPx >= sbBottom - 2f)
        } else {
            // conservative fit keeps the full frame; no crop is applied at all
            assertEquals(0f, rp.cropLeftPx, 0f)
            assertEquals(rp.sourceWidthPx.toFloat(), rp.cropWidthPx, 0f)
            assertEquals(rp.sourceHeightPx.toFloat(), rp.cropHeightPx, 0f)
        }
    }

    @Test fun fullPlanCarriesOriginalMaskAndCropLossEvidenceFields() {
        val d = decide(3000, 4000, bbox(0.08f, 0.06f, 0.92f, 0.94f))
        val rp = d.renderPlan!!
        // evidence fields the acceptance sheet asks for: original size, subject box, plan hash,
        // final crop window, retention (1 - crop loss), subject completeness metric
        assertTrue(rp.sourceWidthPx > 0 && rp.sourceHeightPx > 0)
        assertTrue(rp.cropWidthPx > 0f && rp.cropHeightPx > 0f)
        assertEquals(64, rp.planHash.length)
        assertTrue(rp.planHash.matches(Regex("[0-9a-f]{64}")))
        assertTrue(d.subjectRetention != null)
        assertTrue(d.subjectRetention!! in 0f..1f)
        assertTrue(rp.reason.isNotBlank())
        assertTrue(rp.assetVersion == AquaGlassReference.FROZEN_PACK_SHA256)
    }

    @Test fun homeGoldUsesTheSameIntegerSamplingWindowAfterUprightDecode() {
        for((w,h) in listOf(3000 to 4000,4000 to 3000)) {
            val original=decide(w,h,bbox(.24f,.19f,.74f,.83f)).renderPlan!!
            for(rotation in listOf(0,90,180,270)) for(mode in AquaGlassPhotoMode.values()) {
                val plan=original.copy(exifRotationDeg=rotation,fillMode=mode.name,
                    offsetXDp=4.1f,offsetYDp=-3.4f)
                val density=2.625f
                val frame=requireNotNull(homePhotoSlot(plan,w/4,h/4,density))
                val crop=requireNotNull(aquaGlassMapCrop(plan,w/4,h/4))
                val full=mode==AquaGlassPhotoMode.FULL_BLEED
                val width=if(full) plan.mediaWidthDp*density else plan.cropWidthPx*plan.scale*density
                val height=if(full) plan.mediaHeightDp*density else plan.cropHeightPx*plan.scale*density
                val left=plan.mediaLeftDp*density+(if(full) 0f else
                    (plan.mediaWidthDp*density-width)/2+plan.offsetXDp*density)
                val top=plan.mediaTopDp*density+(if(full) 0f else
                    (plan.mediaHeightDp*density-height)/2+plan.offsetYDp*density)
                for(k in listOf(0f,.15f,.5f,.81f,1f)) {
                    assertEquals(left+k*width,frame.mapX(crop.left+crop.width*k),1f)
                    assertEquals(top+k*height,frame.mapY(crop.top+crop.height*k),1f)
                }
                assertEquals(plan.mediaWidthDp*density,frame.viewport.width,.01f)
                assertEquals(plan.mediaHeightDp*density,frame.viewport.height,.01f)
            }
            assertTrue(homePhotoSlot(original,0,0,1f)==null)
        }
    }
}
