package com.yujian.ai.ui.recognition.v3

import android.util.Log
import androidx.compose.ui.geometry.Rect
import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToInt
import java.util.concurrent.ConcurrentHashMap

enum class WaterPage {
    HOME,
    EMPTY_HOME,
    CAMERA,
    REVEAL,
    RESULT,
    DETAIL,
    FLIGHT,
}

enum class WaterFace {
    FRONT,
    TURNING,
    BACK,
    CAMERA,
}

/**
 * R25.3 single water-seam geometry authority. Layout bounds (full un-clipped Hero rect) are kept
 * separate from visible/clipped bounds and the root viewport. [waterSeamY] is always derived from
 * [heroFullRect.bottom], never from a clipped `boundsInRoot` result.
 */
data class WaterSeamGeometry(
    val heroFullRect: Rect,
    val heroVisibleRect: Rect,
    val rootViewportRect: Rect,
    val waterSeamY: Float,
) {
    val heroLocalHeightPx: Float get() = heroFullRect.height.coerceAtLeast(0f)
    val isSeamInViewport: Boolean get() = waterSeamY > 0.5f && waterSeamY <= rootViewportRect.height + 1f
    val isSeamAboveViewport: Boolean get() = waterSeamY <= 0.5f

    fun toWaterFrame(
        page: WaterPage,
        face: WaterFace,
        scrollOffsetPx: Float = (-heroFullRect.top).coerceAtLeast(0f),
        liftProgress: Float = 1f,
        wavePhase: Float = 0f,
        opacity: Float = 1f,
        masterReady: Boolean = false,
        ownerKey: String = "",
    ): WaterFrame = WaterFrame.heroSeamFrame(
        page = page,
        face = face,
        viewportWidthPx = rootViewportRect.width,
        viewportHeightPx = rootViewportRect.height,
        heroRectRootPx = heroFullRect,
        scrollOffsetPx = scrollOffsetPx,
        liftProgress = liftProgress,
        wavePhase = wavePhase,
        opacity = opacity,
        masterReady = masterReady,
        foregroundEnabled = waterSeamY > 0.5f,
        ownerKey = ownerKey,
    )

    companion object {
        /** Converts a full LayoutCoordinates-derived Hero rect and root rect into viewport-local geometry. */
        fun fromRootRects(heroRootRect: Rect, rootViewportRootRect: Rect): WaterSeamGeometry {
            val full = heroRootRect.translate(
                -rootViewportRootRect.left,
                -rootViewportRootRect.top,
            )
            val vpW = rootViewportRootRect.width.coerceAtLeast(0f)
            val vpH = rootViewportRootRect.height.coerceAtLeast(0f)
            val left = full.left.coerceIn(0f, vpW)
            val top = full.top.coerceIn(0f, vpH)
            val right = full.right.coerceIn(0f, vpW)
            val bottom = full.bottom.coerceIn(0f, vpH)
            val visible = if (right > left && bottom > top) Rect(left, top, right, bottom) else Rect.Zero
            return WaterSeamGeometry(
                heroFullRect = full,
                heroVisibleRect = visible,
                rootViewportRect = Rect(0f, 0f, vpW, vpH),
                waterSeamY = full.bottom,
            )
        }
    }
}

/**
 * Single coordinate & texture contract shared by the water backdrop, the seam foreground membrane,
 * Camera preview, Detail scroll, A/B flip, and Home <-> Detail / Save photo flights (R24.1 §02).
 *
 * All dimensions are in pixels in the owning viewport/root coordinate space (unless explicitly
 * converted by [toLocalForHero]). Fixed design ratios (720/935, 810/366) are only reference fallbacks,
 * never substitutes for the measured [seamYPx].
 */
