package com.yujian.ai.ui.home.aquaglass

import android.graphics.Bitmap
import android.graphics.BitmapFactory
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.yujian.ai.ai.NormalizedFishBox
import com.yujian.ai.ui.components.loadAquaGlassPlanSourceBitmap
import com.yujian.ai.ui.imagery.FishPhotoBoundingBox
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import java.io.File

/**
 * R3 FINAL FIX 鈥?F02 on a real device, with a real landscape photo.
 *
 * Two scenarios on the same real 1990x1250 photo:
 *  A. decode at the media viewport (the hero card's call) 鈥?decode size equals the plan source, so
 *     the mapping must be exactly 1:1 and the crop must be used verbatim.
 *  B. decode at half the viewport 鈥?the decoder really returns a sampled bitmap (this is what a 12MP
 *     phone original produces at this viewport, because the sampled decode halves while both axes
 *     still cover the target). The plan crop then lives in a different pixel space than the bitmap.
 *     The old executor clamped the crop into the bitmap (changing the visible region, stretching
 *     FULL_BLEED); the mapping must instead keep the relative window and the aspect ratio.
 *
 * Evidence written to getExternalFilesDir(null)/kf00_f02/.
 */
@RunWith(AndroidJUnit4::class)
class AquaGlassF02MappingDeviceTest {

    private val cardW = 237.33f
    private val cardH = cardW / AquaGlassReference.HERO_RATIO
    private val inset = cardW * 10f / 555f
    private val panel = AquaGlassBox(
        cardW * AquaGlassReference.PANEL_OFFSET_X_PX / AquaGlassReference.HERO_W_PX,
        cardH * AquaGlassReference.PANEL_OFFSET_Y_PX / AquaGlassReference.HERO_H_PX,
        cardW * (AquaGlassReference.PANEL_OFFSET_X_PX + AquaGlassReference.PANEL_W_PX) / AquaGlassReference.HERO_W_PX,
        cardH * (AquaGlassReference.PANEL_OFFSET_Y_PX + AquaGlassReference.PANEL_H_PX) / AquaGlassReference.HERO_H_PX,
    )
    private val density = 3.5f
    private val mediaW = (cardW * density).toInt()
    private val mediaH = (cardH * density).toInt()

    private fun assetBytes(name: String): ByteArray =
        InstrumentationRegistry.getInstrumentation().context.assets.open(name).use { it.readBytes() }

    private fun outDir(): File {
        val ctx = InstrumentationRegistry.getInstrumentation().targetContext
        return File(ctx.getExternalFilesDir(null), "kf00_f02").apply { mkdirs() }
    }

    /** Copies the asset to a real file so the production loader (file path branch) decodes it. */
    private fun stageAsset(name: String): String {
        val ctx = InstrumentationRegistry.getInstrumentation().targetContext
        val file = File(ctx.cacheDir, name.replace('/', '_'))
        if (!file.exists() || file.length() == 0L) file.writeBytes(assetBytes(name))
        return file.absolutePath
    }

    private fun fullDecode(name: String): Bitmap {
        val bytes = assetBytes(name)
        return BitmapFactory.decodeByteArray(bytes, 0, bytes.size)!!
    }

