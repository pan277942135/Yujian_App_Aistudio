package com.yujian.ai.ui.home.aquaglass

/**
 * KF00 Aqua Glass V2.2 responsive layout solver — the single production layout decision.
 *
 * Rules inherited from `01_GEOMETRY/Responsive.md`:
 *  - reference values are proportions, never absolute device pixels;
 *  - the header keeps its rhythm and is pushed below the real status inset when needed;
 *  - the hero card keeps the frozen 555:744 aspect (it may only shrink uniformly);
 *  - the capture entry is bottom-anchored, then the hero absorbs the remaining space;
 *  - when content genuinely cannot fit (tiny screen / large font scale) the page switches to
 *    exactly one `SCROLL` policy instead of shrinking fonts or dropping the CTA.
 *
 * No other code may compute a second card width, corner radius or panel rect.
 */
internal enum class AquaGlassScrollPolicy { FIXED, SCROLL }

internal data class AquaGlassBox(
    val left: Float,
    val top: Float,
    val right: Float,
    val bottom: Float,
) {
    val width: Float get() = right - left
    val height: Float get() = bottom - top
    val centerX: Float get() = (left + right) / 2f
    val centerY: Float get() = (top + bottom) / 2f
}

internal data class AquaGlassLayout(
    val viewportWidthDp: Float,
    val viewportHeightDp: Float,
    val safeTopDp: Float,
    val safeBottomDp: Float,
    /** Reference scale = viewport width / 360 dp. */
    val scale: Float,
    val brandWordmark: AquaGlassBox,
    val brandStroke: AquaGlassBox,
    val avatar: AquaGlassBox,
    val statCentersXDp: List<Float>,
    val statNumberBaselineYDp: Float,
    val statLabelBaselineYDp: Float,
    val statDividerTopDp: Float,
    val statDividerBottomDp: Float,
    val albumTitleBaselineYDp: Float,
    val albumRowTopDp: Float,
    val albumRowBottomDp: Float,
    val albumLeftDp: Float,
    val albumRightDp: Float,
    val allEntryBaselineYDp: Float,
    val heroWidthDp: Float,
    val heroHeightDp: Float,
    val heroLeftDp: Float,
    val heroTopDp: Float,
    val heroCornerRadiusDp: Float,
    val heroPhotoInsetDp: Float,
    val heroScale: Float,
    val panelWidthDp: Float,
    val panelHeightDp: Float,
    val panelOffsetXDp: Float,
    val panelOffsetYDp: Float,
    val panelTextLeftDp: Float,
    val panelTextTopDp: Float,
    val panelTextRightDp: Float,
    val panelTextBottomDp: Float,
    val pagerCenterYDp: Float,
    val pagerDotSizeDp: Float,
    val pagerDotGapDp: Float,
    /** Center-to-center distance between two pages (may be smaller than the card width). */
    val pagerStepDp: Float,
    val ctaArt: AquaGlassBox,
    val ctaOpticalDp: Float,
    val ctaLabelBaselineYDp: Float,
    val ctaTouchDp: Float,
    val policy: AquaGlassScrollPolicy,
    val contentHeightDp: Float,
) {
    /** Horizontal padding that centers a page of [heroWidthDp] inside the viewport. */
    val pagerContentPaddingDp: Float get() = ((viewportWidthDp - heroWidthDp) / 2f).coerceAtLeast(0f)

    /** Horizontal page spacing for the pager; negative when the neighbors overlap the step. */
    val pagerPageSpacingDp: Float get() = pagerStepDp - heroWidthDp

    /** Frozen side-card visible share of the viewport width. */
    val sideVisibleDp: Float get() = viewportWidthDp * AquaGlassReference.SIDE_VISIBLE_FRACTION

    /** Nominal panel text sizes follow the frozen contract; used by the text layer only. */
    fun referencePxToDp(px: Float): Float = px * scale / AquaGlassReference.PX_PER_DP
}

private const val REFERENCE_WIDTH_DP = AquaGlassReference.REFERENCE_WIDTH_DP
private const val PX_PER_DP = AquaGlassReference.PX_PER_DP

/** Minimum hero scale before the page prefers scrolling over shrinking the card further. */
private const val MIN_HERO_SCALE = 0.82f
/** Shortfall tolerated before the card is scaled at all: 1.5% is inside the +-3pp tolerance. */
private const val HERO_FIT_EPSILON = 0.985f
/** Font scales at or above this value always scroll: content completeness beats fitting. */
private const val SCROLL_FONT_SCALE = 1.6f
/** Extra breathing room kept under the CTA baseline before the navigation inset. */
private const val BOTTOM_BREATHING_DP = 6f

