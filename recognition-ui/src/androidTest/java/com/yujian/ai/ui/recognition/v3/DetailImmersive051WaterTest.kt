package com.yujian.ai.ui.recognition.v3

import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import androidx.compose.ui.geometry.Rect
import androidx.test.platform.app.InstrumentationRegistry
import org.junit.Assert.*
import org.junit.Test
import java.io.File

class DetailImmersive051WaterTest {
    @Test fun twoGuardsKeepAnOpenGapAndNoMaskHasNoCut() {
        val left = FishBox(50.0, 390.0, 105.0, 480.0)
        val right = FishBox(283.0, 390.0, 350.0, 480.0)
        fun weight(x: Double) = maxOf(softGuard04(x, 455.0, left), softGuard04(x, 455.0, right))
        assertTrue(weight(80.0) > .8 && weight(312.0) > .8)
        assertEquals(0.0, weight(190.0), .0001)
        val ctx = InstrumentationRegistry.getInstrumentation().targetContext
        val source = Bitmap.createBitmap(400, 600, Bitmap.Config.ARGB_8888)
        source.eraseColor(Color.LTGRAY)
        val w = ImmersiveWindow.auto(400, 600, null)
        val request = PhotoDisplayRequest("guards", 1, 400, 600, 1, PhotoDisplayStage.DETAIL_A, 393f, 872f)
        val boxes = listOf(Rect(.12f, .73f, .27f, .96f), Rect(.72f, .73f, .89f, .96f))
        for ((name, members) in listOf("none" to emptyList(), "pair" to boxes)) {
            val plan = w.project(request.copy(protectedSubject = ProtectedSubjectGeometry(
                memberBoundsNorm = members, source = ProtectedEnvelopeSource.TRUSTED_BBOX)))
            val layer = WaterSheet04.create(ctx.assets, plan, source, null, null, 872)
            assertFalse(layer.precise)
            val out = Bitmap.createBitmap(393, 872, Bitmap.Config.ARGB_8888)
            layer.draw(Canvas(out))
            assertTrue(Color.alpha(out.getPixel(196, 850)) > 245)
            File(ctx.cacheDir, "result04/guard-$name.png").outputStream().use {
                out.compress(Bitmap.CompressFormat.PNG, 100, it)
            }
        }
    }

    @Test fun premultipliedBlendMatchesOnePassAcrossTheSeam() {
        val ctx = InstrumentationRegistry.getInstrumentation().targetContext
        val w = ImmersiveWindow.auto(400, 600, null)
        val plan = w.project(PhotoDisplayRequest("same", 1, 400, 600, 1, PhotoDisplayStage.DETAIL_A, 393f, 872f))
        val source = Bitmap.createBitmap(400, 600, Bitmap.Config.ARGB_8888)
        val sheet = WaterSheet04.create(ctx.assets, plan, source, null, null, 872)
        val mixed = DetailOptics05(Layer051(sheet, 1f, 0), Layer051(sheet, 1f, 0), .5f, null, 393f, 872f)
        val a = Bitmap.createBitmap(393, 872, Bitmap.Config.ARGB_8888)
        val b = a.copy(Bitmap.Config.ARGB_8888, true)
        a.eraseColor(Color.GRAY)
        b.eraseColor(Color.GRAY)
        sheet.draw(Canvas(a))
        val canvas = Canvas(b)
        val seam = w.formTop.toInt()
        for ((start, end) in listOf(0 to seam, seam to b.height)) {
            val saved = canvas.save()
            canvas.clipRect(0, start, b.width, end)
            mixed.draw(canvas, false, 1f)
            canvas.restoreToCount(saved)
        }
        for (x in listOf(39, 196, 322, 373)) for (y in seam-2..seam+2) {
            val old = a.getPixel(x, y)
            val now = b.getPixel(x, y)
            for (bit in listOf(0, 8, 16)) assertEquals(
                ((old ushr bit) and 255).toDouble(), ((now ushr bit) and 255).toDouble(), 2.0)
        }
    }
}
