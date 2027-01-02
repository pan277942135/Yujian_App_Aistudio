package com.yujian.ai.ui.home.aquaglass

import android.graphics.Bitmap
import android.util.Log
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Stable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import kotlinx.coroutines.yield
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.withTimeoutOrNull
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.RoundRect
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.drawscope.clipPath
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.IntSize
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import java.security.MessageDigest
import java.util.UUID
import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToInt

/**
 * Single-photo ownership states for Home → Catch Detail → Home (`KF00 V2.2` §04).
 */
internal enum class EarlyDetailBack { CANCEL, POP, DELEGATE }

internal fun earlyDetailBack(sameSession: Boolean, stillOnSource: Boolean, matchingTarget: Boolean) = when {
    !sameSession -> EarlyDetailBack.DELEGATE
    stillOnSource -> EarlyDetailBack.CANCEL
    matchingTarget -> EarlyDetailBack.POP
    else -> EarlyDetailBack.DELEGATE
}

enum class CatchDetailTransitionPhase {
    HOME,
    PREPARE,
    SHARED,
    DETAIL_A,
    RETURN_PREVIEW,
    RETURN,
}

/**
 * Exact timings from `dev/motion.json`.
 */
object CatchDetailTransitionTimings {
    const val OPEN_TOTAL_MS = 395
    const val RETURN_TOTAL_MS = 300
    const val FLIP_MS = FishFilmMotion.FLIP_WALL_MS
    const val PREPARE_TIMEOUT_MS = 5000L
    const val FALLBACK_FADE_MS = 160

    const val PRESS_RELEASE_END_MS = 70f
    const val CHROME_EXIT_START_MS = 40f
    const val CHROME_EXIT_END_MS = 168f
    const val PHOTO_START_MS = 59f
    const val PHOTO_END_MS = 257f
    const val PANEL_BLEND_START_MS = 158f
    const val PANEL_BLEND_END_MS = 316f
    const val META_START_MS = 237f
    const val META_END_MS = 375f
    const val NOTE_START_MS = 332f
    const val NOTE_END_MS = 395f
    const val GALLERY_START_MS = 335f
    const val GALLERY_END_MS = 395f

    const val NOTE_RISE_DP = 8f
    const val GALLERY_RISE_DP = 12f

    fun easeOutCubic(u: Float): Float = FishFilmMotion.easeOutCubic(u)

    fun window(ms: Float, startMs: Float, endMs: Float): Float {
        if (endMs <= startMs) return if (ms >= endMs) 1f else 0f
        return ((ms - startMs) / (endMs - startMs)).coerceIn(0f, 1f)
    }

    fun chromeExit(p: Float, returning: Boolean = false): Float =
        if (returning) FishFilmMotion.smoothstep(24f,225f,p * OPEN_TOTAL_MS)
        else FishFilmMotion.smoothstep(CHROME_EXIT_START_MS,CHROME_EXIT_END_MS,p * OPEN_TOTAL_MS)
    fun photoMove(p: Float): Float = easeOutCubic(window(p * OPEN_TOTAL_MS, PHOTO_START_MS, PHOTO_END_MS))
    fun panelBlend(p: Float): Float = window(p * OPEN_TOTAL_MS, PANEL_BLEND_START_MS, PANEL_BLEND_END_MS)
    fun metaReveal(p: Float): Float = easeOutCubic(window(p * OPEN_TOTAL_MS, META_START_MS, META_END_MS))
    fun noteReveal(p: Float): Float = easeOutCubic(window(p * OPEN_TOTAL_MS, NOTE_START_MS, NOTE_END_MS))
    fun galleryReveal(p: Float): Float = easeOutCubic(window(p * OPEN_TOTAL_MS, GALLERY_START_MS, GALLERY_END_MS))
}

/**
 * Snapshot of the Home hero photo slot captured when a settled card is tapped.
 * Zero personal data; holds exact root px coordinates, content version, and bitmap lease.
 */
data class CatchTransitionSource(
    val recordId: String,
    val physicalPage: Int,
    val photoKey: String,
    val sourceVersion: String,
    val photoRectRootPx: Rect,
    val clipRectRootPx: Rect,
    val cornerRadiusPx: Float,
    val renderPlanHash: String? = null,
    val bitmap: Bitmap? = null,
    val sourceAspectRatio: Float? = null,
    val sourcePose: PhotoEndpoint? = null,
    val sourceFitsCover: Boolean = true,
    val ownerScope: String,
    val sourceField: Bitmap? = null,
    val sourceDigest: String? = null,
    val sourceClient: String? = null,
)

