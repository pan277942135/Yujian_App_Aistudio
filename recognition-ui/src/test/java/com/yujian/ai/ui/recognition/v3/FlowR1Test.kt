package com.yujian.ai.ui.recognition.v3

import androidx.compose.ui.geometry.Offset
import org.junit.Assert.*
import org.junit.Test

class FlowR1Test {
    private val owner=ScanOwner("s","a","i","digest",1)
    @Test fun eachLateInputRetainsTheWholePresentationAndPauseConsumesNoBudget() {
        for (delayed in FlowLaunch.Wait.values().take(5)) {
            val gate = FlowLaunch(0)
            val clock = ForegroundClock()
            clock.start(0)
            fun missing(late: FlowLaunch.Wait?, active: Boolean) = gate.missing(
                late != FlowLaunch.Wait.PHOTO, late != FlowLaunch.Wait.MASK, late != FlowLaunch.Wait.TAIL,
                late != FlowLaunch.Wait.NAME, late != FlowLaunch.Wait.FORM, active)
            val controller = FishScanRevealController()
            controller.start(0)
            controller.onClassifierReady(100)
            controller.lockComparisonClock(7800)
            clock.visibility(false, 200)
            assertEquals(FlowLaunch.Wait.PAUSED, missing(null, false))
            clock.visibility(true, 50200)
            assertEquals(delayed, missing(delayed, true))
            assertFalse(gate.stalled(clock.time(53500), delayed))
            assertTrue(gate.stalled(clock.time(80000), delayed))
            assertTrue(controller.sAtMs < 0)
            assertNull(missing(null, true))
            val start = clock.time(53500)
            controller.onMaskReady(start)
            controller.onResultPrepared(start)
            assertEquals(3500L, controller.sAtMs)
            assertEquals(10780L, controller.hAtMs)
            assertEquals(0L, controller.frame(start).sElapsedMs)
        }
    }

    @Test fun frozenUprightPlansAndInverse() {
        val rows=listOf(
            696 to 928, 928 to 696, 1080 to 1920, 1080 to 1920, 1080 to 1080,
            1920 to 1080,1800 to 600,240 to 320,420 to 704,419 to 703,776 to 1408,777 to 1408,778 to 1408
        )
        val y=listOf(220.66667,220.66667,0.0,90.88889,318.0,445.75,512.66667,345.61905,0.0,120.08115,87.0,0.0,0.0)
        for ((i,pair) in rows.withIndex()) {
            val (w,h)=if(i==1) pair.second to pair.first else pair
            val vp=ScanViewport(694f,1536f)
            val a=ScanProjection.flow(owner,vp,w,h,i!=3)
            assertEquals(i !in listOf(2,8,11,12),a.radius>0)
            if(a.radius>0) {
                assertEquals(y[i],a.photo.top.toDouble(),.002)
                assertEquals(if(i==7) 396.57143 else if(i==10) 576.48864 else 584.0,a.photo.width.toDouble(),.002)
                assertEquals(minOf(43f,.109f*a.photo.width,.112f*a.photo.height),a.radius,.001f)
            }
            val pt=Offset(w*.888f,h*.307f)
            assertTrue((a.windowToSource.map(a.sourceToWindow.map(pt))-pt).getDistance()<.01f)
            assertEquals(a.photo,ScanProjection.flow(owner.copy(attempt="camera"),vp,w,h,i!=3).photo)
        }
    }

    @Test fun latePrerequisitesDoNotSpendASingleFrameOfPlayback() {
        for(delay in listOf(1199L,1200L,1201L,1601L,3500L)) for(step in listOf(16L,100L,450L,500L,900L,1800L)) {
            val clock=FlowClock(delay,7800,1160)
            var now=delay
            val seen=mutableSetOf<Long>()
            while(clock.position<7800 && seen.size<800) {
                val t=clock.position
                seen.add(t)
                assertEquals(t,clock.advance(now+step,false))
                now+=step
                clock.advance(now,true)
            }
            assertTrue(seen.containsAll(listOf(0L,720L,1720L,2220L,2300L,3860L,4080L,4170L,4720L,5048L,5450L,5613L,6010L,6060L,6090L,6450L,6720L,7030L,7140L,7280L)))
            assertTrue(now-delay>=8320)
            assertEquals(7800L,clock.position)
        }
    }

    @Test fun composedTimelineUsesBothRealPerimeterPassesAndOnlyOneLocalOffset() {
        for(duration in listOf(6200,7000,7800,8600)) for(gap in listOf(16L,100L,450L,900L,1800L)) {
            val c=FishScanRevealController()
            val start=3600L
            c.start(0L)
            c.onClassifierReady(1199L)
            c.lockComparisonClock(duration)
            c.onMaskReady(start)
            c.onResultPrepared(start)
            assertEquals(start+duration-520,c.hAtMs)
            val clock=FlowClock(start,duration)
            val collector=FishDrawReceiptCollector("one")
            val cadence=PerimeterCadence()
            val visible=ForegroundClock()
            visible.start(start)
            var wall=start
            var seq=0L
            var previous=-1L
            var localInk=false
            while(++seq<800) {
                val ms=clock.position
                assertTrue(ms>previous)
                previous=ms
                val frame=c.frame(start+ms)
                if(frame.orbitPass>0 && frame.orbitFade>.01f) {
                    val trace=R13.Trace(ms.toFloat(),cadence.sample(ms.toFloat()))
                    var drawn=false
                    trace.forTail { a,b,z,_->if(a<b && z>0) drawn=true }
                    if(drawn) {
                        cadence.drawn(ms.toFloat(),trace.head)
                        collector.issued("one",seq,frame.orbitPass,trace.head,frame.orbitFade,true)
                    }
                }
                if(ms==duration-2752L) assertEquals(3448f,requireNotNull(frame.revealMs),0f)
                if(ms==duration-770L) {
                    assertEquals(360f,frame.rScaledMs,0f)
                    assertEquals(0f,frame.transition,0f)
                    localInk=true
                }
                if(ms==duration.toLong()) {
                    assertEquals(1f,frame.transition,0f)
                    break
                }
                if(seq==5L) {
                    visible.visibility(false,wall)
                    val held=visible.time(wall)
                    wall+=25000L
                    visible.visibility(true,wall)
                    assertEquals(held,visible.time(wall))
                }
                wall+=gap
                clock.advance(visible.time(wall),true)
            }
            assertTrue(localInk)
            assertEquals(duration.toLong(),previous)
            assertTrue("gap=$gap",collector.seal("one",wall)?.isValid()==true)
            assertNull(collector.seal("one",wall))
        }
    }

    @Test fun goldTravelsOppositeTheFirstPassAndNeverLeaksAcrossALap() {
        fun tip(ms:Float):Float {
            var tip=Float.NaN
            R13.Trace(ms).forTail { a,b,z,_-> if(z==1f) tip=(a+b)/2 }
            return tip
        }
        assertTrue(tip(880f)<tip(1200f))
        assertTrue(tip(1800f)>tip(2000f))
    }
}
