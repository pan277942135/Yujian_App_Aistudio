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

/**
 * The B face contains an Android TextureView. Its RenderNode stops drawing
 * when the result destination is disposed. Keep only its last presented hero
 * pixels until the independently animated body owns that region.
 */
internal class DepartureHero private constructor(private val frame: Bitmap, private val left: Int,
    private val top: Int, private val bounds: androidx.compose.ui.geometry.Rect) {
    fun draw(canvas: Canvas, flight: SavedPhotoFlight) {
        if (bounds == flight.source.box && !frame.isRecycled) {
            canvas.drawBitmap(frame, left.toFloat(), top.toFloat(), null)
        }
    }

    companion object {
        suspend fun read(activity: android.app.Activity?, root: android.view.View,
            bounds: androidx.compose.ui.geometry.Rect): DepartureHero? {
            if (activity == null || !root.isAttachedToWindow || !root.hasWindowFocus() ||
                !bounds.isFinite || bounds.isEmpty || activity.isFinishing || activity.isDestroyed) return null
            val area = Rect(floor(bounds.left).toInt(), floor(bounds.top).toInt(),
                ceil(bounds.right).toInt(), ceil(bounds.bottom).toInt())
            if (!area.intersect(0, 0, root.width, root.height)) return null
            val x = area.left
            val y = area.top
            val origin = IntArray(2)
            root.getLocationInWindow(origin)
            area.offset(origin[0], origin[1])
            if (android.os.Build.VERSION.SDK_INT < 26) return null
            val snapshot = Bitmap.createBitmap(area.width(), area.height(), Bitmap.Config.ARGB_8888)
            return kotlinx.coroutines.suspendCancellableCoroutine { cont ->
                try {
                    android.view.PixelCopy.request(activity.window, area, snapshot, { status ->
                        if (cont.isActive) {
                            val pixel = if (status == android.view.PixelCopy.SUCCESS && root.isAttachedToWindow &&
                                root.hasWindowFocus()) DepartureHero(snapshot, x, y, bounds) else null
                            cont.resumeWith(Result.success(pixel))
                        }
                    }, android.os.Handler(android.os.Looper.getMainLooper()))
                } catch (_: IllegalArgumentException) {
                    cont.resumeWith(Result.success(null))
                }
            }
        }
    }
}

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
        if(flight.departing && entry.overlay && flight.sourceReady.isCompleted && !entry.stopped) {
            drawLayer(layer)
            entry.hero?.draw(drawContext.canvas.nativeCanvas, flight)
        }
    }
}

