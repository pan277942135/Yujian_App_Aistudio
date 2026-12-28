package com.yujian.ai.ui.recorddetail

import com.yujian.ai.ui.feedback.*
import android.Manifest
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.lifecycle.compose.LifecycleResumeEffect
import com.yujian.ai.catches.CatchMemoryMedia
import kotlinx.coroutines.CancellationException
import android.content.pm.PackageManager
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.camera.core.CameraSelector
import androidx.camera.view.CameraController
import androidx.camera.view.LifecycleCameraController
import androidx.camera.view.PreviewView
import androidx.camera.video.FileOutputOptions
import androidx.camera.video.Recording
import androidx.camera.video.VideoRecordEvent
import androidx.camera.view.video.AudioConfig
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.asPaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.ArrowBack
import androidx.compose.material.icons.rounded.CameraAlt
import androidx.compose.material.icons.rounded.Videocam
import androidx.compose.material3.Icon
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalLifecycleOwner
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.core.content.ContextCompat
import com.yujian.ai.catches.CatchLocalOverlayStore
import com.yujian.ai.ui.designsystem.color.YuJianColors
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.withFrameNanos
import com.yujian.ai.ui.designsystem.components.YuJianCaptureButton
import com.yujian.ai.ui.designsystem.components.YuJianCaptureButtonAssets
import com.yujian.ai.ui.designsystem.components.YuJianPrimaryButton
import com.yujian.ai.ui.designsystem.radius.YuJianRadius
import kotlinx.coroutines.launch
import java.io.File
import java.util.concurrent.Executor

enum class FishMemoryCaptureMode(val routeValue: String, val mimeType: String) {
    PHOTO("photo", "image/jpeg"),
    VIDEO("video", "video/mp4");

    companion object {
        fun fromRoute(value: String?): FishMemoryCaptureMode =
            entries.firstOrNull { it.routeValue == value } ?: PHOTO
    }
}

