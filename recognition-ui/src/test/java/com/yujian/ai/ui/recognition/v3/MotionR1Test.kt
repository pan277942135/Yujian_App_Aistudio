package com.yujian.ai.ui.recognition.v3

import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import org.junit.Assert.*
import org.junit.Test

class MotionR1Test {
    private val w=160
    private val h=80
    private val fish=IntArray(w*h) { i ->
        val x=i%w
        val y=i/w
        if (y in 9..70 && !(x in 65..82 && y<24)) 0xff586f84.toInt() else 0
    }
    private val view=Rect(0f,0f,720f,1230f)
    private fun support(mask:IntArray=fish,exclude:BooleanArray=BooleanArray(mask.size))=
        VisibleSupport.inspect(mask,w,h,exclude)

    @Test fun flatCutAndNotchAreNotInternalBreaks() {
        val clean=support()
        assertTrue(clean.independent)
        val narrow=fish.clone()
        for (y in 0 until h) if (y !in 39..40) narrow[y*w+49]=0
        assertTrue(support(narrow).independent)
        for (y in 0 until h) narrow[y*w+49]=0
        assertFalse(support(narrow).independent)
        assertNotNull(PhotoFlex.plan(support(narrow)))
    }

    @Test fun unsafePixelsStayPinnedEvenWhenTheyConnectAcrossTheBody() {
        val blocked=BooleanArray(fish.size) { it%w in 65..90 }
        val sample=support(exclude=blocked)
        assertFalse(sample.independent)
        val flex=requireNotNull(PhotoFlex.plan(sample))
        val box=Rect(0f,0f,320f,160f)
        val displacements=mutableListOf<Float>()
        for (time in 4720..7270 step 20) {
            flex.update(box,time.toFloat())
            for (uv in listOf(Offset(.5f,.5f),Offset(.46f,.4f),Offset(.1f,.02f))) {
                val d=flex.project(uv)-Offset(uv.x*320f,uv.y*160f)
                assertTrue(d.getDistance()<.001f)
            }
            displacements.add(flex.relativePx)
        }
        assertTrue(displacements.min()<0f && displacements.max()>0f)
        assertTrue(displacements.zipWithNext().count { (a,b) -> a*b<0 }>=2)
        assertNull(PhotoFlex.plan(support(exclude=BooleanArray(fish.size){true})))
    }

    @Test fun noHeadingEntersWaterWithoutTranslationRotationOrFakeTail() {
        val source=Rect(0f,0f,430f,177f)
        val plan=requireNotNull(Swim.inPlace(source,720f,1170f,7280f,support().axis,view))
        assertEquals("IN_PLACE",plan.route)
        val grid=plan.Grid(0f,0f)
        val vertex=FloatArray((plan.columns+1)*(plan.rows+1)*2)
        val start=plan.frame(source,3860f,0f)
        assertEquals(source.center,start.center)
        assertEquals(1f,start.scale,0f)
        val stationary=plan.frame(source,4720f,0f)
        val trace=mutableListOf<Float>()
        for (ms in 3860..7270 step 10) {
            val pose=plan.frame(source,ms.toFloat(),0f)
            assertEquals(0f,pose.angle,0f)
            grid.write(pose,vertex)
            assertTrue(plan.safeMesh(vertex,720f,1170f,ms.toFloat()))
            if (ms>=4720) {
                assertEquals(stationary.center,pose.center)
                assertEquals(stationary.scale,pose.scale,0f)
                assertEquals(pose.center,plan.point(Offset(.5f,.5f),pose))
                trace.add(plan.point(Offset(.12f,.5f),pose).y-pose.center.y)
            }
        }
        assertTrue(trace.min()<0f && trace.max()>0f)
        assertTrue(trace.zipWithNext().count { (a,b) -> a*b<0f }>=2)
    }

    @Test fun nativeRowsOverrideOnlySamplingGaps() {
        val rows=SupportRows(7)
        rows.add(intArrayOf(-1,0,0,0,0,0,-1))
        rows.add(intArrayOf(0,-1,0,0,0,-1,0))
        rows.add(intArrayOf(0,0,-1,-1,-1,0,0))
        assertEquals(1,rows.components)
        val down=fish.clone()
        for (y in 0 until h) down[y*w+68]=0
        assertFalse(support(down).independent)
        assertTrue(VisibleSupport.inspect(down,w,h,BooleanArray(w*h),nativeComponents=rows.components).independent)
        rows.add(IntArray(7))
        rows.add(IntArray(7){ -1 })
        assertEquals(2,rows.components)
        assertFalse(VisibleSupport.inspect(fish,w,h,BooleanArray(w*h),nativeComponents=rows.components).independent)
    }

    @Test fun aSingleTangentPixelCannotStandInForAHandOrRod() {
        val connected=BooleanArray(w*h)
        connected[10*w+40]=true
        assertFalse(MotionInput.intrusions(connected,fish,w).any { it })
        connected[11*w+40]=true
        assertFalse(support(exclude=MotionInput.intrusions(connected,fish,w)).independent)
        val colors=IntArray(w*h){ 0xffaaaaaa.toInt() }
        val blocked=BooleanArray(w*h)
        colors[9*w+38]=-16777216
        assertFalse(MotionInput.exteriorBands(fish,colors,w,h,blocked))
        for (y in 0 until h) colors[y*w+38]=-16777216
        assertTrue(MotionInput.exteriorBands(fish,colors,w,h,blocked))
        assertTrue((9..70).all { blocked[it*w+38] })
        assertNotNull(PhotoFlex.plan(support(exclude=blocked)))
    }

    @Test fun missingDorsalVoteDoesNotForceAStationaryTrip() {
        val source=Rect(170f,230f,420f,342f)
        val axis=Offset(0f,1f)
        val plan=requireNotNull(Swim.straight(source,720f,1170f,7280f,axis,view))
        val a=plan.frame(source,4720f,0f)
        val b=plan.frame(source,7240f,0f)
        assertEquals(0f,b.angle,0f)
        assertEquals(a.center.x,b.center.x,.001f)
        assertTrue(b.center.y-a.center.y>=36f)
    }
}
