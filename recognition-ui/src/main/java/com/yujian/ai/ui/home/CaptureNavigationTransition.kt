package com.yujian.ai.ui.home

import android.os.SystemClock
import android.util.Log
import androidx.compose.runtime.mutableStateOf
import androidx.compose.ui.geometry.Offset
import com.yujian.ai.ui.designsystem.components.R212CrystalClock
import com.yujian.ai.ui.designsystem.components.R212CrystalSpec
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

    /** True when the current camera transition originated from the R21.2 dawn empty home. */
    val fromEmptyHome = mutableStateOf(false)

    fun ease(ms: Long, from: Long, to: Long): Float =
        R212CrystalSpec.ease(ms.toFloat(), from.toFloat(), to.toFloat())

    fun pressScale(ms: Long): Float = R212CrystalSpec.cameraPressScale(ms.toFloat())
    fun homeAlpha(): Float = if (active.value) R212CrystalSpec.homeContentAlpha(position.value.toFloat()) else 1f
    fun cameraAlpha(): Float = if (active.value) R212CrystalSpec.cameraContentAlpha(position.value.toFloat()) else 1f
    fun lakeAlpha(): Float = if (active.value && fromEmptyHome.value) R212CrystalSpec.lakePlateAlpha(position.value.toFloat()) else 0f

    var homeCenter: Offset = Offset.Unspecified
    var homeDiameterDp: Float = R212CrystalSpec.DESIGN_BOX_DIAMETER
    var sessionId: String = ""
        private set
    val active = mutableStateOf(false)
    val entering = mutableStateOf(false)
    val cameraCenter = mutableStateOf(Offset.Unspecified)
    val cameraDiameterDp = mutableStateOf(R212CrystalSpec.DESIGN_BOX_DIAMETER)
    var startedAtMs: Long = 0L
        private set

    internal fun currentUptimeMillis(): Long = SystemClock.uptimeMillis()

    /** Monotonic scene time shared by the shutter and its optical layers. */
    fun continuousSceneTimeMs(): Long = R212CrystalClock.elapsedMillis(currentUptimeMillis())

    fun begin(emptyHome: Boolean = false, reduceMotion: Boolean = false) {
        if (active.value) return
        fromEmptyHome.value = emptyHome
        reversing = false
        pressedAt = null
        position.value = 0L
        entering.value = false
        cameraCenter.value = Offset.Unspecified
        sessionId = UUID.randomUUID().toString()
        startedAtMs = currentUptimeMillis()
        active.value = !reduceMotion && homeCenter.x.isFinite() && homeCenter.y.isFinite()
        ShutterWaterWaveController.trigger(
            source = if (emptyHome) ShutterWaterWaveOrigin.EMPTY_HOME else ShutterWaterWaveOrigin.NORMAL_HOME,
            nowMs = startedAtMs,
            reduceMotion = reduceMotion,
        )
        log("HOME_ACTIVATING", "from_empty=$emptyHome reduce_motion=$reduceMotion")
    }

    fun elapsedMs(): Long {
        val dt = (currentUptimeMillis() - startedAtMs).coerceAtLeast(0L)
        return if (reversing) (reverseFrom - dt).coerceAtLeast(0L) else dt.coerceAtMost(HeroTotalTransitionMs)
    }

    fun reverse(reduceMotion: Boolean = false) {
        if (reversing && active.value) return
        reverseFrom = if (active.value) elapsedMs().coerceIn(0L, HeroTotalTransitionMs) else HeroTotalTransitionMs
        position.value = reverseFrom
        reversing = true
        entering.value = true
        startedAtMs = currentUptimeMillis()
        sessionId = UUID.randomUUID().toString()
        active.value = !reduceMotion && homeCenter.x.isFinite() && homeCenter.y.isFinite()
        ShutterWaterWaveController.triggerReturn(
            fromElapsedMs = reverseFrom,
            nowMs = startedAtMs,
            reduceMotion = reduceMotion,
        )
        log("HOME_RETURNING", "reverse_from=$reverseFrom from_empty=${fromEmptyHome.value} reduce_motion=$reduceMotion")
    }

    fun transitionScale(elapsed: Long = elapsedMs()): Float =
        R212CrystalSpec.transitionScale(elapsed.toFloat())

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
        reversing = false
        ShutterWaterWaveController.endNavigationWave()
    }

    fun resetAnchor() {
        homeCenter = Offset.Unspecified
        homeDiameterDp = R212CrystalSpec.DESIGN_BOX_DIAMETER
        fromEmptyHome.value = false
    }
}
