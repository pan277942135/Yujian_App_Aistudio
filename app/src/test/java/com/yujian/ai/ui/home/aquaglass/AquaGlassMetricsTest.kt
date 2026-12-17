package com.yujian.ai.ui.home.aquaglass

import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/** R2-09F: metrics must come from real recorded values — never filled with expected numbers. */
class AquaGlassMetricsTest {
    @Test fun emptyMetricsReportNotMeasuredInsteadOfFabricatedNumbers() {
        AquaGlassMetrics.resetForTest()
        val json = JSONObject(AquaGlassMetrics.snapshot())
        assertEquals("NOT_MEASURED", json.getString("firstFrameMs"))
        assertEquals("NOT_MEASURED", json.getString("mapsDecodeMs"))
        assertEquals("NOT_MEASURED", json.getString("cacheHitRate"))
        assertEquals("NOT_MEASURED", json.getString("p95FrameMs"))
        assertEquals("NOT_MEASURED", json.getString("bitmapBytesPeak"))
        assertEquals(0, json.getInt("frameSampleCount"))
        assertEquals(0, json.getInt("gpuResourcesReleased"))
    }

    @Test fun recordedValuesAreReflectedVerbatim() {
        AquaGlassMetrics.resetForTest()
        AquaGlassMetrics.recordFirstFrame(412L)
        AquaGlassMetrics.recordMapsDecode(188L)
        AquaGlassMetrics.recordCardLayerCacheHit()
        AquaGlassMetrics.recordCardLayerCacheHit()
        AquaGlassMetrics.recordCardLayerCacheMiss()
        AquaGlassMetrics.recordBitmapBytes(12_345_678L)
        AquaGlassMetrics.recordGpuResourceRelease()
        // frame intervals from a real motion clock: 16.6, 16.7, 33.4 ms
        AquaGlassMetrics.recordFrameInterval(0L, 16_600_000L)
        AquaGlassMetrics.recordFrameInterval(16_600_000L, 33_300_000L)
        AquaGlassMetrics.recordFrameInterval(33_300_000L, 66_700_000L)
        val json = JSONObject(AquaGlassMetrics.snapshot())
        assertEquals(412, json.getInt("firstFrameMs"))
        assertEquals(188, json.getInt("mapsDecodeMs"))
        assertEquals("0.6667", json.getString("cacheHitRate"))
        assertEquals(2, json.getInt("cacheHits"))
        assertEquals(1, json.getInt("cacheMisses"))
        assertEquals(12_345_678L, json.getLong("bitmapBytesPeak"))
        assertEquals(1, json.getInt("gpuResourcesReleased"))
        assertEquals(3, json.getInt("frameSampleCount"))
        // P95 index = (3-1)*0.95 = 1.9 -> floor 1 -> sorted[1] = 16.7 (real data, not a constant)
        assertEquals("16.7", json.getString("p95FrameMs"))
    }

    @Test fun firstFrameAndDecodeKeepTheFirstMeasuredValueOnly() {
        AquaGlassMetrics.resetForTest()
        AquaGlassMetrics.recordFirstFrame(100L)
        AquaGlassMetrics.recordFirstFrame(999L)
        AquaGlassMetrics.recordMapsDecode(50L)
        AquaGlassMetrics.recordMapsDecode(70L)
        val json = JSONObject(AquaGlassMetrics.snapshot())
        assertEquals(100, json.getInt("firstFrameMs"))
        assertEquals(70, json.getInt("mapsDecodeMs"))
    }

    @Test fun frameIntervalsWithNonIncreasingClockAreIgnored() {
        AquaGlassMetrics.resetForTest()
        AquaGlassMetrics.recordFrameInterval(100L, 100L)
        AquaGlassMetrics.recordFrameInterval(200L, 100L)
        AquaGlassMetrics.recordFrameInterval(-1L, 50L)
        assertEquals(0, JSONObject(AquaGlassMetrics.snapshot()).getInt("frameSampleCount"))
        assertTrue(AquaGlassMetrics.p95FrameMs() == AquaGlassMetrics.NOT_MEASURED)
    }

    @Test fun productionSourcesRecordTheMetricsTheyClaim() {
        val assets = java.io.File("src/main/java/com/yujian/ai/ui/home/aquaglass/AquaGlassAssets.kt").readText()
        val hero = java.io.File("src/main/java/com/yujian/ai/ui/home/aquaglass/AquaGlassHeroCard.kt").readText()
        assertTrue("store must record maps decode duration", assets.contains("AquaGlassMetrics.recordMapsDecode("))
        assertTrue("store must record decoded bitmap bytes", assets.contains("AquaGlassMetrics.recordBitmapBytes("))
        assertTrue("low-memory release must be counted", assets.contains("AquaGlassMetrics.recordGpuResourceRelease()"))
        assertTrue("hero must log a completed C0 snapshot", hero.contains("material_c0_ready"))
        assertTrue("hero must log a pending C0 snapshot", hero.contains("material_c0_wait"))
        assertFalse("removed C1 cache must not claim a hit", hero.contains("AquaGlassMetrics.recordCardLayerCacheHit()"))
    }
}
