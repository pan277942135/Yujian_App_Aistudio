package com.yujian.ai.ui.recognition.v3

import androidx.compose.ui.geometry.Rect
import kotlin.math.*
import org.junit.Assert.assertArrayEquals
import org.junit.Test

class EdgeRasterTest {
    private val owner = ScanOwner("session", "attempt", "photo", "sha", 7L)

    @Test fun pendingFramingCannotChooseTheVerifiedCropOrDriftAtHandoff() {
        for (top in listOf(0f,64f,128f)) for (width in listOf(1,9,941,1450,3000)) {
            val viewport = ScanViewport(720f,1592f,safeTop = top)
            val pending = ScanProjection.preserve(viewport,width,1672)
            val final = ScanProjection.create(owner,viewport,width,1672)
            org.junit.Assert.assertEquals(pending, final.plane)
            val area = viewport.protection
            org.junit.Assert.assertTrue(pending.photo.left >= area.left - .001f)
            org.junit.Assert.assertTrue(pending.photo.right <= area.right + .001f)
            org.junit.Assert.assertTrue(pending.photo.top >= area.top - .001f)
            org.junit.Assert.assertTrue(pending.photo.bottom <= pending.fadeEnd - 36f * viewport.height / 935f + .01f)
            org.junit.Assert.assertEquals(width.toFloat() / 1672f, pending.photo.width / pending.photo.height, .001f)
            org.junit.Assert.assertTrue(pending.fadeStart < pending.fadeEnd)
        }
        val view = ScanViewport(420f,935f)
        val proof = ScanProtection(owner,view,Rect(.05f,.2f,.95f,.8f),-14f)
        org.junit.Assert.assertNotEquals(ScanProjection.preserve(view,9,16),
            ScanProjection.create(owner,view,9,16,proof).plane)
    }

    @Test fun fastEdgesMatchDirectAreaMeansAtEveryPixel() {
        val random = kotlin.random.Random(892)
        val ratios = listOf(9 to 16, 2 to 3, 3 to 4, 1 to 1, 4 to 3, 16 to 9, 1 to 20, 21 to 1)
        for ((a,b) in ratios) for (viewport in listOf(
            ScanViewport(420f,935f),
            ScanViewport(720f,1592f,safeTop = 128f,safeLeft = 18f,safeRight = 11f),
        )) {
            val stage = ScanProjection.create(owner,viewport,a,b)
            checkPixels(stage, random, 51, 113, a, b)
        }
        val viewport = ScanViewport(420f,935f)
        val proof = ScanProtection(owner,viewport,Rect(.05f,.2f,.95f,.8f),-14f)
        val verified = ScanProjection.create(owner,viewport,9,16,proof)
        checkPixels(verified, random, 125, 278, 39, 69)
        checkPixels(ScanProjection.create(owner,viewport,4,3), random, 1, 1, 1, 1)
    }

    private fun checkPixels(stage: ScanProjection, random: kotlin.random.Random, w: Int, h: Int, sw: Int, sh: Int) {
        val pixels = IntArray(sw*sh) { random.nextInt() }
        val field = EdgeField(pixels,sw,sh)
        val v = stage.viewport
        val box = stage.photo
        // Independent oracle: directly sum the two neighbourhoods, including
        // cropped corners and the translucent 3-unit overlap under the photo.
        val expected = IntArray(w*h) { i ->
            val x = (i%w+.5f)*v.width/w
            val y = (i/w+.5f)*v.height/h
            val px = x.coerceIn(box.left,box.right)
            val py = y.coerceIn(box.top,box.bottom)
            val d = hypot(x-px,y-py)/v.unit
            if (d == 0f && minOf(px-box.left,box.right-px,py-box.top,box.bottom-py) > 3*v.unit ||
                y >= stage.fadeEnd) return@IntArray 0
            val sx = ((px-box.left)/box.width*sw).toInt().coerceIn(0,sw-1)
            val sy = ((py-box.top)/box.height*sh).toInt().coerceIn(0,sh-1)
            val rx = (min(205f,d*.84f)*sw*v.unit/box.width).roundToInt()
            val ry = (min(121f,d*.55f)*sh*v.unit/box.height).roundToInt()
            fun mean(shift: Int, dx: Int, dy: Int): Float {
                var total = 0
                var n = 0
                for (j in max(0,sy-dy)..min(sh-1,sy+dy))
                    for (k in max(0,sx-dx)..min(sw-1,sx+dx)) {
                        total += pixels[j*sw+k] ushr shift and 255
                        n++
                    }
                return total.toFloat()/n
            }
            val wide = box.height < v.height*410/935
            fun ease(length: Float): Float {
                val t = (d/length).coerceIn(0f,1f)
                return t*t*(3-2*t)
            }
            val detail = 1 - ease(if (wide) 104f else 156f)*(if (y < box.top) .78f else .87f)
            val glow = 1 - ease(if (wide) 50f else 45f)*(if (wide) .28f else .16f)
            var color = (255*stage.opacity(y)*detail*glow).roundToInt() shl 24
            for (shift in 0..16 step 8) {
                val value = mean(shift,rx,ry)*.54f + mean(shift,rx*3/5,ry*3/5)*.46f
                color = color or (value.roundToInt() shl shift)
            }
            color
        }
        assertArrayEquals(expected,field.raster(stage.plane,w,h))
    }
}
