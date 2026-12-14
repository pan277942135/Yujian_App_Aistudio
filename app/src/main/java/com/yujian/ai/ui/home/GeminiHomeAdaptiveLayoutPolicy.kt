package com.yujian.ai.ui.home

import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp

enum class GeminiHomeLayoutVariant {
    V3_BASELINE,
    /** Legacy adaptive policy retained only for reproducible regression comparisons. */
    ADAPTIVE_V1,
    /** Content-first adaptive policy; this is the production default. */
    ADAPTIVE_V2,
}

internal enum class GeminiHomeScreenBand {
    COMPACT,
    MEDIUM,
    EXPANDED,
}

internal data class GeminiHomeLayoutSpec(
    val band: GeminiHomeScreenBand,
    val cardWidthFraction: Float,
    val maxCardWidth: Dp,
    val maxCardHeight: Dp,
    val minReadableCardHeight: Dp,
    val brandToStatsGap: Dp?,
    val statsToTitleGap: Dp?,
    val titleToCardGap: Dp,
    val cardToFooterGap: Dp?,
    val topAlignMiddleGroup: Boolean,
    val contentFirstSizing: Boolean = false,
    val contentTopPadding: Dp = 8.dp,
    val footerTopPadding: Dp = 4.dp,
    val footerBottomPaddingSmallInset: Dp = 8.dp,
    val footerBottomPaddingLargeInset: Dp = 6.dp,
    val ctaCameraGap: Dp = 11.dp,
)

private const val GEMINI_CARD_ASPECT_RATIO = 247f / 293f
private const val V3_CARD_WIDTH_FRACTION = 0.686f
private const val ADAPTIVE_V1_CARD_WIDTH_FRACTION = 0.76f
private const val ADAPTIVE_V2_CARD_WIDTH_FRACTION = 0.70f
private val V3_CARD_MAX_WIDTH = 337.2.dp
private val ADAPTIVE_V1_CARD_MAX_WIDTH = 360.dp
private val ADAPTIVE_V2_CARD_MAX_WIDTH = 337.2.dp
private val V3_CARD_MAX_HEIGHT = 400.dp
private val ADAPTIVE_V1_CARD_MAX_HEIGHT = (360f / GEMINI_CARD_ASPECT_RATIO).dp
private val ADAPTIVE_V2_CARD_MAX_HEIGHT = 400.dp
private val V3_MIN_READABLE_CARD_HEIGHT = 220.dp
private val ADAPTIVE_V1_MIN_READABLE_CARD_HEIGHT = (200f / GEMINI_CARD_ASPECT_RATIO).dp

/**
 * Resolves bounded NH01 spacing from the actual safe window and system font scale.
 * The V3 option exists only to make same-device, same-data comparison captures reproducible.
 */
