package com.yujian.ai.ui.recognition.v3

import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.RectF
import android.graphics.LinearGradient
import android.graphics.PorterDuff
import android.graphics.PorterDuffXfermode
import android.graphics.Shader
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.graphics.asAndroidBitmap
import kotlin.math.*

/** A small RGB summed-area table. Only exterior pixels are synthesized. */
internal class EdgeField(pixels: IntArray, val width: Int, val height: Int) {
    private val stride = width+1
    private val sum = Array(3) { IntArray(stride*(height+1)) }
    init {
        require(width*height == pixels.size && width > 0 && height > 0)
        val (b, g, r) = sum
        for (y in 0 until height) {
            var blue = 0
            var green = 0
            var red = 0
            var i = (y+1)*stride + 1
            for (x in 0 until width) {
                val pixel = pixels[y*width+x]
                blue += pixel and 255
                green += pixel ushr 8 and 255
                red += pixel ushr 16 and 255
                b[i] = b[i-stride] + blue
                g[i] = g[i-stride] + green
                r[i] = r[i-stride] + red
                i++
            }
        }
    }

    // A straight edge has exactly the same falloff and blur radii along its entire
    // length. Reuse these for the row or column. Only the four corners need hypot.
    private class Kernel {
        var rx = 0
        var ry = 0
        var detail = 1f
        var glow = 1f
    }

    private fun kernel(stage: PhotoPlane, d: Float, above: Boolean, out: Kernel): Kernel {
        val box = stage.photo
        out.rx = (min(205f,d*.84f)*width*stage.unit/box.width).roundToInt()
        out.ry = (min(121f,d*.55f)*height*stage.unit/box.height).roundToInt()
        val wide = box.height < stage.viewport.height*410/935
        fun ease(length: Float): Float {
            val t = (d/length).coerceIn(0f,1f)
            return t*t*(3-2*t)
        }
        out.detail = 1 - ease(if (wide) 104f else 156f)*(if (above) .78f else .87f)
        out.glow = 1 - ease(if (wide) 50f else 45f)*(if (wide) .28f else .16f)
        return out
    }

    private fun blend(x: Int, y: Int, k: Kernel, alpha: Float): Int {
        val rx = k.rx
        val ry = k.ry
        val l = max(0,x-rx)
        val r = min(width,x+rx+1)
        val t = max(0,y-ry)
        val b = min(height,y+ry+1)
        val l2 = max(0,x-rx*3/5)
        val r2 = min(width,x+rx*3/5+1)
        val t2 = max(0,y-ry*3/5)
        val b2 = min(height,y+ry*3/5+1)
        val n = ((r-l)*(b-t)).toFloat()
        val n2 = ((r2-l2)*(b2-t2)).toFloat()
        val top = t*stride
        val bottom = b*stride
        val top2 = t2*stride
        val bottom2 = b2*stride
        var color = (alpha*k.detail*k.glow).roundToInt() shl 24
        for (c in 0..2) {
            val s = sum[c]
            val a = s[bottom+r] - s[bottom+l] - s[top+r] + s[top+l]
            val fine = s[bottom2+r2] - s[bottom2+l2] - s[top2+r2] + s[top2+l2]
            val value = a/n*.54f + fine/n2*.46f
            color = color or (value.roundToInt().coerceIn(0,255) shl (8*c))
        }
        return color
    }

    private fun index(p: Float, start: Float, size: Float, count: Int) =
        ((p-start)/size*count).toInt().coerceIn(0,count-1)

    fun sample(stage: ScanProjection, x: Float, y: Float): Int {
        val box = stage.photo
        val margin = 3*stage.unit
        if (y >= stage.fadeEnd || (min(x-box.left,box.right-x) > margin &&
                min(y-box.top,box.bottom-y) > margin)) return 0
        val px = x.coerceIn(box.left,box.right)
        val py = y.coerceIn(box.top,box.bottom)
        return blend(index(px,box.left,box.width,width), index(py,box.top,box.height,height),
            kernel(stage.plane,hypot(x-px,y-py)/stage.unit,y < box.top,Kernel()),255*stage.opacity(y))
    }

    fun raster(stage: PhotoPlane, w: Int, h: Int): IntArray {
        val colors = IntArray(w*h)
        val box = stage.photo
        val unit = stage.unit
        val v = stage.viewport
        val margin = 3*unit
        val sourceX = IntArray(w)
        val dx = FloatArray(w)
        var skipStart = w
        var skipEnd = w
        val columns = Array(w) { i ->
            val x = (i+.5f)*v.width/w
            val px = x.coerceIn(box.left,box.right)
            if (min(x-box.left,box.right-x) > margin) {
                if (skipStart == w) skipStart = i
                skipEnd = i+1
            }
            sourceX[i] = index(px,box.left,box.width,width)
            dx[i] = x-px
            kernel(stage,abs(dx[i])/unit,false,Kernel())
        }
        val row = Kernel()
        val corner = Kernel()
        for (j in 0 until h) {
            val y = (j+.5f)*v.height/h
            if (y >= stage.fadeEnd) break
            val py = y.coerceIn(box.top,box.bottom)
            val sourceY = index(py,box.top,box.height,height)
            val dy = y-py
            val alpha = 255*stage.opacity(y)
            val above = y < box.top
            val skip = if (min(y-box.top,box.bottom-y) > margin) skipStart else w
            kernel(stage,abs(dy)/unit,above,row)
            var i = 0
            while (i < w) {
                if (i == skip) {
                    i = skipEnd
                    continue
                }
                val k = when {
                    dy == 0f -> columns[i]
                    dx[i] == 0f -> row
                    else -> kernel(stage,hypot(dx[i],dy)/unit,above,corner)
                }
                colors[j*w+i] = blend(sourceX[i],sourceY,k,alpha)
                i++
            }
        }
        return colors
    }
}

