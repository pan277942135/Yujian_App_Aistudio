package com.yujian.ai.ui.home.aquaglass

import android.graphics.*
import com.yujian.ai.ui.recognition.v3.RealmMotion.sm
import kotlin.math.*

/** Physical photo bounds and UVs are shared by the glass, the two-point flip and detail return. */
internal class RealmPhotoPlane(val page:RealmPage,val h:Float) {
    val image=RectF()
    private val ink=Paint(Paint.ANTI_ALIAS_FLAG or Paint.FILTER_BITMAP_FLAG)
    private val lip=Path()
    private val lower=Path()
    private val buffer=RectF()
    private val cut=Rect()
    private val edge=h*.663f
    private val glass=LinearGradient(0f,edge,0f,h,intArrayOf(0x4916717a,0x873a9897.toInt(),0xa83f9298.toInt(),0xd21a434c.toInt()),
        floatArrayOf(0f,.22f,.61f,1f),Shader.TileMode.CLAMP)
    private val shade=LinearGradient(0f,0f,0f,h*.3f,0x9209212b.toInt(),0x00002236,Shader.TileMode.CLAMP)
    private fun wave(x:Float)=edge+6.4f*sin(.014f*x-.6f)+2.4f*sin(.025f*x+1.38f)
    init {
        val b=page.image
        if(b!=null) {
            val r=b.width.toFloat()/b.height
            val crop=page.composition?.takeIf { it.isValid }?.cropNorm
            val fish=page.body
            val cx=crop?.center?.x ?: .5f
            val cy=crop?.center?.y ?: .5f
            val mid=if(r>=1) .414f else .426f
            var w=min(393f,.458f*h*r)
            var y=mid*h
            if(fish!=null) {
                val span=abs(fish.tailX-fish.mouthX)
                val rise=abs(fish.tailY-fish.mouthY)
                w=when {
                    rise>.56f && r<.95f -> max(393f,.683f*h*r)
                    span>.56f && rise<.4f -> 393f
                    r<.96f -> min(.53f*h*r,393f)
                    else -> min(393f,.458f*h*r)
                }
                if(rise>.56f) y=.3185f*h
                w=min(w,min(389/max(span,.1f),(.63f*h)*r/max(.1f,rise)))
            }
            if(min(b.width,b.height)<320) w=min(w,b.width*1.36f)
            val ht=w/r
            var x=196.5f-w*cx
            var top=when {
                fish!=null && abs(fish.tailX-fish.mouthX)>.56f && ht>edge -> .414f*h-.56f*ht
                fish!=null && abs(fish.tailY-fish.mouthY)>.56f -> -.023f*h
                else -> y-ht*cy
            }
            if(fish==null || w<393f) x=(393-w)/2
            if(fish==null || ht<edge) top=top.coerceIn(0f,max(0f,edge-ht))
            if(fish!=null){
                x=x.coerceIn(2-min(fish.mouthX,fish.tailX)*w,max(2-min(fish.mouthX,fish.tailX)*w,391-max(fish.mouthX,fish.tailX)*w))
                top=top.coerceIn(4-min(fish.mouthY,fish.tailY)*ht,max(4-min(fish.mouthY,fish.tailY)*ht,edge-8-max(fish.mouthY,fish.tailY)*ht))
            }
            image.set(x,top,x+w,top+ht)
        }
        lip.moveTo(-2f,wave(-2f))
        for(x in 0..396 step 2) lip.lineTo(x.toFloat(),wave(x.toFloat()))
        lower.set(lip);lower.lineTo(396f,h);lower.lineTo(-2f,h);lower.close()
    }

    fun endpoint(s:Float):PhotoEndpoint {
        val box=androidx.compose.ui.geometry.Rect(0f,0f,393*s,edge*s)
        return PhotoEndpoint(box,androidx.compose.ui.geometry.Rect(image.left*s,image.top*s,image.right*s,image.bottom*s),0f,0f)
    }

    fun paint(c:Canvas,t:Float,reveal:Float,water:RealmWater) {
        val photo=page.image ?: return
        ink.color=Color.WHITE
        buffer.set(0f,0f,393f,h)
        page.blur?.let { c.drawBitmap(it,null,buffer,ink) }
        ink.alpha=(255*reveal).toInt()
        c.drawBitmap(photo,null,image,ink)
        ink.alpha=255
        ink.shader=shade;c.drawRect(0f,0f,393f,h*.3f,ink);ink.shader=null
        c.saved {
            clipPath(lower)
            page.blur?.let { drawBitmap(it,null,buffer,ink) }
            ink.shader=glass;drawRect(0f,edge-12,393f,h,ink);ink.shader=null
            // Reflect and refract local source columns along the non-planar interface.
            for(i in 0..65) {
                val x=i*6f
                val y=wave(x)
                val u=((x-image.left+4*sin(t+x*.04f))/image.width()*photo.width).toInt().coerceIn(0,photo.width-1)
                val v=((y-image.top)/image.height()*photo.height).toInt().coerceIn(1,photo.height)
                cut.set(u,max(0,v-52),min(photo.width,u+max(1,photo.width/66)),v)
                buffer.set(x,y-2,x+6.3f,y+9+3*sin(t+x*.031f))
                ink.alpha=97
                drawBitmap(photo,cut,buffer,ink)
            }
        }
        ink.style=Paint.Style.STROKE
        for(i in 0..3) c.saved {
            translate(0f,when(i){0->7f;1->2f;2->-2.2f;else->0f})
            ink.strokeWidth=when(i){0->7f;1->4f;2->1.25f;else->1.4f}
            ink.color=when(i){0->0x3813464d;1->0x7aa9fafa;2->0x82fffef4.toInt();else->0xdcffffff.toInt()}
            drawPath(lip,ink)
        }
        ink.style=Paint.Style.FILL
        ink.color=0x66edffff
        c.drawRect(29f,h*.764f,364f,h*.764f+.65f,ink)
        val sun=295+26*sin(.71f*t)
        water.bloom(c,sun,wave(sun)-7,78f,22f,.94f,true)
        water.bloom(c,sun-9,wave(sun)-8,24f,7f,.81f,true)
        water.bloom(c,sun,wave(sun)-4,27f,12f,.88f)
        for(i in 0..20) {
            val x=(i*73+46)%386+3f
            val y=wave(x)-4-i%4*2
            val r=if(i==0) 7f else .78f+i%5*.42f
            ink.color=0x589bffff;c.drawCircle(x,y,r,ink)
            ink.style=Paint.Style.STROKE;ink.strokeWidth=.85f
            ink.color=0x95062332.toInt();c.drawArc(x-r,y-r,x+r,y+r,8f,161f,false,ink)
            ink.color=0xddffffff.toInt();c.drawArc(x-r,y-r,x+r,y+r,206f,113f,false,ink)
            ink.style=Paint.Style.FILL;c.drawCircle(x-r*.28f,y-r*.38f,r*.31f,ink)
        }
    }
}
