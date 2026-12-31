package com.yujian.ai.ui.recognition.v3

import android.graphics.*
import android.os.Build
import androidx.compose.ui.geometry.Offset
import com.yujian.ai.ui.recognition.v3.Shutter06Motion as Motion
import kotlin.math.*

/** Only the moving crests may replace pixels. A missing input leaves the existing water intact. */
internal class Shutter06Water {
    val radii=FloatArray(4)
    val gains=FloatArray(4)
    private val paint=Paint(Paint.ANTI_ALIAS_FLAG or Paint.FILTER_BITMAP_FLAG)
    private val matrix=Matrix()
    private val shell=RectF()
    private val cut=Path()
    private val contact=RadialGradient(0f,0f,1f,0xff003137.toInt(),0x00003137,Shader.TileMode.CLAMP)
    private val gleam=RadialGradient(0f,0f,1f,0xff93fff8.toInt(),0x0093fff8,Shader.TileMode.CLAMP)
    private var texture: Bitmap?=null
    private var sampler: BitmapShader?=null
    private val lens by lazy {
        if(Build.VERSION.SDK_INT>=33) runCatching { RuntimeShader(WAVE) }.getOrNull() else null
    }

    fun refract(c: Canvas, at: Offset, unit: Float, age: Float, f: Float, plate: Bitmap?,
                sx: Float, sy: Float, dx: Float, dy: Float, bright: Boolean): Boolean {
        Motion.waves(age,f,radii,gains)
        if (Build.VERSION.SDK_INT<33 || !c.isHardwareAccelerated || plate==null || plate.isRecycled ||
            !sx.isFinite() || !sy.isFinite() || sx<=0 || sy<=0 || !dx.isFinite() || !dy.isFinite() ||
            unit<=0 || gains.all { it<=0f }) return false
        val shader=lens ?: return false
        if(texture!==plate) {
            sampler=BitmapShader(plate,Shader.TileMode.CLAMP,Shader.TileMode.CLAMP)
            texture=plate
        }
        matrix.setScale(sx,sy)
        matrix.postTranslate(dx,dy)
        sampler!!.setLocalMatrix(matrix)
        shader.setInputShader("bed",sampler!!)
        val y=at.y+80*unit
        shader.setFloatUniform("origin",at.x,y,unit,(age%2400f)*.003f)
        shader.setFloatUniform("radii",radii)
        shader.setFloatUniform("gain",gains)
        shader.setFloatUniform("bright",if(bright) 1f else 0f)
        paint.shader=shader
        paint.alpha=255
        val span=(radii.maxOrNull()!!+38)*unit
        c.drawRect(at.x-span,y-span*.21f,at.x+span,y+span*.21f,paint)
        paint.shader=null
        return true
    }

