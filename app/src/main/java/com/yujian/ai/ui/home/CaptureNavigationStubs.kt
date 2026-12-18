package com.yujian.ai.ui.home

import android.os.SystemClock
import android.util.Log
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.geometry.Offset
import kotlin.math.max

object CaptureNavigationTransition {
    const val HeroExpandMs: Long = 180L
    const val HeroTotalTransitionMs: Long = 580L

    val active = mutableStateOf(false)
    val entering = mutableStateOf(false)
    var sessionId by mutableIntStateOf(0)
    var homeCenter by mutableStateOf(Offset.Unspecified)
    var homeDiameterDp by mutableFloatStateOf(76f)
    val cameraCenter = mutableStateOf(Offset.Unspecified)
    val cameraDiameterDp = mutableFloatStateOf(76f)
    private val startedAtMs = mutableLongStateOf(0L)

    fun begin() {
        startedAtMs.longValue = SystemClock.uptimeMillis()
        sessionId += 1
        active.value = true
        entering.value = true
    }

    fun finish() {
        entering.value = false
        active.value = false
    }

    fun resetAnchor() {
        homeCenter = Offset.Unspecified
        cameraCenter.value = Offset.Unspecified
    }

    fun elapsedMs(): Long {
        val start = startedAtMs.longValue
        return if (start <= 0L) 0L else (SystemClock.uptimeMillis() - start).coerceAtLeast(0L)
    }

    fun log(event: String, fields: String = "") {
        if (fields.isBlank()) {
            Log.d("CaptureTransition", event)
        } else {
            Log.d("CaptureTransition", "$event $fields")
        }
    }
}

object CaptureVisualTokens {
    const val GuideWidthFraction: Float = 0.78f
    const val GuideHeightToWidth: Float = 0.62f
    const val ButtonDiameterDp: Float = 76f
    const val ClickRippleDurationMs: Long = 300L

    fun buttonDiameter(windowWidthDp: Float): Float = when {
        windowWidthDp < 360f -> 68f
        windowWidthDp >= 600f -> 84f
        else -> ButtonDiameterDp
    }

    fun clickRippleProgress(elapsedMs: Long): Float =
        (elapsedMs.toFloat() / ClickRippleDurationMs.toFloat()).coerceIn(0f, 1f)
}

data class CaptureHomeActionY(
    val promptTop: Float,
    val cameraTop: Float,
)

fun captureZoomEntryBottomOffset(hintHeightDp: Float): Float =
    max(12f, hintHeightDp + 16f)

fun captureSideActionBottomOffset(
    shutterDiameterDp: Float,
    actionDiameterDp: Float,
    labelHeightDp: Float,
): Float = ((shutterDiameterDp - actionDiameterDp) / 2f + labelHeightDp).coerceAtLeast(0f)

fun resolveCaptureHomeActionY(
    cameraCenterY: Float,
    cameraDiameterDp: Float,
    albumTopDp: Float,
    promptTopDp: Float,
    promptHeightDp: Float,
): CaptureHomeActionY {
    val maxCameraTop = (albumTopDp - cameraDiameterDp - 12f).coerceAtLeast(0f)
    val cameraTop = (cameraCenterY - cameraDiameterDp / 2f).coerceIn(0f, maxCameraTop)
    val promptTop = minOf(promptTopDp, (cameraTop - promptHeightDp - 10f).coerceAtLeast(0f))
    return CaptureHomeActionY(promptTop = promptTop, cameraTop = cameraTop)
}
