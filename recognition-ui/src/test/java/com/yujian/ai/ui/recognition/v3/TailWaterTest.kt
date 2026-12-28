package com.yujian.ai.ui.recognition.v3

import com.yujian.ai.ui.recognition.realm.RealmPairs
import androidx.compose.ui.geometry.Offset
import org.junit.Assert.*
import org.junit.Test
import java.io.File

class TailWaterTest {
    @Test fun diagnosticsTrackOnlyTheExtraHold() {
        for (duration in listOf(6200,7000,7800,8600)) {
            val c = FishScanRevealController()
            c.lockComparisonClock(duration)
            c.start(123)
            assertEquals(6580L+123, c.rDeadlineAtMs())
            assertEquals(2720L+123+duration, c.oDeadlineAtMs())
            assertEquals(c.oDeadlineAtMs()-520, c.hDeadlineAtMs())
        }
    }

    @Test fun revisionAndOwnerSurviveColdReads() {
        assertEquals(5,RealmPairs.current.size)
        assertEquals(10,RealmPairs.readable.map { it.first.key }.distinct().size)
        val dir=kotlin.io.path.createTempDirectory().toFile()
        try {
            val box=androidx.compose.ui.geometry.Rect(0f,0f,420f,935f)
            val cut=androidx.compose.ui.geometry.Rect(70f,280f,290f,410f)
            for ((a,b) in RealmPairs.readable) {
                val key=a.key
                assertEquals(b,RealmPairs.back(a))
                assertNull(RealmPairs.back(a.copy(sha256="0".repeat(64))))
                if (a.version==2) {
                    assertEquals(a.file,b.file)
                    assertEquals(a.sha256,b.sha256)
                    for ((width,height) in listOf(420f to 935f,720f to 1600f,1592f to 720f)) {
                        val c=RealmPairs.crop(a,a.width,a.height,width,height)
                        assertEquals(width/height,c.width/c.height,.0001f)
                        assertTrue(c.right<=370.001f && c.bottom<=836.001f)
                    }
                } else assertNotEquals(a.sha256,b.sha256)
                val owner=ScanOwner("s",key,"img","a".repeat(64),2L)
                val spec=RealmSpec(owner,"b".repeat(64),a.id,a.version,a.sha256,420f,935f,
                    box,box,420,935,cut,cut,cut.center,1,"B",b.sha256)
                RealmArchive(dir).prepare("owner",key,owner,spec,byteArrayOf(2))
                assertNull(RealmArchive(dir).resolve("other",key,key,"asset"))
                assertEquals(spec,RealmArchive(dir).resolve("owner",key,key,"asset")?.spec)
                assertEquals(spec,RealmArchive(dir).resolve("owner",key,key,"asset")?.spec)
            }
        } finally { dir.deleteRecursively() }
    }

    @Test fun clockPolicyAndLayerClosure() {
        assertEquals(7800,RealmPairs.duration(null,true,true))
        assertEquals(6200,RealmPairs.duration(null,true,false))
        assertEquals(6200,RealmPairs.duration(7800,false,true))
        for (d in listOf(6200,7000,7800,8600)) assertEquals(d,RealmPairs.duration(d,true,true))
        val gate=LayerWindow()
        gate.start(100)
        gate.close()
        assertFalse(gate.commit(120,1,true) { fail("cancelled projection") })
        assertFalse(LayerWindow().commit(120,1,false) { fail("wrong attempt") })
    }

    @Test fun edtNormalsAndAlphaProtection() {
        val mask=BooleanArray(49)
        for (y in 2..4) for (x in 2..4) mask[y*7+x]=true
        val d=FishContourDistanceField.computeExactDistanceTransform(mask,7,7)
        assertEquals(0f,d[24],0f)
        assertEquals(2f,d[27],0f)
        assertEquals(Offset(1f,0f),TailWater.normal(d,26,7,2f,1f))
        assertEquals(Offset(0f,-1f),TailWater.normal(d,10,7,2f,1f))
        val corner=TailWater.normal(d,8,7,2f,1f)
        assertEquals(2f,corner.y/corner.x,.001f)
        assertEquals(0,TailWater.ridge(99f,84,1f))
        assertEquals(0,TailWater.ridge(99f,200,.06f))
        assertEquals(220,TailWater.ridge(99f,200,1f))
        assertEquals(0,TailWater.ridge(2f,255,1f))
    }

