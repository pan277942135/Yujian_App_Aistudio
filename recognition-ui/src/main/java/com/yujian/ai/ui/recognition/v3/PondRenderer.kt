package com.yujian.ai.ui.recognition.v3

import android.graphics.Bitmap
import android.opengl.GLES20.*
import android.opengl.GLUtils
import java.nio.*
import kotlin.math.*

internal data class PondFrame(
    val start:PondStart, val t:Double, val d:Double, val home:Double?,
    val call:PondCall?, val height:Float, val limit:Float, val widthPx:Int, val heightPx:Int,
)

private fun buffer(count:Int)=ByteBuffer.allocateDirect(count*4).order(ByteOrder.nativeOrder()).asFloatBuffer()

private class PondProgram(vertex:String,fragment:String) {
    private val id=glCreateProgram()
    private val uniforms=HashMap<String,Int>()
    private val attributes=HashMap<String,Int>()
    init {
        val ok=IntArray(1)
        for ((type,src) in listOf(GL_VERTEX_SHADER to vertex,GL_FRAGMENT_SHADER to fragment)) {
            val shader=glCreateShader(type)
            glShaderSource(shader,src)
            glCompileShader(shader)
            glGetShaderiv(shader,GL_COMPILE_STATUS,ok,0)
            check(ok[0]!=0) { "SHADER" }
            glAttachShader(id,shader)
            glDeleteShader(shader)
        }
        glLinkProgram(id)
        glGetProgramiv(id,GL_LINK_STATUS,ok,0)
        check(ok[0]!=0) { "LINK" }
    }
    fun use()=glUseProgram(id)
    operator fun get(key:String)=uniforms.getOrPut(key) { glGetUniformLocation(id,key) }
    fun attr(key:String,buf:FloatBuffer,size:Int,stride:Int,start:Int) {
        val a=attributes.getOrPut(key) { glGetAttribLocation(id,key) }
        check(a>=0)
        buf.position(start)
        glEnableVertexAttribArray(a)
        glVertexAttribPointer(a,size,GL_FLOAT,false,stride*4,buf)
    }
    fun color(key:String,rgb:Int)=glUniform3f(get(key),(rgb shr 16 and 255)/255f,(rgb shr 8 and 255)/255f,(rgb and 255)/255f)
}

// Each renderer owns exactly one EGL context. No bitmap uploads after construction.
internal class PondRenderer(private val scene:PondScene) {
    private val body=scene.body
    private val fish=PondProgram(PondShaders.bodyVertex,PondShaders.bodyFragment)
    private val sea=PondProgram(PondShaders.plateVertex,PondShaders.plateFragment)
    private val light=PondProgram(PondShaders.sparkVertex,PondShaders.sparkFragment)
    private val quad=buffer(8).put(floatArrayOf(-1f,-1f,1f,-1f,-1f,1f,1f,1f))
    private val mesh=buffer(body.vertices.size).put(body.vertices)
    private val bones=buffer(body.stations.size*6)
    private val elements=ByteBuffer.allocateDirect(body.indices.size*2).order(ByteOrder.nativeOrder()).asShortBuffer()
        .apply { put(body.indices); rewind() }
    private val sparks=buffer(320*48)
    private val corners=floatArrayOf(-1f,-1f,1f,-1f,1f,1f,-1f,-1f,1f,1f,-1f,1f)
    private val spine=PondSpine()
    private val swim=PondSwim(scene.body.aspect)
    private val effects=PondEffects()
    private var lastPose:PondPose?=null
    private var departure:PondPose?=null
    private val textures=IntArray(3)
    init {
        glGenTextures(3,textures,0)
        fun upload(unit:Int,bitmap:Bitmap) {
            glActiveTexture(GL_TEXTURE0+unit)
            glBindTexture(GL_TEXTURE_2D,textures[unit])
            glTexParameteri(GL_TEXTURE_2D,GL_TEXTURE_MIN_FILTER,GL_LINEAR)
            glTexParameteri(GL_TEXTURE_2D,GL_TEXTURE_MAG_FILTER,GL_LINEAR)
            glTexParameteri(GL_TEXTURE_2D,GL_TEXTURE_WRAP_S,GL_CLAMP_TO_EDGE)
            glTexParameteri(GL_TEXTURE_2D,GL_TEXTURE_WRAP_T,GL_CLAMP_TO_EDGE)
            GLUtils.texImage2D(GL_TEXTURE_2D,0,bitmap,0)
            check(glGetError()==GL_NO_ERROR) { "TEXTURE" }
        }
        upload(0,scene.texture)
        upload(1,scene.front)
        if(!scene.brook) upload(2,scene.tall)
        glEnable(GL_BLEND)
        glBlendFunc(GL_ONE,GL_ONE_MINUS_SRC_ALPHA)
        glDepthFunc(GL_LESS)
        glClearColor(0f,0f,0f,0f)
    }

    private fun spark(x:Double,y:Double,r:Double,a:Double,ratio:Double=1.0,ring:Boolean=false) {
        if(a<=0 || sparks.remaining()<48) return
        for(i in 0..10 step 2) {
            sparks.put(x.toFloat()).put(y.toFloat()).put((2*r).toFloat()).put(a.toFloat())
            sparks.put(ratio.toFloat()).put(if(ring) 1f else 0f).put(corners[i]).put(corners[i+1])
        }
    }

    private fun flush(f:PondFrame) {
        val count=sparks.position()/8
        if(count==0) return
        light.use()
        glUniform2f(light["screen"],f.limit,1f)
        light.attr("point",sparks,4,8,0)
        light.attr("style",sparks,4,8,4)
        glDrawArrays(GL_TRIANGLES,0,count)
        sparks.clear()
    }

