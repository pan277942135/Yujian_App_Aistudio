package com.yujian.ai.ui.components

/**
 * F02 (R3) — single EXIF orientation coordinate rule shared by the bounds probe, the sampled
 * decoder and the planner coordinate hand-off.
 *
 * The rule is pure Kotlin (no [android.graphics.Matrix], no Bitmap), so the 90/180/270 and
 * transpose cases are executable in a plain JVM unit test. [applyExifOrientation] performs the
 * actual pixel transform; everything that needs to know *whether axes swap* or the *oriented
 * intrinsic size* must go through this object instead of re-declaring the `when` table.
 *
 * Orientation constants are the `androidx.exifinterface.media.ExifInterface` TAG_ORIENTATION
 * values (1..8); they are repeated as literals here so the pure rule has no Android dependency.
 */
internal object ExifOrientationMath {
    const val NORMAL = 1
    const val FLIP_HORIZONTAL = 2
    const val ROTATE_180 = 3
    const val FLIP_VERTICAL = 4
    const val TRANSPOSE = 5
    const val ROTATE_90 = 6
    const val TRANSVERSE = 7
    const val ROTATE_270 = 8

    /** Orientations whose displayed width/height are the source height/width. */
    fun swapsAxes(orientation: Int): Boolean = when (orientation) {
        TRANSPOSE, ROTATE_90, TRANSVERSE, ROTATE_270 -> true
        else -> false
    }

    /**
     * Clockwise rotation applied to the decoded pixels. Mirror-only orientations return 0 because
     * they are a flip, not a rotation; the Matrix in [applyExifOrientation] handles the flip.
     */
    fun rotationDegrees(orientation: Int): Int = when (orientation) {
        ROTATE_180 -> 180
        TRANSPOSE, ROTATE_90 -> 90
        TRANSVERSE, ROTATE_270 -> 270
        else -> 0
    }

    /** Displayed (EXIF-corrected) width for raw decoded dimensions. */
    fun orientedWidth(rawWidthPx: Int, rawHeightPx: Int, orientation: Int): Int =
        if (swapsAxes(orientation)) rawHeightPx else rawWidthPx

    /** Displayed (EXIF-corrected) height for raw decoded dimensions. */
    fun orientedHeight(rawWidthPx: Int, rawHeightPx: Int, orientation: Int): Int =
        if (swapsAxes(orientation)) rawWidthPx else rawHeightPx

    /**
     * Sampling target in *raw encoded* pixel space. For a 90/270 orientation the requested display
     * width maps to the encoded height and vice versa, so `inSampleSize` is chosen against the
     * correct axis.
     */
    fun rawSampleTargets(
        targetDisplayWidthPx: Int,
        targetDisplayHeightPx: Int,
        orientation: Int,
    ): Pair<Int, Int> {
        val w = targetDisplayWidthPx.coerceAtLeast(1)
        val h = targetDisplayHeightPx.coerceAtLeast(1)
        return if (swapsAxes(orientation)) h to w else w to h
    }
}
