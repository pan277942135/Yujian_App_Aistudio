package com.yujian.ai.ui.home

import android.os.SystemClock
import android.util.Log
import androidx.compose.runtime.mutableStateOf
import androidx.compose.ui.geometry.Offset
import java.util.UUID

/** Shared, monotonic Home → Camera hero handoff clock. */
object CaptureNavigationTransition {
    const val HeroExpandMs = 120L
    const val HeroShrinkMs = 160L
    const val HeroTotalTransitionMs = 540L
    const val HeroPeakScale = 1.20f
    val position = mutableStateOf(0L)
    var reversing = false
        private set
    private var reverseFrom = 0L
    var pressedAt: Long? = null

    fun ease(ms: Long, from: Long, to: Long): Float {
        val u = ((ms - from).toFloat() / (to - from)).coerceIn(0f, 1f)
        return u * u * (3f - 2f * u)
    }
    fun pressScale(ms: Long) = 1f + .06f * ease(ms, 0, 90) * (1f - ease(ms, 90, 240))
    fun homeAlpha() = if (active.value) 1f - ease(position.value, 120, 300) else 1f
    fun cameraAlpha() = if (active.value) ease(position.value, 175, 380) else 1f

    var homeCenter: Offset = Offset.Unspecified
    var homeDiameterDp: Float = CaptureVisualTokens.ButtonDiameterDp
    var sessionId: String = ""
        private set
    val active = mutableStateOf(false)
    val entering = mutableStateOf(false)
    val cameraCenter = mutableStateOf(Offset.Unspecified)
    val cameraDiameterDp = mutableStateOf(CaptureVisualTokens.ButtonDiameterDp)
    var startedAtMs: Long = 0L
        private set

    internal fun currentUptimeMillis(): Long = SystemClock.uptimeMillis()

    /** Monotonic scene time shared by the shutter and its optical layers. */
    fun continuousSceneTimeMs(): Long = currentUptimeMillis()

    fun begin() {
        if (active.value) return
        reversing = false
        pressedAt = null
        position.value = 0L
        entering.value = false
        cameraCenter.value = Offset.Unspecified
        sessionId = UUID.randomUUID().toString()
        startedAtMs = currentUptimeMillis()
        active.value = homeCenter.x.isFinite() && homeCenter.y.isFinite()
        log("HOME_ACTIVATING")
    }

    fun elapsedMs(): Long {
        val dt = (currentUptimeMillis() - startedAtMs).coerceAtLeast(0L)
        return if (reversing) (reverseFrom - dt).coerceAtLeast(0L) else dt
    }

    fun reverse() {
        if (reversing && active.value) return
        reverseFrom = if (active.value) elapsedMs().coerceAtMost(HeroTotalTransitionMs) else HeroTotalTransitionMs
        position.value = reverseFrom
        reversing = true
        entering.value = true
        startedAtMs = currentUptimeMillis()
        sessionId = UUID.randomUUID().toString()
        active.value = homeCenter.x.isFinite() && homeCenter.y.isFinite()
    }

    fun transitionScale(elapsed: Long = elapsedMs()): Float =
        1f + (HeroPeakScale - 1f) * ease(elapsed, 0, HeroExpandMs) * (1f - ease(elapsed, 380, HeroTotalTransitionMs))

    fun log(state: String, fields: String = "") {
        Log.d(
            "CaptureEntry",
            "capture_session_id=" + sessionId + " page_state=" + state +
                " elapsed_ms=" + elapsedMs() + " " + fields,
        )
    }

    fun finish() {
        if (active.value) log("CAMERA_ENTERED")
        active.value = false
        entering.value = false
    }

    fun resetAnchor() {
        homeCenter = Offset.Unspecified
        homeDiameterDp = CaptureVisualTokens.ButtonDiameterDp
    }
}
