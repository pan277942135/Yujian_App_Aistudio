package com.yujian.ai.ui.recognition.v3

import androidx.compose.ui.geometry.Offset
import org.junit.Assert.*
import org.junit.Test
import kotlin.math.*

class Swim081Test {
    @Test fun departureLaneRetainsFacingThroughLeapAndLanding() {
        for (right in listOf(false, true)) {
            val head = if (right) 470f else 250f
            val exit = PondDeparture(Offset(head,420f), Offset(720f-head,450f),
                Offset(360f,435f),4f,720)
            assertEquals(right,exit.rightward)
            var previous: HomePose? = null
            for (step in 36..481) {
                val t=step*.01f
                val original=RealmMotion.leap(873f,t)
                val lane=RealmMotion.lane(original,exit.rightward)
                val joined=exit.join(lane,0f,42f,720f/393)
                if (!right) assertEquals(original,lane)
                if (t<=1.68f) assertTrue("collapsed at $t",cos(joined.yaw)*(if(right)-1 else 1)>.93f)
                if (t>=1.69f) assertEquals(lane,joined)
                previous?.let {
                    assertTrue(abs(joined.x-it.x)<3f)
                    assertTrue(abs(joined.w-it.w)<3f)
                    assertTrue(abs(joined.angle-it.angle)<3f)
                }
                previous=joined
            }
            assertEquals(RealmMotion.lane(RealmMotion.patrol(873f,0f),right),
                RealmMotion.lane(RealmMotion.leap(873f,4.8f),right))
        }
    }

    @Test fun submittedTrunkIsPreservedEvenWhenItBendsOutsideTheChord() {
        for (sign in listOf(-1,1)) {
            val head=Offset(360f+sign*137f,309f)
            val tail=Offset(360f-sign*137f,351f)
            val mid=Offset(360f+sign*26f,301f)
            val submitted=PondDeparture(head,tail,mid,1f,720)
            assertEquals(head,submitted.station(0f))
            assertEquals(tail,submitted.station(1f))
            assertTrue((submitted.station(43f/96f)-mid).getDistance()<.001f)
        }
    }

    @Test fun disputedHeadingDriftsWithTheAxisWithoutAHorizontalTow() {
        for (i in 0..15) {
            val angle = i * PI/8
            val u = Offset(cos(angle).toFloat(), sin(angle).toFloat())
            for (step in 0..150) {
                val d = RealmDrift.weakCurrent(u,step*.1f)
                assertTrue(abs(d.x*u.y-d.y*u.x) <= .01601f)
                if (step == 40) assertTrue(d.getDistance() >= .08f)
            }
        }
    }

    @Test fun savedPondJoinsInViewportSpaceAndFinishesOnExistingLeap() {
        val width = 720
        val scale = width/393f
        for (direction in listOf(-1,1)) {
            val source = PondDeparture(Offset(360f-110*direction,420f),Offset(360f+110*direction,450f),
                Offset(360f,435f),4f,width)
            val initial = source.join(RealmMotion.leap(873f,.36f),0f,42f,scale)
            assertEquals(360f, initial.x*scale, .01f)
            assertEquals(477f, initial.y*scale, .01f)
            assertEquals(hypot(220f,30f), initial.w*scale, .01f)
            assertEquals(direction.toFloat(),cos(initial.yaw),.001f)
            val expected = RealmMotion.leap(873f,1.8f)
            assertEquals(expected,source.join(expected,0f,42f,scale))
            var prev = initial
            for (i in 37..180) {
                val p = source.join(RealmMotion.leap(873f,i*.01f),0f,42f,scale)
                assertTrue(abs(p.w-prev.w)<3f)
                assertTrue(abs(p.x-prev.x)<3f && abs(p.y-prev.y)<5f)
                prev=p
            }
        }
    }
    @Test fun tailwardRecenterSettlesBeforeTheFirstNearPose() {
        fun weight(t:Double)=approachPosition(SwimPage.RESULT,206.7,262.8,pondIntro(t))
        assertEquals(.0,weight(.0),.0)
        assertEquals(1.0,weight(POND_APPROACH_SECONDS),.0)
        for(i in 0..90) assertTrue(weight(i*.01)<=weight((i+1)*.01))
        // Grass, R024 #27–28. Include vertical displacement projected onto the head axis.
        val residual=(weight(.887)-weight(.804))*(56.1*.972+115.3*.234)/420
        assertTrue(residual<.003)
        assertEquals(.6,approachPosition(SwimPage.RESULT,290.0,262.8,.6),.0)
        assertEquals(.6,approachPosition(SwimPage.REVEAL,140.0,150.0,.6),.0)
        assertEquals(.84,approachPosition(SwimPage.DETAIL,140.0,150.0,.6),.00001)
    }

