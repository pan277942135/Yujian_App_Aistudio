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
                subjectRetentionThreshold = .999f, separatePhotoSlot = true,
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
