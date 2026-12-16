package com.yujian.ai.ui.home.aquaglass

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Bubble field: the frozen CPU motion equation, plus the "at least three visible bubbles at any
 * moment" requirement the acceptance round checks at 0 / 3 / 6 / 10 s.
 */
class AquaGlassMotionTest {

    private val density = 2.75f
    private val sceneScale = aquaGlassSceneScale(1080f)

    private fun framesAt(timeSeconds: Float): List<BubbleFrame> =
        AquaGlassBubbles.map { bubbleFrameAt(it, timeSeconds, density, sceneScale) }

    @Test
    fun `three bubbles are visible across the whole ten second acceptance window`() {
        var t = 0f
        while (t <= 12f) {
            val visible = framesAt(t).count { it.visible }
            assertTrue("t=$t visible=$visible", visible >= BUBBLE_VISIBLE_MIN)
            t += 0.1f
        }
    }

    @Test
    fun `bubbles stay inside their lane and never leave the reference bounds`() {
        var t = 0f
        while (t <= 20f) {
            AquaGlassBubbles.forEach { record ->
                val frame = bubbleFrameAt(record, t, density, sceneScale)
                val lo = record.bandLoRefPx * sceneScale
                val hi = record.bandHiRefPx * sceneScale
                assertTrue("${record.id} y=${frame.centerYPx} band=$lo..$hi", frame.centerYPx in lo..hi)
                assertTrue(frame.fade in 0f..1f)
            }
            t += 0.05f
        }
    }

    @Test
    fun `fade reaches zero at both lane edges so recycling is never a teleport`() {
        val record = AquaGlassBubbles.first()
        val lo = record.bandLoRefPx * sceneScale
        val hi = record.bandHiRefPx * sceneScale
        val span = hi - lo
        val speed = record.speedDpPerSecond * density
        // y == lo happens when the travelled distance is a whole span
        val t = (record.y0RefPx * sceneScale - lo) / speed
        val atTop = bubbleFrameAt(record, t, density, sceneScale)
        assertTrue(atTop.centerYPx <= lo + span * 0.02f)
        assertTrue(atTop.fade < 0.05f)
    }

    @Test
    fun `motion is deterministic for the same scene time`() {
        val a = framesAt(3.7f).map { it.centerXPx to it.centerYPx }
        val b = framesAt(3.7f).map { it.centerXPx to it.centerYPx }
        assertEquals(a, b)
    }

    @Test
    fun `scene scale follows the viewport width`() {
        assertEquals(1f, aquaGlassSceneScale(841f), 0.001f)
        assertEquals(1.2842f, aquaGlassSceneScale(1080f), 0.001f)
        assertEquals(7, AquaGlassBubbles.map { it.id }.distinct().size)
        assertEquals(BubbleDepth.NEAR, AquaGlassBubbles.first { it.id == "B04" }.depth)
    }
}