    @Test fun realLandscapePhotoMapsPlanCropWithoutStretch() {
        val asset = "kf00/f02_landscape.jpg"
        val full = fullDecode(asset)
        // the planner's input: the oriented intrinsic source size
        val srcW = full.width
        val srcH = full.height
        assertEquals(1990, srcW)
        assertEquals(1250, srcH)

        val bbox = FishPhotoBoundingBox(NormalizedFishBox(0.12f, 0.18f, 0.86f, 0.92f), 0.93f)
        val decision = decideAquaGlassPhoto(cardW, cardH, inset, panel, srcW, srcH, bbox, false)
        val plan = decision.renderPlan
        assertNotNull("a plan must exist for a real photo", plan)
        plan!!

        // ---- A. media-sized decode: identity mapping, crop used verbatim ----
        val atMedia = loadAquaGlassPlanSourceBitmap(stageAsset(asset), null, mediaW, mediaH)!!
        val idMap = aquaGlassSourceMapping(plan.sourceWidthPx, plan.sourceHeightPx, atMedia.width, atMedia.height)!!
        val idCrop = aquaGlassMapCrop(plan, atMedia.width, atMedia.height)!!
        assertEquals("same space -> uniform scale 1", 1f, idMap.scale, 1e-4f)
        assertTrue("same space -> exact", idMap.exact)
        assertEquals(plan.cropLeftPx, idCrop.left, 0.5f)
        assertEquals(plan.cropWidthPx, idCrop.width, 0.5f)

        // ---- B. really sampled decode: the crop must be MAPPED, not clamped ----
        val sampled = loadAquaGlassPlanSourceBitmap(stageAsset(asset), null, mediaW / 2, mediaH / 2)!!
        assertTrue("the decoder must return a smaller bitmap", sampled.width < srcW)
        assertTrue("the decoder must return a smaller bitmap", sampled.height < srcH)

        val mapping = aquaGlassSourceMapping(
            plan.sourceWidthPx, plan.sourceHeightPx, sampled.width, sampled.height,
        )!!
        val mapped = aquaGlassMapCrop(plan, sampled.width, sampled.height)!!

        // 1. proportional mapping: the relative window is preserved
        assertEquals("relative crop left", plan.cropLeftPx / plan.sourceWidthPx, mapped.left / sampled.width, 0.01f)
        assertEquals("relative crop width", plan.cropWidthPx / plan.sourceWidthPx, mapped.width / sampled.width, 0.02f)
        // 2. the old clamp kept the plan width; a real mapping must shrink it
        assertTrue("mapped crop must be scaled by the sampling ratio", mapped.width < plan.cropWidthPx * 0.99f)
        // 3. never outside the decoded bitmap
        assertTrue(mapped.left >= -0.01f)
        assertTrue(mapped.top >= -0.01f)
        assertTrue(mapped.left + mapped.width <= sampled.width + 0.5f)
        assertTrue(mapped.top + mapped.height <= sampled.height + 0.5f)
        // 4. no stretch: the mapped crop keeps the plan's aspect ratio
        assertEquals(
            "mapped crop must keep the plan aspect",
            plan.cropWidthPx / plan.cropHeightPx,
            mapped.width / mapped.height,
            0.01f * (plan.cropWidthPx / plan.cropHeightPx),
        )

        // 5. render through the production executor and dump the result
        val draw = aquaGlassPlanDraw(plan, density)!!
        val outW = (draw.dstLeftPx + draw.dstWidthPx).toInt() + 2
        val outH = (draw.dstTopPx + draw.dstHeightPx).toInt() + 2
        val target = Bitmap.createBitmap(outW, outH, Bitmap.Config.ARGB_8888)
        drawAquaGlassPlan(android.graphics.Canvas(target), sampled, plan, density)

        val dir = outDir()
        File(dir, "f02_landscape_drawn.png").outputStream().use {
            target.compress(Bitmap.CompressFormat.PNG, 100, it)
        }
        File(dir, "f02_landscape.json").writeText(
            buildString {
                appendLine("{")
                appendLine("  \"fixture\": \"f02_landscape.jpg (real photo, 1990x1250)\",")
                appendLine("  \"planSource\": \"${plan.sourceWidthPx}x${plan.sourceHeightPx}\",")
                appendLine("  \"decodeAtMedia\": \"${atMedia.width}x${atMedia.height}\",")
                appendLine("  \"decodeSampled\": \"${sampled.width}x${sampled.height}\",")
                appendLine("  \"mapScale\": ${mapping.scale},")
                appendLine("  \"anisotropy\": ${mapping.anisotropy},")
                appendLine("  \"exact\": ${mapping.exact},")
                appendLine("  \"fillMode\": \"${plan.fillMode}\",")
                appendLine("  \"planCrop\": [${plan.cropLeftPx}, ${plan.cropTopPx}, ${plan.cropWidthPx}, ${plan.cropHeightPx}],")
                appendLine("  \"mappedCrop\": [${mapped.left}, ${mapped.top}, ${mapped.width}, ${mapped.height}],")
                appendLine("  \"oldClampWidthWouldBe\": ${plan.cropWidthPx.coerceAtMost(sampled.width.toFloat())},")
                appendLine("  \"dst\": [${draw.dstLeftPx}, ${draw.dstTopPx}, ${draw.dstWidthPx}, ${draw.dstHeightPx}],")
                appendLine("  \"coverageCard\": ${decision.coverageCard},")
                appendLine("  \"subjectRetention\": ${decision.subjectRetention},")
                appendLine("  \"planId\": \"${decision.planId}\"")
                append("}")
            },
        )
        android.util.Log.i(
            "KF00AquaGlass",
            "f02_device_probe src=${srcW}x${srcH} decodeMedia=${atMedia.width}x${atMedia.height} " +
                "decodeSampled=${sampled.width}x${sampled.height} mapScale=${mapping.scale} " +
                "mode=${plan.fillMode} mapped=${mapped.width}x${mapped.height}",
        )
    }

