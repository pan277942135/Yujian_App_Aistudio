package com.yujian.ai.ui.recognition.v3

import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Paint
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import com.yujian.ai.ui.recognition.realm.RealmPairs
import kotlin.math.*

/** Transient maps of the approved endpoint only. Never passed to archive or result. */
internal class ScaleLight private constructor(
    val tip: Offset?, private val tint: Bitmap, private val high: Bitmap, private val rim: Bitmap,
    private val axis: Offset
) {
    private val paint = Paint(Paint.ANTI_ALIAS_FLAG or Paint.FILTER_BITMAP_FLAG)
    private val colors = IntArray(49*49)
    private val flat = FloatArray(17*17*2)
    private val stops = floatArrayOf(0f,.33f,.46f,.54f,.8f,1f)
    private val levels = floatArrayOf(.12f,.43f,.94f,.8f,.17f,.09f)

    fun draw(c: Canvas, base: Rect, s: Float, handoff: Float, path: Swim?, vertices: FloatArray) {
        val gain = TailWater.ease(3080f,3760f,s)*(1-TailWater.ease(handoff,handoff+200,s))
        if (gain <= 0) return
        val cols = path?.columns ?: 16
        val rows = path?.rows ?: 16
        val v = if (path==null) flat else vertices
        val center = .45f+.32f*sin(s*.00245f+.37f)
        var k = 0
        for (j in 0..rows) for (i in 0..cols) {
            val x = i.toFloat()/cols
            val y = j.toFloat()/rows
            if (path==null) {
                v[2*k]=base.left+x*base.width
                v[2*k+1]=base.top+y*base.height
            }
            val u = .5f-(x-.5f)*axis.x-(y-.5f)*axis.y
            val b = .5f+(y-.5f)*axis.x-(x-.5f)*axis.y
            val f = (.5f+((u-center)*.52f+(b-.67f)*.54f)/.562f).coerceIn(0f,1f)
            var z = 1
            while (stops[z]<f) z++
            val a = levels[z-1]+(levels[z]-levels[z-1])*(f-stops[z-1])/(stops[z]-stops[z-1])
            colors[k++] = ((255*a).roundToInt() shl 24) or 0xffffff
        }
        paint.alpha=(255*gain).roundToInt()
        c.drawBitmapMesh(tint,cols,rows,v,0,null,0,paint)
        paint.alpha=(255*.52f*gain).roundToInt()
        c.drawBitmapMesh(high,cols,rows,v,0,colors,0,paint)
        paint.alpha=(255*.50f*gain).roundToInt()
        c.drawBitmapMesh(rim,cols,rows,v,0,null,0,paint)
    }

    companion object {
        fun prepare(raw: Bitmap, shown: Bitmap, axis: Offset, water: RealmPairs.Water, expired: ()->Boolean): ScaleLight? {
            val w = raw.width
            val h = raw.height
            if (w.toLong()*h>FishWorkGrid.PIXELS || w!=shown.width || h!=shown.height || expired()) return null
            val origin=IntArray(w*h)
            val pixels=IntArray(w*h)
            raw.getPixels(origin,0,w,0,0,w,h)
            shown.getPixels(pixels,0,w,0,0,w,h)
            val tip=TailWater.tail(origin,pixels,w,h,axis)
            origin.fill(0)
            val edge=IntArray(w*h)
            val body=IntArray(w*h)
            val cool = if (water.scene.id=="r262_moon") .32f else .14f
            val lum=FloatArray(w*h) {
                val p=pixels[it]
                .21f*((p ushr 16) and 255)+.72f*((p ushr 8) and 255)+.07f*(p and 255)
            }
            val length=abs(axis.x)*w+abs(axis.y)*h
            for (y in 3 until h-3) {
                if (y%32==0 && expired()) return null
                for (x in 3 until w-3) {
                    val i=y*w+x
                    val a=pixels[i] ushr 24
                    if (a<85) continue
                    val u=.5f-((x-w*.5f)*axis.x+(y-h*.5f)*axis.y)/length
                    if (u<=.08f) continue
                    val d=lum[i]-.25f*(lum[i-2]+lum[i+2]+lum[i-2*w]+lum[i+2*w])
                    val protect=TailWater.ease(.08f,.21f,u)
                    val r=min(168f,max(0,a-(pixels[i-2*w] ushr 24))*.83f)*protect
                    origin[i]=(TailWater.ridge(d,a,u) shl 24) or 0xfffceb
                    edge[i]=(r.roundToInt() shl 24) or 0xfff9d1
                    val warm=.34f*(1-TailWater.ease(.12f,.43f,y.toFloat()/h))
                    val shade=cool+.22f*TailWater.ease(.55f,.79f,y.toFloat()/h)
                    fun channel(n:Int) = ((((water.warm ushr n) and 255)*warm+
                        ((water.cool ushr n) and 255)*shade)/(warm+shade)).roundToInt() shl n
                    body[i]=((a*protect*(warm+shade-warm*shade)).roundToInt() shl 24) or
                        channel(16) or channel(8) or channel(0)
                }
            }
            fun map(p:IntArray)=Bitmap.createBitmap(p,w,h,Bitmap.Config.ARGB_8888)
            return ScaleLight(tip,map(body),map(origin),map(edge),axis)
        }
    }
}
