package com.yujian.ai.ui.recognition.v3

import com.yujian.ai.ai.FishDetection
import com.yujian.ai.ai.RecognitionAttemptDeadline
import kotlin.math.max
import kotlin.math.min

/** Classification has already selected one primary. Only plausible, distinct overlapping fish
 * can veto extraction. Other detections never veto the reveal or the real local silhouette. */
internal object NaturalCapture {
    fun overlap(primary: FishDetection, boxes: List<FishDetection>): Boolean {
        val a = primary.box.normalized()
        return boxes.any { other ->
            if (other === primary || other.confidence < .35f) return@any false
            val b = other.box.normalized()
            val intersection = (min(a.x2,b.x2) - max(a.x1,b.x1)).coerceAtLeast(0f) *
                (min(a.y2,b.y2) - max(a.y1,b.y1)).coerceAtLeast(0f)
            val union = a.areaRatio + b.areaRatio - intersection
            // Duplicate proposals should normally already have been suppressed by NMS.
            intersection > 0f && intersection < .85f * union
        }
    }

    fun transferRemaining(armed:Long,now:Long) = (1500L-(now-armed)).coerceIn(0L,1500L)

    fun onTime(deadline: RecognitionAttemptDeadline?, at: Long) =
        at >= 0 && (deadline == null || !deadline.isExpired(at))
}
