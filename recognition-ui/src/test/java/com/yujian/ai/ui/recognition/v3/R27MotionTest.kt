package com.yujian.ai.ui.recognition.v3

import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import org.junit.Assert.*
import org.junit.Test
import kotlin.math.abs
import kotlin.math.max

class R27MotionTest {
    @Test fun sameOwnerResizeKeepsOneOpticalLockWithNoSecondProjection() {
        val old=ScanViewport(720f,1600f)
        val next=ScanViewport(1600f,720f)
        val outline=floatArrayOf(.1f,.2f,.8f,.2f,.4f,.7f)
        val first=FlowR2MainLight(outline,Offset(.1f,.5f),null)
        val replacement=FlowR2MainLight(outline,null,null)
        first.resolve(5066f,5048f,old.width,old.height,Offset(180f,800f)) { error("tip") }
        replacement.inheritLock(first,old,next)
        val point=replacement.resolve(5100f,5048f,next.width,next.height,null) { error("second lock") }
        assertEquals(Offset(400f,360f),point)
        assertEquals(LightSource.TAIL,replacement.source)
        assertEquals(1,replacement.locks)
    }

    @Test fun visibleEdgeStartsInPlaceAndEntersCruiseBeforeTurning() {
        val view = Rect(0f,24f,720f,1270f)
        for (sign in listOf(1f,-1f)) for (lane in listOf("left","center","right")) {
            val source = if (sign>0) Rect(386f,24f,717f,153f) else Rect(3f,1140f,334f,1269f)
            val path = requireNotNull(Swim.orient(source,720f,1190f,lane,7280f,Offset(sign,0f),
                24f,0f,view).first)
            val grid = path.Grid(0f,0f)
            val mesh = FloatArray(2*(path.columns+1)*(path.rows+1))
            val first = path.frame(source,3860f,0f)
            assertEquals(source.center,first.center)
            assertEquals(1f,first.scale,0f)
            val start = path.frame(source,4720f,0f)
            var prior = first
            val tails = mutableListOf<Float>()
            for (t in 3860..7270 step 10) {
                val pose = path.frame(source,t.toFloat(),0f)
                grid.write(pose,mesh)
                assertTrue(path.safeMesh(mesh,720f,1190f,t.toFloat()))
                if (t>=4080) assertTrue(path.safeMesh(mesh,720f,1190f))
                if (t>4720) {
                    assertTrue(sign*(pose.center.x-prior.center.x)>0f)
                    val tip = path.point(Offset(if(sign>0) 0f else 1f,.5f),pose)-pose.center
                    tails.add(tip.y*pose.c-tip.x*pose.s)
                }
                prior=pose
            }
            assertTrue(sign*(prior.center.x-start.center.x)>=36f)
            assertTrue(tails.max()-tails.min()>=max(3f,.015f*start.scale*source.width))
            assertTrue(tails.filter { abs(it)>.1f }.zipWithNext().count { (a,b) -> a*b<0f }>=2)
        }
        assertNull(Swim.orient(Rect(-2f,60f,258f,180f),720f,1190f,"center",7280f,
            Offset(1f,0f),18f,0f,view).first)
    }
}
