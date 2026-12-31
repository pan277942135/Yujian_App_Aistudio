package com.yujian.ai.ui.recognition.v3

import android.graphics.*
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import com.yujian.ai.ui.recognition.v3.Shutter06Motion as M
import kotlin.math.*

/** Analytic birth, flight and retreat. Repainting a clock never mutates a particle. */
internal class Shutter06Festival {
    private val paint=Paint(Paint.ANTI_ALIAS_FLAG)
    private val tones=intArrayOf(0xfffdc04c.toInt(),0xff54efe2.toInt(),0xffff897d.toInt(),
        0xffffeeca.toInt(),0xff9cddff.toInt(),0xfff7afd7.toInt())
    private val dark=intArrayOf(0xffee912d.toInt(),0xff009ba9.toInt(),0xffda5265.toInt(),
        0xffe5b855.toInt(),0xff389bce.toInt(),0xffc771bb.toInt())
    private val facets=Array(6) {
        LinearGradient(-1f,-.5f,1f,.6f,intArrayOf(dark[it],tones[it],Color.WHITE,tones[it],dark[it]),
            null,Shader.TileMode.CLAMP)
    }
    private val scale=Path().apply {
        moveTo(0f,-1.15f)
        cubicTo(.92f,-.61f,1f,.46f,.1f,1.05f)
        cubicTo(-.76f,.74f,-.99f,-.38f,0f,-1.15f)
    }
    private val curl=Path()
    private val star=Path().apply {
        moveTo(0f,-1f)
        quadTo(.06f,-.08f,1f,0f)
        quadTo(.06f,.08f,0f,1f)
        quadTo(-.06f,.08f,-1f,0f)
        quadTo(-.06f,-.08f,0f,-1f)
    }
    val drawn=IntArray(3)
    val born=IntArray(3)

    // Behind the actual subject and inside its retirement mask. Before 3860 the mesh is rigid.
    fun early(c: Canvas, wave: ScanWave, plan: RealmPlan, s: Float, unit: Float) {
        drawn[2]=0
        val rim=wave.optics.outline
        if(s !in 2320f..3820f || wave.onPhoto || rim.size<6 || !wave.hasField) return
        val center=wave.position(plan,Offset(.5f,.5f),s)
        for(p in Shutter06Foil.all) {
            if(p.batch!=2 || p.rank>.48f) continue // share the prelude budget with the existing tail lights
            val t=(s-p.start)/p.life
            if(t<=0 || t>=1) continue
            val idx=(p.r*(rim.size/2-1)).toInt()*2
            val start=wave.position(plan,Offset(rim[idx],rim[idx+1]),s)
            val axis=start-center
            if(!axis.x.isFinite() || !axis.y.isFinite() || axis.getDistance()<1f) continue
            val pop=1-exp(-3.9f*t)
            val at=start+axis*((14+(55+110*p.k)*pop)*unit/axis.getDistance())+
                Offset(12*sin(p.phase+t*4),-109*t+115*t*t)*unit
            val a=M.s(0f,.13f,t)*(1-M.s(.66f,1f,t))*(1-M.s(3330f,3820f,s))
            if(foil(c,p,at.x,at.y,t,a,unit*.82f)) drawn[2]++
        }
    }

    fun main(c: Canvas, f: Float, w: Float,h: Float, title: Rect, visible: Float, lite: Boolean) {
        drawn[0]=0
        drawn[1]=0
        born[0]=0
        born[1]=0
        if(f !in 4415f..<6140f || visible<=0) return
        val exclusion=title.inflate(16f)
        for(p in Shutter06Foil.all) {
            if(p.batch==2 || (lite && p.rank>.62f)) continue
            val t=(f-p.start)/p.life
            if(t<0) continue
            born[p.batch]++
            if(t>=1) continue
            val second=p.batch==1
            val pop=1-exp(-3.9f*t)
            val height=if(second) 165+240*p.k else 211+230*p.k
            val dx=if(second) 65+(186*p.v+25)*pop else 28+(242*p.v+25)*pop
            val x=p.side*dx+sin(p.phase+t*4)*(12+20*p.b)*pop
            val y=(if(second) -31 else 48)-height*(1-exp(-3.7f*t))+
                (if(second) 221 else 271)*t*t+cos(p.phase+t*3)*11+21*p.b
            val safe=max(abs(x)/(w*.5f+35),abs(y)/(h*.5f+34))
            var a=M.s(0f,.13f,t)*(1-M.s(.66f,1f,t))*M.after(f)*visible
            a*=1-M.s(4920f,5135f,f)*(1-M.s(.92f,1.1f,safe))
            if(f<4930) a*=M.s(43f,74f,hypot(x,y))
            if(f>=5026 && exclusion.contains(Offset(x,y))) continue
            if(foil(c,p,x,y,t,a,1f)) drawn[p.batch]++
        }
    }

    private fun foil(c: Canvas,p: Shutter06Foil,x: Float,y: Float,t: Float,a: Float,k: Float): Boolean {
        if(a<=.008f) return false
        val glint=.5f+.5f*sin(p.phase+10*t)
        val r=k*(.79f+.21f*glint)*when(p.kind) {
            0 -> 1.05f+1.85f*p.r
            1 -> 4.15f+5.1f*p.b
            2 -> 6.4f+5.6f*p.r
            else -> 4.6f+6.2f*p.b
        }
        val phi=cos(p.phase+p.spin*t*1.56f)
        val rotation=p.phase+p.spin*.55f*t+sin(p.phase+4*t)*.64f
        val alpha=a*(if(p.kind==3) .37f+.63f*glint else if(phi<0) .68f else 1f)
        paint.color=if(phi<0) dark[p.color] else tones[p.color]
        paint.alpha=(255*alpha).roundToInt().coerceIn(0,255)
        if(p.kind==0) {
            c.drawCircle(x,y,r,paint)
            paint.color=Color.WHITE
            paint.alpha=(alpha*219).toInt()
            c.drawCircle(x-.21f*r,y-.28f*r,.56f*r,paint)
        } else {
            c.save()
            c.translate(x,y)
            c.rotate(rotation*360/M.TAU)
            c.scale(if(p.kind==3) r else r*max(.115f,abs(phi)),r)
            paint.shader=facets[p.color]
            if(p.kind==2) {
                val bend=sin(p.phase+5*t)
                curl.rewind()
                curl.moveTo(-.32f,-1.32f)
                curl.cubicTo(.84f*bend,-.37f,-1.6f*bend,.34f,-.38f,1.28f)
                curl.lineTo(.22f,1.31f)
                curl.cubicTo(-1.6f*bend+.6f,.34f,.84f*bend+.6f,-.37f,.28f,-1.27f)
                curl.close()
            }
            c.drawPath(when(p.kind) { 1->scale;2->curl;else->star },paint)
            paint.shader=null
            c.restore()
        }
        return true
    }
}
