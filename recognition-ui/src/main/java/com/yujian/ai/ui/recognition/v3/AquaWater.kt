package com.yujian.ai.ui.recognition.v3

import android.graphics.*
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.nativeCanvas
import kotlin.math.*

/** R20.5 water registration. Both source images share the same destination rows. */
object AquaWater {
    private val home = floatArrayOf(0f,.24f,.51f,.58f,.63f,.69f,.76f,.81f,.91f,1f)
    private val raised = floatArrayOf(0f,.24f,.28f,.33f,.37f,.40f,.42f,.46f,.565f,.655f)
    private data class Plates(val base: Bitmap, val up: Bitmap, val calm: Bitmap)
    @Volatile private var plates: Plates? = null
    @Volatile private var lakePlate: Bitmap? = null
    fun register(base: Bitmap, up: Bitmap, calm: Bitmap) {
        plates = Plates(base,up,calm)
    }
    fun registerLake(lake: Bitmap) {
        lakePlate = lake
    }
    internal fun row(i: Int,p: Float) = home[i] + (raised[i]-home[i])*p
    private fun base(x: Float) = .760f + .075f*sin(PI.toFloat()*x) - .055f*x
    internal fun crest(x: Float,p: Float): Float {
        val e = R13.ease(.05f,.76f,p)
        val energy = R13.ease(0f,.23f,p)*(1-R13.ease(.26f,.76f,p))
        return base(x)*(1-e) + 720f/935f*e + .033f*energy*sin(2*PI.toFloat()*1.25f*x-8*p)
    }
    private fun paint() = Paint(Paint.FILTER_BITMAP_FLAG or Paint.ANTI_ALIAS_FLAG)
    fun draw(scope: DrawScope, progress: Float, phase: Float = 0f): Boolean {
        val tex = plates ?: return false
        val p = progress.coerceIn(0f,1f)
        val c = scope.drawContext.canvas.nativeCanvas
        val w = scope.size.width
        val h = scope.size.height
        if (w <= 0 || h <= 0) return false
        val brush = paint()
        fun band(b:Bitmap,y:Float,end:Float,top:Float,bottom:Float,a:Float) {
            if (a<=0f || bottom<=top) return
            brush.alpha=(a*255).roundToInt()
            c.drawBitmap(b,Rect(0,(y*b.height).roundToInt(),b.width,(end*b.height).roundToInt()),
                RectF(0f,top*h,w,bottom*h+.5f),brush)
        }
        when (p) {
            0f -> band(tex.base,0f,1f,0f,1f,1f)
            1f -> band(tex.up,0f,1f,0f,1f,1f)
            else -> {
                band(tex.up,.655f,1f,row(9,p),1f,1f)
                for (i in 0..8) {
                    val top=row(i,p)
                    val bottom=row(i+1,p)
                    band(tex.base,home[i],home[i+1],top,bottom,1f)
                    band(tex.up,raised[i],raised[i+1],top,bottom,p)
                }
            }
        }
        if (phase>0f && phase<1f) wave(c,tex,w,h,phase,p)
        return true
    }

    /** Apply the foreground to its own layer only. Never erase the underlying water. */
    fun foreground(scope: DrawScope, p:Float, master:RealmMaster, plan:RealmPlan,
                   windowBottom:Float, opacity:Float,phase:Float=0f) {
        if (plates==null || opacity<=0 || p<=0) return
        val c=scope.drawContext.canvas.nativeCanvas
        val w=scope.size.width
        val h=scope.size.height
        val top=row(2,p)*h
        if (windowBottom<=top) return
        val save=c.saveLayerAlpha(0f,top,w,windowBottom,(255*opacity).roundToInt().coerceIn(0,255))
        try {
            c.clipRect(0f,top,w,windowBottom)
            draw(scope,p,phase)
            val pen=paint()
            pen.shader=LinearGradient(0f,top,0f,row(6,p)*h,
                intArrayOf(0,0x57000000,Color.BLACK),floatArrayOf(0f,.5f,1f),Shader.TileMode.CLAMP)
            pen.xfermode=PorterDuffXfermode(PorterDuff.Mode.DST_IN)
            c.drawRect(0f,top,w,windowBottom,pen)
            pen.shader=null
            pen.xfermode=PorterDuffXfermode(PorterDuff.Mode.DST_OUT)
            val b=plan.map(master.spec.fish)
            val u=w/420f
            fun protect(x:Float,y:Float) {
                c.drawBitmap(master.raw,null,RectF(b.left+x,b.top+y,b.right+x,b.bottom+y),pen)
            }
            protect(0f,0f)
            protect(-u,0f)
            protect(u,0f)
            protect(0f,-u)
            protect(0f,u)
        } finally { c.restoreToCount(save) }
    }

