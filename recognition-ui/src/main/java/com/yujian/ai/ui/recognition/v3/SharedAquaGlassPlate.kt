package com.yujian.ai.ui.recognition.v3

import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.IntSize
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlin.math.roundToInt

/**
 * KF00 V2.3 B01 — Process-wide shared reference to the Aqua Glass V6 non-empty Home clean plate.
 *
 * Registered once by the app layer from `R.drawable.kf00_agv6_clean_plate` (never duplicated into
 * `recognition-ui` resources) so camera (`IdentifyScreen`), recognition (`FishScanRevealOverlay`),
 * and Result/Detail (`BgContentSurface`) share the exact same luminous Aqua Glass V6 surface as
 * non-empty Home. Empty Home and the live camera preview surface remain untouched.
 */
object SharedAquaGlassPlate {
    @Volatile
    private var plate: ImageBitmap? = null
    private val _plateFlow = MutableStateFlow<ImageBitmap?>(null)
    val plateFlow: StateFlow<ImageBitmap?> = _plateFlow.asStateFlow()

    fun register(bitmap: ImageBitmap?) {
        if (bitmap != null) {
            plate = bitmap
            _plateFlow.value = bitmap
        }
    }

    fun current(): ImageBitmap? = plate

    fun clearForTest() {
        plate = null
        _plateFlow.value = null
    }

    /** Exact aspect-preserving center-cover crop matching Home `AquaGlassBackdrop`. */
    fun drawCover(
        scope: DrawScope,
        bitmap: ImageBitmap,
        alpha: Float = 1f,
    ) {
        val dstW = scope.size.width
        val dstH = scope.size.height
        if (dstW <= 0f || dstH <= 0f || bitmap.width <= 0 || bitmap.height <= 0) return
        val srcAspect = bitmap.width.toFloat() / bitmap.height.toFloat()
        val dstAspect = dstW / dstH
        val srcW: Int
        val srcH: Int
        if (dstAspect > srcAspect) {
            srcW = bitmap.width
            srcH = (bitmap.width / dstAspect).roundToInt().coerceIn(1, bitmap.height)
        } else {
            srcW = (bitmap.height * dstAspect).roundToInt().coerceIn(1, bitmap.width)
            srcH = bitmap.height
        }
        val srcX = ((bitmap.width - srcW) / 2).coerceAtLeast(0)
        val srcY = ((bitmap.height - srcH) / 2).coerceAtLeast(0)
        scope.drawImage(
            image = bitmap,
            srcOffset = IntOffset(srcX, srcY),
            srcSize = IntSize(srcW, srcH),
            dstOffset = IntOffset.Zero,
            dstSize = IntSize(dstW.roundToInt().coerceAtLeast(1), dstH.roundToInt().coerceAtLeast(1)),
            alpha = alpha.coerceIn(0f, 1f),
        )
    }
}

/**
 * Helper for B02 shutter optical anchor handoff across Home → Camera → Recognition without
 * coupling `recognition-ui` to `app`.
 */
object SharedShutterAnchor {
    @Volatile
    var centerNormX: Float = 0.5f

    @Volatile
    var centerNormY: Float = 0.845f

    @Volatile
    var opticalDiameterPx: Float = 0f

    @Volatile
    var active: Boolean = false

    fun publish(normX: Float, normY: Float, diameterPx: Float) {
        if (normX.isFinite() && normY.isFinite() && diameterPx.isFinite() && diameterPx > 1f) {
            centerNormX = normX.coerceIn(0.1f, 0.9f)
            centerNormY = normY.coerceIn(0.5f, 0.95f)
            opticalDiameterPx = diameterPx
            active = true
        }
    }

    fun clear() {
        active = false
        opticalDiameterPx = 0f
    }

    /** Pure B02 optical scale curve: starts at >= 1.00 * D0, cubic ease-out to 1.06 * D0 over 160ms. */
    fun opticalScaleAt(shutterAgeMs: Float): Float {
        if (shutterAgeMs <= 0f) return 1.00f
        val t = (shutterAgeMs / 160f).coerceIn(0f, 1f)
        val inv = 1f - t
        val cubicOut = 1f - inv * inv * inv
        return 1.00f + 0.06f * cubicOut
    }

    /** B03 helper: ensures ink top never encroaches within [minGapPx] of the photo clip bottom. */
    fun clampInkCenterY(
        rawCenterY: Float,
        inkDrawHeight: Float,
        photoClipBottom: Float,
        minGapPx: Float,
    ): Float {
        val minCenterY = photoClipBottom + minGapPx + inkDrawHeight * 0.5f
        return if (rawCenterY < minCenterY) minCenterY else rawCenterY
    }

    /** B14 helper: convert a `sceneCrop` that may be stored in normalized (0..1) or pixel coords. */
    fun resolveCropPixels(
        left: Float,
        top: Float,
        right: Float,
        bottom: Float,
        bitmapWidth: Int,
        bitmapHeight: Int,
    ): Rect {
        val w = bitmapWidth.coerceAtLeast(1).toFloat()
        val h = bitmapHeight.coerceAtLeast(1).toFloat()
        val normalized = left in 0f..1.01f && top in 0f..1.01f &&
            right in 0f..1.01f && bottom in 0f..1.01f
        val pxL = if (normalized) left * w else left
        val pxT = if (normalized) top * h else top
        val pxR = if (normalized) right * w else right
        val pxB = if (normalized) bottom * h else bottom
        val clampedL = pxL.coerceIn(0f, (w - 1f).coerceAtLeast(0f))
        val clampedT = pxT.coerceIn(0f, (h - 1f).coerceAtLeast(0f))
        val clampedR = pxR.coerceIn((clampedL + 1f).coerceAtMost(w), w)
        val clampedB = pxB.coerceIn((clampedT + 1f).coerceAtMost(h), h)
        return Rect(clampedL, clampedT, clampedR, clampedB)
    }
}
