package com.yujian.ai.ui.recognition.v3

import org.junit.Assert.*
import org.junit.Test
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import com.yujian.ai.ui.recognition.realm.RealmPairs

class FlowR2MainCaptureTest {
    @Test fun originalPhotoCrossingKeepsInkReadableOnlyDuringTheCrossing() {
        val samples=(0..520).map { photoInkRim(true,it.toFloat()) }
        assertTrue(samples.take(85).all { it==0f })
        assertTrue(samples.drop(365).all { it==0f })
        assertTrue((168..280).all { samples[it]==1f })
        assertTrue(samples.zipWithNext().all { (a,b) -> kotlin.math.abs(b-a)<.02f })
        assertTrue((0..520).all { photoInkRim(false,it.toFloat())==0f })
    }

    @Test fun inkBelongsToVisibleWaterAndNeverCrossFadesThroughGrey() {
        val samples=(0..520).map { R13.ease(148f,419f,it.toFloat()) }
        for (dark in listOf(true,false))
            assertFalse(samples.any { paleInk(true,dark,it) })
        assertFalse(samples.any { paleInk(false,false,it) })
        val series=samples.map { paleInk(false,true,it) }
        assertTrue(series.first())
        assertFalse(series.last())
        assertEquals(1,series.zipWithNext().count { it.first!=it.second })
        assertTrue(paleInk(false,true,.279f))
        assertFalse(paleInk(false,true,.28f))
    }

    @Test fun longFramesCannotSkipPeakLockOrArrival() {
        for (gap in listOf(500L,1800L)) {
            val c=FlowClock(0,7800)
            val points=mutableSetOf<Long>()
            var t=0L
            repeat(300) {
                t+=gap
                assertEquals(c.position,c.advance(t,false))
                points+=c.advance(t,true)
            }
            val missing=setOf(3022L,3420L,4170L,4810L,5048L,5450L,5613L,5690L,6010L,6060L,6090L,6450L,7030L,7280L,7800L)-points
            assertTrue("missing $missing",missing.isEmpty())
        }
    }

    private val outline=floatArrayOf(.1f,.1f, .25f,.9f, .85f,.55f, .5f,.02f)
    private val axis=Offset(1f,0f)
    private val base=Rect(150f,270f,430f,380f)
    private val tail=Offset(.08f,.55f)
    private val goal=Offset(347f,1340f-78f*.978f)

    @Test fun allBearersAndSourcesAcrossFiveWaters() {
        assertEquals(listOf("valley","alpine","reeds","lotus","moon"),
            RealmPairs.eligible(true,false).map { it.id.removePrefix("r262_") })
        assertTrue(RealmPairs.archived.any { it.first==RealmPairs.brook.scene })
        val cruise=requireNotNull(Swim.orient(base,694f,1120f,"center",7280f,axis,8f,0f).first)
        val drift=requireNotNull(Swim.drift(base,694f,1120f,7280f,axis,8f))
        assertNull(Swim.drift(base,694f,380f,7280f,axis,8f))
        val hold=requireNotNull(Swim.inPlace(base,694f,1120f,7280f,axis,Rect(0f,0f,694f,1536f)))
        val motions=listOf("SWIM","IN_PLACE","DRIFT","PHOTO_FLEX","SWIM","IN_PLACE","SWIM","PHOTO")
        for(water in RealmPairs.current) for((index,id) in ('A'..'H').withIndex()) {
            val path=when(id) { 'A','E','G'->cruise; 'C'->drift; 'B','F'->hold; else->null }
            val light=FlowR2MainLight(if(id=='H') floatArrayOf() else outline,
                tail.takeUnless { id in "BEFH" },axis.takeIf { path!=null && path!==hold })
            assertEquals(water.id,motions[index],light.motion(id !in "DH",path?.route,id=='D').name)
            val flight=FlowR2MainFlight()
            var lock:Offset?=null
            val points=mutableListOf<Offset?>()
            for(s in listOf(4810f,5048f,5450f,5613f)) {
                val grid=path?.Grid(0f,0f)
                val v=FloatArray(49*49*2)
                if(grid!=null) grid.write(path.frame(base,s,0f),v)
                fun project(uv:Offset)=if(path==null) base.topLeft+Offset(uv.x*base.width,uv.y*base.height)
                    else TailWater.project(v,path.columns,path.rows,uv)
                val lost=id=='G' && s>5048
                val p=if(lost) null else light.resolve(s,5048f,694f,1536f,light.tip?.let(::project),::project)
                points+=p
                if(id=='H') { assertNull(p); continue }
                if(id in "EF" && s<=5048) {
                    val xy=outline.toList().chunked(2).map { project(Offset(it[0],it[1])) }
                    assertEquals(Offset((xy.maxOf { it.x }+xy.minOf { it.x })/2,
                        (xy.maxOf { it.y }+xy.minOf { it.y })/2),p)
                }
                if(s==5048f) lock=p
                if(s>=5048f) {
                    val beam=requireNotNull(flight.sample(s-1600f,694f,1536f) {
                        p?.let { FlowR2MainFlight.Beam(it,goal,RevealOptics.bend(it,goal,1f,false,null)) }
                    })
                    assertTrue((requireNotNull(lock)-beam.origin).getDistance()<.01f)
                    val head=RevealOptics.point(beam.origin,beam.goal,TailWater.travel(TailWater.progress(s-1600)),beam.bend)
                    if(s==5613f) assertTrue((head-goal).getDistance()<.01f)
                    if(s==5048f) assertEquals(lock,head)
                    if(s==5450f) assertTrue(head!=lock && head!=goal)
                }
            }
            assertEquals(if(id=='H') 0 else 1,flight.launches)
            if(id=='D') assertEquals(points[0],points[1])
            if(id in "ABCEF") assertNotEquals(points[0],points[1])
        }
    }