/** Active single-photo transition session (zero PII in logs). */
data class CatchTransitionSession(
    val token: String,
    val recordId: String,
    val hashedId: String,
    val ownerScope: String,
    val physicalPage: Int,
    val photoKey: String,
    val sourceVersion: String,
    val sourceRectPx: Rect,
    val sourceClipPx: Rect,
    val sourceCornerPx: Float,
    val targetRectPx: Rect? = null,
    val targetCornerPx: Float = 0f,
    val targetPose: PhotoEndpoint? = null,
    val liveHomeReturnRectPx: Rect? = null,
    val liveHomeReturnCornerPx: Float? = null,
    val renderPlanHash: String? = null,
    val bitmap: Bitmap? = null,
    val sourceAspectRatio: Float? = null,
    val sourcePose: PhotoEndpoint? = null,
    val sourceFitsCover: Boolean = true,
    val fromHome: Boolean = true,
    val fallbackFade: Boolean = false,
    val sourceField: Bitmap? = null,
    val sourceDigest: String? = null,
    val sourceClient: String? = null,
)

internal class DetailReturn051(start: Long) {
    private val deadline = start + CatchDetailTransitionTimings.PREPARE_TIMEOUT_MS
    fun remaining(now: Long) = (deadline - now).coerceIn(0, CatchDetailTransitionTimings.PREPARE_TIMEOUT_MS)
}

internal fun detailTarget051(session: CatchTransitionSession, token: String?, id: String, version: String,
                             box: Rect, pose: PhotoEndpoint?): Boolean =
    token == session.token && session.recordId == id && session.sourceVersion == version &&
        box.isFinite && box.width > 1f && box.height > 1f && pose != null && pose.box == box &&
        pose.image.isFinite && !pose.image.isEmpty && pose.image.overlaps(box)

/**
 * Root-scoped single-owner controller for Home ↔ Catch Detail shared photo transitions (`KF00 V2.2` §04).
 *
 * V2.2 P0 fixes:
 * - True preview/commit/cancel split for Predictive Back (`RETURN_PREVIEW` never blocks `commitReturn`).
 * - Real 160 ms `Animatable` content fade (`fallbackFadeAlpha`) on timeout/missing source (no fake `delay()`).
 * - Late target measure continues seamlessly from current progress instead of restarting or snapping.
 * - Live Home return rect (`onHomeTargetMeasured`) re-targets the current card after scroll/reorder/delete.
 * - Token validation rejects stale callbacks; single visible owner maintained at every frame.
 */
@Stable
class CatchDetailTransitionController {
    var phase by mutableStateOf(CatchDetailTransitionPhase.HOME)
        private set

    var session by mutableStateOf<CatchTransitionSession?>(null)
        private set

    /** Continuous 0 (Home) -> 1 (Detail A) progress driven by one Animatable clock. */
    var progress by mutableFloatStateOf(0f)
        private set

    /** Real 160ms fallback fade alpha (1f normally; animates 0f->1f on prepare timeout/fallback). */
    var fallbackFadeAlpha by mutableFloatStateOf(1f)
        private set

    internal val homeAnchor = HomeAnchor()
    internal var localPhoto: LocalPhotoTransfer? = null

    var returningFromDetail by mutableStateOf(false)
        private set

    var homeOriginRecordId by mutableStateOf<String?>(null)
        private set

    private val animator = Animatable(0f)
    private val fadeAnimator = Animatable(1f)
    private var activeJob: Job? = null
    private var timeoutJob: Job? = null
    private var fadeJob: Job? = null
    private var detailFirstDrawn = false
    private var sourcePaint = CompletableDeferred<Unit>()
    private var lastOverlayPhase: CatchDetailTransitionPhase? = null
    private var sampledMotion = false
    private var atSource = CompletableDeferred<Unit>()