    @Test fun earlyTextureCrossesOnceWithoutReplayingThePreviousSheet() {
        val pose=PondPose(1.0,1.0,1.0,.0,.0,.0,.0,.0,.0,.0,.0,.0)
        val a=PondFrame(PondStart(.0,.0,1.0),5L,12L,3,pose,1.0,1.0,.0,null,.0,
            null,420f,760f,720,1303)
        val estimate=FirstDisplay()
        assertEquals(.0,estimate.lead(a),.0)
        estimate.observe(.24267)
        val target=a.copy(t=a.t+estimate.lead(a))
        assertEquals(1.24267,target.t,.000001)
        assertFalse(firstLatchMatches(a,target))
        val previous=a.copy(id=13,t=1.126)
        val now=a.copy(id=14,t=1.252)
        assertTrue(firstLatchMatches(now,target,previous))
        assertFalse(firstLatchMatches(now,target,now))
        assertFalse(firstLatchMatches(now.copy(t=target.t+.127),target))
        assertFalse(firstLatchMatches(now.copy(viewport=4),target))
        assertFalse(firstLatchMatches(now.copy(key=6),target))
        assertFalse(firstLatchMatches(now.copy(home=.0),target))
        assertFalse(firstLatchMatches(now.copy(d=.003),target))
        assertFalse(firstLatchMatches(now.copy(call=PondCall(1.1,.0,.0)),target))
        for(f in listOf(a.copy(t=.8),a.copy(d=.4),a.copy(home=.0),
            a.copy(call=PondCall(.5,.0,.0)))) assertEquals(.0,estimate.lead(f),.0)
        estimate.observe(.083)
        assertEquals(.0,estimate.lead(a),.0)
    }

    @Test fun aConfirmedProfileSurvivesAmbiguousMasks() {
        assertFalse(swimSlender("mandarin_fish",true))
        assertTrue(swimSlender("grass_carp",false))
        assertTrue(swimSlender("",true))
        assertFalse(swimSlender("unconfirmed",false))
    }

    @Test fun obliqueEntryProtectsLengthWithoutInflatingTheTurn() {
        for(long in listOf(true,false)) {
            val w=420*(if(long) .408 else .37)
            for(axis in listOf(.85,.92,1.0)) {
                val fit=broadsideFit(w,.998,axis,long,1.0,.56)
                val actual=(w+fit)*.998*axis/420
                assertTrue(if(long) actual in 0.38..0.44 else actual in 0.34..0.40)
                assertEquals(0.0,broadsideFit(w,.998,axis,long,1.0,4.0),0.0)
                assertEquals(0.0,broadsideFit(w,.998,axis,long,0.0,.0),0.0)
            }
        }
    }

    @Test fun interpolationAndImpulseRelease() {
        for(long in listOf(true,false)) for(page in listOf(SwimPage.RESULT,SwimPage.DETAIL)) {
            val a=SwimRouteR2.pose(page,long,0.0)
            val b=SwimRouteR2.pose(page,long,4.0)
            assertTrue((a.x-b.x)/393>.30)
            for(hz in listOf(30,60,120)) {
                var prev=a
                for(i in 1..(2*hz*page.period).toInt()) {
                    val next=SwimRouteR2.pose(page,long,i.toDouble()/hz)
                    assertTrue(abs(next.x-prev.x)<3.5)
                    assertTrue(next.wave>prev.wave)
                    prev=next
                }
                assertEquals(a.x,prev.x,.0001)
            }
            for(x in listOf(20.0,350.0)) {
                val tap=SwimRouteR2.call(long,29.5,x,410.0)
                fun at(t:Double,hit:SwimRouteR2.Touch?)=SwimRouteR2.pose(page,long,t,1.0,0.0,hit)
                assertEquals(at(35.7,null),at(35.7,tap))
                assertEquals(if(page==SwimPage.DETAIL) 1.0 else 0.0,at(31.65,tap).reach,.001)
                assertEquals(at(32.4,null),at(32.4,tap.cancel(31.45)))
            }
        }
    }

    @Test fun clockHasOneOwnerAndCanReverseFromHome() {
        for(rate in listOf(16,33,48)) for(stall in listOf(60,150,300)) {
            val c=PondTime(false)
            var n=1L
            fun step(ms:Int) { n+=ms*1000000L; c.frame(n); c.frame(n) }
            c.frame(n)
            step(rate)
            step(stall)
            assertEquals(890.0+rate+min(stall,126),c.ms,.0001)
            val t=c.ms
            c.pause()
            step(10000)
            assertEquals(t,c.ms,.0)
            c.home()
            step(rate)
            step(rate)
            c.resumePatrol()
            step(rate)
            assertEquals(rate.toDouble(),c.returnMs!!,.00001)
            step(rate)
            assertNull(c.returnMs)
        }
    }

    @Test fun trajectorySweepsEveryTenMilliseconds() {
        for(long in listOf(true,false)) for(page in listOf(SwimPage.RESULT,SwimPage.DETAIL))
            for(height in listOf(220.0,460.0,880.0)) {
                val viewport=SwimViewport(height,max(640.0,height))
                for(ms in 0..(1000*page.period).toInt() step 10) {
                    val t=ms*.001
                    val d=pondEase(5.0,7.0,t)*(1-pondEase(14.0,15.0,t))
                    val pose=SwimRouteR2.pose(page,long,t,d)
                    val y=viewport.y(pose.y,d)
                    assertTrue(y in 0.0..height+(viewport.full-height)*d)
                    assertEquals(pose.y,viewport.inverse(y,d),1e-6)
                    assertTrue(pose.x in 90.0..305.0)
                }
            }
    }
}