internal fun resolveGeminiHomeLayoutSpec(
    safeWidthDp: Float,
    safeHeightDp: Float,
    fontScale: Float,
    variant: GeminiHomeLayoutVariant = GeminiHomeLayoutVariant.ADAPTIVE_V2,
    exactM01Exception: Boolean = false,
): GeminiHomeLayoutSpec {
    val band = when {
        safeWidthDp < 360f || safeHeightDp < 700f -> GeminiHomeScreenBand.COMPACT
        safeWidthDp < 400f -> GeminiHomeScreenBand.MEDIUM
        else -> GeminiHomeScreenBand.EXPANDED
    }
    if (variant == GeminiHomeLayoutVariant.V3_BASELINE) {
        return GeminiHomeLayoutSpec(
            band = band,
            cardWidthFraction = V3_CARD_WIDTH_FRACTION,
            maxCardWidth = V3_CARD_MAX_WIDTH,
            maxCardHeight = V3_CARD_MAX_HEIGHT,
            minReadableCardHeight = V3_MIN_READABLE_CARD_HEIGHT,
            brandToStatsGap = null,
            statsToTitleGap = null,
            titleToCardGap = 13.dp,
            cardToFooterGap = null,
            topAlignMiddleGroup = false,
        )
    }

    if (variant == GeminiHomeLayoutVariant.ADAPTIVE_V1) {
        val compact = band == GeminiHomeScreenBand.COMPACT
        val expanded = band == GeminiHomeScreenBand.EXPANDED
        val highFontScale = fontScale >= 1.5f
        val largeFontScale = fontScale >= 1.3f

        val brandToStats = when {
            compact && highFontScale -> 12.dp
            compact && largeFontScale -> 14.dp
            compact -> 16.dp
            expanded && highFontScale -> 18.dp
            expanded && largeFontScale -> 20.dp
            expanded -> 24.dp
            highFontScale -> 16.dp
            largeFontScale -> 18.dp
            else -> 20.dp
        }
        val statsToTitle = when {
            compact && highFontScale -> 16.dp
            compact && largeFontScale -> 18.dp
            compact -> 20.dp
            expanded && highFontScale -> 20.dp
            expanded && largeFontScale -> 22.dp
            expanded -> 26.dp
            highFontScale -> 20.dp
            largeFontScale -> 22.dp
            else -> 24.dp
        }
        val titleToCard = when {
            compact && highFontScale -> 10.dp
            compact && largeFontScale -> 11.dp
            compact -> 12.dp
            expanded && highFontScale -> 14.dp
            expanded && largeFontScale -> 16.dp
            expanded -> 18.dp
            highFontScale -> 12.dp
            largeFontScale -> 14.dp
            else -> 16.dp
        }
        val cardToFooter = when {
            compact && highFontScale -> 12.dp
            compact && largeFontScale -> 14.dp
            compact -> 16.dp
            expanded && highFontScale -> 16.dp
            expanded && largeFontScale -> 20.dp
            expanded -> 24.dp
            highFontScale -> 16.dp
            largeFontScale -> 18.dp
            else -> 20.dp
        }

        return GeminiHomeLayoutSpec(
            band = band,
            cardWidthFraction = ADAPTIVE_V1_CARD_WIDTH_FRACTION,
            maxCardWidth = ADAPTIVE_V1_CARD_MAX_WIDTH,
            maxCardHeight = ADAPTIVE_V1_CARD_MAX_HEIGHT,
            minReadableCardHeight = ADAPTIVE_V1_MIN_READABLE_CARD_HEIGHT,
            brandToStatsGap = brandToStats,
            statsToTitleGap = statsToTitle,
            titleToCardGap = titleToCard,
            cardToFooterGap = cardToFooter,
            topAlignMiddleGroup = true,
        )
    }

    // Adaptive V2 removes discontinuous width/font-scale lookup tables. It responds
    // continuously to font pressure and short available height while preserving the
    // V3-like card width target. The card's final height is resolved separately from
    // the measured space left by the real Compose Top and Footer sections.
    val fontPressure = ((fontScale - 1f) / 0.5f).coerceIn(0f, 1f)
    val shortHeightPressure = ((620f - safeHeightDp) / 220f).coerceIn(0f, 1f)
    val brandToStats = if (exactM01Exception && fontScale == 1f) 9f else maxOf(
        9f,
        safeHeightDp.times(0.035f).coerceIn(14f, 28f) - fontPressure * 3f - shortHeightPressure * 2f,
    )
    val baseStatsToTitle = geminiHomePiecewiseLinear(
        safeHeightDp,
        listOf(500f to 14f, 700f to 16f, 840f to 18f),
    )
    val statsToTitle = if (exactM01Exception && fontScale == 1f) 12f else maxOf(12f, baseStatsToTitle - fontPressure * 2f)
    val baseTitleToCard = geminiHomePiecewiseLinear(
        safeHeightDp,
        listOf(432f to 8f, 592f to 12f, 796f to 18f, 884f to 20f),
    )
    val titleToCard = if (exactM01Exception && fontScale == 1f) 8f else maxOf(8f, baseTitleToCard - fontPressure * 4f)
    val cardToFooter = if (exactM01Exception && fontScale == 1f) 3f else maxOf(
        3f,
        safeHeightDp.times(0.018f).coerceIn(8f, 14f) - fontPressure * 3f - shortHeightPressure * 2f,
    )
    val compactTransition = listOf(430f to 0f, 460f to 8f)
    val contentTopPadding = if (exactM01Exception && fontScale == 1f) 0f else
        geminiHomePiecewiseLinear(safeHeightDp, compactTransition)
    val footerTopPadding = if (exactM01Exception && fontScale == 1f) 0f else
        geminiHomePiecewiseLinear(safeHeightDp, listOf(430f to 2f, 460f to 4f))
    val footerBottomSmall = if (exactM01Exception && fontScale == 1f) 0f else
        geminiHomePiecewiseLinear(safeHeightDp, listOf(430f to 2f, 460f to 8f))
    val footerBottomLarge = if (exactM01Exception && fontScale == 1f) 0f else
        geminiHomePiecewiseLinear(safeHeightDp, listOf(430f to 2f, 460f to 6f))
    val ctaCameraGap = if (exactM01Exception && fontScale == 1f) 6f else
        geminiHomePiecewiseLinear(safeHeightDp, listOf(430f to 6f, 460f to 11f))

    return GeminiHomeLayoutSpec(
        band = band,
        cardWidthFraction = ADAPTIVE_V2_CARD_WIDTH_FRACTION,
        maxCardWidth = ADAPTIVE_V2_CARD_MAX_WIDTH,
        maxCardHeight = ADAPTIVE_V2_CARD_MAX_HEIGHT,
        minReadableCardHeight = adaptiveV2MinimumCardHeightDp(
            safeWidthDp = safeWidthDp,
            safeHeightDp = safeHeightDp,
            fontScale = fontScale,
            exactM01Exception = exactM01Exception && fontScale == 1f,
        ).dp,
        brandToStatsGap = brandToStats.dp,
        statsToTitleGap = statsToTitle.dp,
        titleToCardGap = titleToCard.dp,
        cardToFooterGap = cardToFooter.dp,
        topAlignMiddleGroup = true,
        contentFirstSizing = true,
        contentTopPadding = contentTopPadding.dp,
        footerTopPadding = footerTopPadding.dp,
        footerBottomPaddingSmallInset = footerBottomSmall.dp,
        footerBottomPaddingLargeInset = footerBottomLarge.dp,
        ctaCameraGap = ctaCameraGap.dp,
    )
}

