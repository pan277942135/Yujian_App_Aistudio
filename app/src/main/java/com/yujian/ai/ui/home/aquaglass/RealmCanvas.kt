package com.yujian.ai.ui.home.aquaglass

import android.graphics.*
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.Canvas as PaintLayer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.layer.GraphicsLayer
import androidx.compose.ui.graphics.layer.drawLayer
import androidx.compose.ui.graphics.nativeCanvas
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import com.yujian.ai.ui.recognition.v3.RealmMotion
import com.yujian.ai.ui.recognition.v3.RealmMotion.sm
import kotlin.math.*

@Composable
internal fun RealmDeparture(flight:SavedPhotoFlight,entry:RealmEntry,layer:GraphicsLayer) {
    val lifecycle=LocalLifecycleOwner.current.lifecycle
    DisposableEffect(lifecycle,entry) {
        val observer=LifecycleEventObserver { _,event ->
            if(event==Lifecycle.Event.ON_STOP || event==Lifecycle.Event.ON_DESTROY) entry.stop()
        }
        lifecycle.addObserver(observer)
        onDispose { lifecycle.removeObserver(observer) }
    }
    BackHandler(flight.departing && !entry.stopped){entry.stop()}
    PaintLayer(Modifier.fillMaxSize()) {
        if(flight.departing && entry.overlay && flight.sourceReady.isCompleted) drawLayer(layer)
    }
}

internal class RealmCanvas(private val h:Float) {
    val water=RealmWater(h)
    private val camera=Camera()
    private val rotation=Matrix()
    private val white=Paint(Paint.FILTER_BITMAP_FLAG or Paint.ANTI_ALIAS_FLAG)
    private val rect=RectF()
    private val clip=Path()
    private var last=-1f
    private val dissolve=Paint().apply {
        xfermode=PorterDuffXfermode(PorterDuff.Mode.DST_IN)
    }

    private fun Canvas.perspective(p:Float){
        if(p<=0 || p>=1) return
        val rot=sm(.09f,.83f,p)
        camera.save()
        camera.setLocation(0f,0f,-1120f/72)
        camera.translate(0f,0f,95*sin(PI.toFloat()*rot))
        camera.rotateY(if(rot<.5f) -180*rot else 180*(1-rot))
        camera.getMatrix(rotation)
        camera.restore()
        rotation.preTranslate(-196.5f,-h/2)
        rotation.postTranslate(196.5f,h/2)
        concat(rotation)
    }
    private var offset=0f
    fun draw(c:Canvas,plane:RealmPhotoPlane,time:Float,p:Float,other:RealmPhotoPlane?,
             otherTime:Float,otherBack:Boolean,dir:Int,slide:Float,waterOffset:Float) {
        offset=waterOffset
        if(other==null || slide==0f){
            single(c,plane,time,p)
            return
        }
        if(p>0 || otherBack) {
            c.saved { translate(-dir*slide*393,0f);clipRect(0f,0f,393f,h);single(c,plane,time,p) }
            c.saved { translate(dir*(1-slide)*393,0f);clipRect(0f,0f,393f,h);single(c,other,otherTime,if(otherBack)1f else 0f) }
            return
        }
        water.background(c,plane.page,time+offset)
        if(plane.page.lake!=other.page.lake) c.opacity(sm(.16f,.84f,slide),h){ water.background(c,other.page,time+offset) }
        val a=sm(0f,.76f,slide)
        val b=sm(.22f,1f,slide)
        fun old()=fish(c,plane,time,0f,-dir*.59f*393*a,1-.34f*a,1-sm(.24f,.62f,slide))
        fun next()=fish(c,other,otherTime,0f,dir*.54f*393*(1-b),.61f+.39f*b,sm(.32f,.79f,slide))
        if(slide<.5f){ next();old() } else {old();next()}
    }
    private fun single(c:Canvas,plane:RealmPhotoPlane,t:Float,p:Float) {
        c.saved {
            perspective(p)
            if(p<.46f) water.background(c,plane.page,t+offset)
            else plane.paint(c,t,if(p==1f)1f else sm(.78f,.933f,p),water)
        }
        if(p<.933f) fish(c,plane,t,p,0f,1f,1-sm(.78f,.933f,p))
    }
    private fun fish(c:Canvas,plane:RealmPhotoPlane,t:Float,p:Float,dx:Float,scale:Float,alpha:Float){
        val body=plane.page.body ?: return
        val base=RealmMotion.patrol(h,t)
        val pose=base.copy(x=base.x+dx,w=base.w*scale)
        if(com.yujian.ai.BuildConfig.DEBUG && offset>0 && t<1.1f && t+offset>last && dx==0f && p==0f){
            last=t+offset
            android.util.Log.d("HomeR21","leap ${last*1000} ${pose.x} ${pose.y*850/h} ${pose.w} ${pose.angle} ${pose.yaw} ${pose.phase} $h joined")
        }
        body.pose(pose,plane.image,p,keepVisible=dx==0f && p<.04f)
        water.swim(c,body,pose,alpha,t+offset,false)
    }

