package com.yujian.ai.ui.recognition.v3

import android.graphics.Bitmap
import android.graphics.BitmapShader
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.LinearGradient
import android.graphics.Matrix
import android.graphics.PorterDuff
import android.graphics.PorterDuffXfermode
import android.graphics.Shader
import androidx.compose.ui.geometry.Offset
import com.yujian.ai.recognition.ui.BuildConfig
import java.util.concurrent.atomic.AtomicLong
import kotlin.math.*

internal data class SwimRig(val body:PondBody, val texture:Bitmap, val slender:Boolean, val visible:Double)

// The neutral sheet of the shader at zero optical gain, including the entry rotation.
private fun project(j:Joint, f:PondFrame, body:PondBody, height:Double=0.0):Offset {
    val p=f.pose
    val x=j.x-height*cos(j.a)*sin(j.b)
    val y=j.y+height*cos(j.b)
    val z=j.z-height*sin(j.a)*sin(j.b)
    val a=body.rotation*(1-f.blend)
    val v=y*cos(p.tilt)+z*sin(p.tilt)
    val k=f.widthPx/420.0
    return Offset((k*body.mirror(p.x+(x*cos(a)-v*sin(a))*p.w)).toFloat(),
        (k*(p.y+(v*cos(a)+x*sin(a))*p.w)).toFloat())
}

internal data class SwimProjection(val head:Offset,val center:Offset,val tail:Offset) {
    fun matches(other:SwimProjection) = (head-other.head).getDistance()<=2 &&
        (center-other.center).getDistance()<=2 && (tail-other.tail).getDistance()<=2
    companion object {
        fun capture(s:PondSpine,f:PondFrame,b:PondBody) = SwimProjection(
            project(s.joints[0],f,b),project(s.joints[43],f,b),project(s.joints[96],f,b))
    }
}

/** Uses the same fitted camera UVs and stations as GL. No per-frame readback or new bitmap. */
internal class SwimSheet(private val rig:SwimRig) {
    private val body=rig.body
    private val spine=PondSpine()
    private val xy=FloatArray(97*49*2)
    private val uv=FloatArray(xy.size)
    private val paint=Paint(Paint.ANTI_ALIAS_FLAG or Paint.FILTER_BITMAP_FLAG).apply {
        shader=BitmapShader(rig.texture,Shader.TileMode.CLAMP,Shader.TileMode.CLAMP)
    }
    init {
        for(i in 0 until 97*49) {
            uv[2*i]=body.vertices[8*i+4]*rig.texture.width
            uv[2*i+1]=body.vertices[8*i+5]*rig.texture.height
        }
    }
    fun update(f:PondFrame):SwimProjection {
        spine.update(f.pose,f.blend)
        for(i in 0..96) {
            val j=spine.joints[i]
            val origin=project(j,f,body)
            val vertical=project(j,f,body,1.0)-origin
            for(row in 0..48) {
                val index=i*49+row
                val h=body.vertices[index*8+6]
                xy[2*index]=origin.x+h*vertical.x
                xy[2*index+1]=origin.y+h*vertical.y
            }
        }
        return SwimProjection.capture(spine,f,body)
    }
    private val fadeMatrix=Matrix()
    private val fade=Paint().apply {
        val samples=IntArray(17) { (255*pondEase(0.0,1.0,it/16.0)).roundToInt() shl 24 }
        shader=LinearGradient(0f,0f,0f,1f,samples,null,Shader.TileMode.CLAMP)
        xfermode=PorterDuffXfermode(PorterDuff.Mode.DST_OUT)
    }

    // Match sea's lower smoothstep. Only mask this layer, preserving the existing
    // title, waterline and form underneath, including during a partial collapse.
    fun water(canvas:Canvas,w:Float,h:Float,d:Float,draw:()->Unit) {
        if(d>=1f) return draw()
        val mark=canvas.saveLayer(0f,0f,w,h,null)
        try {
            draw()
            fadeMatrix.setScale(1f,h*.29f)
            fadeMatrix.postTranslate(0f,h*.71f)
            requireNotNull(fade.shader).setLocalMatrix(fadeMatrix)
            fade.alpha=((1-d)*255).roundToInt()
            canvas.drawRect(0f,0f,w,h,fade)
        } finally { canvas.restoreToCount(mark) }
    }

    private val ring=Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color=0xffc8fffa.toInt()
        style=Paint.Style.STROKE
    }
    var lastDrawn:PondFrame?=null
        private set
    fun draw(canvas:Canvas,f:PondFrame) {
        lastDrawn=f
        canvas.drawVertices(Canvas.VertexMode.TRIANGLES,xy.size,xy,0,uv,0,null,0,
            body.indices,0,96*48*6,paint)
        // The same hit times and centers as the GL drop pass, also when GL never starts.
        val hit=f.call ?: return
        val scale=f.widthPx/420f
        ring.strokeWidth=scale
        for(i in 0..2) {
            val u=(f.t-hit.t-i*.13)/1.48
            if(u !in 0.0..1.0) continue
            ring.alpha=(214*(1-u)).toInt()
            canvas.drawCircle(hit.x.toFloat()*scale,hit.y.toFloat()*scale,(2+90*u).toFloat()*scale,ring)
        }
    }
}

