package com.yujian.ai.ui.home.aquaglass

import android.graphics.*
import com.yujian.ai.ui.recognition.v3.HomePose
import com.yujian.ai.ui.recognition.v3.HomeRealmBody
import com.yujian.ai.ui.recognition.v3.RealmMotion
import com.yujian.ai.ui.recognition.v3.RealmMotion.sm
import com.yujian.ai.ui.recognition.v3.RealmMotion.surface
import kotlin.math.*

internal inline fun Canvas.saved(block:Canvas.()->Unit) {
    val n=save()
    try { block() } finally { restoreToCount(n) }
}

internal inline fun Canvas.opacity(alpha:Float,h:Float,block:Canvas.()->Unit){
    if(alpha<=0) return
    if(alpha>=1) { block();return }
    val n=saveLayerAlpha(0f,0f,393f,h,(alpha*255).toInt())
    try { block() } finally { restoreToCount(n) }
}

internal class RealmWater(val h:Float) {
    private val ink=Paint(Paint.ANTI_ALIAS_FLAG or Paint.FILTER_BITMAP_FLAG)
    private val box=RectF()
    private val src=Rect()
    private val edge=Path()
    private val wet=Path()
    private val shade=LinearGradient(0f,h*.58f,0f,h,intArrayOf(0x0001272e,0x54001a20,0x0d00191d,0x46001415),
        floatArrayOf(0f,.35f,.69f,1f),Shader.TileMode.CLAMP)
    private val glow=RadialGradient(0f,0f,1f,Color.WHITE,0x00ffffff,Shader.TileMode.CLAMP)
    private val warm=RadialGradient(0f,0f,1f,0xffffedb0.toInt(),0x00ffe3aa,Shader.TileMode.CLAMP)
    private val line=round(h*.352f)
    private var depth=line
    private var cold=false
    private var amber=false

    fun bloom(c:Canvas,x:Float,y:Float,w:Float,height:Float,alpha:Float,gold:Boolean=false){
        if(alpha<=0) return
        c.saved {
            translate(x,y);scale(w,height)
            ink.shader=if(gold) warm else glow
            ink.alpha=(alpha*255).toInt().coerceIn(0,255)
            drawCircle(0f,0f,1f,ink)
            ink.shader=null;ink.alpha=255
        }
    }
    private fun wave(t:Float) {
        depth=line+1.9f*sin(1.03f*t)
        edge.rewind()
        edge.moveTo(-3f,surface(h,t,-3f))
        for(x in 0..396 step 3) edge.lineTo(x.toFloat(),surface(h,t,x.toFloat()))
        wet.set(edge)
        wet.lineTo(396f,h+1);wet.lineTo(-3f,h+1);wet.close()
    }
    fun background(c:Canvas,page:RealmPage,t:Float) {
        val lake=page.lake ?: return
        val sky=page.sky ?: return
        val water=page.water ?: return
        cold=lake==Lake.Moon
        amber=lake==Lake.Valley || lake==Lake.Reeds
        wave(t)
        ink.color=Color.WHITE
        val shore=depth*lake.horizon/lake.end
        val sy=sky.height*lake.end/(depth+6)
        src.set(0,0,sky.width,(sky.height*lake.end).roundToInt())
        box.set(0f,0f,393f,depth+6)
        c.drawBitmap(sky,src,box,ink)
        val row=(depth-shore)/17
        for(i in 0..16) {
            val y=shore+row*i
            val dx=(3+sin(i+t*1.4f)*2).toInt()
            val py=(sy*(y+sin(t*2+i)*.46f)).toInt()
            src.set(dx,py,sky.width-6+dx,py+ceil(sy*(row+1)).toInt())
            box.set(0f,y,393f,y+row+1)
            c.drawBitmap(sky,src,box,ink)
        }
        if(lake==Lake.Valley) {
            bloom(c,350f,depth*.66f,74f,73f,.65f,true)
            c.drawCircle(350f,depth*.66f,5.3f,ink)
        }
        val s=max(407f/960,(h-line+16)/(1440-lake.line))
        val w=960*s
        val x=(393-w)*lake.align+sin(t*.68f)*3
        val y=depth-lake.line*s
        c.saved {
            box.set(x,y,x+w,y+1440*s)
            // Only the 16-unit band intersects the rippled edge. Below it a scissor suffices.
            saved {
                clipRect(0f,depth+8,393f,h)
                drawBitmap(water,null,box,ink)
            }
            clipRect(0f,depth-8,393f,depth+38)
            clipPath(wet)
            saved {
                clipRect(0f,depth-8,393f,depth+8)
                drawBitmap(water,null,box,ink)
            }
            for(i in 0..9) {
                val sy0=depth+i*3.6f
                val ex=sin(i*.7f+t*2)*1.9f
                src.set(0,((sy0-y)/s).toInt(),water.width,((sy0-y+5)/s).toInt())
                box.set(x+ex,sy0,x+ex+w,sy0+4.3f)
                drawBitmap(water,src,box,ink)
            }
            bloom(c,if(lake==Lake.Reeds||lake==Lake.Lotus) 84f else 311f,depth+6,84f,43f,.35f,amber)
        }
        ink.style=Paint.Style.STROKE
        ink.strokeWidth=4f;ink.color=0x64012838
        c.drawPath(edge,ink)
        ink.strokeWidth=1.35f;ink.color=0xbcf2fff7.toInt()
        c.drawPath(edge,ink)
        ink.style=Paint.Style.FILL
        ink.shader=shade;ink.alpha=255
        c.drawRect(0f,h*.58f,393f,h,ink)
        ink.shader=null
    }

