package com.example.waterworld.host

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Color
import android.graphics.Rect
import android.graphics.SurfaceTexture
import android.opengl.EGL14
import android.opengl.EGLConfig
import android.opengl.EGLContext
import android.opengl.EGLDisplay
import android.opengl.EGLSurface
import android.opengl.GLES30
import android.opengl.GLUtils
import android.os.Handler
import android.os.HandlerThread
import android.os.SystemClock
import android.util.Log
import android.view.PixelCopy
import android.view.Surface
import android.view.TextureView
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.size
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.viewinterop.AndroidView
import androidx.compose.foundation.layout.Box
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import com.example.waterworld.WaterWorldAssetStaging
import com.example.waterworld.WaterWorldMotionEvaluator
import com.example.waterworld.WaterWorldStaticRenderer
import com.example.waterworld.WaterWorldRenderGraph
import com.example.waterworld.transition.DemoSpeciesCatalog
import com.example.waterworld.transition.OrbGlyphGlyphMaskPrewarmCache
import com.example.waterworld.transition.OrbGlyphTextMaskFactory
import com.example.waterworld.transition.OrbGlyphTransitionController
import com.example.waterworld.transition.OrbGlyphTransitionRenderer
import com.example.waterworld.transition.OrbGlyphVisualExecutionResources
import com.yujian.ai.ui.identify.RecognitionImageTransform
import org.json.JSONObject
import java.io.ByteArrayOutputStream
import java.io.File
import java.security.MessageDigest
import java.util.concurrent.Executors
import java.util.concurrent.atomic.AtomicBoolean
import java.util.concurrent.atomic.AtomicReference
import java.util.concurrent.ConcurrentHashMap
import kotlin.math.roundToInt

private const val TAG = "Tab3WaterWorld"
private const val RENDERER_VERSION = "water-world-v2.1-production-host-r03-glyph"
private const val UPSTREAM_SOURCE_COMMIT = "da0e3ce155172a981507ede1b6a073b550ba3a44"
private const val AI_ORB_GLYPH_SOURCE_COMMIT = "16a1105362936244c812aa861aacec27f41fd699"
private const val STATIC_GLYPH_PREWARM_ID = "yujian-tab3-glyph-static-prewarm-v1"
private const val GLYPH_RUNTIME_VERSION = "ai-orb-water-world-v2.1-glyph-runtime-r03"

/** Exact Top1 tuple from the active production classifier attempt. */
data class WaterWorldGlyphSpeciesIdentity(
    val classIndex: Int,
    val speciesKey: String,
    val displayNameZh: String,
)

/**
 * Host inputs published by Recognition and retained by the app root while Result takes ownership
 * of RETURN and the later Glyph stages. Keeping this carrier above NavHost preserves the same GL
 * Surface, prewarm state, and active Attempt across the early Result-host mount.
 */
data class WaterWorldProductionOrbHostState(
    val bitmap: Bitmap,
    val photoTransform: RecognitionImageTransform,
    val orbCenterPx: Offset,
    val orbCoreDiameterPx: Float,
    val sessionId: String,
    val attemptId: String,
    val imageId: String,
    val photoSha256: String,
    val glyphIdentity: WaterWorldGlyphSpeciesIdentity?,
    val geometryVersion: Long,
    val attemptEvidenceDirectory: File?,
    val onFirstFramePresented: (Map<String, Any?>) -> Unit,
    val onDiagnostic: (String, Map<String, Any?>) -> Unit,
    val onGlyphRuntimeEvent: (String, Map<String, Any?>) -> Unit,
)

internal data class WaterWorldGlyphControl(
    val identity: WaterWorldGlyphSpeciesIdentity?,
    val sceneStage: String,
    val geometryVersion: Long,
    val attemptEvidenceDirectory: File?,
)

