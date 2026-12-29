package com.yujian.ai.ui.screens

import com.yujian.ai.ui.feedback.*
import com.yujian.ai.ui.recognition.v3.PreparedStill
import com.yujian.ai.ui.recognition.v3.FrozenCameraPreview
import com.yujian.ai.ui.recognition.v3.scanViewport
import androidx.camera.view.transform.CoordinateTransform
import androidx.camera.view.transform.FileTransformFactory
import com.yujian.ai.ui.recognition.v3.GalleryLight
import com.yujian.ai.ui.recognition.v3.GalleryCrystal
import com.yujian.ai.ui.recognition.v3.PreloadCrystal
import androidx.compose.ui.graphics.graphicsLayer
import com.yujian.ai.ui.designsystem.components.R212CrystalSpec
import com.yujian.ai.ui.designsystem.components.YuJianCaptureButton
import com.yujian.ai.ui.designsystem.components.YuJianCaptureButtonAssets
import com.yujian.ai.ui.home.drawR24FineRipple

import android.Manifest
import com.yujian.ai.visualdiagnostics.findActivity
import android.app.Activity
import android.content.pm.PackageManager
import android.util.Log
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.camera.core.CameraSelector
import androidx.camera.core.ImageCapture
import androidx.camera.core.ImageCaptureException
import androidx.camera.core.TorchState
import androidx.camera.core.ZoomState
import androidx.camera.view.CameraController
import androidx.camera.view.LifecycleCameraController
import androidx.camera.view.PreviewView
import androidx.compose.foundation.Image
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.indication
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.asPaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.size
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material3.Button
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.Text
import androidx.compose.material3.ripple
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.produceState
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameNanos
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.Animatable
import com.yujian.ai.ui.home.CaptureTransitionLightField
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.layout.boundsInWindow
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.IntSize
import androidx.compose.foundation.layout.offset
import kotlinx.coroutines.delay
import com.yujian.ai.ui.home.captureZoomEntryBottomOffset
import com.yujian.ai.ui.home.captureSideActionBottomOffset
import com.yujian.ai.ui.home.CaptureVisualTokens
import com.yujian.ai.ui.home.CaptureNavigationTransition
import kotlin.math.roundToInt
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.ui.Alignment
import androidx.compose.ui.draw.clip
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.zIndex
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.layout.ContentScale
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.filled.Collections
import androidx.compose.material.icons.filled.FlashOn
import androidx.compose.material.icons.filled.ZoomIn
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.MaterialTheme
import android.graphics.BitmapFactory
import androidx.compose.ui.viewinterop.AndroidView
import androidx.core.content.ContextCompat
import androidx.core.view.WindowCompat
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.Observer
import com.yujian.ai.R
import com.yujian.ai.media.RecognitionImageStore
import com.yujian.ai.model.CapturePresentation
import com.yujian.ai.model.SelectedImage
import com.yujian.ai.ui.identify.RecognitionCameraCaptureContract
import com.yujian.ai.ui.identify.RecognitionCameraControlsGeometry
import com.yujian.ai.ui.identify.RecognitionCameraCaptureOutput
import com.yujian.ai.ui.identify.RecognitionCameraCaptureState
import com.yujian.ai.ui.identify.RecognitionContentScaleMode
import com.yujian.ai.ui.identify.RecognitionSourcePhoto
import com.yujian.ai.ui.identify.calculateRecognitionImageTransform
import kotlinx.coroutines.launch
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File
import java.util.UUID
import java.util.Locale

private const val CameraPermissionHint = "相机权限未开启，你仍然可以从相册选择照片"
private const val CameraUnavailableHint = "相机暂不可用，请重试或从相册选择照片"
private const val CameraStartFailureHint = "无法启动拍照，请重试或从相册选择照片"
private const val CameraCaptureFailureHint = "没有完成拍照，请重试或从相册选择照片"
private const val CameraImageFailureHint = "拍照文件无法处理，请重新拍摄"
private const val GalleryUnavailableHint = "暂时无法打开相册，请重试"
private const val GalleryImageFailureHint = "照片读取失败，请重新选择"
private const val RecognitionCameraCaptureTag = "RecognitionCameraCapture"

private fun diagnosticValue(value: Any?): String =
    value?.toString()?.replace(Regex("\\s+"), " ") ?: "none"

private fun logCapture(requestId: String, event: String, fields: String = "") {
    Log.d(
        RecognitionCameraCaptureTag,
        "request=$requestId event=$event${if (fields.isBlank()) "" else " $fields"}",
    )
}

/**
 * Camera entry for both Empty and Normal Home.
 *
 * The preview is CameraX-backed; the normalized file is the only image passed
 * into the detector/classifier pipeline. Gallery selection uses the same
 * normalization path and enters recognition automatically.
 */