/**
 * Temporary edge pixels for one exact, unmodified, upright bitmap.
 * The early border is never eligible for the scene, inference or a draw receipt.
 */
internal class GalleryBorder private constructor(
    val source: Bitmap, val plane: PhotoPlane, val edges: Bitmap,
    private val generation: Int, private val early: Boolean,
) {
    fun matches(bitmap: Bitmap, layout: PhotoPlane): Boolean =
        !early && source === bitmap && !source.isRecycled &&
            generation == source.generationId && plane == layout

    companion object {
        fun make(bitmap: Bitmap, stage: PhotoPlane, early: Boolean = false): GalleryBorder {
            val id = bitmap.generationId
            // Only provisional, out-of-photo fill uses a small texture. Both
            // draws use the full canonical photograph and identical transforms.
            val limit = if (early) 224f else 896f
            val v = stage.viewport
            val ratio = min(1f, limit/max(v.width,v.height))
            val w = (v.width*ratio).roundToInt().coerceAtLeast(1)
            val h = (v.height*ratio).roundToInt().coerceAtLeast(1)
            val sw = (stage.photo.width*ratio).roundToInt().coerceIn(1,w)
            val sh = (stage.photo.height*ratio).roundToInt().coerceIn(1,h)
            val small = Bitmap.createScaledBitmap(bitmap,sw,sh,true)
            val pixels = IntArray(sw*sh)
            small.getPixels(pixels,0,sw,0,0,sw,sh)
            if (small !== bitmap) small.recycle()
            val colors = EdgeField(pixels,sw,sh).raster(stage,w,h)
            val edges = Bitmap.createBitmap(colors,w,h,Bitmap.Config.ARGB_8888)
            check(id == bitmap.generationId)
            return GalleryBorder(bitmap,stage,edges,id,early)
        }
    }
}

/** The same frozen scene is used for preview, wait, refraction, wave and fleck colors. */
internal class ScanPlate private constructor(
    val stage: ScanProjection, private val edges: Bitmap, val frozen: Bitmap,
) {
    fun draw(canvas: Canvas, bitmap: Bitmap, dst: Rect = stage.photo) {
        // R25.2: no synthesized edge pixels / blurred photo copies around the clean original.
        // The existing Aqua plate behind this layer owns every area outside the real photo.
        val paint = Paint(Paint.FILTER_BITMAP_FLAG)
        val rect = RectF(dst.left,dst.top,dst.right,dst.bottom)
        if (stage.protection == null || dst.bottom <= stage.fadeStart) {
            canvas.drawBitmap(bitmap,null,rect,paint)
            return
        }
        val save = canvas.saveLayer(rect, null)
        canvas.drawBitmap(bitmap,null,rect,paint)
        paint.shader = LinearGradient(0f,stage.fadeStart,0f,stage.fadeEnd,IntArray(33) {
            (255*stage.opacity(stage.fadeStart+(stage.fadeEnd-stage.fadeStart)*it/32)).roundToInt() shl 24
        },null,Shader.TileMode.CLAMP)
        paint.xfermode = PorterDuffXfermode(PorterDuff.Mode.DST_IN)
        canvas.drawRect(rect,paint)
        canvas.restoreToCount(save)
    }

    // A retry may rebind only the immutable pre-inference pixels. Never carry a mask, ROI or wave.
    fun retry(owner: ScanOwner): ScanPlate? {
        val prior = stage.owner
        if (prior.image != owner.image || prior.sha != owner.sha || prior.version != owner.version ||
            stage.protection != null) return null
        val next = ScanProjection.create(owner,stage.viewport,stage.sourceWidth,stage.sourceHeight)
        return ScanPlate(next,edges,frozen)
    }

    companion object {
        fun prepare(stage: ScanProjection, bitmap: Bitmap, ready: GalleryBorder? = null): ScanPlate {
            val v = stage.viewport
            // R25.2: do not synthesize or retain a blurred edge fill bitmap; keep a 1x1 inert
            // placeholder for binary/source compatibility while all real pixels stay in the photo.
            val edges = Bitmap.createBitmap(1, 1, Bitmap.Config.ARGB_8888)
            val w = (v.width * minOf(1f, 896f / max(v.width, v.height))).toInt().coerceAtLeast(1)
            val h = (v.height * minOf(1f, 896f / max(v.width, v.height))).toInt().coerceAtLeast(1)
            val surface = Bitmap.createBitmap(w,h,Bitmap.Config.ARGB_8888)
            val plate = ScanPlate(stage,edges,surface)
            val canvas = Canvas(surface)
            val bg = SharedAquaGlassPlate.current()?.asAndroidBitmap()
            if (bg != null) {
                val scale = max(w.toFloat()/bg.width,h.toFloat()/bg.height)
                val x = (w-bg.width*scale)/2
                val y = (h-bg.height*scale)/2
                canvas.drawBitmap(bg,null,RectF(x,y,w-x,h-y),Paint(Paint.FILTER_BITMAP_FLAG))
            } else canvas.drawColor(0xffe3fff8.toInt())
            canvas.scale(w/v.width,h/v.height)
            plate.draw(canvas,bitmap)
            return plate
        }
    }
}
