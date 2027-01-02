package com.yujian.ai.ui.recognition.v3

import androidx.compose.ui.geometry.Offset
import com.yujian.ai.ui.recognition.realm.*
import org.json.*
import org.junit.Assert.*
import org.junit.Test
import kotlin.math.*

class PondR2Test {
    @Test fun inlineResultInkIsAboveThePondUntilExpansion() {
        assertTrue(pondImageZ(SwimPage.RESULT, false, false, 0f) < 0f)
        assertTrue(pondImageZ(SwimPage.RESULT, true, false, 0f, editing = true) < 0f)
        for (page in listOf(SwimPage.DETAIL, SwimPage.REVEAL)) {
            assertEquals(0f, pondImageZ(page, false, false, 0f), 0f)
        }
        assertEquals(0f, pondImageZ(SwimPage.RESULT, true, false, 0f), 0f)
        assertEquals(0f, pondImageZ(SwimPage.RESULT, false, true, 0f), 0f)
        assertEquals(0f, pondImageZ(SwimPage.RESULT, false, false, .001f), 0f)
    }

    private val start=PondStart(210.0,233.0,300.0)
    @Test fun productionTraceAndArcLength() {
        val cases=listOf("brook","moon","deep","callLeft","callRightDeep")
        val rows=JSONArray()
        val scenarios=JSONArray()
        for ((case,name) in cases.withIndex()) {
            val d=if(case==2 || case==4) 1 else 0
            val scene=if(case==1 || case==4) 5 else 0
            val stim=when(case) {
                3 -> PondCall(4.81,86.0,246.0)
                4 -> PondCall(4.81,334.0,658.0)
                else -> null
            }
            scenarios.put(JSONArray().put(name).put(scene).put(d).put(stim?.let {
                JSONObject().put("t",it.t).put("x",it.x).put("y",it.y)
            } ?: JSONObject.NULL))
            for(ms in listOf(890,1000,1230,1250,1540,1600,1810,2350,2460,2500,2850,3450,3970,
                4300,4800,5700,5850,6350,7550,8500,9300,9600,12000,20000)) {
                val t=(ms-890)/1000.0
                val k=pondEase(.11,1.57,t)
                val p=PondSwim().sample(t,d.toDouble(),start,scene==0,stim)
                val spine=PondSpine().apply { update(p,k) }
                val points=JSONArray()
                for((i,b) in spine.joints.withIndex()) {
                    if(i>0) {
                        val a=spine.joints[i-1]
                        assertEquals(1.0/96,hypot(hypot(b.x-a.x,b.y-a.y),b.z-a.z),1e-9)
                    }
                    assertTrue(b.px.isFinite() && b.py.isFinite())
                    if(i in listOf(0,6,22,43,64,91,96)) points.put(JSONObject().put("i",i)
                        .put("x",b.x).put("y",b.y).put("z",b.z).put("a",b.a).put("b",b.b).put("roll",b.roll)
                        .put("xy",JSONArray().put(b.px).put(b.py)))
                }
                val pose=JSONObject().put("x",p.x).put("y",p.y).put("w",p.w).put("yaw",p.yaw)
                    .put("z",p.z).put("phase",p.phase).put("turn",p.turn).put("angle",p.angle)
                    .put("speed",p.speed).put("bank",p.bank).put("amp",p.amp).put("tilt",p.tilt)
                rows.put(JSONObject().put("id",name).put("scene",scene).put("d",d).put("ms",ms)
                    .put("pose",pose).put("k",k).put("points",points))
            }
        }
        assertEquals(120,rows.length())
        val fixture=JSONObject().put("fx",start.x).put("fy",start.y).put("l0",start.length)
        System.getenv("POND_TRACE")?.let {
            java.io.File(it).writeText(JSONObject().put("fixture",fixture).put("scenarios",scenarios).put("rows",rows).toString())
        }
    }

