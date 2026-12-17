package com.yujian.ai.ui.home.aquaglass

import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.Rect
import kotlin.math.abs
import kotlin.math.max
import kotlin.math.min

/**
 * F02 — one photo coordinate system for planner, decoder and executor.
 *
 * The planner works in **source pixels** (the oriented intrinsic size it was given by the decoder
 * probe). The executor draws a **sampled bitmap** whose pixel size is the media viewport at the
 * current density, so the two sizes differ on most devices. The old executor clamped the plan crop
 * into the sampled bitmap (`coerceAtMost(bmpW)`) instead of mapping it, which changed the visible
 * region and — for FULL_BLEED, where the destination stays the viewport — stretched the fish.
 *
 * The mapping below is the only conversion between the two spaces:
 *  - a uniform scale is used (never per-axis), so the photo keeps its original aspect ratio;
 *  - when the sampled bitmap and the plan agree, the scale is exactly 1 and the plan is used verbatim;
 *  - `anisotropy` reports the (small) aspect difference between the decode size and the source size
 *    so the evidence can state it instead of hiding it.
 */
internal data class AquaGlassSourceMapping(
    val scaleX: Float,
    val scaleY: Float,
    /** Uniform scale actually applied (min of the two axes) — never non-uniform. */
    val scale: Float,
    /** |scaleX - scaleY| / max(scaleX, scaleY); 0 means the two spaces agree exactly. */
    val anisotropy: Float,
) {
    val exact: Boolean get() = anisotropy <= EXACT_TOLERANCE

    companion object {
        const val EXACT_TOLERANCE = 0.0005f
    }
}

/** Crop window of the plan, expressed in the sampled bitmap's pixel space. */
internal data class AquaGlassMappedCrop(
    val left: Float,
    val top: Float,
    val width: Float,
    val height: Float,
    val mapping: AquaGlassSourceMapping,
)

/**
 * Maps the plan's source-pixel crop onto the sampled bitmap.
 * @return null when any input is non-positive (caller keeps the placeholder).
 */
internal fun aquaGlassSourceMapping(
    planSourceWidthPx: Int,
    planSourceHeightPx: Int,
    bitmapWidthPx: Int,
    bitmapHeightPx: Int,
): AquaGlassSourceMapping? {
    if (planSourceWidthPx <= 0 || planSourceHeightPx <= 0) return null
    if (bitmapWidthPx <= 0 || bitmapHeightPx <= 0) return null
    val sx = bitmapWidthPx.toFloat() / planSourceWidthPx.toFloat()
    val sy = bitmapHeightPx.toFloat() / planSourceHeightPx.toFloat()
    val uniform = min(sx, sy)
    val worst = max(sx, sy)
    val anisotropy = if (worst <= 0f) 1f else abs(sx - sy) / worst
    return AquaGlassSourceMapping(scaleX = sx, scaleY = sy, scale = uniform, anisotropy = anisotropy)
}

/**
 * Maps [AquaGlassRenderPlan.cropLeftPx] … onto [bitmapWidthPx] × [bitmapHeightPx].
 *
 * The plan crop is expressed in source pixels; multiply by the uniform scale, then clamp only to the
 * bitmap bounds (the clamp cannot change the visible region unless the crop really exceeds the
 * bitmap, which the log line reports).
 */
internal fun aquaGlassMapCrop(
    plan: AquaGlassRenderPlan,
    bitmapWidthPx: Int,
    bitmapHeightPx: Int,
): AquaGlassMappedCrop? {
    val mapping = aquaGlassSourceMapping(
        plan.sourceWidthPx, plan.sourceHeightPx, bitmapWidthPx, bitmapHeightPx,
    ) ?: return null
    if (plan.cropWidthPx <= 0f || plan.cropHeightPx <= 0f) return null
    val w = (plan.cropWidthPx * mapping.scale).coerceAtMost(bitmapWidthPx.toFloat()).coerceAtLeast(1f)
    val h = (plan.cropHeightPx * mapping.scale).coerceAtMost(bitmapHeightPx.toFloat()).coerceAtLeast(1f)
    val left = (plan.cropLeftPx * mapping.scale).coerceIn(0f, (bitmapWidthPx - w).coerceAtLeast(0f))
    val top = (plan.cropTopPx * mapping.scale).coerceIn(0f, (bitmapHeightPx - h).coerceAtLeast(0f))
    return AquaGlassMappedCrop(left = left, top = top, width = w, height = h, mapping = mapping)
}