internal class RealmCanvas(private val h:Float) {
    val water=RealmWater(h)
    private val camera=Camera()
    private val rotation=Matrix()
    private val white=Paint(Paint.FILTER_BITMAP_FLAG or Paint.ANTI_ALIAS_FLAG)
    private val rect=RectF()
    private val clip=Path()
    val world=RealmWorld(h)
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
    fun draw(c:Canvas,plane:RealmPhotoPlane,p:Float,other:RealmPhotoPlane?,
             otherBack:Boolean,dir:Int,slide:Float) {
        world.startFrame()
        val time=world.age
        val incoming=world.slideAge
        if(other==null || slide==0f){
            single(c,plane,time,p,true)
            return
        }
        if(p>0 || otherBack) {
            c.saved { translate(-dir*slide*393,0f);clipRect(0f,0f,393f,h);single(c,plane,time,p,false) }
            c.saved { translate(dir*(1-slide)*393,0f);clipRect(0f,0f,393f,h);single(c,other,incoming,if(otherBack)1f else 0f,false) }
            return
        }
        val from=world.held ?: plane.page.art ?: return
        val to=other.page.art ?: return
        water.background(c,from,world)
        if(from.lake!=to.lake) c.opacity(sm(.16f,.84f,slide),h){ water.background(c,to,world) }
        val dim=sin(PI.toFloat()*slide)
        world.crowd(c,water,if(slide<.5f) plane.page else other.page,1-.9f*dim*dim*dim,false)
        val a=sm(.06f,.91f,slide)
        val b=sm(.04f,.91f,slide)
        fun old()=fish(c,plane,time,0f,-dir*.44f*393*a,1-.28f*a,1-sm(.37f,.69f,slide),false)
        fun next()=fish(c,other,incoming,0f,dir*.46f*393*(1-b),.64f+.36f*b,sm(.22f,.59f,slide),false)
        if(slide<.5f){ next();old() } else {old();next()}
    }
    private fun single(c:Canvas,plane:RealmPhotoPlane,t:Float,p:Float,free:Boolean) {
        c.saved {
            perspective(p)
            if(p<.46f) {
                val art=if(free) world.held ?: plane.page.art else plane.page.art
                if(art!=null) water.background(c,art,world)
                world.crowd(c,water,plane.page,1-sm(0f,.4f,p),free && p==0f)
            } else plane.paint(c,world.now,if(p==1f)1f else sm(.78f,.933f,p),water)
        }
        if(p<.933f) fish(c,plane,t,p,0f,1f,1-sm(.78f,.933f,p),free && p==0f)
    }
    private fun fish(c:Canvas,plane:RealmPhotoPlane,t:Float,p:Float,dx:Float,scale:Float,alpha:Float,free:Boolean){
        val body=plane.page.body ?: return
        if(alpha<.01f) return
        val base=world.hero(plane.page,t)
        val pose=if(scale==1f && dx==0f) base else base.copy(x=base.x+dx,w=base.w*scale,
            y=base.y-(1-scale)*42,wet=base.wet+.2f*(1-scale))
        val style=plane.page.style
        body.pose(pose,plane.image,p,keepVisible=free,kind=style,sun=water.sun(pose.x,pose.y,world.now),world=world.now)
        water.swim(c,body,pose,alpha,world.now,false)
        if(free){
            world.mark(plane.page.record.id,plane.page.version,pose,body,true)
            water.wake(c,body,pose,world.now,style.seed,.83f)
        }
    }

