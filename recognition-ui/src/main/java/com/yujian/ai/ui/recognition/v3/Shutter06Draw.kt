package com.yujian.ai.ui.recognition.v3

import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Paint
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import com.yujian.ai.ui.recognition.v3.Shutter06Motion as M
import kotlin.math.*

/** Lives for one owner. The incoming form never owns a particle, lens, or second ink asset. */
internal class Shutter06Draw {
    val water=Shutter06Water()
    val festival=Shutter06Festival()
    val left=Shutter06Koi(-1)
    val right=Shutter06Koi(1)
    private val bead=Paint(Paint.ANTI_ALIAS_FLAG)
    private var lastAge=-1f
    private var lastSeq=-1L
    private var lastLocal=Float.NaN
    var crystalDrawn=false
        private set
    var bandDrawn=false
        private set

    private var lettering: InkRankAsset?=null
    private val first=FloatArray(2)
    private val last=FloatArray(2)

    /** InkRevealShader uses 114 + 218 * rank, then wets each stroke for 28 ms.
     * Its rank is global. Fit the actual occupied interval of each side once per glyph asset. */
    fun inkTime(ink: InkRankAsset, f: Float, rightSide: Boolean): Float {
        if(lettering!==ink) {
            lettering=ink
            first.fill(1f)
            last.fill(0f)
            for(point in ink.strokes) {
                val half=if(point.first<0) 0 else 1
                val rank=((point.third-4850f)/510f).coerceIn(0f,1f)
                first[half]=min(first[half],rank)
                last[half]=max(last[half],rank)
            }
        }
        val i=if(rightSide) 1 else 0
        val start=if(rightSide) 5216f else 4850f
        val end=if(rightSide) 5430f else 5300f
        if(f<=start) return 0f
        if(f>=end || first[i]>last[i]) return M.ink(f,rightSide)
        val low=114+218*first[i]
        val high=min(360f,142+218*(last[i]+.025f))
        val progress=if(rightSide) (f-start)/(end-start)
            else .08f*M.s(4850f,5026f,f)+.92f*((f-5026f)/274f).coerceIn(0f,1f)
        return low+(high-low)*progress
    }

    fun draw(c: Canvas,view: ScanViewport,age: Float,f: Float,image: Bitmap?,
             ink: InkRankAsset?,title: Rect,baseW: Float,baseH: Float,visible: Float,lite: Boolean) {
        val at=view.shutter
        val k=view.diameter/160
        bandDrawn=false
        crystalDrawn=false
        if(k<=0 || !k.isFinite()) return
        c.save()
        c.translate(at.x,at.y)
        c.scale(k,k)
        if(f<5100) crystalDrawn=water.crystal(c,image,age,f)
        if(ink!=null && ink.text.isNotBlank() && ink.strokes.isNotEmpty() && f>=4260) {
            val w=baseW/k
            val h=baseH/k
            val room=min(at.x-view.safeLeft,view.width-view.safeRight-at.x)/k
            val fit=((room-38)/231).coerceIn(.1f,1f)
            val height=(((at.y-view.safeTop)/k-36)/235).coerceIn(.1f,1f)
            val rect=Rect((title.topLeft-at)/k,(title.bottomRight-at)/k)
            festival.main(c,f,w,h,rect,visible,lite)
            val cyan=left.draw(c,f,ink,w,h,fit,height,water)
            val gold=right.draw(c,f,ink,w,h,fit,height,water)
            bandDrawn=cyan || gold
            if(f in 4780f..5430f) {
                val points=ink.strokes
                for(i in 0 until min(points.size,76)) {
                    val p=points[i*points.size/76]
                    val t=M.s(4780f+i%7*23,if(p.first<0) 5260f else 5430f,f)
                    val x=p.first*w+(if(p.first<0) -1 else 1)*(1-t)*(48+36*cos(i*5f))
                    val y=p.second*h+(1-t)*(44+22*sin(i*3f))
                    bead.color=if(p.first<0) 0xff95ffff.toInt() else 0xffffda8f.toInt()
                    bead.alpha=(sin(t*3.14159f)*218).toInt()
                    c.drawCircle(x,y,1f+i%3*.5f,bead)
                }
            }
            if(f in 5390f..5710f) {
                val a=M.s(5390f,5500f,f)*(1-M.s(5500f,5710f,f))
                val x=w*(M.s(5390f,5710f,f)-.5f)
                bead.color=0xffffd589.toInt()
                for(i in 1..8) {
                    bead.alpha=(a*(9-i)*3).toInt()
                    c.drawCircle(x,0f,9f*i,bead)
                }
            }
        }
        c.restore()
    }

    fun observe(owner: String,seq: Long,s: Float,f: Float,age: Float,view: ScanViewport,wet: Boolean,visible: Float) {
        if(seq==lastSeq && f==lastLocal && (s>=0 || lastAge==age)) return
        lastSeq=seq
        lastLocal=f
        lastAge=age
        val k=view.diameter/160
        val at=view.shutter
        val l=at+left.head*k
        val r=at+right.head*k
        android.util.Log.d("Shutter06","id=$owner seq=$seq s=$s f=$f age=$age x=${at.x} y=${at.y} d=${view.diameter} "+
            "scale=${M.scale(age,f)} water=$wet r0=${water.radii[0]} r1=${water.radii[1]} rim=${M.rim(f)} core=${1-.91f*M.lift(f)} "+
            "shell=$crystalDrawn band=$bandDrawn l=${l.x},${l.y},${left.visibility} r=${r.x},${r.y},${right.visibility} "+
            "born=${festival.born[0]},${festival.born[1]} drawn=${festival.drawn[0]},${festival.drawn[1]},${festival.drawn[2]} layer=$visible")
    }
}
