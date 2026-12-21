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
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.RoundRect
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.drawscope.clipPath
import androidx.compose.ui.graphics.drawscope.drawIntoCanvas
import androidx.compose.ui.graphics.nativeCanvas
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.graphics.asImageBitmap
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import java.security.MessageDigest
import java.util.UUID
import kotlin.math.max
import kotlin.math.roundToInt

/**
 * Single-photo ownership states for Home → Catch Detail → Home (`02_CONTRACT.md` §4).
 */
enum class CatchDetailTransitionPhase {
    HOME,
    PREPARE,
    SHARED,
    DETAIL_A,
    RETURN,
}

/**
 * Exact timings from `docs/design/Yujian_KF00_R33_AIStudio_V2.zip/design/motion.json`.
 */
object CatchDetailTransitionTimings {
    const val OPEN_TOTAL_MS = 420
    const val RETURN_TOTAL_MS = 320
    const val FLIP_MS = 360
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

    /** `q = 1 - (1 - u)^3`. */
    fun easeOutCubic(u: Float): Float {
        val x = u.coerceIn(0f, 1f)
        val inv = 1f - x
        return 1f - inv * inv * inv
    }

    fun window(ms: Float, startMs: Float, endMs: Float): Float {
        if (endMs <= startMs) return if (ms >= endMs) 1f else 0f
        return ((ms - startMs) / (endMs - startMs)).coerceIn(0f, 1f)
    }

    /** Normalized 0..1 progress of each sub-channel from overall open progress `p` (0..1). */
    fun chromeExit(p: Float): Float = window(p * OPEN_TOTAL_MS, CHROME_EXIT_START_MS, CHROME_EXIT_END_MS)
    fun photoMove(p: Float): Float = easeOutCubic(window(p * OPEN_TOTAL_MS, PHOTO_START_MS, PHOTO_END_MS))
    fun panelBlend(p: Float): Float = window(p * OPEN_TOTAL_MS, PANEL_BLEND_START_MS, PANEL_BLEND_END_MS)
    fun metaReveal(p: Float): Float = easeOutCubic(window(p * OPEN_TOTAL_MS, META_START_MS, META_END_MS))
    fun noteReveal(p: Float): Float = easeOutCubic(window(p * OPEN_TOTAL_MS, NOTE_START_MS, NOTE_END_MS))
    fun galleryReveal(p: Float): Float = easeOutCubic(window(p * OPEN_TOTAL_MS, GALLERY_START_MS, GALLERY_END_MS))
}

/**
 * Snapshot of the Home hero photo slot captured when a settled card is tapped.
 * Never mixes dp with root px; never holds personal text/notes/EXIF GPS.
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
)

/** Active single-photo transition session (zero PII in logs). */
data class CatchTransitionSession(
    val token: String,
    val recordId: String,
    val hashedId: String,
    val physicalPage: Int,
    val photoKey: String,
    val sourceVersion: String,
    val sourceRectPx: Rect,
    val sourceClipPx: Rect,
    val sourceCornerPx: Float,
    val targetRectPx: Rect? = null,
    val targetCornerPx: Float = 0f,
    val renderPlanHash: String? = null,
    val bitmap: Bitmap? = null,
    val fromHome: Boolean = true,
    val fallbackFade: Boolean = false,
)

/**
 * Root-scoped single-owner controller for Home ↔ Catch Detail shared photo transitions.
 *
 * Guarantees:
 * - Only ONE visible photo owner draws at any frame (`overlay`, `home`, or `detail`).
 * - Navigation routes carry only `catchId` (plus optional `fromHome`); process death opens stable A.
 * - Reverse transition (`RETURN`, 320ms) starts from the *current* progress if triggered mid-flight.
 * - Missing source, deletion, cover change, timeout (450ms), or reduce-motion releases safely.
 */
@Stable
class CatchDetailTransitionController {
    var phase by mutableStateOf(CatchDetailTransitionPhase.HOME)
        private set

    var session by mutableStateOf<CatchTransitionSession?>(null)
        private set

    /** Continuous 0 (Home) -> 1 (Detail A) transition progress driven by one Animatable clock. */
    var progress by mutableFloatStateOf(0f)
        private set