    /** Acknowledge a successful draw only. Measuring the target does not grant this lease. */
    internal fun overlayDrawn(token: String, drawnPhase: CatchDetailTransitionPhase) {
        val active = session ?: return
        if (active.token != token || phase != drawnPhase || !isOverlayVisible) return
        if (lastOverlayPhase != drawnPhase) {
            lastOverlayPhase = drawnPhase
            sampledMotion = false
            logEvent(active, "OVERLAY_FIRST_DRAW", "overlay")
        }
        if (drawnPhase == CatchDetailTransitionPhase.RETURN && progress <= 0f && !atSource.isCompleted) {
            atSource.complete(Unit)
        }
        val q = CatchDetailTransitionTimings.photoMove(progress)
        if (!sampledMotion && q > 0f && q < 1f) {
            sampledMotion = true
            logEvent(active, "OVERLAY_INTERMEDIATE_DRAW", "overlay")
        }
        if (drawnPhase == CatchDetailTransitionPhase.PREPARE && !sourcePaint.isCompleted) {
            sourcePaint.complete(Unit)
        }
    }
    internal var landing by mutableStateOf<Landing?>(null)
    private var returnDraw = kotlinx.coroutines.CompletableDeferred<CardStamp>()


    internal fun receivedHome(token:String?,owner:String,id:String,version:String,stamp:CardStamp) {
        val active=session ?: return
        if (active.token == token && active.ownerScope == owner && active.recordId == id &&
            active.sourceVersion == version && phase == CatchDetailTransitionPhase.RETURN && progress <= 0f)
            if (!returnDraw.isCompleted) {
                logEvent(active, "HOME_PHOTO_FIRST_DRAW", "home")
                returnDraw.complete(stamp)
            }
    }

    private fun receivedDetail(s:CatchTransitionSession) {
        if (session?.token != s.token || phase != CatchDetailTransitionPhase.SHARED) return
        phase = CatchDetailTransitionPhase.DETAIL_A
        landing = Landing(SaveDestinationKey(s.token,s.ownerScope,s.recordId,s.sourceVersion,false),null)
        com.yujian.ai.ui.recognition.v3.WaterDiagnostics.logPhotoOwner(
            s.token, s.sourceVersion, paintReady = true, phase = "DETAIL_A_OWNER_READY",
        )
        logEvent(s,"OWNER_SWITCH_DRAW_READY","detail")
    }

    fun hasActiveSessionFor(recordId: String): Boolean =
        session?.recordId == recordId && phase != CatchDetailTransitionPhase.HOME

    /** True when the root overlay currently owns the visible photo pixels. */
    val isOverlayVisible: Boolean
        get() = session != null &&
            (phase == CatchDetailTransitionPhase.PREPARE ||
                phase == CatchDetailTransitionPhase.SHARED ||
                phase == CatchDetailTransitionPhase.RETURN_PREVIEW ||
                phase == CatchDetailTransitionPhase.RETURN) &&
            session?.fallbackFade == false

    fun suppressesHomePhoto(recordId: String): Boolean =
        session?.recordId == recordId &&
            (phase == CatchDetailTransitionPhase.SHARED ||
                phase == CatchDetailTransitionPhase.DETAIL_A ||
                phase == CatchDetailTransitionPhase.RETURN_PREVIEW ||
                phase == CatchDetailTransitionPhase.RETURN) &&
            session?.fallbackFade == false

    fun suppressesDetailPhoto(recordId: String): Boolean =
        session?.recordId == recordId &&
            (phase == CatchDetailTransitionPhase.PREPARE ||
                phase == CatchDetailTransitionPhase.SHARED ||
                phase == CatchDetailTransitionPhase.RETURN_PREVIEW ||
                phase == CatchDetailTransitionPhase.RETURN) &&
            session?.fallbackFade == false

