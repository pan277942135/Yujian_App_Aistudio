package com.yujian.ai.ui.recognition.v3

import android.graphics.Bitmap
import com.yujian.ai.ai.NormalizedFishBox
import kotlin.math.*

/** Competitive geodesic reconstruction. Boxes seed the interior, never define a cut line.
 * All costs live on the same upright photo grid regardless of which instance was selected. */
internal object InstanceOwnership {
    private const val INF=1_000_000f
    private const val MAX_EDGE=384

    class Map(val w:Int,val h:Int,val labels:ByteArray) {
        fun owner(x:Float,y:Float):Int {
            if(x !in 0f..1f || y !in 0f..1f) return 0
            return labels[min(h-1,(y*h).toInt())*w+min(w-1,(x*w).toInt())].toInt()
        }
    }

    fun inspect(photo:Bitmap,main:NormalizedFishBox,others:List<NormalizedFishBox>,expired:()->Boolean):Map? {
        if(others.isEmpty() || expired()) return null
        val scale=min(1f,MAX_EDGE.toFloat()/max(photo.width,photo.height))
        val w=max(1,(photo.width*scale).roundToInt())
        val h=max(1,(photo.height*scale).roundToInt())
        val sample=Bitmap.createScaledBitmap(photo,w,h,true)
        val rgb=IntArray(w*h)
        try { sample.getPixels(rgb,0,w,0,0,w,h) } finally { if(sample!==photo) sample.recycle() }
        return classify(rgb,w,h,main,others,expired)
    }

    fun classify(rgb:IntArray,w:Int,h:Int,main:NormalizedFishBox,others:List<NormalizedFishBox>,
                 expired:()->Boolean={false}):Map? {
        require(rgb.size==w*h)
        val rivals=others.distinct().filter{it!=main && it.isValidNormalized()}
        if(rivals.isEmpty() || rivals.size>8) return null
        val horizontal=FloatArray(rgb.size)
        val vertical=FloatArray(rgb.size)
        fun cost(a:Int,b:Int):Float {
            val d=abs((a and 255)-(b and 255))+abs((a shr 8 and 255)-(b shr 8 and 255))+
                abs((a shr 16 and 255)-(b shr 16 and 255))
            return 1f+min(48f,d*d*.00058f)
        }
        for(i in rgb.indices) {
            if(i%w>0) horizontal[i]=cost(rgb[i],rgb[i-1])
            if(i>=w) vertical[i]=cost(rgb[i],rgb[i-w])
        }
        // Independent fields make ambiguous ties invariant under detector order.
        fun field(box:NormalizedFishBox):FloatArray? {
            val a=FloatArray(w*h){ INF }
            val dx=(box.x2-box.x1)*w
            val dy=(box.y2-box.y1)*h
            val cx=(box.x2+box.x1)*w*.5f
            val cy=(box.y2+box.y1)*h*.5f
            if(min(dx,dy)<3f) return null
            val rx=dx*(if(dx>dy) .29f else .13f)
            val ry=dy*(if(dy>dx) .29f else .13f)
            for(y in max(0,(cy-ry).toInt())..min(h-1,(cy+ry).toInt()))
                for(x in max(0,(cx-rx).toInt())..min(w-1,(cx+rx).toInt())) {
                    val u=(x+.5f-cx)/rx
                    val v=(y+.5f-cy)/ry
                    if(u*u+v*v<=1) a[y*w+x]=0f
                }
            // Bounded two-way sweeps permit paths around a fin or a high contrast edge.
            repeat(3) {
                if(expired()) return null
                for(i in a.indices) {
                    if(i%w>0) a[i]=min(a[i],a[i-1]+horizontal[i])
                    if(i>=w) a[i]=min(a[i],a[i-w]+vertical[i])
                }
                for(i in a.lastIndex downTo 0) {
                    if(i%w<w-1) a[i]=min(a[i],a[i+1]+horizontal[i+1])
                    if(i<a.size-w) a[i]=min(a[i],a[i+w]+vertical[i+w])
                }
            }
            return a
        }
        val own=field(main) ?: return null
        val rival=FloatArray(rgb.size){INF}
        for(box in rivals) {
            val b=field(box) ?: return null
            for(i in b.indices) rival[i]=min(rival[i],b[i])
        }
        return Map(w,h,ByteArray(rgb.size){i->
            val margin=1f+.035f*min(own[i],rival[i])
            when {
                own[i]+margin<rival[i] -> 1
                rival[i]+margin<own[i] -> -1
                else -> 0
            }
        })
    }
}
