package com.yujian.ai.ui.home

import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp

/**
 * KF00 V2.1 R2.3 unified Home geometry.
 *
 * One resolver owns every region of the Normal Home surface. Components must read this
 * spec and never re-derive width, scale or leftover height on their own, which is what
 * produced the conflicting track widths and the 5% neighbor peek on device.
 *
 * All inputs are dp/doc-independent values: callers pass window sizes in dp, the system
 * font scale, insets in dp and the *measured* parent content width in dp.
 */
internal enum class GeminiHomeWidthClass { COMPACT, STANDARD, EXPANDED }

internal enum class GeminiHomeHeightClass { COMPACT, STANDARD, EXPANDED }

internal enum class GeminiHomeFontScaleClass { NORMAL, LARGE, XLARGE }

internal enum class GeminiHomeScrollPolicy { FIXED, SCROLL }

internal enum class GeminiHomeOrientation { PORTRAIT, LANDSCAPE }

internal data class GeminiHomeViewportGeometry(
    val widthDp: Float,
    val heightDp: Float,
    val contentWidthDp: Float,
    val widthClass: GeminiHomeWidthClass,
    val heightClass: GeminiHomeHeightClass,
    val fontScaleClass: GeminiHomeFontScaleClass,
    val fontScale: Float,
    val orientation: GeminiHomeOrientation,
    val density: Float,
)

internal data class GeminiHomeSafeAreaGeometry(
    val topInsetDp: Float,
    val bottomInsetDp: Float,
    val usableHeightDp: Float,
)

internal data class GeminiHomeLogoGeometry(
    val widthDp: Float,
    val heightDp: Float,
    val verticalOffsetDp: Float,
)

internal data class GeminiHomeAvatarGeometry(
    /** Visible circular diameter, i.e. what the user actually perceives. */
    val opticalDp: Float,
    /** Artwork box that renders [opticalDp] for NH07 (which carries baked transparent margin). */
    val canvasDp: Float,
    /** Never below 48dp; always encloses the full optical circle. */
    val touchDp: Float,
    val horizontalInsetDp: Float,
)

internal data class GeminiHomeHeaderGeometry(
    val horizontalPaddingDp: Float,
    val heightDp: Float,
    val logo: GeminiHomeLogoGeometry,
    val avatar: GeminiHomeAvatarGeometry,
    val brandToStatsGapDp: Float,
)

internal data class GeminiHomeStatisticsGeometry(
    val columnWidthDp: Float,
    val valueFontSizeDp: Float,
    val labelFontSizeDp: Float,
    val dividerHeightDp: Float,
)

internal data class GeminiHomeHeroCardGeometry(
    val widthDp: Float,
    val heightDp: Float,
    val cornerRadiusDp: Float,
    val bottomGradientCoverage: Float,
    val borderWidthDp: Float,
    val minReadableHeightDp: Float,
)

internal data class GeminiHomeCarouselGeometry(
    /** Measured parent content width; the single geometry input for the pager. */
    val trackWidthDp: Float,
    val mainCardWidthDp: Float,
    val pageSpacingDp: Float,
    val neighborCardWidthDp: Float,
    /** Visibly exposed slice of a neighbor card once clipped by the track. */
    val neighborVisibleDp: Float,
    /** neighborVisibleDp / neighborCardWidthDp, contract 0.10..0.14. */
    val neighborVisibleRatio: Float,
    val contentInsetDp: Float,
)

internal data class GeminiHomeOrbGeometry(
    val opticalDp: Float,
    val artworkDp: Float,
    val touchDp: Float,
    val ctaGapDp: Float,
)

internal data class GeminiHomeBottomSafeGeometry(
    val bottomInsetDp: Float,
    val trailingPaddingDp: Float,
)

internal data class GeminiHomeVerticalGeometry(
    val headerToStatsGapDp: Float,
    val statsToTitleGapDp: Float,
    val titleToCardGapDp: Float,
    val cardToCtaGapDp: Float,
    val ctaToOrbGapDp: Float,
    val surplusDp: Float,
)

internal data class GeminiHomeGeometrySpec(
    val viewport: GeminiHomeViewportGeometry,
    val safeArea: GeminiHomeSafeAreaGeometry,
    val header: GeminiHomeHeaderGeometry,
    val statistics: GeminiHomeStatisticsGeometry,
    val heroCard: GeminiHomeHeroCardGeometry,
    val carousel: GeminiHomeCarouselGeometry,
    val orb: GeminiHomeOrbGeometry,
    val bottomSafe: GeminiHomeBottomSafeGeometry,
    val vertical: GeminiHomeVerticalGeometry,
    val scrollPolicy: GeminiHomeScrollPolicy,
    val layoutSpec: GeminiHomeLayoutSpec,
)

