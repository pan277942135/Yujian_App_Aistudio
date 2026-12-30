package com.yujian.ai.ui.recognition.v3

import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import kotlin.math.*
import org.junit.Assert.*
import org.junit.Test

/** R27 LIFE. Advance the display clock from callbacks, never from a pose table. */
class LifeMotionTest {
    private val water = Rect(0f, 0f, 720f, 1200f)

    private fun trip(turn: Float, interval: Long, meshCheck: Boolean, stall: Boolean = false) {
        val box = Rect(300f, 360f, 420f, 740f)
        val head = Offset(cos(turn), -sin(turn))
        val plan = requireNotNull(Swim.orient(box, 720f, 1200f, "center", 7280f, head, 0f, turn).first)
        val grid = plan.Grid(0f, 0f)
        val vertices = FloatArray((plan.columns+1)*(plan.rows+1)*2)
        val state = PoseRecovery()
        val clock = FlowClock(0, 7800, plan.turnDurationMs)
        var prior: Swim.Frame? = null
        var now = 0L
        var skipped = false
        var start = Float.NaN
        val witness = mutableListOf<String>()
        while (clock.position < 7280) {
            val dt = if (stall && !skipped && clock.position >= 4450) {
                skipped = true
                now += 240
                assertEquals(clock.position, clock.advance(now, false))
                32L
            } else interval
            now += dt
            val s = clock.advance(now, true).toFloat()
            if (s <= 3860f) continue
            val want = plan.frame(box, s, 0f)
            val got = requireNotNull(state.choose(s, now, want, prior, head) { frame ->
                grid.write(frame, vertices)
                !meshCheck || plan.safeMesh(vertices, 720f, 1200f, s)
            })
            if (now in 4432L..4608L) witness.add("$now/$s/${want.angle}/${got.angle}/${state.mode}")
            prior?.let {
                val delta = got.angle - it.angle
                assertTrue(abs(atan2(sin(delta), cos(delta))) <= min(dt,48)*.00371f+.00011f)
            }
            if (s == 4720f) start = got.center.x
            prior = got
        }
        assertEquals(witness.joinToString(), turn, requireNotNull(prior).angle, .002f)
        assertTrue(requireNotNull(prior).center.x-start >= 36f)
        assertFalse(state.inPlace)
    }

    @Test fun turnAt16msWithSafeBody() = trip(PI.toFloat()/2,16,false)
    @Test fun turnAt16msWithProductionMesh() = trip(PI.toFloat()/2,16,true)
    @Test fun controlsAndDroppedSubmission() {
        trip(PI.toFloat()/2,10,true)
        trip(PI.toFloat()/4,16,true)
        trip(-PI.toFloat()/2,16,true)
        trip(PI.toFloat()/2,16,true,true)
    }

    @Test fun noJumpAcrossAngleSeamOrThroughUnsafeVertices() {
        val state = PoseRecovery()
        fun pose(a: Float) = Swim.Frame(Offset(250f,340f),1f,a,2f,0f)
        val start = pose(PI.toFloat()-.01f)
        val end = pose(-PI.toFloat()+.01f)
        state.choose(4100f,1000L,start,null,null) { true }
        assertSame(end,state.choose(4116f,1016L,end,start,null) { true })
        assertSame(end,state.choose(4132f,1032L,pose(0f),end,null) { it===end })
        assertNull(state.choose(4148f,1048L,pose(0f),end,null) { false })
    }

    @Test fun visibleLengthAndLateStroke() {
        val box = Rect(57.6f,430f,662.4f,600f)
        val plan = requireNotNull(Swim.orient(box,720f,1200f,"center",7280f,Offset(-1f,0f),0f,0f).first)
        assertTrue(plan.frame(box,4080f,0f).scale > .85f)
        val samples = (4720 until 7280 step 8).map {
            val pose = plan.frame(box,it.toFloat(),0f)
            val relative = plan.point(Offset(.94f,.5f),pose)-pose.center
            relative.y*pose.c-relative.x*pose.s
        }
        for (window in samples.chunked(64)) assertTrue(window.max()-window.min() > 6f)
        assertTrue(samples.zipWithNext().count { (a,b) -> a*b < 0 } >= 2)
    }

