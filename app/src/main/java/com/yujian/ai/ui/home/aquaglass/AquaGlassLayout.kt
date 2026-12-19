package com.yujian.ai.ui.home.aquaglass

import java.security.MessageDigest
import kotlin.math.roundToInt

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
    /** R3-02: the measured text sizes this solve consumed (null = frozen nominal metrics). */
    val textMetrics: AquaGlassTextMetrics? = null,
    /** R3-02: single geometry version plus real bounds/overflows for this solve. */
    val geometryEvidence: AquaGlassGeometryEvidence? = null,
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

/**
 * R3-02: real text sizes measured from the production typography at the real fontScale.
 *
 * Every value is reported in dp by the *same* `TextMeasurer` that draws the string (see
 * `measureAquaGlassTextMetrics`). The solver never guesses a line height again: the capture block,
 * the statistics block and the album row are sized from these numbers, so a 1.3x/2.0x font scale
 * can no longer overflow a container that was solved from 1.0x nominal metrics.
 *
 * [panelTextHeightsDp] is the ordered stack of the wave-panel lines; the solver uses it only to
 * report `panelTextOverflowDp`, never to move or resize the frozen panel.
 */
internal data class AquaGlassTextMetrics(
    val ctaLabelAscentDp: Float,
    val ctaLabelDescentDp: Float,
    val statNumberAscentDp: Float,
    val statNumberDescentDp: Float,
    val statLabelAscentDp: Float,
    val statLabelDescentDp: Float,
    val albumTitleAscentDp: Float,
    val albumTitleDescentDp: Float,
    val allEntryAscentDp: Float,
    val allEntryDescentDp: Float,
    val panelTextHeightsDp: List<Float> = emptyList(),
    val source: String = "measured",
)

/**
 * R3-02 evidence record: the real bounds the solver produced plus the single geometry version.
 *
 * Nothing here is estimated. `bounds`/`baselines` are the solved production coordinates,
 * `horizontalOverflowDp`/`horizontalOverflowDp` are real shortfalls against the frozen minimum gaps,
 * and [geometryVersion] is the SHA-256 of the exact input tuple, so evidence files can prove two
 * measurements came from the same layout or not.
 */
internal data class AquaGlassGeometryEvidence(
    val geometryVersion: String,
    val viewportWidthDp: Float,
    val viewportHeightDp: Float,
    val safeTopDp: Float,
    val safeBottomDp: Float,
    val safeAreaCenterYDp: Float,
    val heroCenterYDp: Float,
    val heroCenterOffsetDp: Float,
    val fontScale: Float,
    val policy: String,
    val scrollRangeDp: Float,
    val heroPagerGapDp: Float,
    val pagerCtaGapDp: Float,
    val albumHeroGapDp: Float,
    val statBrandGapDp: Float,
    val heroHeightOverflowDp: Float,
    val ctaOverflowDp: Float,
    val panelTextOverflowDp: Float,
    val heroWidthFraction: Float,
    val heroHeightFraction: Float,
    val textMetricSource: String,
    val bounds: Map<String, String>,
    val baselines: Map<String, Float>,
)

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
/**
 * R3-02 hard separations. The contract forbids any negative gap: the card may not reach the pager,
 * the pager may not reach the capture button. 2 dp is the frozen picture spacing.
 */
