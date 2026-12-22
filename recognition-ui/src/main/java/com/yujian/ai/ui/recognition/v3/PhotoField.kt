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
        for (y in 0 until height) {
            val row = IntArray(3)
            for (x in 0 until width) {
                val color = pixels[y*width+x]
                val i = (y+1)*stride+x+1
                for (c in 0..2) {
                    row[c] += color ushr (8*c) and 255
                    sum[c][i] = sum[c][i-stride]+row[c]
                }
            }
        }
    }

    private fun average(c: Int,x: Int,y: Int,rx: Int,ry: Int): Float {
        val left = max(0,x-rx)
        val right = min(width,x+rx+1)
        val top = max(0,y-ry)
        val bottom = min(height,y+ry+1)
        val s = sum[c]
        return (s[bottom*stride+right] - s[bottom*stride+left] - s[top*stride+right] +
            s[top*stride+left]).toFloat()/((right-left)*(bottom-top))
    }

    fun sample(stage: ScanProjection,x: Float,y: Float): Int {
        val box = stage.photo
        val px = x.coerceIn(box.left,box.right)
        val py = y.coerceIn(box.top,box.bottom)
        val d = hypot(x-px,y-py)/stage.unit
        if (d == 0f && minOf(px-box.left,box.right-px,py-box.top,box.bottom-py) > 3*stage.unit) return 0
        if (y >= stage.fadeEnd) return 0
        val sx = ((px-box.left)/box.width*width).toInt().coerceIn(0,width-1)
        val sy = ((py-box.top)/box.height*height).toInt().coerceIn(0,height-1)
        val rx = (min(205f,d*.84f)*width*stage.unit/box.width).roundToInt()
        val ry = (min(121f,d*.55f)*height*stage.unit/box.height).roundToInt()
        val wide = box.height < stage.viewport.height*410/935
        fun ease(length: Float): Float {
            val t = (d/length).coerceIn(0f,1f)
            return t*t*(3-2*t)
        }
        val detail = 1 - ease(if (wide) 104f else 156f)*(if (y < box.top) .78f else .87f)
        val glow = 1 - ease(if (wide) 50f else 45f)*(if (wide) .28f else .16f)
        var color = (255*stage.opacity(y)*detail*glow).roundToInt() shl 24
        for (c in 0..2) {
            val value = average(c,sx,sy,rx,ry)*.54f + average(c,sx,sy,rx*3/5,ry*3/5)*.46f
            color = color or (value.roundToInt().coerceIn(0,255) shl (8*c))
        }
        return color
    }
}

/** The same frozen scene is used for preview, wait, refraction, wave and fleck colors. */
internal class ScanPlate private constructor(
    val stage: ScanProjection, private val edges: Bitmap, val frozen: Bitmap,
) {
    fun draw(canvas: Canvas, bitmap: Bitmap, dst: Rect = stage.photo) {
        val v = stage.viewport
        val paint = Paint(Paint.FILTER_BITMAP_FLAG)
        canvas.drawBitmap(edges,null,RectF(0f,0f,v.width,v.height),paint)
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
        fun prepare(stage: ScanProjection, bitmap: Bitmap): ScanPlate {
            val v = stage.viewport
            val ratio = min(1f, 896f/max(v.width,v.height))
            val w = (v.width*ratio).roundToInt().coerceAtLeast(1)
            val h = (v.height*ratio).roundToInt().coerceAtLeast(1)
            val sw = (stage.photo.width*ratio).roundToInt().coerceIn(1,w)
            val sh = (stage.photo.height*ratio).roundToInt().coerceIn(1,h)
            val small = Bitmap.createScaledBitmap(bitmap,sw,sh,true)
            val pixels = IntArray(sw*sh)
            small.getPixels(pixels,0,sw,0,0,sw,sh)
            if (small !== bitmap) small.recycle()
            val field = EdgeField(pixels,sw,sh)
            val colors = IntArray(w*h)
            for (y in 0 until h) {
                val py = (y+.5f)*v.height/h
                if (py > stage.fadeEnd) break
                for (x in 0 until w) colors[y*w+x] = field.sample(stage,(x+.5f)*v.width/w,py)
            }
            val edges = Bitmap.createBitmap(colors,w,h,Bitmap.Config.ARGB_8888)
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