    fun beginOpen(
        source: CatchTransitionSource,
        reduceMotion: Boolean,
        scope: CoroutineScope,
        onNavigate: () -> Unit,
    ) {
        if (phase != CatchDetailTransitionPhase.HOME) return
        landing = null
        val token = UUID.randomUUID().toString()
        val hashed = hashId(source.recordId)
        val canAnimate = !reduceMotion &&
            source.photoRectRootPx.isFinite && source.clipRectRootPx.isFinite &&
            source.clipRectRootPx.overlaps(source.photoRectRootPx) &&
            source.photoRectRootPx.width > 1f &&
            source.photoRectRootPx.height > 1f &&
            source.bitmap != null &&
            !source.bitmap.isRecycled

        detailFirstDrawn = false
        lastOverlayPhase = null
        sourcePaint = CompletableDeferred()
        homeOriginRecordId = source.recordId
        returningFromDetail = false

        val created = CatchTransitionSession(
            token = token,
            recordId = source.recordId,
            hashedId = hashed,
            ownerScope = source.ownerScope,
            physicalPage = source.physicalPage,
            photoKey = source.photoKey,
            sourceVersion = source.sourceVersion,
            sourceRectPx = source.photoRectRootPx,
            sourceClipPx = source.clipRectRootPx,
            sourceCornerPx = source.cornerRadiusPx,
            renderPlanHash = source.renderPlanHash,
            bitmap = source.bitmap,
            sourceAspectRatio = source.sourceAspectRatio,
            sourcePose = source.sourcePose,
            sourceField = source.sourceField,
            sourceDigest = source.sourceDigest,
            sourceClient = source.sourceClient,
            sourceFitsCover = source.sourceFitsCover,
            fromHome = true,
            fallbackFade = !canAnimate,
        )
        session = created
        progress = if (reduceMotion) 1f else 0f
        fallbackFadeAlpha = if (!canAnimate && !reduceMotion) 0f else 1f
        phase = if (canAnimate) CatchDetailTransitionPhase.PREPARE else CatchDetailTransitionPhase.DETAIL_A
        logEvent(created, "OPEN_START", if (canAnimate) "home" else "detail_fallback")

        if (!canAnimate) {
            onNavigate()
            if (!reduceMotion) startFallbackFadeIn(scope)
            logEvent(created, if (reduceMotion) "REDUCE_MOTION_DIRECT" else "FALLBACK_FADE_160", "detail")
            return
        }

        // NavHost can remove Home in the pass where Detail first measures. Keep the card
        // mounted until the root has painted the same source. Both waits share one budget.
        val paint = sourcePaint
        timeoutJob?.cancel()
        timeoutJob = scope.launch {
            val opened = android.os.SystemClock.uptimeMillis()
            val budget = CatchDetailTransitionTimings.PREPARE_TIMEOUT_MS
            val ready = withTimeoutOrNull(budget) {
                paint.await()
                // Completion may resume inline inside draw. Exit that traversal
                // before navigation without reserving another Choreographer frame.
                yield()
                true
            } == true
            if (session?.token != token || phase != CatchDetailTransitionPhase.PREPARE) return@launch
            if (ready) {
                logEvent(created, "SOURCE_PAINT_CONFIRMED", "overlay")
                onNavigate()
                delay((budget - (android.os.SystemClock.uptimeMillis() - opened)).coerceAtLeast(0))
            }
            val current = session
            if (current?.token == token && phase == CatchDetailTransitionPhase.PREPARE) {
                session = current.copy(fallbackFade = true)
                progress = 1f
                phase = CatchDetailTransitionPhase.DETAIL_A
                if (!ready) onNavigate()
                startFallbackFadeIn(scope)
                logEvent(current, "PREPARE_TIMEOUT_FADE_160", "detail")
            }
        }
    }