/** Production carrier for the four-fish Water World renderer on the recognition photo. */
@Composable
fun WaterWorldProductionOrb(
    bitmap: Bitmap,
    photoTransform: RecognitionImageTransform,
    orbCenterPx: Offset,
    orbCoreDiameterPx: Float,
    renderingActive: Boolean,
    sessionId: String,
    attemptId: String,
    imageId: String,
    photoSha256: String,
    modifier: Modifier = Modifier,
    onFirstFramePresented: (Map<String, Any?>) -> Unit,
    onDiagnostic: (String, Map<String, Any?>) -> Unit,
    glyphIdentity: WaterWorldGlyphSpeciesIdentity? = null,
    glyphSceneStage: String = "",
    glyphGeometryVersion: Long = 0L,
    glyphAttemptEvidenceDirectory: File? = null,
    onGlyphRuntimeEvent: (String, Map<String, Any?>) -> Unit = { _, _ -> },
) {
    val context = LocalContext.current
    val lifecycleOwner = LocalLifecycleOwner.current
    val density = LocalDensity.current
    val sceneSidePx = WaterWorldCompositeAlpha.sceneSideForOrbCoreDiameter(orbCoreDiameterPx)
    val sceneSize = with(density) { sceneSidePx.toDp() }
    val sceneLeft = with(density) {
        WaterWorldCompositeAlpha.sceneOriginXForOrbCenter(orbCenterPx.x, sceneSidePx).toDp()
    }
    val sceneTop = with(density) {
        WaterWorldCompositeAlpha.sceneOriginYForOrbCenter(orbCenterPx.y, sceneSidePx).toDp()
    }
    val photoCrop = remember(bitmap, photoTransform, sceneSidePx, orbCenterPx) {
        cropUnderlay(bitmap, photoTransform, orbCenterPx.x, orbCenterPx.y, sceneSidePx)
    }
    val latestFirstFrame = rememberUpdatedState(onFirstFramePresented)
    val latestDiagnostic = rememberUpdatedState(onDiagnostic)
    val latestGlyphRuntime = rememberUpdatedState(onGlyphRuntimeEvent)
    val identityKey = "$sessionId|$attemptId|$imageId|$photoSha256"
    val view = remember(context, identityKey) {
        WaterWorldProductionTextureView(
            context = context,
            sessionId = sessionId,
            attemptId = attemptId,
            imageId = imageId,
            photoSha256 = photoSha256,
            onFirstFramePresented = { payload -> latestFirstFrame.value(payload) },
            onDiagnostic = { event, payload -> latestDiagnostic.value(event, payload) },
            onGlyphRuntimeEvent = { event, payload -> latestGlyphRuntime.value(event, payload) },
        )
    }
    Box(modifier) {
        AndroidView(
            factory = { view },
            modifier = Modifier.offset(x = sceneLeft, y = sceneTop).size(sceneSize),
            update = {
                it.submitPhoto(bitmap, photoCrop)
                it.setRenderingActive(renderingActive)
                it.setGlyphControl(
                    WaterWorldGlyphControl(
                        identity = glyphIdentity,
                        sceneStage = glyphSceneStage,
                        geometryVersion = glyphGeometryVersion,
                        attemptEvidenceDirectory = glyphAttemptEvidenceDirectory,
                    ),
                )
            },
        )
    }

    DisposableEffect(view, lifecycleOwner) {
        val observer = LifecycleEventObserver { _, event ->
            when (event) {
                Lifecycle.Event.ON_RESUME -> view.setHostResumed(true)
                Lifecycle.Event.ON_PAUSE,
                Lifecycle.Event.ON_STOP -> view.setHostResumed(false)
                else -> Unit
            }
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        view.setHostResumed(lifecycleOwner.lifecycle.currentState.isAtLeast(Lifecycle.State.RESUMED))
        onDispose {
            lifecycleOwner.lifecycle.removeObserver(observer)
            view.release()
        }
    }
}

private fun cropUnderlay(
    bitmap: Bitmap,
    transform: RecognitionImageTransform,
    centerX: Float,
    centerY: Float,
    sidePx: Float,
): Rect {
    val validScale = transform.scale.takeIf { it.isFinite() && it > 0f } ?: 1f
    val requestedSide = (sidePx / validScale).roundToInt().coerceAtLeast(1)
    val side = requestedSide.coerceAtMost(minOf(bitmap.width, bitmap.height))
    val sourceCenterX = ((centerX - transform.translationX) / validScale).roundToInt()
    val sourceCenterY = ((centerY - transform.translationY) / validScale).roundToInt()
    val left = (sourceCenterX - side / 2).coerceIn(0, bitmap.width - side)
    val top = (sourceCenterY - side / 2).coerceIn(0, bitmap.height - side)
    return Rect(left, top, left + side, top + side)
}

private class WaterWorldProductionTextureView(
    context: Context,
    private val sessionId: String,
    private val attemptId: String,
    private val imageId: String,
    private val photoSha256: String,
    private val onFirstFramePresented: (Map<String, Any?>) -> Unit,
    private val onDiagnostic: (String, Map<String, Any?>) -> Unit,
    private val onGlyphRuntimeEvent: (String, Map<String, Any?>) -> Unit,
) : TextureView(context), TextureView.SurfaceTextureListener {
    private val glThread = HandlerThread("Tab3WaterWorldGL").apply { start() }
    private val glHandler = Handler(glThread.looper)
    private val stagingExecutor = Executors.newSingleThreadExecutor { runnable ->
        Thread(runnable, "Tab3WaterWorldAssets").apply { isDaemon = true }
    }
    private val glyphPreparationExecutor = Executors.newSingleThreadExecutor { runnable ->
        Thread(runnable, "Tab3GlyphPreparation").apply { isDaemon = true }
    }
    private val released = AtomicBoolean(false)
    private val firstFrameReported = AtomicBoolean(false)
    private val t0PixelCopyInFlight = AtomicBoolean(false)
    private val glyphPixelCopyInFlight = AtomicBoolean(false)
    private val glyphControlRef = AtomicReference<WaterWorldGlyphControl?>(null)
    private val glyphRuntimePathsByTransitionId = ConcurrentHashMap<String, WaterWorldGlyphRuntimePaths>()

    @Volatile private var hostResumed = false
    @Volatile private var renderingActive = true
    @Volatile private var assetsReady = false
    @Volatile private var glyphCpuResourcesReady = false
    @Volatile private var glyphResourcesInstalled = false
    @Volatile private var glyphGpuReceiptReportedGeneration: Long = -1L
    @Volatile private var glyphRuntimeFailure: String? = null
    @Volatile private var glyphAttemptRuntimeReady = false
    @Volatile private var terminalRenderFailure = false
    @Volatile private var photoBitmap: Bitmap? = null
    @Volatile private var photoCropRect: Rect? = null
    private var stagedScene: WaterWorldAssetStaging.StagedScene? = null
    @Volatile private var stagedGlyphResources: OrbGlyphVisualExecutionResources? = null
    @Volatile private var glyphMaskPrewarmCache: OrbGlyphGlyphMaskPrewarmCache? = null
    @Volatile private var productionSpeciesByIndex: Map<Int, WaterWorldGlyphSpeciesIdentity>? = null
    @Volatile private var surfaceTextureRef: SurfaceTexture? = null
    @Volatile private var surface: Surface? = null
    private var eglDisplay: EGLDisplay = EGL14.EGL_NO_DISPLAY
    private var eglContext: EGLContext = EGL14.EGL_NO_CONTEXT
    private var eglSurface: EGLSurface = EGL14.EGL_NO_SURFACE
    private var renderer: WaterWorldStaticRenderer? = null
    private var photoTextureId = 0
    private var compositeProgram = 0
    private var surfaceWidth = 0
    private var surfaceHeight = 0
    private var frameSequence = 0L
    private var glContextGeneration = 0L
    private var glRecoveryAttemptsThisSurface = 0
    private var orbGlReady = false
    private var renderLoopQueued = false
    private var sceneReady = false
    private var coreReady = false
    private var sceneStartedNs = 0L
    private var glVendor = "PENDING"
    private var glRenderer = "PENDING"
    private var glVersion = "PENDING"
    private var fishCount = 0
    private var residentCount = 0
    private var renderPassCount = 0
    private var lastFrameDurationMs = 0.0
    private var lastFailureCode: String? = null
    private var lastFailureAtNs = 0L
    @Volatile private var glyphPrewarmId: String? = null
    @Volatile private var glyphPrewarmEvidenceDirectory: File? = null
    private var glyphTransitionRequest: OrbGlyphTransitionRenderer.TransitionRequest? = null
    @Volatile private var glyphTransitionPreparedId: String? = null
    @Volatile private var glyphPreparationQueuedId: String? = null
    /** Per-transition build attempt counter; bounds the retry storm that used to rebuild every frame. */
    private val glyphPreparationFailureCounts = HashMap<String, Int>()
    /** Exponential backoff gate per transition id, in `System.nanoTime()` domain. */
    private val glyphPreparationBackoffUntilNs = HashMap<String, Long>()
    @Volatile private var glyphPreparationTerminalId: String? = null
    @Volatile private var glyphPreparationTerminalCode: String? = null
    private var glyphTransitionActivatedId: String? = null
    private var glyphRuntimeCompletedFrameId = 0L
    private var glyphFinalPixelCopyAccepted = false
    private var glyphNameStablePixelCopyAccepted = false
    private var glyphNameStablePixelCopyAttemptCount = 0
    private var lastGlyphPrewarmFailureKey: String? = null
    private var glyphEvidenceUnavailableReported = false
    private var glyphSoftwareRendererFatalReported = false
    @Volatile private var t0PixelCopyCandidateFrameId = 0L
    @Volatile private var t0PixelCopyAttemptCount = 0
    @Volatile private var t0PixelCopyProofAccepted = false
    @Volatile private var glyphPixelCopyCandidateFrameId = 0L
    @Volatile private var glyphPixelCopyAttemptCount = 0

    init {
        isOpaque = false
        surfaceTextureListener = this
        importantForAccessibility = IMPORTANT_FOR_ACCESSIBILITY_NO
        isFocusable = false
        isClickable = false
        emit("TAB3_WATERWORLD_HOST_INIT", mapOf(
            "assetRoot" to WaterWorldAssetStaging.DEFAULT_ASSET_ROOT_PATH,
            "stagingState" to "STARTED",
        ))
        stagingExecutor.execute {
            try {
                val stageStartedNs = System.nanoTime()
                val staged = WaterWorldProductionPreloader.awaitOrbScene(
                    context,
                    attemptCycleId = attemptId,
                    isCancelled = { released.get() },
                )
                if (released.get()) return@execute
                emit("TAB3_STAGE_DIAGNOSTIC", mapOf("stage" to "ASSET_STAGE_AND_LOAD", "status" to "PASS",
                    "durationMs" to (System.nanoTime() - stageStartedNs) / 1_000_000L,
                    "assetRoot" to staged.rootDir.absolutePath))
                val provenanceStartedNs = System.nanoTime()
                val assetTreeSha = try {
                    validateAssetProvenance(staged.rootDir)
                } catch (failure: Throwable) {
                    emitFailureDiagnostic("ASSET_PROVENANCE_VERIFY", failure)
                    throw failure
                }
                emit("TAB3_STAGE_DIAGNOSTIC", mapOf("stage" to "ASSET_PROVENANCE_VERIFY", "status" to "PASS",
                    "durationMs" to (System.nanoTime() - provenanceStartedNs) / 1_000_000L,
                    "assetTreeSha256" to assetTreeSha))
                stagedScene = staged
                assetsReady = true
                emit("TAB3_SCENE_BINDINGS_READY", mapOf(
                    "stagingState" to "ASSETS_STAGED",
                    "stagingElapsedMs" to staged.stagingElapsedMs,
                    "bindingCount" to staged.scene.bindings.size,
                    "assetTreeSha256" to assetTreeSha,
                    "orbSceneReady" to true,
                    "glyphRuntimeReady" to false,
                ))
                glHandler.post(::tryInitializeScene)
            } catch (failure: Throwable) {
                if (!released.get()) {
                    emitFailureDiagnostic("ASSET_STAGE_AND_LOAD", failure)
                    failTerminal("ASSET_STAGE_${failure.javaClass.simpleName}")
                }
            }
        }
        glyphPreparationExecutor.execute {
            var glyphStage = "GLYPH_RESOURCE_LOAD"
            try {
                val glyphAssets = WaterWorldProductionPreloader.awaitGlyphCpuAssets(context, attemptId)
                val glyphResources = glyphAssets.resources
                stagedGlyphResources = glyphResources
                glyphMaskPrewarmCache = glyphAssets.maskPrewarmCache
                productionSpeciesByIndex = glyphAssets.speciesByIndex
                glyphCpuResourcesReady = true
                glyphRuntimeFailure = null
                emit("TAB3_GLYPH_CPU_RESOURCES_READY", mapOf(
                    "state" to "GLYPH_CPU_RESOURCES_READY",
                    "glyphVisualManifestSha256" to glyphResources.manifestSha256,
                    "productionSpeciesClassCount" to glyphAssets.speciesByIndex.size,
                    "glyphMaskPrewarmStarted" to glyphAssets.maskPrewarmCache.isStarted,
                    "glyphMaskCacheCapacity" to DemoSpeciesCatalog.SPECIES.size,
                    "glyphMaskCacheReadyCount" to glyphAssets.maskPrewarmCache.readyCount(),
                    "durationMs" to glyphAssets.loadDurationMs,
                ))
                glHandler.post {
                    if (sceneReady && !released.get()) {
                        renderer?.installStagedVisualExecutionResources(glyphResources)
                        glyphResourcesInstalled = renderer != null
                        scheduleFrame()
                    }
                }
            } catch (failure: Throwable) {
                glyphCpuResourcesReady = false
                glyphRuntimeFailure = failure.message ?: failure.javaClass.simpleName
                val stageFailure = generateSequence(failure) { it.cause }
                    .filterIsInstance<WaterWorldPreloadStageFailure>()
                    .firstOrNull()
                glyphStage = stageFailure?.stage ?: glyphStage
                emitFailureDiagnostic(glyphStage, stageFailure?.cause ?: failure)
                emitGlyphEvent("TAB3_GLYPH_RUNTIME_UNAVAILABLE", mapOf(
                    "state" to "GLYPH_RUNTIME_FAILED",
                    "stage" to glyphStage,
                    "errorCode" to failure.javaClass.simpleName,
                    "errorMessage" to (failure.message ?: "").take(512),
                ))
            }
        }
    }

    fun submitPhoto(bitmap: Bitmap, crop: Rect) {
        if (photoBitmap === bitmap && photoCropRect == crop) return
        photoBitmap = bitmap
        photoCropRect = Rect(crop)
        glHandler.post {
            try {
                if (eglContext != EGL14.EGL_NO_CONTEXT && uploadPhotoTexture()) {
                    renderer?.setExternalPhotoTexture(photoTextureId)
                    emitPhotoTextureBound()
                }
                scheduleFrame()
            } catch (failure: Throwable) {
                failTerminal("PHOTO_TEXTURE_UPLOAD_${failure.javaClass.simpleName}")
            }
        }
    }

    fun setHostResumed(resumed: Boolean) {
        hostResumed = resumed
        glHandler.post {
            if (resumed) scheduleFrame()
            else {
                glHandler.removeCallbacks(frameLoop)
                renderLoopQueued = false
            }
        }
    }

    fun setRenderingActive(active: Boolean) {
        renderingActive = active
        glHandler.post {
            if (active) scheduleFrame()
            else {
                glHandler.removeCallbacks(frameLoop)
                renderLoopQueued = false
            }
        }
    }

    fun setGlyphControl(control: WaterWorldGlyphControl) {
        val previous = glyphControlRef.getAndSet(control)
        if (previous == control) return
        glHandler.post {
            if (previous?.identity != control.identity || previous?.geometryVersion != control.geometryVersion) {
                val activeRequest = glyphTransitionRequest
                if (activeRequest != null && activeRequest.transitionId != transitionIdFor(control.identity)) {
                    runCatching {
                        renderer?.cancelOrbGlyphTransition(activeRequest.transitionId, "CLASSIFIER_OR_GEOMETRY_IDENTITY_CHANGED")
                    }
                    emitGlyphEvent("GLYPH_ATTEMPT_INVALIDATED", mapOf(
                        "transitionId" to activeRequest.transitionId,
                        "reason" to "CLASSIFIER_OR_GEOMETRY_IDENTITY_CHANGED",
                    ))
                    glyphTransitionRequest = null
                    glyphTransitionPreparedId = null
                    glyphPreparationQueuedId = null
                    glyphPreparationFailureCounts.clear()
                    glyphPreparationBackoffUntilNs.clear()
                    glyphPreparationTerminalId = null
                    glyphPreparationTerminalCode = null
                    glyphTransitionActivatedId = null
                    glyphRuntimeCompletedFrameId = 0L
                    glyphFinalPixelCopyAccepted = false
                    glyphNameStablePixelCopyAccepted = false
                    glyphNameStablePixelCopyAttemptCount = 0
                    glyphPixelCopyCandidateFrameId = 0L
                    glyphPixelCopyAttemptCount = 0
                    t0PixelCopyCandidateFrameId = 0L
                    t0PixelCopyAttemptCount = 0
                    t0PixelCopyProofAccepted = false
                }
            }
            scheduleFrame()
        }
    }

    override fun onSurfaceTextureAvailable(surfaceTexture: SurfaceTexture, width: Int, height: Int) {
        if (released.get()) return
        surfaceTextureRef = surfaceTexture
        surfaceWidth = width
        surfaceHeight = height
        glHandler.post {
            glRecoveryAttemptsThisSurface = 0
            firstFrameReported.set(false)
            terminalRenderFailure = false
            try {
                createEgl(surfaceTexture)
                tryInitializeScene()
                scheduleFrame()
            } catch (failure: Throwable) {
                emitFailureDiagnostic("EGL_CONTEXT_INITIALIZATION", failure)
                recoverGlAfterFailure("EGL_CONTEXT_INITIALIZATION", failure)
            }
        }
    }

    override fun onSurfaceTextureSizeChanged(surfaceTexture: SurfaceTexture, width: Int, height: Int) {
        surfaceWidth = width
        surfaceHeight = height
        glHandler.post {
            if (eglContext != EGL14.EGL_NO_CONTEXT) GLES30.glViewport(0, 0, width, height)
            scheduleFrame()
        }
    }

    override fun onSurfaceTextureDestroyed(surfaceTexture: SurfaceTexture): Boolean {
        hostResumed = false
        if (released.get()) {
            if (surfaceTextureRef === surfaceTexture) surfaceTextureRef = null
            // The host is already releasing; let TextureView release this SurfaceTexture.
            return true
        }
        glHandler.removeCallbacks(frameLoop)
        renderLoopQueued = false
        val cleanupPosted = glHandler.post {
            releaseEgl()
            runCatching { surfaceTexture.release() }
            if (surfaceTextureRef === surfaceTexture) surfaceTextureRef = null
        }
        if (!cleanupPosted) {
            runCatching { surfaceTexture.release() }
            if (surfaceTextureRef === surfaceTexture) surfaceTextureRef = null
        }
        // TextureView callbacks run on the UI thread. Release asynchronously and retain ownership
        // here so a slow GL teardown cannot block photo/recognition state transitions.
        return false
    }

    override fun onSurfaceTextureUpdated(surfaceTexture: SurfaceTexture) = Unit

    fun release() {
        if (!released.compareAndSet(false, true)) return
        hostResumed = false
        stagingExecutor.shutdownNow()
        glyphPreparationExecutor.shutdownNow()
        glHandler.removeCallbacks(frameLoop)
        val cleanupPosted = glHandler.post {
            glHandler.removeCallbacks(frameLoop)
            releaseEgl()
            val texture = surfaceTextureRef
            surfaceTextureRef = null
            runCatching { texture?.release() }
            emit("TAB3_HOST_RELEASED", mapOf("frameSequence" to frameSequence))
            glThread.quitSafely()
        }
        if (!cleanupPosted) {
            val texture = surfaceTextureRef
            surfaceTextureRef = null
            runCatching { texture?.release() }
            glThread.quitSafely()
        }
    }

    private fun createEgl(texture: SurfaceTexture) {
        if (eglDisplay != EGL14.EGL_NO_DISPLAY) return
        eglDisplay = runGlStage("EGL_GET_DISPLAY") {
            EGL14.eglGetDisplay(EGL14.EGL_DEFAULT_DISPLAY).also { check(it != EGL14.EGL_NO_DISPLAY) { "EGL_DISPLAY_UNAVAILABLE" } }
        }
        val major = IntArray(1)
        val minor = IntArray(1)
        runGlStage("EGL_INITIALIZE") {
            check(EGL14.eglInitialize(eglDisplay, major, 0, minor, 0)) { "EGL_INITIALIZE_FAILED" }
        }
        val configAttrs = intArrayOf(
            EGL14.EGL_RED_SIZE, 8,
            EGL14.EGL_GREEN_SIZE, 8,
            EGL14.EGL_BLUE_SIZE, 8,
            EGL14.EGL_ALPHA_SIZE, 8,
            EGL14.EGL_RENDERABLE_TYPE, EGL_OPENGL_ES3_BIT,
            EGL14.EGL_NONE,
        )
        val configs = arrayOfNulls<EGLConfig>(1)
        val count = IntArray(1)
        runGlStage("EGL_CHOOSE_CONFIG") {
            check(EGL14.eglChooseConfig(eglDisplay, configAttrs, 0, configs, 0, 1, count, 0) && count[0] > 0) {
                "EGL_RGBA8888_ES3_CONFIG_UNAVAILABLE"
            }
        }
        val eglConfig = checkNotNull(configs[0])
        val alphaBits = IntArray(1)
        runGlStage("EGL_GET_CONFIG_ATTRIB") {
            check(EGL14.eglGetConfigAttrib(eglDisplay, eglConfig, EGL14.EGL_ALPHA_SIZE, alphaBits, 0) && alphaBits[0] >= 8) {
                "EGL_ALPHA_CHANNEL_UNAVAILABLE:${alphaBits[0]}"
            }
        }
        eglContext = runGlStage("EGL_CREATE_CONTEXT") {
            EGL14.eglCreateContext(
                eglDisplay, eglConfig, EGL14.EGL_NO_CONTEXT,
                intArrayOf(EGL14.EGL_CONTEXT_CLIENT_VERSION, 3, EGL14.EGL_NONE), 0,
            ).also { check(it != EGL14.EGL_NO_CONTEXT) { "EGL_ES3_CONTEXT_CREATE_FAILED" } }
        }
        surface = Surface(texture)
        eglSurface = runGlStage("EGL_CREATE_WINDOW_SURFACE") {
            EGL14.eglCreateWindowSurface(eglDisplay, eglConfig, surface, intArrayOf(EGL14.EGL_NONE), 0)
                .also { check(it != EGL14.EGL_NO_SURFACE) { "EGL_WINDOW_SURFACE_CREATE_FAILED" } }
        }
        runGlStage("EGL_MAKE_CURRENT") {
            check(EGL14.eglMakeCurrent(eglDisplay, eglSurface, eglSurface, eglContext)) { "EGL_MAKE_CURRENT_FAILED" }
        }
        glContextGeneration += 1L
        orbGlReady = false
        glVendor = GLES30.glGetString(GLES30.GL_VENDOR).orEmpty()
        glRenderer = GLES30.glGetString(GLES30.GL_RENDERER).orEmpty()
        glVersion = GLES30.glGetString(GLES30.GL_VERSION).orEmpty()
        ProductionGpuReadiness.onContextCreated(
            contextGeneration = glContextGeneration,
            glRenderer = glRenderer,
        )
        GLES30.glViewport(0, 0, surfaceWidth, surfaceHeight)
        compositeProgram = linkProgram(
            ProductionShaderSource.compositeVertex(),
            ProductionShaderSource.compositeFragment(),
        )
        emit("TAB3_GL_CONTEXT_READY", mapOf(
            "eglMajor" to major[0], "eglMinor" to minor[0],
            "alphaBits" to alphaBits[0], "surfaceWidth" to surfaceWidth, "surfaceHeight" to surfaceHeight,
        ))
        clearTransparentSurface()
        runGlStage("EGL_INITIAL_TRANSPARENT_SWAP") {
            check(EGL14.eglSwapBuffers(eglDisplay, eglSurface)) { "EGL_INITIAL_TRANSPARENT_SWAP_FAILED" }
        }
        emit("TAB3_TRANSPARENT_SURFACE_READY", mapOf("outsideOrbAlpha" to 0, "transparentFrameSequence" to frameSequence))
        if (uploadPhotoTexture()) emitPhotoTextureBound()
    }

    private inline fun <T> runGlStage(stage: String, block: () -> T): T {
        val startedNs = System.nanoTime()
        return try {
            block().also {
                emit("TAB3_STAGE_DIAGNOSTIC", mapOf(
                    "stage" to stage,
                    "status" to "PASS",
                    "durationMs" to (System.nanoTime() - startedNs) / 1_000_000L,
                    "glContextGeneration" to glContextGeneration,
                    "glThread" to Thread.currentThread().name,
                ))
            }
        } catch (failure: Throwable) {
            emitFailureDiagnostic(stage, failure)
            throw failure
        }
    }

    private fun emitFailureDiagnostic(stage: String, failure: Throwable) {
        val stack = java.io.StringWriter().also { writer ->
            java.io.PrintWriter(writer).use { failure.printStackTrace(it) }
        }.toString()
        val causes = generateSequence(failure as Throwable?) { it.cause }
            .map { "${it.javaClass.name}:${it.message.orEmpty()}" }
            .take(12)
            .toList()
        val eglError = runCatching { "0x${EGL14.eglGetError().toString(16)}" }.getOrDefault("UNAVAILABLE")
        val glError = runCatching { "0x${GLES30.glGetError().toString(16)}" }.getOrDefault("UNAVAILABLE")
        emit("TAB3_STAGE_DIAGNOSTIC", mapOf(
            "stage" to stage,
            "status" to "FAIL",
            "errorClass" to failure.javaClass.name,
            "errorMessage" to failure.message.orEmpty(),
            "causeChain" to causes,
            "stackTrace" to stack.take(12_000),
            "eglError" to eglError,
            "glError" to glError,
            "glContextGeneration" to glContextGeneration,
            "glThread" to Thread.currentThread().name,
            "glVendor" to glVendor,
            "glRenderer" to glRenderer,
            "glVersion" to glVersion,
        ))
    }

    private fun tryInitializeScene() {
        if (!assetsReady || eglContext == EGL14.EGL_NO_CONTEXT || sceneReady || released.get() || terminalRenderFailure) return
        try {
            val staged = checkNotNull(stagedScene)
            val candidate = WaterWorldStaticRenderer(
                root = staged.rootDir,
                assetManager = context.assets,
                backdropMode = WaterWorldStaticRenderer.BackdropMode.TRANSPARENT_COMPOSITE,
                stagedVisualExecutionResources = stagedGlyphResources,
                stagedMotionProfile = staged.profile,
                transitionRuntimeEnabled = true,
            )
            renderer = candidate
            glyphResourcesInstalled = stagedGlyphResources != null
            candidate.initialize(staged.scene)
            bindGlyphRuntimeListeners(candidate)
            if (photoTextureId > 0) candidate.setExternalPhotoTexture(photoTextureId)
            val readiness = checkNotNull(renderer).productionSceneReadiness()
            fishCount = readiness.fishObjectCount
            residentCount = readiness.residentGroupCount
            renderPassCount = readiness.renderPassCount
            check(readiness.fishObjectCount == 4 && readiness.fishMeshCount == 4 &&
                readiness.fishMeshTopologies.all { it.vertexCount == 119 && it.indexCount == 576 }
            ) {
                "FOUR_FISH_MESH_CONTRACT:${readiness.fishObjectCount}/${readiness.fishMeshCount}"
            }
            check(readiness.residentGroupCount == 5) { "FIVE_RESIDENT_GROUP_CONTRACT:${readiness.residentGroupCount}" }
            check(readiness.renderPassCount == 11) { "WATER_WORLD_RENDER_GRAPH_CONTRACT:${readiness.renderPassCount}" }
            sceneReady = true
            sceneStartedNs = System.nanoTime()
            val sceneEngineAccepted = SceneEngineReadiness.onRendererSceneBound(
                sceneGeneration = candidate.diagnosticSceneGeneration,
                glContextGeneration = glContextGeneration,
                renderPassCount = readiness.renderPassCount,
                fishObjectCount = readiness.fishObjectCount,
                residentGroupCount = readiness.residentGroupCount,
                sceneBindingCount = staged.scene.bindings.size,
                glyphResourceVersion = stagedGlyphResources?.resourceVersion,
                threadId = Thread.currentThread().id,
            )
            emit("TAB3_SCENE_ENGINE_RECEIPT", mapOf(
                "state" to if (sceneEngineAccepted) "SCENE_RENDERER_BOUND" else "SCENE_RENDERER_BIND_REJECTED",
                "sceneGeneration" to candidate.diagnosticSceneGeneration,
                "glContextGeneration" to glContextGeneration,
                "renderPassCount" to readiness.renderPassCount,
                "fishObjectCount" to readiness.fishObjectCount,
                "residentGroupCount" to readiness.residentGroupCount,
                "sceneBindingCount" to staged.scene.bindings.size,
                "glThreadId" to Thread.currentThread().id,
            ))
            emit("TAB3_ORB_SCENE_READY", mapOf("state" to "ORB_SCENE_READY", "glContextGeneration" to glContextGeneration))
            emit("TAB3_FISH_MESH_READY", mapOf(
                "fishObjectCount" to readiness.fishObjectCount,
                "fishMeshCount" to readiness.fishMeshCount,
                "fishMeshTopologies" to readiness.fishMeshTopologies.map {
                    mapOf("objectId" to it.objectId, "vertexCount" to it.vertexCount, "indexCount" to it.indexCount)
                },
            ))
            emit("TAB3_RESIDENT_READY", mapOf("residentGroupCount" to readiness.residentGroupCount, "residentDrawCount" to readiness.residentDrawCount))
            emit("TAB3_RENDER_GRAPH_READY", mapOf("renderPassCount" to readiness.renderPassCount))
            emit("TAB3_COMPOSITE_ALPHA_READY", mapOf(
                "eglAlphaBits" to 8,
                "premultipliedAlpha" to true,
                "outsideOrbAlpha" to 0,
                "backdropMode" to "TRANSPARENT_COMPOSITE",
                "glyphRuntimeEnabled" to true,
            ))
            scheduleFrame()
        } catch (failure: Throwable) {
            emitFailureDiagnostic("ORB_RENDERER_CREATE", failure)
            runCatching { renderer?.release() }
            renderer = null
            sceneReady = false
            failTerminal("ORB_RENDERER_CREATE_${failure.javaClass.simpleName}")
        }
    }

    private val frameLoop = object : Runnable {
        override fun run() {
            renderLoopQueued = false
            if (!hostResumed || released.get() || terminalRenderFailure || eglContext == EGL14.EGL_NO_CONTEXT) return
            if (!renderingActive && firstFrameReported.get()) return
            try {
                tryInitializeScene()
                val activeRenderer = renderer ?: return scheduleFrame(100L)
                if (photoTextureId == 0) {
                    if (uploadPhotoTexture()) {
                        activeRenderer.setExternalPhotoTexture(photoTextureId)
                        emitPhotoTextureBound()
                    } else return scheduleFrame(100L)
                }
                val startNs = System.nanoTime()
                activeRenderer.pollCoreVolumeUpload()
                coreReady = activeRenderer.isCoreVolumeReady
                if (!coreReady) {
                    if (activeRenderer.coreVolumeLifecycleState == com.example.waterworld.volume.assets.WaterWorldCoreVolumeLifecycleState.CORE_VOLUME_ERROR) {
                        failTerminal("CORE_VOLUME_${activeRenderer.coreVolumeStatusMessage.take(96)}")
                        return
                    }
                    clearTransparentSurface()
                    check(EGL14.eglSwapBuffers(eglDisplay, eglSurface)) { "EGL_SWAP_BUFFERS_FAILED" }
                    scheduleFrame(100L)
                    return
                }
                if (glyphResourcesInstalled) {
                    runCatching { serviceGlyphRuntime(activeRenderer) }
                        .onFailure { failure ->
                            glyphAttemptRuntimeReady = false
                            glyphRuntimeFailure = failure.message ?: failure.javaClass.simpleName
                            emitFailureDiagnostic("GLYPH_RUNTIME_SERVICE", failure)
                            emitGlyphEvent("TAB3_GLYPH_RUNTIME_UNAVAILABLE", mapOf(
                                "state" to "GLYPH_RUNTIME_FAILED",
                                "errorCode" to failure.javaClass.simpleName,
                                "errorMessage" to (failure.message ?: "").take(512),
                            ))
                        }
                }
                val nowSeconds = (System.nanoTime() - sceneStartedNs) / 1_000_000_000.0
                val snapshot = WaterWorldMotionEvaluator.evaluate(
                    profile = checkNotNull(stagedScene).profile,
                    timeSeconds = nowSeconds,
                    frameId = frameSequence,
                    randomSeed = checkNotNull(stagedScene).profile.deterministicSeed,
                )
                val receipt = activeRenderer.renderDynamic(
                    snapshot = snapshot,
                    mode = WaterWorldRenderGraph.DiagnosticMode.FINAL_SCENE,
                    includeTransitionOverlay = glyphAttemptRuntimeReady,
                )
                check(receipt.optInt("passCount", 0) == 11) { "RENDER_GRAPH_FRAME_PASS_COUNT_MISMATCH" }
                val externalFrameId = activeRenderer.onExternalSurfaceFrameSubmitted()
                compositeScene(activeRenderer.finalTargetTextureId, activeRenderer.activeOpticalConfig?.sphereCenterPx
                    ?: error("OPTICAL_CONFIG_NOT_READY"), activeRenderer.activeOpticalConfig?.sphereOuterRadiusPx
                    ?: error("ORB_RADIUS_NOT_READY"))
                val swapped = EGL14.eglSwapBuffers(eglDisplay, eglSurface)
                check(swapped) { "EGL_SWAP_BUFFERS_FAILED" }
                activeRenderer.onExternalSurfaceFramePresented(externalFrameId)
                frameSequence += 1L
                if (!orbGlReady) {
                    orbGlReady = true
                    // Real GPU completion receipt: 11-pass graph rendered and the frame
                    // was accepted by eglSwapBuffers on this GL thread. This is the only
                    // point that marks ORB/WATERLIGHT GPU READY for this context generation.
                    ProductionGpuReadiness.onCompositeFramePresented(
                        contextGeneration = glContextGeneration,
                        glRenderer = glRenderer,
                        frameSequence = frameSequence,
                        renderPassCount = receipt.optInt("passCount", 0),
                        fishObjectCount = fishCount,
                        residentGroupCount = residentCount,
                    )
                    emit("TAB3_ORB_GL_READY", mapOf(
                        "state" to "ORB_GL_READY",
                        "glContextGeneration" to glContextGeneration,
                        "frameSequence" to frameSequence,
                        "framePresented" to true,
                        "eglContext" to eglContext.toString(),
                        "eglSurface" to eglSurface.toString(),
                    ))
                }
                val durationMs = (System.nanoTime() - startNs) / 1_000_000.0
                lastFrameDurationMs = durationMs
                val reportedPasses = receipt.optInt("passCount", 0)
                if (frameSequence == 1L || frameSequence % 30L == 0L) {
                    emit("TAB3_FRAME_PRESENTED", mapOf(
                        "frameSequence" to frameSequence,
                        "frameDurationMs" to durationMs,
                        "renderPassCount" to reportedPasses,
                        "coreVolumeReady" to coreReady,
                    ))
                }
                scheduleNameStableGlyphSurfaceProof(activeRenderer)
                if (hostResumed && !released.get() && coreReady && firstFrameReported.compareAndSet(false, true)) {
                    val suppressionPayload = diagnosticPayload(mapOf(
                        "trigger" to "RGBA_FRAME_SWAPPED_AFTER_FOUR_FISH_AND_FIVE_RESIDENTS_READY",
                    ))
                    val presentedSurface = surfaceTextureRef
                    Handler(context.mainLooper).post {
                        if (!released.get() && firstFrameReported.get() && presentedSurface != null && surfaceTextureRef === presentedSurface) {
                            onFirstFramePresented(suppressionPayload)
                        }
                    }
                }
                scheduleFrame(FRAME_INTERVAL_MS)
            } catch (failure: Throwable) {
                emitFailureDiagnostic("ORB_RENDERER_FIRST_DRAW", failure)
                recoverGlAfterFailure("ORB_RENDERER_FIRST_DRAW", failure)
            }
        }
    }

    /**
     * A Surface gets one explicit GL teardown/recreate attempt. Further failures become
     * terminal for this Surface and wait for TextureView to deliver a genuinely new one.
     */
    private fun recoverGlAfterFailure(stage: String, failure: Throwable) {
        if (released.get()) return
        val texture = surfaceTextureRef
        if (texture == null || glRecoveryAttemptsThisSurface >= MAX_GL_RECOVERY_ATTEMPTS_PER_SURFACE) {
            emit("TAB3_GL_RECOVERY_EXHAUSTED", mapOf(
                "stage" to stage,
                "attempts" to glRecoveryAttemptsThisSurface,
                "hasSurface" to (texture != null),
                "glContextGeneration" to glContextGeneration,
            ))
            failTerminal("GL_RECOVERY_EXHAUSTED_${failure.javaClass.simpleName}")
            runCatching { releaseEgl() }
            return
        }

        glRecoveryAttemptsThisSurface += 1
        val wasPresented = firstFrameReported.get()
        terminalRenderFailure = false
        emit("TAB3_GL_RECOVERY_ATTEMPT", mapOf(
            "stage" to stage,
            "attempt" to glRecoveryAttemptsThisSurface,
            "maxAttempts" to MAX_GL_RECOVERY_ATTEMPTS_PER_SURFACE,
            "previousGeneration" to glContextGeneration,
            "previouslyPresented" to wasPresented,
        ))
        try {
            releaseEgl()
            firstFrameReported.set(wasPresented)
            createEgl(texture)
            tryInitializeScene()
            check(eglContext != EGL14.EGL_NO_CONTEXT && !terminalRenderFailure) {
                "GL_RECOVERY_CONTEXT_NOT_READY"
            }
            if (assetsReady) check(sceneReady) { "GL_RECOVERY_SCENE_NOT_READY" }
            emit("TAB3_GL_RECOVERY_READY", mapOf(
                "attempt" to glRecoveryAttemptsThisSurface,
                "glContextGeneration" to glContextGeneration,
                "orbSceneReady" to sceneReady,
            ))
            scheduleFrame()
        } catch (recoveryFailure: Throwable) {
            emitFailureDiagnostic("GL_RECOVERY_RECREATE", recoveryFailure)
            firstFrameReported.set(wasPresented)
            failTerminal("GL_RECOVERY_${recoveryFailure.javaClass.simpleName}")
            runCatching { releaseEgl() }
        }
    }

    private var lastGlyphStatusSignature: String? = null
    private var lastGlyphPrewarmSignature: String? = null

    private fun bindGlyphRuntimeListeners(activeRenderer: WaterWorldStaticRenderer) {
        activeRenderer.setOrbGlyphEvidenceFinalizedListener { transitionId, runtimeDirectory, state, error ->
            val paths = glyphRuntimePathsByTransitionId.remove(transitionId)
            val diagnosticDirectory = paths?.diagnosticTransitionDirectory(transitionId)
            if (diagnosticDirectory == null) {
                emitGlyphEvent("TAB3_GLYPH_EVIDENCE_INCOMPLETE", mapOf(
                    "transitionId" to transitionId,
                    "runtimeEvidenceState" to state,
                    "runtimeEvidenceError" to error,
                    "diagnosticEvidenceState" to "NOT_CONFIGURED",
                    "diagnosticWriteFailure" to "ATTEMPT_EVIDENCE_DIRECTORY_MISSING",
                    "renderRuntimeContinued" to true,
                ))
            } else {
                WaterWorldProductionPreloader.copyEvidenceTreeAsync(runtimeDirectory, diagnosticDirectory) { copyError ->
                    val payload = mapOf(
                        "transitionId" to transitionId,
                        "runtimeEvidenceState" to state,
                        "runtimeEvidenceError" to error,
                        "diagnosticEvidenceState" to if (copyError == null) "COPIED" else "INCOMPLETE",
                        "diagnosticWriteFailure" to copyError,
                        "diagnosticDirectory" to diagnosticDirectory.absolutePath,
                        "renderRuntimeContinued" to true,
                    )
                    Log.i(TAG, "TAB3_GLYPH_EVIDENCE_FINALIZED $payload")
                    onDiagnostic("TAB3_GLYPH_EVIDENCE_FINALIZED", diagnosticPayload(payload))
                    if (!released.get()) emitGlyphEvent("TAB3_GLYPH_EVIDENCE_FINALIZED", payload)
                }
            }
        }
        activeRenderer.setOrbGlyphT0RuntimeEventListener { event, atNs, details ->
            val payload = jsonObjectToMap(details) + ("runtimeEventAtNs" to atNs)
            emitGlyphEvent("TAB3_GLYPH_$event", payload)
            if (event == "T0_FRAME_BLIT_COMPLETED") {
                scheduleT0SurfacePixelCopy(details.optLong("candidateFrameId", 0L))
            }
        }
        activeRenderer.setOrbGlyphTransitionListener { status ->
            val signature = "${status.transitionId}|${status.state}|${status.nearestKeyframe}|${(status.progress * 10f).toInt()}"
            if (signature != lastGlyphStatusSignature || status.state in setOf(
                    OrbGlyphTransitionController.TransitionState.COMPLETE,
                    OrbGlyphTransitionController.TransitionState.FAILED,
                    OrbGlyphTransitionController.TransitionState.CANCELLED,
                    OrbGlyphTransitionController.TransitionState.CONTEXT_LOST,
                )
            ) {
                lastGlyphStatusSignature = signature
                emitGlyphEvent("TAB3_GLYPH_RUNTIME_STATUS", glyphStatusPayload(status))
            }
            if (status.state == OrbGlyphTransitionController.TransitionState.ATTEMPT_READY &&
                status.transitionId == glyphTransitionRequest?.transitionId
            ) {
                glyphTransitionPreparedId = status.transitionId
                glyphPreparationQueuedId = null
                glyphAttemptRuntimeReady = true
                glyphRuntimeFailure = null
                emitGlyphEvent("TAB3_GLYPH_ATTEMPT_READY", glyphStatusPayload(status) + mapOf(
                    "preparedBeforeStageTrigger" to true,
                    "readinessStage" to "ATTEMPT_READY",
                ))
                emitGlyphEvent("TAB3_GLYPH_RUNTIME_READY", glyphStatusPayload(status) + mapOf(
                    "state" to "GLYPH_RUNTIME_READY",
                    "glContextGeneration" to glContextGeneration,
                    "attemptId" to attemptId,
                    "photoSha256" to photoSha256,
                    "geometryVersion" to glyphControlRef.get()?.geometryVersion,
                    "cpuResourcesReady" to glyphCpuResourcesReady,
                ))
            }
            if (status.state == OrbGlyphTransitionController.TransitionState.COMPLETE &&
                !status.transitionId.isNullOrBlank() && status.transitionId == glyphTransitionRequest?.transitionId &&
                glyphRuntimeCompletedFrameId == 0L
            ) {
                glyphRuntimeCompletedFrameId = activeRenderer.currentPresentedFrameId()
                emitGlyphEvent("TAB3_GLYPH_RUNTIME_COMPLETE", glyphStatusPayload(status) + mapOf(
                    "frameSequence" to glyphRuntimeCompletedFrameId,
                    "drawPassSequence" to glyphRuntimeCompletedFrameId,
                    "orbErase" to 1f,
                    "coreAlpha" to 0f,
                ))
                scheduleFinalGlyphSurfacePixelCopy(glyphRuntimeCompletedFrameId, status.transitionId)
            }
            if (status.state in setOf(
                    OrbGlyphTransitionController.TransitionState.FAILED,
                    OrbGlyphTransitionController.TransitionState.CANCELLED,
                    OrbGlyphTransitionController.TransitionState.CONTEXT_LOST,
                )
            ) {
                glyphAttemptRuntimeReady = false
                glyphRuntimeFailure = status.errorMessage ?: status.errorCode?.name ?: status.state.name
                emitGlyphEvent("TAB3_GLYPH_RUNTIME_FAILURE", glyphStatusPayload(status) + mapOf(
                    "errorCode" to status.errorCode?.name,
                    "errorMessage" to status.errorMessage?.take(240),
                ))
            }
        }
        activeRenderer.setOrbGlyphPrewarmStateChangedListener { status ->
            val signature = "${status.prewarmId}|${status.state}|${status.readinessStage}|${status.currentCaptureId}|${status.completedCaptureCount}"
            if (signature != lastGlyphPrewarmSignature) {
                lastGlyphPrewarmSignature = signature
                emitGlyphEvent("TAB3_GLYPH_PREWARM_STATUS", mapOf(
                    "prewarmId" to status.prewarmId,
                    "state" to status.state,
                    "readinessStage" to status.readinessStage.name,
                    "completedCaptureCount" to status.completedCaptureCount,
                    "totalCaptureCount" to status.totalCaptureCount,
                    "currentCaptureId" to status.currentCaptureId,
                    "snapshotFingerprint" to status.snapshotFingerprint,
                    "sceneGeneration" to status.sceneGeneration,
                    "glContextGeneration" to status.glContextGeneration,
                    "errorCode" to status.errorCode,
                    "errorMessage" to status.errorMessage?.take(240),
                ))
            }
        }
    }

    private data class SurfacePixelProof(
        val pngBytes: ByteArray,
        val pngSha256: String,
        val width: Int,
        val height: Int,
        val visiblePixelCount: Long,
        val distinctColorBucketCount: Int,
        val observedAtUptimeMs: Long,
    )

    /** Copies and decodes the actual TextureView Surface buffer; a GL swap alone is not proof. */
    private fun captureSurfacePixelProof(
        onSuccess: (SurfacePixelProof) -> Unit,
        onFailure: (String) -> Unit,
    ) {
        val expectedSurface = surface
        val width = surfaceWidth
        val height = surfaceHeight
        val mainHandler = Handler(context.mainLooper)
        if (expectedSurface == null || !expectedSurface.isValid || width <= 0 || height <= 0) {
            onFailure("SURFACE_NOT_READY")
            return
        }
        mainHandler.post {
            if (released.get() || surface !== expectedSurface || !expectedSurface.isValid) {
                onFailure("SURFACE_REPLACED_BEFORE_PIXELCOPY")
                return@post
            }
            val bitmap = runCatching { Bitmap.createBitmap(width, height, Bitmap.Config.ARGB_8888) }
                .getOrElse { failure ->
                    onFailure("PIXELCOPY_BITMAP_ALLOCATION:${failure.javaClass.simpleName}")
                    return@post
                }
            try {
                PixelCopy.request(expectedSurface, bitmap, { result ->
                    if (result != PixelCopy.SUCCESS) {
                        bitmap.recycle()
                        onFailure("PIXELCOPY_RESULT:$result")
                        return@request
                    }
                    try {
                        val proof = encodeAndValidateSurface(bitmap)
                        onSuccess(proof)
                    } catch (failure: Throwable) {
                        onFailure("PIXELCOPY_IMAGE_INVALID:${failure.message ?: failure.javaClass.simpleName}")
                    } finally {
                        if (!bitmap.isRecycled) bitmap.recycle()
                    }
                }, mainHandler)
            } catch (failure: Throwable) {
                if (!bitmap.isRecycled) bitmap.recycle()
                onFailure("PIXELCOPY_REQUEST:${failure.message ?: failure.javaClass.simpleName}")
            }
        }
    }

    private fun encodeAndValidateSurface(bitmap: Bitmap): SurfacePixelProof {
        check(bitmap.width > 0 && bitmap.height > 0) { "PIXELCOPY_EMPTY_DIMENSIONS" }
        val png = ByteArrayOutputStream().use { output ->
            check(bitmap.compress(Bitmap.CompressFormat.PNG, 100, output)) { "PIXELCOPY_PNG_ENCODING_FAILED" }
            output.toByteArray()
        }
        check(png.isNotEmpty()) { "PIXELCOPY_PNG_EMPTY" }
        val decoded = BitmapFactory.decodeByteArray(png, 0, png.size)
            ?: error("PIXELCOPY_PNG_DECODE_FAILED")
        try {
            check(decoded.width == bitmap.width && decoded.height == bitmap.height) { "PIXELCOPY_PNG_DIMENSIONS_MISMATCH" }
            val pixels = IntArray(decoded.width * decoded.height)
            decoded.getPixels(pixels, 0, decoded.width, 0, 0, decoded.width, decoded.height)
            var visible = 0L
            val colorBuckets = HashSet<Int>(64)
            val colorSampleStep = maxOf(1, pixels.size / 16_384)
            pixels.forEachIndexed { index, color ->
                if (Color.alpha(color) > 8) visible++
                if (index % colorSampleStep == 0 && Color.alpha(color) > 8 && colorBuckets.size < 64) {
                    val bucket = ((Color.red(color) shr 4) shl 8) or
                        ((Color.green(color) shr 4) shl 4) or (Color.blue(color) shr 4)
                    colorBuckets += bucket
                }
            }
            check(visible >= maxOf(8L, (pixels.size / 2_000).toLong())) { "PIXELCOPY_SURFACE_BLANK" }
            check(colorBuckets.size > 1) { "PIXELCOPY_SURFACE_MONOCHROME" }
            return SurfacePixelProof(
                pngBytes = png,
                pngSha256 = sha256(png),
                width = decoded.width,
                height = decoded.height,
                visiblePixelCount = visible,
                distinctColorBucketCount = colorBuckets.size,
                observedAtUptimeMs = SystemClock.uptimeMillis(),
            )
        } finally {
            decoded.recycle()
        }
    }

    private fun persistSurfaceProof(
        directory: File,
        fileName: String,
        proof: SurfacePixelProof,
        onSaved: (String?) -> Unit,
    ) {
        try {
            glyphPreparationExecutor.execute {
                val failure = runCatching {
                    check(directory.isDirectory || directory.mkdirs()) { "SURFACE_PROOF_EVIDENCE_DIR_CREATE_FAILED" }
                    File(directory, fileName).writeBytes(proof.pngBytes)
                }.exceptionOrNull()
                glHandler.post { onSaved(failure?.message ?: failure?.javaClass?.simpleName) }
            }
        } catch (failure: Throwable) {
            glHandler.post { onSaved("SURFACE_PROOF_EVIDENCE_QUEUE:${failure.javaClass.simpleName}") }
        }
    }

    private fun scheduleT0SurfacePixelCopy(candidateFrameId: Long) {
        if (candidateFrameId <= 0L || released.get()) return
        if (candidateFrameId != t0PixelCopyCandidateFrameId) {
            t0PixelCopyCandidateFrameId = candidateFrameId
            t0PixelCopyAttemptCount = 0
            t0PixelCopyProofAccepted = false
        }
        if (t0PixelCopyProofAccepted || t0PixelCopyAttemptCount >= MAX_SURFACE_PIXELCOPY_ATTEMPTS ||
            !t0PixelCopyInFlight.compareAndSet(false, true)
        ) return
        t0PixelCopyAttemptCount++
        captureSurfacePixelProof(
            onSuccess = { proof ->
                val directory = glyphPrewarmEvidenceDirectory
                if (directory == null) {
                    finishT0PixelCopyFailure(candidateFrameId, "PREWARM_EVIDENCE_DIRECTORY_MISSING")
                    return@captureSurfacePixelProof
                }
                persistSurfaceProof(directory, "t0_surface_proof.png", proof) { persistFailure ->
                    if (persistFailure != null || released.get() || candidateFrameId != t0PixelCopyCandidateFrameId) {
                        finishT0PixelCopyFailure(candidateFrameId, persistFailure ?: "ATTEMPT_CHANGED_AFTER_PIXELCOPY")
                        return@persistSurfaceProof
                    }
                    val activeRenderer = renderer
                    val accepted = activeRenderer?.confirmOrbGlyphT0SurfaceProof(
                        candidateFrameId = candidateFrameId,
                        width = proof.width,
                        height = proof.height,
                        pngSha256 = proof.pngSha256,
                    ) == true
                    if (accepted) {
                        t0PixelCopyProofAccepted = true
                        t0PixelCopyInFlight.set(false)
                        emitGlyphEvent("TAB3_GLYPH_T0_SURFACE_PROOF_ACCEPTED", mapOf(
                            "candidateFrameId" to candidateFrameId,
                            "presentationEvidence" to "ANDROID_SURFACE_PIXELCOPY_DECODED_NONBLANK_PNG",
                            "pixelCopyPngSha256" to proof.pngSha256,
                            "surfaceProofRelativePath" to "transition/glyph_runtime/prewarm/t0_surface_proof.png",
                            "surfaceWidth" to proof.width,
                            "surfaceHeight" to proof.height,
                            "visiblePixelCount" to proof.visiblePixelCount,
                            "distinctColorBucketCount" to proof.distinctColorBucketCount,
                        ))
                    } else {
                        finishT0PixelCopyFailure(candidateFrameId, "RUNTIME_T0_SURFACE_PROOF_REJECTED")
                    }
                }
            },
            onFailure = { result -> finishT0PixelCopyFailure(candidateFrameId, result) },
        )
    }

    private fun finishT0PixelCopyFailure(candidateFrameId: Long, result: String) {
        t0PixelCopyInFlight.set(false)
        if (released.get() || candidateFrameId != t0PixelCopyCandidateFrameId) return
        glHandler.post {
            renderer?.recordOrbGlyphT0SurfaceProofFailure(candidateFrameId, result)
            emitGlyphEvent("TAB3_GLYPH_T0_SURFACE_PROOF_FAILURE", mapOf(
                "candidateFrameId" to candidateFrameId,
                "errorCode" to "T0_SURFACE_PIXELCOPY_FAILED",
                "errorMessage" to result.take(240),
            ))
        }
        if (t0PixelCopyAttemptCount < MAX_SURFACE_PIXELCOPY_ATTEMPTS) {
            Handler(context.mainLooper).postDelayed({ scheduleT0SurfacePixelCopy(candidateFrameId) }, SURFACE_PIXELCOPY_RETRY_DELAY_MS)
        }
    }

    private fun scheduleFinalGlyphSurfacePixelCopy(frameId: Long, transitionId: String) {
        if (frameId <= 0L || transitionId.isBlank() || released.get()) return
        if (glyphPixelCopyCandidateFrameId != frameId) {
            glyphPixelCopyCandidateFrameId = frameId
            glyphPixelCopyAttemptCount = 0
        }
        if (glyphFinalPixelCopyAccepted || glyphPixelCopyAttemptCount >= MAX_SURFACE_PIXELCOPY_ATTEMPTS ||
            !glyphPixelCopyInFlight.compareAndSet(false, true)
        ) return
        glyphPixelCopyAttemptCount++
        val request = glyphTransitionRequest?.takeIf { it.transitionId == transitionId } ?: run {
            glyphPixelCopyInFlight.set(false)
            return
        }
        val control = glyphControlRef.get()
        if (control?.identity == null || control.sceneStage != "ORB_TO_NAME") {
            glyphPixelCopyInFlight.set(false)
            return
        }
        captureSurfacePixelProof(
            onSuccess = { proof ->
                persistSurfaceProof(request.evidenceDirectory, "orb_dissolve_surface_proof.png", proof) { persistFailure ->
                    glyphPixelCopyInFlight.set(false)
                    val latestControl = glyphControlRef.get()
                    if (persistFailure != null || released.get() || latestControl?.identity != control.identity ||
                        latestControl.geometryVersion != control.geometryVersion || latestControl.sceneStage != "ORB_TO_NAME"
                    ) {
                        emitGlyphEvent("TAB3_GLYPH_ORB_DISSOLVE_PIXELCOPY_REJECTED", mapOf(
                            "transitionId" to transitionId,
                            "errorCode" to (persistFailure ?: "ATTEMPT_OR_STAGE_CHANGED"),
                        ))
                        retryFinalGlyphPixelCopy(frameId, transitionId)
                        return@persistSurfaceProof
                    }
                    glyphFinalPixelCopyAccepted = true
                    val actualFrameId = renderer?.currentPresentedFrameId() ?: 0L
                    emitGlyphEvent("TAB3_GLYPH_ORB_DISSOLVE_SURFACE_PROOF", mapOf(
                        "transitionId" to transitionId,
                        "classIndex" to request.species.classIndex,
                        "speciesKey" to request.species.speciesKey,
                        "displayNameZh" to request.species.displayNameZh,
                        "glyphPathId" to request.glyphMaskIdentitySha256,
                        "geometryVersion" to control.geometryVersion,
                        "stage" to "ORB_TO_NAME",
                        "frameSequence" to actualFrameId,
                        "drawPassSequence" to actualFrameId,
                        "pixelCopyPngSha256" to proof.pngSha256,
                        "surfaceProofRelativePath" to "orb_dissolve_surface_proof.png",
                        "surfaceWidth" to proof.width,
                        "surfaceHeight" to proof.height,
                        "visiblePixelCount" to proof.visiblePixelCount,
                        "distinctColorBucketCount" to proof.distinctColorBucketCount,
                        "observedAtUptimeMs" to proof.observedAtUptimeMs,
                        "horizontalStretchProgress" to 1f,
                        "coreAlpha" to 0f,
                    ))
                }
            },
            onFailure = { result ->
                glyphPixelCopyInFlight.set(false)
                emitGlyphEvent("TAB3_GLYPH_ORB_DISSOLVE_PIXELCOPY_REJECTED", mapOf(
                    "transitionId" to transitionId,
                    "errorCode" to "PIXELCOPY_FAILED",
                    "errorMessage" to result.take(240),
                ))
                retryFinalGlyphPixelCopy(frameId, transitionId)
            },
        )
    }

    private fun retryFinalGlyphPixelCopy(frameId: Long, transitionId: String) {
        if (!released.get() && !glyphFinalPixelCopyAccepted && glyphPixelCopyAttemptCount < MAX_SURFACE_PIXELCOPY_ATTEMPTS) {
            Handler(context.mainLooper).postDelayed({ scheduleFinalGlyphSurfacePixelCopy(frameId, transitionId) }, SURFACE_PIXELCOPY_RETRY_DELAY_MS)
        }
    }

    private fun scheduleNameStableGlyphSurfaceProof(activeRenderer: WaterWorldStaticRenderer) {
        if (!glyphFinalPixelCopyAccepted || glyphNameStablePixelCopyAccepted || released.get() ||
            glyphNameStablePixelCopyAttemptCount >= MAX_SURFACE_PIXELCOPY_ATTEMPTS ||
            !glyphPixelCopyInFlight.compareAndSet(false, true)
        ) return
        val control = glyphControlRef.get() ?: run { glyphPixelCopyInFlight.set(false); return }
        if (control.sceneStage != "SPECIES_NAME_REVEAL" || control.geometryVersion <= 0L) {
            glyphPixelCopyInFlight.set(false)
            return
        }
        val request = glyphTransitionRequest ?: run { glyphPixelCopyInFlight.set(false); return }
        if (request.species.classIndex != control.identity?.classIndex ||
            request.species.speciesKey != control.identity.speciesKey ||
            request.species.displayNameZh != control.identity.displayNameZh
        ) {
            glyphPixelCopyInFlight.set(false)
            return
        }
        glyphNameStablePixelCopyAttemptCount++
        captureSurfacePixelProof(
            onSuccess = { proof ->
                persistSurfaceProof(request.evidenceDirectory, "glyph_name_stable_surface_proof.png", proof) { persistFailure ->
                    glyphPixelCopyInFlight.set(false)
                    val latestControl = glyphControlRef.get()
                    if (persistFailure != null || released.get() || latestControl != control) {
                        emitGlyphEvent("TAB3_GLYPH_NAME_STABLE_PIXELCOPY_REJECTED", mapOf(
                            "transitionId" to request.transitionId,
                            "errorCode" to (persistFailure ?: "ATTEMPT_OR_STAGE_CHANGED"),
                        ))
                        return@persistSurfaceProof
                    }
                    glyphNameStablePixelCopyAccepted = true
                    val actualFrameId = activeRenderer.currentPresentedFrameId()
                    emitGlyphEvent("TAB3_GLYPH_NAME_STABLE_SURFACE_PROOF", mapOf(
                        "transitionId" to request.transitionId,
                        "classIndex" to request.species.classIndex,
                        "speciesKey" to request.species.speciesKey,
                        "displayNameZh" to request.species.displayNameZh,
                        "glyphPathId" to request.glyphMaskIdentitySha256,
                        "renderer" to "WATER_WORLD_ORB_GLYPH",
                        "stage" to "SPECIES_NAME_REVEAL",
                        "checkpointId" to "KF20",
                        "frameSequence" to actualFrameId,
                        "drawPassSequence" to actualFrameId,
                        "geometryVersion" to control.geometryVersion,
                        "pixelCopyPngSha256" to proof.pngSha256,
                        "surfaceProofRelativePath" to "glyph_name_stable_surface_proof.png",
                        "surfaceWidth" to proof.width,
                        "surfaceHeight" to proof.height,
                        "visiblePixelCount" to proof.visiblePixelCount,
                        "distinctColorBucketCount" to proof.distinctColorBucketCount,
                        "observedAtUptimeMs" to proof.observedAtUptimeMs,
                    ))
                }
            },
            onFailure = { result ->
                glyphPixelCopyInFlight.set(false)
                emitGlyphEvent("TAB3_GLYPH_NAME_STABLE_PIXELCOPY_REJECTED", mapOf(
                    "transitionId" to request.transitionId,
                    "errorCode" to "PIXELCOPY_FAILED",
                    "errorMessage" to result.take(240),
                ))
                if (glyphNameStablePixelCopyAttemptCount < MAX_SURFACE_PIXELCOPY_ATTEMPTS) {
                    glHandler.postDelayed({ scheduleNameStableGlyphSurfaceProof(activeRenderer) }, SURFACE_PIXELCOPY_RETRY_DELAY_MS)
                }
            },
        )
    }

    /**
     * DB R1 FINAL P0-02 GLYPH_GPU_READY: published only from the GL thread after the Glyph
     * prewarm really finished its GPU upload (82-source capture → atlas textures uploaded
     * with hasUploadedAtlas → RG8 curve LUT uploaded → 43 stroke meshes prepared → GL error
     * clean → prewarm identity committed). Composite Orb frames never complete this gate.
     */
    private fun reportGlyphGpuReceiptOnce(prewarm: OrbGlyphTransitionRenderer.PrewarmStatusSnapshot) {
        if (prewarm.state != "READY") return
        if (glyphGpuReceiptReportedGeneration == glContextGeneration) return
        if (prewarm.glContextGeneration != glContextGeneration) return
        val shaderPrograms = prewarm.shaderProgramCount
        val shaderReadyCount = prewarm.shaderProgramReadyCount
        val atlasTextures = prewarm.atlasTextureCount
        val shaderReady = shaderPrograms > 0 && shaderReadyCount == shaderPrograms
        val atlasReady = atlasTextures > 0 && prewarm.completedCaptureCount == prewarm.totalCaptureCount
        val textureReady = prewarm.curveLutUploaded && prewarm.strokeGeometryPrepared > 0
        if (!shaderReady || !atlasReady || !textureReady) return
        val resourceVersion = buildString {
            append("glyph-prewarm:")
            append(prewarm.prewarmId ?: "unknown")
            append(':')
            append(prewarm.snapshotFingerprint ?: "no-snapshot")
        }
        val accepted = ProductionGpuReadiness.onGlyphGpuResourcesUploaded(
            contextGeneration = prewarm.glContextGeneration,
            glRenderer = glRenderer,
            resourceVersion = resourceVersion,
            proof = mapOf(
                "glyphAtlasReady" to "true",
                "shaderReady" to "true",
                "textureUploadReady" to "true",
                "presentationOrUploadProof" to
                    "GLYPH_PREWARM_READY_ATLAS_LUT_STROKES_UPLOADED_GL_ERROR_CLEAN",
                "atlasTextureCount" to atlasTextures.toString(),
                "shaderProgramReadyCount" to "$shaderReadyCount/$shaderPrograms",
                "completedCaptureCount" to "${prewarm.completedCaptureCount}/${prewarm.totalCaptureCount}",
                "curveLutUploaded" to prewarm.curveLutUploaded.toString(),
                "strokeGeometryPrepared" to prewarm.strokeGeometryPrepared.toString(),
                "sceneGeneration" to prewarm.sceneGeneration.toString(),
                "prewarmId" to (prewarm.prewarmId ?: "unreported"),
                "snapshotFingerprint" to (prewarm.snapshotFingerprint ?: "unreported"),
            ),
            threadId = Thread.currentThread().id,
        )
        if (accepted) {
            glyphGpuReceiptReportedGeneration = glContextGeneration
            emitGlyphEvent("TAB3_GLYPH_GPU_READY", mapOf(
                "state" to "GLYPH_GPU_READY",
                "contextGeneration" to prewarm.glContextGeneration,
                "glThreadId" to Thread.currentThread().id,
                "resourceVersion" to resourceVersion,
                "glyphAtlasReady" to true,
                "shaderReady" to true,
                "textureUploadReady" to true,
                "atlasTextureCount" to atlasTextures,
                "shaderProgramReadyCount" to "$shaderReadyCount/$shaderPrograms",
            ))
        }
    }

    /** Runs all Glyph state changes on the owning GL thread beside the four-fish scene. */
    private fun serviceGlyphRuntime(activeRenderer: WaterWorldStaticRenderer) {
        val control = glyphControlRef.get()
        val runtimePaths = glyphRuntimePaths(control)
        val attemptDirectory = runtimePaths.runtimeAttemptDirectory
        if (!attemptDirectory.isDirectory && !attemptDirectory.mkdirs()) {
            emitGlyphEvent("TAB3_GLYPH_RUNTIME_CACHE_UNAVAILABLE", mapOf(
                "errorCode" to "GLYPH_RUNTIME_CACHE_DIRECTORY_UNAVAILABLE",
                "path" to attemptDirectory.absolutePath,
                "diagnosticEvidenceAvailable" to runtimePaths.diagnosticsAvailable,
            ))
            return
        }
        if (!runtimePaths.diagnosticsAvailable && !glyphEvidenceUnavailableReported) {
            glyphEvidenceUnavailableReported = true
            emitGlyphEvent("TAB3_GLYPH_EVIDENCE_INCOMPLETE", mapOf(
                "errorCode" to "ATTEMPT_EVIDENCE_DIRECTORY_MISSING",
                "runtimeCacheDirectory" to attemptDirectory.absolutePath,
                "runtimeContinuesWithoutDiagnosticEvidence" to true,
            ))
        }
        // A software rasterizer (SwiftShader / llvmpipe) cannot sustain the 82-frame 1254² transition
        // capture: every frame is a full-resolution draw plus a 6.3MB PBO readback on the only GL
        // thread, which starves the render loop, starves system_server and eventually takes the whole
        // device down on CI hosts and emulators. Nothing about the visual contract changes on real
        // GPUs; here the Glyph resource fails fast so the stage can run its documented degraded
        // reveal instead of hanging for minutes.
        if (isSoftwareGlRenderer(glRenderer)) {
            if (!glyphSoftwareRendererFatalReported) {
                glyphSoftwareRendererFatalReported = true
                emitGlyphEvent("TAB3_GLYPH_RUNTIME_UNAVAILABLE", mapOf(
                    "errorCode" to "GLYPH_CAPTURE_UNSUPPORTED_SOFTWARE_RENDERER",
                    "errorMessage" to "software rasterizer cannot sustain the 82-frame transition capture",
                    "glRenderer" to glRenderer,
                    "glVendor" to glVendor,
                    "totalCaptureCount" to 0,
                    "captureSkipped" to true,
                    "terminal" to true,
                ))
            }
            return
        }
        // R3 S-02: the 82-frame Glyph prewarm is a process-level, species-independent resource.
        // It no longer waits for geometryVersion > 0 or for a per-attempt id, so it starts as soon
        // as the GL renderer and staged Glyph CPU resources exist, and a later attempt reuses READY.
        val prewarmId = glyphPrewarmId ?: STATIC_GLYPH_PREWARM_ID.also { id ->
            val directory = File(attemptDirectory, "transition/glyph_runtime/prewarm")
            check(directory.isDirectory || directory.mkdirs()) { "GLYPH_PREWARM_EVIDENCE_DIRECTORY_CREATE_FAILED" }
            activeRenderer.startTransitionPrewarm(id, directory)
            glyphPrewarmId = id
            glyphPrewarmEvidenceDirectory = directory
            emitGlyphEvent("TAB3_GLYPH_PREWARM_STARTED", mapOf(
                "prewarmId" to id,
                "prewarmScope" to "PROCESS_STATIC",
                "sessionId" to sessionId,
                "attemptId" to attemptId,
                "sourceCommit" to AI_ORB_GLYPH_SOURCE_COMMIT,
                "evidenceRelativePath" to "transition/glyph_runtime/prewarm",
            ))
        }
        val prewarm = activeRenderer.serviceTransitionPrewarm(prewarmId)
        if (prewarm.state == "READY") {
            reportGlyphGpuReceiptOnce(prewarm)
        }
        if (prewarm.state in setOf("FAILED", "TIMEOUT", "CANCELLED", "CONTEXT_LOST")) {
            emitGlyphEvent("TAB3_GLYPH_PREWARM_FAILURE", mapOf(
                "prewarmId" to prewarmId,
                "state" to prewarm.state,
                "errorCode" to prewarm.errorCode,
                "errorMessage" to prewarm.errorMessage?.take(240),
            ))
            return
        }
        val activeControl = control ?: return
        if (activeControl.geometryVersion <= 0L) return

        val identity = activeControl.identity ?: return
        val canonical = productionSpeciesByIndex?.get(identity.classIndex)
        if (canonical == null || canonical.speciesKey != identity.speciesKey ||
            canonical.displayNameZh != identity.displayNameZh
        ) {
            emitGlyphEvent("TAB3_GLYPH_SPECIES_IDENTITY_REJECTED", mapOf(
                "classIndex" to identity.classIndex,
                "speciesKey" to identity.speciesKey,
                "classifierDisplayNameZh" to identity.displayNameZh,
                "expectedClassMapKey" to canonical?.speciesKey,
                "expectedClassMapDisplayNameZh" to canonical?.displayNameZh,
                "errorCode" to "CLASSIFIER_CLASS_MAP_IDENTITY_MISMATCH",
            ))
            return
        }
        val transitionId = transitionIdFor(identity) ?: return
        if (prewarm.state == "READY" && glyphPreparationQueuedId != transitionId &&
            glyphPreparationTerminalId != transitionId &&
            System.nanoTime() >= (glyphPreparationBackoffUntilNs[transitionId] ?: 0L) &&
            glyphTransitionPreparedId != transitionId && glyphTransitionRequest?.transitionId != transitionId
        ) {
            queueGlyphAttemptPreparation(
                activeRenderer = activeRenderer,
                control = activeControl,
                identity = canonical,
                transitionId = transitionId,
                prewarmId = prewarmId,
                prewarm = prewarm,
            )
        }

        if (activeControl.sceneStage == "ORB_TO_NAME" && glyphTransitionPreparedId == transitionId &&
            glyphTransitionActivatedId != transitionId
        ) {
            val request = glyphTransitionRequest ?: return
            val triggerNs = System.nanoTime()
            val evidenceDirectory = request.evidenceDirectory
            val activated = runCatching {
                activeRenderer.activatePreparedProductionOrbGlyphTransition(
                    transitionId = transitionId,
                    stageTriggerNs = triggerNs,
                    attemptEvidenceDirectory = evidenceDirectory,
                )
            }.getOrElse { failure ->
                emitGlyphEvent("TAB3_GLYPH_ACTIVATION_FAILURE", mapOf(
                    "transitionId" to transitionId,
                    "errorCode" to "PREPARED_ATTEMPT_ACTIVATION_EXCEPTION",
                    "errorMessage" to (failure.message ?: failure.javaClass.simpleName).take(240),
                ))
                false
            }
            if (activated) {
                glyphTransitionActivatedId = transitionId
                emitGlyphEvent("TAB3_GLYPH_AUTO_TRIGGER_ACCEPTED", mapOf(
                    "transitionId" to transitionId,
                    "trigger" to "RECOGNITION_STAGE_ORB_TO_NAME",
                    "triggerAtNs" to triggerNs,
                    "classIndex" to identity.classIndex,
                    "speciesKey" to identity.speciesKey,
                    "displayNameZh" to identity.displayNameZh,
                ))
            } else {
                emitGlyphEvent("TAB3_GLYPH_ACTIVATION_REJECTED", mapOf(
                    "transitionId" to transitionId,
                    "errorCode" to "PREPARED_ATTEMPT_NOT_READY",
                    "readinessStage" to activeRenderer.currentOrbGlyphTransitionStatus().state.name,
                ))
            }
        }
    }

    private fun queueGlyphAttemptPreparation(
        activeRenderer: WaterWorldStaticRenderer,
        control: WaterWorldGlyphControl,
        identity: WaterWorldGlyphSpeciesIdentity,
        transitionId: String,
        prewarmId: String,
        prewarm: OrbGlyphTransitionRenderer.PrewarmStatusSnapshot,
    ) {
        val resources = stagedGlyphResources ?: return
        val snapshotFingerprint = prewarm.snapshotFingerprint ?: return
        if (prewarm.sceneGeneration <= 0L || prewarm.glContextGeneration <= 0L) return
        glyphPreparationQueuedId = transitionId
        val runtimePaths = glyphRuntimePaths(control)
        glyphRuntimePathsByTransitionId[transitionId] = runtimePaths
        val requestedAtNs = System.nanoTime()
        glyphPreparationExecutor.execute {
            var glyphMask: OrbGlyphTextMaskFactory.GlyphMask? = null
            try {
                val maskStartedNs = System.nanoTime()
                val authoredStrokes = if (identity.speciesKey == "crucian_carp") resources.requireForCrucian() else null
                val maskCache = glyphMaskPrewarmCache
                val cachedSnapshot = maskCache?.snapshotOf(identity.speciesKey)
                val cachedMask = maskCache?.take(identity.speciesKey)
                val cacheHit = cachedMask != null
                var usedForcedFallbackFont = false
                glyphMask = cachedMask ?: runCatching {
                    OrbGlyphTextMaskFactory.createMask(
                        text = identity.displayNameZh,
                        assets = context.assets,
                        authoredStrokes = authoredStrokes,
                    )
                }.getOrElse { frozenFailure ->
                    // Single bounded rescue: ignore the frozen matrix and route every character to the
                    // packaged Noto face. This is the class of failure that produced
                    // `GLYPH_MASK_BUILD_FAILED` for a name with a coverage gap; it must not be fatal.
                    usedForcedFallbackFont = true
                    emitGlyphEvent("TAB3_GLYPH_FROZEN_MAPPING_RESCUE", mapOf(
                        "transitionId" to transitionId,
                        "speciesKey" to identity.speciesKey,
                        "displayNameZh" to identity.displayNameZh,
                        "frozenError" to (frozenFailure.message ?: frozenFailure.javaClass.simpleName).take(240),
                        "rescueFont" to OrbGlyphTextMaskFactory.FALLBACK_FONT,
                    ))
                    OrbGlyphTextMaskFactory.createMask(
                        text = identity.displayNameZh,
                        assets = context.assets,
                        authoredStrokes = authoredStrokes,
                        forceFallbackFont = true,
                    )
                }
                if (cacheHit && maskCache != null) {
                    WaterWorldProductionPreloader.requestGlyphMaskRefill(
                        cache = maskCache,
                        context = context,
                        resources = resources,
                        speciesKey = identity.speciesKey,
                    )
                }
                check(glyphMask.glyphCoverageStatus == "FULL") {
                    "GLYPH_FONT_COVERAGE_NOT_FULL:${glyphMask.glyphCoverageStatus}"
                }
                val glyphHash = glyphMask.identitySha256()
                val metrics = glyphPathMetrics(glyphMask, identity.displayNameZh)
                val completedAtNs = System.nanoTime()
                val runtimeDirectory = runtimePaths.runtimeTransitionDirectory(transitionId)
                check(runtimeDirectory.isDirectory || runtimeDirectory.mkdirs()) {
                    "GLYPH_ATTEMPT_RUNTIME_DIRECTORY_CREATE_FAILED"
                }
                val seed = seedFor(transitionId)
                val request = OrbGlyphTransitionRenderer.TransitionRequest(
                    species = DemoSpeciesCatalog.DemoSpecies(
                        classIndex = identity.classIndex,
                        speciesKey = identity.speciesKey,
                        displayNameZh = identity.displayNameZh,
                    ),
                    glyphMask = glyphMask,
                    seed = seed,
                    glyphMaskIdentitySha256 = glyphHash,
                    evidenceDirectory = runtimeDirectory,
                    transitionId = transitionId,
                    attemptStartedNs = requestedAtNs,
                    prewarmId = prewarmId,
                    glyphCpuBuildDurationNs = if (cacheHit) {
                        ((cachedSnapshot?.buildMs ?: 0.0) * 1_000_000.0).toLong().coerceAtLeast(0L)
                    } else (completedAtNs - maskStartedNs).coerceAtLeast(0L),
                    glyphCpuBuildCompletedAtNs = completedAtNs,
                    prewarmSnapshotFingerprint = snapshotFingerprint,
                    prewarmSceneGeneration = prewarm.sceneGeneration,
                    prewarmGlContextGeneration = prewarm.glContextGeneration,
                    visualExecutionResources = resources,
                    preparedBeforeUserClick = true,
                )
                glyphMask = null // The transition runtime now owns this exact mask instance.
                val event = mapOf(
                    "transitionId" to transitionId,
                    "classIndex" to identity.classIndex,
                    "speciesKey" to identity.speciesKey,
                    "displayNameZh" to identity.displayNameZh,
                    "glyphMaskIdentitySha256" to glyphHash,
                    "glyphPathId" to glyphHash,
                    "glyphWidth" to request.glyphMask.width,
                    "glyphHeight" to request.glyphMask.height,
                    "glyphBounds" to mapOf(
                        "left" to request.glyphMask.glyphBounds.left,
                        "top" to request.glyphMask.glyphBounds.top,
                        "right" to request.glyphMask.glyphBounds.right,
                        "bottom" to request.glyphMask.glyphBounds.bottom,
                    ),
                    "expectedCharacterCount" to metrics.characterCount,
                    "builtCharacterCount" to metrics.characterCount,
                    "contourCount" to metrics.contourCount,
                    "totalPathLengthPx" to metrics.perimeterPx,
                    "glyphGeometryVersion" to control.geometryVersion,
                    "fontSha256" to request.glyphMask.glyphFontSha256,
                    "fontMapping" to request.glyphMask.glyphFontMapping,
                    "glyphCoverageStatus" to request.glyphMask.glyphCoverageStatus,
                    "glyphForcedFallbackFont" to usedForcedFallbackFont,
                    "prewarmId" to prewarmId,
                    "prewarmSnapshotFingerprint" to snapshotFingerprint,
                    "prewarmSceneGeneration" to prewarm.sceneGeneration,
                    "prewarmGlContextGeneration" to prewarm.glContextGeneration,
                    "preparedBeforeStageTrigger" to true,
                    "glyphCpuBuildDurationNs" to request.glyphCpuBuildDurationNs,
                    "glyphCpuBuildSource" to if (cacheHit) "APPLICATION_PREWARM_CACHE" else "ATTEMPT_FALLBACK_BUILD",
                    "glyphPrewarmCacheState" to cachedSnapshot?.state?.name,
                    "glyphPrewarmCacheMissReason" to if (cacheHit) null else maskCache?.missReason(identity.speciesKey),
                    "runtimeCacheDirectory" to runtimeDirectory.absolutePath,
                    "attemptEvidenceDirectoryAvailable" to runtimePaths.diagnosticsAvailable,
                )
                Handler(context.mainLooper).post {
                    if (released.get() || glyphControlRef.get()?.identity != identity ||
                        glyphControlRef.get()?.geometryVersion != control.geometryVersion
                    ) {
                        request.glyphMask.recycle()
                        return@post
                    }
                    glHandler.post {
                        if (released.get() || glyphControlRef.get()?.identity != identity ||
                            glyphControlRef.get()?.geometryVersion != control.geometryVersion
                        ) {
                            request.glyphMask.recycle()
                            glyphPreparationQueuedId = null
                            return@post
                        }
                        try {
                            glyphTransitionRequest = request
                            activeRenderer.prepareOrbGlyphTransition(request)
                            emitGlyphEvent("TAB3_GLYPH_PATH_READY", event)
                            scheduleFrame()
                        } catch (failure: Throwable) {
                            glyphTransitionRequest = null
                            glyphPreparationQueuedId = null
                            request.glyphMask.recycle()
                            emitGlyphEvent("TAB3_GLYPH_PREPARATION_FAILURE", mapOf(
                                "transitionId" to transitionId,
                                "classIndex" to identity.classIndex,
                                "speciesKey" to identity.speciesKey,
                                "displayNameZh" to identity.displayNameZh,
                                "errorCode" to "GLYPH_ATTEMPT_PREPARE_FAILED",
                                "errorMessage" to (failure.message ?: failure.javaClass.simpleName).take(240),
                            ))
                            recordGlyphPreparationFailure(transitionId, identity, "GLYPH_ATTEMPT_PREPARE_FAILED")
                        }
                    }
                }
            } catch (failure: Throwable) {
                glyphMask?.recycle()
                Handler(context.mainLooper).post {
                    if (glyphControlRef.get()?.identity == identity && !released.get()) {
                        glyphPreparationQueuedId = null
                        emitGlyphEvent("TAB3_GLYPH_PREPARATION_FAILURE", mapOf(
                            "transitionId" to transitionId,
                            "classIndex" to identity.classIndex,
                            "speciesKey" to identity.speciesKey,
                            "displayNameZh" to identity.displayNameZh,
                            "errorCode" to "GLYPH_MASK_BUILD_FAILED",
                            "errorMessage" to (failure.message ?: failure.javaClass.simpleName).take(240),
                        ))
                        recordGlyphPreparationFailure(transitionId, identity, "GLYPH_MASK_BUILD_FAILED")
                    }
                }
            }
        }
    }

    private data class GlyphPathMetrics(val characterCount: Int, val contourCount: Int, val perimeterPx: Float)

    private fun glyphRuntimePaths(control: WaterWorldGlyphControl?): WaterWorldGlyphRuntimePaths =
        WaterWorldGlyphRuntimePaths.forAttempt(
            appCacheDirectory = context.cacheDir,
            sessionId = sessionId,
            attemptId = attemptId,
            diagnosticAttemptDirectory = control?.attemptEvidenceDirectory,
        )

    private fun glyphPathMetrics(mask: OrbGlyphTextMaskFactory.GlyphMask, text: String): GlyphPathMetrics {
        val width = mask.width
        val height = mask.height
        val alpha = mask.glyphAlphaMask
        check(alpha.size == width * height && width > 0 && height > 0) { "GLYPH_MASK_ALPHA_GEOMETRY_INVALID" }
        val visited = BooleanArray(alpha.size)
        val stack = IntArray(alpha.size)
        var components = 0
        var perimeter = 0
        for (index in alpha.indices) {
            if ((alpha[index].toInt() and 0xff) < 128) continue
            val x = index % width
            val y = index / width
            if (x == 0 || (alpha[index - 1].toInt() and 0xff) < 128) perimeter++
            if (x == width - 1 || (alpha[index + 1].toInt() and 0xff) < 128) perimeter++
            if (y == 0 || (alpha[index - width].toInt() and 0xff) < 128) perimeter++
            if (y == height - 1 || (alpha[index + width].toInt() and 0xff) < 128) perimeter++
            if (visited[index]) continue
            components++
            var top = 0
            stack[top++] = index
            visited[index] = true
            while (top > 0) {
                val current = stack[--top]
                val cx = current % width
                val cy = current / width
                val left = if (cx > 0) current - 1 else -1
                if (left >= 0 && !visited[left] && (alpha[left].toInt() and 0xff) >= 128) {
                    visited[left] = true
                    stack[top++] = left
                }
                val right = if (cx + 1 < width) current + 1 else -1
                if (right >= 0 && !visited[right] && (alpha[right].toInt() and 0xff) >= 128) {
                    visited[right] = true
                    stack[top++] = right
                }
                val up = if (cy > 0) current - width else -1
                if (up >= 0 && !visited[up] && (alpha[up].toInt() and 0xff) >= 128) {
                    visited[up] = true
                    stack[top++] = up
                }
                val down = if (cy + 1 < height) current + width else -1
                if (down >= 0 && !visited[down] && (alpha[down].toInt() and 0xff) >= 128) {
                    visited[down] = true
                    stack[top++] = down
                }
            }
        }
        val characters = text.length
        check(characters > 0 && components > 0 && perimeter > 1) { "GLYPH_PATH_GEOMETRY_EMPTY" }
        return GlyphPathMetrics(characters, components, perimeter.toFloat())
    }

    /**
     * Failure finality for the glyph preparation path.
     *
     * Before this, a failed mask build cleared [glyphPreparationQueuedId] and the next frame queued
     * the same build again: 337 retries in 12s, each allocating a 1254x1254 ARGB bitmap and re-reading
     * the font bytes. Now every transition id gets at most [GLYPH_PREPARATION_MAX_ATTEMPTS] attempts
     * with exponential backoff, and then a terminal `GLYPH_RUNTIME_UNAVAILABLE` state that stops
     * retrying and reports the failure to the stage owner instead of hammering the render thread.
     */
    private fun recordGlyphPreparationFailure(
        transitionId: String,
        identity: WaterWorldGlyphSpeciesIdentity,
        errorCode: String,
    ) {
        val attempts = (glyphPreparationFailureCounts[transitionId] ?: 0) + 1
        glyphPreparationFailureCounts[transitionId] = attempts
        if (attempts >= GLYPH_PREPARATION_MAX_ATTEMPTS) {
            glyphPreparationTerminalId = transitionId
            glyphPreparationTerminalCode = errorCode
            glyphPreparationBackoffUntilNs.remove(transitionId)
            emitGlyphEvent("TAB3_GLYPH_RUNTIME_UNAVAILABLE", mapOf(
                "transitionId" to transitionId,
                "classIndex" to identity.classIndex,
                "speciesKey" to identity.speciesKey,
                "displayNameZh" to identity.displayNameZh,
                "errorCode" to errorCode,
                "attemptCount" to attempts,
                "terminal" to true,
                "retryPolicy" to "BOUNDED_EXPONENTIAL_BACKOFF",
            ))
            return
        }
        val backoffMs = GLYPH_PREPARATION_BASE_BACKOFF_MS shl (attempts - 1)
        glyphPreparationBackoffUntilNs[transitionId] = System.nanoTime() + backoffMs * 1_000_000L
        emitGlyphEvent("TAB3_GLYPH_PREPARATION_BACKOFF", mapOf(
            "transitionId" to transitionId,
            "speciesKey" to identity.speciesKey,
            "errorCode" to errorCode,
            "attemptCount" to attempts,
            "maxAttempts" to GLYPH_PREPARATION_MAX_ATTEMPTS,
            "backoffMs" to backoffMs,
        ))
    }

    private fun prewarmIdFor(sessionId: String, attemptId: String, photoSha256: String): String =
        "yujian-tab3-prewarm-${sha256("$sessionId|$attemptId|$photoSha256").take(24)}"

    /** True when the GL implementation is a CPU rasterizer rather than a GPU driver. */
    private fun isSoftwareGlRenderer(renderer: String): Boolean {
        val normalized = renderer.lowercase()
        return normalized.contains("swiftshader") ||
            normalized.contains("llvmpipe") ||
            normalized.contains("softpipe") ||
            normalized.contains("software rasterizer")
    }

    private fun transitionIdFor(identity: WaterWorldGlyphSpeciesIdentity?): String? = identity?.let {
        "yujian-tab3-glyph-${sha256("$sessionId|$attemptId|$photoSha256|${it.classIndex}|${it.speciesKey}|${it.displayNameZh}").take(24)}"
    }

    private fun seedFor(transitionId: String): Long =
        MessageDigest.getInstance("SHA-256").digest(transitionId.toByteArray(Charsets.UTF_8))
            .take(8).fold(0L) { result, byte -> (result shl 8) or (byte.toLong() and 0xffL) }

    private fun sha256(bytes: ByteArray): String = MessageDigest.getInstance("SHA-256").digest(bytes)
        .joinToString("") { "%02x".format(it.toInt() and 0xff) }

    private fun sha256(value: String): String = sha256(value.toByteArray(Charsets.UTF_8))

    private fun glyphStatusPayload(status: OrbGlyphTransitionRenderer.TransitionStatusSnapshot): Map<String, Any?> = mapOf(
        "transitionId" to status.transitionId,
        "state" to status.state.name,
        "classIndex" to status.species?.classIndex,
        "speciesKey" to status.species?.speciesKey,
        "displayNameZh" to status.species?.displayNameZh,
        "progress" to status.progress,
        "nearestKeyframe" to status.nearestKeyframe.name,
        "errorCode" to status.errorCode?.name,
        "errorMessage" to status.errorMessage?.take(240),
        "sourceCaptureCount" to status.sourceCaptureCount,
        "sourceMaskCount" to status.sourceMaskCount,
        "particleCount" to status.particleCount,
        "energyStreamCount" to status.energyStreamCount,
        "completedCaptureCount" to status.completedCaptureCount,
        "totalCaptureCount" to status.totalCaptureCount,
        "readyBundleValid" to status.readyBundleValid,
        "readyBundleIdentitySha256" to status.readyBundleIdentitySha256,
        "rendererVersion" to GLYPH_RUNTIME_VERSION,
        "sourceCommit" to AI_ORB_GLYPH_SOURCE_COMMIT,
    )

    private fun jsonObjectToMap(json: JSONObject): Map<String, Any?> = buildMap {
        val keys = json.keys()
        while (keys.hasNext()) {
            val key = keys.next()
            val value = json.opt(key)
            put(key, if (value === JSONObject.NULL) null else value)
        }
    }

    private fun emitGlyphEvent(event: String, extra: Map<String, Any?> = emptyMap()) {
        val payload = diagnosticPayload(extra + mapOf(
            "glyphRuntimeVersion" to GLYPH_RUNTIME_VERSION,
            "glyphSourceCommit" to AI_ORB_GLYPH_SOURCE_COMMIT,
        ))
        Log.i(TAG, "$event $payload")
        onDiagnostic(event, payload)
        Handler(context.mainLooper).post {
            if (!released.get() || event == "TAB3_GLYPH_RUNTIME_RELEASED") onGlyphRuntimeEvent(event, payload)
        }
    }

    private fun scheduleFrame(delayMs: Long = 0L) {
        if (!hostResumed || released.get() || terminalRenderFailure || renderLoopQueued || (!renderingActive && firstFrameReported.get())) return
        renderLoopQueued = true
        glHandler.postDelayed(frameLoop, delayMs)
    }

    private fun uploadPhotoTexture(): Boolean {
        val bitmap = photoBitmap ?: return false
        if (bitmap.isRecycled) {
            failTerminal("PHOTO_BITMAP_RECYCLED")
            return false
        }
        val crop = photoCropRect ?: return false
        val validCrop = Rect(crop).apply {
            left = left.coerceIn(0, bitmap.width - 1)
            top = top.coerceIn(0, bitmap.height - 1)
            right = right.coerceIn(left + 1, bitmap.width)
            bottom = bottom.coerceIn(top + 1, bitmap.height)
        }
        val cropBitmap = if (validCrop.left == 0 && validCrop.top == 0 &&
            validCrop.right == bitmap.width && validCrop.bottom == bitmap.height
        ) bitmap else Bitmap.createBitmap(bitmap, validCrop.left, validCrop.top, validCrop.width(), validCrop.height())
        try {
            if (photoTextureId == 0) {
                val ids = IntArray(1)
                GLES30.glGenTextures(1, ids, 0)
                photoTextureId = ids[0]
            }
            GLES30.glBindTexture(GLES30.GL_TEXTURE_2D, photoTextureId)
            GLES30.glTexParameteri(GLES30.GL_TEXTURE_2D, GLES30.GL_TEXTURE_MIN_FILTER, GLES30.GL_LINEAR)
            GLES30.glTexParameteri(GLES30.GL_TEXTURE_2D, GLES30.GL_TEXTURE_MAG_FILTER, GLES30.GL_LINEAR)
            GLES30.glTexParameteri(GLES30.GL_TEXTURE_2D, GLES30.GL_TEXTURE_WRAP_S, GLES30.GL_CLAMP_TO_EDGE)
            GLES30.glTexParameteri(GLES30.GL_TEXTURE_2D, GLES30.GL_TEXTURE_WRAP_T, GLES30.GL_CLAMP_TO_EDGE)
            GLUtils.texImage2D(GLES30.GL_TEXTURE_2D, 0, cropBitmap, 0)
            GLES30.glBindTexture(GLES30.GL_TEXTURE_2D, 0)
            val glError = GLES30.glGetError()
            if (glError != GLES30.GL_NO_ERROR) {
                failTerminal("PHOTO_TEXTURE_GL_ERROR_0x${glError.toString(16)}")
                return false
            }
            return true
        } catch (failure: Throwable) {
            failTerminal("PHOTO_TEXTURE_UPLOAD_${failure.javaClass.simpleName}")
            return false
        } finally {
            if (cropBitmap !== bitmap) cropBitmap.recycle()
        }
    }

    private fun emitPhotoTextureBound() {
        val bitmap = photoBitmap ?: return
        val crop = photoCropRect ?: return
        emit("TAB3_PHOTO_TEXTURE_BOUND", mapOf(
            "textureId" to photoTextureId,
            "sourceWidth" to bitmap.width,
            "sourceHeight" to bitmap.height,
            "cropWidth" to crop.width(),
            "cropHeight" to crop.height(),
            "photoBytesLogged" to false,
        ))
    }

    private fun compositeScene(textureId: Int, center: FloatArray, radius: Float) {
        GLES30.glBindFramebuffer(GLES30.GL_FRAMEBUFFER, 0)
        GLES30.glViewport(0, 0, surfaceWidth, surfaceHeight)
        GLES30.glDisable(GLES30.GL_DEPTH_TEST)
        GLES30.glDisable(GLES30.GL_BLEND)
        GLES30.glClearColor(0f, 0f, 0f, 0f)
        GLES30.glClear(GLES30.GL_COLOR_BUFFER_BIT)
        GLES30.glUseProgram(compositeProgram)
        GLES30.glActiveTexture(GLES30.GL_TEXTURE0)
        GLES30.glBindTexture(GLES30.GL_TEXTURE_2D, textureId)
        GLES30.glUniform1i(GLES30.glGetUniformLocation(compositeProgram, "uScene"), 0)
        GLES30.glUniform2f(GLES30.glGetUniformLocation(compositeProgram, "uCenter"), center[0], center[1])
        GLES30.glUniform1f(GLES30.glGetUniformLocation(compositeProgram, "uSphereRadius"), radius)
        GLES30.glUniform1f(
            GLES30.glGetUniformLocation(compositeProgram, "uCanvasSize"),
            WaterWorldCompositeAlpha.SCENE_CANVAS_SIZE_PX,
        )
        GLES30.glBindVertexArray(0)
        GLES30.glDrawArrays(GLES30.GL_TRIANGLES, 0, 3)
        GLES30.glBindTexture(GLES30.GL_TEXTURE_2D, 0)
        check(GLES30.glGetError() == GLES30.GL_NO_ERROR) { "COMPOSITE_ALPHA_GL_ERROR" }
    }

    private fun clearTransparentSurface() {
        GLES30.glBindFramebuffer(GLES30.GL_FRAMEBUFFER, 0)
        GLES30.glViewport(0, 0, surfaceWidth, surfaceHeight)
        GLES30.glDisable(GLES30.GL_DEPTH_TEST)
        GLES30.glDisable(GLES30.GL_BLEND)
        GLES30.glClearColor(0f, 0f, 0f, 0f)
        GLES30.glClear(GLES30.GL_COLOR_BUFFER_BIT)
        check(GLES30.glGetError() == GLES30.GL_NO_ERROR) { "TRANSPARENT_SURFACE_CLEAR_FAILED" }
    }

    private fun releaseEgl() {
        if (eglContext != EGL14.EGL_NO_CONTEXT) {
            // Surface destroyed / EGL_CONTEXT_LOST / explicit teardown: previously
            // uploaded GPU resources are gone, so reset READY for this generation.
            ProductionGpuReadiness.onContextReleased(
                reason = "EGL_RELEASE_OR_CONTEXT_LOST",
                contextGeneration = glContextGeneration,
            )
            SceneEngineReadiness.onGpuContextLost(
                glContextGeneration = glContextGeneration,
                reason = "EGL_RELEASE_OR_CONTEXT_LOST",
            )
            glyphGpuReceiptReportedGeneration = -1L
        }
        runCatching { renderer?.release() }
        renderer = null
        sceneReady = false
        coreReady = false
        orbGlReady = false
        glyphResourcesInstalled = false
        glyphAttemptRuntimeReady = false
        if (!released.get()) {
            glyphPrewarmId = null
            glyphPrewarmEvidenceDirectory = null
            glyphTransitionRequest = null
            glyphTransitionPreparedId = null
            glyphPreparationQueuedId = null
            glyphPreparationFailureCounts.clear()
            glyphPreparationBackoffUntilNs.clear()
            glyphPreparationTerminalId = null
            glyphPreparationTerminalCode = null
            glyphTransitionActivatedId = null
            glyphRuntimeCompletedFrameId = 0L
            glyphFinalPixelCopyAccepted = false
            glyphNameStablePixelCopyAccepted = false
            glyphNameStablePixelCopyAttemptCount = 0
        }
        if (photoTextureId > 0 && eglDisplay != EGL14.EGL_NO_DISPLAY) {
            GLES30.glDeleteTextures(1, intArrayOf(photoTextureId), 0)
        }
        photoTextureId = 0
        if (compositeProgram > 0 && eglDisplay != EGL14.EGL_NO_DISPLAY) GLES30.glDeleteProgram(compositeProgram)
        compositeProgram = 0
        if (eglDisplay != EGL14.EGL_NO_DISPLAY) {
            EGL14.eglMakeCurrent(eglDisplay, EGL14.EGL_NO_SURFACE, EGL14.EGL_NO_SURFACE, EGL14.EGL_NO_CONTEXT)
            if (eglSurface != EGL14.EGL_NO_SURFACE) EGL14.eglDestroySurface(eglDisplay, eglSurface)
            if (eglContext != EGL14.EGL_NO_CONTEXT) EGL14.eglDestroyContext(eglDisplay, eglContext)
            EGL14.eglTerminate(eglDisplay)
        }
        eglSurface = EGL14.EGL_NO_SURFACE
        eglContext = EGL14.EGL_NO_CONTEXT
        eglDisplay = EGL14.EGL_NO_DISPLAY
        runCatching { surface?.release() }
        surface = null
    }

    private fun emitFailure(errorCode: String) {
        val now = System.nanoTime()
        if (errorCode != lastFailureCode || now - lastFailureAtNs >= 5_000_000_000L) {
            lastFailureCode = errorCode
            lastFailureAtNs = now
            emit("TAB3_RENDER_FAILURE", mapOf("errorCode" to errorCode))
        }
    }

    private fun failTerminal(errorCode: String) {
        terminalRenderFailure = true
        emitFailure(errorCode)
    }

    private fun emit(event: String, extra: Map<String, Any?> = emptyMap()) {
        val payload = diagnosticPayload(extra)
        Log.i(TAG, "$event $payload")
        onDiagnostic(event, payload)
    }

    private fun diagnosticPayload(extra: Map<String, Any?> = emptyMap()): Map<String, Any?> = mapOf(
            "sessionId" to sessionId,
            "attemptId" to attemptId,
            "imageId" to imageId,
            "photoSha256" to photoSha256,
            "rendererVersion" to RENDERER_VERSION,
            "sourceCommit" to com.yujian.ai.waterlight.BuildConfig.SOURCE_REVISION,
            "upstreamSourceCommit" to UPSTREAM_SOURCE_COMMIT,
            "glVendor" to glVendor,
            "glRenderer" to glRenderer,
            "glVersion" to glVersion,
            "surfaceWidth" to surfaceWidth,
            "surfaceHeight" to surfaceHeight,
            "fishCount" to fishCount,
            "residentCount" to residentCount,
            "renderPassCount" to renderPassCount,
            "frameSequence" to frameSequence,
            "frameDurationMs" to lastFrameDurationMs,
            "coreVolumeLifecycleState" to renderer?.coreVolumeLifecycleState?.name,
            "coreVolumeStatus" to renderer?.coreVolumeStatusMessage,
            "errorCode" to "NONE",
        ) + extra

    private fun validateAssetProvenance(root: java.io.File): String {
        val manifestFile = java.io.File(root, "source_provenance.json")
        val manifest = org.json.JSONObject(manifestFile.readText())
        check(manifest.getString("sourceRepository") == "pan277942135/AI-Orb-Demo") {
            "WATER_WORLD_ASSET_SOURCE_REPOSITORY_MISMATCH"
        }
        check(manifest.getString("sourceCommit") == UPSTREAM_SOURCE_COMMIT) {
            "WATER_WORLD_ASSET_SOURCE_COMMIT_MISMATCH"
        }
        val digest = java.security.MessageDigest.getInstance("SHA-256")
        val files = manifest.getJSONArray("files")
        check(files.length() == manifest.getInt("assetFileCount")) { "WATER_WORLD_ASSET_FILE_COUNT_MISMATCH" }
        val entries = (0 until files.length()).map { files.getJSONObject(it) }
            .sortedBy { it.getString("path") }
        for (entry in entries) {
            val relativePath = entry.getString("path")
            val file = java.io.File(root, relativePath).canonicalFile
            check(file.path.startsWith(root.canonicalPath + java.io.File.separator) && file.isFile) {
                "WATER_WORLD_ASSET_PATH_INVALID:$relativePath"
            }
            val bytes = file.readBytes()
            val shaBytes = java.security.MessageDigest.getInstance("SHA-256").digest(bytes)
            val shaHex = shaBytes.joinToString("") { "%02x".format(it.toInt() and 0xff) }
            check(shaHex == entry.getString("sha256") && bytes.size == entry.getInt("bytes")) {
                "WATER_WORLD_ASSET_FILE_IDENTITY_MISMATCH:$relativePath"
            }
            digest.update(relativePath.toByteArray(Charsets.UTF_8))
            digest.update(0.toByte())
            digest.update(shaBytes)
        }
        val computed = digest.digest().joinToString("") { "%02x".format(it.toInt() and 0xff) }
        check(computed == manifest.getString("treeSha256")) { "WATER_WORLD_ASSET_TREE_SHA256_MISMATCH" }
        return computed
    }

    private fun linkProgram(vertex: String, fragment: String): Int {
        fun compile(shaderId: String, type: Int, rawSource: String): Int =
            runGlStage("GL_COMPOSITE_SHADER_COMPILE") {
                val source = ProductionShaderSource.prepare(shaderId, rawSource)
                val sourceSha = ProductionShaderSource.sha256(source)
                val escapedPrefix = ProductionShaderSource.firstLinesEscaped(source)
                var shader = 0
                try {
                    shader = GLES30.glCreateShader(type)
                    check(shader != 0) { "COMPOSITE_SHADER_CREATE_FAILED:$shaderId:type=$type:sha256=$sourceSha" }
                    GLES30.glShaderSource(shader, source)
                    GLES30.glCompileShader(shader)
                    val status = IntArray(1)
                    GLES30.glGetShaderiv(shader, GLES30.GL_COMPILE_STATUS, status, 0)
                    check(status[0] == GLES30.GL_TRUE) {
                        "COMPOSITE_SHADER_COMPILE_FAILED:shaderId=$shaderId:type=$type:sha256=$sourceSha:" +
                            "prefix=$escapedPrefix:eglError=0x${EGL14.eglGetError().toString(16)}:" +
                            "glError=0x${GLES30.glGetError().toString(16)}:log=${GLES30.glGetShaderInfoLog(shader)}"
                    }
                    emit("TAB3_SHADER_COMPILE_DETAIL", mapOf(
                        "shaderId" to shaderId,
                        "shaderType" to type,
                        "finalSourceSha256" to sourceSha,
                        "firstLinesEscaped" to escapedPrefix,
                        "compileStatus" to status[0],
                        "compileLog" to GLES30.glGetShaderInfoLog(shader),
                        "glContextGeneration" to glContextGeneration,
                        "glThread" to Thread.currentThread().name,
                    ))
                    shader.also { shader = 0 }
                } finally {
                    if (shader != 0) runCatching { GLES30.glDeleteShader(shader) }
                }
            }

        val vertexShader = compile("water_world_composite_vertex", GLES30.GL_VERTEX_SHADER, vertex)
        var fragmentShader = 0
        var program = 0
        try {
            fragmentShader = compile("water_world_composite_fragment", GLES30.GL_FRAGMENT_SHADER, fragment)
            program = GLES30.glCreateProgram()
            check(program != 0) { "COMPOSITE_PROGRAM_CREATE_FAILED" }
            GLES30.glAttachShader(program, vertexShader)
            GLES30.glAttachShader(program, fragmentShader)
            runGlStage("GL_COMPOSITE_PROGRAM_LINK") {
                GLES30.glLinkProgram(program)
                val status = IntArray(1)
                GLES30.glGetProgramiv(program, GLES30.GL_LINK_STATUS, status, 0)
                check(status[0] == GLES30.GL_TRUE) {
                    "COMPOSITE_PROGRAM_LINK_FAILED:vertexSha=${ProductionShaderSource.sha256(vertex)}:" +
                        "fragmentSha=${ProductionShaderSource.sha256(fragment)}:" +
                        "vertexPrefix=${ProductionShaderSource.firstLinesEscaped(vertex)}:" +
                        "fragmentPrefix=${ProductionShaderSource.firstLinesEscaped(fragment)}:" +
                        "eglError=0x${EGL14.eglGetError().toString(16)}:" +
                        "glError=0x${GLES30.glGetError().toString(16)}:log=${GLES30.glGetProgramInfoLog(program)}"
                }
                emit("TAB3_SHADER_PROGRAM_LINK_DETAIL", mapOf(
                    "vertexShaderSha256" to ProductionShaderSource.sha256(vertex),
                    "fragmentShaderSha256" to ProductionShaderSource.sha256(fragment),
                    "linkStatus" to status[0],
                    "linkLog" to GLES30.glGetProgramInfoLog(program),
                    "glContextGeneration" to glContextGeneration,
                    "glThread" to Thread.currentThread().name,
                ))
            }
            return program.also { program = 0 }
        } finally {
            if (program != 0) runCatching { GLES30.glDeleteProgram(program) }
            if (fragmentShader != 0) runCatching { GLES30.glDeleteShader(fragmentShader) }
            runCatching { GLES30.glDeleteShader(vertexShader) }
        }
    }

    private companion object {
        /** Two attempts (frozen mapping, then the Noto rescue build) before the terminal state. */
        const val GLYPH_PREPARATION_MAX_ATTEMPTS = 2
        const val GLYPH_PREPARATION_BASE_BACKOFF_MS = 400L

        const val EGL_OPENGL_ES3_BIT = 0x0040
        const val MAX_GL_RECOVERY_ATTEMPTS_PER_SURFACE = 1
        const val FRAME_INTERVAL_MS = 33L
        const val MAX_SURFACE_PIXELCOPY_ATTEMPTS = 6
        const val SURFACE_PIXELCOPY_RETRY_DELAY_MS = 80L
    }
}