/**
 * F04 — proof that the *final* plan photo has really been painted under this render identity.
 *
 * Written from the draw phase of the under-layer and read by the optical composer, so the C0/C1/C2
 * snapshot can never be taken from a placeholder `RemoteImage` frame that happened to be on screen
 * while the plan source was still decoding. It binds the record, the plan hash, the exact bitmap
 * instance and the geometry version — a fixed frame count or delay cannot stand in for it.
 */
internal data class AquaGlassPhotoReceipt(
    val recordId: String,
    val planHash: String?,
    val bitmap: Bitmap?,
    val geometryVersion: String,
) {
    fun matches(recordId: String, planHash: String?, bitmap: Bitmap?, geometryVersion: String): Boolean =
        this.recordId == recordId &&
            this.planHash == planHash &&
            this.bitmap === bitmap &&
            this.geometryVersion == geometryVersion &&
            bitmap != null
}

/**
 * F05a — real pixel blur for the uncovered band behind a contained photo.
 *
 * `BlurMaskFilter` only blurs the *alpha mask* of a draw, so the band was never a blurred photo: it
 * was a hard-edged copy under a flat wash. This cache produces a genuinely blurred RGB bitmap by
 * area-averaging the same photo down to a tenth of the band size (bilinear minification is a real
 * low-pass filter) and handing the result back for a filtered upscale.
 *
 * Entries are keyed by the photo instance, the crop window and the target size, so a scroll or a
 * recomposition reuses the blurred bitmap instead of regenerating it every frame. The cache holds at
 * most [MAX_ENTRIES]; eviction only drops the reference (nothing is recycled — a Compose frame or a
 * Canvas may still be sampling it).
 */
internal object AquaGlassBandBlurCache {
    const val MAX_ENTRIES = 4
    const val DOWNSCALE = 10

    private data class Key(
        val identity: Int,
        val left: Int,
        val top: Int,
        val right: Int,
        val bottom: Int,
        val outW: Int,
        val outH: Int,
        val generation: Long,
    )

    private val lru = AquaGlassLruCache<Key, Bitmap>(maxEntries = MAX_ENTRIES)

    /**
     * @param src the plan crop inside [source], in source-bitmap pixels
     * @param outW/outH the band size in device pixels
     */
    fun obtain(source: Bitmap, src: Rect, outW: Int, outH: Int): Bitmap? {
        if (source.isRecycled) return null
        if (src.width() <= 0 || src.height() <= 0 || outW <= 0 || outH <= 0) return null
        val key = Key(
            identity = System.identityHashCode(source),
            left = src.left, top = src.top, right = src.right, bottom = src.bottom,
            outW = outW, outH = outH,
            generation = AquaGlassResourceGeneration.current(),
        )
        lru.get(key)?.let { if (!it.isRecycled) return it }
        val w = max(1, outW / DOWNSCALE)
        val h = max(1, outH / DOWNSCALE)
        return runCatching {
            val small = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888)
            val downsample = Paint(Paint.FILTER_BITMAP_FLAG or Paint.ANTI_ALIAS_FLAG).apply { isDither = true }
            Canvas(small).drawBitmap(source, src, Rect(0, 0, w, h), downsample)
            // second pass at half size removes the box pattern of a single bilinear step
            val halfW = max(1, w / 2)
            val halfH = max(1, h / 2)
            val half = Bitmap.createBitmap(halfW, halfH, Bitmap.Config.ARGB_8888)
            Canvas(half).drawBitmap(small, null, Rect(0, 0, halfW, halfH), downsample)
            val out = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888)
            Canvas(out).drawBitmap(half, null, Rect(0, 0, w, h), downsample)
            lru.put(key, out)
            out
        }.getOrNull()
    }

    @Synchronized
    fun clear() = lru.clear()

    @Synchronized
    fun stats(): AquaGlassCacheStats = lru.stats()
}
