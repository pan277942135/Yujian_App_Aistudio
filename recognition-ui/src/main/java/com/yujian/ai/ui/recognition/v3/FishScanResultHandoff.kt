package com.yujian.ai.ui.recognition.v3

import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.graphics.ImageBitmap

/**
 * V3.2 R4 contract — Result Hero continuous delivery.
 *
 * Carries the exact real fish cutout, locked fish-realm sceneId, shared EXIF-upright crop rect
 * (so Face A never recomputes a blind center Cover), layout version, and optical metadata.
 */
object FishScanResultHandoff {

    data class Frame(
        val imageId: String,
        val speciesName: String,
        val cutout: ImageBitmap,
        val cutoutWidthPx: Int,
        val cutoutHeightPx: Int,
        val tintArgb: Int,
        val nameInkArgb: Int,
        val photoAspect: Float,
        val handedOffAtMs: Long,
        val sceneId: String? = null,
        /** Source crop rectangle in EXIF-upright photo pixels shared by Reveal & Result Face A. */
        val sharedCropRect: Rect? = null,
        val layoutVersion: Int = 1,
        val inkCenterNormX: Float = 0.5f,
        val inkCenterNormY: Float = 0.845f,
        val celebrationTier: String = "NORMAL",
        val safeBouncePeak: Float = 1.06f,
    )

    @Volatile
    private var frame: Frame? = null

    fun publish(frame: Frame) {
        this.frame = frame
    }

    /** The last published frame, for the B-face snapshot (composed at save, never re-animated). */
    fun peek(): Frame? = frame

    /** Only a still-fresh presentation is adopted; a replayed or stale frame falls back to photo. */
    fun adopt(imageId: String, speciesName: String, nowMs: Long, maxAgeMs: Long = 12_000L): Frame? {
        val candidate = frame ?: return null
        if (candidate.imageId != imageId) return null
        if (!speciesName.isNullOrBlank() && candidate.speciesName != speciesName) return null
        if (nowMs - candidate.handedOffAtMs > maxAgeMs) return null
        return candidate
    }

    fun clear() {
        frame = null
    }
}