/** Piecewise-linear curve with endpoint clamping, matching the frozen V2 responsive contract. */
internal fun geminiHomePiecewiseLinear(value: Float, points: List<Pair<Float, Float>>): Float {
    require(points.isNotEmpty())
    require(points.zipWithNext().all { (left, right) -> left.first < right.first })
    if (value <= points.first().first) return points.first().second
    if (value >= points.last().first) return points.last().second
    val (left, right) = points.zipWithNext().first { (a, b) -> value <= b.first }
    val progress = (value - left.first) / (right.first - left.first)
    return left.second + (right.second - left.second) * progress
}

/** Equal S/2 additions for the two inter-band gaps; content height is already measured by Compose. */
internal fun geminiHomeEqualSurplusGapAddition(
    middleHeightDp: Float,
    contentHeightDp: Float,
    baseGapBeforeDp: Float,
    baseGapAfterDp: Float,
): Float {
    require(middleHeightDp >= 0f && contentHeightDp >= 0f)
    require(baseGapBeforeDp >= 0f && baseGapAfterDp >= 0f)
    val surplus = (middleHeightDp - contentHeightDp - baseGapBeforeDp - baseGapAfterDp).coerceAtLeast(0f)
    return surplus / 2f
}

private fun adaptiveV2MinimumCardHeightDp(
    safeWidthDp: Float,
    safeHeightDp: Float,
    fontScale: Float,
    exactM01Exception: Boolean,
): Float {
    val viewportScale = geminiHomeResponsiveFontScale(safeWidthDp, safeHeightDp)
    val targetCardWidthDp = minOf(safeWidthDp * ADAPTIVE_V2_CARD_WIDTH_FRACTION, ADAPTIVE_V2_CARD_MAX_WIDTH.value)
    val wrapAuxiliary = fontScale >= 1.3f || targetCardWidthDp < 240f
    val auxiliaryLines = if (wrapAuxiliary) 2f else 1f
    // Long metadata may use two lines even when card width/font scale do not
    // independently activate auxiliary wrapping. Budget the declared maximum.
    val metadataLineCount = 2f
    val speciesLines = if (wrapAuxiliary) 2f else 1f
    val speciesLine = safeHeightDp.times(0.036f).coerceIn(20f, 26f) *
        viewportScale * 1.2f * fontScale * speciesLines
    val measurementLines = safeHeightDp.times(0.023f).coerceIn(13f, 16f) *
        viewportScale * 1.2f * fontScale * auxiliaryLines
    val metadataLines = safeHeightDp.times(0.019f).coerceIn(11f, 13f) *
        viewportScale * 1.3f * fontScale * metadataLineCount
    val textGaps = safeHeightDp.times(0.006f).coerceIn(2f, 5f) * 2f
    // The 124dp floor belongs only to the exact M01 320x480dp / 1.0x exception.
    // Its final card still has to pass width, ratio, readability, and no-scroll checks.
    val minimumFloor = if (exactM01Exception) 124f else 148f
    return maxOf(minimumFloor, speciesLine + measurementLines + metadataLines + textGaps + 20f + 16f)
        .coerceAtMost(220f)
}

