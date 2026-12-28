package com.yujian.ai.ui.home.aquaglass

import android.graphics.*
import android.util.Log
import androidx.compose.runtime.*
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlin.math.*

internal fun goldBound(page:GoldPage,verification:FishFilmVerification?,digest:String?,flight:SaveDestinationKey?,
                       ambiguous:Boolean):Boolean {
    val record=verification?.record ?: return false
    if(ambiguous || verification.decision==FishFilmDecision.OFF || verification.pathBytes?.isNotEmpty()!=true ||
        record.ownerScope!=page.owner || page.owner.isBlank() || record.recordId!=page.record ||
        !page.client.isNullOrBlank() && record.clientRecordId!=page.client ||
        record.generation<1 || record.pathSha256.isBlank() || record.attemptId.isBlank()) return false
    if(flight!=null) return flight.owner==page.owner && flight.record==page.record && flight.version==page.version &&
        flight.home && flight.attempt==record.attemptId && flight.client==record.clientRecordId
    return digest?.length==64 && record.sourceSha256.equals(digest,true)
}

/** Only private, bounded textures live here. No source ownership transfer or GPU readback. */
internal class HomeGoldLayer private constructor(
    val stamp:GoldStamp,
    private val slot:HomePhotoSlot,
    private val texture:GoldTexture,
    private val base:Bitmap,
    private val border:Bitmap,
    private val shadow:Bitmap,
    private val offset:IntArray,
    private val left:Float,private val top:Float,
    private val sx:Float,private val sy:Float,
    private val limit:Double,
) {
    var preparedNs=0L
    private val paint=Paint(Paint.ANTI_ALIAS_FLAG or Paint.FILTER_BITMAP_FLAG)
    private val lit=Bitmap.createBitmap(base.width,base.height,Bitmap.Config.ARGB_8888)
    private val nx=(base.width/5).coerceIn(12,120)
    private val ny=(base.height/5).coerceIn(12,156)
    private val verts=FloatArray((nx+1)*(ny+1)*2)
    private val axis=texture.axis
    private val unit=axis.length/710
    private val depth=limit*when {
        !axis.directed -> 36
        texture.deep -> 166
        else -> 134
    }
    private val drift=if(texture.deep) -6.0 else 5.0

    fun draw(canvas:Canvas,p:GoldPose) {
        val photo=if(p.gain==0.0) base else lit.apply {
            setPixels(texture.shine(p),0,width,0,0,width,height)
        }
        var index=0
        for(row in 0..ny) for(col in 0..nx) {
            GoldDepth.project(verts,index,base.width.toDouble()*col/nx,base.height.toDouble()*row/ny,
                axis,p,depth,unit*limit,drift)
            index+=2
        }
        val save=canvas.save()
        try {
            with(slot.viewport) { canvas.clipRect(left,top,right,bottom) }
            with(slot.dst) { canvas.clipRect(left,top,right,bottom) }
            canvas.translate(left,top)
            canvas.scale(sx,sy)
            // Seal exposed edges with adjacent background sampled once at preparation.
            paint.color=Color.WHITE
            paint.alpha=(min(1.0,max(p.head,p.tail)*limit*4)*255).roundToInt()
            canvas.drawBitmap(border,0f,0f,paint)
            paint.color=0xff082c31.toInt()
            paint.alpha=((.69*p.head+.17*p.tail)*limit*255).roundToInt()
            canvas.drawBitmap(shadow,offset[0]-(18*unit*p.head*limit).toFloat(),
                offset[1]+(28*unit*p.head*limit).toFloat(),paint)
            paint.color=Color.WHITE
            canvas.drawBitmapMesh(photo,nx,ny,verts,0,null,0,paint)
        } finally { canvas.restoreToCount(save) }
    }

    companion object {
        fun prepare(bitmap:Bitmap,pathBytes:ByteArray,stamp:GoldStamp,slot:HomePhotoSlot):HomeGoldLayer {
            require(!bitmap.isRecycled && bitmap.generationId==stamp.generation)
            val width=bitmap.width
            val height=bitmap.height
            val path=requireNotNull(FishContourMaskBuilder.buildPath(pathBytes,width.toFloat(),height.toFloat(),0f,0f))
            val area=RectF()
            path.computeBounds(area,true)
            area.inset(-5f,-5f)
            require(area.intersect(0f,0f,width.toFloat(),height.toFloat()) && area.width()>12 && area.height()>12)
            val k=min(1f,780f/max(area.width(),area.height()))
            val w=ceil(area.width()*k).toInt()
            val h=ceil(area.height()*k).toInt()
            val transform=Matrix().apply {
                setRectToRect(area,RectF(0f,0f,w.toFloat(),h.toFloat()),Matrix.ScaleToFit.FILL)
            }
            path.transform(transform)
            val scratch=Bitmap.createBitmap(w,h,Bitmap.Config.ARGB_8888)
            val canvas=Canvas(scratch)
            canvas.drawBitmap(bitmap,transform,Paint(Paint.FILTER_BITMAP_FLAG))
            val pixels=IntArray(w*h)
            scratch.getPixels(pixels,0,w,0,0,w,h)
            scratch.eraseColor(0)
            canvas.drawPath(path,Paint(Paint.ANTI_ALIAS_FLAG).apply { color=Color.WHITE })
            val cut=IntArray(w*h)
            scratch.getPixels(cut,0,w,0,0,w,h)
            for(i in cut.indices) cut[i]=(cut[i] and -0x1000000) or (pixels[i] and 0xffffff)
            val axis=GoldAxis.inspect(w,cut)
            val texture=GoldTexture(w,h,cut,axis)
            val photo=Bitmap.createBitmap(cut,w,h,Bitmap.Config.ARGB_8888)
            val patch=IntArray(cut.size)
            // Fill from the nearest real exterior pixel, along the shorter scan direction.
            val distances=IntArray(cut.size) { Int.MAX_VALUE }
            fun scan(start:Int,step:Int,size:Int) {
                var donor=-1
                for(n in 0 until size) {
                    val i=start+step*n
                    if(cut[i] ushr 24==0) donor=n
                    else if(donor>=0 && n-donor<distances[i]) {
                        distances[i]=n-donor
                        patch[i]=pixels[start+step*donor]
                    }
                }
            }
            for(y in 0 until h) { scan(y*w,1,w); scan(y*w+w-1,-1,w) }
            for(x in 0 until w) { scan(x,w,h); scan(x+w*(h-1),-w,h) }
            scratch.setPixels(patch,0,w,0,0,w,h)
            val offset=IntArray(2)
            val shadow=photo.extractAlpha(Paint().apply {
                maskFilter=BlurMaskFilter(max(1f,(axis.length*12/710).toFloat()),BlurMaskFilter.Blur.NORMAL)
            },offset)
            // Attenuate projection before a previously visible extremity would hit a slot edge.
            val left=slot.mapX(area.left)
            val top=slot.mapY(area.top)
            val sx=(slot.mapX(area.right)-left)/w
            val sy=(slot.mapY(area.bottom)-top)/h
            val limit=projectionRoom(slot,left,top,sx,sy,texture)
            require(!bitmap.isRecycled && bitmap.generationId==stamp.generation)
            Log.d("HG22",axis.evidence)
            return HomeGoldLayer(stamp,slot,texture,photo,scratch,shadow,offset,left,top,sx,sy,limit)
        }

        private fun projectionRoom(slot:HomePhotoSlot,left:Float,top:Float,sx:Float,sy:Float,texture:GoldTexture):Double {
            val v=slot.viewport
            val lowX=(max(v.left,slot.dst.left.toFloat())-left)/sx
            val lowY=(max(v.top,slot.dst.top.toFloat())-top)/sy
            val highX=(min(v.right,slot.dst.right.toFloat())-left)/sx
            val highY=(min(v.bottom,slot.dst.bottom.toFloat())-top)/sy
            val axis=texture.axis
            var limit=1.0
            val peak=GoldPose.at(418.0)
            val out=FloatArray(2)
            fun check(origin:Double,delta:Double,lo:Float,hi:Float) {
                if(origin<=lo || origin>=hi || abs(delta)<.001) return
                val room=if(delta>0) hi-origin else origin-lo
                limit=min(limit,room/abs(delta))
            }
            val w=texture.width; val h=texture.height
            val margin=axis.length*.012
            val fullX=lowX<margin || highX>w-margin
            val fullY=lowY<margin || highY>h-margin
            for(i in texture.base.indices step 3) {
                if(texture.base[i] ushr 24<128) continue
                val x=i%w+.5; val y=i/w+.5
                GoldDepth.project(out,0,x,y,axis,peak,if(!axis.directed)36.0 else if(texture.deep)166.0 else 134.0,
                    axis.length/710,if(texture.deep)-6.0 else 5.0)
                if(fullX) check(x,out[0]-x,if(lowX<margin) lowX else -w.toFloat(),if(highX>w-margin) highX else 2f*w)
                if(fullY) check(y,out[1]-y,if(lowY<margin) lowY else -h.toFloat(),if(highY>h-margin) highY else 2f*h)
            }
            return limit.coerceIn(.01,1.0)
        }
    }
}

@Composable
internal fun rememberGoldLayer(stamp:GoldStamp?,slot:HomePhotoSlot?,source:Bitmap?,path:ByteArray?,
                               clock:com.yujian.ai.ui.home.HomeMotionState):HomeGoldLayer? {
    var ready by remember(stamp,slot,source) { mutableStateOf<HomeGoldLayer?>(null) }
    LaunchedEffect(stamp,slot,source,path) {
        if(stamp==null || slot==null || source==null || path==null) return@LaunchedEffect
        try {
            val layer=withContext(Dispatchers.Default) { HomeGoldLayer.prepare(source,path,stamp,slot) }
            if(!source.isRecycled && source.generationId==stamp.generation) {
                layer.preparedNs=clock.sceneTimeNanos
                ready=layer
            }
        } catch(e:CancellationException) {
            throw e
        } catch(_:OutOfMemoryError) {
            Log.w("HG22","LOW_MEMORY")
        } catch(e:Exception) {
            Log.w("HG22","PREP_REJECTED "+e.javaClass.simpleName)
        }
    }
    return ready
}
