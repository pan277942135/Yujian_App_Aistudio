package com.yujian.ai.ui.recognition.v3

import android.graphics.Bitmap
import kotlin.math.*

internal object V131Surface {
    fun body(pixels:IntArray,w:Int,h:Int,options:V131Options):Bitmap {
        illuminate(pixels,w,h,options,0)
        return Bitmap.createBitmap(pixels,w,h,Bitmap.Config.ARGB_8888)
    }

    fun illuminate(pixels:IntArray,w:Int,h:Int,options:V131Options,firstRow:Int) {
        if (options.style==V131Style.SUN && options.strength>0) {
            for(i in pixels.indices) {
                val c=pixels[i]
                if(c ushr 24==0) continue
                val u=(i%w+.5f)/w
                val v=(firstRow+i/w+.5f)/h
                val caustic=(sin(23*u+4*sin(9*v))+cos(19*v+3*sin(14*u))).toFloat()
                val light=(caustic*.5f).coerceAtLeast(0f).pow(3)*.22f*(1-v*.6f)*options.strength/100
                pixels[i]=(c and -0x1000000) or (BodyRepair.mix(c,0xfffff4bc.toInt(),light) and 0xffffff)
            }
        }
    }

    fun edge(style:V131Style, normal:Float, depth:Float, along:Float, sample:Int):Int {
        val light=(.5f-.5f*normal).coerceIn(0f,1f)
        val color=when(style) {
            V131Style.GOLD,V131Style.FADE -> BodyRepair.mix(0xffbd8742.toInt(),0xfffff2b8.toInt(),light)
            V131Style.GLASS -> BodyRepair.mix(sample,0xffc5f7ff.toInt(),.7f+.25f*light)
            V131Style.PEARL -> BodyRepair.mix(0xffeeeaff.toInt(),0xffc8b7eb.toInt(),
                .3f+.25f*sin(13*along+normal))
            V131Style.STICKER -> 0xfffff7e9.toInt()
            else -> return 0
        }
        val opacity=when(style) {
            V131Style.GLASS -> .19f+.48f*abs(2*depth-1f)
            V131Style.STICKER -> .94f
            V131Style.PEARL -> .52f+.23f*light
            else -> (.56f+.4f*light)*(1f-depth*.42f)
        }
        return ((opacity*255).roundToInt() shl 24) or (color and 0xffffff)
    }
}