    fun enter(scope:DrawScope,flight:SavedPhotoFlight?,entry:RealmEntry?,plane:RealmPhotoPlane,t:Float,s:Float,run:Any) {
        val page=plane.page
        world.startFrame()
        val c=scope.drawContext.canvas.nativeCanvas
        val fish=page.body ?: return
        val line=round(.352f*h)
        water.contacts(fish,t,world,run)
        val pan=h*.238f*(1-sm(.71f,1.39f,t))
        val zoom=1+pan/(h-line)
        c.saved {
            translate(0f,-pan)
            scale(zoom,zoom,196.5f,line)
            water.background(c,page.art ?: return@saved,world)
            world.crowd(c,water,page,sm(.25f,1.04f,t),false)
        }
        val source=flight?.source ?: plane.endpoint(s)
        val image=source.image
        val layer=entry?.layer
        val back=flight?.startOnBack==true
        // The captured reverse face already contains the cutout. Hand the image area
        // to the photographed pose once, then dissolve only the remaining form.
        val takeImage=back && RealmMotion.ownsBackImage(t)
        val form=if(back) 1-sm(.36f,.79f,t) else 1-sm(.08f,.53f,t)
        if(!back && t<.98f && (t>.08f || flight==null)){
            val y=source.box.bottom/s
            val edge=y-(y+251)*sm(.25f,1.21f,t)
            c.saved {
                rect.set(image.left/s,image.top/s,image.right/s,image.bottom/s)
                val limit=min(y,rect.bottom)
                val border=min(limit-74,edge)
                val n=saveLayer(0f,0f,393f,h,null)
                white.color=Color.WHITE
                white.alpha=((1-sm(.3f,.98f,t))*255).toInt()
                drawBitmap(flight?.bitmap ?: page.image ?: return@saved,null,rect,white)
                dissolve.shader=LinearGradient(0f,border-92,0f,border+70,Color.BLACK,Color.TRANSPARENT,Shader.TileMode.CLAMP)
                drawRect(0f,0f,393f,h,dissolve)
                restoreToCount(n)
            }
        }
        if(layer!=null && form>0f) c.saved {
            scale(1/s,1/s)
            // A hard cut through the water sheet leaves a straight edge under the
            // heading. Keep the old scene outside the subject until it has dissolved.
            val edge = source.box.bottom
            val blend = 76f*s
            val fade = if (back) sm(.04f,.36f,t) else 0f
            if (fade > 0f) {
                // The form owns only the area below the hero after the handover.
                // Isolate DST_IN from the live water behind it.
                val lower = saveLayer(0f,edge,393f*s,h*s,null)
                clipRect(0f,edge,393f*s,h*s)
                layer.alpha=form
                scope.drawLayer(layer)
                dissolve.shader=LinearGradient(0f,edge,0f,edge+blend,
                    Color.argb(((1-fade)*255).toInt(),0,0,0),Color.BLACK,Shader.TileMode.CLAMP)
                drawRect(0f,edge,393f*s,edge+blend,dissolve)
                restoreToCount(lower)
            } else {
                layer.alpha=form
                scope.drawLayer(layer)
            }
            if (back && !takeImage && flight != null) {
                val frame = entry?.hero
                val pose = entry?.departure
                if (fade>0f && pose!=null && frame!=null) {
                    val box=source.box
                    val upper=saveLayer(box.left,box.top,box.right,box.bottom,null)
                    frame.draw(this,flight)
                    // Fade only the surrounding sky/water. The fish stays opaque right
                    // up to the first frame owned by the incoming mesh.
                    val focus=pose.holdRegion(box.left,box.top)
                    dissolve.shader=RadialGradient(focus.x,focus.y,focus.radius,
                        intArrayOf(Color.BLACK,Color.BLACK,Color.argb(((1-fade)*255).toInt(),0,0,0)),
                        floatArrayOf(0f,.72f,1f),Shader.TileMode.CLAMP)
                    drawRect(box.left,box.top,box.right,box.bottom,dissolve)
                    restoreToCount(upper)
                } else frame?.draw(this,flight)
            }
        }
        if (takeImage) entry?.hero = null
        // Preserve just the actual reverse-face heading above the cut. The lower
        // half is already present in the fading form. Never replay the source fish.
        if(back && t>.04f && form>0f && entry!=null && layer!=null && entry.record.id==page.record.id &&
            flight?.key?.record==page.record.id) {
            entry.heading?.let { ink ->
                val position=ink.origin ?: return@let
                c.saved {
                    scale(1/s,1/s)
                    clipRect(source.box.left,source.box.top,source.box.right,source.box.bottom)
                    translate(position.x,position.y)
                    ink.layer.alpha=form*sm(.04f,.36f,t)
                    scope.drawLayer(ink.layer)
                }
            }
        }
        if(t<.45f) entry?.button?.let { b ->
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
        val leap=RealmMotion.leap(h,t)
        val origin=if (back) entry?.departure else null
        val pose=origin?.join(leap,source.box.left,source.box.top,s) ?: leap
        val alpha=if(back) (if(takeImage) 1f else 0f) else sm(.145f,.27f,t)
        if(alpha>0){
            rect.set(image.left/s,image.top/s,image.right/s,image.bottom/s)
            fish.pose(pose,if (back) null else rect,if (back) 0f else RealmMotion.photoFocus(t),
                if(back || t>.81f) -1f else sm(.18f,.81f,t),keepVisible=t>=4.7f,kind=page.style,world=world.now,
                departure=origin,leftPx=source.box.left,topPx=source.box.top,unitPx=s)
            water.swim(c,fish,pose,alpha,t,t in 1.29f..4.75f)
        }
        if(com.yujian.ai.BuildConfig.DEBUG) {
            android.util.Log.d("HomeR21","leap ${t*1000} ${pose.x} ${pose.y*850/h} ${pose.w} ${pose.angle} ${pose.yaw} ${pose.phase} $h $back")
        }
    }
}
