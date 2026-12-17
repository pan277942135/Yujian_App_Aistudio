package com.yujian.ai.ui.recognition

import com.yujian.ai.ui.waterlight.core.RecognitionSceneStage

/** One measured photo-to-recognition-surface handoff curve. */
fun recognitionPhotoHandoffProgress(entranceMs: Long, reduceMotion: Boolean): Float {
    if (reduceMotion) return 1f
    val progress = (entranceMs.coerceAtLeast(0L) / 900f).coerceIn(0f, 1f)
    return progress * progress * (3f - 2f * progress)
}

/** Keep photo and recognition content present through the real Result handoff boundary. */
fun recognitionPresentationCompletion(stage: RecognitionSceneStage, completion: Float): Float =
    if (stage.ordinal <= RecognitionSceneStage.FISH_GOLD_PEAK.ordinal) 0f
    else completion.coerceIn(0f, 1f)
