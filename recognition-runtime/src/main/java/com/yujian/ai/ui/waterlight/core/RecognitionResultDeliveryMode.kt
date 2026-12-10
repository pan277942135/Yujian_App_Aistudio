package com.yujian.ai.ui.waterlight.core

/**
 * Versioned product mode for the Result handoff.
 *
 * LEGACY_GLYPH_REVEAL keeps the full original chain: ORB_RETURN -> ORB_TO_NAME (orb disassembly,
 * Chinese particle glyph formation) -> SPECIES_NAME_REVEAL -> RESIDUE_SETTLE. It remains the default
 * so the historical 13-stage contract and AI-Orb-Demo integration are never deleted.
 *
 * DIRECT_RESULT_MODE_V1 pauses ONLY the orb-disassembly / particle-glyph reveal transition. Every
 * underwater visual stage (PHOTO_STABLE .. FISH_GOLD_PEAK plus ORB_RETURN residue) is preserved;
 * the scene intentionally holds at ORB_RETURN, which is the same stage the production handoff and
 * [RecognitionSceneAnimationController.resultVisualReady] already key off, and the Result page shows
 * the real classifier species name directly as ordinary Compose text.
 */
enum class RecognitionResultDeliveryMode {
    LEGACY_GLYPH_REVEAL,
    DIRECT_RESULT_MODE_V1,
}

object RecognitionResultDeliveryContract {
    /** Logical delivery point for DIRECT mode. Not a new enum stage: the 13-stage contract is frozen. */
    const val DIRECT_RESULT_HANDOFF = "DIRECT_RESULT_HANDOFF"

    /** Explicit status for legacy-only stages that DIRECT mode intentionally does not execute. */
    const val SKIPPED_BY_DIRECT_RESULT_MODE = "SKIPPED_BY_DIRECT_RESULT_MODE"

    /** Stages owned exclusively by the orb-disassembly / particle-glyph reveal transition. */
    private val GLYPH_REVEAL_ONLY_STAGES = setOf(
        RecognitionSceneStage.ORB_TO_NAME,
        RecognitionSceneStage.SPECIES_NAME_REVEAL,
    )

    fun isSkippedByDirectResultMode(
        mode: RecognitionResultDeliveryMode,
        stage: RecognitionSceneStage,
    ): Boolean = mode == RecognitionResultDeliveryMode.DIRECT_RESULT_MODE_V1 &&
        stage in GLYPH_REVEAL_ONLY_STAGES
}