    /** Last opened record ID so Home restores the closest physical page on return without glint. */
    var lastOpenedRecordId by mutableStateOf<String?>(null)
        private set

    var returningFromDetail by mutableStateOf(false)
        private set

    /** Record ID whose Detail page was opened from Home (must suppress first-time auto B-side). */
    var homeOriginRecordId by mutableStateOf<String?>(null)
        private set

    private val animator = Animatable(0f)
    private var activeJob: Job? = null
    private var timeoutJob: Job? = null
    private var detailFirstDrawn = false

    fun hasActiveSessionFor(recordId: String): Boolean =
        session?.recordId == recordId && phase != CatchDetailTransitionPhase.HOME

    /** True when the root overlay currently owns the photo pixels for [recordId]. */
    val isOverlayVisible: Boolean
        get() = session != null &&
            (phase == CatchDetailTransitionPhase.SHARED || phase == CatchDetailTransitionPhase.RETURN) &&
            session?.fallbackFade == false

    /** Single-owner suppression for Home source card photo. */
    fun suppressesHomePhoto(recordId: String): Boolean =
        session?.recordId == recordId &&
            (phase == CatchDetailTransitionPhase.SHARED ||
                phase == CatchDetailTransitionPhase.DETAIL_A ||
                phase == CatchDetailTransitionPhase.RETURN) &&
            session?.fallbackFade == false

    /** Single-owner suppression for Detail hero photo. */
    fun suppressesDetailPhoto(recordId: String): Boolean =
        session?.recordId == recordId &&
            (phase == CatchDetailTransitionPhase.PREPARE ||
                phase == CatchDetailTransitionPhase.SHARED ||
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
            physicalPage = source.physicalPage,
            photoKey = source.photoKey,
            sourceVersion = source.sourceVersion,
            sourceRectPx = source.photoRectRootPx,
            sourceClipPx = source.clipRectRootPx,
            sourceCornerPx = source.cornerRadiusPx,
            renderPlanHash = source.renderPlanHash,
            bitmap = source.bitmap,
            fromHome = true,
            fallbackFade = !canAnimate,
        )
        session = created
        progress = if (reduceMotion) 1f else 0f
        phase = if (canAnimate) CatchDetailTransitionPhase.PREPARE else CatchDetailTransitionPhase.DETAIL_A
        logEvent(created, "OPEN_START", if (canAnimate) "home" else "detail_instant")

        onNavigate()

        if (!canAnimate) {
            logEvent(created, if (reduceMotion) "REDUCE_MOTION_DIRECT" else "FALLBACK_DIRECT", "detail")
            return
        }