    /** Called once Detail's hero slot reports real root px coordinates. Token-safe. */
    fun onDetailTargetMeasured(
        recordId: String,
        targetRectPx: Rect,
        targetCornerPx: Float,
        scope: CoroutineScope,
        token: String?,
        version: String,
        targetPose: PhotoEndpoint? = null,
    ) {
        val current = session ?: return
        val lockedPose = targetPose ?: current.bitmap?.let {
            PhotoEndpoint.fit(targetRectPx, it.width.toFloat() / it.height.coerceAtLeast(1), targetCornerPx)
        }
        if (!detailTarget051(current, token, recordId, version, targetRectPx, lockedPose)) return
        // Freeze geometry in both directions. Once landed, accept a new measured endpoint
        // (e.g. a scroll) but never restart the flight for the same published pose.
        if (phase != CatchDetailTransitionPhase.PREPARE && phase != CatchDetailTransitionPhase.DETAIL_A) return
        if (current.targetPose == lockedPose || current.fallbackFade) return
        val updated = current.copy(targetRectPx = targetRectPx, targetCornerPx = targetCornerPx, targetPose = lockedPose)
        session = updated
        if (phase != CatchDetailTransitionPhase.PREPARE || current.fallbackFade) return

        timeoutJob?.cancel()
        phase = CatchDetailTransitionPhase.SHARED
        com.yujian.ai.ui.recognition.v3.WaterDiagnostics.logPhotoOwner(
            updated.token, updated.sourceVersion, paintReady = detailFirstDrawn, phase = "SHARED_START",
        )
        logEvent(updated, "SHARED_START", "overlay")

        activeJob?.cancel()
        activeJob = scope.launch {
            val startP = progress.coerceIn(0f, 1f)
            val remainingMs = ((1f - startP) * CatchDetailTransitionTimings.OPEN_TOTAL_MS)
                .roundToInt()
                .coerceAtLeast(16)
            animator.snapTo(startP)
            animator.animateTo(
                targetValue = 1f,
                animationSpec = tween(durationMillis = remainingMs, easing = LinearEasing),
            ) {
                progress = value
            }
            if (detailFirstDrawn) {
                progress = 1f
                receivedDetail(updated)
            } else {
                progress = 1f
                logEvent(updated, "WAIT_DETAIL_DRAW_READY", "overlay")
                delay(5000)
                val stalled = session
                if (stalled?.token == updated.token && phase == CatchDetailTransitionPhase.SHARED) {
                    session = stalled.copy(fallbackFade = true)
                    phase = CatchDetailTransitionPhase.DETAIL_A
                    startFallbackFadeIn(scope)
                    com.yujian.ai.ui.recognition.v3.WaterDiagnostics.logPhotoOwner(
                        stalled.token, stalled.sourceVersion, paintReady = false, phase = "DETAIL_DRAW_TIMEOUT_FADE_160",
                    )
                    logEvent(stalled, "DETAIL_DRAW_TIMEOUT", "unconfirmed")
                }
            }
        }
    }

    /** Called by Home whenever a card's root rect updates during return so we never use stale coords. */
    fun onHomeTargetMeasured(recordId: String, rectPx: Rect, cornerPx: Float) {
        val current = session ?: return
        if (current.recordId != recordId) return
        if (!rectPx.isFinite || rectPx.width <= 1f || rectPx.height <= 1f) return
        if (current.liveHomeReturnRectPx == rectPx && current.liveHomeReturnCornerPx == cornerPx) return
        session = current.copy(liveHomeReturnRectPx = rectPx, liveHomeReturnCornerPx = cornerPx)
    }

    /** Called ONLY once Detail hero's actual photo content has rendered once (never on invisible alpha=0 load). */
    fun onDetailFirstPhotoDrawn(recordId: String, contentVersion: String, token: String?) {
        val current = session ?: return
        if (current.recordId != recordId) return
        if (token != current.token || contentVersion != current.sourceVersion) return
        if (detailFirstDrawn || phase == CatchDetailTransitionPhase.PREPARE ||
            (phase == CatchDetailTransitionPhase.SHARED && progress < 1f)) return
        logEvent(current, "DETAIL_PHOTO_FIRST_DRAW", "detail")
        detailFirstDrawn = true
        if (phase == CatchDetailTransitionPhase.SHARED && progress >= 1f) {
            receivedDetail(current)
        }
    }

    /** Live Predictive Back preview (0=Detail, 1=back). Separated from commit so commit always fires. */
    fun previewReturn(backFraction: Float) {
        landing = null
        val current = session ?: return
        if (current.fallbackFade || current.targetRectPx == null) return
        if (phase == CatchDetailTransitionPhase.DETAIL_A || phase == CatchDetailTransitionPhase.RETURN_PREVIEW) {
            activeJob?.cancel()
            if (com.yujian.ai.BuildConfig.DEBUG)
                android.util.Log.d("Detail051", "predictive token=${current.token.take(8)} p=$backFraction")
            phase = CatchDetailTransitionPhase.RETURN_PREVIEW
            progress = (1f - backFraction.coerceIn(0f, 1f))
        }
    }