data class WaterFrame(
    val page: WaterPage,
    val face: WaterFace,
    val viewportWidthPx: Float,
    val viewportHeightPx: Float,
    val contentRectPx: Rect,
    val seamYPx: Float,
    val scrollOffsetPx: Float = 0f,
    val liftProgress: Float = 1f,
    val wavePhase: Float = 0f,
    val opacity: Float = 1f,
    val masterReady: Boolean = false,
    val foregroundEnabled: Boolean = true,
    val ownerKey: String = "",
) {
    val isValid: Boolean
        get() = viewportWidthPx > 0f && viewportHeightPx > 0f &&
            viewportWidthPx.isFinite() && viewportHeightPx.isFinite() &&
            seamYPx.isFinite() && contentRectPx.isFinite

    /** Returns a frame translated by vertical scroll delta (+scroll = content moved upward). */
    fun shiftedForScroll(scrollDeltaPx: Float): WaterFrame {
        if (!scrollDeltaPx.isFinite()) return this
        val dy = -scrollDeltaPx
        return copy(
            contentRectPx = contentRectPx.translate(0f, dy),
            seamYPx = seamYPx + dy,
            scrollOffsetPx = scrollOffsetPx + scrollDeltaPx,
        )
    }

    /**
     * Returns a hero-local copy sharing the exact same root texture origin as [viewportHeightPx].
     * Callers must pass the full, un-clipped hero top in root viewport coordinates.
     */
    fun forLocalOverlay(localTopOffsetPx: Float): WaterFrame = copy(
        contentRectPx = contentRectPx.translate(0f, -localTopOffsetPx),
        seamYPx = seamYPx - localTopOffsetPx,
        foregroundEnabled = foregroundEnabled && seamYPx > 0.5f,
    )

    /** R25.3: converts root coordinates to the Hero-local overlay exactly once. */
    fun forHeroLocalOverlay(): WaterFrame = forLocalOverlay(contentRectPx.top)

    /** Smoothly hides foreground membrane only once the seam leaves the viewport top. */
    fun isSeamInViewport(): Boolean = isValid && seamYPx > 0.5f && seamYPx <= viewportHeightPx + 1f

    /** Effective membrane opacity clamped safely for offscreen/zero-area cases. */
    fun effectiveOpacity(): Float {
        if (!isValid || !foregroundEnabled || opacity <= 0f || liftProgress <= 0f) return 0f
        if (seamYPx <= 0.5f) return 0f
        return opacity.coerceIn(0f, 1f)
    }

    companion object {
        fun cameraSeamFrame(
            viewportWidthPx: Float,
            viewportHeightPx: Float,
            previewBottomPx: Float,
            wavePhase: Float = 0f,
            ownerKey: String = "camera",
        ): WaterFrame = WaterFrame(
            page = WaterPage.CAMERA,
            face = WaterFace.CAMERA,
            viewportWidthPx = viewportWidthPx,
            viewportHeightPx = viewportHeightPx,
            contentRectPx = Rect(0f, 0f, viewportWidthPx.coerceAtLeast(0f), previewBottomPx.coerceAtLeast(0f)),
            seamYPx = previewBottomPx,
            scrollOffsetPx = 0f,
            liftProgress = 0f,
            wavePhase = wavePhase.coerceIn(0f, 1f),
            opacity = 1f,
            masterReady = false,
            foregroundEnabled = true,
            ownerKey = ownerKey,
        )

        fun heroSeamFrame(
            page: WaterPage,
            face: WaterFace,
            viewportWidthPx: Float,
            viewportHeightPx: Float,
            heroRectRootPx: Rect,
            scrollOffsetPx: Float = 0f,
            liftProgress: Float = 1f,
            wavePhase: Float = 0f,
            opacity: Float = 1f,
            masterReady: Boolean = false,
            foregroundEnabled: Boolean = true,
            ownerKey: String = "",
        ): WaterFrame = WaterFrame(
            page = page,
            face = face,
            viewportWidthPx = viewportWidthPx,
            viewportHeightPx = viewportHeightPx,
            contentRectPx = heroRectRootPx,
            seamYPx = heroRectRootPx.bottom,
            scrollOffsetPx = scrollOffsetPx,
            liftProgress = liftProgress.coerceIn(0f, 1f),
            wavePhase = wavePhase.coerceIn(0f, 1f),
            opacity = opacity.coerceIn(0f, 1f),
            masterReady = masterReady,
            foregroundEnabled = foregroundEnabled,
            ownerKey = ownerKey,
        )

        fun flightSeamFrame(
            viewportWidthPx: Float,
            viewportHeightPx: Float,
            movingBoxPx: Rect,
            liftProgress: Float,
            wavePhase: Float = 0f,
            opacity: Float = liftProgress,
            masterReady: Boolean = false,
            ownerKey: String = "",
        ): WaterFrame = WaterFrame(
            page = WaterPage.FLIGHT,
            face = WaterFace.FRONT,
            viewportWidthPx = viewportWidthPx,
            viewportHeightPx = viewportHeightPx,
            contentRectPx = movingBoxPx,
            seamYPx = movingBoxPx.bottom,
            scrollOffsetPx = 0f,
            liftProgress = liftProgress.coerceIn(0f, 1f),
            wavePhase = wavePhase.coerceIn(0f, 1f),
            opacity = opacity.coerceIn(0f, 1f),
            masterReady = masterReady,
            foregroundEnabled = opacity > 0.004f && liftProgress > 0.004f,
            ownerKey = ownerKey,
        )
    }
}

