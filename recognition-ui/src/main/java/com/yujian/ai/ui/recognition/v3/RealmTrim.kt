package com.yujian.ai.ui.recognition.v3

import android.graphics.Bitmap
import kotlin.math.*

/** Source-space optical edge. Transparent padding preserves the true crop and all interior samples. */
internal class RealmTrim(val image: Bitmap, val pad: Int) {
    companion object {
        fun create(input: Bitmap, mode: String, tail: Float = 0f): RealmTrim? {
            val config=V131Options.parse(mode)
            val style=config?.style
            if(config!=null && (config.strength==0 || style==V131Style.ORIGINAL || style==V131Style.SUN)) return null
            if ((config==null && mode !in setOf("B","C")) || input.width.toLong()*input.height > 380000) return null
            val glass = mode == "B"
            val length = max(input.width, input.height)
            val radius = if(style!=null) when(style) {
                V131Style.STICKER -> (.014f*length).coerceIn(4f,14f)
                V131Style.GLASS -> (.012f*length).coerceIn(5f,14f)
                else -> (.005f*length).coerceIn(2f,7f)
            } else if (glass) (.011f*length).coerceIn(5f,15f) else (.009f*length).coerceIn(3f,11f)
            val pad = ceil(radius).toInt()+2
            val w = input.width+pad*2
            val h = input.height+pad*2
            if (w.toLong()*h>600000L) return null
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
            val source=if(style==V131Style.GLASS) buf.clone() else null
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
                if (style!=null) {
                    val along=if(w>h) (i%w).toFloat()/w else (i/w).toFloat()/h
                    val taper=if(style in setOf(V131Style.GOLD,V131Style.FADE))
                        1f-.55f*max(0f,tail*(along-.5f)*2f) else 1f
                    val depth=d/(radius*taper)
                    if(depth>1f) continue
                    var at=i
                    if(source!=null) for(step in 0..pad) {
                        if(distance[at]==0 || at<w || at>=buf.size-w) break
                        at=intArrayOf(at-1,at+1,at-w,at+w).minBy { distance[it] }
                    }
                    val c=V131Surface.edge(style,facing,depth,along,source?.get(at) ?: 0)
                    buf[i]=(((c ushr 24)*cover).roundToInt() shl 24) or (c and 0xffffff)
                    continue
                }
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