    @Test fun fanMustBeSupportedAndOriginal() {
        fun mask(fan:Boolean):IntArray=IntArray(200*80) {
            val x=it%200
            val r=when { fan && x<30 -> 28-x/2; x<58 -> 11; else -> 31 }
            if(kotlin.math.abs(it/200-40)<r) -1 else 0
        }
        val m=mask(true)
        val light=FlowR2MainLight.from(m,200,80)
        val tip=requireNotNull(light.tip)
        assertTrue(tip.x<.1f)
        assertTrue(m[(tip.y*80).toInt()*200+(tip.x*200).toInt()]<0)
        assertNull(FlowR2MainLight.from(mask(false),200,80).tip)
        assertEquals(LightSource.NONE,FlowR2MainLight.from(IntArray(200*80),200,80).source)
    }

    @Test fun transientLossLocksOnlyOnceAndRotationPreservesCurve() {
        val f=FlowR2MainFlight()
        assertNull(f.sample(3420f,694f,1536f) { null })
        val light=FlowR2MainLight(outline,tail,axis)
        fun point(t:Float,tip:Offset?)=light.resolve(t,5048f,694f,1536f,tip) { it*400f }
        val pre=point(4830f,Offset(40f,200f))
        assertEquals(pre,point(4831f,null))
        assertNotEquals(pre,point(4900f,Offset(20f,14f)))
        val end=point(5048f,null)
        assertEquals(LightSource.BBOX,light.source)
        assertEquals(end,point(5130f,Offset(88f,88f)))
        val b=FlowR2MainFlight.Beam(requireNotNull(end),goal,80f)
        assertEquals(b,f.sample(3448f,694f,1536f) { b })
        val rotated=requireNotNull(f.sample(3520f,1388f,768f) { error("reacquired") })
        assertEquals(b.origin.x*2,rotated.origin.x,.001f)
        assertEquals(b.goal.y/2,rotated.goal.y,.001f)
        assertEquals(160f,rotated.bend,.001f)
        assertEquals(1,f.launches)
    }

    @Test fun driftKeepsHeadAndAxesInPlace() {
        val path=requireNotNull(Swim.drift(base,694f,1120f,7280f,axis,8f))
        var peak=0f
        for(t in 3860..7280 step 10) {
            val pose=path.frame(base,t.toFloat(),0f)
            assertEquals(0f,pose.angle,0f)
            assertEquals(base.center,pose.center)
            assertEquals(Offset(base.right,base.center.y),path.point(Offset(1f,.5f),pose))
            peak=maxOf(peak,kotlin.math.abs(path.tailResidual(pose)))
        }
        assertTrue(peak in 1f..11.21f)
    }

    @Test fun edgeClockAndInkReadback() {
        assertEquals(2788L,FlowR2MainLight.edgeClock(0f))
        assertEquals(1f,FlowR2MainLight.edgeAlpha(4810f),0f)
        assertEquals(0f,FlowR2MainLight.edgeAlpha(5450f),0f)
        assertEquals(Rect(1f,0f,3f,2f),inkBounds(intArrayOf(0,-1,0,0,0,-1),3))
        assertEquals(Rect.Zero,inkBounds(IntArray(12),4))
        for(a in listOf(1.7f,2.6f,5.8f)) {
            val dest=inkDestination(1.4f,a,goal,base.center,190f,520f)
            assertEquals(base.center,dest.center)
            assertEquals(190f,dest.width,.01f)
        }
    }

    @Test fun lockResamplesExactPoseAndNeverReacquires() {
        val path=requireNotNull(Swim.orient(base,694f,1120f,"center",7280f,axis,8f,0f).first)
        val mesh=path.Grid(0f,0f)
        val v=FloatArray(49*49*2)
        val light=FlowR2MainLight(outline,tail,axis)
        fun point(s:Float):Offset {
            mesh.write(path.frame(base,s,0f),v)
            return TailWater.project(v,path.columns,path.rows,tail)
        }
        fun sample(at:Float)=light.resolve(at,5048f,694f,1536f,point(TailWater.leadTime(at))) {
            TailWater.project(v,path.columns,path.rows,it)
        }
        assertEquals(point(5032f),sample(5032f))
        assertEquals(point(5048f),sample(5066f))
        assertNotEquals(point(5066f),sample(5066f))
        assertEquals(point(5048f),sample(5613f))
        assertEquals(1,light.locks)
    }
}
