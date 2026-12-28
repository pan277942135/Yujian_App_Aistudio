package com.yujian.ai.ui.recognition.v3

import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import com.yujian.ai.ui.recognition.realm.RealmPairs
import kotlin.math.*
import org.junit.Assert.*
import org.junit.Test

class V131Test {
    @Test fun ordinaryDebugIsIndependent() {
        assertTrue(V131.available)
        assertTrue(PageMatte.enabled)
        assertTrue(RealmPairs.active)
        assertFalse(V131.allowed(false,false,true,true))
        assertFalse(V131.allowed(true,true,true,true))
        assertFalse(V131.allowed(true,false,false,true))
        assertFalse(V131.allowed(true,false,true,false))
        assertTrue(V131.next.enabled)
        assertFalse(V131.next.inspect)
    }

    @Test fun materialIdentityAndFade() {
        assertEquals(7,V131Style.values().size)
        for (s in V131Style.values()) {
            val config=V131Options(style=s)
            assertEquals(config,V131Options.parse(config.token))
            assertEquals(0f,s.opacity(2500f,0),0f)
            assertNotEquals(config.token,config.copy(strength=0).token)
            if(s !in setOf(V131Style.ORIGINAL,V131Style.SUN))
                assertTrue(V131Surface.edge(s,.4f,.2f,.6f,-1) ushr 24 > 0)
        }
        for(key in listOf("A","B","C","v131.0/GOLD/92","v131.1/GOLD/101","v131.1/X/80"))
            assertNull(V131Options.parse(key))
        assertEquals(.92f,V131Style.FADE.opacity(3180f,92),.001f)
        assertEquals(0f,V131Style.FADE.opacity(4240f,92),0f)
    }

    @Test fun dualClockFirstUseAndCancellation() {
        fun commit(elapsed:Long, since:Long?, valid:Boolean=true, consumed:Boolean=false):Boolean {
            val gate=LayerWindow()
            var hits=0
            if(since!=null) { gate.start(900);gate.start(990) }
            if(consumed) gate.close()
            val accepted=gate.commit(900+(since ?: 0),elapsed,valid) { hits++ }
            assertFalse(gate.commit(900,0,true){ hits++ })
            assertEquals(if(accepted) 1 else 0,hits)
            return accepted
        }
        assertTrue(commit(1,null))
        assertTrue(commit(1_200_000_000L,1600))
        assertFalse(commit(1_200_000_001L,null))
        assertFalse(commit(1,1601))
        assertFalse(commit(0,999,false))
        assertFalse(commit(0,0,consumed=true))
        assertFalse(commit(-1,12))
    }

    @Test fun connectedContactAndCleanSupport() {
        val fish=0xff668b61.toInt()
        val raw=IntArray(200*80) { i ->
            if (i/200 in 10 until 70 - (if (i%200 in 92..107) 10 else 0)) fish else 0
        }
        val photo=IntArray(raw.size) { if(raw[it]!=0) fish else if(it%200 in 92..107) 0xffc33a21.toInt() else 0xff152638.toInt() }
        val profile=BodyProfile(200,80,raw,robust=true)
        val probe=100+65*200
        val noEntry=Contact.inspect(profile,photo,listOf(probe)) { _,_->false }
        assertFalse(noEntry.promptHit)
        val contact=Contact.inspect(profile,photo,listOf(probe)) { _,y->y==79 }
        assertTrue(contact.promptHit)
        assertFalse(contact.donor(probe,raw))
        val source=photo.clone()
        val pixels=raw.clone()
        val changes=BodyRepair.correct(profile,photo,pixels,true,contact)
        assertTrue(changes.texture>0)
        val d=requireNotNull(changes.support)
        assertTrue(d.any { it })
        for(i in raw.indices) if(d[i]) {
            assertFalse(contact.mask[i])
            assertEquals(raw[i],pixels[i])
            assertEquals(255,raw[i] ushr 24)
        }
        assertEquals(0,raw[probe])
        assertArrayEquals(source,photo)
        assertTrue(BodyRepair.withinBudget(850,150,80))
        assertFalse(BodyRepair.withinBudget(850,150,81))
        assertFalse(BodyRepair.withinBudget(849,151,50))
        assertFalse(BodyRepair.withinBudget(134913,12673,12673))
    }

    @Test fun turnsFromUprightWithoutReflectionAndComesHome() {
        val rect=Rect(310f,420f,410f,740f)
        for (side in listOf(-1,1)) {
            val head=Offset(0f,-1f)
            val angle=DorsalVote.turn(head,side)
            assertEquals(-side*PI.toFloat()/2,angle,.001f)
            val path=requireNotNull(Swim.orient(rect,720f,1190f,"center",5680f,head,12f,angle).first)
            val at=path.frame(rect,4720f,0f)
            assertEquals(angle,at.angle,.002f)
            val drift=path.frame(rect,5500f,0f).center-at.center
            assertTrue(Swim.forward(drift,Offset(-side.toFloat(),0f)))
            assertFalse(Swim.forward(-drift,Offset(-side.toFloat(),0f)))
            val home=path.frame(rect,5940f,220f)
            assertEquals(rect.center,home.center)
            assertEquals(0f,home.angle,.0001f)
            assertEquals(1f,home.scale,.0001f)
        }
        assertNull(Swim.orient(rect,200f,250f,"center",5680f,Offset(0f,-1f),12f,1.57f).first)
        val flat=IntArray(200*80){ -1 }
        assertNull(DorsalVote.check(BodyProfile(200,80,flat),flat,Offset(1f,0f)).turn)
    }

    @Test fun precomposeThenPublishConsumesOnlyOnceAndSaveCanRead() {
        val bitmap=java.lang.reflect.Proxy.newProxyInstance(javaClass.classLoader,
            arrayOf(androidx.compose.ui.graphics.ImageBitmap::class.java)) { _,_,_-> null } as androidx.compose.ui.graphics.ImageBitmap
        val handoff=FishScanResultHandoff
        val attempt="v131-claim"
        val frame=FishScanResultHandoff.Frame("image","fish",bitmap,1,1,0,0,1f,100L,
            attemptId=attempt,session="session",photoSha="sha",version=3)
        fun take(sha:String="sha")=handoff.claim("session",attempt,"image",sha,3)
        try {
            assertNull(take())
            val before=handoff.publicationEpoch
            handoff.publish(frame)
            assertTrue(handoff.publicationEpoch>before)
            assertNull(take("wrong"))
            assertSame(frame,take())
            assertNull(take())
            assertSame(frame,handoff.lookup("session",attempt,"image","sha",3))
            assertNull(handoff.lookup("session",attempt,"image","sha",2))
        } finally { handoff.clearAttempt(attempt) }
    }
}