internal fun geminiHomeResolvedCardHeight(
    desiredCardHeightDp: Float,
    availableCardHeightDp: Float,
    minReadableCardHeightDp: Float,
): Float {
    require(desiredCardHeightDp > 0f)
    require(availableCardHeightDp >= 0f)
    require(minReadableCardHeightDp > 0f)
    return minOf(desiredCardHeightDp, maxOf(minReadableCardHeightDp, availableCardHeightDp))
}

internal fun geminiHomeCardWidth(trackWidthDp: Float, spec: GeminiHomeLayoutSpec): Float =
    minOf(trackWidthDp * spec.cardWidthFraction, spec.maxCardWidth.value)

/** Legacy side-card sizing retained unchanged for the V3 Baseline comparison arm. */
internal fun geminiHomeNeighborWidth(trackWidthDp: Float, cardWidthDp: Float, pageSpacingDp: Float): Float {
    val targetPeekWidth = (trackWidthDp * 0.05f).coerceIn(12f, 28f)
    val minimumWidthForPeek = 2f * targetPeekWidth + 2f * pageSpacingDp +
        2f * cardWidthDp - trackWidthDp
    val widthNeededForPeek = maxOf(targetPeekWidth, minimumWidthForPeek)
    return minOf(cardWidthDp * 0.82f, widthNeededForPeek)
}

/**
 * Adaptive V2 also accounts for a height-shrunk Hero: when the ordinary peek formula
 * becomes non-positive, use the largest safe width that can still touch the track edge.
 * If the 82% cap makes that impossible, the smaller neighbor remains visible inside the track.
 */
internal fun geminiHomeNeighborWidthAdaptiveV2(
    trackWidthDp: Float,
    cardWidthDp: Float,
    pageSpacingDp: Float,
): Float {
    val targetPeekWidth = (trackWidthDp * 0.05f).coerceIn(12f, 28f)
    val widthForTargetEdgePeek = 2f * targetPeekWidth + 2f * pageSpacingDp +
        2f * cardWidthDp - trackWidthDp
    val minimumWidthToTouchEdge = (trackWidthDp - 2f * cardWidthDp - 2f * pageSpacingDp).coerceAtLeast(0f)
    // Add a small sub-pixel safety margin: native bounds are rounded at device density.
    val widthNeededForPeek = maxOf(targetPeekWidth, widthForTargetEdgePeek, minimumWidthToTouchEdge)
    return minOf(cardWidthDp * 0.82f, widthNeededForPeek + 2f)
}

/** Narrow Adaptive V2 cards wrap auxiliary text before allowing ellipsis to hide it. */
internal fun geminiHomeShouldWrapAuxiliaryText(
    cardWidthDp: Float,
    fontScale: Float,
    variant: GeminiHomeLayoutVariant,
): Boolean = fontScale >= 1.3f || (variant == GeminiHomeLayoutVariant.ADAPTIVE_V2 && cardWidthDp < 240f)

/** Metadata gets a third line in Adaptive V2 when wrapping is needed for long locations. */
internal fun geminiHomeMetadataMaxLines(
    metadataLength: Int,
    cardWidthDp: Float,
    fontScale: Float,
    variant: GeminiHomeLayoutVariant,
): Int {
    val wraps = geminiHomeShouldWrapAuxiliaryText(cardWidthDp, fontScale, variant)
    val longAdaptiveMetadata = variant == GeminiHomeLayoutVariant.ADAPTIVE_V2 && metadataLength > 22
    return if (wraps || longAdaptiveMetadata) 2 else 1
}

