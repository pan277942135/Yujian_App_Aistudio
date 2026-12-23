package com.yujian.ai.ui.home.aquaglass

import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Canvas
import android.graphics.Color
import androidx.test.platform.app.InstrumentationRegistry
import org.junit.Test
import java.io.File
import kotlin.math.roundToInt

/** Render real source pixels through the home planner, without a synthetic detection box. */
class PhotoSlotRenderTest {
    @Test fun verifiedContourCanFrameWithoutBox() {
        val buffer = java.nio.ByteBuffer.allocate(4 * 8 * 4).order(java.nio.ByteOrder.LITTLE_ENDIAN)
        val vertices = listOf(.1f to .4f, .9f to .4f, .9f to .6f, .1f to .6f, .1f to .4f)
        for ((a, b) in vertices.zipWithNext()) {
            for ((x, y) in listOf(a, a, b, b)) buffer.putFloat(x).putFloat(y)
        }
        fun decide(path: ByteArray) = decideAquaGlassPhoto(
            264f, 330f, 0f, AquaGlassBox(0f, 330f, 264f, 400f), 900, 1600, null,
            separatePhotoSlot = true, homePath = path,
        )
        val decision = decide(buffer.array())
        check(decision.fillsCard && decision.subjectRetention == 1f)
        check(!decide(byteArrayOf(0)).fillsCard)
    }

    @Test fun coverageBoundaryOnAndroidCanvas() {
        // Exact 799/1000, 800/1000 and 801/1000 fitted areas in a 4:5 slot.
        val context = InstrumentationRegistry.getInstrumentation().targetContext
        val dir = File(context.noBackupFilesDir, "slot-boundary")
        check(dir.isDirectory || dir.mkdirs())
        for (width in 799..801) for (touching in listOf(false, true)) {
            val inset = if (touching) .01f else .25f
            val box = com.yujian.ai.ai.NormalizedFishBox(.25f, inset, .75f, 1f - inset)
            val decision = decideAquaGlassPhoto(
                264f, 330f, 0f, AquaGlassBox(0f, 330f, 264f, 400f), width, 1250,
                com.yujian.ai.ui.imagery.FishPhotoBoundingBox(box, .99f),
                separatePhotoSlot = true,
            )
            val image = Bitmap.createBitmap(width, 1250, Bitmap.Config.ARGB_8888)
            val slot = Bitmap.createBitmap(528, 660, Bitmap.Config.ARGB_8888)
            try {
                val canvas = Canvas(image)
                canvas.drawColor(Color.DKGRAY)
                val paint = android.graphics.Paint()
                paint.color = Color.CYAN
                canvas.drawRect(width * .25f, inset * 1250, width * .75f, (1f - inset) * 1250, paint)
                paint.color = Color.YELLOW
                canvas.drawRect(0f, 0f, width.toFloat(), 10f, paint)
                val plan = checkNotNull(decision.renderPlan)
                check(drawAquaGlassPlan(Canvas(slot), image, plan, 2f) is AquaGlassPlanDrawResult.Success)
                val key = "${width}_${if (touching) "edge" else "safe"}"
                File(dir, "$key.txt").writeText("${decision.coverageCard} ${decision.mode}\n$plan")
                File(dir, "$key.png").outputStream().use {
                    check(slot.compress(Bitmap.CompressFormat.PNG, 100, it))
                }
                check(kotlin.math.abs(decision.coverageCard - width / 1000f) < .000001f)
                check(decision.mode == AquaGlassPhotoMode.FULL_BLEED) { key }
                // A top-biased crop may legitimately include the yellow source stripe.
                // Check actual source pixels on either side of that boundary.
                val firstRow = plan.cropTopPx.roundToInt()
                val lastRow = (plan.cropTopPx + plan.cropHeightPx).roundToInt()
                for (y in 0..12) {
                    val sourceY = firstRow + (y + .5f) * (lastRow - firstRow) / slot.height
                    if (kotlin.math.abs(sourceY - 10f) > 1f) {
                        check(slot.getPixel(264, y) == image.getPixel(width / 2, sourceY.toInt())) {
                            "$key output row $y source $sourceY"
                        }
                    }
                }
                check(slot.getPixel(264, 330) == Color.CYAN)
            } finally {
                image.recycle()
                slot.recycle()
            }
        }
    }

