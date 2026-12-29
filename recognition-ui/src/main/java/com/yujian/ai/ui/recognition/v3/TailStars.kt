package com.yujian.ai.ui.recognition.v3

import android.graphics.*
import androidx.compose.ui.geometry.Offset
import kotlin.math.*
import com.yujian.ai.ui.recognition.v3.TailWater.ease

/** One deterministic constellation per projected mask. Coordinates use the 420-wide plane. */
internal class TailStars(
    private val w:Int, private val h:Int, private val dx:Float, private val dy:Float,
    private val distance:FloatArray, nx:FloatArray, ny:FloatArray, private val unit:Float
) {
    private class Star(val x:Float,val y:Float,val nx:Float,val ny:Float,val d:Float,
        val tier:Int,val radius:Float,val phase:Float,val speed:Float,val amp:Float,val hero:Boolean)
    private val points=ArrayList<Star>(1136)
    val receipts=StarReceipts()
    val hasBothSides get()=points.count { it.hero }>=2
    private val dst=RectF()
    private val paint=Paint(Paint.FILTER_BITMAP_FLAG or Paint.ANTI_ALIAS_FLAG).apply {
        xfermode=PorterDuffXfermode(PorterDuff.Mode.SCREEN)
    }
    private val sprites=arrayOf(sprite(32,0,0f),sprite(160,6,.15f),sprite(192,8,-.23f),sprite(224,8,.15f))
    private fun index(x:Float,y:Float):Int {
        if(x<2 || x>w*dx-2 || y<2 || y>h*dy-2) return -1
        return (y/dy).toInt()*w+(x/dx).toInt()
    }
    init {
        val random=TailWater.Seed()
        val rim=ArrayList<Int>()
        var l=w; var r=0; var top=h; var bottom=0
        for (i in distance.indices) {
            val x=i%w
            val y=i/w
            if (x !in 2 until w-2 || y !in 2 until h-2 || distance[i]<=0 ||
                distance[i]>1.48f*max(dx,dy)) continue
            rim.add(i)
            l=min(l,x); r=max(r,x); top=min(top,y); bottom=max(bottom,y)
        }
        val vertical=(bottom-top)*dy>(r-l)*dx
        fun cluster(a:Float,b:Float,count:Int,spread:Float,depth:Float,amp:Float) {
            val tx=l+(r-l)*if(vertical) 1-b else a
            val ty=top+(bottom-top)*if(vertical) a else b
            val anchor=rim.minByOrNull {
                val x=(it%w-tx)*dx
                val y=(it/w-ty)*dy
                x*x+y*y
            } ?: return
            val cx=(anchor%w+.5f)*dx
            val cy=(anchor/w+.5f)*dy
            val vx=if (!vertical) 0f else if (b<0) 1f else -1f
            val vy=if (vertical) 0f else if (b<0) -1f else 1f
            for(j in 0 until count) {
                val tight=j%3==1
                val along=(random.next()+random.next()+random.next()-1.5f)*spread*if(tight) .46f else 1.83f
                val off=depth*if(tight) .74f+random.next()*.55f else .15f+random.next()*1.46f
                val hero=j==0
                val x=cx+if(hero) vx*depth else vx*off+vy*along
                val y=cy+if(hero) vy*depth else vy*off+vx*along
                val i=index(x,y)
                if(i<0 || distance[i]<3) continue
                val tier=if(hero) 3 else if(j%6==0) 1+j/6%2 else 0
                val rad=if(hero) amp*36 else if(tier!=0) (8+random.next()*14)*(.6f+.4f*amp)
                    else .55f+random.next().pow(3)*3.85f
                points.add(Star(x,y,nx[i],ny[i],distance[i],tier,rad,random.next()*6.283f,
                    random.next()*15+13,if(hero) amp else .64f+random.next()*.36f,hero))
            }
        }
        cluster(.74f,-.48f,199,43f,64f,1f)
        cluster(.24f,1.45f,183,46f,53f,1f)
        cluster(.9f,1.13f,65,21f,21f,.75f)
        cluster(.33f,-.5f,37,33f,26f,.57f)
        cluster(.58f,1.5f,35,42f,39f,.48f)
        cluster(.06f,.86f,27,27f,15f,.35f)
        if (rim.isNotEmpty()) for (j in 0 until 590) {
            val k=rim[(random.next()*rim.size).toInt()]
            val off=3+random.next().pow(2)*30
            val x=(k%w+.5f)*dx+nx[k]*off
            val y=(k/w+.5f)*dy+ny[k]*off
            val i=index(x,y)
            if (i<0 || distance[i]<2) continue
            val big=j%27==0
            points.add(Star(x,y,nx[k],ny[k],distance[i],if(big) 1 else 0,
                if(big) 10+random.next()*5 else .55f+random.next()*1.75f,
                random.next()*6.28f,random.next()*19+16,.82f,false))
        }
    }

    private fun sprite(size:Int,spikes:Int,angle:Float):Bitmap {
        val image=Bitmap.createBitmap(size,size,Bitmap.Config.ARGB_8888)
        val c=Canvas(image)
        val p=Paint(Paint.ANTI_ALIAS_FLAG)
        c.translate(size*.5f,size*.5f)
        c.scale(size*.5f,size*.5f)
        c.rotate(angle*57.29578f)
        p.shader=RadialGradient(0f,0f,1f,intArrayOf(-1,0xddfff3cf.toInt(),0x85ffdebf.toInt(),
            0x3bffc8b3,0x12f9c3b4,0x00ffcc99),floatArrayOf(0f,.08f,.19f,.35f,.6f,1f),Shader.TileMode.CLAMP)
        c.drawCircle(0f,0f,1f,p)
        for (i in 0 until spikes) {
            val length=if(i%2==1) .7f else 1f
            val ray=Path().apply {
                moveTo(0f,-.07f); quadTo(.18f,-.014f,length,0f); quadTo(.18f,.014f,0f,.07f)
            }
            p.shader=LinearGradient(0f,0f,length,0f,intArrayOf(-1,0xfffff9ef.toInt(),0xafffe6cc.toInt(),
                0x00fff8ec),floatArrayOf(0f,.25f,.62f,1f),Shader.TileMode.CLAMP)
            c.rotate(360f/spikes)
            c.drawPath(ray,p)
        }
        val rad=if(spikes==0) .65f else .19f
        p.shader=RadialGradient(0f,0f,rad,intArrayOf(-1,-1,0xc0fff9f2.toInt(),0x00ffffff),
            floatArrayOf(0f,.44f,.78f,1f),Shader.TileMode.CLAMP)
        c.drawCircle(0f,0f,rad,p)
        return image
    }

    private fun stamp(c:Canvas, tier:Int, at:Offset, r:Float, gain:Float) {
        paint.alpha=(255*gain.coerceIn(0f,1f)).roundToInt()
        val ry=if(tier==0) .65f*r else r
        dst.set(at.x-r,at.y-ry,at.x+r,at.y+ry)
        c.drawBitmap(sprites[tier],null,dst,paint)
    }

    fun draw(c:Canvas, source:androidx.compose.ui.geometry.Rect, s:Float, front:Float,
             moon:Boolean,width:Float,height:Float,tip:Offset?,axis:Offset?,body:RealmMaster?,
             position:(Offset)->Offset):Offset? {
        val t=(s-2300)/1120
        val settle=ease(3420f,3860f,s)
        val pull=if(tip==null) 0f else TailWater.pull(s)
        val power=ease(.02f,.25f,t)*(1-.27f*settle)*(1-.24f*pull)*if(moon) .62f else 1f
        val fade=1-ease(if(tip==null) 4170f else 4950f,5100f,s)
        var tracked=false
        var gathered=false
        for(i in points.indices) {
            val p=points[i]
            val q=front-p.d
            if(q<=-5) continue
            val crest=sin(t*13-p.d*.117f+p.x*.027f+p.y*.067f)
            val local=cos(p.speed*t+p.phase+crest*1.45f)
            val sparkle=if (p.hero) .16f+.77f*(.5f+.5f*cos((t-.62f)*p.speed+if(p.x<180) .32f else -.2f)).pow(2)
                else (.5f+.5f*local).pow(if(p.tier!=0) 2.2f else 1.24f)
            val k=if(tip==null) 0f else TailWater.gather(i,s)
            val f=power*ease(-5f,14f,q)*p.amp*(sparkle*(if(p.hero) 1f else .76f+.24f*crest)+
                .29f*pull)*(1-ease(.79f,.995f,k))*fade
            if(f<.017f) continue
            val motion=2.8f*crest+(if(p.hero) 3 else 6)*(if(t<1) t-.45f else .55f+.31f*sin(t-1))
            val x=p.x+p.nx*motion+1.7f*sin(p.y*.23f+t*7)
            val y=p.y+p.ny*motion+sin(t*9+p.x*.04f+p.phase)*1.24f
            val j=index(x,y)
            if(j<0 || distance[j]<=0) continue
            val uv=Offset((x*unit-source.left)/source.width,(y*unit-source.top)/source.height)
            val start=position(uv)
            var at=start
            val side=if(axis==null) { if (x*unit<source.center.x) -1 else 1 }
                else if ((x*unit-source.center.x)*axis.y-(y*unit-source.center.y)*axis.x>0) 1 else -1
            if (tip!=null && k>0) {
                val delta=tip-at
                val arc=sin(k*PI.toFloat())*side
                at+=delta*k+Offset(.096f*delta.y+sin(p.phase)*4*unit,-.106f*delta.x-cos(p.phase)*5*unit)*arc
            }
            val r=p.radius*(.44f+.64f*sqrt(f))*(1-.31f*settle)*(1-.42f*k)*unit
            if (at.x+r>0 && at.x-r<width && at.y+r>0 && at.y-r<height) {
                if (tip!=null && body?.motion!=null) tracked=true
                if (tip!=null && (tip-at).getDistanceSquared()<(tip-start).getDistanceSquared() && (at-start).getDistanceSquared()>.01f) gathered=true
            }
            val alpha=(f*if(p.tier==0) 1.42f else 1.86f).coerceAtMost(1f)
            stamp(c,p.tier,at,r,alpha)
            if (p.hero) receipts.draw(i,s,side,at,tip,alpha,width,height)
        }
        body?.recordStars(s,tracked,gathered)
        val pulse=TailWater.pulse(s)
        if(tip!=null && pulse>0) {
            stamp(c,3,tip,(8+22*pulse)*unit,pulse)
            stamp(c,0,tip,14*unit,pulse*.73f)
            return tip
        }
        return null
    }
}

internal class TailFrameStats {
    private var frames=0
    private var first=0f
    private var last=Float.NaN
    fun record(ms:Float) {
        if(ms==last) return
        if(frames++==0) first=ms
        last=ms
    }
    fun summary()=if(frames==0) "NOT_DRAWN" else "$frames@$first..$last"
}
