package com.yujian.ai.ui.home

import com.yujian.ai.ui.designsystem.components.YuJianCaptureButton
import com.yujian.ai.ui.designsystem.components.YuJianCaptureButtonAssets

import android.graphics.Bitmap
import android.Manifest
import android.content.pm.PackageManager
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.core.content.ContextCompat
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.DisposableEffect
import androidx.camera.lifecycle.ProcessCameraProvider
import kotlinx.coroutines.Job
import kotlinx.coroutines.launch
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Modifier
import androidx.compose.foundation.layout.requiredSize
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.layout.boundsInWindow
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalView
import com.yujian.ai.ui.designsystem.components.YuJianCaptureButtonRasterAssets
import com.yujian.ai.ui.designsystem.components.YuJianCaptureButtonRasterMotion

internal interface HomeCameraRasterAssets {
    val cameraBase: Bitmap
    val cameraGoldRim: Bitmap
    val cameraBreathGlow: Bitmap
}

/**
 * Home compatibility entry point.
 *
 * Empty Home may pass the Frozen V2 reference-space visual size while shared
 * callers retain the design-system defaults.
 */
@Composable
internal fun HomeCameraButton(
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
    motionState: HomeMotionState = rememberHomeMotionState(),
    runtimeAssets: HomeCameraRasterAssets? = null,
    visualSize: Dp? = null,
    touchTargetSize: Dp? = null,
    allowVisualOverflow: Boolean = false,
    /**
     * KF00 V2.1 B: optical (visible sphere) diameter / artwork box diameter.
     *
     * Defaults to 1f so every other caller keeps its existing transition geometry; KF00
     * passes the measured frozen-WebP ratio instead of treating the transparent canvas
     * as the sphere diameter.
     */
    opticalRatio: Float = 1f,
    fromEmptyHome: Boolean = false,
    shadowStyle: com.yujian.ai.ui.designsystem.components.R212CrystalShadowStyle =
        com.yujian.ai.ui.designsystem.components.R212CrystalShadowStyle.NONE,
    contentDescription: String = "开始识鱼",
    externalTrigger: Int = 0,
) {
    val scope = rememberCoroutineScope()
    val activationJob = remember { arrayOfNulls<Job>(1) }
    val transitionActive = CaptureNavigationTransition.active.value
    val anchor = com.yujian.ai.ui.welcome.LocalShutter.current
    val density = androidx.compose.ui.platform.LocalDensity.current.density
    val context = LocalContext.current
    val view = LocalView.current
    val resolvedSize = visualSize ?: CaptureVisualTokens.ButtonDiameterDp.dp
    val resolvedOpticalDiameterDp = resolvedSize.value * opticalRatio.coerceIn(0.1f, 1f)
    fun prewarmProvider() {
        runCatching {
            val future = ProcessCameraProvider.getInstance(context.applicationContext)
            future.addListener({
                runCatching { future.get() }
                    .onSuccess { CaptureNavigationTransition.log("PROVIDER_PREWARM_READY", "camera_provider_ready_ms=${android.os.SystemClock.uptimeMillis()}") }
                    .onFailure { CaptureNavigationTransition.log("PROVIDER_PREWARM_FAILED", "cause_class=${it.javaClass.simpleName}") }
            }, ContextCompat.getMainExecutor(context))
        }
    }
    LaunchedEffect(context) {
        if (ContextCompat.checkSelfPermission(context, Manifest.permission.CAMERA) == PackageManager.PERMISSION_GRANTED) prewarmProvider()
    }
    DisposableEffect(Unit) {
        onDispose {
            activationJob[0]?.cancel()
            if (!CaptureNavigationTransition.entering.value) CaptureNavigationTransition.finish()
        }
    }
    fun activate() {
        if (CaptureNavigationTransition.active.value) return
        CaptureNavigationTransition.homeDiameterDp = resolvedOpticalDiameterDp
        CaptureNavigationTransition.begin(emptyHome = fromEmptyHome, reduceMotion = motionState.reduceMotion)
        prewarmProvider()
        activationJob[0] = scope.launch {
            // The shared shutter owns the full 540 ms curve. Prepare CameraX
            // after the activation frame, while the home layer is still visible.
            withFrameNanos { }
            CaptureNavigationTransition.entering.value = true
            CaptureNavigationTransition.log("CAMERA_ENTERING")
            onClick()
        }
    }
    val permission = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { granted ->
        if (granted) activate() else onClick()
    }
    BackHandler(enabled = transitionActive && !CaptureNavigationTransition.entering.value) {
        activationJob[0]?.cancel()
        CaptureNavigationTransition.reverse(reduceMotion = motionState.reduceMotion)
    }
    val active = emptyHomeMotionActive(
        running = motionState.running,
        reduceMotion = motionState.reduceMotion,
    )
    val rasterAssets = remember(runtimeAssets) {
        runtimeAssets?.let {
            YuJianCaptureButtonRasterAssets(
                base = it.cameraBase.asImageBitmap(),
                goldRimSweep = it.cameraGoldRim.asImageBitmap(),
                breathGlow = it.cameraBreathGlow.asImageBitmap(),
            )
        }
    }
    val sceneTime = if (active) motionState.sceneTimeSeconds else 0f
    val sweep = cameraSweepState(sceneTime)
    fun handlePrimaryPress() {
        if (transitionActive || !enabled) return
        captureClickHaptic(context, view)
        if (ContextCompat.checkSelfPermission(context, Manifest.permission.CAMERA) == PackageManager.PERMISSION_GRANTED) {
            activate()
        } else {
            permission.launch(Manifest.permission.CAMERA)
        }
    }
    val demoCapture = com.yujian.ai.ui.welcome.LocalDemoCapture.current
    LaunchedEffect(demoCapture, enabled, transitionActive) {
        if (demoCapture != null && enabled && !transitionActive && demoCapture.camera) {
            demoCapture.camera = false
            handlePrimaryPress()
        }
    }
    LaunchedEffect(externalTrigger) {
        if (externalTrigger > 0) handlePrimaryPress()
    }
    YuJianCaptureButton(
        onClick = {
            if (ContextCompat.checkSelfPermission(context, Manifest.permission.CAMERA) == PackageManager.PERMISSION_GRANTED) {
                activate()
            } else {
                permission.launch(Manifest.permission.CAMERA)
            }
        },
        modifier = modifier.alpha(if (transitionActive) 0f else 1f)
            .then(if (transitionActive) Modifier.clearAndSetSemantics {} else Modifier)
            .onGloballyPositioned {
            val bounds = it.boundsInWindow()
            anchor?.invoke(bounds.center, resolvedOpticalDiameterDp * density)
            CaptureNavigationTransition.homeCenter = bounds.center
            CaptureNavigationTransition.homeDiameterDp = resolvedOpticalDiameterDp
        },
        enabled = enabled,
        motionEnabled = active && !transitionActive,
        rasterAssets = rasterAssets,
        rasterMotion = YuJianCaptureButtonRasterMotion(
            breathScale = cameraBreathScale(sceneTime + CAMERA_BREATH_PHASE_OFFSET_SECONDS),
            breathGlowAlpha = cameraBreathGlowAlpha(sceneTime + CAMERA_BREATH_PHASE_OFFSET_SECONDS),
            sweepRotationDegrees = sweep.rotationDegrees,
            sweepAlpha = sweep.alpha,
        ),
        visualSize = resolvedSize,
        touchTargetSize = touchTargetSize ?: resolvedSize,
        visualModifier = Modifier.testTag("gemini-home-camera-art")
            .then(if (allowVisualOverflow) Modifier.requiredSize(resolvedSize) else Modifier)
            .captureGeminiHomeBounds("gemini-home-camera-art"),
        frozenVisual = true,
        frozenVisualResource = YuJianCaptureButtonAssets.HOME_IDLE,
        contentDescription = contentDescription,
        shadowStyle = shadowStyle,
        onCaptureHaptic = { if (!transitionActive) captureClickHaptic(context, view) },
    )
}
