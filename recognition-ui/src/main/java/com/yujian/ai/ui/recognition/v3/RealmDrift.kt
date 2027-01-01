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
        val clip=c.clipBounds
        val width=clip.width().toFloat()
        val height=clip.height().toFloat()
        val span=base.visibleSpan*max(box.width(),box.height())
        if(span<2 || min(width,height)<4) return
        val intro=pondIntro(seconds.toDouble()).toFloat()
        val angle=base.turn ?: 0f
        val dirX=u.x*cos(angle)-u.y*sin(angle)
        val dirY=u.x*sin(angle)+u.y*cos(angle)
        val t=max(0f,seconds-POND_APPROACH_SECONDS.toFloat())
        val known=base.head!=null
        // Start on the long reach. Keep the first four seconds ahead of the
        // measured nose, then turn along the oval without reflecting pixels.
        val phase=(t-2f)*.38f
        // A disputed heading is not a license to tow a vertical body sideways.
        // Drift around the visible long axis, with symmetric deformation and no forced roll.
        val weak = if (!known) weakCurrent(u,t) else Offset.Zero
        val across=if(known) .17f*sin(phase) else weak.x
        val depth=if(known) -.07f*cos(phase) else weak.y
        val heading=if(known) atan2(.07f*sin(phase),.17f*cos(phase)) else 0f
        val theta=angle*intro+heading*pondEase(0.0,.65,t.toDouble()).toFloat()
        val target=if(min(box.width(),box.height())/span<.32f) .412f else .376f
        val goal=min(width*target/span,min(width,height)*.53f/hypot(box.width(),box.height()))
        val scale=1f+(goal-1f)*intro
        val margin=.545f*hypot(box.width(),box.height())*goal
        val band=min(width,max(0f,(height*.5f-margin)/.24f))
        val cx=box.centerX()+intro*(clip.exactCenterX()-box.centerX()+
            (if(known) dirX*across-dirY*depth else across)*width)
        val cy=box.centerY()+intro*(clip.top+height*.46f-box.centerY()+
            (if(known) dirY*across+dirX*depth else depth)*band)
        val co=cos(theta)
        val si=sin(theta)
        val amp=min(span*.031f,min(box.width(),box.height())*.11f)
        var i=0
        for (y in 0..N) for (x in 0..N) {
            val px=box.width()*(x.toFloat()/N-.5f)
            val py=box.height()*(y.toFloat()/N-.5f)
            val position=((px*u.x+py*u.y)*2f/span).coerceIn(-1f,1f)
            val wave=bend(seconds,position,known)*amp*intro
            val dx=px-u.y*wave
            val dy=py+u.x*wave
            vertices[i++]=cx+scale*(dx*co-dy*si)
            vertices[i++]=cy+scale*(dx*si+dy*co)
        }
        c.drawBitmapMesh(image,N,N,vertices,0,null,0,paint)
    }

    companion object {
        internal fun weakCurrent(axis: Offset, t: Float): Offset {
            val along = .112f * sin(.42f * t)
            val across = .016f * sin(.81f * t)
            return axis * along + Offset(-axis.y, axis.x) * across
        }

        const val N = 24
        fun bend(seconds: Float, position: Float, oriented: Boolean): Float {
            val tail = if (oriented) (1f-position)*.5f else abs(position)
            return min(1f,seconds*3f)*(.08f+.92f*tail*tail)*sin(seconds*5.5f-3.6f*tail)
        }
    }
}
