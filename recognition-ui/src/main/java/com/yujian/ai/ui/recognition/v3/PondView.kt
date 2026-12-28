package com.yujian.ai.ui.recognition.v3

import android.content.Context
import android.graphics.SurfaceTexture
import android.opengl.EGL14.*
import android.os.Handler
import android.os.HandlerThread
import android.view.TextureView
import java.util.concurrent.atomic.AtomicReference

internal class PondView(context:Context,private val scene:PondScene,
                        private val ready:()->Unit,private val failed:()->Unit):
    TextureView(context), TextureView.SurfaceTextureListener {
    private var pump:Pump?=null
    private var delivered=false
    init {
        isOpaque=false
        isClickable=false
        surfaceTextureListener=this
    }
    fun offer(frame:PondFrame) { pump?.offer(frame) }
    override fun onSurfaceTextureAvailable(surface:SurfaceTexture,w:Int,h:Int) {
        delivered=false
        pump=Pump(surface)
    }
    override fun onSurfaceTextureUpdated(surface:SurfaceTexture) {
        if(!delivered && pump!=null) { delivered=true; ready() }
    }
    override fun onSurfaceTextureSizeChanged(surface:SurfaceTexture,w:Int,h:Int) = Unit
    override fun onSurfaceTextureDestroyed(surface:SurfaceTexture):Boolean {
        val old=pump ?: return true
        pump=null
        old.stop()
        return false
    }

    private inner class Pump(val surface:SurfaceTexture) {
        private val thread=HandlerThread("PondR2").apply { start() }
        private val handler=Handler(thread.looper)
        private val pending=AtomicReference<PondFrame?>()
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

        fun offer(frame:PondFrame) {
            if(closed || pending.getAndSet(frame)!=null) return
            handler.post {
                val next=pending.getAndSet(null) ?: return@post
                if(closed) return@post
                try {
                    val draw=renderer ?: initGl().also { renderer=it }
                    draw.draw(next)
                    check(eglSwapBuffers(display,window))
                } catch (error:Throwable) {
                    closed=true
                    android.util.Log.w("PondR2","EGL fallback ${error.javaClass.simpleName} code=${eglGetError()}")
                    this@PondView.post { if(pump===this) failed() }
                }
            }
        }

        fun stop() {
            closed=true
            pending.set(null)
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