@OptIn(ExperimentalMaterial3Api::class)
@androidx.annotation.OptIn(androidx.camera.view.TransformExperimental::class)
@Composable
internal fun IdentifyScreen(
    cameraBindings: CameraBindingSlot,
    currentEntry: Boolean,
    image: SelectedImage?,
    autoOpenGallery: Boolean = false,
    replacement: Boolean = false,
    captureResetToken: Int = 0,
    onBack: () -> Unit,
    onImageReady: (SelectedImage) -> Unit,
) {
    val context = LocalContext.current
    val view = LocalView.current
    val lifecycleOwner = LocalLifecycleOwner.current
    val scope = rememberCoroutineScope()
    // Reuse the app's own most recently normalized photo, never request broad media access.
    val albumThumbnail by produceState<android.graphics.Bitmap?>(image?.bitmap, image?.imageId) {
        if (image == null) value = withContext(Dispatchers.IO) {
            runCatching {
                val latest = File(context.filesDir, "recognition_inputs").listFiles()
                    ?.filter { it.isFile }?.maxByOrNull { it.lastModified() }
                latest?.let { file ->
                    val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
                    BitmapFactory.decodeFile(file.path, bounds)
                    val options = BitmapFactory.Options().apply {
                        inSampleSize = (minOf(bounds.outWidth, bounds.outHeight) / 128).coerceAtLeast(1)
                    }
                    BitmapFactory.decodeFile(file.path, options)
                }
            }.getOrNull()
        }
    }
    val safeInsets = WindowInsets.safeDrawing.asPaddingValues()
    var hasCameraPermission by remember {
        mutableStateOf(
            ContextCompat.checkSelfPermission(context, Manifest.permission.CAMERA) ==
                PackageManager.PERMISSION_GRANTED,
        )
    }
    var permissionRequested by remember { mutableStateOf(false) }
    var cameraSettingsRequired by remember { mutableStateOf(false) }
    // Gallery selection/normalization may temporarily replace the preview.
    // Camera capture must not share this state: the PreviewView and controller
    // stay composed until CameraX delivers its terminal callback.
    var galleryBusy by remember { mutableStateOf(false) }
    var activeCapture by remember { mutableStateOf<CaptureRequest?>(null) }

    var error by remember { mutableStateOf<String?>(null) }
    var cameraBound by remember { mutableStateOf(false) }
    var imageCaptureReady by remember { mutableStateOf(false) }
    var previewStreaming by remember { mutableStateOf(false) }
    var zoomRatio by remember { mutableStateOf(1f) }
    var minZoomRatio by remember { mutableStateOf(1f) }
    var maxZoomRatio by remember { mutableStateOf(1f) }
    var zoomDialExpanded by remember { mutableStateOf(false) }
    var shutterClickElapsed by remember { mutableStateOf<Long?>(null) }
    val reduceMotion = com.yujian.ai.ui.designsystem.motion.rememberYuJianReduceMotion()
    var headerBottomPx by remember { mutableStateOf(0f) }
    var exiting by remember(captureResetToken) { mutableStateOf(false) }
    val captureHandoffActive = CaptureNavigationTransition.active.value && !autoOpenGallery
    var captureTarget by remember { mutableStateOf(Offset.Unspecified) }
    var shutterDiameterPx by remember { mutableStateOf(0f) }
    // NavHost fills the root. Use its window origin on the first composition
    // too, before onGloballyPositioned reports the exact local coordinates.
    var captureRootOrigin by remember(view) {
        val origin = IntArray(2)
        view.getLocationInWindow(origin)
        mutableStateOf(Offset(origin[0].toFloat(),origin[1].toFloat()))
    }
    var rootSize by remember { mutableStateOf(IntSize.Zero) }
    val currentView by androidx.compose.runtime.rememberUpdatedState(
        scanViewport(rootSize.width.coerceAtLeast(1).toFloat(),rootSize.height.coerceAtLeast(1).toFloat()))
    var earlyPhoto by remember(captureResetToken) {
        mutableStateOf<com.yujian.ai.ui.recognition.v3.GalleryPreview?>(null)
    }
    var still by remember(captureResetToken) { mutableStateOf<PreparedStill?>(null) }
    DisposableEffect(Unit) {
        CaptureNavigationTransition.log("CAMERA_PREPARING", "camera_entry_ms=${android.os.SystemClock.uptimeMillis()}")
        onDispose { if (!CaptureNavigationTransition.reversing) CaptureNavigationTransition.finish() }
    }
    val previewAlpha by animateFloatAsState(if (previewStreaming) 1f else 0f, tween(150), label = "camera-first-frame")
    LaunchedEffect(hasCameraPermission) { CaptureNavigationTransition.log("PERMISSION", "granted=$hasCameraPermission") }
    LaunchedEffect(previewAlpha) {
        if (previewAlpha >= .999f && previewStreaming) CaptureNavigationTransition.log("CAMERA_READY", "first_frame_visible_ms=${android.os.SystemClock.uptimeMillis()} zoom_ratio=$zoomRatio")
    }
    // Do not contend with CameraX binding or hold the gallery launch for texture preparation.
    val canWarmWaitGlow = autoOpenGallery || (previewStreaming && previewAlpha >= .999f)
    LaunchedEffect(canWarmWaitGlow) {
        if (canWarmWaitGlow) com.yujian.ai.ui.recognition.v3.prepareWaitGlowTextures()
    }
    var galleryAutoOpenPending by rememberSaveable(autoOpenGallery, captureResetToken) {
        mutableStateOf(autoOpenGallery)
    }
    var captureState by remember { mutableStateOf(RecognitionCameraCaptureState.INITIALIZING) }
    fun exitCamera() {
        if (exiting || galleryBusy || captureState == RecognitionCameraCaptureState.CAPTURING) return
        exiting = true
        onBack()
    }
    var cameraRetry by remember { mutableStateOf(0) }
    var previewView by remember { mutableStateOf<PreviewView?>(null) }
    var previewBounds by remember { mutableStateOf(IntSize.Zero) }
    var previewWindowBounds by remember { mutableStateOf(androidx.compose.ui.geometry.Rect.Zero) }
    var frozenPreview by remember { mutableStateOf<android.graphics.Bitmap?>(null) }

    var torchEnabled by remember { mutableStateOf(false) }
    // This local handoff is set before navigation, so CameraX and its controls
    // cannot share a frame with the Recognition processing scene.
    var handoffImage by remember { mutableStateOf<SelectedImage?>(null) }

    val cameraController = remember(context) {
        LifecycleCameraController(context).apply {
            cameraSelector = CameraSelector.DEFAULT_BACK_CAMERA
            setEnabledUseCases(CameraController.IMAGE_CAPTURE)
            setPinchToZoomEnabled(true)
        }
    }

    DisposableEffect(cameraController, lifecycleOwner) {
        val observer = Observer<ZoomState> { state ->
            zoomRatio = state?.zoomRatio ?: 1f
            CaptureNavigationTransition.log("ZOOM", "zoom_ratio=$zoomRatio min_zoom=${state?.minZoomRatio} max_zoom=${state?.maxZoomRatio}")
            minZoomRatio = state?.minZoomRatio ?: 1f
            maxZoomRatio = state?.maxZoomRatio ?: 1f
        }
        cameraController.zoomState.observe(lifecycleOwner, observer)
        onDispose { cameraController.zoomState.removeObserver(observer) }
    }

    // R24.1 F05: Keep torchEnabled synchronized with the real CameraX hardware TorchState
    // across toggles, failed requests, system changes, and camera re-entries.
    DisposableEffect(cameraController, lifecycleOwner, cameraBound) {
        val info = cameraController.cameraInfo
        if (!cameraBound || info == null) {
            torchEnabled = false
            return@DisposableEffect onDispose { }
        }
        val liveTorch = info.torchState
        torchEnabled = liveTorch.value == TorchState.ON
        val torchObserver = Observer<Int> { state ->
            val isOn = state == TorchState.ON
            torchEnabled = isOn
            com.yujian.ai.ui.recognition.v3.WaterDiagnostics.logFlashFeedback(
                pressed = false,
                torchRealState = isOn,
                enabled = !galleryBusy && cameraBound && info.hasFlashUnit(),
                hasFlashUnit = info.hasFlashUnit(),
            )
        }
        liveTorch.observe(lifecycleOwner, torchObserver)
        onDispose { liveTorch.removeObserver(torchObserver) }
    }

    fun imageCaptureInstanceReady(): Boolean = imageCaptureReady && runCatching {
        cameraController.isImageCaptureEnabled && cameraController.cameraInfo != null
    }.getOrDefault(false)

    fun cameraCanCapture(): Boolean =
        currentEntry && hasCameraPermission && cameraBound && previewStreaming && imageCaptureInstanceReady()

    fun syncCaptureState() {
        if (captureState == RecognitionCameraCaptureState.CAPTURING ||
            captureState == RecognitionCameraCaptureState.SUCCESS
        ) {
            return
        }
        captureState = when {
            cameraCanCapture() && captureState == RecognitionCameraCaptureState.ERROR ->
                RecognitionCameraCaptureState.ERROR
            cameraCanCapture() -> RecognitionCameraCaptureState.READY
            else -> RecognitionCameraCaptureState.INITIALIZING
        }
    }

    DisposableEffect(view) {
        val activity = view.context as? Activity
        if (activity == null) {
            onDispose { }
        } else {
            val controller = WindowCompat.getInsetsController(activity.window, view)
            controller.isAppearanceLightStatusBars = true
            controller.isAppearanceLightNavigationBars = true
            onDispose {
                controller.isAppearanceLightStatusBars = true
                controller.isAppearanceLightNavigationBars = true
            }
        }
    }

    // A permission may be granted in Settings while this destination is stopped.
    DisposableEffect(lifecycleOwner, currentEntry) {
        val observer = androidx.lifecycle.LifecycleEventObserver { _, event ->
            if (currentEntry && event == androidx.lifecycle.Lifecycle.Event.ON_RESUME) {
                val granted = ContextCompat.checkSelfPermission(context, Manifest.permission.CAMERA) ==
                    PackageManager.PERMISSION_GRANTED
                if (granted && !hasCameraPermission && error == CameraPermissionHint) error = null
                hasCameraPermission = granted
                if (granted) cameraSettingsRequired = false
            }
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose { lifecycleOwner.lifecycle.removeObserver(observer) }
    }

    val cameraActive = currentEntry && hasCameraPermission
    DisposableEffect(cameraController, lifecycleOwner, cameraActive, cameraRetry) {
        val binding = cameraBindings.claim(cameraActive) { cameraController.unbind() }
        cameraBound = false
        imageCaptureReady = false
        previewStreaming = false
        captureState = RecognitionCameraCaptureState.INITIALIZING
        if (binding != null) {
            val initializationFuture = cameraController.getInitializationFuture()
            initializationFuture.addListener(
                {
                    if (!binding.active) return@addListener
                    val initialized = runCatching {
                        initializationFuture.get()
                        CaptureNavigationTransition.log("PROVIDER_READY", "camera_provider_ready_ms=${android.os.SystemClock.uptimeMillis()}")
                        true
                    }.getOrElse { initializationError ->
                        Log.e(
                            RecognitionCameraCaptureTag,
                            "event=camera_initialization_failed " +
                                "cause_class=${diagnosticValue(initializationError::class.simpleName)} " +
                                "cause_message=${diagnosticValue(initializationError.message)}",
                        )
                        false
                    }
                    imageCaptureReady = initialized && runCatching {
                        cameraController.isImageCaptureEnabled
                    }.getOrDefault(false)
                    if (!imageCaptureReady) {
                        captureState = RecognitionCameraCaptureState.ERROR
                        error = CameraUnavailableHint
                    } else {
                        syncCaptureState()
                    }
                },
                ContextCompat.getMainExecutor(context),
            )
            runCatching {
                cameraController.bindToLifecycle(lifecycleOwner)
                cameraBound = true
                CaptureNavigationTransition.log("USECASES_BOUND", "camera_bind_ms=${android.os.SystemClock.uptimeMillis()}")
                syncCaptureState()
            }
                .onSuccess {
                    logCapture(
                        "camera-bind",
                        "camera_provider_bound",
                        "bound=true lifecycle_state=${lifecycleOwner.lifecycle.currentState.name}",
                    )
                }
                .onFailure { bindError ->
                    cameraBound = false
                    captureState = RecognitionCameraCaptureState.ERROR
                    error = CameraUnavailableHint
                    Log.e(
                        RecognitionCameraCaptureTag,
                        "event=camera_bind_failed " +
                            "cause_class=${diagnosticValue(bindError::class.simpleName)} " +
                            "cause_message=${diagnosticValue(bindError.message)}",
                    )
                }
        }
        onDispose {
            logCapture(
                activeCapture?.id ?: "camera-controller",
                "camera_controller_dispose",
                "camera_provider_bound=$cameraBound preview_attached=${previewView?.isAttachedToWindow == true} " +
                    "capture_state=${captureState.name} " +
                    "active_capture_request_id=${diagnosticValue(activeCapture?.id)} " +
                    "teardown_during_capture=${captureState == RecognitionCameraCaptureState.CAPTURING && activeCapture != null}",
            )
            activeCapture?.retire()
            activeCapture = null
            binding?.close()
        }
    }

    DisposableEffect(previewView, lifecycleOwner) {
        val currentPreview = previewView
        if (currentPreview == null) {
            onDispose { }
        } else {
            fun logSurfaceState(attached: Boolean) {
                logCapture(
                    activeCapture?.id ?: "camera-preview",
                    "capture_surface_state",
                    "preview_attached=$attached controller_attached=${currentPreview.controller === cameraController} " +
                        "capture_state=${captureState.name} " +
                        "active_capture_request_id=${diagnosticValue(activeCapture?.id)} " +
                        "lifecycle_state=${lifecycleOwner.lifecycle.currentState.name}",
                )
            }
            val attachListener = object : android.view.View.OnAttachStateChangeListener {
                override fun onViewAttachedToWindow(view: android.view.View) = logSurfaceState(true)
                override fun onViewDetachedFromWindow(view: android.view.View) = logSurfaceState(false)
            }
            currentPreview.addOnAttachStateChangeListener(attachListener)
            if (currentPreview.isAttachedToWindow) logSurfaceState(true)
            val observer = Observer<PreviewView.StreamState> { streamState ->
                previewStreaming = streamState == PreviewView.StreamState.STREAMING
                if (previewStreaming) CaptureNavigationTransition.log("PREVIEW_STREAMING", "preview_streaming_ms=${android.os.SystemClock.uptimeMillis()}")
                logCapture(
                    "preview-state",
                    "preview_stream_state",
                    "state=${streamState.name} camera_provider_bound=$cameraBound " +
                        "image_capture_ready=${imageCaptureInstanceReady()}",
                )
                syncCaptureState()
            }
            currentPreview.previewStreamState.observe(lifecycleOwner, observer)
            onDispose {
                currentPreview.previewStreamState.removeObserver(observer)
                currentPreview.removeOnAttachStateChangeListener(attachListener)
            }
        }
    }

    val permissionLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.RequestPermission(),
    ) { granted ->
        hasCameraPermission = granted
        cameraSettingsRequired = !granted && context.findActivity()?.let {
            !it.shouldShowRequestPermissionRationale(Manifest.permission.CAMERA)
        } == true
        if (!granted) {
            error = CameraPermissionHint
        } else {
            error = null
        }
    }

    PreloadCrystal()
    val galleryLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.PickVisualMedia(),
    ) { uri ->
        galleryAutoOpenPending = false
        earlyPhoto = null
        if (uri == null) {
            GalleryLight.abandon()
            if (replacement && autoOpenGallery && currentEntry) onBack()
            com.yujian.ai.ui.home.ShutterWaterWaveController.reset()
            galleryBusy = false
            return@rememberLauncherForActivityResult
        }
        val galleryAt = android.os.SystemClock.uptimeMillis()
        com.yujian.ai.ui.home.ShutterWaterWaveController.trigger(
            source = com.yujian.ai.ui.home.ShutterWaterWaveOrigin.GALLERY_PICK,
            nowMs = galleryAt,
            reduceMotion = reduceMotion,
        )
        com.yujian.ai.ui.home.ShutterWaterWaveController.setWaiting(true)
        com.yujian.ai.ui.recognition.v3.V131.input("gallery")
        GalleryLight.returned(lifecycleOwner.lifecycle.currentState.isAtLeast(androidx.lifecycle.Lifecycle.State.RESUMED))
        if (com.yujian.ai.BuildConfig.DEBUG) android.util.Log.d(
            "YJImport", "stage=callback at=$galleryAt",
        )
        galleryBusy = true
        scope.launch {
            error = null
            runCatching {
                val (result, ready) = GalleryLight.importGallery(
                    viewport = { currentView },
                    display = { earlyPhoto = it },
                ) { onUpright ->
                    RecognitionImageStore.normalize(context, uri, "gallery", onUpright)
                }
                still = ready
                if (com.yujian.ai.BuildConfig.DEBUG) android.util.Log.d(
                    "YJImport", "stage=navigate at=${android.os.SystemClock.uptimeMillis()}",
                )
                result
            }.onSuccess { selected ->
                // Commit the new normalized bitmap before navigation. The
                // camera/previous selection must never leak into the first
                // Recognition frame.
                handoffImage = selected
                onImageReady(selected)
            }.onFailure {
                if (it is kotlinx.coroutines.CancellationException) throw it
                com.yujian.ai.ui.home.ShutterWaterWaveController.reset()
                error = GalleryImageFailureHint
            }
            earlyPhoto = null
            galleryBusy = false
        }
    }

    fun openGallery() {
        CaptureNavigationTransition.pressedAt = null
        if (!galleryBusy && (!captureHandoffActive || autoOpenGallery) && captureState != RecognitionCameraCaptureState.CAPTURING) {
            GalleryLight.launch()
            galleryBusy = true
            error = null
            runCatching {
                galleryLauncher.launch(
                    PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly),
                )
            }
                .onFailure {
                    galleryBusy = false
                    com.yujian.ai.ui.home.ShutterWaterWaveController.reset()
                    error = GalleryUnavailableHint
                }
        }
    }

    fun capture() {
        val requestId = "cap_${UUID.randomUUID()}"
        val captureButtonEnabled = !galleryBusy && cameraCanCapture() &&
            RecognitionCameraCaptureContract.canStartCapture(captureState)
        if (!hasCameraPermission) {
            logCapture(requestId, "capture_blocked", "reason=permission_denied capture_button_enabled=false")
            if (!permissionRequested) {
                permissionRequested = true
                permissionLauncher.launch(Manifest.permission.CAMERA)
            } else {
                error = "请在系统设置中开启相机权限，或改用相册选择"
            }
            return
        }
        if (galleryBusy || captureState == RecognitionCameraCaptureState.CAPTURING) {
            logCapture(requestId, "capture_blocked", "reason=already_in_flight capture_button_enabled=false")
            return
        }
        val capturingState = RecognitionCameraCaptureContract.beginCapture(captureState)
        if (!captureButtonEnabled || capturingState == null) {
            logCapture(
                requestId,
                "capture_blocked",
                "reason=not_ready camera_provider_bound=$cameraBound " +
                    "preview_bound=$previewStreaming " +
                    "image_capture_ready=${imageCaptureInstanceReady()} " +
                    "lifecycle_state=${lifecycleOwner.lifecycle.currentState.name} " +
                    "capture_state=${captureState.name} capture_button_enabled=false",
            )
            error = CameraUnavailableHint
            return
        }
        val measuredPreview = previewWindowBounds
        val transform = previewView?.outputTransform
        val shutterZoom = zoomRatio
        if (com.yujian.ai.BuildConfig.DEBUG) {
            val displayRotation = previewView?.display?.rotation
            val cameraInfo = cameraController.cameraInfo
            val relativeRotation = displayRotation?.let { cameraInfo?.getSensorRotationDegrees(it) }
            logCapture(requestId, "shutter_geometry",
                "displaySurfaceRotation=$displayRotation sensorDegrees=${cameraInfo?.sensorRotationDegrees} " +
                    "relativeDegrees=$relativeRotation viewport=$measuredPreview zoom=$shutterZoom " +
                    "previewTransform=${transform != null}")
        }
        val previewBox = measuredPreview.translate(-captureRootOrigin)
        val presentation = CapturePresentation(
            measuredPreview.left, measuredPreview.top, measuredPreview.right, measuredPreview.bottom,
            captureTarget.x, captureTarget.y, shutterDiameterPx,
        )
        frozenPreview = previewView?.bitmap
        captureState = capturingState
        error = null
        val targetResult = runCatching { RecognitionImageStore.createCameraTarget(context) }
        if (targetResult.isFailure) {
            captureState = RecognitionCameraCaptureContract.completeError()
            Log.e(
                RecognitionCameraCaptureTag,
                "request=$requestId event=target_create_failed " +
                    "cause_class=${diagnosticValue(targetResult.exceptionOrNull()?.let { it::class.simpleName })} " +
                    "cause_message=${diagnosticValue(targetResult.exceptionOrNull()?.message)}",
            )
            error = CameraStartFailureHint
            return
        }
        val target = targetResult.getOrThrow()
        val request = CaptureRequest(requestId)
        activeCapture = request
        val deadline = scope.launch {
            delay(CaptureRequest.CALLBACK_TIMEOUT_MS)
            if (activeCapture !== request || !request.retire()) return@launch
            activeCapture = null
            frozenPreview = null
            captureState = RecognitionCameraCaptureContract.completeError()
            com.yujian.ai.ui.home.ShutterWaterWaveController.reset()
            error = CameraCaptureFailureHint
            logCapture(request.id, "terminal_callback", "result=timeout")
            // Closing the stalled binding also asks CameraX to drop the old capture.
            cameraRetry += 1
        }
        fun claimCallback(): Boolean {
            deadline.cancel()
            if (request.complete()) {
                activeCapture = null
                return true
            }
            // A late callback owns only its own temporary output. A duplicate after
            // success must not delete a photo that decoding may still be reading.
            if (request.retired) target.file.delete()
            return false
        }
        logCapture(
            requestId,
            "before_capture",
            "camera_provider_bound=$cameraBound preview_bound=$previewStreaming " +
                "image_capture_instance_ready=${imageCaptureInstanceReady()} " +
                "camera_controller_alive=${runCatching { cameraController.cameraInfo != null }.getOrDefault(false)} " +
                "preview_view_attached=${previewView?.isAttachedToWindow == true} " +
                "preview_attached=${previewView?.isAttachedToWindow == true} " +
                "controller_attached=${previewView?.controller === cameraController} " +
                "lifecycle_state=${lifecycleOwner.lifecycle.currentState.name} " +
                "capture_state=${captureState.name} " +
                "capture_button_enabled=false output_target_type=file " +
                "output_file=${diagnosticValue(target.file.absolutePath)} " +
                "output_uri_type=${diagnosticValue(target.uri.scheme)} " +
                "parent_directory_exists=${target.file.parentFile?.isDirectory == true} " +
                "parent_directory_writable=${target.file.parentFile?.canWrite() == true}",
        )
        try {
            // CameraX writes directly to the app-private cache file. The
            // FileProvider URI remains available for gallery/test handoffs but
            // is not used as the still-image output target.
            val output = ImageCapture.OutputFileOptions.Builder(target.file).build()
            cameraController.takePicture(
                output,
                ContextCompat.getMainExecutor(context),
                object : ImageCapture.OnImageSavedCallback {
                    override fun onImageSaved(result: ImageCapture.OutputFileResults) {
                        if (!claimCallback()) return
                        val captureTimestampEpochMs = System.currentTimeMillis()
                        logCapture(
                            requestId,
                            "terminal_callback",
                            "result=onImageSaved capture_state=${captureState.name} " +
                                "camera_provider_bound=$cameraBound " +
                                "camera_controller_alive=${runCatching { cameraController.cameraInfo != null }.getOrDefault(false)} " +
                                "preview_view_attached=${previewView?.isAttachedToWindow == true} " +
                                "preview_attached=${previewView?.isAttachedToWindow == true} " +
                                "controller_attached=${previewView?.controller === cameraController}",
                        )
                        logCapture(
                            requestId,
                            "on_image_saved",
                            "reached=true saved_uri=${diagnosticValue(result.savedUri)} " +
                                "file_exists=${target.file.exists()} file_bytes=${target.file.length()} " +
                                "decode_attempted=true camera_provider_bound=$cameraBound " +
                                "camera_controller_alive=${runCatching { cameraController.cameraInfo != null }.getOrDefault(false)} " +
                                "preview_view_attached=${previewView?.isAttachedToWindow == true}",
                        )
                        scope.launch {
                            try {
                                val fileExists = target.file.exists()
                                val fileBytes = target.file.length()
                                val upright = GalleryLight.UprightWork(this, currentView)
                                com.yujian.ai.ui.recognition.v3.V131.input("camera")
                                val normalized = runCatching {
                                    check(fileExists && fileBytes > 0L) {
                                        "没有读取到拍照内容，请重新拍摄"
                                    }
                                    val measured = previewBounds
                                    check(measured.width > 0 && measured.height > 0) {
                                        "相机取景区域尚未准备好"
                                    }
                                    RecognitionImageStore.normalizeCameraFileWithDetails(
                                        context, target.file,
                                        captureTimestampEpochMs, onUpright = upright::start,
                                    )
                                }
                                val details = normalized.getOrNull()
                                val selectedFile = details?.selectedImage?.filePath?.let(::File)
                                val outputEvidence = RecognitionCameraCaptureOutput(
                                    callbackSucceeded = true,
                                    fileExists = fileExists,
                                    fileBytes = fileBytes,
                                    decodedWidth = details?.decodedWidth ?: 0,
                                    decodedHeight = details?.decodedHeight ?: 0,
                                    selectedImageCreated = details != null &&
                                        selectedFile?.let { it.exists() && it.length() > 0L } == true,
                                )
                                captureState = RecognitionCameraCaptureContract.completeCapture(outputEvidence)
                                if (outputEvidence.isValid && details != null) {
                                    logCapture(
                                        requestId,
                                        "decode_result",
                                        "decode_success=true decoded_width=${details.decodedWidth} " +
                                            "decoded_height=${details.decodedHeight} rotation_degrees=${details.rotationDegrees} " +
                                            "preview_width=${previewBounds.width} preview_height=${previewBounds.height} " +
                                            "jpeg_ratio=${details.decodedWidth.toFloat() / details.decodedHeight} " +
                                            "selected_image_created=true",
                                    )
                                    val presentedImage = details.selectedImage.copy(capturePresentation = presentation)
                                    // FileTransformFactory maps the actual saved crop (including CameraX
                                    // ViewPort, sensor rotation and zoom) into the preview's local pixels.
                                    val mapped = withContext(Dispatchers.IO) {
                                        transform?.let { preview ->
                                            runCatching {
                                                val file = FileTransformFactory().apply { isUsingExifOrientation = true }
                                                    .getOutputTransform(target.file)
                                                val crop = android.graphics.RectF(0f,0f,
                                                    details.uprightFileWidth.toFloat(),details.uprightFileHeight.toFloat())
                                                val mapping = CoordinateTransform(file, preview)
                                                if (com.yujian.ai.BuildConfig.DEBUG) {
                                                    // Three corners retain rotation and reflection lost by mapRect.
                                                    val corners = floatArrayOf(0f, 0f, crop.right, 0f, 0f, crop.bottom)
                                                    mapping.mapPoints(corners)
                                                    logCapture(requestId, "file_transform",
                                                        "uprightToPreviewTL_TR_BL=${corners.contentToString()}")
                                                }
                                                mapping.mapRect(crop)
                                                androidx.compose.ui.geometry.Rect(crop.left,crop.top,crop.right,crop.bottom)
                                                    .takeIf { it.isFinite && !it.isEmpty }
                                            }.getOrNull()
                                        }
                                    }
                                    val aligned = mapped?.translate(previewBox.topLeft) ?: previewBox
                                    val aspect = presentedImage.bitmap.width.toFloat()/presentedImage.bitmap.height
                                    val width = if (mapped != null) aligned.width else minOf(aligned.width,aligned.height*aspect)
                                    val initialPhoto = androidx.compose.ui.geometry.Rect(
                                        aligned.center - Offset(width/2,width/aspect/2),
                                        aligned.center + Offset(width/2,width/aspect/2))
                                    if (com.yujian.ai.BuildConfig.DEBUG) {
                                        val exif = presentedImage.sourceExifOrientation
                                        val w = details.uprightFileWidth
                                        val h = details.uprightFileHeight
                                        val jpeg = if (exif in 5..8) "${h}x$w" else "${w}x$h"
                                        logCapture(requestId, "file_geometry",
                                            "jpeg=$jpeg exif=$exif mirrored=${exif in setOf(2, 4, 5, 7)} " +
                                                "upright=${w}x$h initialPhoto=$initialPhoto " +
                                                "source=${if (mapped == null) "preview_fallback" else "file_transform"}")
                                    }
                                    logCapture(requestId, "viewport", "fileCrop=$mapped rotation=${details.rotationDegrees} zoom=$shutterZoom")
                                    still = upright.finish(presentedImage,currentView)
                                    handoffImage = presentedImage
                                    logCapture(requestId, "capture_presentation", "preview=$measuredPreview shutter=$captureTarget image=${presentedImage.imageId} sha256=${presentedImage.photoSha256}")
                                    runCatching { onImageReady(presentedImage) }
                                        .onSuccess {
                                            logCapture(requestId, "recognition_navigation", "started=true")
                                        }
                                        .onFailure { navigationError ->
                                            captureState = RecognitionCameraCaptureContract.completeError()
                                            error = CameraImageFailureHint
                                            Log.e(
                                                RecognitionCameraCaptureTag,
                                                "request=$requestId event=recognition_navigation " +
                                                    "started=false cause_class=${diagnosticValue(navigationError::class.simpleName)} " +
                                                    "cause_message=${diagnosticValue(navigationError.message)}",
                                            )
                                        }
                                } else {
                                    val decodeError = normalized.exceptionOrNull()
                                    Log.e(
                                        RecognitionCameraCaptureTag,
                                        "request=$requestId event=decode_result " +
                                            "decode_attempted=true decode_success=false " +
                                            "decoded_width=0 decoded_height=0 " +
                                            "selected_image_created=false " +
                                            "cause_class=${diagnosticValue(decodeError?.let { it::class.simpleName })} " +
                                            "cause_message=${diagnosticValue(decodeError?.message)}",
                                    )
                                    error = CameraImageFailureHint
                                }
                            } finally {
                                val cleanupSucceeded = !target.file.exists() || target.file.delete()
                                logCapture(
                                    requestId,
                                    "post_capture",
                                    "temporary_file_cleanup=$cleanupSucceeded " +
                                        "camera_state_after_callback=${captureState.name} " +
                                        "camera_provider_bound=$cameraBound preview_bound=$previewStreaming",
                                )
                            }
                        }
                    }

                    override fun onError(exception: ImageCaptureException) {
                        if (!claimCallback()) return
                        val cause = exception.cause
                        logCapture(
                            requestId,
                            "terminal_callback",
                            "result=onError capture_state=${captureState.name} " +
                                "camera_provider_bound=$cameraBound preview_streaming=$previewStreaming " +
                                "image_capture_ready=${imageCaptureInstanceReady()} " +
                                "preview_attached=${previewView?.isAttachedToWindow == true} " +
                                "controller_attached=${previewView?.controller === cameraController} " +
                                "lifecycle_state=${lifecycleOwner.lifecycle.currentState.name}",
                        )
                        val outputFileExists = target.file.exists()
                        val outputFileBytes = target.file.length()
                        val cleanupSucceeded = !target.file.exists() || target.file.delete()
                        val cameraReadyForRetry = cameraCanCapture()
                        captureState = RecognitionCameraCaptureContract.completeError()
                        if (!cameraReadyForRetry) cameraRetry += 1
                        Log.e(
                            RecognitionCameraCaptureTag,
                            "request=$requestId event=error " +
                                "image_capture_error=${diagnosticValue(exception.imageCaptureError)} " +
                                "message=${diagnosticValue(exception.message)} " +
                                "cause_class=${diagnosticValue(cause?.let { it::class.simpleName })} " +
                                "cause_message=${diagnosticValue(cause?.message)} " +
                                "camera_provider_bound=$cameraBound " +
                                "camera_controller_alive=${runCatching { cameraController.cameraInfo != null }.getOrDefault(false)} " +
                                "preview_view_attached=${previewView?.isAttachedToWindow == true} " +
                                "preview_attached=${previewView?.isAttachedToWindow == true} " +
                                "controller_attached=${previewView?.controller === cameraController} " +
                                "camera_ready_for_retry=$cameraReadyForRetry " +
                                "camera_rebind_requested=${!cameraReadyForRetry} " +
                                "output_file_exists=$outputFileExists output_file_bytes=$outputFileBytes " +
                                "temporary_file_cleanup=$cleanupSucceeded",
                        )
                        com.yujian.ai.ui.home.ShutterWaterWaveController.reset()
                        error = CameraCaptureFailureHint
                    }
                },
            )
        } catch (captureError: Exception) {
            if (!claimCallback()) return
            val cleanupSucceeded = !target.file.exists() || target.file.delete()
            logCapture(
                requestId,
                "terminal_callback",
                "result=takePictureThrow capture_state=${captureState.name} " +
                    "preview_attached=${previewView?.isAttachedToWindow == true} " +
                    "controller_attached=${previewView?.controller === cameraController}",
            )
            val cameraReadyForRetry = cameraCanCapture()
            captureState = RecognitionCameraCaptureContract.completeError()
            if (!cameraReadyForRetry) cameraRetry += 1
            Log.e(
                RecognitionCameraCaptureTag,
                "request=$requestId event=take_picture_throw " +
                    "cause_class=${diagnosticValue(captureError::class.simpleName)} " +
                    "cause_message=${diagnosticValue(captureError.message)} " +
                    "camera_ready_for_retry=$cameraReadyForRetry " +
                    "camera_rebind_requested=${!cameraReadyForRetry} " +
                    "temporary_file_cleanup=$cleanupSucceeded",
            )
            com.yujian.ai.ui.home.ShutterWaterWaveController.reset()
            error = CameraStartFailureHint
        }
    }

    LaunchedEffect(captureResetToken) {
        // Re-entering Capture after a result must restore a live camera preview,
        // never the last photo that was handed to Processing.
        handoffImage = null
        frozenPreview = null
        earlyPhoto = null
        galleryBusy = false
        error = null
        com.yujian.ai.ui.home.ShutterWaterWaveController.setWaiting(false)
    }

    LaunchedEffect(autoOpenGallery, captureResetToken, currentEntry) {
        if (!currentEntry) return@LaunchedEffect
        if (autoOpenGallery) {
            // A restored entry may still have the system picker on top. Consume
            // this request before launch, even if the user cancels or rotates.
            if (!galleryAutoOpenPending) return@LaunchedEffect
            galleryAutoOpenPending = false
            openGallery()
        } else if (!hasCameraPermission && !permissionRequested) {
            // Home already asked on the shutter press. After a denial leave
            // the gallery available and wait for an explicit camera retry.
            error = CameraPermissionHint
        }
    }

    BackHandler(enabled = currentEntry && !galleryBusy && captureState != RecognitionCameraCaptureState.CAPTURING) { exitCamera() }
    BackHandler(enabled = captureState == RecognitionCameraCaptureState.CAPTURING) {
        // Keep the bound CameraX surface alive until the request has a terminal result.
    }

    BoxWithConstraints(Modifier.fillMaxSize().graphicsLayer { alpha = if (exiting && !CaptureNavigationTransition.active.value) 0f else CaptureNavigationTransition.cameraAlpha() }.onGloballyPositioned {
        rootSize = it.size
        captureRootOrigin = it.boundsInWindow().topLeft
    }) {
        val homeCenter = CaptureNavigationTransition.homeCenter
        val hasHomeCenter = homeCenter.x.isFinite() && homeCenter.y.isFinite()
        val shutterDiameter = if (hasHomeCenter) CaptureNavigationTransition.homeDiameterDp.dp
            else R212CrystalSpec.standardBoxDiameter(maxWidth.value, maxHeight.value).dp
        val cameraDensity = LocalDensity.current
        val viewportWidth = with(cameraDensity) { maxWidth.toPx() }
        val viewportHeight = with(cameraDensity) { maxHeight.toPx() }
        val fontScale = cameraDensity.fontScale
        val panelContentHeight = if (maxHeight < 560.dp) 150.dp else 166.dp
        val defaultControlBottom = safeInsets.calculateBottomPadding() + (panelContentHeight - shutterDiameter) / 2f
        val hasHomeAnchor = hasHomeCenter
        val anchoredControlBottom = if (hasHomeAnchor) {
            val localHomeCenterY = homeCenter.y - captureRootOrigin.y
            with(cameraDensity) { (maxHeight.toPx() - localHomeCenterY - shutterDiameter.toPx() / 2f).toDp() }
        } else defaultControlBottom
        val panelControlBottom = if (hasHomeAnchor && anchoredControlBottom > 0.dp) anchoredControlBottom else defaultControlBottom
        val unit = minOf(maxWidth.value / 420f, maxHeight.value / 935f)
        val panelHeight = maxOf(panelControlBottom + shutterDiameter + 8.dp, (215f * unit).dp)
        val cameraAreaHeight = maxHeight - panelHeight
        val cameraAreaHeightPx = with(cameraDensity) { cameraAreaHeight.toPx() }.coerceIn(0f, viewportHeight)
        val waterPlatesVersion by com.yujian.ai.ui.recognition.v3.AquaWater.platesVersionFlow.collectAsState()
        val previewSeamPx = if (previewWindowBounds.bottom > captureRootOrigin.y) {
            (previewWindowBounds.bottom - captureRootOrigin.y).coerceIn(0f, viewportHeight)
        } else {
            cameraAreaHeightPx
        }
        CaptureFrostedBackground(Modifier.fillMaxSize(), seamYPx = previewSeamPx)
        val headerGap = if (maxHeight < 640.dp) 4.dp else 15.dp
        val headerBottom = if (headerBottomPx > 0f) with(cameraDensity) { headerBottomPx.toDp() }
            else safeInsets.calculateTopPadding() + 8.dp + (48f * fontScale).dp + headerGap
        val zoomBottomOffset = (53f * unit).dp
        val guideTop = maxOf((203f * unit).dp, headerBottom)
        val guideHeight = minOf((337f * unit).dp, cameraAreaHeight - zoomBottomOffset - 48.dp - guideTop).coerceAtLeast(1.dp)
        val panelInk = Color(0xFF064D53)
        val cameraInk = if (hasCameraPermission) Color.White else panelInk
        val layoutDirection = LocalLayoutDirection.current
        val captureControlsPlacement = remember(maxWidth, safeInsets, layoutDirection) {
            RecognitionCameraControlsGeometry.resolve(
                viewportWidthDp = maxWidth.value,
                galleryWidthDp = 54f,
                rightSafeInsetDp = safeInsets.calculateRightPadding(layoutDirection).value,
                bottomSafeInsetDp = safeInsets.calculateBottomPadding().value,
            )
        }

        val displayedPhoto = handoffImage
        // CameraX reports SUCCESS before file mapping and plate preparation finish.
        // Keep the exact shutter frame until the upright image can replace it atomically.
        val frozen = if (displayedPhoto == null && !galleryBusy &&
            (captureState == RecognitionCameraCaptureState.CAPTURING ||
                captureState == RecognitionCameraCaptureState.SUCCESS)) frozenPreview else null
        if (displayedPhoto != null) {
            still?.let { prepared ->
                com.yujian.ai.ui.recognition.v3.UprightStill(displayedPhoto.bitmap,prepared)
            }
        } else if (galleryBusy) {
            earlyPhoto?.Draw(currentView)
        } else if (cameraActive) {
            AndroidView(
                factory = { context ->
                    PreviewView(context).apply {
                        scaleType = PreviewView.ScaleType.FILL_CENTER
                        implementationMode = PreviewView.ImplementationMode.COMPATIBLE
                        controller = cameraController
                    }.also { previewView = it }
                },
                modifier = Modifier.fillMaxWidth().height(cameraAreaHeight)
                    .onGloballyPositioned { if (previewBounds != it.size) CaptureNavigationTransition.log("PREVIEW_ATTACHED", "size=${it.size}")
                        previewBounds = it.size; previewWindowBounds = it.boundsInWindow() }
                    .alpha(if (frozen == null) previewAlpha else 0f),
                update = {
                    previewView = it
                    it.controller = cameraController
                },
            )
        }


        if (frozen != null) FrozenCameraPreview(frozen, currentView)

        // R24.1 F01: Local feathered R20.5 calm water edge directly ABOVE PreviewView/FrozenPreview
        // and BELOW all interactive capture controls, strictly aligned to the measured preview seam.
        // Never touches PreviewView or JPEG capture output; no solid white band or full-screen haze.
        val cameraControlsVisible = handoffImage == null &&
            !galleryBusy &&
            !captureHandoffActive &&
            !exiting &&
            captureState != RecognitionCameraCaptureState.CAPTURING &&
            captureState != RecognitionCameraCaptureState.SUCCESS

        if (frozen == null && handoffImage == null && !galleryBusy && !exiting && captureState != RecognitionCameraCaptureState.SUCCESS) {
            Canvas(
                modifier = Modifier
                    .fillMaxSize()
                    .testTag("camera-seam-water-foreground"),
            ) {
                if (waterPlatesVersion >= 0 && previewSeamPx > 0.5f) {
                    val seamAlpha = if (hasCameraPermission) previewAlpha.coerceIn(0f, 1f) else 1f
                    com.yujian.ai.ui.recognition.v3.AquaWater.cameraSeamForeground(
                        scope = this,
                        seamYPx = previewSeamPx,
                        opacity = seamAlpha,
                    )
                }
            }
        }

        if (cameraControlsVisible) {
            if (hasCameraPermission) Box(Modifier.fillMaxWidth().height((185f * unit).dp)
                .background(Brush.verticalGradient(listOf(Color(0x8C002C3C), Color.Transparent))))
            IconButton(
                onClick = ::exitCamera,
                modifier = Modifier
                    .align(Alignment.TopStart)
                    .padding(top = safeInsets.calculateTopPadding(), start = 12.dp),
            ) {
                Icon(
                    imageVector = Icons.AutoMirrored.Filled.ArrowBack,
                    contentDescription = "返回",
                    tint = panelInk,
                    modifier = Modifier.size(32.dp).background(Color.White.copy(alpha = .65f), CircleShape)
                        .padding(5.dp),
                )
            }
            Column(
                Modifier.align(Alignment.TopCenter).padding(top = maxOf(safeInsets.calculateTopPadding(), (71f * unit - 14f).dp))
                    .onGloballyPositioned { headerBottomPx = it.boundsInWindow().bottom - captureRootOrigin.y },
                horizontalAlignment = Alignment.CenterHorizontally,
            ) {
                Text("拍照识鱼", color = cameraInk, fontSize = 22.sp, lineHeight = 28.sp, fontWeight = FontWeight.SemiBold)
                Spacer(Modifier.height((47f * unit - 24f).coerceAtLeast(4f).dp))
                Text("请将整条鱼放在取景框中央", color = cameraInk, fontSize = 14.sp, lineHeight = 20.sp)
            }
            Canvas(Modifier.align(Alignment.TopCenter).offset(y = guideTop).fillMaxWidth(394f / 420f).height(guideHeight).testTag("capture-composition-guide")) {
                val line = Path()
                val x = size.width; val y = size.height
                val arm = minOf((46 * unit).dp.toPx(), size.height / 3f); val radius = minOf((18 * unit).dp.toPx(), arm / 2f)
                line.moveTo(arm, 0f); line.lineTo(radius, 0f)
                line.quadraticTo(0f, 0f, 0f, radius); line.lineTo(0f, arm)
                line.moveTo(x - arm, 0f); line.lineTo(x - radius, 0f)
                line.quadraticTo(x, 0f, x, radius); line.lineTo(x, arm)
                line.moveTo(0f, y - arm); line.lineTo(0f, y - radius)
                line.quadraticTo(0f, y, radius, y); line.lineTo(arm, y)
                line.moveTo(x, y - arm); line.lineTo(x, y - radius)
                line.quadraticTo(x, y, x - radius, y); line.lineTo(x - arm, y)
                drawPath(line, Color(0xFFD8B36A).copy(alpha = .13f), style = Stroke(10.dp.toPx(), cap = androidx.compose.ui.graphics.StrokeCap.Round))
                drawPath(line, Color.White.copy(alpha = .95f), style = Stroke((4 * unit).dp.toPx(), cap = androidx.compose.ui.graphics.StrokeCap.Round))
            }
            if (hasCameraPermission) CaptureZoomDial(
                current = zoomRatio, minimum = minZoomRatio, maximum = maxZoomRatio,
                unit = unit,
                expanded = zoomDialExpanded,
                availableHeightDp = (cameraAreaHeight - zoomBottomOffset - headerBottom - 8.dp).value,
                onExpandedChange = { zoomDialExpanded = it },
                onZoom = { ratio ->
                    cameraController.setZoomRatio(ratio.coerceIn(minZoomRatio, maxZoomRatio))
                    CaptureNavigationTransition.log("ZOOM_REQUEST", "zoom_ratio=$ratio")
                },
                modifier = Modifier.align(Alignment.BottomCenter).padding(bottom = panelHeight + zoomBottomOffset),
            )
        }

        if (cameraControlsVisible && !galleryAutoOpenPending) {
            if (!hasCameraPermission) {
                // Keep the explanation with its action above the camera controls.
                // A fixed bottom offset intersects the larger empty-home shutter.
                Column(
                    modifier = Modifier.align(Alignment.Center).padding(horizontal = 24.dp),
                    horizontalAlignment = Alignment.CenterHorizontally,
                ) {
                    Text(
                        text = if (error == GalleryUnavailableHint || error == GalleryImageFailureHint) rfTitle(20)
                    else if (cameraSettingsRequired) rfTitle(15) + " · " + rfBody(15)
                    else rfTitle(14) + " · " + rfBody(14),
                        color = panelInk,
                        textAlign = TextAlign.Center,
                        fontSize = 14.sp,
                        lineHeight = 20.sp,
                    )
                    Spacer(Modifier.height(12.dp))
                    Button(onClick = {
                        if (cameraSettingsRequired) {
                            val intent = android.content.Intent(
                                android.provider.Settings.ACTION_APPLICATION_DETAILS_SETTINGS,
                                android.net.Uri.fromParts("package", context.packageName, null),
                            )
                            runCatching { context.startActivity(intent) }.onFailure {
                                error = "请在系统设置中开启相机权限，或改用相册选择"
                            }
                        } else {
                            permissionRequested = true
                            permissionLauncher.launch(Manifest.permission.CAMERA)
                        }
                    }) { Text(rfAction(if (cameraSettingsRequired) 15 else 14)) }
                }
            } else if (captureState == RecognitionCameraCaptureState.ERROR) {
                Button(
                    onClick = {
                        error = null
                        cameraRetry += 1
                    },
                    modifier = Modifier.align(Alignment.Center),
                ) { Text(rfAction(16)) }
            }
        }

        if (hasCameraPermission && cameraControlsVisible && !galleryBusy && error == null &&
            captureState == RecognitionCameraCaptureState.INITIALIZING) {
            Text(rfTitle(17),Modifier.align(Alignment.BottomCenter)
                .padding(bottom = safeInsets.calculateBottomPadding() + 132.dp),color=Color.White)
        }
        error?.takeIf { hasCameraPermission && cameraControlsVisible }?.let {
            val scene = when(it) {
                CameraCaptureFailureHint -> 18
                GalleryImageFailureHint, GalleryUnavailableHint -> 20
                CameraUnavailableHint, CameraStartFailureHint -> 16
                else -> 19
            }
            Text(
                text = rfTitle(scene) + " · " + rfBody(scene),
                color = Color.White,
                modifier = Modifier
                    .align(Alignment.BottomCenter)
                    .padding(bottom = safeInsets.calculateBottomPadding() + 132.dp),
            )
        }

        if (cameraControlsVisible) {
            Box(
                modifier = Modifier
                    .align(Alignment.BottomStart)
                    .padding(
                        start = 23.dp,
                        bottom = panelControlBottom + captureSideActionBottomOffset(shutterDiameter.value, 80f, 18f * fontScale).dp,
                    )
                    .size(80.dp)
                    .clickable(enabled = !galleryBusy, role = Role.Button, onClick = ::openGallery)
                    .testTag("recognition-camera-gallery")
                    .semantics { contentDescription = "从相册选择" },
                contentAlignment = Alignment.Center,
            ) {
                Column(
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.Center,
                ) {
                    Box(Modifier.size(44.dp).clip(RoundedCornerShape(8.dp))
                        .background(Color.White.copy(alpha = .28f)), contentAlignment = Alignment.Center) {
                        albumThumbnail?.let { thumbnail ->
                            Image(thumbnail.asImageBitmap(), null, Modifier.fillMaxSize(), contentScale = ContentScale.Crop)
                        } ?: Icon(Icons.Default.Collections, null, tint = panelInk, modifier = Modifier.size(24.dp))
                    }
                    Text(
                        text = "相册",
                        color = panelInk,
                        fontSize = 13.sp,
                        lineHeight = 18.sp,
                    )
                }
            }
            val hasFlashUnit = cameraController.cameraInfo?.hasFlashUnit() == true
            val flashEnabled = !galleryBusy && cameraBound && hasFlashUnit
            val flashInteractionSource = remember { MutableInteractionSource() }
            val flashPressed by flashInteractionSource.collectIsPressedAsState()
            LaunchedEffect(flashPressed, torchEnabled, flashEnabled, hasFlashUnit) {
                if (flashPressed) {
                    com.yujian.ai.ui.recognition.v3.WaterDiagnostics.logFlashFeedback(
                        pressed = true,
                        torchRealState = torchEnabled,
                        enabled = flashEnabled,
                        hasFlashUnit = hasFlashUnit,
                    )
                }
            }
            Box(
                modifier = Modifier
                    .align(Alignment.BottomEnd)
                    .padding(
                        end = 23.dp,
                        bottom = panelControlBottom + captureSideActionBottomOffset(shutterDiameter.value, 80f, 18f * fontScale).dp,
                    )
                    .size(80.dp)
                    .clickable(
                        interactionSource = flashInteractionSource,
                        indication = null,
                        enabled = flashEnabled,
                        role = Role.Button,
                    ) {
                        val targetOn = !torchEnabled
                        cameraController.enableTorch(targetOn).addListener({
                            val actualOn = cameraController.cameraInfo?.torchState?.value == TorchState.ON
                            torchEnabled = actualOn
                            CaptureNavigationTransition.log("FLASH", "flash_state=$actualOn requested=$targetOn")
                            com.yujian.ai.ui.recognition.v3.WaterDiagnostics.logFlashFeedback(
                                pressed = false,
                                torchRealState = actualOn,
                                enabled = flashEnabled,
                                hasFlashUnit = hasFlashUnit,
                            )
                        }, ContextCompat.getMainExecutor(context))
                    }
                    .testTag("recognition-camera-flash")
                    .semantics { contentDescription = "闪光灯" },
                contentAlignment = Alignment.Center,
            ) {
                Column(horizontalAlignment = Alignment.CenterHorizontally) {
                    Box(
                        Modifier
                            .size(46.dp)
                            .clip(CircleShape)
                            .indication(flashInteractionSource, ripple(bounded = true, color = Color.White))
                            .border(
                                width = 1.dp,
                                color = if (torchEnabled && hasFlashUnit) Color(0xCCFFE5A3) else Color.White.copy(alpha = .85f),
                                shape = CircleShape,
                            )
                            .background(
                                if (torchEnabled && hasFlashUnit) Color(0x38FFF1C9)
                                else Color.White.copy(alpha = if (flashPressed) .42f else .28f),
                            ),
                        contentAlignment = Alignment.Center,
                    ) {
                        Icon(
                            Icons.Default.FlashOn,
                            contentDescription = null,
                            tint = if (hasFlashUnit) {
                                if (torchEnabled) Color(0xFFB68A3D) else panelInk
                            } else {
                                panelInk.copy(alpha = .55f)
                            },
                            modifier = Modifier.size(22.dp),
                        )
                    }
                    Text("闪光灯", color = panelInk, fontSize = 13.sp, lineHeight = 18.sp)
                }
            }
        }

        // RC-02: Single unclipped full-viewport R24 fine ripple layer shared by camera shutter &
        // gallery pick on the ShutterWaterWaveController monotonic clock (zero square clip box).
        val cameraRippleState = com.yujian.ai.ui.home.ShutterWaterWaveController.state.value
        val cameraRippleWaiting = com.yujian.ai.ui.home.ShutterWaterWaveController.waitingMode.value
        val lens = com.yujian.ai.ui.home.r3WaterOwner(allowCameraPress = true)
        val showCameraRipple = !reduceMotion && !captureHandoffActive &&
            com.yujian.ai.ui.home.R3ShutterPulse.legacyAllowed(lens,
                com.yujian.ai.ui.home.ShutterWaterWaveController.elapsedMs.longValue, cameraRippleWaiting) &&
            shutterDiameterPx > 1f &&
            (cameraRippleState != com.yujian.ai.ui.home.ShutterWaterWaveState.IDLE ||
                cameraRippleWaiting ||
                galleryBusy ||
                handoffImage?.source == "gallery")
        if (showCameraRipple) {
            val rippleClockMs = androidx.compose.runtime.remember {
                androidx.compose.runtime.mutableLongStateOf(android.os.SystemClock.uptimeMillis())
            }
            androidx.compose.runtime.LaunchedEffect(cameraRippleState, cameraRippleWaiting, galleryBusy) {
                while (true) {
                    withFrameNanos {
                        val now = android.os.SystemClock.uptimeMillis()
                        com.yujian.ai.ui.home.ShutterWaterWaveController.tick(now)
                        rippleClockMs.longValue = now
                    }
                }
            }
            androidx.compose.foundation.Canvas(
                modifier = Modifier
                    .fillMaxSize()
                    .zIndex(9f),
            ) {
                val now = rippleClockMs.longValue
                val sample = com.yujian.ai.ui.home.ShutterWaterWaveController.fineRippleSample(
                    nowMs = now,
                    sMs = -1f,
                    idleWhenCalm = false,
                )
                if (sample.rings.isNotEmpty()) {
                    val anchor = androidx.compose.ui.geometry.Offset(
                        captureTarget.x - captureRootOrigin.x,
                        captureTarget.y - captureRootOrigin.y,
                    )
                    drawR24FineRipple(
                        center = anchor,
                        diameterPx = shutterDiameterPx,
                        sample = sample,
                    )
                }
            }
        }

        // V24-01 §3 / V8 G1: Keep the single shared crystal shutter mounted at the exact optical
        // center & diameter across live camera, capture freeze, gallery selection, and photo handoff.
        if (true) {
            Box(
                modifier = Modifier
                    .align(Alignment.BottomCenter)
                    .padding(bottom = panelControlBottom)
                    .size(shutterDiameter)
                    .zIndex(10f)
                    .testTag("recognition-camera-shutter")
                    .onGloballyPositioned {
                        captureTarget = it.boundsInWindow().center
                        shutterDiameterPx = it.size.width.toFloat()
                        val rootW = with(cameraDensity) { maxWidth.toPx() }.coerceAtLeast(1f)
                        val rootH = with(cameraDensity) { maxHeight.toPx() }.coerceAtLeast(1f)
                        com.yujian.ai.ui.recognition.v3.SharedShutterAnchor.publish(
                            normX = (captureTarget.x - captureRootOrigin.x) / rootW,
                            normY = (captureTarget.y - captureRootOrigin.y) / rootH,
                            diameterPx = shutterDiameterPx,
                        )
                        if (captureHandoffActive) {
                            CaptureNavigationTransition.cameraDiameterDp.value = shutterDiameter.value
                            CaptureNavigationTransition.cameraCenter.value = captureTarget
                        }
                    }
                    .alpha(if (captureHandoffActive) 0f else 1f),
                contentAlignment = Alignment.Center,
            ) {
                if (galleryBusy || handoffImage?.source == "gallery") {
                    GalleryCrystal(
                        viewportWidth = shutterDiameterPx.coerceAtLeast(1f),
                        viewportHeight = shutterDiameterPx.coerceAtLeast(1f),
                        cx = shutterDiameterPx * 0.5f,
                        cy = shutterDiameterPx * 0.5f,
                        drawRipple = false,
                    )
                } else YuJianCaptureButton(
                    onClick = {
                        if (shutterClickElapsed == null) scope.launch {
                            val pressedAt = android.os.SystemClock.uptimeMillis()
                            try {
                                CaptureNavigationTransition.pressedAt = pressedAt
                                com.yujian.ai.ui.home.ShutterWaterWaveController.trigger(
                                    source = com.yujian.ai.ui.home.ShutterWaterWaveOrigin.CAMERA_SHUTTER,
                                    nowMs = pressedAt,
                                    reduceMotion = reduceMotion,
                                )
                                shutterClickElapsed = 0L
                                capture()
                                while (android.os.SystemClock.uptimeMillis() - pressedAt < 240L) {
                                    shutterClickElapsed = android.os.SystemClock.uptimeMillis() - pressedAt
                                    withFrameNanos { }
                                }
                            } finally {
                                shutterClickElapsed = null
                            }
                        }
                    },
                    enabled = handoffImage == null && !galleryBusy && !captureHandoffActive &&
                        cameraCanCapture() && RecognitionCameraCaptureContract.canStartCapture(captureState),
                    contentDescription = "拍摄",
                    motionEnabled = true,
                    visualSize = shutterDiameter,
                    touchTargetSize = shutterDiameter,
                    cameraReady = true,
                    clickElapsedMs = shutterClickElapsed,
                    onCaptureHaptic = { if (shutterClickElapsed == null) com.yujian.ai.ui.home.captureClickHaptic(context, view) },
                    frozenVisual = true,
                    frozenVisualResource = YuJianCaptureButtonAssets.HOME_IDLE,
                )
            }
        }



    }
}
