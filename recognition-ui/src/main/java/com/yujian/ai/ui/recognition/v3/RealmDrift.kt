package com.yujian.ai.ui.recognition.v3

import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.RectF
import androidx.compose.ui.geometry.Offset
import kotlin.math.*

/** Bounded strip deformation for a verified body when the perspective mesh is unavailable.
 * A line without heading bends both ends equally. The current has no anatomical direction. */
internal class RealmDrift {
    private val vertices = FloatArray((N+1)*(N+1)*2)
    private val paint = Paint(Paint.ANTI_ALIAS_FLAG or Paint.FILTER_BITMAP_FLAG)

    fun draw(c: Canvas, image: Bitmap, box: RectF, base: RealmBase, seconds: Float) {
        val u = base.head ?: base.line
        val span = abs(u.x)*box.width()+abs(u.y)*box.height()
        if (span < 2f) return
        val room = minOf(box.left, box.top, c.width-box.right, c.height-box.bottom)
        val amp = minOf(span*.023f, min(box.width(),box.height())*.09f)
        val reach=(room-amp).coerceIn(0f,span*.14f)
        val flow = if (base.head == null) Offset(sin(seconds*.68f), .25f*sin(seconds*1.36f))
            else u*(1f-exp(-seconds*.65f))
        val shift=flow*reach
        var i=0
        for (y in 0..N) for (x in 0..N) {
            val px = box.left + box.width()*x/N
            val py = box.top + box.height()*y/N
            val position = ((px-box.centerX())*u.x+(py-box.centerY())*u.y)*2f/span
            val edge = minOf(px,py,c.width-px,c.height-py).coerceAtLeast(0f)
            val wave = bend(seconds,position,base.head!=null)*min(amp,edge)
            vertices[i++] = px-u.y*wave+shift.x
            vertices[i++] = py+u.x*wave+shift.y
        }
        c.drawBitmapMesh(image,N,N,vertices,0,null,0,paint)
    }

    companion object {
        const val N = 24
        fun bend(seconds: Float, position: Float, oriented: Boolean): Float {
            val tail = if (oriented) (1f-position)*.5f else abs(position)
            return min(1f,seconds*3f)*(.08f+.92f*tail*tail)*sin(seconds*5.5f-3.6f*tail)
        }
    }
}
