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

    // ---- DB R1 FINAL: GLYPH independent receipt + event publication ----

    private fun glyphProof(
        atlas: String = "true",
        shader: String = "true",
        texture: String = "true",
        proof: String = "ATLAS_LUT_STROKE_GL_ERROR_CLEAN",
    ): Map<String, String> = mapOf(
        "glyphAtlasReady" to atlas,
        "shaderReady" to shader,
        "textureUploadReady" to texture,
        "presentationOrUploadProof" to proof,
    )

    @Test
    fun `glyph receipt requires its own upload proof on the gl thread of the active generation`() {
        ProductionGpuReadiness.resetForTests()
        ProductionGpuReadiness.onContextCreated(11L, "Mali-G78", glThread, 0L)

        // No upload yet: GLYPH must remain NO_CONTEXT even if an Orb frame was presented.
        assertTrue(frame(generation = 11L, frameSequence = 1L))
        assertEquals(
            ProductionGpuReadiness.GpuState.NO_CONTEXT,
            ProductionGpuReadiness.receipt(ProductionGpuReadiness.Engine.GLYPH).state,
        )

        // Wrong thread / stale generation / incomplete proof are all rejected.
        assertFalse(
            ProductionGpuReadiness.onGlyphGpuResourcesUploaded(
                11L, "Mali-G78", "glyph-prewarm-1", glyphProof(), threadId = 1L, atMs = 10L,
            ),
        )
        assertFalse(
            ProductionGpuReadiness.onGlyphGpuResourcesUploaded(
                10L, "Mali-G78", "glyph-prewarm-1", glyphProof(), threadId = glThread, atMs = 11L,
            ),
        )
        assertFalse(
            ProductionGpuReadiness.onGlyphGpuResourcesUploaded(
                11L, "Mali-G78", "glyph-prewarm-1",
                glyphProof(shader = "false"), threadId = glThread, atMs = 12L,
            ),
        )
        assertEquals(
            ProductionGpuReadiness.GpuState.REJECTED,
            ProductionGpuReadiness.receipt(ProductionGpuReadiness.Engine.GLYPH).state,
        )

        assertTrue(
            ProductionGpuReadiness.onGlyphGpuResourcesUploaded(
                11L, "Mali-G78", "glyph-prewarm-1", glyphProof(), threadId = glThread, atMs = 13L,
            ),
        )
        val glyph = ProductionGpuReadiness.receipt(ProductionGpuReadiness.Engine.GLYPH)
        assertEquals(ProductionGpuReadiness.GpuState.READY, glyph.state)
        assertEquals(11L, glyph.contextGeneration)
        assertEquals(glThread, glyph.glThreadId)
        assertEquals("GLYPH", glyph.proof["engine"])
        assertEquals("glyph-prewarm-1", glyph.resourceVersion)
        assertEquals("true", glyph.proof["glyphAtlasReady"])
        assertEquals("true", glyph.proof["shaderReady"])
        assertEquals("true", glyph.proof["textureUploadReady"])
        assertEquals("ATLAS_LUT_STROKE_GL_ERROR_CLEAN", glyph.proof["presentationOrUploadProof"])
    }

    @Test
    fun `context loss clears glyph ready and next generation must re-upload`() {
        ProductionGpuReadiness.resetForTests()
        ProductionGpuReadiness.onContextCreated(21L, "Mali-G78", glThread, 0L)
        assertTrue(
            ProductionGpuReadiness.onGlyphGpuResourcesUploaded(
                21L, "Mali-G78", "glyph-prewarm-a", glyphProof(), threadId = glThread, atMs = 1L,
            ),
        )
        ProductionGpuReadiness.onContextReleased("EGL_CONTEXT_LOST", 21L, glThread, 2L)
        val lost = ProductionGpuReadiness.receipt(ProductionGpuReadiness.Engine.GLYPH)
        assertEquals(ProductionGpuReadiness.GpuState.LOST, lost.state)
        assertEquals(ProductionGpuReadiness.EglEvent.CONTEXT_LOST, lost.lifecycleEvent)
        assertTrue(lost.proof.isEmpty())

        ProductionGpuReadiness.onContextCreated(22L, "Mali-G78", glThread, 3L)
        val recreated = ProductionGpuReadiness.receipt(ProductionGpuReadiness.Engine.GLYPH)
        assertEquals(ProductionGpuReadiness.GpuState.NO_CONTEXT, recreated.state)
        assertEquals(ProductionGpuReadiness.EglEvent.CONTEXT_RECREATED, recreated.lifecycleEvent)

        // Old generation upload cannot be replayed into the new context.
        assertFalse(
            ProductionGpuReadiness.onGlyphGpuResourcesUploaded(
                21L, "Mali-G78", "glyph-prewarm-a", glyphProof(), threadId = glThread, atMs = 4L,
            ),
        )
        assertTrue(
            ProductionGpuReadiness.onGlyphGpuResourcesUploaded(
                22L, "Mali-G78", "glyph-prewarm-b", glyphProof(), threadId = glThread, atMs = 5L,
            ),
        )
        assertEquals(
            ProductionGpuReadiness.GpuState.READY,
            ProductionGpuReadiness.receipt(ProductionGpuReadiness.Engine.GLYPH).state,
        )
    }

    @Test
    fun `state flow publishes every transition for event driven subscribers`() {
        val observed = mutableListOf<String>()
        ProductionGpuReadiness.resetForTests()
        ProductionGpuReadiness.onContextCreated(31L, "Mali-G78", glThread, 0L)
        observed += ProductionGpuReadiness.snapshots.value[ProductionGpuReadiness.Engine.ORB]!!
            .let { "${it.state}:${it.lifecycleEvent}:${it.contextGeneration}" }
        assertTrue(frame(generation = 31L, frameSequence = 1L))
        observed += ProductionGpuReadiness.snapshots.value[ProductionGpuReadiness.Engine.ORB]!!
            .let { "${it.state}:${it.lifecycleEvent}:${it.contextGeneration}" }
        assertTrue(
            ProductionGpuReadiness.onGlyphGpuResourcesUploaded(
                31L, "Mali-G78", "glyph-prewarm", glyphProof(), threadId = glThread, atMs = 6L,
            ),
        )
        observed += ProductionGpuReadiness.snapshots.value[ProductionGpuReadiness.Engine.GLYPH]!!
            .let { "${it.state}:${it.lifecycleEvent}:${it.contextGeneration}" }
        ProductionGpuReadiness.onContextReleased("EGL_CONTEXT_LOST", 31L, glThread, 7L)
        observed += ProductionGpuReadiness.snapshots.value[ProductionGpuReadiness.Engine.ORB]!!
            .let { "${it.state}:${it.lifecycleEvent}:${it.contextGeneration}" }

        assertEquals(
            listOf(
                "NO_CONTEXT:EGL_CONTEXT_CREATED:31",
                "READY:EGL_FIRST_VALID_FRAME:31",
                "READY:EGL_RESOURCES_UPLOADING:31",
                "LOST:EGL_CONTEXT_LOST:31",
            ),
            observed,
        )
    }
}