    private data class Hit(val q:Float,val x:Float,val y:Float,val k:Float,val slot:Int)
    private val hits=arrayOfNulls<Hit>(4)
    private val last=FloatArray(4){Float.NaN}
    private var prepared:HomeRealmBody?=null
    fun contacts(body:HomeRealmBody,t:Float) {
        if(t>4.8f) return
        val fresh=prepared!==body
        if(fresh) { hits.fill(null);last.fill(Float.NaN);prepared=body }
        for(i in hits.indices) {
            if(hits[i]!=null) continue
            fun point(time:Float)=body.anchor(RealmMotion.leap(h,time),i%2==1)
            fun delta(time:Float):Float {
                val p=point(time)
                return p.y-surface(h,time,p.x)
            }
            var q=if(fresh) RealmMotion.crossing(i,::delta) else null
            if(q==null && t in 1.45f..3.6f) {
                val d=delta(t)*if(i<2) -1 else 1
                if(last[i]<0 && d>=0) q=t
                last[i]=d
            }
            if(q==null) continue
            val p=point(q)
            hits[i]=Hit(q,p.x,p.y,when(i){0->.64f;1->.91f;2->1.06f;else->.62f},i)
            if(com.yujian.ai.BuildConfig.DEBUG) android.util.Log.d("HomeR21","hit $i $q ${p.x} ${p.y}")
        }
    }
    private fun bursts(c:Canvas,t:Float,front:Boolean) {
        for(hit in hits) {
            if(hit==null) continue
            val dt=t-hit.q
            if(dt !in 0f..1.4f) continue
            val k=hit.k
            val life=1-sm(.1f,1.4f,dt)
            if(!front) {
                ink.style=Paint.Style.STROKE
                for(j in 0..3) {
                    val w=dt*(120-j*18)+7
                    ink.strokeWidth=1.4f-j*.23f
                    ink.color=Color.argb((life*154).toInt(),213,255,255)
                    c.drawOval(hit.x-w,hit.y-w*.12f,hit.x+w,hit.y+w*.12f,ink)
                }
                ink.style=Paint.Style.FILL
                bloom(c,hit.x,hit.y,58*k,9f,life*.67f,!cold)
                val crest=1-sm(.04f,.55f,dt)
                if(crest>0) for(j in -2..2) {
                    val x=hit.x+j*k*dt*42
                    val y=hit.y-56*k*dt*crest
                    bloom(c,x,y,9*k,5+24*crest*k,.43f*crest,!cold)
                }
            }
            var seed=128+hit.slot*31+if(front) 317 else 0
            fun random():Float {seed=seed*1664525+1013904223;return (seed ushr 8)/16777216f}
            for(j in 0 until ((if(front)52 else 120)*k).toInt()) {
                val age=dt-.079f*random()
                val vx=(random()-.5f)*312*k
                val vy=(53+random()*258)*sqrt(k)
                val r=.58f+random().pow(3)*2.44f
                val x=hit.x+age*vx
                val y=hit.y+age*(543*age-vy)
                if(age<0 || y>hit.y+4 || x !in -4f..397f) continue
                ink.color=Color.argb((life*183).toInt(),if(cold)178 else 238,251,255)
                c.drawOval(x-r,y-r*1.22f,x+r,y+r*1.22f,ink)
                if(r>1.3f){
                    ink.color=Color.WHITE
                    c.drawCircle(x-r*.3f,y-r*.4f,r*.46f,ink)
                }
            }
        }
    }
    fun swim(c:Canvas,fish:HomeRealmBody,p:HomePose,alpha:Float,t:Float,launch:Boolean) {
        if(alpha<=0) return
        wave(t)
        if(launch) {
            bursts(c,t,false)
            if(t in 1.62f..3.22f) {
                // A reflection samples only the exposed sliver above the moving surface.
                for(i in 0..5) c.saved {
                    clipPath(wet)
                    clipRect(0f,depth+i*15.6f,393f,depth+(i+1)*15.6f)
                    translate(sin(i*1.7f+t*9)*(i+2)*.56f,depth*2)
                    scale(1f,-1f)
                    @Suppress("DEPRECATION")
                    clipPath(wet,Region.Op.DIFFERENCE)
                    fish.draw(c,(1-i/6f)*.39f)
                }
            }
        }
        c.saved {
            if(launch) clipPath(wet)
            translate(7f,13f)
            fish.draw(c,alpha*.18f,true)
        }
        fish.draw(c,alpha)
        if(launch){
            val air=sm(1.61f,1.99f,t)*(1-sm(2.72f,3.15f,t))
            if(air>0) {
                val spot=fish.anchor(p,false)
                bloom(c,spot.x+18,spot.y,17f,8f,.32f*air,!cold)
            }
            c.saved {
                clipPath(wet)
                fish.draw(c,alpha*.16f,true)
            }
            bursts(c,t,true)
        }
        ink.style=Paint.Style.STROKE
        for(i in 0 until 22) {
            val x=(i*117%387)+3f+4*sin(t+i)
            val y=depth+12+((i*67f-t*18)%(h*.45f)+h*.45f)%(h*.45f)
            ink.color=0x42d2ffff;ink.strokeWidth=.58f
            c.drawCircle(x,y,.64f+(i%6)*.31f,ink)
        }
        ink.style=Paint.Style.FILL
    }
}