internal const val HERO_PAGER_MIN_GAP_DP = 2f
internal const val PAGER_CTA_MIN_GAP_DP = 2f
internal const val ALBUM_HERO_MIN_GAP_DP = 2f
internal const val STAT_BRAND_MIN_GAP_DP = 2f
/** In SCROLL mode the card may shrink this far to keep the two hard separations positive. */
private const val MIN_SCROLL_HERO_SCALE = 0.55f
/** Frozen gap between the capture art bottom (1690 ref px) and the label top (1700 ref px). */
private const val CTA_ART_TO_LABEL_GAP_PX = 10f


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
    /**
     * R3-02: real text sizes at the real fontScale. When null the frozen nominal metrics are used,
     * which keeps every pre-R3 call site byte-identical; production always passes measured values.
     */
    textMetrics: AquaGlassTextMetrics? = null,
): AquaGlassLayout {
    require(viewportWidthDp > 0f && viewportHeightDp > 0f)
    val safeTop = safeTopDp.coerceAtLeast(0f)
    val safeBottom = safeBottomDp.coerceAtLeast(0f)
    val widthScale = (viewportWidthDp / REFERENCE_WIDTH_DP).coerceIn(0.8f, 1.8f)
    val scale = when {
        viewportWidthDp > viewportHeightDp ->
            minOf(widthScale, (viewportHeightDp / 520f).coerceIn(0.8f, 1.15f))
        viewportWidthDp > 500f ->
            minOf(widthScale, (viewportHeightDp / 780f).coerceIn(0.95f, 1.45f))
        else -> widthScale
    }
    fun px(value: Float): Float = value * scale / PX_PER_DP
    val hInset = horizontalSafeInsetDp.coerceAtLeast(0f)

    // ---- R3-02 real text metrics -------------------------------------------
    // Nominal values reproduce the frozen master exactly; measured values (production) replace
    // them so a 1.3x/2.0x font scale can never overflow a container solved at 1.0x.
    val metrics = textMetrics
    val ctaLabelAscent = metrics?.ctaLabelAscentDp
        ?: px(AquaGlassReference.CTA_LABEL_BASELINE_PX - AquaGlassReference.CTA_LABEL_TOP_PX)
    val ctaLabelDescent = metrics?.ctaLabelDescentDp
        ?: px(AquaGlassReference.CTA_LABEL_BOTTOM_PX - AquaGlassReference.CTA_LABEL_BASELINE_PX)
    val statNumberAscent = metrics?.statNumberAscentDp
        ?: px(AquaGlassReference.STAT_NUMBER_BASELINE_PX - AquaGlassReference.STAT_BLOCK_TOP_PX)
    val statNumberDescent = metrics?.statNumberDescentDp ?: 0f
    val statLabelDescent = metrics?.statLabelDescentDp ?: 0f
    val albumTitleDescent = metrics?.albumTitleDescentDp ?: 0f
    val allEntryDescent = metrics?.allEntryDescentDp ?: 0f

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
    val statLabelAscent = metrics?.statLabelAscentDp
        ?: px(AquaGlassReference.STAT_LABEL_BASELINE_PX - 425f)
    // Preserve exact 1.0x master spacing while preventing overlap at 1.5x-2.0x font scales.
    val statLabelBaseline = maxOf(
        px(AquaGlassReference.STAT_LABEL_BASELINE_PX) + dy,
        statNumberBaseline + statNumberDescent + statLabelAscent + 1.5f,
    )
    val statCenters = listOf(0.2081f, 0.5f, 0.7943f).map { it * viewportWidthDp }
    val statVisualTop = statNumberBaseline - statNumberAscent
    val statVisualBottom = statLabelBaseline + statLabelDescent
    val statVisualCenterY = (statVisualTop + statVisualBottom) / 2f
    val dividerHalfHeight = maxOf(px(27f), (statVisualBottom - statVisualTop) * 0.34f)
    val dividerTop = statVisualCenterY - dividerHalfHeight
    val dividerBottom = statVisualCenterY + dividerHalfHeight

    // ---- album row ----------------------------------------------------------
    val rawAlbumBaseline = px(AquaGlassReference.ALBUM_TITLE_BASELINE_PX) + dy
    val albumTitleAscent = metrics?.albumTitleAscentDp
        ?: px(AquaGlassReference.ALBUM_TITLE_BASELINE_PX - AquaGlassReference.ALBUM_TITLE_TOP_PX)
    val rawAlbumTop = minOf(
        px(AquaGlassReference.ALBUM_TITLE_TOP_PX) + dy,
        rawAlbumBaseline - albumTitleAscent,
    )
    // Shift the album row down only when enlarged statistics actually encroach on its top edge.
    val albumRowShift = (statVisualBottom + 10f - rawAlbumTop).coerceAtLeast(0f)
    val albumBaseline = rawAlbumBaseline + albumRowShift
    val albumLeft = maxOf(px(55f), hInset + 8f)
    val albumRight = viewportWidthDp - maxOf(px(AquaGlassReference.CANVAS_W_PX - AquaGlassReference.ALL_ENTRY_RIGHT_PX), hInset + 8f)
    val allBaseline = px(AquaGlassReference.ALL_ENTRY_BASELINE_PX) + dy + albumRowShift
    // R3-02: the row box is the real union of both texts, never the frozen 592 px hairline, so the
    // album title and the "全部" entry can never be clipped by (or bleed into) the hero card.
    val albumRowTop = minOf(
        px(AquaGlassReference.ALBUM_TITLE_TOP_PX) + dy + albumRowShift,
        albumBaseline - albumTitleAscent,
    )
    val albumRowBottom = maxOf(
        px(AquaGlassReference.ALBUM_ROW_BOTTOM_PX) + dy + albumRowShift,
        albumBaseline + albumTitleDescent,
        allBaseline + allEntryDescent,
    )

    // ---- bottom-anchored chrome --------------------------------------------
    val bottomLimit = viewportHeightDp - safeBottom - BOTTOM_BREATHING_DP
    val artH = px(AquaGlassReference.CTA_ART_H_PX)
    val artW = px(AquaGlassReference.CTA_ART_W_PX)
    // R3-02: capture block = art + frozen 10 px gap + the *measured* label ascent/descent. With
    // nominal metrics this equals px(270) exactly, so every pre-R3 call site is unchanged.
    val labelToArtBottom = artH + px(CTA_ART_TO_LABEL_GAP_PX) + ctaLabelAscent + ctaLabelDescent
    val ctaCenterX = viewportWidthDp / 2f
    val ctaOptical = px(AquaGlassReference.CTA_OPTICAL_W_PX)
    val rawCtaBottom = px(AquaGlassReference.CTA_LABEL_BASELINE_PX) + dy + ctaLabelDescent
    val ctaBottomClamped = rawCtaBottom > bottomLimit + 0.5f
    // R3-02: the hero may never intrude into the album row it sits under.
    val heroTop = maxOf(
        px(AquaGlassReference.HERO_TOP_PX) + dy,
        albumRowBottom + ALBUM_HERO_MIN_GAP_DP,
    )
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
    // never pinned to the viewport bottom in this mode (R2-08). On genuinely extra-tall FIXED
    // screens (e.g. tablets or 21:9 aspect), softly settle CTA toward bottom safe zone and center
    // the hero card vertically inside the freed vertical slack.
    val surplusDp = (bottomLimit - rawCtaBottom).coerceAtLeast(0f)
    val tallSurplusLift = if (!scrollRequired && surplusDp > 36f) {
        (surplusDp * 0.35f).coerceAtMost(48f)
    } else 0f
    val ctaBottom = if (scrollRequired) rawCtaBottom else minOf(rawCtaBottom + tallSurplusLift, bottomLimit)
    val ctaTop = ctaBottom - labelToArtBottom
    val ctaLabelBaseline = ctaBottom - ctaLabelDescent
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
        // R3-02: once the page scrolls, content completeness wins over the proportion target. The
        // card is then sized to the exact remaining height so the card/pager separation stays
        // positive even on a 320x480 dp screen, instead of snapping back to 1.0 and overflowing.
        scrollRequired -> rawHeroScale.coerceIn(MIN_SCROLL_HERO_SCALE, 1f)
        rawHeroScale >= HERO_FIT_EPSILON -> 1f
        rawHeroScale >= MIN_HERO_SCALE -> rawHeroScale
        else -> 1f
    }
    val heroW = nominalHeroW * heroScale
    val heroH = nominalHeroH * heroScale
    val resolvedHeroTop = if (!scrollRequired && availableHeroH - heroH > 12f) {
        heroTop + ((availableHeroH - heroH) * 0.45f)
    } else {
        heroTop
    }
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
        maxOf(ctaBottom + safeBottom + BOTTOM_BREATHING_DP, resolvedHeroTop + nominalHeroH * heroScale) + 0f
    } else {
        viewportHeightDp
    }

    // ---- R3-02 evidence: one version, real gaps, real overflows -----------------
    val pagerDotSize = px(AquaGlassReference.PAGER_DOT_SIZE_PX)
    val pagerTop = pagerCenter - pagerDotSize / 2f
    val pagerBottom = pagerCenter + pagerDotSize / 2f
    val heroBottom = resolvedHeroTop + heroH
    val heroPagerGap = pagerTop - heroBottom
    val pagerCtaGap = ctaTop - pagerBottom
    val albumHeroGap = resolvedHeroTop - albumRowBottom
    val statBlockTop = statNumberBaseline - statNumberAscent
    val brandBottom = maxOf(wordmark.bottom, stroke.bottom, avatar.bottom)
    val statBrandGap = statBlockTop - brandBottom
    val safeCenterY = safeTop + (viewportHeightDp - safeTop - safeBottom) / 2f
    val heroCenterY = resolvedHeroTop + heroH / 2f
    val scrollRange = if (scrollRequired) maxOf(0f, contentHeight - viewportHeightDp) else 0f
    val panelTextOverflow = metrics?.panelTextHeightsDp
        ?.takeIf { it.isNotEmpty() }
        ?.sum()
        ?.let { it - (panelTextBottom - panelTextTop) }
        ?.coerceAtLeast(0f) ?: 0f
    val ctaOverflow = if (scrollRequired) {
        (ctaBottom - contentHeight).coerceAtLeast(0f)
    } else {
        (ctaBottom - (viewportHeightDp - safeBottom)).coerceAtLeast(0f)
    }
    val geometryVersion = aquaGlassGeometryVersion(
        viewportWidthDp = viewportWidthDp,
        viewportHeightDp = viewportHeightDp,
        safeTopDp = safeTop,
        safeBottomDp = safeBottom,
        horizontalSafeInsetDp = hInset,
        fontScale = fontScale,
        inheritedHeroWidthDp = inheritedHeroWidthDp ?: -1f,
        inheritedScrollRequired = inheritedScrollRequired,
        textMetrics = metrics,
        heroWidthDp = heroW,
        heroHeightDp = heroH,
        heroTopDp = resolvedHeroTop,
        pagerCenterYDp = pagerCenter,
        ctaTopDp = ctaTop,
        albumRowBottomDp = albumRowBottom,
    )
    val evidence = AquaGlassGeometryEvidence(
        geometryVersion = geometryVersion,
        viewportWidthDp = viewportWidthDp,
        viewportHeightDp = viewportHeightDp,
        safeTopDp = safeTop,
        safeBottomDp = safeBottom,
        safeAreaCenterYDp = safeCenterY,
        heroCenterYDp = heroCenterY,
        heroCenterOffsetDp = heroCenterY - safeCenterY,
        fontScale = fontScale,
        policy = if (scrollRequired) "SCROLL" else "FIXED",
        scrollRangeDp = scrollRange,
        heroPagerGapDp = heroPagerGap,
        pagerCtaGapDp = pagerCtaGap,
        albumHeroGapDp = albumHeroGap,
        statBrandGapDp = statBrandGap,
        // Real hard-constraint overflow only: measured against the pager dot's top edge minus the
        // frozen 2 dp separation, not against the nominal internal target (which the frozen master
        // itself does not meet because it spaces 44 ref px between the card and the pager centre).
        heroHeightOverflowDp = (heroBottom - (pagerTop - HERO_PAGER_MIN_GAP_DP)).coerceAtLeast(0f),

        ctaOverflowDp = ctaOverflow,
        panelTextOverflowDp = panelTextOverflow,
        heroWidthFraction = heroW / viewportWidthDp,
        heroHeightFraction = heroH / viewportHeightDp,
        textMetricSource = metrics?.source ?: "frozen-nominal",
        bounds = linkedMapOf(
            "brand" to boxText(wordmark),
            "brandStroke" to boxText(stroke),
            "avatar" to boxText(avatar),
            "hero" to boxText(AquaGlassBox(heroLeft, resolvedHeroTop, heroLeft + heroW, resolvedHeroTop + heroH)),
            "pager" to boxText(AquaGlassBox(0f, pagerTop, viewportWidthDp, pagerBottom)),
            "ctaArt" to boxText(ctaArt),
            "albumRow" to "%.1f,%.1f,%.1f,%.1f".format(albumRowTop, albumRowTop, albumRowBottom, albumRowBottom),
        ),
        baselines = linkedMapOf(
            "statNumber" to statNumberBaseline,
            "statLabel" to statLabelBaseline,
            "albumTitle" to albumBaseline,
            "allEntry" to allBaseline,
            "ctaLabel" to ctaLabelBaseline,
            "heroTop" to resolvedHeroTop,
            "heroBottom" to heroBottom,
            "pagerCenter" to pagerCenter,
            "ctaTop" to ctaTop,
        ),
    )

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
        heroTopDp = resolvedHeroTop,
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
        textMetrics = metrics,
        geometryEvidence = evidence,
    )
}