    @Test fun innerEdgeDetailNeverLeaksIntoOuterExtension() {
        // A coloured feature 3–5% inside the source must stay at its own
        // coordinates even when it falls inside the seam transition.
        for (vertical in listOf(true, false)) {
            val w = if (vertical) 200 else 400
            val h = if (vertical) 400 else 200
            val source = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888)
            val output = Bitmap.createBitmap(400, 400, Bitmap.Config.ARGB_8888)
            try {
                source.eraseColor(Color.GRAY)
                for (y in 0 until h) for (x in 0 until w) {
                    val i = if (vertical) x else y
                    if (i in 6..10 || i in 189..193) source.setPixel(x, y, Color.RED)
                }
                val result = drawPlannedPhoto(
                    Canvas(output), source, android.graphics.Rect(0, 0, w, h),
                    androidx.compose.ui.geometry.Rect(0f, 0f, 400f, 400f),
                    (400 - w) / 2f, (400 - h) / 2f, w.toFloat(), h.toFloat(), 1f, true,
                )
                check(result is AquaGlassPlanDrawResult.Success)
                for (row in 0 until 400 step 7) for (i in 0 until 400) {
                    val pixel = if (vertical) output.getPixel(i, row) else output.getPixel(row, i)
                    check(Color.alpha(pixel) == 255)
                    if (i !in 100..299) check(Color.red(pixel) == Color.green(pixel)) {
                        "Interior colour leaked at axis=$i, row=$row, vertical=$vertical"
                    }
                    if (i == 108 || i == 291) check(Color.red(pixel) > 240 && Color.green(pixel) < 15)
                }
            } finally {
                source.recycle()
                output.recycle()
            }
        }
    }

    @Test fun renderConservativePhotos() {
        val instrumentation = InstrumentationRegistry.getInstrumentation()
        val output = File(instrumentation.targetContext.noBackupFilesDir, "slot-readback")
        check(output.isDirectory || output.mkdirs())
        val width = 270f
        val height = 328f
        val panel = AquaGlassBox(0f, height, width, 398f)
        for ((name, path) in listOf(
            "thin" to "performance/fishmask-demo/fish_crop.jpg",
            "portrait" to "recognition_real_catch_fixture.jpg",
            "horizontal" to "yellow_catfish_cc_by_3_0.jpg",
            "edge" to "test_catches/test_fish_02_yellow_catfish.jpg",
        )) {
            val photo = instrumentation.context.assets.open(path).use { checkNotNull(BitmapFactory.decodeStream(it)) }
            val plan = checkNotNull(decideAquaGlassPhoto(
                width, height, 0f, panel, photo.width, photo.height, null, false,
                separatePhotoSlot = true,
            ).renderPlan)
            val density = 2f
            val pose = checkNotNull(aquaGlassPlanDraw(plan, density))
            val slot = Bitmap.createBitmap(540, (height * density).roundToInt(), Bitmap.Config.ARGB_8888)
            try {
                check(drawAquaGlassPlan(Canvas(slot), photo, plan, density) is AquaGlassPlanDrawResult.Success)
                val left = pose.dstLeftPx.roundToInt() + 2
                val top = pose.dstTopPx.roundToInt() + 2
                val right = (pose.dstLeftPx + pose.dstWidthPx).roundToInt() - 3
                val bottom = (pose.dstTopPx + pose.dstHeightPx).roundToInt() - 3
                for (y in top..bottom step 3) for (x in left..right step 3) {
                    check(Color.alpha(slot.getPixel(x,y)) == 255) { "$name gap at $x,$y" }
                }
                File(output, "$name.png").outputStream().use {
                    check(slot.compress(Bitmap.CompressFormat.PNG, 100, it))
                }
                File(output, "$name.txt").writeText("${photo.width}x${photo.height}\n$plan\n$pose")
            } finally {
                slot.recycle()
                photo.recycle()
            }
        }
    }
}
