package com.yujian.ai.ui.home.aquaglass

import android.graphics.*
import com.yujian.ai.ui.recognition.v3.FishBox
import com.yujian.ai.ui.recognition.v3.RealmMotion.sm
import kotlin.math.*

/**
 * A late swimming layer must not determine the crop of the original. Fill
 * the visible area only when the entire verified union fits above the lip.
 * Units are the 393-wide page, independent of decoded bitmap resolution.
 */
internal fun protectedPhotoFrame(width: Int, height: Int, edge: Float,
                                primary: FishBox?, extra: FishBox?): androidx.compose.ui.geometry.Rect? {
    if (min(width, height) < 320 || !edge.isFinite() || edge <= 0f ||
        primary?.valid() != true || extra?.valid() == false) return null
    val subject = if (extra == null) primary else primary.union(extra)
    val aspect = width.toFloat() / height
    val w = max(393f, edge * aspect)
    val h = w / aspect
    fun origin(frame: Float, span: Float, a: Double, b: Double, reserve: Float): Float? {
        val minOrigin = max(min(0f, frame - span), -a.toFloat() * span)
        val maxOrigin = min(0f, frame - reserve - b.toFloat() * span)
        if (minOrigin > maxOrigin) return null
        return ((frame - span) * .5f).coerceIn(minOrigin, maxOrigin)
    }
    val x = origin(393f, w, subject.left, subject.right, 0f) ?: return null
    val y = origin(edge, h, subject.top, subject.bottom, 12f) ?: return null
    return androidx.compose.ui.geometry.Rect(x, y, x+w, y+h)
}

