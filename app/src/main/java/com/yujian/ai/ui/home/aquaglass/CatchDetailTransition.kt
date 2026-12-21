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
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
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
    const val OPEN_TOTAL_MS = 420
    const val RETURN_TOTAL_MS = 320
    const val FLIP_MS = FishFilmMotion.FLIP_WALL_MS
    const val PREPARE_TIMEOUT_MS = 450L
    const val FALLBACK_FADE_MS = 160

    const val PRESS_RELEASE_END_MS = 70f
    const val CHROME_EXIT_START_MS = 40f
    const val CHROME_EXIT_END_MS = 150f
    const val PHOTO_START_MS = 40f
    const val PHOTO_END_MS = 330f
    const val PANEL_BLEND_START_MS = 100f
    const val PANEL_BLEND_END_MS = 300f
    const val META_START_MS = 180f
    const val META_END_MS = 380f
    const val NOTE_START_MS = 210f
    const val NOTE_END_MS = 375f
    const val GALLERY_START_MS = 255f
    const val GALLERY_END_MS = 420f

    const val NOTE_RISE_DP = 8f
    const val GALLERY_RISE_DP = 12f

    fun easeOutCubic(u: Float): Float = FishFilmMotion.easeOutCubic(u)

    fun window(ms: Float, startMs: Float, endMs: Float): Float {
        if (endMs <= startMs) return if (ms >= endMs) 1f else 0f
        return ((ms - startMs) / (endMs - startMs)).coerceIn(0f, 1f)
    }

    fun chromeExit(p: Float): Float = window(p * OPEN_TOTAL_MS, CHROME_EXIT_START_MS, CHROME_EXIT_END_MS)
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
    val sourceFitsCover: Boolean = true,
    val ownerScope: String = "",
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
    val liveHomeReturnRectPx: Rect? = null,
    val liveHomeReturnCornerPx: Float? = null,
    val renderPlanHash: String? = null,
    val bitmap: Bitmap? = null,
    val sourceAspectRatio: Float? = null,
    val sourceFitsCover: Boolean = true,
    val fromHome: Boolean = true,
    val fallbackFade: Boolean = false,
)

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

    var lastOpenedRecordId by mutableStateOf<String?>(null)
        private set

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

    fun hasActiveSessionFor(recordId: String): Boolean =
        session?.recordId == recordId && phase != CatchDetailTransitionPhase.HOME

    /** True when the root overlay currently owns the visible photo pixels. */
    val isOverlayVisible: Boolean
        get() = session != null &&
            (phase == CatchDetailTransitionPhase.SHARED ||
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
        val token = UUID.randomUUID().toString().take(8)
        val hashed = hashId(source.recordId)
        val canAnimate = !reduceMotion &&
            source.photoRectRootPx.width > 1f &&
            source.photoRectRootPx.height > 1f &&
            source.bitmap != null &&
            !source.bitmap.isRecycled

        detailFirstDrawn = false
        lastOpenedRecordId = source.recordId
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
            sourceFitsCover = source.sourceFitsCover,
            fromHome = true,
            fallbackFade = !canAnimate,
        )
        session = created
        progress = if (reduceMotion) 1f else 0f
        fallbackFadeAlpha = if (!canAnimate && !reduceMotion) 0f else 1f
        phase = if (canAnimate) CatchDetailTransitionPhase.PREPARE else CatchDetailTransitionPhase.DETAIL_A
        logEvent(created, "OPEN_START", if (canAnimate) "home" else "detail_fallback")

        onNavigate()

        if (!canAnimate) {
            if (!reduceMotion) startFallbackFadeIn(scope)
            logEvent(created, if (reduceMotion) "REDUCE_MOTION_DIRECT" else "FALLBACK_FADE_160", "detail")
            return
        }

        // 450ms prepare ceiling from click: if target hasn't measured yet, execute real 160ms fade-in.
        timeoutJob?.cancel()
        timeoutJob = scope.launch {
            delay(CatchDetailTransitionTimings.PREPARE_TIMEOUT_MS)
            val current = session
            if (current?.token == token && phase == CatchDetailTransitionPhase.PREPARE) {
                session = current.copy(fallbackFade = true)
                progress = 1f
                phase = CatchDetailTransitionPhase.DETAIL_A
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
    ) {
        val current = session ?: return
        if (current.recordId != recordId) return
        if (targetRectPx.width <= 1f || targetRectPx.height <= 1f) return
        val updated = current.copy(targetRectPx = targetRectPx, targetCornerPx = targetCornerPx)
        session = updated
        if (phase != CatchDetailTransitionPhase.PREPARE || current.fallbackFade) return

        timeoutJob?.cancel()
        phase = CatchDetailTransitionPhase.SHARED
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
                phase = CatchDetailTransitionPhase.DETAIL_A
                logEvent(updated, "OWNER_SWITCH_TO_DETAIL", "detail")
            } else {
                // Keep overlay until Detail genuinely submits its drawn frame (bounded by 160ms safety).
                progress = 1f
                logEvent(updated, "WAIT_DETAIL_DRAW_READY", "overlay")
                delay(CatchDetailTransitionTimings.FALLBACK_FADE_MS.toLong())
                if (phase == CatchDetailTransitionPhase.SHARED && session?.token == updated.token) {
                    phase = CatchDetailTransitionPhase.DETAIL_A
                    logEvent(updated, "OWNER_SWITCH_TIMEOUT", "detail")
                }
            }
        }
    }

    /** Called by Home whenever a card's root rect updates during return so we never use stale coords. */
    fun onHomeTargetMeasured(recordId: String, rectPx: Rect, cornerPx: Float) {
        val current = session ?: return
        if (current.recordId != recordId) return
        if (rectPx.width <= 1f || rectPx.height <= 1f) return
        session = current.copy(liveHomeReturnRectPx = rectPx, liveHomeReturnCornerPx = cornerPx)
    }

    /** Called ONLY once Detail hero's actual photo content has rendered once (never on invisible alpha=0 load). */
    fun onDetailFirstPhotoDrawn(recordId: String, contentVersion: String? = null) {
        val current = session ?: return
        if (current.recordId != recordId) return
        if (contentVersion != null && contentVersion != current.sourceVersion) return
        detailFirstDrawn = true
        if (phase == CatchDetailTransitionPhase.SHARED && progress >= 0.995f) {
            phase = CatchDetailTransitionPhase.DETAIL_A
            logEvent(current, "OWNER_SWITCH_DRAW_READY", "detail")
        }
    }

    /** Live Predictive Back preview (0=Detail, 1=back). Separated from commit so commit always fires. */
    fun previewReturn(backFraction: Float) {
        val current = session ?: return
        if (current.fallbackFade || current.targetRectPx == null) return
        if (phase == CatchDetailTransitionPhase.DETAIL_A || phase == CatchDetailTransitionPhase.RETURN_PREVIEW) {
            activeJob?.cancel()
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
                    durationMillis = ((1f - start) * 180f).roundToInt().coerceAtLeast(16),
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
            onPopBack()
            return
        }

        val startProgress = progress.coerceIn(0f, 1f)
        phase = CatchDetailTransitionPhase.RETURN
        logEvent(current, "BACK_COMMIT", "overlay")
        onPopBack()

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
            logEvent(current, "LEASE_RELEASE", "home")
            releaseToHome()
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

    fun clearHomeOrigin(recordId: String) {
        if (homeOriginRecordId == recordId) homeOriginRecordId = null
    }

    fun releaseToHome() {
        timeoutJob?.cancel()
        activeJob?.cancel()
        fadeJob?.cancel()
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
 * Single root-level shared photo layer rendered strictly during `SHARED`, `RETURN_PREVIEW`, and `RETURN`.
 *
 * V2.2 P0 fix: interpolates uniform image scale + exact aspect-preserving anchor between source
 * (`FIT` or `COVER`) and target window instead of blind center-cover snap. Uses live return coords
 * whenever available so returning after scroll/reorder always lands on the current card slot.
 */
@Composable
fun CatchSharedPhotoOverlay(
    controller: CatchDetailTransitionController,
    modifier: Modifier = Modifier,
) {
    val session = controller.session ?: return
    if (!controller.isOverlayVisible) return
    val bitmap = session.bitmap ?: return
    if (bitmap.isRecycled) return
    val target = session.targetRectPx ?: return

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

    val q = CatchDetailTransitionTimings.photoMove(controller.progress)
    val left = lerpF(homeRect.left, target.left, q)
    val top = lerpF(homeRect.top, target.top, q)
    val width = lerpF(homeRect.width, target.width, q).coerceAtLeast(1f)
    val height = lerpF(homeRect.height, target.height, q).coerceAtLeast(1f)
    val radius = lerpF(homeCorner, session.targetCornerPx, q).coerceAtLeast(0f)

    val imgW = bitmap.width.coerceAtLeast(1).toFloat()
    val imgH = bitmap.height.coerceAtLeast(1).toFloat()

    // Compute exact endpoint uniform scales so t=0 matches source framing and t=1 matches target framing.
    val srcScale = if (session.sourceFitsCover) {
        max(homeRect.width / imgW, homeRect.height / imgH)
    } else {
        min(homeRect.width / imgW, homeRect.height / imgH)
    }
    val dstScale = min(target.width / imgW, target.height / imgH)
    val scale = lerpF(srcScale, dstScale, q).coerceAtLeast(0.001f)
    val drawW = imgW * scale
    val drawH = imgH * scale
    val drawLeft = left + (width - drawW) * 0.5f
    val drawTop = top + (height - drawH) * 0.5f

    Canvas(modifier = modifier.fillMaxSize()) {
        val clip = Path().apply {
            addRoundRect(
                RoundRect(
                    left = left,
                    top = top,
                    right = left + width,
                    bottom = top + height,
                    cornerRadius = CornerRadius(radius, radius),
                ),
            )
        }
        clipPath(clip) {
            drawImage(
                image = bitmap.asImageBitmap(),
                srcOffset = IntOffset.Zero,
                srcSize = IntSize(bitmap.width, bitmap.height),
                dstOffset = IntOffset(drawLeft.roundToInt(), drawTop.roundToInt()),
                dstSize = IntSize(drawW.roundToInt().coerceAtLeast(1), drawH.roundToInt().coerceAtLeast(1)),
            )
        }
    }
}

private fun lerpF(a: Float, b: Float, t: Float): Float = a + (b - a) * t