@Composable
fun FishMemoryCaptureScreen(
    recordId: String,
    initialMode: FishMemoryCaptureMode,
    store: CatchLocalOverlayStore,
    onBack: () -> Unit,
    onCaptured: suspend (File, String) -> Boolean,
) {
    val context = LocalContext.current
    val lifecycleOwner = LocalLifecycleOwner.current
    val executor: Executor = remember(context) { ContextCompat.getMainExecutor(context) }
    var mode by rememberSaveable(recordId) { mutableStateOf(initialMode) }
    var pendingPath by rememberSaveable(recordId) { mutableStateOf<String?>(null) }
    var pendingMime by rememberSaveable(recordId) { mutableStateOf<String?>(null) }
    var saving by remember(recordId) { mutableStateOf(false) }
    var shooting by remember(recordId) { mutableStateOf(false) }
    var active by remember(recordId) { mutableStateOf(true) }
    var requested by rememberSaveable(recordId) { mutableStateOf(false) }
    var cameraRetry by remember { mutableStateOf(0) }
    var cameraGranted by remember {
        mutableStateOf(ContextCompat.checkSelfPermission(context, Manifest.permission.CAMERA) == PackageManager.PERMISSION_GRANTED)
    }
    var audioGranted by remember {
        mutableStateOf(ContextCompat.checkSelfPermission(context, Manifest.permission.RECORD_AUDIO) == PackageManager.PERMISSION_GRANTED)
    }
    var cameraReady by remember { mutableStateOf(false) }
    var recordedSeconds by remember { mutableStateOf(0L) }
    var isRecording by remember { mutableStateOf(false) }
    var error by remember { mutableStateOf<String?>(null) }
    var recording by remember { mutableStateOf<Recording?>(null) }
    var photoPressElapsedMs by remember { mutableStateOf<Long?>(null) }
    val scope = rememberCoroutineScope()
    val cameraController = remember(context) {
        LifecycleCameraController(context).apply {
            cameraSelector = CameraSelector.DEFAULT_BACK_CAMERA
            setEnabledUseCases(CameraController.IMAGE_CAPTURE or CameraController.VIDEO_CAPTURE)
        }
    }
    fun refreshPermissions() {
        cameraGranted = ContextCompat.checkSelfPermission(context, Manifest.permission.CAMERA) == PackageManager.PERMISSION_GRANTED
        audioGranted = ContextCompat.checkSelfPermission(context, Manifest.permission.RECORD_AUDIO) == PackageManager.PERMISSION_GRANTED
    }
    val permissionLauncher = rememberLauncherForActivityResult(ActivityResultContracts.RequestMultiplePermissions()) {
        refreshPermissions()
        error = if (!cameraGranted) context.rfTitle(56) else null
    }
    LifecycleResumeEffect(recordId) {
        refreshPermissions()
        onPauseOrDispose { recording?.stop() }
    }
    DisposableEffect(recordId) {
        onDispose {
            active = false
            recording?.stop()
        }
    }
    LaunchedEffect(recordId) {
        if (!requested && pendingPath == null) {
            requested = true
            val permissions = buildList {
                if (!cameraGranted) add(Manifest.permission.CAMERA)
                if (mode == FishMemoryCaptureMode.VIDEO && !audioGranted) add(Manifest.permission.RECORD_AUDIO)
            }
            if (permissions.isNotEmpty()) permissionLauncher.launch(permissions.toTypedArray())
        }
    }

    val preview = pendingPath
    val mime = pendingMime
    DisposableEffect(cameraController, lifecycleOwner, cameraGranted, cameraRetry, preview) {
        var attached = true
        if (cameraGranted && preview == null) {
            runCatching {
                cameraController.bindToLifecycle(lifecycleOwner)
                val initialization = cameraController.getInitializationFuture()
                initialization.addListener({
                    if (attached) {
                        cameraReady = runCatching { initialization.get(); cameraController.cameraInfo != null }.getOrDefault(false)
                        if (!cameraReady) error = context.rfTitle(57)
                    }
                }, executor)
            }.onFailure {
                error = context.rfTitle(57)
            }
        }
        onDispose {
            attached = false
            recording?.stop()
            cameraController.unbind()
            cameraReady = false
        }
    }

    BackHandler(enabled = isRecording || shooting || saving) {
        if (isRecording) recording?.stop()
    }
    if (preview != null && mime != null && photoPressElapsedMs == null) {
        Box(Modifier.fillMaxSize().background(Color.Black))
        MemoryPreview(
            media = CatchMemoryMedia(preview, preview, mime),
            onDismiss = {
                if (!saving) {
                    store.discardUnattachedCapture(recordId, File(preview))
                    pendingPath = null
                    pendingMime = null
                    error = null
                }
            },
            action = if (error == null) rfAction(64) else rfAction(63),
            onAction = {
                if (!saving && active) {
                    saving = true
                    error = null
                    scope.launch {
                        val saved = try {
                            onCaptured(File(preview), mime)
                        } catch (e: CancellationException) {
                            throw e
                        } catch (_: Exception) {
                            false
                        }
                        if (!saved) {
                            error = context.rfTitle(63)
                            saving = false
                        }
                    }
                }
            },
            capture = true,
            saving = saving,
            message = error,
        )
        return
    }

    val safePadding = WindowInsets.safeDrawing.asPaddingValues()
    Box(Modifier.fillMaxSize().background(Color.Black)) {
        if (cameraGranted) {
            AndroidView(
                factory = { viewContext ->
                    PreviewView(viewContext).apply {
                        scaleType = PreviewView.ScaleType.FILL_CENTER
                        implementationMode = PreviewView.ImplementationMode.COMPATIBLE
                        controller = cameraController
                    }
                },
                update = { it.controller = cameraController },
                modifier = Modifier.fillMaxSize(),
            )
        }
        Column(
            Modifier.fillMaxSize().padding(
                top = safePadding.calculateTopPadding(),
                bottom = safePadding.calculateBottomPadding(),
            ),
            verticalArrangement = Arrangement.SpaceBetween,
        ) {
            Row(
                Modifier.fillMaxWidth().background(Color(0x66091A28)).padding(horizontal = 16.dp, vertical = 12.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                OutlinedButton(onClick = onBack, enabled = !isRecording && !shooting, contentPadding = PaddingValues(8.dp)) {
                    Icon(Icons.Rounded.ArrowBack, contentDescription = "返回", tint = Color.White)
                }
                Text(
                    if (mode == FishMemoryCaptureMode.PHOTO) "继续拍照" else "录制视频",
                    modifier = Modifier.weight(1f),
                    color = Color.White,
                    style = com.yujian.ai.ui.designsystem.typography.YuJianTypography.sectionTitle,
                )
            }

            Column(
                Modifier.fillMaxWidth().background(Color(0x99091A28)).verticalScroll(rememberScrollState()).padding(horizontal = 20.dp, vertical = 18.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(14.dp),
            ) {
                error?.let { Text(it, color = Color.White) }
                if (!cameraGranted) {
                    Text(rfBody(56), color = Color.White)
                    YuJianPrimaryButton(text = "允许相机", onClick = {
                        permissionLauncher.launch(arrayOf(Manifest.permission.CAMERA))
                    })
                } else {
                    if (!cameraReady && error != null) {
                        OutlinedButton(onClick = { error = null; cameraRetry++ }) { Text(rfAction(57), color = Color.White) }
                    }
                    Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                        OutlinedButton(onClick = { mode = FishMemoryCaptureMode.PHOTO }, enabled = !isRecording && !shooting) {
                            Icon(Icons.Rounded.CameraAlt, contentDescription = null)
                            Text("照片", color = Color.White, modifier = Modifier.padding(start = 6.dp))
                        }
                        OutlinedButton(onClick = {
                            mode = FishMemoryCaptureMode.VIDEO
                            if (!audioGranted) permissionLauncher.launch(arrayOf(Manifest.permission.RECORD_AUDIO))
                        }, enabled = !isRecording && !shooting) {
                            Icon(Icons.Rounded.Videocam, contentDescription = null)
                            Text("视频", color = Color.White, modifier = Modifier.padding(start = 6.dp))
                        }
                    }
                    Text(
                        if (mode == FishMemoryCaptureMode.VIDEO && !audioGranted) rfTitle(58) else "拍摄后可预览，确认后添加到这条鱼获",
                        color = Color.White.copy(alpha = 0.90f),
                    )
                    if (mode == FishMemoryCaptureMode.PHOTO) {
                        Box(contentAlignment = Alignment.Center) {
                    photoPressElapsedMs?.let { elapsed ->
                        val wave = com.yujian.ai.ui.home.R3ShutterPulse.sample(elapsed, camera = true)
                        androidx.compose.foundation.Canvas(Modifier.size(76.dp)) {
                            fun ring(radius: Float, gain: Float) = drawCircle(Color.White.copy(alpha = gain * .45f),
                                radius * size.minDimension / 2, style = androidx.compose.ui.graphics.drawscope.Stroke(1.dp.toPx()))
                            ring(wave.first, wave.firstGain)
                            ring(wave.echo, wave.echoGain)
                        }
                    }
                YuJianCaptureButton(
                            onClick = {
                                if (photoPressElapsedMs != null || shooting) return@YuJianCaptureButton
                                shooting = true
                                error = null
                                scope.launch {
                                    val pressedAt = android.os.SystemClock.uptimeMillis()
                                    photoPressElapsedMs = 0L
                                    try {
                                        val photo = store.newCaptureFile(recordId, FishMemoryCaptureMode.PHOTO.mimeType)
                                        cameraController.takePicture(
                                            androidx.camera.core.ImageCapture.OutputFileOptions.Builder(photo).build(),
                                            executor,
                                            object : androidx.camera.core.ImageCapture.OnImageSavedCallback {
                                                override fun onImageSaved(results: androidx.camera.core.ImageCapture.OutputFileResults) {
                                                    shooting = false
                                                    if (active) {
                                                        pendingMime = FishMemoryCaptureMode.PHOTO.mimeType
                                                        pendingPath = photo.absolutePath
                                                    } else photo.delete()
                                                }

                                                override fun onError(exception: androidx.camera.core.ImageCaptureException) {
                                                    shooting = false
                                                    photo.delete()
                                                    error = context.rfTitle(60)
                                                }
                                            },
                                        )
                                        while (android.os.SystemClock.uptimeMillis() - pressedAt < 540L) {
                                            photoPressElapsedMs = android.os.SystemClock.uptimeMillis() - pressedAt
                                            withFrameNanos { }
                                        }
                                    } catch (e: CancellationException) {
                                        throw e
                                    } catch (_: Exception) {
                                        shooting = false
                                        error = context.rfTitle(59)
                                    } finally {
                                        photoPressElapsedMs = null
                                    }
                                }
                            },
                            enabled = cameraReady && !shooting && photoPressElapsedMs == null,
                            contentDescription = "拍照",
                            motionEnabled = true,
                            visualSize = 76.dp,
                            touchTargetSize = 76.dp,
                            frozenVisual = true,
                            frozenVisualResource = YuJianCaptureButtonAssets.HOME_IDLE,
                            clickElapsedMs = photoPressElapsedMs?.coerceAtMost(240L),
                            cameraReady = cameraReady,
                        )
                    }
                    } else {
                        if (isRecording) Text("%02d:%02d".format(recordedSeconds / 60, recordedSeconds % 60), color = Color.White)

                        Box(
                            Modifier.size(76.dp).clip(CircleShape)
                                .background(YuJianColors.MistWhite)
                                .semantics { contentDescription = if (isRecording) "停止录制" else "开始录制" }
                                .clickable(enabled = cameraReady) {
                                    error = null
                                    if (isRecording) {
                                        recording?.stop()
                                    } else {
                                        val video = store.newCaptureFile(recordId, FishMemoryCaptureMode.VIDEO.mimeType)
                                        runCatching {
                                            isRecording = true
                                            recording = cameraController.startRecording(
                                                FileOutputOptions.Builder(video).build(),
                                                AudioConfig.create(audioGranted),
                                                executor,
                                            ) { event ->
                                                when (event) {
                                                    is VideoRecordEvent.Start -> { isRecording = true; recordedSeconds = 0L }
                                                    is VideoRecordEvent.Status -> recordedSeconds = event.recordingStats.recordedDurationNanos / 1_000_000_000L
                                                    is VideoRecordEvent.Finalize -> {
                                                        isRecording = false
                                                        recording = null
                                                        if (event.hasError() || !active) {
                                                            video.delete()
                                                            error = context.rfTitle(62)
                                                        } else {
                                                            pendingMime = FishMemoryCaptureMode.VIDEO.mimeType
                                                            pendingPath = video.absolutePath
                                                        }
                                                    }
                                                }
                                            }
                                        }.onFailure {
                                            isRecording = false
                                            video.delete()
                                            error = context.rfTitle(61)
                                        }
                                    }
                                },
                            contentAlignment = Alignment.Center,
                        ) {
                            Box(Modifier.size(if (isRecording) 28.dp else 32.dp).clip(if (isRecording) androidx.compose.foundation.shape.RoundedCornerShape(4.dp) else CircleShape).background(Color(0xFFE4564B)))
                        }
                    }
                }
            }
        }
    }
}