        // Guard against slow target measurement/texture load (450ms hard ceiling, no extra wait).
        timeoutJob?.cancel()
        timeoutJob = scope.launch {
            delay(CatchDetailTransitionTimings.PREPARE_TIMEOUT_MS)
            val current = session
            if (current?.token == token && phase == CatchDetailTransitionPhase.PREPARE) {
                session = current.copy(fallbackFade = true)
                progress = 1f
                phase = CatchDetailTransitionPhase.DETAIL_A
                logEvent(current, "PREPARE_TIMEOUT_FALLBACK", "detail")
            }
        }
    }

    /** Called by `FishRecordDetailScreen` once its hero slot reports root px coordinates. */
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
            animator.snapTo(0f)
            animator.animateTo(
                targetValue = 1f,
                animationSpec = tween(
                    durationMillis = CatchDetailTransitionTimings.OPEN_TOTAL_MS,
                    easing = LinearEasing,
                ),
            ) {
                progress = value
            }
            if (detailFirstDrawn) {
                progress = 1f
                phase = CatchDetailTransitionPhase.DETAIL_A
                logEvent(updated, "HANDOFF_TO_DETAIL", "detail")
            } else {
                // Keep overlay until Detail actually submits its first painted frame (or safety fallback).
                progress = 1f
                logEvent(updated, "WAIT_DETAIL_FIRST_DRAW", "overlay")
                delay(CatchDetailTransitionTimings.FALLBACK_FADE_MS.toLong())
                if (phase == CatchDetailTransitionPhase.SHARED && session?.token == updated.token) {
                    phase = CatchDetailTransitionPhase.DETAIL_A
                    logEvent(updated, "HANDOFF_DETAIL_TIMEOUT", "detail")
                }
            }
        }
    }

    /** Called only when Detail hero's photo has genuinely rendered once for [recordId]. */
    fun onDetailFirstPhotoDrawn(recordId: String) {
        val current = session ?: return
        if (current.recordId != recordId) return
        detailFirstDrawn = true
        if (phase == CatchDetailTransitionPhase.SHARED && progress >= 0.995f) {
            phase = CatchDetailTransitionPhase.DETAIL_A
            logEvent(current, "HANDOFF_TO_DETAIL_DRAWN", "detail")
        }
    }

    /** Reverses from current progress in 320ms back to Home. Falls back cleanly if source is gone. */
    fun beginReturn(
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
            logEvent(current, "RETURN_FALLBACK_RELEASE", "home")
            releaseToHome()
            onPopBack()
            return
        }

        val startProgress = progress.coerceIn(0f, 1f)
        phase = CatchDetailTransitionPhase.RETURN
        logEvent(current, "RETURN_START", "overlay")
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
            logEvent(current, "RETURN_DONE", "home")
            releaseToHome()
        }
    }

    /** Updates progress continuously during Android Predictive Back gesture (0=Detail, 1=back). */
    fun updatePredictiveBack(backFraction: Float) {
        val current = session ?: return
        if (current.fallbackFade || current.targetRectPx == null) return
        if (phase == CatchDetailTransitionPhase.DETAIL_A || phase == CatchDetailTransitionPhase.RETURN) {
            phase = CatchDetailTransitionPhase.RETURN
            progress = (1f - backFraction.coerceIn(0f, 1f))
        }
    }

    /** Cancels Predictive Back and smoothly restores Detail A. */
    fun cancelPredictiveBack(scope: CoroutineScope) {
        val current = session ?: return
        if (phase != CatchDetailTransitionPhase.RETURN) return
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
            logEvent(current, "PREDICTIVE_BACK_CANCELLED", "detail")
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
        session = null
        progress = 0f
        phase = CatchDetailTransitionPhase.HOME
        detailFirstDrawn = false
    }

    private fun logEvent(s: CatchTransitionSession, event: String, owner: String) {
        runCatching {
            val rect = s.sourceRectPx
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
 * Single root-level shared photo layer rendered strictly during `SHARED` and `RETURN`.
 * Reuses the exact `Bitmap` captured from Home (zero re-decode, zero recycle, single texture owner).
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
    val q = CatchDetailTransitionTimings.photoMove(controller.progress)

    val left = lerpF(session.sourceRectPx.left, target.left, q)
    val top = lerpF(session.sourceRectPx.top, target.top, q)
    val width = lerpF(session.sourceRectPx.width, target.width, q).coerceAtLeast(1f)
    val height = lerpF(session.sourceRectPx.height, target.height, q).coerceAtLeast(1f)
    val radius = lerpF(session.sourceCornerPx, session.targetCornerPx, q).coerceAtLeast(0f)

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
            val imgAspect = bitmap.width.toFloat() / bitmap.height.coerceAtLeast(1).toFloat()
            val dstAspect = width / height
            val coverScale = max(width / bitmap.width.coerceAtLeast(1), height / bitmap.height.coerceAtLeast(1))
            val drawW = bitmap.width * coverScale
            val drawH = bitmap.height * coverScale
            val drawLeft = left + (width - drawW) * 0.5f
            val drawTop = top + (height - drawH) * 0.5f
            val srcW = bitmap.width
            val srcH = bitmap.height
            if (imgAspect.isFinite() && dstAspect.isFinite()) {
                drawImage(
                    image = bitmap.asImageBitmap(),
                    srcOffset = IntOffset.Zero,
                    srcSize = IntSize(srcW, srcH),
                    dstOffset = IntOffset(drawLeft.roundToInt(), drawTop.roundToInt()),
                    dstSize = IntSize(drawW.roundToInt().coerceAtLeast(1), drawH.roundToInt().coerceAtLeast(1)),
                )
            }
        }
    }
}

private fun lerpF(a: Float, b: Float, t: Float): Float = a + (b - a) * t