    @Test fun deterministicTwinkleAndConvergence() {
        val a=TailWater.Seed()
        val b=TailWater.Seed()
        assertEquals(.69150069f,TailWater.Seed().next(),1e-7f)
        repeat(1136) {
            assertEquals(a.next(),b.next(),0f)
            assertEquals(0f,TailWater.gather(it,4170f),0f)
            assertEquals(1f,TailWater.gather(it,5048f),0f)
        }
    }

    @Test fun opaqueIntersectionRequiresRealDirection() {
        val raw=IntArray(100){-1}
        for (axis in listOf(Offset(1f,0f),Offset(-1f,0f),Offset(0f,1f),Offset(0f,-1f))) {
            val p=requireNotNull(TailWater.tail(raw,raw,10,10,axis))
            assertTrue((p.x-.5f)*axis.x+(p.y-.5f)*axis.y<-.3f)
        }
        assertNull(TailWater.tail(raw,raw,10,10,null))
        assertNull(TailWater.tail(raw,IntArray(100),10,10,Offset(1f,0f)))
        assertNull(TailWater.tail(IntArray(100),raw,10,10,Offset(1f,0f)))
    }

    @Test fun lateFirstFrameSamplesLockedMeshAndSingleGoal() {
        val r=androidx.compose.ui.geometry.Rect(310f,420f,410f,740f)
        val path=requireNotNull(Swim.orient(r,720f,1190f,"center",7280f,Offset(0f,-1f),12f,
            DorsalVote.turn(Offset(0f,-1f),1)).first)
        val grid=path.Grid(0f,0f)
        val v=FloatArray(2*(path.columns+1)*(path.rows+1))
        fun projected(s:Float):Offset {
            grid.write(path.frame(r,s,0f),v)
            return TailWater.project(v,path.columns,path.rows,Offset(.5f,1f))
        }
        val previous=projected(TailWater.leadTime(4960f))
        val expected=projected(5048f)
        val late=projected(TailWater.leadTime(5140f))
        assertEquals(expected,late)
        assertNotEquals(previous,late)
        assertNotEquals(projected(5140f),late)
        val flat=floatArrayOf(0f,0f,2f,0f,0f,4f,2f,4f)
        assertEquals(Offset(1f,2f),TailWater.project(flat,1,1,Offset(.5f,.5f)))
        assertEquals(-.2f,TailWater.project(flat,1,1,Offset(-.1f,0f)).x,.001f)
        val goal=Offset(347f,1240f)
        val start=Offset(200f,480f)
        assertTrue(RevealOptics.tip(start,goal,.5f,1f,true).x>300f)
        assertEquals(goal.y,RevealOptics.tip(start,goal,1f,1f,true).y,.001f)
        assertEquals(0f,RevealOptics.opacity(4100f),0f)
    }

    @Test fun exportFromLiveControllerAndRenderer() {
        val c=FishScanRevealController()
        c.start(0); c.lockComparisonClock(7800)
        c.onClassifierReady(100); c.onMaskReady(200); c.onResultPrepared(200)
        assertEquals(3448f,c.frame(5248).revealMs!!,0f)
        assertEquals(1f,TailWater.pulse(5048f),0f)
        val dir=System.getenv("TL24_EXPORT")?.let(::File) ?: return
        val times=dir.resolve("times").readLines().map { it.toLong() }
        assertEquals(537,times.size)
        dir.resolve("actual.csv").bufferedWriter().use { out ->
            out.appendLine("s_ms,demo_ms,local_ms,front_over_extent_plus_59,pull,tip_pulse,flight_u,lead_alpha")
            for (s in times) {
                val local=requireNotNull(c.frame(200+s).revealMs)
                val x=s.toFloat()
                out.appendLine(listOf(s,s+1400,local.toLong(),TailWater.front(x),TailWater.pull(x),
                    TailWater.pulse(x),TailWater.travel(TailWater.progress(local)),RevealOptics.opacity(local)).joinToString(","))
            }
        }
    }
}