    private fun bubbles(f:PondFrame,k:Double) {
        val t=f.t
        for(i in 0..77) {
            val x=(i*139.41)%420
            val y=108+(i*73.91)%54
            spark(x,y,2.8+1.5*sin(i+t),.44*k*max(0.0,sin(2*t+i)),.35)
        }
        for(i in 0..64) {
            val x=(i*191.57)%420+5*sin(i+t*.54)
            val y=145+((i*.618+1-t*.017%1)%1)*(f.height-145)
            spark(x,y,1.5+i%4,.48*k*min(1.0,(f.height-y)/50))
        }
        for(i in 0..1) {
            val u=((t-.2-.16*i)/1.84).coerceIn(0.0,1.0)
            spark(body.mirror(f.start.x),f.start.y,20+207*u*(2-u),.63*sin(PI*u)*(1-u)*k,.26,true)
        }
        for(o in effects.ripples) {
            val u=(t-o.time)/1.66
            spark(body.mirror(o.x),116+6*sin(o.x*.05)+10*f.d,4+74*u,.57*o.glow*sin(PI*sqrt(u))*k,.145,true)
        }
        for(o in effects.wake) {
            val u=(t-o.time)/1.35
            val x=o.x+u*(27*o.dir+6*sin(o.time*56))
            val y=o.y+u*(11*o.side-31*u)
            spark(body.mirror(x),y,1.2+3.5*o.glow,.65*(1-u)*o.glow*k)
            if(o.glow>.31) spark(body.mirror(x),y,1.4,.6*(1-u)*k,1.0,true)
        }
        flush(f)
    }

    fun draw(f:PondFrame) {
        val t=f.t
        val d=f.d
        val fade=1-pondEase(0.0,900.0,f.home ?: 0.0)
        val k=pondIntro(t)*fade
        val wet=pondEase(0.0,.63,t)*fade
        val volume=pondEase(0.0,.65,t)*fade
        if(f.home!=null) effects.clear()
        else if(f.call!=null && f.call.t!=effects.target?.t) effects.call(f.call.copy(x=body.mirror(f.call.x)))
        val at=departure ?: swim.sample(t,d,f.start,scene.brook,effects.target)
            .inViewport(f.height.toDouble(),body.aspect,k)
        val p=if(f.home!=null) {
            val origin=departure ?: lastPose ?: at
            departure=origin
            origin.home(f.start,f.home)
        } else at
        lastPose=p
        spine.update(p,k)
        if(f.home==null) effects.update(t,k,p,spine.joints[91])
        glViewport(0,0,f.widthPx,f.heightPx)
        glDisable(GL_SCISSOR_TEST)
        glClear(GL_COLOR_BUFFER_BIT or GL_DEPTH_BUFFER_BIT)
        val bottom=((1-f.height/f.limit)*f.heightPx).roundToInt().coerceIn(0,f.heightPx)
        glScissor(0,bottom,f.widthPx,f.heightPx-bottom)
        glEnable(GL_SCISSOR_TEST)
        sea.use()
        sea.attr("point",quad,2,2,0)
        glUniform1i(sea["front"],1)
        glUniform1i(sea["tall"],if(scene.brook) 1 else 2)
        glUniform4f(sea["viewData"],f.limit,f.height,d.toFloat(),t.toFloat())
        glUniform4f(sea["water"],wet.toFloat(),scene.crop,(sin(.6*t)*wet*4).toFloat(),if(scene.night).018f else .052f)
        sea.color("sun",scene.water.warm)
        glDrawArrays(GL_TRIANGLE_STRIP,0,4)
        bones.clear()
        for(i in body.stations) {
            val j=spine.joints[i]
            bones.put(j.x.toFloat()).put(j.y.toFloat()).put(j.z.toFloat())
            bones.put(j.a.toFloat()).put(j.b.toFloat()).put(j.roll.toFloat())
        }
        fun paint(pass:Float) {
            fish.use()
            fish.attr("shape",mesh,4,8,0)
            fish.attr("source",mesh,4,8,4)
            fish.attr("bone",bones,3,6,0)
            fish.attr("angles",bones,3,6,3)
            glUniform1i(fish["photo"],0)
            glUniform4f(fish["state"],volume.toFloat(),p.phase.toFloat(),p.w.toFloat(),p.tilt.toFloat())
            glUniform4f(fish["stroke"],p.turn.toFloat(),p.x.toFloat(),p.speed.toFloat(),p.y.toFloat())
            glUniform2f(fish["clock"],t.toFloat(),p.z.toFloat())
            glUniform4f(fish["screen"],body.rotation*(1-k.toFloat()),body.sign.toFloat(),f.limit,f.height)
            val head=spine.joints[6]
            glUniform2f(fish["pass"],pass,(115+sin(t)*2+5*sin(head.px*.035)+10*d).toFloat())
            fish.color("sun",scene.water.warm)
            fish.color("aqua",scene.water.cool)
            glDrawElements(GL_TRIANGLES,body.indices.size,GL_UNSIGNED_SHORT,elements)
        }
        if(k>.01) { paint(2f); paint(1f) }
        bubbles(f,wet)
        glEnable(GL_DEPTH_TEST)
        paint(0f)
        glDisable(GL_DEPTH_TEST)
        for(o in effects.drops) for(i in 0..2) {
            val u=(t-o.t-i*.13)/1.48
            if(u in 0.0..1.0) spark(body.mirror(o.x),o.y,2+90*u,.84*(1-u),.45,true)
        }
        flush(f)
        check(glGetError()==GL_NO_ERROR) { "FRAME" }
    }
}
