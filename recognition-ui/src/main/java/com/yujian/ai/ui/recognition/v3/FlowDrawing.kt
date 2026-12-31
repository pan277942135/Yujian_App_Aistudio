package com.yujian.ai.ui.recognition.v3

import android.graphics.*
import androidx.compose.ui.geometry.Offset
import kotlin.math.*

/** One path for the photograph, the lip and the outside-only waiting track. */
internal class ScanGlass(private val plane:PhotoPlane) {
    private val box=plane.photo.run { RectF(left,top,right,bottom) }
    private val radius=plane.clipRadius
    private val unit=plane.viewport.protection.width/694f
    private val shadow=Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color=0xff000e15.toInt()
        setShadowLayer(32*unit,0f,11*unit,0x95000e15.toInt())
    }
    private val lip=Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style=Paint.Style.STROKE
        strokeWidth=1.68f*unit
        shader=LinearGradient(box.left,box.bottom,box.right,box.top,
            intArrayOf(0x8edcffff.toInt(),0x466ac6d2,0xa6ffe3ab.toInt()),null,Shader.TileMode.CLAMP)
    }
    private val plain=Paint(Paint.FILTER_BITMAP_FLAG)
    private val image=Paint(Paint.ANTI_ALIAS_FLAG or Paint.FILTER_BITMAP_FLAG)
    private var bound:Bitmap?=null

    fun draw(c:Canvas, source:Bitmap, surround:FlowR2MainSurround, dst:androidx.compose.ui.geometry.Rect) {
        if (source.isRecycled) return
        if (dst!=plane.photo) {
            // The return shares only the photo, without the capture artwork.
            val saved=c.save()
            c.translate(dst.left,dst.top)
            c.scale(dst.width/box.width(),dst.height/box.height())
            c.translate(-box.left,-box.top)
            c.drawBitmap(source,null,box,plain)
            c.restoreToCount(saved)
            return
        }
        if (plane.fit?.mode==ScanMode.FILL) {
            c.drawBitmap(source,null,box,plain)
            return
        }
        surround.draw(c)
        if (bound!==source) {
            image.shader=BitmapShader(source,Shader.TileMode.CLAMP,Shader.TileMode.CLAMP).apply {
                setLocalMatrix(Matrix().apply {
                    setScale(box.width()/source.width,box.height()/source.height)
                    postTranslate(box.left,box.top)
                })
            }
            bound=source
        }
        c.drawRoundRect(box,radius,radius,shadow)
        c.drawRoundRect(box,radius,radius,image)
        c.drawRoundRect(box,radius,radius,lip)
    }
}

