package com.yujian.ai.ui.recognition

import com.yujian.ai.ai.RecognitionPhase
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Test

class RecognitionProcessingVisualTokensTest {
    @Test
    fun v31StatusCopyKeepsAllFourPipelineBeatsDistinct() {
        assertEquals(
            RecognitionStatusCopy("正在准备识别", "AI 已获取这张照片"),
            recognitionStatusCopy(RecognitionPhase.CAPTURED),
        )
        assertEquals(
            RecognitionStatusCopy("正在理解这张照片", "寻找这次鱼获的线索"),
            recognitionStatusCopy(RecognitionPhase.DETECTING),
        )
        assertEquals(
            RecognitionStatusCopy("已定位到鱼体", "正在分析这次鱼获"),
            recognitionStatusCopy(RecognitionPhase.OUTLINE),
        )
        assertEquals(
            RecognitionStatusCopy("正在认识这条鱼", "分析鱼体特征"),
            recognitionStatusCopy(RecognitionPhase.CLASSIFYING),
        )
        assertNotEquals(
            recognitionStatusCopy(RecognitionPhase.CAPTURED),
            recognitionStatusCopy(RecognitionPhase.DETECTING),
        )
    }

    // P0 V1.0 — frozen three-stage user progress, driven only by real business signals.
    @Test
    fun threeStageStateFollowsFrozenCopyAndStageOrder() {
        assertEquals(
            "图片识别中...",
            recognitionThreeStageState(false, RecognitionPhase.CAPTURED, false, false).label,
        )
        assertEquals(
            "图片识别中...",
            recognitionThreeStageState(false, RecognitionPhase.DETECTING, false, false).label,
        )
        assertEquals(
            "鱼体定位中...",
            recognitionThreeStageState(false, RecognitionPhase.DETECTING, true, false).label,
        )
        assertEquals(
            "鱼体定位中...",
            recognitionThreeStageState(false, RecognitionPhase.OUTLINE, true, false).label,
        )
        // Reaching OUTLINE without an explicit box snapshot must never regress to IMAGE.
        assertEquals(
            "鱼体定位中...",
            recognitionThreeStageState(false, RecognitionPhase.OUTLINE, false, false).label,
        )
        assertEquals(
            "鱼类确认中...",
            recognitionThreeStageState(false, RecognitionPhase.CLASSIFYING, true, false).label,
        )
        assertEquals(
            "鱼类确认中...",
            recognitionThreeStageState(false, RecognitionPhase.RESULT, true, false).label,
        )
        assertEquals(
            "鱼类确认中...",
            recognitionThreeStageState(false, RecognitionPhase.RESULT, true, true).label,
        )
        assertEquals(
            "识别未完成",
            recognitionThreeStageState(true, RecognitionPhase.OUTLINE, true, false).label,
        )
    }

    @Test
    fun threeStageCompletedCountsNeverRegressOrFabricate() {
        assertEquals(0, recognitionThreeStageState(false, RecognitionPhase.CAPTURED, false, false).naturalCompletedStages)
        assertEquals(0, recognitionThreeStageState(false, RecognitionPhase.DETECTING, false, false).naturalCompletedStages)
        assertEquals(1, recognitionThreeStageState(false, RecognitionPhase.DETECTING, true, false).naturalCompletedStages)
        assertEquals(1, recognitionThreeStageState(false, RecognitionPhase.OUTLINE, true, false).naturalCompletedStages)
        assertEquals(1, recognitionThreeStageState(false, RecognitionPhase.OUTLINE, false, false).naturalCompletedStages)
        assertEquals(2, recognitionThreeStageState(false, RecognitionPhase.CLASSIFYING, true, false).naturalCompletedStages)
        assertEquals(2, recognitionThreeStageState(false, RecognitionPhase.RESULT, true, false).naturalCompletedStages)
        assertEquals(3, recognitionThreeStageState(false, RecognitionPhase.RESULT, true, true).naturalCompletedStages)
        val failed = recognitionThreeStageState(true, RecognitionPhase.CLASSIFYING, true, false)
        assertEquals(0, failed.naturalCompletedStages)
        org.junit.Assert.assertTrue(failed.failed)
        assertEquals(listOf("图片识别", "鱼体定位", "鱼类确认"), RecognitionUserProgressCopy.STAGE_LABELS)
    }

    @Test
    fun threeStageProgressNeverRegressesThroughRealPipeline() {
        val pipeline = listOf(
            recognitionThreeStageState(false, RecognitionPhase.CAPTURED, false, false),
            recognitionThreeStageState(false, RecognitionPhase.DETECTING, false, false),
            recognitionThreeStageState(false, RecognitionPhase.DETECTING, true, false),
            recognitionThreeStageState(false, RecognitionPhase.OUTLINE, true, false),
            recognitionThreeStageState(false, RecognitionPhase.CLASSIFYING, true, false),
            recognitionThreeStageState(false, RecognitionPhase.RESULT, true, false),
            recognitionThreeStageState(false, RecognitionPhase.RESULT, true, true),
        )
        for (i in 1 until pipeline.size) {
            org.junit.Assert.assertTrue("stage count regressed at $i",
                pipeline[i].naturalCompletedStages >= pipeline[i - 1].naturalCompletedStages)
        }
        assertEquals(listOf("图片识别中...", "图片识别中...", "鱼体定位中...", "鱼体定位中...",
            "鱼类确认中...", "鱼类确认中...", "鱼类确认中..."), pipeline.map { it.label })
    }

    // Single visible status line — the three small stages are no longer rendered to users.
    @Test
    fun userVisibleStatusIsSingleRecognizingLabelWithHonestFailure() {
        assertEquals("鱼类识别中...", RecognitionUserProgressCopy.RECOGNIZING)
        assertEquals("识别未完成", RecognitionUserProgressCopy.FAILURE)
        // Fixed while recognizing, regardless of the real pipeline stage.
        assertEquals("鱼类识别中...", recognitionUserProgressLabel(false))
        assertEquals("识别未完成", recognitionUserProgressLabel(true))
        // Every non-failed real phase maps to the same single user-facing line.
        listOf(
            recognitionThreeStageState(false, RecognitionPhase.CAPTURED, false, false),
            recognitionThreeStageState(false, RecognitionPhase.DETECTING, true, false),
            recognitionThreeStageState(false, RecognitionPhase.OUTLINE, true, false),
            recognitionThreeStageState(false, RecognitionPhase.CLASSIFYING, true, false),
            recognitionThreeStageState(false, RecognitionPhase.RESULT, true, true),
        ).forEach { state ->
            assertEquals("鱼类识别中...", recognitionUserProgressLabel(state.failed))
        }
    }

    @Test
    fun energyRingUsesSharedClockAndBecomesSteadyForReduceMotion() {
        assertEquals(-90f, recognitionEnergyRingStartAngle(0L, false), .001f)
        assertEquals(0f, recognitionEnergyRingStartAngle(400L, false), .001f)
        assertEquals(180f, recognitionEnergyRingStartAngle(1_200L, false), .001f)
        assertEquals(-90f, recognitionEnergyRingStartAngle(1_600L, false), .001f)
        assertEquals(-90f, recognitionEnergyRingStartAngle(1_200L, true), .001f)
    }
}