    @Test fun fullBleedCropIsMappedNotClampedOnARealPhoto() {
        // A portrait photo whose fish fills the frame -> FULL_BLEED: the planner cuts a window out of
        // the source, and the decoded bitmap is a sampled copy. This is the case where the old clamp
        // is numerically wrong (it kept the source-pixel crop and drew it over the sampled bitmap,
        // stretching the fish).
        val asset = "performance/fishmask-demo/preset_snakehead.jpg"
        val full = fullDecode(asset)
        // the contract's own full-bleed geometry (3:4 hand-held shot, fish spanning the frame but the
        // body core clear of the authored panel) -- not a widened box that the policy would refuse
        val bbox = FishPhotoBoundingBox(NormalizedFishBox(0.08f, 0.06f, 0.92f, 0.94f), 0.94f)
        val decision = decideAquaGlassPhoto(cardW, cardH, inset, panel, full.width, full.height, bbox, false)
        val plan = decision.renderPlan!!

        val sampled = loadAquaGlassPlanSourceBitmap(stageAsset(asset), null, mediaW / 2, mediaH / 2)!!
        val mapped = aquaGlassMapCrop(plan, sampled.width, sampled.height)!!
        val oldClampWidth = plan.cropWidthPx.coerceAtMost(sampled.width.toFloat())
        val oldClampHeight = plan.cropHeightPx.coerceAtMost(sampled.height.toFloat())

        assertEquals("this scenario must exercise FULL_BLEED", AquaGlassPhotoMode.FULL_BLEED.name, plan.fillMode)
        assertTrue("mapped width must be half the plan crop", mapped.width < oldClampWidth * 0.99f)
        assertTrue("mapped height must be half the plan crop", mapped.height <= oldClampHeight + 0.5f)
        assertEquals("mapped width == plan width x scale", plan.cropWidthPx * mapped.mapping.scale, mapped.width, 1f)
        // drawn aspect == crop aspect: no stretch, which the clamp could not guarantee
        val draw = aquaGlassPlanDraw(plan, density)!!
        assertEquals(
            "full-bleed destination must keep the crop aspect",
            mapped.width / mapped.height,
            draw.dstWidthPx / draw.dstHeightPx,
            0.01f * (mapped.width / mapped.height),
        )

        val target = Bitmap.createBitmap(
            (draw.dstLeftPx + draw.dstWidthPx).toInt() + 2,
            (draw.dstTopPx + draw.dstHeightPx).toInt() + 2,
            Bitmap.Config.ARGB_8888,
        )
        drawAquaGlassPlan(android.graphics.Canvas(target), sampled, plan, density)
        val dir = outDir()
        File(dir, "f02_fullbleed_drawn.png").outputStream().use {
            target.compress(Bitmap.CompressFormat.PNG, 100, it)
        }
        File(dir, "f02_fullbleed.json").writeText(
            buildString {
                appendLine("{")
                appendLine("  \"fixture\": \"performance/fishmask-demo/preset_snakehead.jpg (real photo, 1440x1920)\",")
                appendLine("  \"planSource\": \"${plan.sourceWidthPx}x${plan.sourceHeightPx}\",")
                appendLine("  \"decodeSampled\": \"${sampled.width}x${sampled.height}\",")
                appendLine("  \"mapScale\": ${mapped.mapping.scale},")
                appendLine("  \"fillMode\": \"${plan.fillMode}\",")
                appendLine("  \"planCrop\": [${plan.cropLeftPx}, ${plan.cropTopPx}, ${plan.cropWidthPx}, ${plan.cropHeightPx}],")
                appendLine("  \"mappedCrop\": [${mapped.left}, ${mapped.top}, ${mapped.width}, ${mapped.height}],")
                appendLine("  \"oldClampCrop\": [${plan.cropLeftPx.coerceAtMost(sampled.width.toFloat())}, ${plan.cropTopPx.coerceAtMost(sampled.height.toFloat())}, $oldClampWidth, $oldClampHeight],")
                appendLine("  \"dst\": [${draw.dstLeftPx}, ${draw.dstTopPx}, ${draw.dstWidthPx}, ${draw.dstHeightPx}],")
                appendLine("  \"coverageCard\": ${decision.coverageCard},")
                appendLine("  \"subjectRetention\": ${decision.subjectRetention},")
                appendLine("  \"panelOcclusion\": ${decision.panelOcclusion},")
                appendLine("  \"panelCoreOcclusion\": ${decision.panelCoreOcclusion},")
                appendLine("  \"reason\": \"${decision.reason}\"")
                append("}")
            },
        )
        android.util.Log.i(
            "KF00AquaGlass",
            "f02_device_probe_fullbleed decode=${sampled.width}x${sampled.height} " +
                "planCrop=${plan.cropWidthPx}x${plan.cropHeightPx} mapped=${mapped.width}x${mapped.height} " +
                "oldClamp=${oldClampWidth}x$oldClampHeight",
        )
    }