/** The wait clock lands at 1470 and holds there throughout the staggered departures. */
internal class FlowBeams(private val stage:ScanProjection, arc:androidx.compose.ui.graphics.PathMeasure,
                         private val luma:FloatArray?=null, heading:Offset?=null) {
    private val scale=stage.viewport.width/694f
    private val ink=Paint(Paint.ANTI_ALIAS_FLAG).apply { strokeCap=Paint.Cap.ROUND }
    private val colors=intArrayOf(0xff39f8cf.toInt(),0xff57bcff.toInt(),0xffffd078.toInt())
    private val core=Paint(Paint.ANTI_ALIAS_FLAG).apply { color=0xfff5fffe.toInt() }
    private val glow=Array(3) { i ->
        Paint(Paint.ANTI_ALIAS_FLAG).apply {
            val rgb=colors[i] and 0xffffff
            shader=RadialGradient(0f,0f,1f,intArrayOf(colors[i],rgb or 0xdb000000.toInt(),
                rgb or 0x58000000,rgb or 0x16000000,rgb),floatArrayOf(0f,.18f,.40f,.68f,1f),Shader.TileMode.CLAMP)
        }
    }
    internal class Ray(val start:Offset,val end:Offset,val hue:Int,val delay:Int,val duration:Int,
                       val bend:Float,val size:Float,val width:Float,val anchor:Boolean) {
        private val dx=end.x-start.x
        private val dy=end.y-start.y
        fun x(t:Float)=start.x+t*(dx-dy*bend*(1-t))
        fun y(t:Float)=start.y+t*(dy+dx*bend*(1-t))
    }
    val rays:List<Ray>
    init {
        val box=stage.photo
        val r=stage.radius
        val perimeter=GlowPerimeter(box,r)
        val light=perimeter.track.lightAt(1470)
        val plan=ArrayList<Ray>(46)
        val samples=if(arc.length>0 && arc.length.isFinite() && stage.framed)
            List(368) { arc.getPosition(arc.length*it/368f) }.filter { it.x.isFinite() && it.y.isFinite() } else emptyList()
        val dir=heading?.takeIf { it.getDistance()>.9f }
        val along=if (dir==null) emptyList() else samples.sortedByDescending { it.x*dir.x+it.y*dir.y }
        if (samples.isNotEmpty()) for (j in 0 until 46) {
            val hot=j%2==0
            val start=if (j<34) {
                val peak=if(hot) light.hot else light.cold
                val offset=if(j<2) 0f else ((j/2+1)/2)*(if(j/2%2==0) -.010f else .010f)
                perimeter.position(peak*.5 + WaitGlow.LENGTH*offset)
            } else {
                val k=j-34
                val f=(1+k/4)*.25f
                val x=box.left+r+f*(box.width-2*r)
                val y=box.top+r+f*(box.height-2*r)
                when(k%4) {
                    0->Offset(x,box.top)
                    1->Offset(box.right,y)
                    2->Offset(x,box.bottom)
                    else->Offset(box.left,y)
                }
            }
            val rank=(j*17)%46
            val choices=if(along.isEmpty()) samples else along
            var idx=rank*choices.size/46
            for (k in 0..7) {
                val candidate=(rank*choices.size/46+k)%choices.size
                idx=candidate
                if (plan.none { (it.end-choices[idx]).getDistance()<scale*2f }) break
            }
            val end=choices[idx]
            val distance=max(1f,(end-start).getDistance())
            val bend=(if(j%3==0) -1f else 1f)*min(.84f,(56+j*47%119)*scale/distance)
            val hue=when((j*21)%46) { in 0..19->0;in 20..35->1;else->2 }
            val delay=if(j<2) 0 else 1+(j*83)%198
            plan+=Ray(start,end,hue,delay,if(j<2) 580 else 540+j*67%121,
                bend,(if(j<2) 32f else 18f+j*11%14)*scale,(if(j<2) 2.4f else 1.2f+j%7*.18f)*scale,j<2)
        }
        rays=plan
    }

    private fun brightness(x:Float,y:Float):Float {
        val field=luma ?: return .5f
        val u=((x-stage.photo.left)*15/stage.photo.width).coerceIn(0f,15f)
        val v=((y-stage.photo.top)*15/stage.photo.height).coerceIn(0f,15f)
        val i=u.toInt().coerceAtMost(14)
        val j=v.toInt().coerceAtMost(14)*16+i
        val dx=u-i
        val dy=v-j/16
        return (field[j]*(1-dx)+field[j+1]*dx)*(1-dy)+(field[j+16]*(1-dx)+field[j+17]*dx)*dy
    }
    fun draw(canvas:Canvas,time:Long):Int {
        if(time !in 1360L until 2225L) return 0
        var count=0
        for (ray in rays) {
            val k=(time-1360-ray.delay).toFloat()/ray.duration
            if(k<=0f || k>=1f) continue
            val t=R13.ease(0f,1f,k)
            val x=ray.x(t)
            val y=ray.y(t)
            val brightness=brightness(x,y)
            val gain=R13.ease(0f,.09f,k)*(1-R13.ease(.80f,1f,k))*(if(ray.anchor) 1f else .84f)
            ink.color=colors[ray.hue]
            var a=x
            var b=y
            val length=.23f*(1-R13.ease(.67f,1f,k))
            for(i in 1..10) {
                val u=R13.ease(0f,1f,k-length*i*.1f)
                val px=ray.x(u)
                val py=ray.y(u)
                val fade=gain*(11-i)*.1f
                ink.strokeWidth=ray.width*2.9f
                ink.alpha=(65*fade).toInt()
                canvas.drawLine(a,b,px,py,ink)
                ink.strokeWidth=ray.width
                ink.alpha=(220*fade).toInt()
                canvas.drawLine(a,b,px,py,ink)
                a=px
                b=py
            }
            val p=glow[ray.hue]
            p.alpha=(255*gain*(.78f+.22f*brightness)).toInt()
            val save=canvas.save()
            canvas.translate(x,y)
            canvas.scale(ray.size,ray.size)
            canvas.drawCircle(0f,0f,1f,p)
            canvas.restoreToCount(save)
            core.alpha=(230*gain*(1-.6f*brightness)).toInt()
            canvas.drawCircle(x,y,ray.size*.088f,core)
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