    @Test fun unsignedAxisIsInterchangeableAndAnchorIsStable() {
        val source=Rect(140f,200f,580f,1064f)
        val axis=Offset(.15f,sqrt(1f-.15f*.15f))
        val support=VisibleSupport(true,"OK",axis,null,Offset(.35f,.01f),Offset(.66f,.99f))
        fun path(a:Offset)=requireNotNull(Swim.inPlace(source,720f,1190f,7280f,a,water,support))
        val first=path(axis)
        val second=path(-axis)
        val mesh=first.Grid(0f,0f)
        val vertices=FloatArray((first.columns+1)*(first.rows+1)*2)
        val start=first.frame(source,4720f,0f)
        val bends=mutableListOf<Float>()
        for (s in 4720..7280 step 10) {
            val frame=first.frame(source,s.toFloat(),0f)
            val reversed=second.frame(source,s.toFloat(),0f)
            assertEquals(start.center,frame.center)
            assertEquals(0f,frame.angle,0f)
            mesh.write(frame,vertices)
            assertTrue(first.safeMesh(vertices,720f,1190f,s.toFloat()))
            val uv=Offset(.62f,.95f)
            val target=first.point(uv,frame)
            assertTrue((target-second.point(uv,reversed)).getDistance()<.01f)
            assertTrue((target-TailWater.project(vertices,first.columns,first.rows,uv)).getDistance()<2f)
            bends.add(target.x)
        }
        assertTrue(bends.max()-bends.min()>20f)
        vertices.fill(1f)
        assertFalse(first.safeMesh(vertices,720f,1190f))
    }
    @Test fun shortHandoffRespectsTurnRate() {
        val rejects = mutableSetOf<String>()
        val plan = Swim.orient(Rect(310f,420f,410f,740f),720f,1190f,"center",5680f,
            Offset(0f,-1f),12f,PI.toFloat()/2) { _,ms,reason -> rejects.add("$ms $reason") }
        assertNotNull(rejects.take(8).toString(),plan.first)
    }

    @Test fun broadMarginsDoNotFoldOnShortAxisTrips() {
        for (axis in listOf(Offset(0f,1f),Offset(0f,-1f),Offset(1f,0f),Offset(-1f,0f))) {
            val box = if (axis.x==0f) Rect(170f,230f,420f,342f) else Rect(230f,170f,342f,420f)
            val plan = requireNotNull(Swim.straight(box,720f,1200f,7280f,axis,water))
            val grid = plan.Grid(0f,0f)
            val v = FloatArray(2*(plan.columns+1)*(plan.rows+1))
            for (ms in 3860..7280 step 10) {
                val pose = plan.frame(box,ms.toFloat(),0f)
                grid.write(pose,v)
                assertTrue("$axis at $ms",plan.safeMesh(v,720f,1200f,ms.toFloat()))
                val uv = Offset(.93f,.07f)
                assertTrue((plan.point(uv,pose)-TailWater.project(v,plan.columns,plan.rows,uv)).getDistance()<2f)
            }
            val delta = plan.frame(box,7240f,0f).center-plan.frame(box,4720f,0f).center
            assertTrue(delta.x*axis.x+delta.y*axis.y>=36f)
        }
    }

    @Test fun pupilNeedsDarkInteriorAndContinuousSurround() {
        val w = 128
        val rings = SwimEvidence.PupilRings(w,240)
        fun match(pixel:(Double,Int,Int)->Int) = rings.matches(64,64,w,5) { i ->
            val x = i%w-64
            val y = i/w-64
            pixel(hypot(x.toDouble(),y.toDouble()),x,y)
        }
        assertTrue(match { d,x,y -> if (d<13 && !(x==0 && y>0)) 5 else 64 })
        assertFalse(match { d,_,_ -> if (d<13 || d>20) 5 else 150 })
        assertFalse(match { _,x,y -> if (abs(x)<5 || abs(y)<5) 5 else 150 })
        assertFalse(match { d,_,_ -> if (d<13) -1 else 150 })
        assertFalse(rings.matches(7,64,w,5) { fail("sample outside crop"); 0 })
    }

    @Test fun trueCompetingEyesMustStayUnsigned() {
        val w = 560
        val h = 202
        fun silhouette(opposite: Boolean) = IntArray(w*h) { i ->
            val x = i%w
            val y = i/w-100
            val half = when {
                x<405 -> 88
                x<457 -> 88-(x-405)
                x<488 -> 36
                x<504 -> 36+2*(x-488)
                else -> 66
            }
            when {
                abs(y)>half -> 0
                (abs(x-65)<6 || opposite && abs(x-505)<6) && abs(y-21)<6 -> 0xff070708.toInt()
                else -> 0xffa0adbb.toInt()
            }
        }
        val one = silhouette(false)
        val original = SwimEvidence.motion(BodyProfile(w,h,one,robust=true),one)
        assertTrue(original.toString(),(original.axis?.x ?: 0f)<-.99f)
        val both = silhouette(true)
        val decision = SwimEvidence.motion(BodyProfile(w,h,both,robust=true),both)
        assertTrue(decision.toString(),decision.conflict)
        assertNull(decision.axis)
    }
}
