package com.example.waterworld.host

import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.util.concurrent.Callable
import java.util.concurrent.atomic.AtomicInteger

/**
 * Public CPU completion receipts used by the app startup registry. These are JVM-only
 * because the test schedulers replace Android asset loading; GPU readiness is not
 * represented by this API.
 */
class CpuStageStatusTest {

    @After
    fun reset() = WaterWorldProductionPreloader.resetForTest()

    @Test
    fun readyStatusesExposedAfterSuccessfulCpuLoad() {
        val orbCalls = AtomicInteger()
        val glyphCalls = AtomicInteger()
        WaterWorldProductionPreloader.installSchedulersForTest(
            orb = Callable {
                orbCalls.incrementAndGet()
                uninitialized(com.example.waterworld.WaterWorldAssetStaging.StagedScene::class.java)
            },
            glyph = Callable {
                glyphCalls.incrementAndGet()
                uninitialized(WaterWorldGlyphCpuAssets::class.java)
            },
        )

        WaterWorldProductionPreloader.startPreloadUnchecked(null)
        WaterWorldProductionPreloader.awaitOrbSceneForTest()
        WaterWorldProductionPreloader.awaitGlyphForTest()

        val statuses = WaterWorldProductionPreloader.cpuStageStatuses()
        val orb = statuses.getValue(WaterWorldProductionPreloader.ORB_CPU_STAGE)
        val water = statuses.getValue(WaterWorldProductionPreloader.WATERLIGHT_CPU_STAGE)
        val glyph = statuses.getValue(WaterWorldProductionPreloader.GLYPH_CPU_STAGE)

        assertTrue(orb.ready)
        assertFalse(orb.failed)
        assertNull(orb.sharedCpuOwner)

        // WaterLight fixed CPU resources are parsed by the same scene staging load.
        assertTrue(water.ready)
        assertEquals(WaterWorldProductionPreloader.ORB_CPU_STAGE, water.sharedCpuOwner)

        assertTrue(glyph.ready)
        assertNull(glyph.sharedCpuOwner)
        assertEquals(1, orbCalls.get())
        assertEquals(1, glyphCalls.get())
    }

    @Test
    fun terminalFailureExposedAndNotReady() {
        WaterWorldProductionPreloader.installSchedulersForTest(
            orb = Callable { throw IllegalStateException("FAKE_ORB_CPU_FAILURE") },
            glyph = Callable {
                uninitialized(WaterWorldGlyphCpuAssets::class.java)
            },
        )

        WaterWorldProductionPreloader.startPreloadUnchecked(null)
        runCatching { WaterWorldProductionPreloader.awaitOrbSceneForTest() }

        val orb = WaterWorldProductionPreloader
            .cpuStageStatuses()
            .getValue(WaterWorldProductionPreloader.ORB_CPU_STAGE)

        assertFalse(orb.ready)
        assertTrue(orb.failed)
        assertTrue(orb.failure?.contains("FAKE_ORB_CPU_FAILURE") == true)
    }

    @Suppress("UNCHECKED_CAST")
    private fun <T> uninitialized(clazz: Class<T>): T {
        val field = sun.misc.Unsafe::class.java.getDeclaredField("theUnsafe").apply { isAccessible = true }
        val unsafe = field.get(null) as sun.misc.Unsafe
        return unsafe.allocateInstance(clazz) as T
    }
}