    /** Cancels Predictive Back preview and smoothly restores Detail A. */
    fun cancelReturn(scope: CoroutineScope) {
        val current = session ?: return
        if (phase != CatchDetailTransitionPhase.RETURN_PREVIEW) return
        activeJob?.cancel()
        val start = progress.coerceIn(0f, 1f)
        activeJob = scope.launch {
            animator.snapTo(start)
            animator.animateTo(
                targetValue = 1f,
                animationSpec = tween(
                    durationMillis = ((1f - start) * 225f).roundToInt().coerceAtLeast(16),
                    easing = LinearEasing,
                ),
            ) {
                progress = value
            }
            phase = CatchDetailTransitionPhase.DETAIL_A
            logEvent(current, "BACK_CANCEL", "detail")
        }
    }

    /** Commits reverse transition from current progress (works from DETAIL_A, SHARED, or RETURN_PREVIEW). */
    fun commitReturn(
        reduceMotion: Boolean,
        scope: CoroutineScope,
        onPopBack: () -> Unit,
    ) {
        val current = session
        if (current == null || phase == CatchDetailTransitionPhase.HOME) {
            if (returningFromDetail) return
            returningFromDetail = true
            onPopBack()
            return
        }
        // Only ignore duplicate commits when RETURN is already running.
        if (phase == CatchDetailTransitionPhase.RETURN) return
        timeoutJob?.cancel()
        activeJob?.cancel()

        val canReverse = !reduceMotion &&
            !current.fallbackFade &&
            current.targetRectPx != null &&
            current.bitmap != null &&
            !current.bitmap.isRecycled

        returningFromDetail = true
        if (!canReverse) {
            logEvent(current, "BACK_COMMIT_FALLBACK", "home")
            releaseToHome()
            if (!reduceMotion) {
                landing = Landing(
                    SaveDestinationKey(
                        token = UUID.randomUUID().toString(),
                        owner = current.ownerScope,
                        record = current.recordId,
                        version = current.sourceVersion,
                        home = true,
                    ),
                    stamp = null,
                )
            }
            onPopBack()
            return
        }

        landing = null
        val deadline = DetailReturn051(android.os.SystemClock.uptimeMillis())
        val landed = CompletableDeferred<Unit>()
        val receipt = CompletableDeferred<CardStamp>()
        atSource = landed
        returnDraw = receipt
        val startProgress = progress.coerceIn(0f, 1f)
        phase = CatchDetailTransitionPhase.RETURN
        logEvent(current, "BACK_COMMIT", "overlay")
        localPhoto?.returning(scope)

        val remainingMs = (CatchDetailTransitionTimings.RETURN_TOTAL_MS * startProgress)
            .roundToInt()
            .coerceAtLeast(16)
        activeJob = scope.launch {
            animator.snapTo(startProgress)
            animator.animateTo(
                targetValue = 0f,
                animationSpec = tween(durationMillis = remainingMs, easing = LinearEasing),
            ) {
                progress = value
            }
            // Keep the detail hierarchy (including its ink and water) alive through contraction.
            // overlayDrawn completes this only after the final source pixels were painted.
            // The overlay remains mounted across pop until the matching home draw.
            val painted = withTimeoutOrNull(deadline.remaining(android.os.SystemClock.uptimeMillis())) {
                landed.await()
                true
            } == true
            if (session?.token != current.token || phase != CatchDetailTransitionPhase.RETURN) return@launch
            logEvent(current,if (painted) "RETURN_SOURCE_DRAWN" else "RETURN_DRAW_TIMEOUT","overlay")
            onPopBack()
            val stamp = if (painted) withTimeoutOrNull(deadline.remaining(android.os.SystemClock.uptimeMillis())) {
                receipt.await()
            } else null
            if (session?.token != current.token || phase != CatchDetailTransitionPhase.RETURN) return@launch
            if (stamp != null) {
                landing = Landing(SaveDestinationKey(UUID.randomUUID().toString(),current.ownerScope,
                    current.recordId,current.sourceVersion,true),stamp)
            } else logEvent(current,"HOME_DRAW_TIMEOUT","unconfirmed")
            logEvent(current, "LEASE_RELEASE", if (stamp == null) "unconfirmed" else "home")
            releaseToHome()
            if (stamp == null) startFallbackFadeIn(scope)
        }
    }

    /** Backward-compatible alias for commitReturn. */
    fun beginReturn(reduceMotion: Boolean, scope: CoroutineScope, onPopBack: () -> Unit) =
        commitReturn(reduceMotion, scope, onPopBack)