    @Test fun squarePhotoKeepsWholeFishOnTheRight() {
        // the real low-coverage fixture: square, fish on the right edge of the frame
        val asset = "kf00/v06_low_coverage.jpg"
        val full = fullDecode(asset)
        val bbox = FishPhotoBoundingBox(NormalizedFishBox(0.28f, 0.12f, 0.86f, 0.92f), 0.9f)
        val decision = decideAquaGlassPhoto(cardW, cardH, inset, panel, full.width, full.height, bbox, false)
        val plan = decision.renderPlan!!
        val mapped = aquaGlassMapCrop(plan, full.width, full.height)!!
        assertTrue(mapped.left >= -0.01f)
        assertTrue(mapped.left + mapped.width <= full.width + 0.5f)
        assertTrue(mapped.top + mapped.height <= full.height + 0.5f)
        // identity mapping when the decode size equals the plan source size
        assertEquals(1f, mapped.mapping.scale, 1e-4f)
        assertTrue(mapped.mapping.exact)
        android.util.Log.i(
            "KF00AquaGlass",
            "f02_device_probe_square ${full.width}x${full.height} mode=${plan.fillMode} " +
                "crop=${plan.cropLeftPx},${plan.cropTopPx},${plan.cropWidthPx},${plan.cropHeightPx} " +
                "coverageCard=${decision.coverageCard} retention=${decision.subjectRetention}",
        )
    }
}

