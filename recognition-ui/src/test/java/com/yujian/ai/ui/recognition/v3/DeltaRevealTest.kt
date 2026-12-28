package com.yujian.ai.ui.recognition.v3

import androidx.compose.ui.geometry.Offset
import org.junit.Assert.*
import org.junit.Test

class DeltaRevealTest {
    @Test fun fourClocksAndNoEarlyReceipt() {
        for (extra in listOf(0,800,1600,2400)) {
            val c = FishScanRevealController()
            c.start(0); c.lockComparisonClock(6200 + extra)
            c.onClassifierReady(100); c.onMaskReady(200); c.onResultPrepared(200)
            fun frame(ms: Long) = c.frame(200L + extra + ms)
            assertTrue(frame(3860).shutterVisible)
            assertTrue(frame(4409).shutterVisible)
            assertFalse(frame(4410).shutterVisible)
            assertFalse(frame(4849).nameVisible)
            assertTrue(frame(4850).nameVisible)
            assertTrue(frame(5429).rScaledMs < 360)
            assertEquals(360f,frame(5430).rScaledMs,0f)
            c.onNameFullyDrawn(200L+extra+5429)
            assertEquals(-1L,c.nameStableAtMs)
            c.onNameFullyDrawn(200L+extra+5430)
            c.onNameFullyDrawn(200L+extra+5440)
            assertEquals(200L+extra+5430,c.nameStableAtMs)
            assertEquals(220f,frame(5940).h440Ms,.001f)
            assertEquals(1f,frame(6200).transition,0f)
        }
    }

    @Test fun realPixelSamplingAndNativeVectors() {
        for (n in 2..3) {
            val w = 48*n
            val pixels = IntArray(w*48) { if (it%7==0) -1 else 0 }
            val targets = RevealOptics.lettering(pixels,w,48,n,IntArray(pixels.size))
            assertTrue(targets.isNotEmpty())
            assertTrue(targets.zipWithNext().all { (a,b) -> a.second <= b.second })
            assertTrue(targets.all { it.third in 4830f..5430f })
            assertTrue(RevealOptics.lettering(IntArray(pixels.size),w,48,n,IntArray(pixels.size)).isEmpty())
        }
        assertEquals(64, RevealOptics.cells.size)
        assertTrue(RevealOptics.cells.all { it.poly.size >= 3 })
        assertEquals(266, FishLeapR1.sparks.size)
        assertEquals(.0047819116f,FishLeapR1.sparks.first().phase,1e-8f)
        assertEquals(0f,RevealOptics.opacity(3375f),0f)
        assertEquals(0f,RevealOptics.opacity(4090f),0f)
        val a = Offset(660.74583f,773.2844f)
        val b = Offset(347f,1260.782f)
        assertEquals(b.x,RevealOptics.tip(a,b,1f,1f).x,.001f)
        assertEquals(b.y,RevealOptics.tip(a,b,1f,1f).y,.001f)
        for (hot in listOf(false,true)) {
            val target = Offset(if (hot) 437f else 257f,1330f)
            val p = FishLeapR1.fishBezierPoint(Offset(347f,1340f),target,if(hot) 1f else -1f,.5f,1f)
            assertEquals((1349f + 3*(if(hot) 1375f else 1354f) + 3*(if(hot) 744f else 854f) + 1330f)/8, p.y,.001f)
        }
    }

    @Test fun exportComputedCurves() {
        val dir = System.getenv("P3_CURVE_EXPORT_DIR")?.let { java.io.File(it).apply { mkdirs() } } ?: return
        dir.resolve("native_arcs.csv").bufferedWriter().use { out ->
            for (side in listOf(-1,1)) {
                val start = if (side < 0) 4460 else 4490
                val duration = if (side < 0) 630 else 770
                for (i in 0..duration) {
                    val pt = FishLeapR1.fishBezierPoint(Offset(347f,1340f),Offset(347f+90*side,1330f),
                        side.toFloat(),i.toFloat()/duration,1f)
                    out.appendLine(listOf(side,start+i,pt.x,pt.y).joinToString(","))
                }
            }
        }
        dir.resolve("native_sparks.csv").printWriter().use { out ->
            FishLeapR1.sparks.forEach { out.println(listOf(it.id,it.phase,it.m,it.f,it.z,it.w,it.b,it.sg).joinToString(",")) }
        }
        dir.resolve("native_cells.csv").printWriter().use { out ->
            RevealOptics.cells.forEach { out.println(listOf(it.center.x,it.center.y,it.r,it.l,it.z).joinToString(",")) }
        }
    }
}
