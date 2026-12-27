package com.yujian.ai.ui.home

import com.yujian.ai.catches.CatchStatistics
import com.yujian.ai.catches.RemoteCatch
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class CatchArchiveStateTest {
    private fun sampleCatch(id: String) = RemoteCatch(
        id = id,
        speciesId = "sp-$id",
        speciesName = "鲫鱼",
        confidence = 0.9f,
        lengthCm = 20f,
        weightKg = 0.5f,
        location = "湖边",
        story = null,
        capturedAt = "2026-12-01T08:00:00+08:00",
        modelVersion = "v1",
        imageUrl = "/api/v1/catches/$id/media",
        createdAt = "2026-12-01T08:00:00+08:00",
    )

    @Test
    fun beginLoadKeepsSnapshotForSameOwnerAndGeneration() {
        val initial = CatchArchiveState(
            catches = listOf(sampleCatch("1")),
            statistics = CatchStatistics(totalCatches = 1, speciesCount = 1),
            resolved = true,
            ownerKey = "user-a",
            sessionGeneration = 3L,
        )
        val refreshed = initial.beginLoad("user-a", nextSessionGeneration = 3L)
        assertTrue(refreshed.loading)
        assertEquals(1, refreshed.catches.size)
        assertTrue(refreshed.resolved)
        assertTrue(refreshed.matches("user-a", 3L))
    }

    @Test
    fun beginLoadClearsSnapshotWhenOwnerChanges() {
        val initial = CatchArchiveState(
            catches = listOf(sampleCatch("1")),
            statistics = CatchStatistics(totalCatches = 1, speciesCount = 1),
            resolved = true,
            ownerKey = "user-a",
            sessionGeneration = 3L,
        )
        val switched = initial.beginLoad("guest:g1", nextSessionGeneration = 4L)
        assertTrue(switched.loading)
        assertTrue(switched.catches.isEmpty())
        assertFalse(switched.resolved)
        assertEquals("guest:g1", switched.ownerKey)
        assertEquals(4L, switched.sessionGeneration)
        assertFalse(switched.matches("user-a", 3L))
    }

    @Test
    fun beginLoadClearsSnapshotWhenSameOwnerReturnsWithNewGeneration() {
        val initial = CatchArchiveState(
            catches = listOf(sampleCatch("1")),
            statistics = CatchStatistics(totalCatches = 1, speciesCount = 1),
            resolved = true,
            ownerKey = "user-a",
            sessionGeneration = 3L,
        )
        val relogged = initial.beginLoad("user-a", nextSessionGeneration = 5L)
        assertTrue(relogged.catches.isEmpty())
        assertFalse(relogged.resolved)
        assertFalse(relogged.matches("user-a", 3L))
        assertTrue(relogged.matches("user-a", 5L))
    }
}