    private fun startFallbackFadeIn(scope: CoroutineScope) {
        fadeJob?.cancel()
        fadeJob = scope.launch {
            fadeAnimator.snapTo(0f)
            fallbackFadeAlpha = 0f
            fadeAnimator.animateTo(
                targetValue = 1f,
                animationSpec = tween(
                    durationMillis = CatchDetailTransitionTimings.FALLBACK_FADE_MS,
                    easing = LinearEasing,
                ),
            ) {
                fallbackFadeAlpha = value
            }
            fallbackFadeAlpha = 1f
        }
    }

    fun consumeHomeReturnFlag() {
        returningFromDetail = false
    }

    /** Back can dispose Detail before its own predictive handler has registered.
     * During RETURN the root still owns the lease and must wait for the home draw. */
    internal fun abandonDetail051(recordId: String, token: String) {
        val active = session ?: return
        if (active.recordId != recordId || active.token != token) return
        if (phase == CatchDetailTransitionPhase.PREPARE || phase == CatchDetailTransitionPhase.SHARED ||
            phase == CatchDetailTransitionPhase.RETURN_PREVIEW) {
            logEvent(active, "DETAIL_DISPOSE_CANCEL", "cancelled")
            releaseToHome()
        }
    }

    fun clearHomeOrigin(recordId: String) {
        if (homeOriginRecordId == recordId) homeOriginRecordId = null
    }

    // Install synchronously at the tap. Waiting for recomposition leaves a window
    // where back falls through to the activity before Detail has a handler.
    private var openingBack: androidx.activity.OnBackPressedCallback? = null

    internal fun protectOpening(
        dispatcher: androidx.activity.OnBackPressedDispatcher,
        stillOnSource: () -> Boolean,
        matchingTarget: (String) -> Boolean,
        pop: () -> Unit,
    ) {
        val opening = session ?: return
        val callback = object : androidx.activity.OnBackPressedCallback(true) {
            override fun handleOnBackPressed() {
                remove()
                if (openingBack === this) openingBack = null
                val action = earlyDetailBack(session?.token == opening.token,
                    stillOnSource(), matchingTarget(opening.recordId))
                if (action == EarlyDetailBack.DELEGATE) {
                    dispatcher.onBackPressed()
                    return
                }
                logEvent(opening, "OPEN_BACK_${action.name}", "home")
                clearHomeOrigin(opening.recordId)
                releaseToHome()
                if (action == EarlyDetailBack.POP) pop()
            }
        }
        openingBack?.remove()
        openingBack = callback
        dispatcher.addCallback(callback)
    }

    internal fun detailBackReady(recordId: String) {
        if (session?.recordId != recordId) return
        openingBack?.remove()
        openingBack = null
    }

    fun releaseToHome() {
        openingBack?.remove()
        openingBack = null
        timeoutJob?.cancel()
        activeJob?.cancel()
        fadeJob?.cancel()
        sourcePaint.cancel()
        atSource.cancel()
        returnDraw.cancel()
        localPhoto?.close()
        localPhoto = null
        session = null
        progress = 0f
        fallbackFadeAlpha = 1f
        phase = CatchDetailTransitionPhase.HOME
        detailFirstDrawn = false
    }

    private fun logEvent(s: CatchTransitionSession, event: String, owner: String) {
        runCatching {
            val rect = s.liveHomeReturnRectPx ?: s.sourceRectPx
            val tgt = s.targetRectPx
            Log.i(
                "KF00Transition",
                "{\"token\":\"${s.token}\",\"id\":\"${s.hashedId}\",\"event\":\"$event\"," +
                    "\"owner\":\"$owner\",\"phase\":\"$phase\",\"progress\":${"%.3f".format(progress)}," +
                    "\"src\":[${rect.left.roundToInt()},${rect.top.roundToInt()},${rect.right.roundToInt()},${rect.bottom.roundToInt()}]," +
                    "\"dst\":${if (tgt != null) "[${tgt.left.roundToInt()},${tgt.top.roundToInt()},${tgt.right.roundToInt()},${tgt.bottom.roundToInt()}]" else "null"}}",
            )
        }
    }

    companion object {
        fun hashId(id: String): String = runCatching {
            val bytes = MessageDigest.getInstance("SHA-256").digest(id.toByteArray(Charsets.UTF_8))
            bytes.take(6).joinToString("") { "%02x".format(it) }
        }.getOrDefault("anon")
    }
}