    // Canvas in shutter design units. The ring and camera share one texture and one pivot.
    fun crystal(c: Canvas, image: Bitmap?, age: Float, f: Float): Boolean {
        val v=Motion.breath(age)
        val scale=Motion.scale(age,f)
        c.save()
        c.translate(0f,88f)
        c.scale(136-12*v,(136-12*v)*.155f)
        paint.shader=contact
        paint.alpha=alpha((.53f-.11f*v)*(1-Motion.s(4380f,4760f,f)))
        c.drawCircle(0f,0f,1f,paint)
        paint.shader=gleam
        paint.alpha=alpha((.45f-.14f*v)*(1-Motion.s(4420f,5100f,f)))
        c.drawCircle(0f,.12f,.81f,paint)
        paint.shader=null
        c.restore()
        if(image==null || image.isRecycled || f>=4975) return false
        c.save()
        c.scale(scale,scale)
        shell.set(-80f,-80f,80f,80f)
        val rim=Motion.rim(f)
        if(f<=4340f) {
            paint.alpha=255
            c.drawBitmap(image,null,shell,paint)
        } else {
            if(rim>0f) {
                cut.rewind()
                cut.addCircle(0f,0f,81f,Path.Direction.CW)
                cut.addCircle(0f,0f,55f,Path.Direction.CCW)
                c.save()
                c.clipPath(cut)
                paint.alpha=alpha(rim)
                c.drawBitmap(image,null,shell,paint)
                c.restore()
            }
            val lift=Motion.lift(f)
            val shrink=1-.91f*lift
            if(f<4926) {
                c.save()
                c.translate(0f,-24*lift)
                c.scale(shrink,shrink)
                cut.rewind()
                cut.addCircle(0f,0f,56f,Path.Direction.CW)
                c.clipPath(cut)
                paint.alpha=alpha(Motion.core(f))
                c.drawBitmap(image,null,shell,paint)
                c.restore()
            }
            glow(c,0f,-24*lift,29f,Motion.focus(f))
            paint.color=0xffffedb2.toInt()
            paint.alpha=alpha(Motion.focus(f))
            c.drawCircle(0f,-24*lift,4f,paint)
        }
        if(f in 4080f..4530f) {
            val a=Motion.s(4080f,4140f,f)*(1-Motion.s(4320f,4530f,f))
            val sweep=180*Motion.s(4085f,4425f,f)
            shell.set(-73f,-73f,73f,73f)
            for(side in -1..1 step 2) {
                paint.style=Paint.Style.STROKE
                paint.color=if(side<0) 0xff62fff6.toInt() else 0xffffc650.toInt()
                paint.alpha=alpha(.8f*a)
                paint.strokeWidth=5f
                c.drawArc(shell,-90f,side*sweep,false,paint)
                paint.color=Color.WHITE
                paint.alpha=alpha(a)
                paint.strokeWidth=2f
                c.drawArc(shell,-90f,side*sweep,false,paint)
                paint.style=Paint.Style.FILL
                val t=(side*sweep-90)*Motion.TAU/360
                glow(c,73*cos(t),73*sin(t),38f,a)
            }
        }
        c.restore()
        return f<4926
    }
    fun glow(c: Canvas,x: Float,y: Float,r: Float,a: Float) {
        if(a<=0) return
        c.save()
        c.translate(x,y)
        c.scale(r,r)
        paint.shader=gleam
        paint.alpha=alpha(a)
        c.drawCircle(0f,0f,1f,paint)
        paint.shader=null
        c.restore()
    }

    private fun alpha(a: Float)=(255*a).roundToInt().coerceIn(0,255)
    private companion object {
        const val WAVE="""
uniform shader bed;
uniform float4 origin;
uniform float4 radii;
uniform float4 gain;
uniform float bright;
half4 main(float2 xy) {
    float2 p=(xy-origin.xy)/origin.z;
    p.y*=4.85;
    float r=max(.001,length(p));
    float d=r+1.85*sin(.038*p.x+.01649*p.y)+1.1*sin(.067*p.x-.0134*p.y);
    float4 a=d-radii;
    float4 b=clamp(a/27.,-1.,1.);
    float4 z=1.-b*b;
    float amp=dot(gain,b*z*z);
    float4 spec=max(float4(0.),1.-abs(a-3.)/6.);
    float h=dot(gain,spec*spec+.22*max(float4(0.),1.-abs(a+18.)/7.));
    float l=dot(gain,max(float4(0.),1.-abs(a+7.)/11.));
    if (abs(amp)+h+l<.001) return half4(0.);
    float4 src=bed.eval(xy+amp*float2(14.,11.)*origin.z*p/r);
    float q=min(1.,h)*(.66+.14*cos((p.x+309.)*.066+origin.w));
    float3 rgb=src.rgb*(1.-min(1.,l)*(.28+.04*bright))+q*float3(140.-54.*bright,145.,135.)/255.;
    return half4(min(rgb,float3(1.))*src.a,src.a);
}
"""
    }
}
