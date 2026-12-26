package com.yujian.ai.ui.recognition.v3

import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import kotlin.math.*

/** Signed silhouette evidence is independent of the dark pupil / bright iris test.
 * Conservative first implementation for straight, predominantly vertical subjects. */
internal object SwimEvidence {
    fun direction(p: BodyProfile, pixels: IntArray): Int {
        if (!p.vertical || p.length < 140 || p.thickness < 32 ||
            p.length !in 2*p.thickness..6*p.thickness || p.gaps().isNotEmpty()) return 0
        val mid = p.length/2
        val axis = (p.high[mid]+p.low[mid])/2
        for (x in p.length/6 until p.length*5/6) {
            if (p.protected(x) || abs(p.high[x]+p.low[x]-axis*2) > p.thickness/3) return 0
        }
        fun evidence(sign: Int): Boolean {
            fun x(f: Float) = ((if (sign>0) 1-f else f)*(p.length-1)).roundToInt()
            fun width(f: Float) = p.high[x(f)]-p.low[x(f)]+1
            if (width(.12f)<p.thickness*.6f || width(.83f)>p.thickness*.52f ||
                width(.94f)<width(.83f)*1.35f || width(.12f)<width(.83f)*1.5f) return false
            val r = max(2,p.thickness/16)
            fun luminance(i:Int,j:Int):Int {
                val c=pixels[p.index(i,j)]
                return if (c ushr 24 != 255) -1 else
                    ((c shr 16 and 255)+2*(c shr 8 and 255)+(c and 255))/4
            }
            for (i in min(x(.06f),x(.17f))..max(x(.06f),x(.17f))) {
                for (j in p.low[i]+r+1 until p.high[i]-r) {
                    val c=luminance(i,j)
                    if (c !in 0..55 || abs(j-axis)<r) continue
                    if (luminance(i+1,j) !in 0..65 || luminance(i-1,j) !in 0..65 ||
                        luminance(i,j-1) !in 0..65 || luminance(i,j+1) !in 0..65) continue
                    if (minOf(luminance(i+r,j),luminance(i-r,j),luminance(i,j+r),luminance(i,j-r))>c+68)
                        return true
                }
            }
            return false
        }
        val down=evidence(1)
        val up=evidence(-1)
        return if (down==up) 0 else if (down) 1 else -1
    }
}

/** Continuous row shear has positive Jacobian. No UV reversal, column cuts or per-frame clamping. */
internal class Swim private constructor(
    private val source: Rect, private val finish: Offset, private val bend: Float,
    private val ratio: Float, val route: String, val handoff: Float
) {
    private fun smooth(x:Float):Float {
        val f=x.coerceIn(0f,1f)
        return f*f*(3-2*f)
    }
    fun point(uv:Offset, base:Rect, time:Float, register:Float):Offset {
        val t = smooth((time-3980f)/(handoff-4110f))
        val start=source.center
        val scale=1f+(ratio-1f)*smooth((time-3860f)/620f)
        val tail=1-smooth(uv.y/.89f)
        val envelope=sin(PI.toFloat()*t)
        val wiggle=tail*tail*envelope*sin((time-3860f)/155f+uv.y*5f)*source.height*scale*.026f
        val pos=Offset(start.x+(finish.x-start.x)*t+bend*envelope*envelope+wiggle,
            start.y+(finish.y-start.y)*t)
        val moving=pos+Offset((uv.x-.5f)*source.width*scale,(uv.y-.5f)*source.height*scale)
        val home=base.topLeft+Offset(uv.x*base.width,uv.y*base.height)
        return moving+(home-moving)*smooth(register/220f)
    }

    companion object {
        fun plan(source:Rect, width:Float, titleTop:Float, route:String, handoff:Float):Swim? {
            if (source.height <= 0 || source.width <= 0 || width<=0f || handoff<5680f) return null
            val ratio=min(1f,width*.42f/source.height)
            val finish=Offset(width/2,titleTop-width*.08f-source.height*ratio/2)
            val dy=finish.y-source.center.y
            val bend = when(route) { "left" -> -1f; "center" -> 0f; "right" -> 1f; else -> return null } *
                min(width*.15f,dy*.2f)
            if (dy < width*.14f || dy > source.height*ratio*(handoff-4110f)/1000 ||
                abs(source.center.x-finish.x)>dy*.25f) return null
            val swim=Swim(source,finish,bend,ratio,route,handoff)
            for (i in 0..96) {
                val time=3860f+(handoff-3860f)*i/96
                for (j in 0..48) for (edge in 0..1) {
                    val q=swim.point(Offset(edge.toFloat(),j/48f),source,time,0f)
                    if (q.x !in width*.025f..width*.975f || q.y !in width*.08f..titleTop-width*.04f) return null
                }
            }
            return swim
        }
    }
}