    @Test fun coldAndFreshAxesMirrorAndRotateOnlyOnce() {
        for (a in listOf(0.0, PI/2, PI, -PI/2)) {
            val w=if(abs(cos(a))>.5) 260 else 90
            val h=350-w
            val pixels=IntArray(w*h) { i ->
                val x=i%w-w/2
                val y=i/w-h/2
                val u=x*cos(a)+y*sin(a)
                val v=y*cos(a)-x*sin(a)
                val half=when {
                    u< -76 -> 22.0
                    u< -73 -> 10.0
                    u< -57 -> 10+(u+73)*1.375
                    else -> 32.0
                }
                when {
                    abs(u)>102 || abs(v)>half -> 0
                    hypot(u-78,v-12)<2.5 -> -0x1000000
                    else -> -0x444445
                }
            }
            val profile=BodyProfile(w,h,pixels,robust=true)
            val fresh=SwimEvidence.inspect(profile,pixels)
            val turn=DorsalVote.check(profile,pixels,requireNotNull(fresh.axis))
            assertNotNull(turn.trace,turn.turn)
            val live=PondBody.heading(w,h,pixels,fresh,turn.turn)
            assertEquals(live,PondBody.heading(w,h,pixels,null,null))
            assertTrue(runCatching { PondBody.heading(w,h,pixels,fresh,null) }.isFailure)
            val mesh=PondBody.fit(w,h,pixels,0,live.first,live.second)
            assertEquals(205f,mesh.length,4f)
            assertTrue(mesh.indices.all { it.toInt() in mesh.stations.indices })
            assertEquals(90.0,mesh.mirror(mesh.mirror(90.0)),0.0)
            assertTrue(mesh.vertices.all { it.isFinite() })
            assertTrue(mesh.vertices.indices.any { it%8==2 && mesh.vertices[it]>.03 })
            assertTrue(mesh.vertices.indices.any { it%8==2 && mesh.vertices[it]<-.03 })
            for(i in 0..96) {
                val j=i*49*8+24*8
                val src=Offset(mesh.vertices[j+4]*w,mesh.vertices[j+5]*h)
                val along=mesh.center-live.first*(mesh.length*(i/96f-.5f))
                assertEquals(0f,(src-along).getDistance(),.001f)
            }
        }
        assertTrue(runCatching { PondBody.heading(260,260,IntArray(260*260),null,null) }.isFailure)
    }

    @Test fun oldAndNewScenesLockedToOriginalKeys() {
        for(modern in listOf(false,true)) {
            val pool=RealmPairs.eligible(modern,true)
            assertEquals(6,pool.size)
            assertEquals(5,RealmPairs.eligible(modern,false).size)
            assertEquals(pool.toSet(),(0..240).map { FishRealmSelector.pick(pool,it/240f) }.toSet())
            for(scene in pool) {
                assertEquals(scene,FishRealmSelector.pick(pool.filter { it.id==scene.id },0f))
                assertEquals(scene.id+"_b",RealmPairs.back(scene)?.id)
                assertNull(RealmPairs.back(scene.copy(sha256="0".repeat(64))))
            }
        }
        assertEquals(11,RealmPairs.archived.size)
    }

    @Test fun activeTimeReducedAndReturn() {
        val clock=PondTime(false)
        clock.expand=true
        var n=1L
        fun tick(ms:Long) { n+=ms*1_000_000; clock.frame(n) }
        tick(0)
        tick(1000)
        assertEquals(1016.0,clock.ms,1e-5)
        clock.pause()
        tick(5000)
        assertEquals(1016.0,clock.ms,1e-5)
        repeat(5) { tick(120) }
        assertEquals(0.0,clock.depth,0.0)
        tick(50)
        assertTrue(clock.depth in .2.. .4)
        clock.home()
        repeat(9) { tick(100) }
        assertEquals(900.0,clock.returnMs!!,0.0)
        val p=PondSwim().sample(8.71,1.0,start,true,null)
        assertEquals((p.x+start.x)/2,p.home(start,450.0).x,1e-8)
        val end=p.home(start,900.0)
        assertEquals(start.x,end.x,1e-8)
        assertEquals(1.0,cos(end.yaw),1e-8)
        assertEquals(0.0,end.amp,0.0)
        val reduced=PondTime(true)
        reduced.expand=true
        reduced.frame(1)
        assertEquals(2660.0,reduced.ms,0.0)
        assertEquals(1.0,reduced.depth,0.0)
    }