/** Physical photo bounds and UVs are shared by the glass, the two-point flip and detail return. */
internal class RealmPhotoPlane(val page:RealmPage,val h:Float) {
    val image=RectF()
    private val ink=Paint(Paint.ANTI_ALIAS_FLAG or Paint.FILTER_BITMAP_FLAG)
    private val lip=Path()
    private val lower=Path()
    private val buffer=RectF()
    private val cut=Rect()
    private val edge=h*HOME_PHOTO_EDGE
    private val field = page.image?.let {
        val b = fieldBounds(androidx.compose.ui.geometry.Rect(0f,0f,393f,edge),it.width.toFloat()/it.height)
        RectF(b.left,b.top,b.right,b.bottom)
    } ?: RectF()
    private val glass=LinearGradient(0f,edge,0f,h,intArrayOf(0x5cd8fff6,0x94244f4f.toInt(),0xad0b383b.toInt(),0xa1247476.toInt(),0xc40e535e.toInt()),
        floatArrayOf(0f,.12f,.36f,.62f,1f),Shader.TileMode.CLAMP)
    private val shade=LinearGradient(0f,0f,0f,h*.3f,0x9209212b.toInt(),0x00002236,Shader.TileMode.CLAMP)
    private fun wave(x:Float)=edge+6.4f*sin(.014f*x-.6f)+2.4f*sin(.025f*x+1.38f)
    private fun crest(x:Float):Float{
        val a=(x-303)/58
        val b=(x-34)/41
        return wave(x)-3.2f-10*exp(-a*a)-6*exp(-b*b)+2.4f*sin(.038f*x-.6f)
    }
    private val arc=Path()
    private val refraction=Path()
    private val lens=LinearGradient(0f,edge-17,0f,edge+9,0x949effef.toInt(),0x4c108da0,Shader.TileMode.CLAMP)
    init {
        arc.moveTo(-2f,crest(-2f))
        for(x in 0..396 step 2) arc.lineTo(x.toFloat(),crest(x.toFloat()))
        refraction.set(arc)
        for(x in 396 downTo -2 step 2) refraction.lineTo(x.toFloat(),wave(x.toFloat())+6+4*cos(.04f*x+2))
        refraction.close()
        val b=page.image
        if(b!=null) {
            val r=b.width.toFloat()/b.height
            val window = page.composition?.takeIf { it.isValid }?.immersive
            val framed = protectedPhotoFrame(b.width,b.height,edge,window?.primary,window?.extra)
            if (framed != null) {
                image.set(framed.left,framed.top,framed.right,framed.bottom)
            } else {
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
        paintPlate(c, reveal)
        paintRim(c, t, water)
    }

    // Blend the same low-frequency surround into exposed margins. The page may
    // have inherited the original rectangle from an earlier attachment generation,
    // so build the edge shaders only after that rectangle has been applied.
    private val fades by lazy(LazyThreadSafetyMode.NONE) {
        val result = mutableListOf<Pair<RectF,Paint>>()
        val texture = page.blur ?: return@lazy result
        val window = page.composition?.immersive
        val guard = window?.primary?.let { a -> window.extra?.let { a.union(it) } ?: a }
        val backdrop = BitmapShader(texture,Shader.TileMode.CLAMP,Shader.TileMode.CLAMP)
        backdrop.setLocalMatrix(Matrix().apply {
            setRectToRect(RectF(0f,0f,texture.width.toFloat(),texture.height.toFloat()),field,Matrix.ScaleToFit.FILL)
        })
        fun band(x:Float,y:Float,dx:Float,dy:Float) {
            if (max(abs(dx),abs(dy)) < 1f) return
            val bounds = if(dx==0f) RectF(image.left,min(y,y+dy),image.right,max(y,y+dy))
                else RectF(min(x,x+dx),image.top,max(x,x+dx),image.bottom)
            val mask = LinearGradient(x,y,x+dx,y+dy,Color.BLACK,Color.TRANSPARENT,Shader.TileMode.CLAMP)
            result += bounds to Paint(Paint.FILTER_BITMAP_FLAG).apply {
                shader=ComposeShader(backdrop,mask,PorterDuff.Mode.DST_IN)
            }
        }
        // With no subject envelope keep the original entirely opaque.
        if (guard != null) {
            fun available(fraction: Double, span: Float) = (fraction.toFloat()*span-3f).coerceIn(0f,min(19f,span*.12f))
            if(image.left>0) band(image.left,0f,available(guard.left,image.width()),0f)
            if(image.right<393) band(image.right,0f,-available(1-guard.right,image.width()),0f)
            if(image.top>0) band(0f,image.top,0f,available(guard.top,image.height()))
            if(image.bottom<edge) band(0f,image.bottom,0f,-available(1-guard.bottom,image.height()))
        }
        result
    }

    fun paintPlate(c: Canvas, reveal: Float) {
        val photo=page.image ?: return
        ink.color=Color.WHITE
        // The lower plate paints its own blur below wave(). Its two sine
        // terms never exceed 8.8 units. Keep a guard band for the clipped
        // boundary and retain the full underlay for translucent photos.
        c.saved {
            val opaquePlate = page.blur?.hasAlpha() == false
            val lowest = if (opaquePlate) edge + 11f else h
            if (opaquePlate) clipRect(0f, 0f, 393f, lowest)
            if (photo.hasAlpha() || reveal < 1f || !image.contains(0f, 0f, 393f, lowest)) {
                page.blur?.let { drawBitmap(it, null, field, ink) }
            }
            ink.alpha=(255*reveal).toInt()
            drawBitmap(photo,null,image,ink)
            if (reveal>=1f) for ((bounds,paint) in fades) drawRect(bounds,paint)
        }
        ink.alpha=255
        ink.shader=shade;c.drawRect(0f,0f,393f,h*.3f,ink);ink.shader=null
        c.saved {
            clipPath(lower)
            page.blur?.let { drawBitmap(it,null,field,ink) }
            ink.shader=glass;drawRect(0f,edge-12,393f,h,ink);ink.shader=null
        }
    }

    // Only the narrow band along the waterline changes on an idle photo.
    // Reset mutable paint because the two display lists may run independently.
    fun paintRim(c: Canvas, t: Float, water: RealmWater) {
        val photo = page.image ?: return
        ink.color = Color.WHITE
        c.saved {
            clipPath(lower)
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
        ink.shader=lens;ink.alpha=255;c.drawPath(refraction,ink);ink.shader=null
        ink.style=Paint.Style.STROKE
        ink.strokeWidth=1.4f;ink.color=0xe8efffff.toInt()
        c.drawPath(arc,ink)
        for(i in 0..3) c.saved {
            translate(0f,when(i){0->7f;1->2f;2->-2.2f;else->0f})
            ink.strokeWidth=when(i){0->7f;1->4f;2->1.25f;else->1.4f}
            ink.color=when(i){0->0x3813464d;1->0x7aa9fafa;2->0x82fffef4.toInt();else->0xdcffffff.toInt()}
            drawPath(lip,ink)
        }
        ink.style=Paint.Style.FILL
        ink.color=0x66edffff
        c.drawRect(29f,h*.764f,364f,h*.764f+.65f,ink)
        water.bloom(c,297f,crest(297f),103f,37f,.48f,true)
        water.bloom(c,297f,crest(297f),64f,9f,.95f,true)
        water.bloom(c,78f,crest(78f),53f,9f,.66f)
        val sun=295+26*sin(.71f*t)
        water.bloom(c,sun,crest(sun),78f,22f,.94f,true)
        water.bloom(c,sun-9,crest(sun),24f,7f,.81f,true)
        water.bloom(c,sun,crest(sun),27f,12f,.88f)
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
