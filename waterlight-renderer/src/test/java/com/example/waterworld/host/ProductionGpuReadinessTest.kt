package com.example.waterworld.host

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class ProductionGpuReadinessTest {

    private val glThread = 777L

    private fun frame(
        generation: Long = 1L,
        threadId: Long = glThread,
        frameSequence: Long = 1L,
        passes: Int = 11,
        fish: Int = 4,
        residents: Int = 5,
    ): Boolean = ProductionGpuReadiness.onCompositeFramePresented(
        contextGeneration = generation,
        glRenderer = "SwiftShader",
        frameSequence = frameSequence,
        renderPassCount = passes,
        fishObjectCount = fish,
        residentGroupCount = residents,
        threadId = threadId,
        atMs = 1_000L,
    )

    @Test
    fun `valid swapped frame marks orb and waterlight ready with proof`() {
        ProductionGpuReadiness.onContextCreated(1L, "SwiftShader", glThread, 0L)

        assertTrue(frame())

        listOf(
            ProductionGpuReadiness.Engine.ORB,
            ProductionGpuReadiness.Engine.WATERLIGHT,
        ).forEach { engine ->
            val receipt = ProductionGpuReadiness.receipt(engine)
            assertEquals(ProductionGpuReadiness.GpuState.READY, receipt.state)
            assertEquals(1L, receipt.contextGeneration)
            assertEquals(1L, receipt.frameSequence)
            assertEquals("11", receipt.proof["renderPassCount"])
            assertEquals("true", receipt.proof["framePresented"])
        }
        // A composite Orb frame must not claim glyph GPU upload.
        assertEquals(
            ProductionGpuReadiness.GpuState.NO_CONTEXT,
            ProductionGpuReadiness.receipt(ProductionGpuReadiness.Engine.GLYPH).state,
        )
    }

    @Test
    fun `report from non-gl thread is rejected and never ready`() {
        ProductionGpuReadiness.onContextCreated(2L, "SwiftShader", glThread, 0L)

        assertFalse(frame(generation = 2L, threadId = 1L))

        assertEquals(
            ProductionGpuReadiness.GpuState.NO_CONTEXT,
            ProductionGpuReadiness.receipt(ProductionGpuReadiness.Engine.ORB).state,
        )
        assertTrue(
            ProductionGpuReadiness.protocolViolations().any { it.contains("WRONG_THREAD") },
        )

        // The real GL thread can still complete the same generation afterwards.
        assertTrue(frame(generation = 2L))
        assertEquals(
            ProductionGpuReadiness.GpuState.READY,
            ProductionGpuReadiness.receipt(ProductionGpuReadiness.Engine.ORB).state,
        )
    }

    @Test
    fun `stale generation and incomplete render graph are rejected`() {
        ProductionGpuReadiness.onContextCreated(3L, "SwiftShader", glThread, 0L)

        assertFalse(frame(generation = 2L))
        assertNotEquals(
            ProductionGpuReadiness.GpuState.READY,
            ProductionGpuReadiness.receipt(ProductionGpuReadiness.Engine.ORB).state,
        )

        assertFalse(frame(generation = 3L, passes = 10))
        assertEquals(
            ProductionGpuReadiness.GpuState.REJECTED,
            ProductionGpuReadiness.receipt(ProductionGpuReadiness.Engine.WATERLIGHT).state,
        )
    }

    @Test
    fun `context release marks ready gates lost and new generation must reprove`() {
        ProductionGpuReadiness.onContextCreated(4L, "SwiftShader", glThread, 0L)
        assertTrue(frame(generation = 4L, frameSequence = 9L))

        ProductionGpuReadiness.onContextReleased("EGL_CONTEXT_LOST", 4L, glThread, 2_000L)

        assertEquals(
            ProductionGpuReadiness.GpuState.LOST,
            ProductionGpuReadiness.receipt(ProductionGpuReadiness.Engine.ORB).state,
        )
        assertEquals(
            "EGL_CONTEXT_LOST",
            ProductionGpuReadiness.receipt(ProductionGpuReadiness.Engine.ORB).reason,
        )

        // A late release for an old generation must not reset the new context.
        ProductionGpuReadiness.onContextCreated(5L, "Mali-G78", glThread, 3_000L)
        ProductionGpuReadiness.onContextReleased("old", 4L, glThread, 3_500L)
        assertEquals(
            ProductionGpuReadiness.GpuState.NO_CONTEXT,
            ProductionGpuReadiness.receipt(ProductionGpuReadiness.Engine.ORB).state,
        )
        assertEquals(5L, ProductionGpuReadiness.receipt(ProductionGpuReadiness.Engine.ORB).contextGeneration)

        // New context cannot inherit old READY; it must present a new frame.
        assertFalse(ProductionGpuReadiness.receipt(ProductionGpuReadiness.Engine.ORB).state ==
            ProductionGpuReadiness.GpuState.READY)
        assertTrue(frame(generation = 5L, frameSequence = 1L))
        assertEquals(
            ProductionGpuReadiness.GpuState.READY,
            ProductionGpuReadiness.receipt(ProductionGpuReadiness.Engine.WATERLIGHT).state,
        )
    }
}
