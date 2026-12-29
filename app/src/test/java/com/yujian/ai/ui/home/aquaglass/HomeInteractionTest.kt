package com.yujian.ai.ui.home.aquaglass

import org.junit.Assert.*
import org.junit.Test

class HomeInteractionTest {
    @Test fun lateSettlesCannotOverrideNewSavesAndReturnsUseTheBrowsedId() {
        val owner = HomeAnchor()
        val ids = listOf("C", "D", "B", "A")
        val obsolete = owner.begin()
        owner.save("tx1", "C")
        val entry = owner.begin()
        assertFalse(owner.publish(obsolete, ids, "A", true))
        assertFalse(owner.publish(entry, ids.drop(1), "B", false))
        assertEquals("C", owner.resolve(ids, true))
        assertTrue(owner.publish(entry, ids, "C", false))
        for (id in listOf("D", "A", "B")) {
            assertTrue(owner.publish(owner.begin(), ids, id, true))
            owner.save("tx1", "C")
            assertEquals(id, owner.resolve(ids.reversed(), true))
        }
        assertNull(owner.resolve(emptyList(), false))
        assertEquals("B", owner.resolve(ids, true))
        assertEquals("D", owner.resolve(ids - "B", true))
        assertNull(owner.resolve(emptyList(), true))
        assertNull(HomeAnchor().resolve(ids, true))
        val nine = listOf("I", "H", "G", "F", "E") + ids
        owner.save("tx2", "A")
        assertEquals("A", owner.resolve(nine, true))
        owner.save("tx3", "I")
        assertFalse(owner.publish(entry, nine, "A", false))
        assertEquals("I", owner.resolve(nine, true))
    }

    @Test fun reversalVerticalLongCancelledAndCoalescedGesturesNeverClick() {
        val touch = HomeTouch()
        for ((x, y) in listOf(-425f to 0f, 438f to 0f, 0f to 80f, 11f to 11f)) {
            touch.down()
            touch.sample(x, y, 14f, 350, 500)
            touch.sample(0f, 0f, 14f, 355, 500)
            assertFalse(touch.tap)
            assertEquals(y == 0f, touch.horizontal)
        }
        touch.down()
        touch.sample(2f, 1f, 14f, 50, 500)
        assertTrue(touch.tap)
        touch.cancel()
        assertFalse(touch.tap)
        touch.down()
        touch.sample(1f, 0f, 14f, 500, 500)
        assertFalse(touch.tap)
    }

    @Test fun strictProductionBoundariesAndOpposingVelocity() {
        for (d in listOf(-1, 1)) {
            fun delta(x: Float, v: Float) = AquaGlassCarouselMotion.targetPageDelta(x * d, v * d)
            for (x in listOf(.299f, .300f)) for (v in listOf(.849f, .850f)) assertEquals(0, delta(x, v))
            assertEquals(d, delta(.301f, .850f))
            assertEquals(d, delta(.299f, .851f))
            assertEquals(-d, delta(.301f, -.851f))
        }
    }
}
