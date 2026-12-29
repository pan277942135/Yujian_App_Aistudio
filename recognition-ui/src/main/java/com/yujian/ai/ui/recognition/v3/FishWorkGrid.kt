package com.yujian.ai.ui.recognition.v3

import android.graphics.Bitmap
import kotlin.math.ceil
import kotlin.math.floor
import kotlin.math.max
import kotlin.math.min

/** Only intermediate images use this grid. The archived cutout and approved endpoint
 * stay in upright source pixels, so a cold read never needs to guess a stored scale. */
internal class FishWorkGrid private constructor(
    val sourceWidth: Int, val sourceHeight: Int, val width: Int, val height: Int, val blur: Int
) {
    val scaled get() = width != sourceWidth || height != sourceHeight
    val xPitch = sourceWidth.toFloat() / width
    val yPitch = sourceHeight.toFloat() / height
    val pitch = min(xPitch, yPitch)
    val peakBytes = width.toLong()*height*88 + (width+blur.toLong())*(height+blur.toLong())*8 +
        sourceWidth.toLong()*sourceHeight*8 + sourceWidth*8L

    // Work and source coordinates denote pixel indices, including exterior probes.
    private fun center(i: Int, from: Int, to: Int) = floor((i+.5)*to/from).toInt()
    fun sourceX(x: Int) = center(x,width,sourceWidth)
    fun sourceY(y: Int) = center(y,height,sourceHeight)
    fun workX(x: Int) = center(x,sourceWidth,width)
    fun workY(y: Int) = center(y,sourceHeight,height)

    fun sample(bitmap: Bitmap, left: Int = 0, top: Int = 0): IntArray {
        require(left >= 0 && top >= 0 && left <= bitmap.width-sourceWidth && top <= bitmap.height-sourceHeight)
        val pixels = IntArray(width*height)
        if (!scaled) {
            bitmap.getPixels(pixels,0,width,left,top,width,height)
        } else {
            val row = IntArray(sourceWidth)
            for (y in 0 until height) {
                bitmap.getPixels(row,0,sourceWidth,left,top+sourceY(y),sourceWidth,1)
                for (x in 0 until width) pixels[y*width+x] = row[sourceX(x)]
            }
        }
        return pixels
    }

    fun sampleBitmap(bitmap: Bitmap): Bitmap {
        require(bitmap.width == sourceWidth && bitmap.height == sourceHeight)
        return if (scaled) Bitmap.createBitmap(sample(bitmap),width,height,Bitmap.Config.ARGB_8888) else bitmap
    }

    // Transfer approved differences only. Undisturbed fin edges keep the native M0 alpha.
    fun applyRow(row: IntArray, y: Int, before: IntArray, after: IntArray) {
        val offset = workY(y)*width
        for (x in row.indices) {
            val k = offset+workX(x)
            if (before[k] != after[k]) row[x] = after[k]
        }
    }

    fun endpoint(raw: Bitmap, before: IntArray, after: IntArray, options: V131Options,
                 expired: ()->Boolean): Bitmap? {
        if (!scaled) return V131Surface.body(after,width,height,options)
        if (before.contentEquals(after) && options.style != V131Style.SUN) return raw
        val out = Bitmap.createBitmap(sourceWidth,sourceHeight,Bitmap.Config.ARGB_8888)
        val row = IntArray(sourceWidth)
        for (y in 0 until sourceHeight) {
            if (y%32==0 && expired()) { out.recycle(); return null }
            raw.getPixels(row,0,sourceWidth,0,y,sourceWidth,1)
            applyRow(row,y,before,after)
            V131Surface.illuminate(row,sourceWidth,sourceHeight,options,y)
            out.setPixels(row,0,sourceWidth,0,y,sourceWidth,1)
        }
        return out
    }

    /** Review only the delivered copy. The edit grid is never evidence that a
     * native fin edge or cleaned contact actually survived the final transfer. */
    fun acceptsEndpoint(image:Bitmap,before:IntArray,after:IntArray,contact:Contact?,
                        expired:()->Boolean):Boolean {
        if (image.width!=sourceWidth || image.height!=sourceHeight || image.isRecycled ||
            before.size!=width*height || after.size!=before.size ||
            contact!=null && contact.mask.size!=before.size) return false
        val row=IntArray(sourceWidth)
        for (y in 0 until sourceHeight) {
            if (y%32==0 && expired()) return false
            val work=workY(y)
            val centerRow=sourceY(work)==y
            val offset=work*width
            image.getPixels(row,0,sourceWidth,0,y,sourceWidth,1)
            for (x in row.indices) {
                val u=workX(x)
                val i=offset+u
                val edited=before[i]!=after[i]
                if (!edited && (!centerRow || sourceX(u)!=x)) continue
                val actual=row[x]
                if (actual ushr 24!=after[i] ushr 24) return false
                if (contact!=null && contact.mask[i] && before[i]<0 && actual<0 &&
                    (actual==before[i] || Contact.skin(actual))) return false
            }
        }
        return true
    }

    companion object {
        const val PIXELS = 380_000L
        const val PADDED = 600_000L
        // Includes a full-resolution RGBA endpoint and its lossless encoding staging.
        const val MAX_SOURCE = 8_000_000L
        fun choose(w: Int,h: Int,sourceBlur: Float,forMotion:Boolean=false): FishWorkGrid? {
            if (w <= 0 || h <= 0 || w.toLong()*h > MAX_SOURCE ||
                !sourceBlur.isFinite() || sourceBlur < 0) return null
            val longest = max(w,h)
            fun size(scale: Double): FishWorkGrid? {
                val x = floor(w*scale).toInt()
                val y = floor(h*scale).toInt()
                if (x.toLong()*y > PIXELS) return null
                val margin = ceil(sourceBlur.toDouble()*max(x.toDouble()/w,y.toDouble()/h)).toInt()
                if ((x+margin.toLong())*(y+margin.toLong()) > PADDED) return null
                return FishWorkGrid(w,h,x,y,margin)
            }
            var result = size(1.0)
            if (result == null) {
                var low = 0.0
                var high = 1.0
                repeat(48) {
                    val mid = (low+high)*.5
                    if (size(mid)==null) high=mid else low=mid
                }
                result = size(low)
            }
            return result?.takeIf { min(it.width,it.height)>=(if (forMotion) 1 else 24) && longest<=16384 }
        }
        fun forSpec(s: RealmSpec) = choose(s.cut.width.toInt(),s.cut.height.toInt(),24*s.unit/s.rawScale,forMotion=true)
    }
}
