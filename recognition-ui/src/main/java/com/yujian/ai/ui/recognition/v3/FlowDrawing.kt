package com.yujian.ai.ui.recognition.v3

import android.graphics.*
import androidx.compose.ui.geometry.Offset
import kotlin.math.*

internal fun drawFlowFrame(c:Canvas, image:Bitmap, rect:RectF, radius:Float, surround:FlowR2MainSurround) {
    val saved=c.save()
    try {
        surround.draw(c)
        c.clipPath(Path().apply { addRoundRect(rect,radius,radius,Path.Direction.CW) })
        c.drawBitmap(image,null,rect,Paint(Paint.FILTER_BITMAP_FLAG))
    } finally { c.restoreToCount(saved) }
}

/** Fixed light-track samples and true contour arc lengths, prepared once per projection. */
internal class FlowBeams(stage:ScanProjection, arc:androidx.compose.ui.graphics.PathMeasure) {
    private val paint=Paint(Paint.ANTI_ALIAS_FLAG).apply {
        strokeCap=Paint.Cap.ROUND
        xfermode=PorterDuffXfermode(PorterDuff.Mode.SCREEN)
    }
    private val scale=stage.viewport.width/694f
    private val starts=FloatArray(92)
    private val ends=Array(46) { arc.getPosition(arc.length*((it*73+(it*197%91))%1024)/1024f) }
    init {
        val box=stage.photo
        val r=stage.radius
        val track=WaitGlow(box.width.toDouble(),box.height.toDouble(),r.toDouble())
        val light=track.lightAt(1470)
        val path=Path().apply { addRoundRect(box.left,box.top,box.right,box.bottom,r,r,Path.Direction.CW) }
        val perimeter=PathMeasure(path,true)
        val point=FloatArray(2)
        repeat(46) { j ->
            val anchor=if(j%2==0) light.hot else light.cold
            val shift=if(j<2) 0.0 else (j*47%101/100.0-.5)*.145
            val fraction=(anchor/(2*WaitGlow.LENGTH)+shift+1)%1
            perimeter.getPosTan((fraction*perimeter.length).toFloat(),point,null)
            starts[j*2]=point[0]
            starts[j*2+1]=point[1]
        }
    }
    fun draw(canvas:Canvas,time:Long):Int {
        if(time !in 1350L..2225L) return 0
        var count=0
        for(j in ends.indices) {
            val k=((time-1360-(if(j<2) 0 else j*83%199)).toFloat()/(540+j*67%121)).coerceIn(0f,1f)
            val gain=R13.ease(0f,.16f,k)*(1-R13.ease(.77f,1.05f,k))
            if(gain<.01f || k>=1f) continue
            val x=starts[j*2]; val y=starts[j*2+1]
            val dx=ends[j].x-x; val dy=ends[j].y-y
            val bend=(if(j%2==1) -1 else 1)*(22+j*43%95)*2*scale/max(1f,hypot(dx,dy))
            paint.color=when { j%6==0 -> 0xffffd383.toInt(); j%2==1 -> 0xff7bccff.toInt(); else -> 0xff59ffe3.toInt() }
            paint.strokeWidth=scale*if(j<2) 2.36f else .5f+j%7*.25f
            var a=x;var b=y
            for(n in 0..12) {
                val u=R13.ease(0f,1f,k-(12-n)*.025f)
                val z=bend*u*(1-u)
                val px=x+dx*u-dy*z;val py=y+dy*u+dx*z
                if(n>0) {
                    paint.alpha=(gain*n*n*1.7f).toInt()
                    canvas.drawLine(a,b,px,py,paint)
                }
                a=px;b=py
            }
            canvas.drawCircle(a,b,paint.strokeWidth*1.25f,paint)
            count++
        }
        return count
    }
}

// D/H keep the light Aqua Glass title band. The hidden realm cannot choose its ink.
// On dark scenes switch at the water luminance crossing, never blend the whole title to grey.
internal fun paleInk(photoOnly:Boolean, darkRealm:Boolean, realmOut:Float) =
    !photoOnly && darkRealm && realmOut < .28f

// The moving title crosses the lower edge of the unmasked original before
// the result photograph's water mask is opaque. Use its own glyph alpha as a rim.
internal fun photoInkRim(darkInk:Boolean, handoffMs:Float):Float =
    if (darkInk) R13.ease(84f,168f,handoffMs)*(1f-R13.ease(280f,365f,handoffMs)) else 0f

internal class FlowInk(private val dark:Boolean) {
    fun darkInk(photoOnly:Boolean,realmOut:Float) = !paleInk(photoOnly,dark,realmOut)
    private val coat=Paint().apply { xfermode=PorterDuffXfermode(PorterDuff.Mode.SRC_ATOP) }
    private val matrix=Matrix()
    private val beam=LinearGradient(-1f,0f,1f,0f,intArrayOf(0x00ffffef,0xffffffef.toInt(),0x00ffffef),null,Shader.TileMode.CLAMP)
    fun draw(c:Canvas,box:RectF,local:Float,photoOnly:Boolean,realmOut:Float,white:Boolean=false,paintInk:()->Boolean):Boolean {
        val saved=c.saveLayer(box,null)
        try {
            val drawn=paintInk()
            if(!drawn) return false
            if(white || paleInk(photoOnly,dark,realmOut)) {
                coat.shader=null
                coat.color=if (white) Color.WHITE else 0xffe4fff8.toInt()
                coat.alpha=255
                c.drawRect(box,coat)
            }
            val p=(local-5120)/420
            if(p in 0f..1f) {
                matrix.setScale(box.width()*.06f,1f)
                matrix.postTranslate(box.left+box.width()*(1.12f*p-.06f),0f)
                beam.setLocalMatrix(matrix)
                coat.shader=beam
                coat.alpha=(71*sin(PI*p)).roundToInt()
                c.drawRect(box,coat)
            }
            return true
        } finally { c.restoreToCount(saved) }
    }
    companion object {
        fun from(scene:Bitmap?): FlowInk {
            val dark=scene?.takeUnless { it.isRecycled || (android.os.Build.VERSION.SDK_INT>=26 && it.config==Bitmap.Config.HARDWARE) }?.let {
                (2..8).map { n ->
                    val rgb=it.getPixel(it.width*n/10,it.height*84/100)
                    Color.red(rgb)*.21+Color.green(rgb)*.72+Color.blue(rgb)*.07
                }.average()<139
            } ?: true
            return FlowInk(dark)
        }
    }
}
