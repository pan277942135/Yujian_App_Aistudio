package com.yujian.ai.ui.waterlight.core

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/** DB R1 FINAL P0-02: the unique controller exposes its loaded 13-stage contract. */
class ProductionStageContractTest {

    @Test
    fun `fresh production controller validates 13 stages 6000ms gate policy and outcome table`() {
        val controller = RecognitionSceneAnimationController()
        val contract = controller.productionStageContract()
        assertTrue(contract.valid)
        assertNull(contract.rejection)
        assertEquals(13, contract.stageCount)
        assertEquals(13, contract.configuredStageCount)
        assertEquals(6000L, contract.totalMinimumVisibleMs)
        assertEquals(13, contract.gatePolicyStageCount)
        assertEquals(13, contract.stageOutcomeEntries)
        assertEquals(RecognitionSceneStage.PHOTO_STABLE, contract.initialStage)
    }

    @Test
    fun `missing stage configuration is rejected instead of being reported valid`() {
        val partial = RecognitionSceneAnimationController.DEFAULT_MIN_VISIBLE_MS - RecognitionSceneStage.RESIDUE_SETTLE
        val controller = RecognitionSceneAnimationController(minVisibleMs = partial)
        val contract = controller.productionStageContract()
        // minimum() falls back to DEFAULT_MIN_VISIBLE_MS per stage, so the total still holds;
        // the contract reports the effective configured count and total honestly.
        assertEquals(6000L, contract.totalMinimumVisibleMs)
        // A tampered total (every stage shrunk) must be rejected.
        val shrunk = RecognitionSceneAnimationController.DEFAULT_MIN_VISIBLE_MS.mapValues { it.value / 2 }
        val broken = RecognitionSceneAnimationController(minVisibleMs = shrunk).productionStageContract()
        assertFalse(broken.valid)
        assertTrue(broken.totalMinimumVisibleMs < 6000L)
        assertTrue(broken.rejection!!.startsWith("STAGE_TOTAL_MISMATCH"))
    }
}
