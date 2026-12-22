package com.yujian.ai.ui.recognition.v3

import org.junit.Test
import org.junit.Assert.*
import kotlin.math.*

class R13Test {
    private fun close(a:Float,b:Float)=assertEquals(a,b,.0001f)
    @Test fun inkReceiptAndBurstAreAttemptBound() {
        for (tier in FishScanCelebrationTier.entries) {
            val count = tier.pieceCount
            for (w in listOf(420f,282f)) {
                val batch=BloomBatch(167)
                val y = w*1.88f
                val h = if (w<300) 114f else 100f
                fun draw(g:Int,ready:Boolean=true) = batch.sample(g.toFloat(),count,ready,w/2,y,w/420,h,5f,w-5,28f)
                draw(500,false)
                assertEquals(0,batch.launched)
                assertEquals(13,batch.flowers.map { it.lane }.distinct().size)
                assertEquals(5,batch.flowers.map { it.depth }.distinct().size)
                for(g in -1..960) {
                    draw(g)
                    if(g<0 || g>=950 || count==0) assertEquals(0,batch.visible)
                    if(g==780 && count>0) assertTrue(batch.visible>0)
                    if(g==470) assertEquals(count*3,batch.split)
                    for(q in batch.quads) if(q.alpha>0) {
                        val r=(abs(cos(q.angle))+abs(sin(q.angle)))*q.size*.5f
                        assertTrue(q.x-r>=5 && q.x+r<=w-5 && q.y+r<y-h/2 && q.y-r>=28)
                        assertTrue(q.cell in 0..7 && q.alpha<=1f)
                    }
                }
                draw(402)
                assertEquals(0,batch.visible)
                assertEquals(count,batch.launched)
                assertEquals(3*count,batch.split)
                assertTrue(batch.lastVisible<950)
            }
        }
    }
    @Test fun bloomAtEachActualApex() {
        val b=BloomBatch(23)
        for(i in b.flowers.indices) {
            val flower=b.flowers[i]
            val batch=BloomBatch(23)
            assertTrue(flower.apex in 365f..470f && flower.birth in 0f..105f && flower.end in 900f..950f)
            for(g in listOf(flower.apex-.01f,flower.apex,flower.apex+50)) {
                batch.sample(g,64,true,210f,816.1f,1f,100f,0f,420f,0f)
                val q=batch.quads[i*4]
                val split=(1..3).count { batch.quads[i*4+it].alpha>0 }
                assertEquals(if (g<=flower.apex) 0 else 3,split)
                if(g==flower.apex) close(816.1f-143-83*flower.depth-12*flower.v,q.y)
            }
        }
        assertEquals(64,R13.tier(false,true,true,true).pieceCount)
        assertEquals(52,R13.tier(false,false,true,true).pieceCount)
        assertEquals(0,R13.tier(true,true,true,true).pieceCount)
        assertEquals(36,R13.tier(false,true,true,false).pieceCount)
    }
    @Test fun persistentBaseAndClosedHeadAreIndependent() {
        for(t in listOf(720,1220,1719,1720,1760,1800,1970,2175,2200,2220)) {
            val p=R13.Trace(t.toFloat())
            if(t>=1720) close(1f,p.coverage)
            if(t==1970) close(.5f,p.head)
            if(t==1220) close(.5f,p.coverage)
            if(t==1800) {close(.42f,p.core);close(.25f,p.base);assertEquals(160,p.tail)}
            if(t==2220) close(0f,p.fade)
            var distance=0f
            p.forTail { a,b,_,_ -> assertTrue(a>=0 && b<=1 && b>a); distance+=b-a }
            if(t>=1720) close(p.tail/1000f,distance)
        }
    }
    @Test fun independentGainEnvelopes() {
        close(.69f,R13.ring(0f)); close(.138f,R13.ring(200f))
        close(.06624f,R13.ring(2450f));close(0f,R13.ring(3860f))
        close(.2f,R13.shine(200f));close(1f,R13.shine(3860f))
        close(1f,R13.glint(2290f));close(0f,R13.glint(2420f))
        assertTrue(R13.glint(2370f)<.15f)
        close(.46f,R13.auxiliary)
        close(1f,R13.glow(4720f));close(.12f,R13.glow(5270f));close(.12f,R13.glow(5680f))
        close(0f,R13.glow(5864f));close(.76f,R13.ripple(4720f));close(0f,R13.ripple(5520f))
    }
}