    @Test fun callsAndWakeExpire() {
        assertEquals(PondAction.RETURN,pondAction(889.0,200.0,false,false))
        assertEquals(PondAction.NONE,pondAction(2349.0,100.0,false,false))
        assertEquals(PondAction.CALL,pondAction(2350.0,100.0,false,false))
        assertEquals(PondAction.RETURN,pondAction(2350.0,99.0,false,false))
        assertEquals(PondAction.NONE,pondAction(2350.0,100.0,true,false))
        assertEquals(PondAction.NONE,pondAction(2350.0,10.0,false,true))
        for(ms in listOf(2500,2501,3449,3450))
            assertEquals(ms in 2501..3449,pondHint(ms.toDouble(),false,false,false))
        assertTrue(pairedTap(255,33f,false))
        assertFalse(pairedTap(256,33f,false))
        val fx=PondEffects()
        repeat(5) { fx.call(PondCall(0.0,it.toDouble(),200.0)) }
        assertEquals(4,fx.drops.size)
        assertEquals(4.0,fx.target!!.x,0.0)
        val p=PondSwim().sample(5.0,0.0,start,true,null).copy(amp=.7,phase=5.3)
        repeat(500) { fx.update(it*.01,1.0,p,Joint()) }
        assertTrue(fx.wake.size in 1..27 && fx.ripples.size in 1..5)
        fx.update(7.0,0.0,p,Joint())
        assertTrue(fx.wake.isEmpty() && fx.ripples.isEmpty() && fx.drops.isEmpty())
    }

    @Test fun refreshRatesContinuePastReviewEndAndFitShortViewport() {
        for(hz in listOf(30,60,120)) {
            val swim=PondSwim()
            var last=swim.sample(0.0,0.0,start,false,null)
            var travel=0.0
            for(i in 1..20*hz) {
                val p=swim.sample(i.toDouble()/hz,0.0,start,false,null)
                assertTrue(abs(last.yaw-p.yaw)<.16)
                if(i>10*hz) travel+=abs(p.x-last.x)
                val bounded=p.inViewport(235.0,.48,1.0)
                assertTrue(bounded.y+bounded.w*.24<235 && bounded.x>bounded.w*.5)
                last=p
            }
            assertTrue(travel>120)
        }
        val call=PondCall(2.0,230.0,226.0)
        assertTrue(call.active(5.599))
        assertFalse(call.active(5.600))
    }

    @Test fun forwardReverseHoldOriginalAndHonorMissingEvidence() {
        val box=androidx.compose.ui.geometry.Rect(0f,0f,400f,400f)
        val spec=RealmSpec(ScanOwner("s","a","p","a".repeat(64),1),"b".repeat(64),"test",1,
            "c".repeat(64),400f,400f,box,box,400,400,
            androidx.compose.ui.geometry.Rect(20f,40f,280f,170f),
            androidx.compose.ui.geometry.Rect(40f,50f,270f,160f),Offset(140f,120f),1)
        val from=spec.immersed(420f,398f)
        for(ms in listOf(0,390,889,890,891,1000,1230,1540,1810,2460)) {
            val t=min(ms,890)*620f/890
            val p=spec.flip(420f,398f,t,0f,from,true)
            if(ms==0 || ms>=889) assertEquals(from,p)
            if(ms==390) assertEquals(390,ResultFaceState.reverseDurationMs(ms/890f,false))
        }
        assertEquals(403.37,281*890.0/620,.01)
        val fallback=PondSession(null,false)
        val changes=mutableListOf<Boolean>()
        fallback.toggle(true,false) { changes+=it }
        fallback.toggle(false,true) { changes+=it }
        assertFalse(fallback.active)
        assertFalse(fallback.presenting)
        assertEquals(listOf(true,false),changes)
        val square=IntArray(260*260) { i ->
            val u=i/260-130
            val v=130-i%260
            val half=when {
                u< -76 -> 22.0
                u< -73 -> 10.0
                u< -57 -> 10+(u+73)*1.375
                else -> 32.0
            }
            when {
                abs(u)>102 || abs(v)>half -> 0
                hypot(u-78.0,v-12.0)<2.5 -> -0x1000000
                else -> -0x444445
            }
        }
        val profile=BodyProfile(260,260,square,robust=true)
        val head=requireNotNull(SwimEvidence.inspect(profile,square).axis)
        assertNull(DorsalVote.check(profile,square,head).turn)
        assertTrue(runCatching { PondBody.heading(260,260,square,null,null) }.isFailure)
    }
}
