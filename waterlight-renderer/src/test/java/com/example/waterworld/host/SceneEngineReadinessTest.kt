package com.example.waterworld.host

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test

/** DB R1 FINAL P0-02: SCENE_ENGINE_READY needs a validated controller AND a renderer binding. */
class SceneEngineReadinessTest {

    @Before
    fun setUp() {
        SceneEngineReadiness.resetForTests()
    }

    private fun validateController(): Boolean = SceneEngineReadiness.onSceneControllerValidated(
        stageCount = 13,
        totalMinimumVisibleMs = 6000L,
        gatePolicyStageCount = 13,
        stageOutcomeEntries = 13,
        controllerClass = "com.yujian.ai.ui.waterlight.core.RecognitionSceneAnimationController",
        atMs = 1L,
    )

    private fun bindRenderer(
        sceneGeneration: Long = 7L,
        contextGeneration: Long = 3L,
        passes: Int = 11,
        fish: Int = 4,
        residents: Int = 5,
        bindings: Int = 46,
        glyphVersion: String? = "glyph-v1",
    ): Boolean = SceneEngineReadiness.onRendererSceneBound(
        sceneGeneration = sceneGeneration,
        glContextGeneration = contextGeneration,
        renderPassCount = passes,
        fishObjectCount = fish,
        residentGroupCount = residents,
        sceneBindingCount = bindings,
        glyphResourceVersion = glyphVersion,
        threadId = 99L,
        atMs = 2L,
    )

    @Test
    fun `controller validation alone is not ready and invalid contract is rejected`() {
        assertFalse(SceneEngineReadiness.snapshot().ready)
        // Renderer binding before controller validation is rejected.
        assertFalse(bindRenderer())
        assertEquals("SCENE_CONTROLLER_NOT_VALIDATED", SceneEngineReadiness.snapshot().lastRejection)

        assertFalse(
            SceneEngineReadiness.onSceneControllerValidated(
                stageCount = 12, totalMinimumVisibleMs = 6000L, gatePolicyStageCount = 13,
                stageOutcomeEntries = 13, controllerClass = "c", atMs = 1L,
            ),
        )
        assertFalse(
            SceneEngineReadiness.onSceneControllerValidated(
                stageCount = 13, totalMinimumVisibleMs = 5999L, gatePolicyStageCount = 13,
                stageOutcomeEntries = 13, controllerClass = "c", atMs = 1L,
            ),
        )
        assertFalse(SceneEngineReadiness.snapshot().ready)

        assertTrue(validateController())
        assertTrue(SceneEngineReadiness.snapshot().controllerValidated)
        // Controller validated but the renderer has not bound the scene yet: still not READY.
        assertFalse(SceneEngineReadiness.snapshot().ready)
        assertEquals(SceneEngineReadiness.Event.CONTROLLER_VALIDATED, SceneEngineReadiness.snapshot().lastEvent)
    }

    @Test
    fun `validated controller plus renderer binding for 11 passes 4 fish 5 residents is ready`() {
        assertTrue(validateController())
        assertFalse(bindRenderer(passes = 10))
        assertFalse(bindRenderer(fish = 3))
        assertFalse(bindRenderer(residents = 4))
        assertFalse(bindRenderer(bindings = 0))
        assertFalse(bindRenderer(sceneGeneration = 0L))
        assertFalse(SceneEngineReadiness.snapshot().ready)

        assertTrue(bindRenderer())
        val snapshot = SceneEngineReadiness.snapshot()
        assertTrue(snapshot.ready)
        assertEquals(3L, snapshot.glContextGeneration)
        assertEquals(7L, snapshot.sceneGeneration)
        assertEquals(46, snapshot.sceneBindingCount)
        assertEquals(99L, snapshot.glThreadId)
        assertEquals(SceneEngineReadiness.Event.RENDERER_SCENE_BOUND, snapshot.lastEvent)
    }

    @Test
    fun `egl context loss invalidates ready and next generation must rebind`() {
        assertTrue(validateController())
        assertTrue(bindRenderer(contextGeneration = 3L))
        assertTrue(SceneEngineReadiness.snapshot().ready)

        // A loss report for another generation must not touch the bound generation.
        SceneEngineReadiness.onGpuContextLost(2L, "EGL_CONTEXT_LOST")
        assertTrue(SceneEngineReadiness.snapshot().ready)

        SceneEngineReadiness.onGpuContextLost(3L, "EGL_CONTEXT_LOST")
        assertFalse(SceneEngineReadiness.snapshot().ready)
        assertEquals(SceneEngineReadiness.Event.INVALIDATED_BY_EGL_LOSS, SceneEngineReadiness.snapshot().lastEvent)
        // Controller validation survived (CPU state); renderer binding did not.
        assertTrue(SceneEngineReadiness.snapshot().controllerValidated)

        // A stale generation bind is rejected; the new generation binds and becomes ready.
        assertFalse(bindRenderer(contextGeneration = 2L))
        assertTrue(bindRenderer(contextGeneration = 4L))
        assertTrue(SceneEngineReadiness.snapshot().ready)
        assertEquals(4L, SceneEngineReadiness.snapshot().glContextGeneration)
    }
}