    fun camera(scope:DrawScope,phase:Float):Boolean {
        val tex=plates ?: return false
        val w=scope.size.width
        val h=scope.size.height
        if (w<=0 || h<=0) return false
        val c=scope.drawContext.canvas.nativeCanvas
        val y=720f*h/935f
        val pen=paint()
        c.drawBitmap(tex.base,null,RectF(0f,0f,w,h),pen)
        val save=c.save()
        c.scale(1f,-1f,0f,y)
        c.drawBitmap(tex.calm,Rect(0,0,tex.calm.width,116),RectF(0f,y,w,y+58*h/935),pen)
        c.restoreToCount(save)
        c.drawBitmap(tex.calm,null,RectF(0f,y,w,h),pen)
        if (phase>0f && phase<1f) wave(c,tex,w,h,phase,0f)
        return true
    }

    /**
     * V8 G3: Empty-home <-> camera 540ms transition using the dawn lake plate as the
     * wave material source while Aqua Glass camera water settles behind it.
     */
    fun cameraLake(scope: DrawScope, phase: Float, lakeAlpha: Float): Boolean {
        val tex = plates
        val lake = lakePlate ?: return if (tex != null) camera(scope, phase) else false
        val w = scope.size.width
        val h = scope.size.height
        if (w <= 0 || h <= 0) return false
        val c = scope.drawContext.canvas.nativeCanvas
        val pen = paint()
        if (tex != null) {
            val y = 720f * h / 935f
            c.drawBitmap(tex.base, null, RectF(0f, 0f, w, h), pen)
            val save = c.save()
            c.scale(1f, -1f, 0f, y)
            c.drawBitmap(tex.calm, Rect(0, 0, tex.calm.width, 116), RectF(0f, y, w, y + 58 * h / 935), pen)
            c.restoreToCount(save)
            c.drawBitmap(tex.calm, null, RectF(0f, y, w, h), pen)
        }
        val clampedLakeAlpha = lakeAlpha.coerceIn(0f, 1f)
        if (clampedLakeAlpha > 0.004f) {
            val scale = max(w / lake.width, h / lake.height)
            val ox = (w - lake.width * scale) / 2f
            val oy = (h - lake.height * scale) / 2f
            pen.alpha = (255 * clampedLakeAlpha).roundToInt().coerceIn(0, 255)
            c.drawBitmap(lake, null, RectF(ox, oy, ox + lake.width * scale, oy + lake.height * scale), pen)
            pen.alpha = 255
        }
        if (phase > 0f && phase < 1f) {
            val lakeWavePlates = Plates(base = lake, up = lake, calm = lake)
            wave(c, lakeWavePlates, w, h, phase, 0f)
        }
        return true
    }

    /** Each destination owns one clock. Recomposition cannot start another one. */
    @androidx.compose.runtime.Composable
    fun arrival(token:String?): androidx.compose.runtime.State<Float> =
        androidx.compose.runtime.produceState(0f,token) {
            if (token == null) return@produceState
            val start=androidx.compose.runtime.withFrameMillis { it }
            do {
                val elapsed=androidx.compose.runtime.withFrameMillis { it-start }
                value=(1f-elapsed/540f).coerceIn(0f,1f)
            } while (value>0f)
        }

    /** Piecewise linear vertical transport about the original camera crest.
     * Translate the raised pass without compressing the amplitude or period. */
    private fun wave(c:Canvas,tex:Plates,w:Float,h:Float,p:Float,lift:Float) {
        val shift=.345f*lift
        val opacity=((.79f-p)/.22f).coerceIn(0f,1f)
        val pen=paint()
        val saved=c.save()
        try {
            c.translate(0f,-shift*h)
            c.clipRect(0f,h*.755f,w,h)
            c.saveLayer(0f,h*.755f,w,h,null)
            c.drawBitmap(tex.calm,null,RectF(0f,h*(1-430f/1870),w,h),pen)
            val b=if(lift>.5f) tex.up else tex.base
            val columns=48
            val rows=64
            val points=FloatArray(2*(columns+1)*(rows+1))
            val top=.64f+.065f*R13.ease(.05f,.76f,p)
            for(i in 0..columns) {
                val x=i.toFloat()/columns
                val origin=base(x)
                val peak=crest(x,p)
                for(j in 0..rows) {
                    val y=j.toFloat()/rows+shift
                    val at=if(y<=origin) top+(peak-top)*(y-.64f)/(origin-.64f)
                        else peak+(1-peak)*(y-origin)/(1-origin)
                    val k=2*(j*(columns+1)+i)
                    points[k]=w*x
                    points[k+1]=h*at
                }
            }
            pen.alpha=(255*opacity).roundToInt()
            c.drawBitmapMesh(b,columns,rows,points,0,null,0,pen)
            pen.alpha=255
            pen.xfermode=PorterDuffXfermode(PorterDuff.Mode.DST_IN)
            pen.shader=LinearGradient(0f,.755f*h,0f,h,
                intArrayOf(0,Color.BLACK,Color.BLACK,if(lift>0) 0 else Color.BLACK),
                floatArrayOf(0f,.11f,.755f,1f),Shader.TileMode.CLAMP)
            c.drawRect(0f,.755f*h,w,h,pen)
        } finally { c.restoreToCount(saved) }
    }
}