/** Long species names wrap in the candidate when the available footer width is constrained. */
internal fun geminiHomeShouldWrapSpeciesTitle(
    cardWidthDp: Float,
    fontScale: Float,
    variant: GeminiHomeLayoutVariant,
): Boolean = variant == GeminiHomeLayoutVariant.ADAPTIVE_V2 && (cardWidthDp < 240f || fontScale >= 1.3f)

/** Gentle viewport scaling lets typography grow on larger/taller screens without shrinking on compact ones. */
internal fun geminiHomeResponsiveFontScale(safeWidthDp: Float, safeHeightDp: Float): Float {
    require(safeWidthDp > 0f)
    require(safeHeightDp > 0f)
    val contentWidthDp = minOf(safeWidthDp, 560f)
    return minOf(contentWidthDp / 360f, safeHeightDp / 568f).coerceIn(1f, 1.2f)
}

/**
 * KF00 V2.1 B: measured optical ratio of the frozen Home orb artwork.
 *
 * `ai_orb_camera_activated_v1.webp` is a 384x384 canvas whose opaque shell spans
 * 322x318 px (alpha > 8). The transparent canvas margin therefore hides ~16% of the
 * declared box, so the artwork box must be sized from the *optical* diameter rather
 * than from the canvas. Measured with scripts/android_runtime/measure_orb_optical_bounds.py.
 */
internal const val GeminiHomeOrbCanvasPx = 384f
internal const val GeminiHomeOrbOpticalPx = 322f

/** opticalDiameter / canvasDiameter for the frozen Home orb artwork. */
internal const val GeminiHomeOrbOpticalRatio = GeminiHomeOrbOpticalPx / GeminiHomeOrbCanvasPx

/** Optical (visible sphere) diameter targets for KF00 V2.1 B, in dp. */
internal const val GeminiHomeOrbTargetOpticalDp = 98f
internal const val GeminiHomeOrbMinOpticalDp = 88f
internal const val GeminiHomeOrbMinTouchDp = 48f

/**
 * Resolves the visible sphere diameter (dp) for the Home capture orb.
 *
 * The 98dp target belongs to the 360x800dp reference viewport; short viewports compress
 * it proportionally and large viewports are capped, so the sphere never grows unbounded.
 * Returns the *optical* diameter — convert to an artwork box with [geminiHomeOrbArtworkSize].
 */
internal fun geminiHomeOrbOpticalSize(safeWidthDp: Float, safeHeightDp: Float): Float {
    require(safeWidthDp > 0f)
    require(safeHeightDp > 0f)
    val contentWidthDp = minOf(safeWidthDp, 560f)
    val widthBound = contentWidthDp * (GeminiHomeOrbTargetOpticalDp / 360f)
    val heightBound = safeHeightDp * 0.125f
    return minOf(widthBound, heightBound, GeminiHomeOrbTargetOpticalDp).coerceAtLeast(56f)
}

/** Artwork box (dp) that renders the requested optical diameter for the frozen WebP. */
internal fun geminiHomeOrbArtworkSize(opticalDp: Float): Float {
    require(opticalDp > 0f)
    return opticalDp / GeminiHomeOrbOpticalRatio
}

/**
 * Keeps the camera artwork proportional to the usable Home canvas on larger devices,
 * while constraining it by both horizontal and vertical space.
 *
 * KF00 V2.1 B: the returned value is the artwork box derived from the optical contract,
 * not the previously unmeasured 85dp canvas reference that rendered a ~70dp sphere.
 */
internal fun geminiHomeCameraVisualSize(safeWidthDp: Float, safeHeightDp: Float): Float =
    geminiHomeOrbArtworkSize(geminiHomeOrbOpticalSize(safeWidthDp, safeHeightDp))

internal fun geminiHomeHeroFooterPaddingVertical(cardHeightDp: Float): Float {
    require(cardHeightDp > 0f)
    return (cardHeightDp * 0.042f).coerceIn(10f, 14f)
}

internal fun geminiHomeHeroFooterPaddingHorizontal(cardWidthDp: Float): Float {
    require(cardWidthDp > 0f)
    return (cardWidthDp * 0.074f).coerceIn(12f, 20f)
}

/** KF00 V2.1 avatar uses the frozen 42dp standard visual and contracts on narrow screens. */
internal fun geminiHomeAvatarVisualSize(safeWidthDp: Float): Float {
    require(safeWidthDp > 0f)
    return (safeWidthDp * (42f / 360f)).coerceIn(38f, 42f)
}