/** Measured optical ratio of the frozen NH07 192px asset: 148x147 opaque inside 192x192. */
internal const val GeminiHomeAvatarCanvasPx = 192f
internal const val GeminiHomeAvatarOpticalPx = 148f

internal const val GeminiHomeAvatarOpticalRatio = GeminiHomeAvatarOpticalPx / GeminiHomeAvatarCanvasPx

/** Frozen HeroCard aspect ratio (247:293), mirrored from the page母版. */
internal const val GeminiHomeCardAspect = 247f / 293f

/** R2.3 B-01: visible avatar diameter targets (dp) for the 360dp reference viewport. */
internal const val GeminiHomeAvatarOpticalTargetDp = 40f
internal const val GeminiHomeAvatarOpticalMinDp = 36f
internal const val GeminiHomeAvatarOpticalMaxDp = 44f

/** R2.3 B-04: neighbor peek contract, measured as visible slice over neighbor card width. */
internal const val GeminiHomeNeighborVisibleRatioTarget = 0.12f
internal const val GeminiHomeNeighborVisibleRatioMin = 0.10f
internal const val GeminiHomeNeighborVisibleRatioMax = 0.14f

/** R2.3 B-05: surplus space is distributed by weight, never evenly. */
private const val GAP_WEIGHT_HEADER_STATS = 0.20f
private const val GAP_WEIGHT_STATS_TITLE = 0.16f
private const val GAP_WEIGHT_TITLE_CARD = 0.14f
private const val GAP_WEIGHT_CARD_CTA = 0.28f
private const val GAP_WEIGHT_CTA_ORB = 0.22f

internal fun geminiHomeWidthClass(widthDp: Float): GeminiHomeWidthClass = when {
    widthDp < 360f -> GeminiHomeWidthClass.COMPACT
    widthDp < 600f -> GeminiHomeWidthClass.STANDARD
    else -> GeminiHomeWidthClass.EXPANDED
}

internal fun geminiHomeHeightClass(heightDp: Float): GeminiHomeHeightClass = when {
    heightDp < 640f -> GeminiHomeHeightClass.COMPACT
    heightDp < 900f -> GeminiHomeHeightClass.STANDARD
    else -> GeminiHomeHeightClass.EXPANDED
}

internal fun geminiHomeFontScaleClass(fontScale: Float): GeminiHomeFontScaleClass = when {
    fontScale < 1.15f -> GeminiHomeFontScaleClass.NORMAL
    fontScale < 1.3f -> GeminiHomeFontScaleClass.LARGE
    else -> GeminiHomeFontScaleClass.XLARGE
}

/**
 * Visible avatar diameter. Grows with height (not only width) so that a 360x915dp screen
 * does not inherit the compaction intended for 360x568dp, and is capped by Header space.
 */
internal fun geminiHomeAvatarOpticalDp(safeWidthDp: Float, safeHeightDp: Float): Float {
    require(safeWidthDp > 0f)
    require(safeHeightDp > 0f)
    val heightRamp = GeminiHomeAvatarOpticalTargetDp * (safeHeightDp / 800f)
    return heightRamp.coerceIn(GeminiHomeAvatarOpticalMinDp, GeminiHomeAvatarOpticalMaxDp)
}

/** Artwork box for a requested visible diameter; never below the frozen 42dp reference box. */
internal fun geminiHomeAvatarCanvasDp(opticalDp: Float): Float {
    require(opticalDp > 0f)
    return (opticalDp / GeminiHomeAvatarOpticalRatio).coerceAtLeast(42f)
}

internal fun geminiHomeAvatarTouchDp(canvasDp: Float): Float =
    maxOf(GeminiHomeOrbMinTouchDp, canvasDp + 6f)

/**
 * Neighbor card width that yields a visible peek inside [GeminiHomeNeighborVisibleRatioMin]..[Max]
 * once the track clips it. Derived from measured widths only.
 */
internal fun geminiHomeNeighborCardWidthForVisibleRatio(
    trackWidthDp: Float,
    mainCardWidthDp: Float,
    pageSpacingDp: Float,
): Float {
    require(trackWidthDp > 0f)
    require(mainCardWidthDp > 0f)
    val exposed = ((trackWidthDp - mainCardWidthDp) / 2f - pageSpacingDp).coerceAtLeast(0f)
    if (exposed <= 0f) return mainCardWidthDp * 0.82f
    val measured = exposed / GeminiHomeNeighborVisibleRatioTarget
    return measured.coerceIn(mainCardWidthDp * 0.42f, mainCardWidthDp * 0.82f)
}

