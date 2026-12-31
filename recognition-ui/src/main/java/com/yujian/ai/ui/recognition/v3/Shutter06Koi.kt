package com.yujian.ai.ui.recognition.v3

import android.graphics.*
import androidx.compose.ui.geometry.Offset
import com.yujian.ai.ui.recognition.v3.Shutter06Motion as Motion
import kotlin.math.*

/** One ribbon and its soft spine share the same arc coordinate, including negative (rim) travel. */
internal class Shutter06Koi(private val side: Int) {
    private val route=Shutter06Route(side)
    private val paint=Paint(Paint.ANTI_ALIAS_FLAG).apply { strokeCap=Paint.Cap.ROUND }
    private val path=Path()
    private val color=if(side<0) 0xff42f9fa.toInt() else 0xffffbf43.toInt()
    private val light=if(side<0) 0xffe0ffff.toInt() else 0xfffff7d9.toInt()
    private val fill=LinearGradient(0f,0f,1f,0f,intArrayOf(color,color,light),null,Shader.TileMode.CLAMP)
    private val matrix=Matrix()
    private var breadth=1f
    private var phase=0f
    private var run=0f
    var head=Offset.Zero
        private set
    var visibility=0f
        private set
    private var asset: InkRankAsset?=null
    private var target: Triple<Float,Float,Float>?=null
    private fun spine(v: Float, normal: Float): Offset {
        val d=run-v*76*breadth
        val sway=(13*sin(7.5f*v-phase)+2*sin(4.8f*v-phase+.9f))*max(0f,v).pow(2)
        return route.along(d,(normal+sway)*breadth)
    }
    private fun trace(p: Offset, first: Boolean=false) {
        if(first) path.moveTo(p.x,p.y) else path.lineTo(p.x,p.y)
    }
    private fun style(rgb: Int,a: Float,w: Float=0f) {
        paint.color=rgb
        paint.alpha=(a.coerceIn(0f,1f)*255).roundToInt()
        paint.style=if(w>0) Paint.Style.STROKE else Paint.Style.FILL
        paint.strokeWidth=w
    }

    fun draw(c: Canvas,f: Float,ink: InkRankAsset,w: Float,h: Float,fit: Float,height: Float,
             water: Shutter06Water): Boolean {
        visibility=0f
        val u=Motion.age(side,f)
        if(f<=4260 || u>=1.17f) return false
        if(asset!==ink) {
            asset=ink
            target=ink.strokes.asSequence().filter { it.first*side>0 }.minByOrNull {
                hypot(it.first*side-.32f,it.second+.42f)+.00035f*(it.third-4850f)
            }
        }
        val goal=target ?: return false
        route.update(Offset(goal.first*w,goal.second*h),fit,height)
        run=Motion.distance(u)*route.length
        head=route.point(run)
        val a=Motion.s(4260f,4450f,f)*(1-Motion.s(.9f,1.17f,u))
        val back=-214*(1-Motion.s(0f,.61f,u))+min(run,route.length*Motion.s(.49f,1.22f,u))
        for (j in -2..2) {
            path.rewind()
            for(i in 0..48) {
                val t=i/48f
                val d=back+(run-back)*t
                val r=(9.2f-6*Motion.s(0f,.45f,d/route.length))*(.12f+.88f*Motion.s(0f,.22f,t))*
                    (1-.8f*Motion.s(.77f,1f,t))
                trace(route.along(d,r*(.49f*j+.29f*sin(11*d/route.length-.012f*f+side))),i==0)
            }
            if(j==0) {
                style(color,.26f*a,11f)
                c.drawPath(path,paint)
            }
            style(if(j==-1 || j==2) light else color,a*(if(j==0) .4f else .88f),if(j==-1) 2.6f else 1.2f)
            c.drawPath(path,paint)
        }
        val facets=Motion.s(-.01f,.24f,u)*(1-Motion.s(.27f,.82f,u))
        if(facets>0f) for(i in 0..9) {
            val d=back+(run-back)*(i+.55f)/10
            val r=(9.5f+3*cos(6.9f*i))*(1-Motion.s(.22f,.86f,u))
            path.rewind()
            trace(route.point(d-r),true)
            trace(route.along(d+2,r*.7f*cos(u*6+i*.55f)))
            trace(route.point(d+r))
            trace(route.along(d-2,-r*.43f))
            path.close()
            style(color,.57f*facets)
            c.drawPath(path,paint)
            style(light,.8f*facets,.9f)
            c.drawPath(path,paint)
        }
        visibility=Motion.s(.02f,.148f,u)*(1-Motion.s(.88f,1f,u))
        if(visibility>0) body(c,u,f,water)
        return a>0
    }

    private fun body(c: Canvas,u: Float,f: Float,water: Shutter06Water) {
        val a=visibility
        breadth=.76f+.34f*Motion.s(.035f,.29f,u)-.48f*Motion.s(.77f,.99f,u)
        phase=Motion.TAU*(2.4f*(f-(if(side<0) 4395 else 4515))/1000+1.35f*u*u)+if(side>0) 1.45f else 0f
        water.glow(c,head.x,head.y,39*breadth,.58f*a)
        for(sign in -1..1 step 2) {
            path.rewind()
            for(i in 0..16) {
                val q=i/16f
                trace(spine(.12f+.31f*q,sign*(6+8*sin(2*q)+4*q)),i==0)
            }
            trace(spine(.31f,sign*6f))
            style(color,.62f*a)
            c.drawPath(path,paint)
            for(j in 0..5) {
                path.rewind()
                for(i in 0..18) {
                    val q=i/18f
                    trace(spine(.58f+(.415f-.019f*j)*q,sign*(1+(13-2.2f*j)*sin(q*1.45f).pow(1.8f))),i==0)
                }
                style(if(j==0) light else color,(.87f-.102f*j)*a,1.55f)
                c.drawPath(path,paint)
            }
        }
        path.rewind()
        for(i in 0..76) {
            val q=min(i,76-i)/38f
            val w=12.9f*max(0f,sin(Math.PI.toFloat()*q)).pow(.57f)*(1.23f-q)
            trace(spine(-.195f+q*.884f,if(i<38) -w else w),i==0)
        }
        val start=spine(.69f,0f)
        val delta=spine(-.19f,0f)-start
        matrix.setSinCos(delta.y,delta.x)
        matrix.postTranslate(start.x,start.y)
        fill.setLocalMatrix(matrix)
        style(light,a)
        paint.shader=fill
        c.drawPath(path,paint)
        paint.shader=null
        style(light,.94f*a,1.35f)
        c.drawPath(path,paint)
        val eye=spine(-.056f,-2f)
        style(if(side<0) 0xff036979.toInt() else 0xffa05513.toInt(),a)
        c.drawCircle(eye.x,eye.y,2*breadth,paint)
        style(Color.WHITE,a)
        c.drawCircle(eye.x+.3f,eye.y-.4f,.56f,paint)
    }
}
