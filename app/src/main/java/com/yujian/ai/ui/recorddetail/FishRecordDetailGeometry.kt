package com.yujian.ai.ui.recorddetail

import com.yujian.ai.ui.adaptive.AdaptiveLayoutProfile
import kotlin.math.roundToInt

/**
 * Frozen source measurements from fish_record_detail_v2.png (941 × 1672).
 * These are source pixels. Runtime layout resolves them proportionally into dp.
 */
object FishRecordDetailFrozenGeometry {
    const val canvasWidthPx = 941
    const val canvasHeightPx = 1672
    const val heroLeftPx = 50
    const val heroTopPx = 159
    const val heroRightPx = 891
    const val heroBottomPx = 699
    const val heroWidthPx = heroRightPx - heroLeftPx
    const val heroHeightPx = heroBottomPx - heroTopPx
    val heroAspectRatio: Float
        get() = heroWidthPx.toFloat() / heroHeightPx.toFloat()
}

/**
 * Responsive mapping measured from the frozen reference. Runtime content remains proportional
 * and grows vertically by scrolling; source pixels are never treated as device dp directly.
 */
data class FishRecordDetailGeometry(
    val horizontalMarginDp: Int,
    val heroWidthDp: Int,
    val heroHeightDp: Int,
    val sectionGapDp: Int = 12,
    val bottomContentPaddingDp: Int = 20,
)

object FishRecordDetailGeometryResolver {
    const val MAX_CONTENT_WIDTH_DP = 560
    const val LANDSCAPE_ASPECT_THRESHOLD = 1.15f
    const val PORTRAIT_ASPECT_THRESHOLD = 0.85f
    const val LANDSCAPE_MIN_DP = 226
    const val LANDSCAPE_MAX_DP = 250
    const val SQUARE_MIN_DP = 260
    const val SQUARE_MAX_DP = 290
    const val PORTRAIT_MIN_DP = 300
    const val PORTRAIT_MAX_DP = 334
    private const val REFERENCE_HERO_WIDTH_DP = 353f
    private val HERO_ASPECT = FishRecordDetailFrozenGeometry.heroAspectRatio

    fun resolve(profile: AdaptiveLayoutProfile): FishRecordDetailGeometry =
        resolve(profile.safeWidthDp.coerceAtMost(MAX_CONTENT_WIDTH_DP.toFloat()).roundToInt())

    fun resolve(safeWidthDp: Int): FishRecordDetailGeometry {
        val width = safeWidthDp.coerceAtMost(MAX_CONTENT_WIDTH_DP).coerceAtLeast(1)
        val margin = when {
            width <= 320 -> 16
            width <= 376 -> 16
            width <= 393 -> 20
            else -> 24
        }
        val heroWidth = (width - 2 * margin).coerceAtLeast(1)
        return FishRecordDetailGeometry(
            horizontalMarginDp = margin,
            heroWidthDp = heroWidth,
            heroHeightDp = (heroWidth / HERO_ASPECT).roundToInt(),
        )
    }

    /**
     * KF00 V2 Detail hero height buckets (`02_CONTRACT.md` §5):
     * - Landscape (aspect > 1.15): 226–250 dp on phone reference width
     * - Square (0.85–1.15): 260–290 dp on phone reference width
     * - Portrait (aspect < 0.85): 300–334 dp on phone reference width
     * Scaled proportionally for tablets (`heroWidthDp > 353`) while keeping natural framing.
     */
    fun resolveHeroHeightDp(heroWidthDp: Int, imageAspectRatio: Float?): Int {
        val aspect = imageAspectRatio?.takeIf { it.isFinite() && it > 0.1f } ?: HERO_ASPECT
        val raw = (heroWidthDp / aspect).roundToInt()
        val widthScale = (heroWidthDp / REFERENCE_HERO_WIDTH_DP).coerceAtLeast(0.85f)
        val (minDp, maxDp) = when {
            aspect > LANDSCAPE_ASPECT_THRESHOLD -> LANDSCAPE_MIN_DP to LANDSCAPE_MAX_DP
            aspect < PORTRAIT_ASPECT_THRESHOLD -> PORTRAIT_MIN_DP to PORTRAIT_MAX_DP
            else -> SQUARE_MIN_DP to SQUARE_MAX_DP
        }
        val scaledMin = (minDp * widthScale).roundToInt()
        val scaledMax = (maxDp * widthScale).roundToInt()
        return raw.coerceIn(scaledMin, scaledMax)
    }
}

// Preserve the last item's resting inset. A tall gallery must still open at its header.
internal fun memoryRevealOffset(top: Int, height: Int, start: Int, end: Int, inset: Int): Int {
    if (top < start) return top - start
    val clipped = top + height - end
    if (clipped <= 0) return 0
    return minOf(top - start, clipped + inset)
}