/** Splits surplus into weighted gaps so the CTA never drifts away from the orb. */
internal fun geminiHomeWeightedGaps(surplusDp: Float): FloatArray {
    val surplus = surplusDp.coerceAtLeast(0f)
    return floatArrayOf(
        surplus * GAP_WEIGHT_HEADER_STATS,
        surplus * GAP_WEIGHT_STATS_TITLE,
        surplus * GAP_WEIGHT_TITLE_CARD,
        surplus * GAP_WEIGHT_CARD_CTA,
        surplus * GAP_WEIGHT_CTA_ORB,
    )
}

/**
 * Single geometry entry point for the Normal Home surface.
 *
 * @param parentContentWidthDp the *measured* width of the content container, not the window.
 */
internal fun resolveGeminiHomeGeometry(
    safeWidthDp: Float,
    safeHeightDp: Float,
    fontScale: Float,
    density: Float,
    topInsetDp: Float,
    bottomInsetDp: Float,
    parentContentWidthDp: Float,
    layoutVariant: GeminiHomeLayoutVariant = GeminiHomeLayoutVariant.ADAPTIVE_V2,
): GeminiHomeGeometrySpec {
    require(safeWidthDp > 0f && safeHeightDp > 0f)
    require(fontScale > 0f && density > 0f)
    require(parentContentWidthDp > 0f)

    val contentWidth = minOf(safeWidthDp, parentContentWidthDp, 560f)
    val usableHeight = (safeHeightDp - topInsetDp - bottomInsetDp).coerceAtLeast(1f)
    val widthClass = geminiHomeWidthClass(safeWidthDp)
    val heightClass = geminiHomeHeightClass(usableHeight)
    val layoutSpec = resolveGeminiHomeLayoutSpec(
        safeWidthDp = safeWidthDp,
        safeHeightDp = safeHeightDp,
        fontScale = fontScale,
        variant = layoutVariant,
    )

    val avatarOptical = geminiHomeAvatarOpticalDp(safeWidthDp, usableHeight)
    val avatarCanvas = geminiHomeAvatarCanvasDp(avatarOptical)
    val avatarTouch = geminiHomeAvatarTouchDp(avatarCanvas)
    val headerHorizontal = (safeWidthDp * (32f / 360f)).coerceIn(24f, 40f)
    val logoWidth = (safeWidthDp * (76f / 360f)).coerceIn(66f, 76f)
    val logoHeight = 27f
    val headerHeight = maxOf(avatarTouch, logoHeight) + 2f

    val trackWidth = contentWidth
    val pageSpacing = (trackWidth * 0.025f).coerceIn(8f, 12f)
    // Solve the main card width from the peek contract instead of picking a fraction:
    // track = main + 2*spacing + 2*visible, visible = 0.12 * neighbor, neighbor = 0.86 * main.
    val peekFactor = GeminiHomeNeighborVisibleRatioTarget * 0.86f
    val mainCardWidth = minOf(
        (trackWidth - 2f * pageSpacing) / (1f + 2f * peekFactor),
        layoutSpec.maxCardWidth.value,
        trackWidth * 0.82f,
    )
    // When the card width is capped, the leftover gutter would inflate the peek. Keep the
    // pager track only as wide as the peek contract allows and letterbox the remainder.
    val peekTrackWidth = minOf(
        trackWidth,
        mainCardWidth * (1f + 2f * peekFactor) + 2f * pageSpacing,
    )
    val neighborWidth = geminiHomeNeighborCardWidthForVisibleRatio(
        trackWidthDp = trackWidth,
        mainCardWidthDp = mainCardWidth,
        pageSpacingDp = pageSpacing,
    )
    val exposed = ((peekTrackWidth - mainCardWidth) / 2f - pageSpacing).coerceAtLeast(0f)
    val visible = minOf(exposed, neighborWidth)
    val visibleRatio = if (neighborWidth > 0f) visible / neighborWidth else 0f

    val cardHeight = (mainCardWidth / GeminiHomeCardAspect)
        .coerceAtMost(layoutSpec.maxCardHeight.value)

    val orbOptical = geminiHomeOrbOpticalSize(safeWidthDp, safeHeightDp)
    val orbArtwork = geminiHomeOrbArtworkSize(orbOptical)
    val orbTouch = maxOf(GeminiHomeOrbMinTouchDp, orbArtwork + 6f)

    val statsValueFont = (usableHeight * 0.035f).coerceIn(20f, 28f)
    val statsLabelFont = (usableHeight * 0.0175f).coerceIn(12f, 14f)
    val statsColumn = (contentWidth - 2f) / 3f

    val requiredHeight = headerHeight + cardHeight + orbArtwork + avatarTouch * 0.4f +
        120f
    val scrollPolicy = if (requiredHeight > usableHeight) {
        GeminiHomeScrollPolicy.SCROLL
    } else {
        GeminiHomeScrollPolicy.FIXED
    }

    val surplus = (usableHeight - requiredHeight).coerceAtLeast(0f)
    val gaps = geminiHomeWeightedGaps(surplus)

    return GeminiHomeGeometrySpec(
        viewport = GeminiHomeViewportGeometry(
            widthDp = safeWidthDp,
            heightDp = safeHeightDp,
            contentWidthDp = contentWidth,
            widthClass = widthClass,
            heightClass = heightClass,
            fontScaleClass = geminiHomeFontScaleClass(fontScale),
            fontScale = fontScale,
            orientation = if (safeWidthDp > safeHeightDp) {
                GeminiHomeOrientation.LANDSCAPE
            } else {
                GeminiHomeOrientation.PORTRAIT
            },
            density = density,
        ),
        safeArea = GeminiHomeSafeAreaGeometry(
            topInsetDp = topInsetDp,
            bottomInsetDp = bottomInsetDp,
            usableHeightDp = usableHeight,
        ),
        header = GeminiHomeHeaderGeometry(
            horizontalPaddingDp = headerHorizontal,
            heightDp = headerHeight,
            logo = GeminiHomeLogoGeometry(
                widthDp = logoWidth,
                heightDp = logoHeight,
                verticalOffsetDp = -4.5f,
            ),
            avatar = GeminiHomeAvatarGeometry(
                opticalDp = avatarOptical,
                canvasDp = avatarCanvas,
                touchDp = avatarTouch,
                horizontalInsetDp = headerHorizontal,
            ),
            brandToStatsGapDp = gaps[0],
        ),
        statistics = GeminiHomeStatisticsGeometry(
            columnWidthDp = statsColumn,
            valueFontSizeDp = statsValueFont,
            labelFontSizeDp = statsLabelFont,
            dividerHeightDp = 26f,
        ),
        heroCard = GeminiHomeHeroCardGeometry(
            widthDp = mainCardWidth,
            heightDp = cardHeight,
            cornerRadiusDp = 16f,
            bottomGradientCoverage = 0.34f,
            borderWidthDp = 1f,
            minReadableHeightDp = layoutSpec.minReadableCardHeight.value,
        ),
        carousel = GeminiHomeCarouselGeometry(
            trackWidthDp = peekTrackWidth,
            mainCardWidthDp = mainCardWidth,
            pageSpacingDp = pageSpacing,
            neighborCardWidthDp = neighborWidth,
            neighborVisibleDp = visible,
            neighborVisibleRatio = visibleRatio,
            contentInsetDp = ((peekTrackWidth - mainCardWidth) / 2f).coerceAtLeast(0f),
        ),
        orb = GeminiHomeOrbGeometry(
            opticalDp = orbOptical,
            artworkDp = orbArtwork,
            touchDp = orbTouch,
            ctaGapDp = gaps[4],
        ),
        bottomSafe = GeminiHomeBottomSafeGeometry(
            bottomInsetDp = bottomInsetDp,
            trailingPaddingDp = gaps[3].coerceAtLeast(4f),
        ),
        vertical = GeminiHomeVerticalGeometry(
            headerToStatsGapDp = gaps[0],
            statsToTitleGapDp = gaps[1],
            titleToCardGapDp = gaps[2],
            cardToCtaGapDp = gaps[3],
            ctaToOrbGapDp = gaps[4],
            surplusDp = surplus,
        ),
        scrollPolicy = scrollPolicy,
        layoutSpec = layoutSpec,
    )
}

/**
 * R2.3 B-05: surplus height inside the middle section is split by weight (0.42 leading /
 * 0.58 trailing) and capped, so a tall screen gains breathing room without tearing the
 * CTA away from the orb or leaving one large blank band. Never an even 50/50 split.
 */
internal fun geminiHomeWeightedSurplusSplit(
    middleHeightDp: Float,
    contentHeightDp: Float,
    maxGapDp: Float = 28f,
): Pair<Float, Float> {
    require(middleHeightDp >= 0f && contentHeightDp >= 0f)
    val surplus = (middleHeightDp - contentHeightDp).coerceAtLeast(0f) / 2f
    if (surplus <= 0f) return 0f to 0f
    return minOf(surplus * 0.42f, maxGapDp) to minOf(surplus * 0.58f, maxGapDp)
}
