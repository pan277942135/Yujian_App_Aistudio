package com.yujian.ai.ui.waterlight.core

import com.yujian.ai.ui.recognition.reveal.RecognitionRevealDecisionState

/** Shared Gate requirements for Stage authorization and App admission. */
object RecognitionSceneGateRequirements {
    fun forStage(
        stage: RecognitionSceneStage,
        revealDecision: RecognitionRevealDecisionState,
        nativeNameFallbackRequired: Boolean = false,
    ): Set<RecognitionGateId>? = when (stage) {
        RecognitionSceneStage.PHOTO_STABLE -> setOf(
            RecognitionGateId.PHOTO_FIRST_FRAME,
            RecognitionGateId.PROCESSING_GEOMETRY,
        )
        RecognitionSceneStage.ORB_WAKE -> setOf(
            RecognitionGateId.PROCESSING_GEOMETRY,
            RecognitionGateId.ORB_ANCHOR,
        )
        RecognitionSceneStage.ORB_RELEASE -> setOf(RecognitionGateId.RELEASE_RENDER)
        RecognitionSceneStage.PERIMETER_ARRIVAL -> setOf(RecognitionGateId.PERIMETER_ARRIVAL_RENDER)
        RecognitionSceneStage.PATH_TO_FISH -> when (revealDecision) {
            RecognitionRevealDecisionState.FISH_FOCUS_READY -> setOf(
                RecognitionGateId.REVEAL_DECISION,
                RecognitionGateId.MASK_CONTOUR_PSTAR,
                RecognitionGateId.PATH_BOUND,
            )
            RecognitionRevealDecisionState.ORB_ONLY_READY -> setOf(
                RecognitionGateId.REVEAL_DECISION,
                RecognitionGateId.ORB_ONLY_RETURN_PATH,
            )
            else -> null
        }
        RecognitionSceneStage.CONTOUR_A,
        RecognitionSceneStage.CONTOUR_B,
        RecognitionSceneStage.CONTOUR_C -> setOf(
            RecognitionGateId.MASK_CONTOUR_PSTAR,
            RecognitionGateId.PATH_BOUND,
            contourGateFor(stage),
        )
        RecognitionSceneStage.FISH_GOLD_PEAK -> setOf(
            RecognitionGateId.PATH_BOUND,
            RecognitionGateId.FISH_GOLD_RENDER,
        )
        RecognitionSceneStage.ORB_RETURN -> when (revealDecision) {
            RecognitionRevealDecisionState.FISH_FOCUS_READY -> setOf(
                RecognitionGateId.PATH_BOUND,
                RecognitionGateId.RETURN_RENDER,
            )
            RecognitionRevealDecisionState.ORB_ONLY_READY -> setOf(
                RecognitionGateId.ORB_ONLY_RETURN_PATH,
                RecognitionGateId.RETURN_RENDER,
            )
            else -> null
        }
        // Stage 10 advances on the controller's local render receipt; Result host and Glyph are asynchronous.
        RecognitionSceneStage.ORB_TO_NAME -> emptySet()
        RecognitionSceneStage.SPECIES_NAME_REVEAL -> if (nativeNameFallbackRequired) setOf(
            RecognitionGateId.GLYPH_REVEAL_NAME_STABLE,
            RecognitionGateId.NATIVE_NAME_PRESENTATION,
        ) else setOf(RecognitionGateId.GLYPH_REVEAL_NAME_STABLE)
        RecognitionSceneStage.RESIDUE_SETTLE -> setOf(RecognitionGateId.RESIDUE_SETTLE_RENDER)
    }

    fun contourGateFor(stage: RecognitionSceneStage): RecognitionGateId = when (stage) {
        RecognitionSceneStage.CONTOUR_A -> RecognitionGateId.CONTOUR_A_RENDER
        RecognitionSceneStage.CONTOUR_B -> RecognitionGateId.CONTOUR_B_RENDER
        RecognitionSceneStage.CONTOUR_C -> RecognitionGateId.CONTOUR_C_RENDER
        else -> error("CONTOUR_GATE_STAGE_INVALID:${stage.name}")
    }

    fun failureAffectsStage(
        failedGate: RecognitionGateId?,
        stage: RecognitionSceneStage,
        revealDecision: RecognitionRevealDecisionState,
    ): Boolean {
        if (failedGate == null) return true
        if (RecognitionGateDeadlinePolicyV1.spec(failedGate).category != RecognitionGateCategory.BLOCKING) return false
        val required = forStage(stage, revealDecision) ?: return false
        if (failedGate in required) return true
        fun dependsOn(candidate: RecognitionGateId, target: RecognitionGateId, seen: MutableSet<RecognitionGateId>): Boolean {
            if (!seen.add(candidate)) return false
            val spec = RecognitionGateDeadlinePolicyV1.spec(candidate)
            val parents = spec.dependsOn + spec.anyOfDependencies.flatten()
            return target in parents || parents.any { dependsOn(it, target, seen) }
        }
        return required.any { dependsOn(it, failedGate, mutableSetOf()) }
    }
}