/**
 * Pure JVM-testable texture registration math matching `r205_raised` (841×1870) and `r205_calm` (841×430).
 * Ensures the backdrop and foreground membrane sample the exact same vertical coordinates for any
 * measured [seamYPx], viewport ratio, or scroll offset — zero double crest, zero negative bounds.
 */
object WaterTextureAnchor {
    /** Canonical R20.5 design aspect ratio (935 / 420). */
    const val DESIGN_ASPECT_H_OVER_W = 935f / 420f

    /** Normalized row in `r205_raised` where the foreground feather begins (`raised[2]`). */
    const val RAISED_FEATHER_START = 0.28f

    /** Normalized row in `r205_raised` where the bright water seam sits (`raised[6]`). */
    const val RAISED_SEAM_ROW = 0.42f

    /** Normalized row in `r205_raised` where the lower calm aqua body begins (`raised[9]`). */
    const val RAISED_LOWER_BODY_ROW = 0.655f

    /** Compact conservative feather ratio when no trusted Mask/master is available. */
    const val SAFE_FALLBACK_FEATHER_FRACTION = 0.068f

    /** Vertical pixel span of the top edge strip in `r205_calm` (841×430) mirrored above preview bottom. */
    const val CALM_EDGE_SRC_PX = 116
    const val CALM_EDGE_DESIGN_DP_AT_420 = 58f

    data class TextureSpan(
        val topPx: Float,
        val bottomPx: Float,
    ) {
        val heightPx: Float get() = (bottomPx - topPx).coerceAtLeast(0f)
    }

    data class FeatherBand(
        val topPx: Float,
        val bottomPx: Float,
    ) {
        val isEmpty: Boolean get() = bottomPx <= topPx + 0.5f
    }

    /** Reference height for sampling `r205_raised` without vertical ripple distortion. */
    fun referenceHeightPx(viewportWidthPx: Float, viewportHeightPx: Float): Float {
        if (viewportWidthPx <= 0f || viewportHeightPx <= 0f) return 0f
        return max(viewportHeightPx, viewportWidthPx * DESIGN_ASPECT_H_OVER_W)
    }

    /**
     * Exact destination vertical span for `r205_raised` anchored so its bright seam line
     * ([RAISED_SEAM_ROW]) sits directly at [seamYPx]. Both backdrop and foreground MUST use this span.
     */
    fun raisedSpanForSeam(
        viewportWidthPx: Float,
        viewportHeightPx: Float,
        seamYPx: Float,
    ): TextureSpan {
        val texH = referenceHeightPx(viewportWidthPx, viewportHeightPx)
        val top = seamYPx - RAISED_SEAM_ROW * texH
        return TextureSpan(topPx = top, bottomPx = top + texH)
    }

    /**
     * Vertical feather band above [seamYPx] for the foreground membrane.
     * Uses the full R20.5 band (0.14 * texH) when a real fish Mask protects the subject, or a compact
     * safe edge band when [masterReady] is false so subject edges remain protected.
     * Always clamped to >= 0 and <= [seamYPx] with non-negative height.
     */
    fun foregroundFeatherBand(
        viewportWidthPx: Float,
        viewportHeightPx: Float,
        seamYPx: Float,
        masterReady: Boolean,
        minTopBoundPx: Float = 0f,
    ): FeatherBand {
        if (viewportWidthPx <= 0f || viewportHeightPx <= 0f || seamYPx <= 0.5f) {
            return FeatherBand(0f, 0f)
        }
        val texH = referenceHeightPx(viewportWidthPx, viewportHeightPx)
        val featherFraction = if (masterReady) {
            RAISED_SEAM_ROW - RAISED_FEATHER_START
        } else {
            SAFE_FALLBACK_FEATHER_FRACTION
        }
        val rawTop = seamYPx - featherFraction * texH
        val clampedBottom = min(seamYPx, viewportHeightPx)
        val clampedTop = max(rawTop, max(0f, minTopBoundPx)).coerceAtMost(clampedBottom)
        return FeatherBand(clampedTop, clampedBottom)
    }