    fun enter(scope:DrawScope,flight:SavedPhotoFlight,entry:RealmEntry,page:RealmPage,t:Float,s:Float) {
        val c=scope.drawContext.canvas.nativeCanvas
        val fish=page.body ?: return
        val line=round(.352f*h)
        val pan=h*.238f*(1-sm(.71f,1.39f,t))
        val zoom=1+pan/(h-line)
        c.saved {
            translate(0f,-pan)
            scale(zoom,zoom,196.5f,line)
            water.background(c,page,t)
        }
        val source=flight.source
        val image=source.image
        val layer=entry.layer
        val back=flight.startOnBack
        val form=if(back) 1-sm(.54f,1.18f,t) else 1-sm(.08f,.53f,t)
        if(!back && t<.98f && t>.08f){
            val y=source.box.bottom/s
            val edge=y-(y+251)*sm(.25f,1.21f,t)
            c.saved {
                rect.set(image.left/s,image.top/s,image.right/s,image.bottom/s)
                val limit=min(y,rect.bottom)
                val border=min(limit-74,edge)
                val n=saveLayer(0f,0f,393f,h,null)
                white.color=Color.WHITE
                white.alpha=((1-sm(.3f,.98f,t))*255).toInt()
                drawBitmap(flight.bitmap,null,rect,white)
                dissolve.shader=LinearGradient(0f,border-92,0f,border+70,Color.BLACK,Color.TRANSPARENT,Shader.TileMode.CLAMP)
                drawRect(0f,0f,393f,h,dissolve)
                restoreToCount(n)
            }
        }
        if(layer!=null && form>0f) c.saved {
            scale(1/s,1/s)
            layer.alpha=form
            scope.drawLayer(layer)
        }
        if(t<.45f) entry.button?.let { b ->
            c.saved {
                rect.set(b.left/s,b.top/s,b.right/s,b.bottom/s)
                clip.rewind();clip.addRoundRect(rect,28f,28f,Path.Direction.CW)
                clipPath(clip)
                water.bloom(c,rect.left+rect.width()*sm(0f,.45f,t),rect.centerY(),66f,42f,.82f*sin(PI.toFloat()*t/.45f),true)
            }
        }
        if(t>.25f && t<.94f && !back) {
            val k=sm(.28f,.73f,t)
            val y=RealmMotion.mix(source.box.bottom/s,line-pan,k)
            white.style=Paint.Style.STROKE;white.strokeWidth=2.4f
            white.color=Color.argb((180*sin(PI.toFloat()*(t-.25f)/.69f)).toInt(),197,255,255)
            clip.rewind()
            for(i in 0..393 step 3){
                val x=i.toFloat()
                val v=y+(1-k)*(19*sin(x*.012f+t*3)-44*(x/393).pow(2))+RealmMotion.surface(h,t,x)-line
                if(i==0) clip.moveTo(x,v) else clip.lineTo(x,v)
            }
            c.drawPath(clip,white);white.style=Paint.Style.FILL
            water.bloom(c,300f,y,92f,17f,.48f*(1-sm(.7f,.94f,t)),true)
        }
        val pose=RealmMotion.leap(h,t)
        val alpha=if(back) 1-form else sm(.145f,.27f,t)
        if(alpha>0){
            water.contacts(fish,t)
            rect.set(image.left/s,image.top/s,image.right/s,image.bottom/s)
            fish.pose(pose,rect,if(back)0f else 1-((t-.36f)/.93f).coerceIn(0f,1f),
                if(back || t>.81f) -1f else sm(.18f,.81f,t),keepVisible=t>=4.7f)
            water.swim(c,fish,pose,alpha,t,t in 1.29f..4.75f)
        }
        if(com.yujian.ai.BuildConfig.DEBUG && t!=last) {
            last=t
            android.util.Log.d("HomeR21","leap ${t*1000} ${pose.x} ${pose.y*850/h} ${pose.w} ${pose.angle} ${pose.yaw} ${pose.phase} $h $back")
        }
    }
}
