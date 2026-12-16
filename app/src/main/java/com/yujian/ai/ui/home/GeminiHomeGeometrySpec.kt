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
    val startInsetDp: Float,
    val endInsetDp: Float,
    val safeWidthDp: Float,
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
)

internal data class GeminiHomeStatisticsGeometry(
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
    val gapPolicy: GeminiHomeGapPolicy,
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

/** B-05 gap policy: the spec owns the weights, the layout owns the measurement. */
internal data class GeminiHomeGapPolicy(
    val leadingWeight: Float = 0.5f,
    val trailingWeight: Float = 0.5f,
)

/**
 * B-05 frozen allocation: split all available surplus between the two inter-band gaps.
 * The production default is equal S/2 on each side; no capped remainder is pushed
 * into the card-to-footer gap.
 */
internal fun geminiHomeWeightedSurplusSplit(
    middleHeightDp: Float,
    contentHeightDp: Float,
    policy: GeminiHomeGapPolicy = GeminiHomeGapPolicy(),
): Triple<Float, Float, Float> {
    require(middleHeightDp >= 0f && contentHeightDp >= 0f)
    require(policy.leadingWeight >= 0f && policy.trailingWeight >= 0f)
    val surplus = (middleHeightDp - contentHeightDp).coerceAtLeast(0f)
    val totalWeight = policy.leadingWeight + policy.trailingWeight
    require(totalWeight > 0f)
    if (surplus <= 0f) return Triple(0f, 0f, 0f)
    val leading = surplus * (policy.leadingWeight / totalWeight)
    val trailing = surplus - leading
    return Triple(leading, trailing, 0f)
}

/**
 * Single production geometry entry point for the Normal Home surface.
 *
 * Insets are subtracted exactly once, here. Callers must pass the *window* size and the
 * four safe-drawing insets; passing an already-inset-subtracted size would double-shrink
 * the page. Avatar/orb reference optics use the full window height, as the frozen design
 * defines them against the complete viewport, not against the inset-reduced content box.
 */
internal fun resolveGeminiHomeGeometry(
    windowWidthDp: Float,
    windowHeightDp: Float,
    startInsetDp: Float,
    endInsetDp: Float,
    topInsetDp: Float,
    bottomInsetDp: Float,
    fontScale: Float,
    density: Float,
    parentContentWidthDp: Float,
    layoutVariant: GeminiHomeLayoutVariant = GeminiHomeLayoutVariant.ADAPTIVE_V2,
): GeminiHomeGeometrySpec {
    require(windowWidthDp > 0f && windowHeightDp > 0f)
    require(fontScale > 0f && density > 0f)
    require(parentContentWidthDp > 0f)

    // Single, authoritative inset subtraction.
    val safeWidth = (windowWidthDp - startInsetDp - endInsetDp).coerceAtLeast(1f)
    val safeHeight = (windowHeightDp - topInsetDp - bottomInsetDp).coerceAtLeast(1f)
    val contentWidth = minOf(safeWidth, parentContentWidthDp, 560f)
    val usableHeight = safeHeight

    val widthClass = geminiHomeWidthClass(safeWidth)
    val heightClass = geminiHomeHeightClass(usableHeight)
    val layoutSpec = resolveGeminiHomeLayoutSpec(
        safeWidthDp = safeWidth,
        safeHeightDp = safeHeight,
        fontScale = fontScale,
        variant = layoutVariant,
    )

    // Reference optics are defined against the complete viewport (frozen design rule).
    val avatarOptical = geminiHomeAvatarOpticalDp(safeWidth, windowHeightDp)
    val avatarCanvas = geminiHomeAvatarCanvasDp(avatarOptical)
    val avatarTouch = geminiHomeAvatarTouchDp(avatarCanvas)
    val headerHorizontal = (safeWidth * (32f / 360f)).coerceIn(24f, 40f)
    val logoWidth = (safeWidth * (76f / 360f)).coerceIn(66f, 76f)
    val logoHeight = 27f
    val headerHeight = maxOf(avatarTouch, logoHeight) + 2f

    val trackWidth = contentWidth
    val pageSpacing = (trackWidth * 0.025f).coerceIn(8f, 12f)
    val peekFactor = GeminiHomeNeighborVisibleRatioTarget * 0.86f
    val mainCardWidth = minOf(
        (trackWidth - 2f * pageSpacing) / (1f + 2f * peekFactor),
        layoutSpec.maxCardWidth.value,
        trackWidth * 0.82f,
    )
    val peekTrackWidth = minOf(trackWidth, mainCardWidth * (1f + 2f * peekFactor) + 2f * pageSpacing)
    val neighborWidth = geminiHomeNeighborCardWidthForVisibleRatio(
        trackWidthDp = peekTrackWidth,
        mainCardWidthDp = mainCardWidth,
        pageSpacingDp = pageSpacing,
    )
    val exposed = ((peekTrackWidth - mainCardWidth) / 2f - pageSpacing).coerceAtLeast(0f)
    val visible = minOf(exposed, neighborWidth)
    val visibleRatio = if (neighborWidth > 0f) visible / neighborWidth else 0f
    val cardHeight = (mainCardWidth / GeminiHomeCardAspect).coerceAtMost(layoutSpec.maxCardHeight.value)

    val orbOptical = geminiHomeOrbOpticalSize(safeWidth, windowHeightDp)
    val orbArtwork = geminiHomeOrbArtworkSize(orbOptical)
    val orbTouch = maxOf(GeminiHomeOrbMinTouchDp, orbArtwork + 6f)

    val statsValueFont = (safeHeight * 0.035f).coerceIn(20f, 28f)
    val statsLabelFont = (safeHeight * 0.0175f).coerceIn(12f, 14f)

    // Scroll policy from real minimum content, no unexplained fixed total.
    val minContentHeight = headerHeight + layoutSpec.minReadableCardHeight.value +
        orbArtwork + orbTouch * 0.2f
    val scrollPolicy = if (minContentHeight > usableHeight) {
        GeminiHomeScrollPolicy.SCROLL
    } else {
        GeminiHomeScrollPolicy.FIXED
    }

    return GeminiHomeGeometrySpec(
        viewport = GeminiHomeViewportGeometry(
            widthDp = safeWidth,
            heightDp = safeHeight,
            contentWidthDp = contentWidth,
            widthClass = widthClass,
            heightClass = heightClass,
            fontScaleClass = geminiHomeFontScaleClass(fontScale),
            fontScale = fontScale,
            orientation = if (safeWidth > safeHeight) {
                GeminiHomeOrientation.LANDSCAPE
            } else {
                GeminiHomeOrientation.PORTRAIT
            },
            density = density,
        ),
        safeArea = GeminiHomeSafeAreaGeometry(
            topInsetDp = topInsetDp,
            bottomInsetDp = bottomInsetDp,
            startInsetDp = startInsetDp,
            endInsetDp = endInsetDp,
            safeWidthDp = safeWidth,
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
        ),
        statistics = GeminiHomeStatisticsGeometry(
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
        ),
        bottomSafe = GeminiHomeBottomSafeGeometry(
            bottomInsetDp = bottomInsetDp,
            // R2.5: static minimum visual trailing padding. The system inset is
            // consumed once by the content wrapper; the Footer must not echo it.
            trailingPaddingDp = 4f,
        ),
        gapPolicy = GeminiHomeGapPolicy(),
        scrollPolicy = scrollPolicy,
        layoutSpec = layoutSpec,
    )
}