internal fun solveAquaGlassLayout(
    viewportWidthDp: Float,
    viewportHeightDp: Float,
    safeTopDp: Float,
    safeBottomDp: Float,
    fontScale: Float = 1f,
    horizontalSafeInsetDp: Float = 0f,
    /**
     * Card width already solved by the inherited `resolveResolvedHomeGeometry` (KF00 V2.2 aspect).
     * The page solver never re-derives it; it only lays out around the given card.
     */
    inheritedHeroWidthDp: Float? = null,
    /** Scroll decision taken by the inherited solver; the page never contradicts it. */
    inheritedScrollRequired: Boolean = false,
): AquaGlassLayout {
    require(viewportWidthDp > 0f && viewportHeightDp > 0f)
    val safeTop = safeTopDp.coerceAtLeast(0f)
    val safeBottom = safeBottomDp.coerceAtLeast(0f)
    val scale = (viewportWidthDp / REFERENCE_WIDTH_DP).coerceIn(0.8f, 1.8f)
    fun px(value: Float): Float = value * scale / PX_PER_DP
    val hInset = horizontalSafeInsetDp.coerceAtLeast(0f)

    // ---- header -------------------------------------------------------------
    val brandTopMin = px(AquaGlassReference.BRAND_WORDMARK_TOP_PX)
    val brandTop = maxOf(brandTopMin, safeTop + 6f)
    // Everything below the brand keeps the master rhythm, shifted by the status-bar correction.
    val dy = brandTop - brandTopMin

    val brandLeft = maxOf(px(AquaGlassReference.BRAND_WORDMARK_LEFT_PX), hInset + 8f)
    val wordmarkW = px(AquaGlassReference.BRAND_WORDMARK_W_PX)
    val wordmarkH = px(AquaGlassReference.BRAND_WORDMARK_H_PX)
    val strokeW = px(AquaGlassReference.BRAND_STROKE_W_PX)
    val strokeH = px(AquaGlassReference.BRAND_STROKE_H_PX)
    val wordmark = AquaGlassBox(brandLeft, brandTop, brandLeft + wordmarkW, brandTop + wordmarkH)
    // Brand anchor offsets are unified: wordmark +(5,0), stroke +(0,69) in reference px.
    val stroke = AquaGlassBox(
        left = brandLeft - px(5f),
        top = brandTop + px(AquaGlassReference.BRAND_STROKE_TOP_PX - AquaGlassReference.BRAND_WORDMARK_TOP_PX),
        right = brandLeft - px(5f) + strokeW,
        bottom = brandTop + px(AquaGlassReference.BRAND_STROKE_TOP_PX - AquaGlassReference.BRAND_WORDMARK_TOP_PX) + strokeH,
    )
    val avatarSize = px(AquaGlassReference.AVATAR_SIZE_PX)
    val avatarRight = viewportWidthDp - maxOf(px(AquaGlassReference.CANVAS_W_PX - 792f), hInset + 8f)
    val avatarTop = brandTop + px(AquaGlassReference.AVATAR_TOP_PX - AquaGlassReference.BRAND_WORDMARK_TOP_PX)
    val avatar = AquaGlassBox(avatarRight - avatarSize, avatarTop, avatarRight, avatarTop + avatarSize)

    // ---- statistics ---------------------------------------------------------
    val statNumberBaseline = px(AquaGlassReference.STAT_NUMBER_BASELINE_PX) + dy
    val statLabelBaseline = px(AquaGlassReference.STAT_LABEL_BASELINE_PX) + dy
    val statCenters = listOf(0.2081f, 0.5f, 0.7943f).map { it * viewportWidthDp }
    val dividerTop = px(393f) + dy
    val dividerBottom = px(447f) + dy

    // ---- album row ----------------------------------------------------------
    val albumBaseline = px(AquaGlassReference.ALBUM_TITLE_BASELINE_PX) + dy
    val albumRowTop = px(AquaGlassReference.ALBUM_TITLE_TOP_PX) + dy
    val albumRowBottom = px(AquaGlassReference.ALBUM_ROW_BOTTOM_PX) + dy
    val albumLeft = maxOf(px(55f), hInset + 8f)
    val albumRight = viewportWidthDp - maxOf(px(AquaGlassReference.CANVAS_W_PX - AquaGlassReference.ALL_ENTRY_RIGHT_PX), hInset + 8f)
    val allBaseline = px(AquaGlassReference.ALL_ENTRY_BASELINE_PX) + dy

    // ---- bottom-anchored chrome --------------------------------------------
    val bottomLimit = viewportHeightDp - safeBottom - BOTTOM_BREATHING_DP
    val labelToArtBottom = px(AquaGlassReference.CTA_LABEL_BOTTOM_PX - AquaGlassReference.CTA_ART_TOP_PX)
    val artH = px(AquaGlassReference.CTA_ART_H_PX)
    val artW = px(AquaGlassReference.CTA_ART_W_PX)
    val ctaCenterX = viewportWidthDp / 2f
    val ctaOptical = px(AquaGlassReference.CTA_OPTICAL_W_PX)
    val rawCtaBottom = px(AquaGlassReference.CTA_LABEL_BOTTOM_PX) + dy
    val ctaBottomClamped = rawCtaBottom > bottomLimit + 0.5f
    val heroTop = px(AquaGlassReference.HERO_TOP_PX) + dy
    val pagerToCtaGap = px(AquaGlassReference.CTA_ART_TOP_PX - AquaGlassReference.PAGER_CENTER_Y_PX)
    val heroToPagerGap = px(AquaGlassReference.PAGER_CENTER_Y_PX - 1385f)
    val nominalHeroW = px(AquaGlassReference.HERO_W_PX)
    val nominalHeroH = nominalHeroW / AquaGlassReference.HERO_RATIO

    // First pass: the fixed (viewport-anchored) arrangement decides whether SCROLL is needed.
    fun solveHero(clamped: Boolean): Pair<Float, Boolean> {
        val ctaB = if (clamped) minOf(rawCtaBottom, bottomLimit) else rawCtaBottom
        val ctaT = ctaB - labelToArtBottom
        val pC = ctaT - pagerToCtaGap
        val limit = pC - heroToPagerGap - 2f
        val avail = (limit - heroTop).coerceAtLeast(0f)
        val rawScale = if (nominalHeroH <= 0f) 1f else avail / nominalHeroH
        val solvedHeroW = inheritedHeroWidthDp
            ?.takeIf { it.isFinite() && it > 0f }
            ?.coerceAtMost(viewportWidthDp)
        val scale = when {
            solvedHeroW != null -> (solvedHeroW / nominalHeroW).coerceIn(0.5f, 1.2f)
            rawScale >= HERO_FIT_EPSILON -> 1f
            rawScale >= MIN_HERO_SCALE -> rawScale
            else -> 1f
        }
        val overflows = solvedHeroW != null && heroTop + nominalHeroH * scale > limit + 0.5f
        return scale to (overflows || rawScale < HERO_FIT_EPSILON)
    }
    val firstPass = solveHero(clamped = true)
    val inheritedFits = inheritedHeroWidthDp != null &&
        heroTop + nominalHeroH * firstPass.first <= bottomLimit + pagerToCtaGap + heroToPagerGap + 0.5f
    val scrollRequired = inheritedScrollRequired ||
        fontScale >= SCROLL_FONT_SCALE ||
        ctaBottomClamped ||
        firstPass.second
    // SCROLL: content coordinates top-down — hero bottom -> gap -> pager -> gap -> CTA. The CTA is
    // never pinned to the viewport bottom in this mode (R2-08).
    val ctaBottom = if (scrollRequired) rawCtaBottom else minOf(rawCtaBottom, bottomLimit)
    val ctaTop = ctaBottom - labelToArtBottom
    val ctaLabelBaseline = ctaBottom - px(AquaGlassReference.CTA_LABEL_BOTTOM_PX - AquaGlassReference.CTA_LABEL_BASELINE_PX)
    val ctaArt = AquaGlassBox(
        left = ctaCenterX - artW / 2f,
        top = ctaTop,
        right = ctaCenterX + artW / 2f,
        bottom = ctaTop + artH,
    )
    val pagerCenter = ctaTop - pagerToCtaGap
    val heroBottomLimit = pagerCenter - heroToPagerGap - 2f
    val availableHeroH = (heroBottomLimit - heroTop).coerceAtLeast(0f)
    val solvedHeroW = inheritedHeroWidthDp
        ?.takeIf { it.isFinite() && it > 0f }
        ?.coerceAtMost(viewportWidthDp)
    val rawHeroScale = if (nominalHeroH <= 0f) 1f else availableHeroH / nominalHeroH
    val heroScale = when {
        solvedHeroW != null -> (solvedHeroW / nominalHeroW).coerceIn(0.5f, 1.2f)
        rawHeroScale >= HERO_FIT_EPSILON -> 1f
        rawHeroScale >= MIN_HERO_SCALE -> rawHeroScale
        else -> 1f
    }
    val heroW = nominalHeroW * heroScale
    val heroH = nominalHeroH * heroScale
    val heroLeft = (viewportWidthDp - heroW) / 2f

    val panelW = heroW * AquaGlassReference.PANEL_W_PX / AquaGlassReference.HERO_W_PX
    val panelH = heroH * AquaGlassReference.PANEL_H_PX / AquaGlassReference.HERO_H_PX
    val panelOffsetX = heroW * AquaGlassReference.PANEL_OFFSET_X_PX / AquaGlassReference.HERO_W_PX
    val panelOffsetY = heroH * AquaGlassReference.PANEL_OFFSET_Y_PX / AquaGlassReference.HERO_H_PX
    val panelTextLeft = panelW * AquaGlassReference.PANEL_TEXT_LEFT_PX / AquaGlassReference.PANEL_W_PX
    val panelTextTop = panelH * AquaGlassReference.PANEL_TEXT_TOP_PX / AquaGlassReference.PANEL_H_PX
    val panelTextRight = panelW * AquaGlassReference.PANEL_TEXT_RIGHT_PX / AquaGlassReference.PANEL_W_PX
    val panelTextBottom = panelH * AquaGlassReference.PANEL_TEXT_BOTTOM_PX / AquaGlassReference.PANEL_H_PX

    val pagerStep = viewportWidthDp * 0.327586f + 0.42f * heroW

    // SCROLL must expose the *whole* content: the height is the lowest real element, not the
    // clamped CTA bottom (that clamp is exactly why the button could sit outside the scroll range).
    val contentHeight = if (scrollRequired) {
        maxOf(ctaBottom + safeBottom + BOTTOM_BREATHING_DP, heroTop + nominalHeroH * heroScale) + 0f
    } else {
        viewportHeightDp
    }

    return AquaGlassLayout(
        viewportWidthDp = viewportWidthDp,
        viewportHeightDp = viewportHeightDp,
        safeTopDp = safeTop,
        safeBottomDp = safeBottom,
        scale = scale,
        brandWordmark = wordmark,
        brandStroke = stroke,
        avatar = avatar,
        statCentersXDp = statCenters,
        statNumberBaselineYDp = statNumberBaseline,
        statLabelBaselineYDp = statLabelBaseline,
        statDividerTopDp = dividerTop,
        statDividerBottomDp = dividerBottom,
        albumTitleBaselineYDp = albumBaseline,
        albumRowTopDp = albumRowTop,
        albumRowBottomDp = albumRowBottom,
        albumLeftDp = albumLeft,
        albumRightDp = albumRight,
        allEntryBaselineYDp = allBaseline,
        heroWidthDp = heroW,
        heroHeightDp = heroH,
        heroLeftDp = heroLeft,
        heroTopDp = heroTop,
        heroCornerRadiusDp = heroW * AquaGlassReference.HERO_CORNER_RADIUS_PX / AquaGlassReference.HERO_W_PX,
        heroPhotoInsetDp = heroW * AquaGlassReference.HERO_PHOTO_INSET_PX / AquaGlassReference.HERO_W_PX,
        heroScale = heroScale,
        panelWidthDp = panelW,
        panelHeightDp = panelH,
        panelOffsetXDp = panelOffsetX,
        panelOffsetYDp = panelOffsetY,
        panelTextLeftDp = panelTextLeft,
        panelTextTopDp = panelTextTop,
        panelTextRightDp = panelTextRight,
        panelTextBottomDp = panelTextBottom,
        pagerCenterYDp = pagerCenter,
        pagerDotSizeDp = px(AquaGlassReference.PAGER_DOT_SIZE_PX),
        pagerDotGapDp = px(AquaGlassReference.PAGER_DOT_GAP_PX),
        pagerStepDp = pagerStep,
        ctaArt = ctaArt,
        ctaOpticalDp = ctaOptical,
        ctaLabelBaselineYDp = ctaLabelBaseline,
        ctaTouchDp = maxOf(ctaOptical, AquaGlassReference.CTA_MIN_TOUCH_DP),
        policy = if (scrollRequired) AquaGlassScrollPolicy.SCROLL else AquaGlassScrollPolicy.FIXED,
        contentHeightDp = contentHeight,
    )
}

/** Media viewport of the hero photo inside the card (card-local, dp). */
internal fun AquaGlassLayout.heroPhotoViewportDp(): AquaGlassBox {
    val inset = heroPhotoInsetDp
    // Photo window from the master: y 652..1193 inside a card at 641..1385.
    val photoTop = heroHeightDp * (652f - AquaGlassReference.HERO_TOP_PX) / AquaGlassReference.HERO_H_PX
    val photoBottom = heroHeightDp * (1193f - AquaGlassReference.HERO_TOP_PX) / AquaGlassReference.HERO_H_PX
    return AquaGlassBox(inset, photoTop, heroWidthDp - inset, photoBottom)
}

/** Wave panel rect in card-local dp. */
internal fun AquaGlassLayout.panelRectDp(): AquaGlassBox =
    AquaGlassBox(panelOffsetXDp, panelOffsetYDp, panelOffsetXDp + panelWidthDp, panelOffsetYDp + panelHeightDp)