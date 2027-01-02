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
    // The R3 sky falls off toward the water. Keep the bright Valley sky
    // free of the vertical wash, and shade the title side in every scene.
    private val skyShade = LinearGradient(0f, 0f, 0f, h * .352f,
        intArrayOf(0xa6031e31.toInt(), 0x400c2633, 0x00021622),
        floatArrayOf(0f, .46f, 1f), Shader.TileMode.CLAMP)
    private val shoreShade = LinearGradient(0f, 0f, 393f * .54f, 0f,
        0x64011d2d, 0x00011d2d, Shader.TileMode.CLAMP)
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
    // Dynamic stroked paths trigger separate coverage masks on software Vulkan.
    // Reuse segment buffers and draw crest runs together at similar luminance.
    private val lines=Array(6){ FloatArray(22*8*4) }
    private val counts=IntArray(6)
    private val tailLines=FloatArray(2*11*4)
    private val deep=RadialGradient(0f,0f,1f,0xff001922.toInt(),0x00001922,Shader.TileMode.CLAMP)
    private var axis=346f
    private var slope=.54f
    fun sun(x:Float,y:Float,t:Float):Float {
        val z=y-line
        val dx=x-axis+slope*z+10*sin(.71f*t+.009f*z)
        val k=dx/(42+.22f*max(z,0f))
        return exp(-k*k)*(.64f+.36f*sin(dx*.098f+1.77f*t))
    }
    fun shadow(c:Canvas,p:HomePose,alpha:Float) {
        c.saved {
            translate(p.x,p.y+p.w*.173f)
            scale(p.w*.41f,p.w*.085f)
            ink.shader=deep;ink.alpha=(68*alpha).toInt()
            drawCircle(0f,0f,1f,ink)
            ink.shader=null;ink.alpha=255
        }
    }
    private fun ring(c:Canvas,x:Float,y:Float,r:Float,k:Float,aspect:Float) {
        if(k<.01f) return
        ink.color=if(amber)0xffffe9ac.toInt() else 0xffcefffa.toInt()
        ink.alpha=(255*k).toInt().coerceIn(0,255)
        ink.style=Paint.Style.STROKE;ink.strokeWidth=.86f
        c.drawOval(x-r,y-r*aspect,x+r,y+r*aspect,ink)
        ink.style=Paint.Style.FILL
    }
    fun wake(c:Canvas,body:HomeRealmBody,p:HomePose,t:Float,seed:Int,z:Float){
        val x=body.tail.x
        val y=body.tail.y
        val k=p.flight
        val size=p.w/320
        val a=cos(p.yaw)
        val wave=sm(210f,32f,max(0f,p.y-line))*(.25f+.6f*p.amp)
        if(wave>.025f) for(i in 0..1){
            val f=(t*.83f+i*.5f+.14f*seed)%1
            ring(c,x-12*a*f,surface(h,t,x)+3,8+f*(26+24*size),wave*.54f*sin(3.14159f*f)*z,.09f)
        }
        ink.color=0xffcefffa.toInt()
        repeat(if(k>.1f)16 else 6){j->
            val f=(t*(.51f+k*.12f)+j*.347f)%1
            val v=sin(j*4.77f+seed+t*.96f)
            ink.alpha=(186*z*sin(3.14159f*f)).toInt()
            c.drawCircle(x+a*f*(27+35*size+55*k)+v*f*16,y-f*(24+35*size)+v*f*(11+32*k),
                (.55f+j%3*.39f)*(.45f+.54f*size+k*.4f),ink)
        }
        ink.style=Paint.Style.STROKE;ink.strokeWidth=.66f;ink.alpha=(255*z*(.06f+.17f*k)).toInt()
        var at=0
        for(j in -1..1 step 2){
            var lastX=x
            var lastY=y
            for(i in 1..11) {
                val u=i/11f
                tailLines[at++]=lastX
                tailLines[at++]=lastY
                lastX=x+a*u*(29+58*k)*size
                lastY=y+j*u*(9+17*k)+sin(u*3-p.phase*.7f)*u*5
                tailLines[at++]=lastX
                tailLines[at++]=lastY
            }
        }
        c.drawLines(tailLines,ink)
        ink.style=Paint.Style.FILL;ink.alpha=255
    }
    private fun weather(c:Canvas,lake:Lake,world:RealmWorld) {
        val t=world.now
        when(lake) {
            Lake.Valley -> for(i in 0..3) bloom(c,100+82*i+19*sin(.21f*t+i),depth-33+3*sin(.6f*t+i),
                87f+i*11,7f+i,.14f+.055f*sin(.65f*t+i))
            Lake.Alpine -> for(i in 0..2) c.saved {
                translate(259+37*i+19*cos(.37f*t+i),depth+65);rotate(28+3*sin(.42f*t+i))
                bloom(c,0f,0f,4f+4*i,115f,.14f)
            }
            Lake.Reeds -> for(i in 0..57){
                val f=.5f+.5f*sin(t*2.7f+47*i)
                val x=63+42*sin(i*15.8f+sin(t*.72f+i)*.2f)
                val y=depth-3-35f*(i%29)/29
                ink.color=0xfffff4c7.toInt();ink.alpha=(227*f*f*f).toInt()
                c.drawOval(x-1.2f-i%7*.62f,y-.62f,x+1.2f+i%7*.62f,y+.62f,ink)
            }
            Lake.Lotus -> for(i in 0..22) {
                val f=(i*.2341f+t*.76f)%1
                val x=14f+i*59%370
                val y=depth-7-i*29%53
                if(f<.31f){
                    val py=y-(.31f-f)*566
                    ink.color=0xffe1fcff.toInt();ink.alpha=(110*f/.31f).toInt();ink.strokeWidth=.78f
                    c.drawLine(x+4,py-14,x,py,ink)
                } else ring(c,x,y,1+33*(f-.31f),.63f*(1-sm(.35f,1f,f)),.115f)
            }
            Lake.Moon -> {
                bloom(c,339f,depth*.282f,46f,46f,.27f)
                for(i in 0..15) {
                    val f=.5f+.5f*sin(1.07f*t+26.47f*i)
                    bloom(c,i*107%393+12*sin(.62f*t+i),depth-9-i*24%77+6*cos(t*.7f+i),4.4f,4.4f,f*f*.61f,true)
                }
            }
        }
        ink.style=Paint.Style.STROKE;ink.strokeWidth=.96f
        ink.color=if(cold)0xffb7dfff.toInt() else if(amber)0xffffdf82.toInt() else 0xffc3fffb.toInt()
        counts.fill(0)
        for(j in 0..21){
            val x0=j*97%393+8*sin(t*.57f+j)
            val fy=6+j%7*3.8f
            val light=(.08f+sun(x0,depth+fy,t)*.38f)*(.54f+.46f*sin(j+t*2))
            if(light<.012f) continue
            val group=(sqrt(light)*9).toInt().coerceIn(0,5)
            val points=lines[group]
            var n=counts[group]
            val step=1.8f+1.4f*sin(t*.62f+j)
            var lastX=0f
            var lastY=0f
            for(i in -8..8 step 2){
                val x=x0+i*step
                val y=surface(h,t,x)+fy+sin(x*.064f+j+t)*1.7f
                if(i!= -8) {
                    points[n++]=lastX;points[n++]=lastY
                    points[n++]=x;points[n++]=y
                }
                lastX=x;lastY=y
            }
            counts[group]=n
        }
        for(i in counts.indices) if(counts[i]!=0){
            ink.alpha=(255*(i+.5f)*(i+.5f)/81).roundToInt()
            c.drawLines(lines[i],0,counts[i],ink)
        }
        ink.style=Paint.Style.FILL
        for(drop in world.touches){
            val dt=t-drop.time
            ring(c,drop.x,drop.y,7+77*dt,.69f*(1-sm(.03f,1.18f,dt)),.36f)
            if(dt>.13f) ring(c,drop.x,drop.y,3+61*(dt-.13f),.47f*(1-sm(.12f,1.26f,dt)),.36f)
            bloom(c,drop.x,drop.y,46f,22f,.25f*(1-sm(0f,.76f,dt)))
        }
        world.wave?.let {
            val q=t-it.time
            if(q>0 && q<1.68f){
                ring(c,it.x,depth+3,13+124*q,.64f*(1-sm(.22f,1.68f,q)),.12f)
                ring(c,it.x,depth+2,5+97*q,.47f*(1-sm(.12f,1.36f,q)),.083f)
            }
        }
        ink.alpha=255
    }
    fun background(c:Canvas,art:RealmArt,world:RealmWorld) {
        val lake=art.lake
        val sky=art.sky
        val water=art.water
        val t=world.now
        axis=lake.sunX
        slope=lake.slope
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
        if (lake != Lake.Valley) {
            ink.shader = skyShade
            c.drawRect(0f, 0f, 393f, depth, ink)
        }
        ink.shader = shoreShade
        c.drawRect(0f, depth - 100f, 393f * .54f, depth, ink)
        ink.shader = null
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
        weather(c,lake,world)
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
    private var prepared:Any?=null
    private var fall:com.yujian.ai.ui.recognition.v3.RealmWave?=null
    fun contacts(body:HomeRealmBody,t:Float,world:RealmWorld,run:Any,rightward:Boolean,projection:EntryProjection?=null) {
        if(prepared!==run) {
            prepared=run
            val start=world.now-t
            fall=null
            hits.fill(null)
            for(i in hits.indices) {
                fun point(time:Float):PointF {
                    val lane=RealmMotion.lane(RealmMotion.leap(h,time),rightward)
                    return body.anchor(projection?.project(time,lane) ?: lane,i%2==1)
                }
                val q=RealmMotion.crossing(i){ time ->
                    val p=point(time)
                    p.y-surface(h,start+time,p.x)
                } ?: continue
                val p=point(q)
                hits[i]=Hit(q,p.x,p.y,when(i){0->.64f;1->.91f;2->1.06f;else->.62f},i)
                if(i==2) fall=com.yujian.ai.ui.recognition.v3.RealmWave(start+q,p.x,line)
                if(com.yujian.ai.BuildConfig.DEBUG) android.util.Log.d("HomeR21","hit $i $q ${p.x} ${p.y}")
            }
        }
        fall?.let { if(world.now>=it.time) world.wave=it }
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
        if(launch) c.saved {
            clipPath(wet)
            translate(7f,13f)
            fish.draw(c,alpha*.18f,true)
        } else shadow(c,p,alpha)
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
