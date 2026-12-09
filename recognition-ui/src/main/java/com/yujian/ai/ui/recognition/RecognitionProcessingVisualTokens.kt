package com.yujian.ai.ui.recognition

import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.yujian.ai.ai.RecognitionPhase

internal object RecognitionProcessingVisualTokens {
    val statusSurface = Color(0xD91A2C35)
    val statusSecondary = Color(0xFFBFD0D7)
    val statusGold = Color(0xFFFFE7AE)
    val statusGoldCore = Color(0xFFF6D99B)
    val statusBlueCore = Color(0xFFBFEAF2)
    val statusBlueHot = Color(0xFFD8F5FA)
    val statusShape = RoundedCornerShape(30.dp)
    val statusHeight = 88.dp
    val statusHorizontalPadding = 20.dp
    val statusIndicatorSize = 54.dp
    val statusIndicatorStroke = 4.dp
    const val energyRingCycleMs = 1_600L
    const val energyRingSweepDegrees = 112f

    // P0 V1.0 — three-stage progress visual parameters (single source of truth).
    val stagePrimaryText = Color(0xFF123F48)
    val stageFailureText = Color(0xFFB3261E)
    val stageActive = Color(0xFF2E8B83)
    val stageDone = Color(0xFF7FB5AE)
    val stagePending = Color(0xFFC6D2D4)
    val stageActiveLabel = Color(0xFF1F6E68)
    val stageDoneLabel = Color(0xFF5C8A86)
    val stagePendingLabel = Color(0xFF93A3A6)
    val stageBarHeight = 3.dp
    val stageBarWidth = 34.dp
    const val stageBreathCycleMs = 1_400
}

internal fun recognitionEnergyRingStartAngle(clockMs: Long, reduceMotion: Boolean): Float {
    if (reduceMotion) return -90f
    val cyclePosition = ((clockMs % RecognitionProcessingVisualTokens.energyRingCycleMs) +
        RecognitionProcessingVisualTokens.energyRingCycleMs) %
        RecognitionProcessingVisualTokens.energyRingCycleMs
    return -90f + cyclePosition / RecognitionProcessingVisualTokens.energyRingCycleMs.toFloat() * 360f
}

// Legacy status copy kept for the (unused) RecognitionStatusOverlay component.
internal data class RecognitionStatusCopy(
    val title: String,
    val subtitle: String,
)

internal fun recognitionStatusCopy(visualPhase: RecognitionPhase): RecognitionStatusCopy = when (visualPhase) {
    RecognitionPhase.CAPTURED -> RecognitionStatusCopy("正在准备识别", "AI 已获取这张照片")
    RecognitionPhase.DETECTING -> RecognitionStatusCopy("正在理解这张照片", "寻找这次鱼获的线索")
    RecognitionPhase.OUTLINE -> RecognitionStatusCopy("已定位到鱼体", "正在分析这次鱼获")
    RecognitionPhase.CLASSIFYING -> RecognitionStatusCopy("正在认识这条鱼", "分析鱼体特征")
    RecognitionPhase.RESULT -> RecognitionStatusCopy("", "")
    RecognitionPhase.FAILURE -> RecognitionStatusCopy("识别没有完成", "请重新拍摄或选择照片")
}

// ---------------------------------------------------------------------------
// P0-3｜Frozen three-stage user progress — driven ONLY by real business state.
// ---------------------------------------------------------------------------

internal object RecognitionUserProgressCopy {
    const val IMAGE = "图片识别中..."
    const val BODY = "鱼体定位中..."
    const val SPECIES = "鱼类确认中..."
    const val FAILURE = "识别未完成"
    val STAGE_LABELS = listOf("图片识别", "鱼体定位", "鱼类确认")
}

/**
 * Pure state mapping from the real production pipeline into the three frozen user-facing stages.
 *
 * - CAPTURED / DETECTING without a valid detector target -> 图片识别中...
 * - Detector target located, outline/contour processing (OUTLINE or DETECTING + valid box) -> 鱼体定位中...
 * - Real classification (CLASSIFYING) or result ready waiting handoff -> 鱼类确认中...
 * - Real failure -> 识别未完成
 *
 * Visual animation stages are deliberately NOT an input: a Stage must never change the user text.
 */
