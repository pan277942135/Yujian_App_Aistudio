package com.yujian.ai.ui.recognition.v3

import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import com.yujian.ai.ui.recognition.realm.RealmPairs
import org.junit.Assert.*
import org.junit.Test
import kotlin.math.*

class Swim02MotionTest {
    private val sea=Rect(0f,0f,720f,1190f)
    private val box=Rect(100f,360f,620f,540f)
    private val body=VisibleSupport(true,"CLEAN_VISIBLE",Offset(1f,0f),null,
        Offset(0f,.5f),Offset(1f,.5f),.22f)

    @Test fun pairsAreCompleteAndOldLightingRemainsAddressable() {
        assertEquals(RealmPairs.scenes.map { it.first },RealmPairs.eligible(true,false))
        for ((a,b) in RealmPairs.archived) {
            assertEquals(a,RealmPairs.lighting(a.id,a.version,a.sha256)?.scene)
            assertNull(RealmPairs.lighting(a.id,a.version,"bad"))
            assertEquals(b,RealmPairs.back(a))
            if (a.version==1) {
                assertNotEquals(a.file,b.file)
                assertNotEquals(a.sha256,b.sha256)
                assertEquals(1024,a.width)
                assertEquals(1254,b.width)
            }
        }
    }

    @Test fun currentWithoutHeadingAndForwardAreDifferent() {
        val flow=requireNotNull(Swim.current(box,720f,1190f,7280f,sea,body))
        assertNull(Swim.current(box,720f,1190f,7280f,sea,body.copy(independent=false)))
        val straight=requireNotNull(Swim.straight(box,720f,1190f,7280f,body.axis,sea,body))
        val turned=requireNotNull(Swim.orient(box,720f,1190f,"center",7280f,body.axis,0f,0f,sea,body).first)
        for ((path,range) in listOf(flow to .12f.. .20f,straight to .15f.. .25f,turned to .28f.. .35f)) {
            val start=path.frame(box,4720f,0f)
            val end=path.frame(box,7280f,0f)
            val net=(end.center-start.center).getDistance()/720f
            assertTrue("route=${path.route} net=$net",net in range)
            assertFalse(path.stationary)
            val grid=path.Grid(0f,0f)
            val mesh=FloatArray(2*(1+path.rows)*(1+path.columns))
            for (ms in 3860..7280 step 10) {
                val f=path.frame(box,ms.toFloat(),0f)
                grid.write(f,mesh)
                assertTrue(path.safeMesh(mesh,720f,1190f,ms.toFloat()))
                if (path===flow) assertEquals(0f,f.angle,0f)
            }
        }
    }

    @Test fun retryNeverOverridesAnEyeConflictOrChangesSource() {
        val input=IntArray(240*96) { if (it%240 in 5..229) 0xff609090.toInt() else 0 }
        val before=input.clone()
        val p=BodyProfile(240,96,input,robust=true)
        val prior=SwimEvidence.Decision(null,"EYE_CONFLICT","two ends")
        assertNull(MotionHeading.travel(p,input,body.axis,prior))
        assertNull(MotionHeading.travel(p,input,body.axis,prior.copy(reason="TAIL_AMBIGUOUS")))
        assertArrayEquals(before,input)
    }

    @Test fun invalidBendGlidesAndRejoinsWithoutTeleport() {
        for (dt in listOf(16,33,48)) for (fault in listOf(60,150,300)) {
            val state=PoseRecovery(720f)
            var last:Swim.Frame?=null
            for (t in 0..800 step dt) {
                val want=Swim.Frame(Offset(200f+t*.12f,200f),1f,0f,5f,t*.01f)
                val pose=requireNotNull(state.choose(5000f+t,t.toLong(),want,last,body.axis) {
                    t !in 100..100+fault || it.wave==0f || it===last
                })
                last?.let { assertTrue(pose.center.x-it.center.x in 0f..dt*.24f) }
                assertSame(pose,state.choose(5000f+t,t+1000L,want,pose,body.axis){true})
                last=pose
            }
            assertTrue(requireNotNull(last).center.x>288f)
            assertEquals("TRACKING",state.mode)
        }
    }
}