private fun boxText(box: AquaGlassBox): String =
    "%.1f,%.1f,%.1f,%.1f".format(box.left, box.top, box.right, box.bottom)

/**
 * R3-02: SHA-256 of the exact geometry input tuple plus the solved anchors.
 *
 * Two measurements that agree on this string came from the same layout; a different string proves
 * the geometry really changed (never a silent re-solve that only the log forgot about).
 */
internal fun aquaGlassGeometryVersion(
    viewportWidthDp: Float,
    viewportHeightDp: Float,
    safeTopDp: Float,
    safeBottomDp: Float,
    horizontalSafeInsetDp: Float,
    fontScale: Float,
    inheritedHeroWidthDp: Float,
    inheritedScrollRequired: Boolean,
    textMetrics: AquaGlassTextMetrics?,
    heroWidthDp: Float,
    heroHeightDp: Float,
    heroTopDp: Float,
    pagerCenterYDp: Float,
    ctaTopDp: Float,
    albumRowBottomDp: Float,
): String {
    fun f(value: Float): String = "%.3f".format(value)
    val input = buildString {
        append("v=").append(viewportWidthDp).append('x').append(viewportHeightDp)
        append(";safe=").append(f(safeTopDp)).append('/').append(f(safeBottomDp)).append('/').append(f(horizontalSafeInsetDp))
        append(";font=").append(f(fontScale))
        append(";inherited=").append(f(inheritedHeroWidthDp)).append('/').append(inheritedScrollRequired)
        append(";text=")
        if (textMetrics == null) {
            append("nominal")
        } else {
            append(textMetrics.source).append(':')
            append(f(textMetrics.ctaLabelAscentDp)).append(',').append(f(textMetrics.ctaLabelDescentDp))
            append(',').append(f(textMetrics.statNumberAscentDp)).append(',').append(f(textMetrics.statNumberDescentDp))
            append(',').append(f(textMetrics.statLabelAscentDp)).append(',').append(f(textMetrics.statLabelDescentDp))
            append(',').append(f(textMetrics.albumTitleAscentDp)).append(',').append(f(textMetrics.albumTitleDescentDp))
            append(',').append(f(textMetrics.allEntryAscentDp)).append(',').append(f(textMetrics.allEntryDescentDp))
            append(',').append(textMetrics.panelTextHeightsDp.joinToString("/") { f(it) })
        }
        append(";out=").append(f(heroWidthDp)).append(',').append(f(heroHeightDp))
        append(',').append(f(heroTopDp)).append(',').append(f(pagerCenterYDp))
        append(',').append(f(ctaTopDp)).append(',').append(f(albumRowBottomDp))
    }
    val digest = MessageDigest.getInstance("SHA-256").digest(input.toByteArray(Charsets.UTF_8))
    return digest.take(8).joinToString("") { "%02x".format(it.toInt() and 0xff) }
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