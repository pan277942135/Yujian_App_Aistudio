package com.yujian.ai.ui.recognition.v3

import androidx.compose.ui.graphics.ImageBitmap

/**
 * V3.1 contract 09 — Result Hero continuous delivery.
 *
 * The reveal scene ends on a real fish cutout over the calm tint (#C6DED8) with the species name
 * painted once. Instead of letting the Result route rebuild that from the raw photo (which
 * letterboxes the photo and re-animates the name), the scene publishes the exact final frame here
 * and the Result hero draws it as its first composition. That is the cross-route transition
 * layer: same pixels, same name, no second reveal.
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