    /**
     * Vertical feather band for the camera preview bottom seam (F01) reusing `r205_calm` (841×430).
     * Never exceeds [seamYPx] or produces negative height.
     */
    fun cameraSeamFeatherBand(
        viewportWidthPx: Float,
        seamYPx: Float,
    ): FeatherBand {
        if (viewportWidthPx <= 0f || seamYPx <= 0.5f) return FeatherBand(0f, 0f)
        val featherH = (CALM_EDGE_DESIGN_DP_AT_420 * (viewportWidthPx / 420f))
            .coerceIn(0f, seamYPx)
        return FeatherBand(seamYPx - featherH, seamYPx)
    }

    /**
     * Computes destination bottom Y for the lower calm aqua body when [raisedSpan.bottomPx]
     * scrolls above [viewportHeightPx]. Guarantees continuous bottom coverage without repeating crests.
     */
    fun lowerCoverStartY(raisedSpan: TextureSpan): Float =
        raisedSpan.topPx + RAISED_LOWER_BODY_ROW * raisedSpan.heightPx
}

/**
 * Rate-limited, PII-free structured diagnostics for R24.1 water continuity & handoff verification.
 * Logs never include file paths, photo content, account identifiers, or raw user data.
 */
object WaterDiagnostics {
    private const val TAG = "YujianWater"
    private const val MIN_FRAME_INTERVAL_MS = 250L
    private val lastFrameLogMs = ConcurrentHashMap<String, Long>()
    private val lastFrameSignature = ConcurrentHashMap<String, String>()

    fun logPlatesReady(
        source: String,
        ok: Boolean,
        aquaW: Int = 0,
        raisedW: Int = 0,
        calmW: Int = 0,
        error: String? = null,
    ) {
        val safeErr = error?.replace("\n", " ")?.take(80)
        runCatching {
            Log.i(
                TAG,
                "WATER_PLATES_READY source=$source ok=$ok aquaW=$aquaW raisedW=$raisedW calmW=$calmW" +
                    if (safeErr != null) " err=$safeErr" else "",
            )
        }
    }

    fun logWaterFrame(frame: WaterFrame, nowMs: Long = System.currentTimeMillis()) {
        val key = "${frame.page.name}:${frame.face.name}"
        val sig = "m=${frame.masterReady},f=${frame.foregroundEnabled},seam=${frame.seamYPx.roundToInt() / 16}"
        val prevMs = lastFrameLogMs[key] ?: 0L
        val prevSig = lastFrameSignature[key]
        if (prevSig == sig && nowMs - prevMs < MIN_FRAME_INTERVAL_MS) return
        lastFrameLogMs[key] = nowMs
        lastFrameSignature[key] = sig
        val r = frame.contentRectPx
        runCatching {
            Log.i(
                TAG,
                "WATER_FRAME page=${frame.page.name} face=${frame.face.name} " +
                    "rect=[${r.left.roundToInt()},${r.top.roundToInt()},${r.right.roundToInt()},${r.bottom.roundToInt()}] " +
                    "seamY=${frame.seamYPx.roundToInt()} scroll=${frame.scrollOffsetPx.roundToInt()} " +
                    "phase=${"%.2f".format(frame.wavePhase)} masterReady=${frame.masterReady} " +
                    "foregroundEnabled=${frame.foregroundEnabled} owner=${frame.ownerKey.take(24)}",
            )
        }
    }

    fun logPhotoOwner(
        token: String,
        versionHash: String,
        paintReady: Boolean,
        phase: String,
    ) {
        runCatching {
            Log.i(
                TAG,
                "PHOTO_OWNER token=${token.take(8)} version=${versionHash.take(12)} " +
                    "paintReady=$paintReady phase=$phase",
            )
        }
    }

    fun logFlashFeedback(
        pressed: Boolean,
        torchRealState: Boolean,
        enabled: Boolean,
        hasFlashUnit: Boolean,
    ) {
        runCatching {
            Log.i(
                TAG,
                "FLASH_FEEDBACK pressed=$pressed torchRealState=$torchRealState " +
                    "enabled=$enabled hasFlashUnit=$hasFlashUnit",
            )
        }
    }

    fun resetForTest() {
        lastFrameLogMs.clear()
        lastFrameSignature.clear()
    }
}
