package com.yujian.ai.ui.home.aquaglass

import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test

/**
 * R3-01 — resource generation, session epoch and render-token staleness.
 *
 * These assertions run on the CPU: they cover the *decision* layer that the device tests
 * (`AquaGlassBitmapOwnershipRegressionTest`, marked DEVICE_PENDING without a device) then exercise
 * with real Canvas pixels. A token that is stale must never be able to commit a result, and a
 * low-memory release or an account switch must move the identity that async work captured.
 */
class AquaGlassR3LifecycleTest {

    @Before
    fun setUp() = AquaGlassResourceGeneration.resetForTest()

    @After
    fun tearDown() = AquaGlassResourceGeneration.resetForTest()

    @Test
    fun `R3-L-01 fresh token is current`() {
        val token = newAquaGlassRenderToken()
        assertFalse(token.isStale)
        assertEquals(AquaGlassResourceGeneration.current(), token.generation)
        assertEquals(AquaGlassResourceGeneration.session(), token.sessionEpoch)
    }

    @Test
    fun `R3-L-02 request ids are monotonic so a late callback is identifiable`() {
        val first = newAquaGlassRenderToken()
        val second = newAquaGlassRenderToken()
        assertTrue("request ids must strictly increase", second.requestId > first.requestId)
        assertNotEquals(first.requestId, second.requestId)
    }

    @Test
    fun `R3-L-03 low memory bump invalidates an in flight token`() {
        val token = newAquaGlassRenderToken()
        assertFalse(token.isStale)
        AquaGlassResourceGeneration.bump("low_memory_release")
        assertTrue("a token captured before the release must be stale", token.isStale)
        assertFalse(newAquaGlassRenderToken().isStale)
    }

    @Test
    fun `R3-L-04 account switch invalidates both generation and session`() {
        val token = newAquaGlassRenderToken()
        val previousGeneration = AquaGlassResourceGeneration.current()
        val previousSession = AquaGlassResourceGeneration.session()
        AquaGlassResourceGeneration.newSession("account_switch")
        assertTrue("a token from the previous account must be stale", token.isStale)
        assertTrue(AquaGlassResourceGeneration.current() > previousGeneration)
        assertTrue(AquaGlassResourceGeneration.session() > previousSession)
    }

    @Test
    fun `R3-L-05 slow request A cannot commit after fast request B and a release`() {
        // A starts, B starts and finishes, then the caches are released (background/trim).
        val requestA = newAquaGlassRenderToken()
        val requestB = newAquaGlassRenderToken()
        assertTrue(requestB.requestId > requestA.requestId)
        AquaGlassResourceGeneration.bump("low_memory_release")
        // A resolves now: it is older than B and older than the release, so it must be dropped.
        assertTrue(requestA.isStale)
        assertTrue(requestB.isStale)
        // Only a token created after the release may commit.
        assertFalse(newAquaGlassRenderToken().isStale)
    }

    @Test
    fun `R3-L-06 card cache keys carry the generation so stale keys cannot hit`() {
        val currentKey = AquaGlassCardLayerCache.keyFor(
            accountKey = "acct",
            cardId = "card",
            photoKey = "a".repeat(64),
            sourceWidthPx = 100,
            sourceHeightPx = 100,
            cropPlanHash = "plan",
            density = 1f,
            cardWidthPx = 200,
            cardHeightPx = 260,
        )
        assertEquals(AquaGlassResourceGeneration.current(), currentKey.resourceGeneration)
        val staleKey = currentKey.copy(resourceGeneration = currentKey.resourceGeneration - 1)
        assertNotEquals("a stale key is a different identity", currentKey, staleKey)
        AquaGlassResourceGeneration.bump("low_memory_release")
        val afterRelease = currentKey.copy(resourceGeneration = AquaGlassResourceGeneration.current())
        assertNotEquals(currentKey, afterRelease)
    }

    @Test
    fun `R3-L-07 generation trail records why it moved`() {
        AquaGlassResourceGeneration.bump("low_memory_release")
        AquaGlassResourceGeneration.newSession("account_switch")
        val trail = AquaGlassResourceGeneration.trail()
        assertTrue(trail.any { it.contains("low_memory_release") })
        assertTrue(trail.any { it.contains("session:account_switch") })
    }
}