/**
 * Root photo from source preparation through handoff, and during predictive or committed return.
 *
 * V2.2 P0 fix: interpolates uniform image scale + exact aspect-preserving anchor between source
 * (`FIT` or `COVER`) and target window instead of blind center-cover snap. Uses live return coords
 * whenever available so returning after scroll/reorder always lands on the current card slot.
 */
@Composable
fun CatchSharedPhotoOverlay(
    controller: CatchDetailTransitionController,
    modifier: Modifier = Modifier,
    detailPlan: com.yujian.ai.ui.recognition.v3.PhotoDisplayPlan? = null,
    detailEdge: com.yujian.ai.ui.recognition.v3.EdgePlate? = null,
    localToken: String? = null,
    // Snapshot from the same composition that sets the receiving hero's alpha.
    localProgress: Float? = null,
) {
    val session = controller.session ?: return
    if (!controller.isOverlayVisible) return
    val bitmap = session.bitmap ?: return
    if (bitmap.isRecycled) return
    val phase = controller.phase
    val frameProgress = localProgress ?: controller.progress
    val local = phase != CatchDetailTransitionPhase.PREPARE &&
        !(phase == CatchDetailTransitionPhase.RETURN && frameProgress <= 0f)
    if (local != (localToken != null) || (local && localToken != session.token)) return
    val target = session.targetRectPx
    if (phase != CatchDetailTransitionPhase.PREPARE && target == null) return

    val homeRect = if (controller.phase == CatchDetailTransitionPhase.RETURN ||
        controller.phase == CatchDetailTransitionPhase.RETURN_PREVIEW
    ) {
        session.liveHomeReturnRectPx ?: session.sourceRectPx
    } else {
        session.sourceRectPx
    }
    val homeCorner = if (controller.phase == CatchDetailTransitionPhase.RETURN ||
        controller.phase == CatchDetailTransitionPhase.RETURN_PREVIEW
    ) {
        session.liveHomeReturnCornerPx ?: session.sourceCornerPx
    } else {
        session.sourceCornerPx
    }

    val aspect = bitmap.width.toFloat() / bitmap.height
    val src = session.sourcePose?.let {
        it.copy(
            box = homeRect,
            image = it.image.translate(homeRect.topLeft - it.box.topLeft),
            membraneAlpha = 0f,
        )
    } ?: PhotoEndpoint.fit(homeRect, aspect, homeCorner).copy(bottom = 0f, membraneAlpha = 0f)
    val dst = session.targetPose?.takeIf { it.box == target }?.copy(membraneAlpha = 0f)
        ?: target?.let { PhotoEndpoint.fit(it, aspect, session.targetCornerPx).copy(membraneAlpha = 0f) }
    Canvas(modifier.fillMaxSize()) {
        val q = CatchDetailTransitionTimings.photoMove(frameProgress)
        val fish = detailPlan?.immersive?.primary
        val center = if (fish == null) androidx.compose.ui.geometry.Offset(.5f,.5f) else
            androidx.compose.ui.geometry.Offset(((fish.left+fish.right)*.5).toFloat(),((fish.top+fish.bottom)*.5).toFloat())
        val pose = if (phase == CatchDetailTransitionPhase.PREPARE || dst == null) src else detailPose05(src,dst,q,center)
        // Reading live progress inside draw previously cleared the outgoing photo a
        // frame before SubcomposeLayout made the incoming hero visible.
        // Retain the exact endpoint under the receiver until its first draw releases SHARED.
        if (local && phase != CatchDetailTransitionPhase.SHARED && frameProgress >= 1f) return@Canvas
        val drawn = if (q <= 0f) drawSharedSource(bitmap,src,session.sourceField)
            else detailPhoto05(bitmap,pose,detailPlan,detailEdge,q,session.sourceClipPx)
        if (drawn) {
            if (com.yujian.ai.BuildConfig.DEBUG) Log.d("Detail05",
                "flight token=${session.token.take(8)} phase=$phase p=$frameProgress q=$q box=${pose.box} image=${pose.image}")
            controller.overlayDrawn(session.token, phase)
        }
    }
}

private fun lerpF(a: Float, b: Float, t: Float): Float = a + (b - a) * t
