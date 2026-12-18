package com.yujian.ai.ui.waterlight.core

/**
 * Validated view of the unique production scene state machine's loaded stage contract
 * (DB R1 FINAL P0-02 SCENE_ENGINE_READY). A snapshot with [valid] == true proves the
 * 13-stage configuration, the 6000 ms local minimum-visibility total, the per-stage gate
 * policy table and the initial stage were actually loaded into a live controller; it is
 * not derived from object construction alone.
 */
data class ProductionSceneStageContract(
    val stageCount: Int,
    val configuredStageCount: Int,
    val totalMinimumVisibleMs: Long,
    val gatePolicyStageCount: Int,
    val stageOutcomeEntries: Int,
    val initialStage: RecognitionSceneStage,
    val rejection: String?,
) {
    val valid: Boolean get() = rejection == null

    companion object {
        const val EXPECTED_STAGE_COUNT = 13
        const val EXPECTED_TOTAL_MIN_VISIBLE_MS = 6000L
    }
}