// Estimate the display horizon in *active pose time*. Never add wall time from a
// paused window. Only the hidden first buffer may target a future patrol sample.
internal class FirstDisplay {
    private var latency=0.0
    fun observe(seconds:Double) {
        if(seconds>0.0) latency=seconds.coerceAtMost(.378)
    }
    fun lead(f:PondFrame):Double {
        if(f.t<POND_APPROACH_SECONDS || f.home!=null || f.call!=null ||
            (f.d!=0.0 && f.d!=1.0) || latency<=.126) return 0.0
        return latency
    }
}

internal fun firstLatchMatches(current:PondFrame,buffer:PondFrame,lastDrawn:PondFrame?=null):Boolean {
    if(lastDrawn!=null && lastDrawn.key==buffer.key && lastDrawn.viewport==buffer.viewport &&
        lastDrawn.t>buffer.t) return false
    if(current.key!=buffer.key || current.viewport!=buffer.viewport ||
        current.call!=buffer.call || current.t<buffer.t) return false
    if(current.home!=buffer.home || current.id<buffer.id) return false
    if(current.id==buffer.id) return current.t==buffer.t && current.d==buffer.d
    return buffer.t>=POND_APPROACH_SECONDS && current.t-buffer.t in 0.0..0.126 &&
        abs(current.d-buffer.d)<.002
}

internal object SwimTrace {
    private val counter=AtomicLong()
    fun next()=counter.incrementAndGet()
    fun event(f:PondFrame,epoch:Long,event:String,stamp:Long=0L) {
        if(!BuildConfig.DEBUG) return
        android.util.Log.d("Swim081","$event ${f.key} ${f.viewport} $epoch ${f.id} $stamp ${System.nanoTime()}")
    }
    fun handoff(f:PondFrame,now:PondFrame?,epoch:Long,reason:String) {
        if(!BuildConfig.DEBUG) return
        android.util.Log.d("Swim081","$reason ${f.key} ${f.viewport} $epoch ${f.id} "+
            "${f.sampledAt} ${f.t} ${now?.t} ${now?.id} ${System.nanoTime()}")
    }
    fun pose(page:SwimPage,f:PondFrame,b:PondBody,q:SwimProjection?) {
        if(!BuildConfig.DEBUG) return
        val p=f.pose
        android.util.Log.d("Swim081","pose ${f.key} ${f.viewport} $page ${f.id} ${f.t} ${f.widthPx} ${f.heightPx} "+
            "${b.mirror(p.x)} ${p.y} ${p.w} ${p.angle} ${p.yaw} ${p.phase} ${1-p.z} ${f.d} ${f.home} "+
            "${q?.head?.x} ${q?.head?.y} ${q?.tail?.x} ${q?.tail?.y}")
    }
}

/** A submitted result frame, in local pixels of the displayed hero, never photo space. */
class PondDeparture internal constructor(
    internal val head: Offset, internal val tail: Offset, internal val center: Offset,
    internal val phase: Float, internal val width: Int,
) {
    // Screen-space direction of the submitted frame. Never infer anatomy here.
    val rightward: Boolean get() = head.x > tail.x

    data class HoldRegion(val x:Float,val y:Float,val radius:Float)

    fun holdRegion(left:Float,top:Float):HoldRegion {
        val midpoint=(head+tail)*.5f
        val reach=max((head-midpoint).getDistance(),(center-midpoint).getDistance())
        return HoldRegion(left+midpoint.x,top+midpoint.y,max(1f,reach*1.84f))
    }

    // Station 43 is the real trunk, not the midpoint of a straightened fish.
    // Fit a quadratic through the three submitted joints, in viewport pixels.
    internal fun station(u: Float): Offset {
        val trunk = 43f / 96f
        val sag = center - (head + (tail-head)*trunk)
        return head + (tail-head)*u + sag*(u*(1f-u)/(trunk*(1f-trunk)))
    }

    fun join(target: HomePose, left: Float, top: Float, scale: Float): HomePose {
        val dx = (tail.x - head.x) / scale
        val dy = (tail.y - head.y) / scale
        val span = hypot(dx, dy)
        val progress = RealmMotion.sm(.36f, 1.68f, target.t + 4.8f)
        if (progress >= 1f || span < 1f) return target
        val remaining = 1f - progress
        val facing = if (dx < 0f) PI.toFloat() else 0f
        val pitch = atan2(if (dx < 0f) -dy else dy, abs(dx)) * 180f / PI.toFloat()
        val delta = phase + (target.t + 4.44f) * 6.55f - target.phase
        fun from(a:Float, b:Float) = a + (b-a)*progress
        return target.copy(
            x = from((left + (head.x + tail.x) * .5f) / scale, target.x),
            y = from((top + (head.y + tail.y) * .5f) / scale, target.y),
            w = from(span, target.w),
            angle = from(pitch, target.angle), yaw = from(facing, target.yaw),
            phase = target.phase + atan2(sin(delta),cos(delta))*remaining,
            amp = target.amp * progress, bank = target.bank * progress,
            bend = target.bend * progress, arch = target.arch * progress,
            kick = target.kick * progress, twist = target.twist * progress,
        )
    }
}
