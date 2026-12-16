package com.yujian.ai.ui.home

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * R2.6 pure-Kotlin geometry solver contract. The solver is the single final
 * production geometry for the KF00 home card/Pager; these tests are independent
 * arithmetic checks on the JVM, not device renders.
 */
class GeminiHomeResolvedGeometryTest {

    private val aspect = 247f / 293f

    private fun solve(
        availW: Float,
        availH: Float,
        maxW: Float = 300f,
        maxH: Float = 300f,
        minH: Float = 180f,
        hasNeighbors: Boolean = true,
    ) = resolveResolvedHomeGeometry(
        availableWidthDp = availW,
        availableCardHeightDp = availH,
        maxCardWidthDp = maxW,
        maxCardHeightDp = maxH,
        minReadableCardHeightDp = minH,
        neighborHeightFraction = 0.667f,
        peekTopOffsetDp = 15f,
        hasNeighbors = hasNeighbors,
    )

    @Test
    fun `reference window keeps frozen 247-293 aspect and legal peek`() {
        val g = solve(availW = 390f, availH = 600f)
        val actualAspect = g.cardWidthDp / g.cardHeightDp
        assertEquals(aspect, actualAspect, 0.015f)
        assertTrue("card must fit available width", g.cardWidthDp <= 390f)
        assertTrue("neighbor full width within 0.42..0.86",
            g.neighborWidthDp / g.cardWidthDp in 0.42f..0.86f)
        assertTrue("visible peek ratio within frozen 10%-14%",
            g.neighborVisibleRatio in 0.10f..0.14f)
    }

    @Test
    fun `height-limited card shrinks width and height together`() {
        val ample = solve(availW = 390f, availH = 600f)
        val squeezed = solve(availW = 390f, availH = 220f)
        assertEquals(aspect, squeezed.cardWidthDp / squeezed.cardHeightDp, 0.015f)
        assertTrue("squeezed height <= available", squeezed.cardHeightDp <= 220f + 1f)
        assertTrue("squeezed card is smaller than ample",
            squeezed.cardWidthDp < ample.cardWidthDp)
    }

    @Test
    fun `max height cap does not break aspect`() {
        val g = solve(availW = 390f, availH = 500f, maxH = 240f)
        assertEquals(aspect, g.cardWidthDp / g.cardHeightDp, 0.015f)
        assertTrue("height capped", g.cardHeightDp <= 240f + 1f)
    }

    @Test
    fun `below minimum readable enters scroll path`() {
        val g = solve(availW = 390f, availH = 120f, minH = 180f)
        assertTrue(g.scrollRequired)
        val minW = 180f * aspect
        assertTrue("keeps minimum readable width", g.cardWidthDp >= minW - 1f)
    }

    @Test
    fun `narrow viewport never renders wider than available`() {
        val g = solve(availW = 260f, availH = 500f)
        assertTrue(g.cardWidthDp <= 260f + 1f)
        assertEquals(aspect, g.cardWidthDp / g.cardHeightDp, 0.015f)
    }

    @Test
    fun `single record has no neighbor geometry`() {
        val g = solve(availW = 390f, availH = 600f, hasNeighbors = false)
        assertEquals(0f, g.neighborWidthDp, 0f)
        assertEquals(0f, g.neighborVisibleWidthDp, 0f)
        assertEquals(g.cardWidthDp, g.trackWidthDp, 1f)
    }
}
