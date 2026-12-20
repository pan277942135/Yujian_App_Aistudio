package com.yujian.ai.ui.recognition.realm

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertSame
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * One attempt → one scene, and the draw must survive being replayed (§05/§09):
 * the same attempt id always resolves to the same entry, appended scenes cannot reshuffle it,
 * and 1:1 weights really do split ~50/50.
 */
class FishRealmSelectorTest {

    private fun scene(id: String, weight: Int = 1, version: Int = 1) = FishRealmScene(
        id = id,
        version = version,
        title = id,
        file = "assets/$id.webp",
        sha256 = "0".repeat(64),
        width = 1122,
        height = 1402,
        weight = weight,
        anchorX = 0.5f,
        anchorY = 0.5f,
        light = "upper_left",
        tone = "light",
    )

    @Test
    fun candidatesAreOrderedByIdNotByManifestOrder() {
        val a = FishRealmSelector.candidates(listOf(scene("deep"), scene("shallows")))
        assertEquals(listOf("deep", "shallows"), a.map { it.id })
        val b = FishRealmSelector.candidates(listOf(scene("shallows"), scene("deep")))
        assertEquals(a.map { it.id }, b.map { it.id })
    }

    @Test
    fun equalWeightsSplitTheUnitInterval() {
        val candidates = FishRealmSelector.candidates(listOf(scene("shallows"), scene("deep")))
        assertEquals("deep", FishRealmSelector.pick(candidates, 0.0f)?.id)
        assertEquals("deep", FishRealmSelector.pick(candidates, 0.49f)?.id)
        assertEquals("shallows", FishRealmSelector.pick(candidates, 0.51f)?.id)
        assertEquals("shallows", FishRealmSelector.pick(candidates, 1.0f)?.id)
    }

    @Test
    fun weightsShiftTheBoundary() {
        val candidates = FishRealmSelector.candidates(listOf(scene("shallows", weight = 1), scene("deep", weight = 2)))
        assertEquals("deep", FishRealmSelector.pick(candidates, 0.30f)?.id)
        assertEquals("shallows", FishRealmSelector.pick(candidates, 0.70f)?.id)
    }

    @Test
    fun theSameAttemptIdIsAlwaysTheSameScene() {
        val candidates = FishRealmSelector.candidates(listOf(scene("shallows"), scene("deep")))
        val first = FishRealmSelector.pickForAttempt(candidates, "attempt-abc-123")
        repeat(20) {
            assertSame(first, FishRealmSelector.pickForAttempt(candidates, "attempt-abc-123"))
        }
    }

    @Test
    fun differentAttemptsCanLandOnEitherScene() {
        val candidates = FishRealmSelector.candidates(listOf(scene("shallows"), scene("deep")))
        val picks = (0 until 64).map { FishRealmSelector.pickForAttempt(candidates, "attempt-$it")?.id }.toSet()
        assertEquals(setOf("shallows", "deep"), picks)
    }

    @Test
    fun addingAThirdSceneDoesNotMoveExistingBuckets() {
        val two = FishRealmSelector.candidates(listOf(scene("shallows"), scene("deep")))
        val deepBefore = FishRealmSelector.pick(two, 0.10f)
        val three = FishRealmSelector.candidates(listOf(scene("shallows"), scene("deep"), scene("trench")))
        // "trench" sorts after both, so only the tail bucket is new; deep's window is untouched.
        assertEquals("deep", deepBefore?.id)
        assertEquals("deep", FishRealmSelector.pick(three, 0.10f)?.id)
        assertEquals("trench", FishRealmSelector.pick(three, 0.90f)?.id)
    }

    @Test
    fun emptyPoolIsNullNotACrash() {
        assertEquals(null, FishRealmSelector.pick(emptyList(), 0.5f))
        assertTrue(FishRealmSelector.unitFraction("").let { it in 0f..1f })
        assertNotEquals(0f, FishRealmSelector.unitFraction("x"))
    }
}
