package com.yujian.ai.ui.recognition.v3

import android.graphics.Bitmap
import kotlin.math.*

/** Source-space optical edge. Transparent padding preserves the true crop and all interior samples. */
internal class RealmTrim(val image: Bitmap, val pad: Int) {
    companion object {
        fun create(input: Bitmap, mode: String): RealmTrim? {
            if (mode !in setOf("B","C") || input.width.toLong()*input.height > 380000) return null
            val glass = mode == "B"
            val length = max(input.width, input.height)
            val radius = if (glass) (.011f*length).coerceIn(5f,15f) else (.009f*length).coerceIn(3f,11f)
            val pad = ceil(radius).toInt()+2
            val w = input.width+pad*2
            val h = input.height+pad*2
            val buf = IntArray(w*h)
            input.getPixels(buf,pad*w+pad,w,0,0,input.width,input.height)
            val distance = IntArray(buf.size) { if (buf[it] < 0) 0 else 1000 }
            for (y in 1 until h-1) for (x in 1 until w-1) {
                val i = y*w+x
                if (distance[i]==0) continue
                distance[i] = minOf(distance[i], min(distance[i-1],distance[i-w])+3,
                    min(distance[i-w-1],distance[i-w+1])+4)
            }
            for (y in h-2 downTo 1) for (x in w-2 downTo 1) {
                val i = y*w+x
                if (distance[i]==0) continue
                distance[i] = minOf(distance[i], min(distance[i+1],distance[i+w])+3,
                    min(distance[i+w-1],distance[i+w+1])+4)
            }
            for (i in buf.indices) {
                if (buf[i] ushr 24 != 0) {
                    buf[i]=0
                    continue
                }
                buf[i] = 0
                val d = distance[i]/3f
                if (d > radius+.5f || i < w || i >= buf.size-w) continue
                val cover = (radius+.5f-d).coerceIn(0f,1f)
                val facing = ((distance[i+1]-distance[i-1]+distance[i+w]-distance[i-w])/12f).coerceIn(-1f,1f)
                val alpha = if (glass) .11f + (.48f-.22f*facing)*max(
                    (1-abs(d-radius+1f)/1.7f).coerceAtLeast(0f),
                    (1-abs(d-1f)/1.6f).coerceAtLeast(0f)
                ) else .88f-.08f*facing
                buf[i] = ((255*alpha*cover).roundToInt() shl 24) or
                    (if (!glass) 0xfff6e4 else if (facing < 0) 0xf2ffff else 0x86c8cb)
            }
            return RealmTrim(Bitmap.createBitmap(buf,w,h,Bitmap.Config.ARGB_8888),pad)
        }
    }
}
