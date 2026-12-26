package com.yujian.ai.ui.screens

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import com.yujian.ai.ui.designsystem.motion.rememberYuJianReduceMotion
import com.yujian.ai.ui.home.CaptureNavigationTransition
import com.yujian.ai.ui.home.r3WaterOwner
import com.yujian.ai.ui.home.r3ShutterLens
import com.yujian.ai.ui.home.R3ShutterPulse
import com.yujian.ai.ui.home.ShutterWaterWaveController
import com.yujian.ai.ui.home.ShutterWaterWaveState
import com.yujian.ai.ui.home.aquaglass.WaterPlatesPreloader
import com.yujian.ai.ui.recognition.v3.AquaWater
import com.yujian.ai.ui.recognition.v3.SharedAquaGlassPlate
import com.yujian.ai.ui.recognition.v3.WaterDiagnostics
import com.yujian.ai.ui.recognition.v3.WaterFrame

/**
 * Shared Aqua Glass V6 / R20.5 water environment behind the live preview and capture controls.
 *
 * R24.1 F01/F02: Atomically preloads all three frozen R20.5 plates (`r205_aqua`, `r205_raised`,
 * `r205_calm`) via [WaterPlatesPreloader] on `Dispatchers.IO`, observes readiness so cold camera
 * and Result entries redraw immediately once ready, and aligns the calm waterline to [seamYPx].
 */
@Composable
internal fun CaptureFrostedBackground(
    modifier: Modifier = Modifier,
    seamYPx: Float? = null,
) {
    val app = LocalContext.current.applicationContext
    val platesVersion by AquaWater.platesVersionFlow.collectAsState()
    val reduceMotion = rememberYuJianReduceMotion()
    val waveState = ShutterWaterWaveController.state.value
    val navActive = CaptureNavigationTransition.active.value
    val ambientTimeSec = androidx.compose.runtime.remember { androidx.compose.runtime.mutableFloatStateOf(0f) }
    LaunchedEffect(app, platesVersion) {
        if (!AquaWater.isPlatesReady()) {
            WaterPlatesPreloader.preload(app, source = "camera_backdrop")
        }
    }
    LaunchedEffect(waveState, navActive, reduceMotion) {
        if (reduceMotion) {
            if (waveState != ShutterWaterWaveState.IDLE) ShutterWaterWaveController.reset()
            return@LaunchedEffect
        }
        if (waveState != ShutterWaterWaveState.IDLE && !navActive) {
            while (ShutterWaterWaveController.state.value != ShutterWaterWaveState.IDLE &&
                !CaptureNavigationTransition.active.value
            ) {
                withFrameNanos {
                    ShutterWaterWaveController.tick()
                }
            }
        }
    }
    LaunchedEffect(navActive, reduceMotion) {
        if (reduceMotion || navActive) return@LaunchedEffect
        var lastNs = 0L
        while (!CaptureNavigationTransition.active.value) {
            withFrameNanos { frameNs ->
                if (lastNs == 0L || frameNs - lastNs >= 32_000_000L) {
                    lastNs = frameNs
                    ambientTimeSec.floatValue = com.yujian.ai.ui.designsystem.components.R212CrystalClock.seconds()
                }
            }
        }
    }
    // Normal Home handoff only. Independent camera presses stay with the existing camera UI.
    val navOwner = r3WaterOwner()
    Canvas(modifier.fillMaxSize().r3ShutterLens(owner = navOwner, cameraPage = true)) {
        // Read readiness version to guarantee redraw immediately after IO registration completes.
        val versionToken = platesVersion
        val camera = CaptureNavigationTransition
        val wave = if (reduceMotion) null else ShutterWaterWaveController.sample()
        val phase = if (navOwner == R3ShutterPulse.Owner.NAVIGATION) 0f else wave?.phase ?: 0f
        if (camera.active.value && camera.fromEmptyHome.value) {
            if (AquaWater.cameraLake(this, phase, camera.lakeAlpha(), seamYPx)) return@Canvas
        }
        if (AquaWater.camera(this, phase, seamYPx, ambientTimeSec = if (reduceMotion) null else ambientTimeSec.floatValue, flowState = when {
                reduceMotion -> com.yujian.ai.ui.recognition.v3.WaterFlowState.REDUCE_MOTION
                waveState == ShutterWaterWaveState.ACTIVATED -> com.yujian.ai.ui.recognition.v3.WaterFlowState.ACTIVATED
                waveState == ShutterWaterWaveState.DECAYING -> com.yujian.ai.ui.recognition.v3.WaterFlowState.DECAYING
                else -> com.yujian.ai.ui.recognition.v3.WaterFlowState.IDLE
            })) {
            if (seamYPx != null && seamYPx > 0f && versionToken >= 0) {
                WaterDiagnostics.logWaterFrame(
                    WaterFrame.cameraSeamFrame(size.width, size.height, seamYPx, phase, "camera_bg"),
                )
            }
            return@Canvas
        }
        val plate = SharedAquaGlassPlate.current()
        if (plate != null) SharedAquaGlassPlate.drawCover(this, plate)
        else drawRect(Color(0xffe3fff8))
    }
}
