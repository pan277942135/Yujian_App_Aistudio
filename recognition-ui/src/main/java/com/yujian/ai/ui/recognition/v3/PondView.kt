package com.yujian.ai.ui.recognition.v3

import android.content.Context
import android.graphics.SurfaceTexture
import android.opengl.EGL14.*
import android.os.Handler
import android.os.HandlerThread
import android.view.TextureView

internal class PondView(context:Context,private val scene:PondScene,
                        private val current:()->PondFrame?,
                        private val ready:(PondView,PondFrame,Long)->Unit,
                        private val failed:(PondView)->Unit):
    TextureView(context), TextureView.SurfaceTextureListener {
    private val displayTime=FirstDisplay()
    private var observedTicket=0L
    private var pump:Pump?=null
    private var waiting:PondFrame?=null
    private var ticket=0L
    private var started=0.0
    private var acceptedAt:Double?=null
    private var projection:SwimProjection?=null
    private var expired=false
    private var updateObserved=false

    // TextureView may report onSurfaceTextureUpdated before HWUI consumes the buffer.
    // Recheck the original ticket on display callbacks. Never advance on timestamp 0
    // or on the previous latch, even when this is the only outstanding swap.
    fun latch() {
        if(!updateObserved || expired) return
        val p=pump ?: return
        val f=waiting ?: return
        val stamp=p.surface.timestamp
        if(stamp!=ticket) return
        val now=current()
        if(acceptedAt==null && now!=null && now.key==f.key && now.viewport==f.viewport) {
            if(observedTicket!=ticket) {
                observedTicket=ticket
                displayTime.observe(now.t-f.sampledAt)
                SwimTrace.handoff(f,now,p.epoch,"arrival")
            }
            // An early buffer stays invisible. Keep animating the sheet until the
            // same driver crosses this sample. Never wait through a reversal.
            if(f.t>now.t && now.home==null && now.call==f.call && now.d==f.d) return
        }
        updateObserved=false
        waiting=null
        SwimTrace.event(f,p.epoch,"texture",stamp)
        if(!p.agreed) {
            SwimTrace.event(f,p.epoch,"projection_mismatch")
            expired=true
            failed(this)
            return
        }
        ready(this,f,p.epoch)
    }
    init {
        isOpaque=false
        isClickable=false
        // The texture owns pixels only. Actions and labels belong to Compose siblings.
        importantForAccessibility = IMPORTANT_FOR_ACCESSIBILITY_NO
        isFocusable = false
        surfaceTextureListener=this
    }
    // Never replace an unacknowledged texture. EGL preparation runs before the first request.
    fun offer(frame:PondFrame,light:SwimProjection?,forecast:(Double)->Pair<PondFrame,SwimProjection>) {
        val p=pump ?: return
        if(expired) return
        if(waiting!=null || !p.initialized) {
            if(started==0.0) started=frame.t
            if(frame.t-started>2.0) {
                expired=true
                SwimTrace.event(frame,p.epoch,"timeout")
                failed(this)
            }
            return
        }
        started=frame.t
        updateObserved=false
        val lead=if(light!=null) displayTime.lead(frame) else 0.0
        val prediction=if(lead>0.0) forecast(lead) else null
        val target=prediction?.first ?: frame
        waiting=target
        ticket=System.nanoTime()
        projection=prediction?.second ?: light
        SwimTrace.event(target,p.epoch,"submit",ticket)
        p.offer(target,ticket,acceptedAt?.let { pondEase(0.0,.42,frame.t-it) } ?: 0.0)
    }
    override fun onSurfaceTextureAvailable(surface:SurfaceTexture,w:Int,h:Int) {
        updateObserved=false
        acceptedAt=null
        waiting=null
        expired=false
        started=0.0
        pump=Pump(surface).also { it.prepare() }
    }
    override fun onSurfaceTextureUpdated(surface:SurfaceTexture) {
        val p=pump ?: return
        val f=waiting ?: return
        if(surface!==p.surface || expired) return
        updateObserved=true
        SwimTrace.event(f,p.epoch,"update",surface.timestamp)
        latch()
    }
    fun accepted(f:PondFrame) { if(acceptedAt==null) acceptedAt=f.t }
    override fun onSurfaceTextureSizeChanged(surface:SurfaceTexture,w:Int,h:Int) = Unit
    override fun onSurfaceTextureDestroyed(surface:SurfaceTexture):Boolean {
        val old=pump ?: return true
        if(surface!==old.surface) return true
        pump=null
        updateObserved=false
        waiting=null
        failed(this)
        old.stop()
        return false
    }

    private inner class Pump(val surface:SurfaceTexture) {
        private val thread=HandlerThread("PondR2").apply { start() }
        private val handler=Handler(thread.looper)
        val epoch=SwimTrace.next()
        @Volatile var initialized=false
        @Volatile var agreed=false
        private var display=EGL_NO_DISPLAY
        private var context=EGL_NO_CONTEXT
        private var window=EGL_NO_SURFACE
        private var renderer:PondRenderer?=null
        @Volatile private var closed=false

        private fun initGl():PondRenderer {
            display=eglGetDisplay(EGL_DEFAULT_DISPLAY)
            check(display!=EGL_NO_DISPLAY && eglInitialize(display,null,0,null,0))
            val config=arrayOfNulls<android.opengl.EGLConfig>(1)
            val n=IntArray(1)
            val attrs=intArrayOf(EGL_RED_SIZE,8,EGL_GREEN_SIZE,8,EGL_BLUE_SIZE,8,EGL_ALPHA_SIZE,8,
                EGL_DEPTH_SIZE,16,EGL_SURFACE_TYPE,EGL_WINDOW_BIT,EGL_RENDERABLE_TYPE,EGL_OPENGL_ES2_BIT,EGL_NONE)
            check(eglChooseConfig(display,attrs,0,config,0,1,n,0) && n[0]>0)
            context=eglCreateContext(display,config[0],EGL_NO_CONTEXT,intArrayOf(EGL_CONTEXT_CLIENT_VERSION,2,EGL_NONE),0)
            check(context!=EGL_NO_CONTEXT)
            window=eglCreateWindowSurface(display,config[0],surface,intArrayOf(EGL_NONE),0)
            check(window!=EGL_NO_SURFACE && eglMakeCurrent(display,window,window,context))
            return PondRenderer(scene)
        }

        private fun enqueue(action:()->Unit) {
            handler.post {
                if(closed) return@post
                try { action() } catch (error:Throwable) {
                    closed=true
                    android.util.Log.w("PondR2","EGL fallback ${error.javaClass.simpleName} code=${eglGetError()}")
                    this@PondView.post { if(pump===this) failed(this@PondView) }
                }
            }
        }
        fun prepare()=enqueue {
            renderer=initGl()
            initialized=true
        }
        fun offer(f:PondFrame,stamp:Long,gain:Double) {
            val reference=projection
            enqueue {
                val draw=requireNotNull(renderer)
                draw.draw(f,gain)
                agreed=reference==null || reference.matches(draw.projection(f))
                SwimTrace.event(f,epoch,"render",stamp)
                check(android.opengl.EGLExt.eglPresentationTimeANDROID(display,window,stamp))
                check(eglSwapBuffers(display,window))
                SwimTrace.event(f,epoch,"swap",stamp)
            }
        }

        fun stop() {
            closed=true
            handler.post {
                renderer=null
                if(display!=EGL_NO_DISPLAY) {
                    eglMakeCurrent(display,EGL_NO_SURFACE,EGL_NO_SURFACE,EGL_NO_CONTEXT)
                    if(window!=EGL_NO_SURFACE) eglDestroySurface(display,window)
                    if(context!=EGL_NO_CONTEXT) eglDestroyContext(display,context)
                    eglTerminate(display)
                    eglReleaseThread()
                }
                surface.release()
                thread.quitSafely()
            }
        }
    }
}