internal data class RecognitionThreeStageState(
    val label: String,
    /** Number of stages genuinely completed by real business signals, 0..3. */
    val naturalCompletedStages: Int,
    val failed: Boolean,
)

internal fun recognitionThreeStageState(
    failed: Boolean,
    realPhase: RecognitionPhase,
    hasDetectorTarget: Boolean,
    finishedReady: Boolean,
): RecognitionThreeStageState = when {
    failed -> RecognitionThreeStageState(RecognitionUserProgressCopy.FAILURE, 0, true)
    finishedReady -> RecognitionThreeStageState(RecognitionUserProgressCopy.SPECIES, 3, false)
    realPhase == RecognitionPhase.CLASSIFYING || realPhase == RecognitionPhase.RESULT ->
        RecognitionThreeStageState(RecognitionUserProgressCopy.SPECIES, 2, false)
    // Reaching OUTLINE is itself a genuine post-detection signal — never fall back to IMAGE.
    realPhase == RecognitionPhase.OUTLINE ->
        RecognitionThreeStageState(RecognitionUserProgressCopy.BODY, 1, false)
    realPhase == RecognitionPhase.DETECTING && hasDetectorTarget ->
        RecognitionThreeStageState(RecognitionUserProgressCopy.BODY, 1, false)
    else -> RecognitionThreeStageState(RecognitionUserProgressCopy.IMAGE, 0, false)
}

private enum class StageVisualState { DONE, ACTIVE, PENDING }

@Composable
internal fun RecognitionThreeStageProgress(
    label: String,
    completedStages: Int,
    failed: Boolean,
    reduceMotion: Boolean,
    modifier: Modifier = Modifier,
) {
    val breathAlpha by rememberInfiniteTransition(label = "three-stage-breath").animateFloat(
        initialValue = 0.72f,
        targetValue = 1f,
        animationSpec = infiniteRepeatable(
            animation = tween(
                durationMillis = RecognitionProcessingVisualTokens.stageBreathCycleMs,
                easing = FastOutSlowInEasing,
            ),
            repeatMode = RepeatMode.Reverse,
        ),
        label = "three-stage-alpha",
    )
    Column(
        modifier = modifier,
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Text(
            text = label,
            color = if (failed) RecognitionProcessingVisualTokens.stageFailureText
            else RecognitionProcessingVisualTokens.stagePrimaryText,
            fontSize = 16.sp,
            fontWeight = FontWeight.SemiBold,
            textAlign = TextAlign.Center,
            maxLines = 1,
        )
        Spacer(Modifier.height(4.dp))
        Row(
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            RecognitionUserProgressCopy.STAGE_LABELS.forEachIndexed { index, name ->
                val state = when {
                    index < completedStages -> StageVisualState.DONE
                    index == completedStages && !failed -> StageVisualState.ACTIVE
                    else -> StageVisualState.PENDING
                }
                val breath = state == StageVisualState.ACTIVE && !reduceMotion
                Column(horizontalAlignment = Alignment.CenterHorizontally) {
                    Box(
                        Modifier
                            .width(RecognitionProcessingVisualTokens.stageBarWidth)
                            .height(RecognitionProcessingVisualTokens.stageBarHeight)
                            .clip(RoundedCornerShape(RecognitionProcessingVisualTokens.stageBarHeight))
                            .background(
                                when (state) {
                                    StageVisualState.DONE -> RecognitionProcessingVisualTokens.stageDone
                                    StageVisualState.ACTIVE -> RecognitionProcessingVisualTokens.stageActive
                                    StageVisualState.PENDING -> RecognitionProcessingVisualTokens.stagePending
                                },
                            )
                            .alpha(if (breath) breathAlpha else 1f),
                    )
                    Spacer(Modifier.height(3.dp))
                    Text(
                        text = name,
                        fontSize = 11.sp,
                        maxLines = 1,
                        color = when (state) {
                            StageVisualState.DONE -> RecognitionProcessingVisualTokens.stageDoneLabel
                            StageVisualState.ACTIVE -> RecognitionProcessingVisualTokens.stageActiveLabel
                            StageVisualState.PENDING -> RecognitionProcessingVisualTokens.stagePendingLabel
                        },
                    )
                }
            }
        }
    }
}
