package com.yujian.ai.ui.home.aquaglass

import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.layout.layout
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.PlatformTextStyle
import androidx.compose.ui.text.TextLayoutResult
import androidx.compose.ui.text.TextMeasurer
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.Font
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.unit.TextUnit
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.yujian.ai.R
import kotlin.math.roundToInt

/**
 * Frozen V2.2 typography. Noto Sans CJK SC v2.004 Regular/Bold, official release, verified
 * (`name` family/version, 44,810 glyphs, covers 鳜 / kg / cm / all digits).
 *
 * Sizes are the frozen sp values at the 360 dp reference width. Fonts never shrink per digit and
 * never fall back to the system default silently.
 */
internal val AquaGlassFontFamily = FontFamily(
    Font(R.font.kf00_noto_sc_regular, FontWeight.Normal),
    Font(R.font.kf00_noto_sc_bold, FontWeight.Bold),
)

private val noFontPadding = PlatformTextStyle(includeFontPadding = false)

internal object AquaGlassType {
    private fun style(
        sizeSp: Float,
        weight: FontWeight,
        color: androidx.compose.ui.graphics.Color,
    ) = TextStyle(
        fontFamily = AquaGlassFontFamily,
        fontWeight = weight,
        fontSize = sizeSp.sp,
        color = color,
        platformStyle = noFontPadding,
        fontFeatureSettings = "tnum, lnum",
    )

    val statNumber = style(AquaGlassReference.STAT_NUMBER_SP, FontWeight.Bold, AquaGlassReference.STAT_NUMBER_COLOR)
    val statLabel = style(AquaGlassReference.STAT_LABEL_SP, FontWeight.Normal, AquaGlassReference.STAT_LABEL_COLOR)
    val albumTitle = style(AquaGlassReference.ALBUM_TITLE_SP, FontWeight.Bold, AquaGlassReference.ALBUM_TITLE_COLOR)
    val albumAll = style(AquaGlassReference.ALBUM_ALL_SP, FontWeight.Normal, AquaGlassReference.ALBUM_ALL_COLOR)
    val heroTitle = style(AquaGlassReference.HERO_TITLE_SP, FontWeight.Bold, AquaGlassReference.HERO_TITLE_COLOR)
    val heroMetric = style(AquaGlassReference.HERO_WEIGHT_SP, FontWeight.Bold, AquaGlassReference.HERO_METRIC_COLOR)
    val heroUnit = style(AquaGlassReference.HERO_UNIT_SP, FontWeight.Medium, AquaGlassReference.HERO_METRIC_COLOR)
    val heroSecondary = style(AquaGlassReference.HERO_SECONDARY_SP, FontWeight.Normal, AquaGlassReference.HERO_SECONDARY_COLOR)
    val heroLocation = style(AquaGlassReference.HERO_LOCATION_SP, FontWeight.Medium, AquaGlassReference.HERO_LOCATION_COLOR)
    val ctaLabel = style(AquaGlassReference.CTA_LABEL_SP, FontWeight.SemiBold, AquaGlassReference.CTA_LABEL_COLOR)
}

/**
 * Text placed by its real *ink baseline*.
 *
 * R1-03 fix: the previous version measured the string with an independent `TextMeasurer` but let the
 * inner `Text` wrap its own content width inside a `Box`, so `TextAlign.Center` aligned inside the
 * text's own width and the column looked left-shifted, while the ghost touch layer stayed where the
 * caller put it.
 *
 * Now the *same* constraints reach the real `Text` (exact [widthDp], `fillMaxWidth`), and the
 * baseline used for placement is the measurement of exactly those constraints — measurement and
 * draw can no longer disagree. The reported height is the real placeable height, so parents that
 * stack text no longer clip it.
 */
@Composable
internal fun BaselineText(
    text: String,
    style: TextStyle,
    baselineDp: Float,
    modifier: Modifier = Modifier,
    widthDp: Float? = null,
    textAlign: TextAlign = TextAlign.Start,
    maxLines: Int = 1,
    testTag: String? = null,
    numberScale: Float = 1f,
) {
    val density = LocalDensity.current
    val widthPx = widthDp?.takeIf { it > 0f }?.let { with(density) { it.dp.roundToPx() }.coerceAtLeast(1) }
    val measured = rememberBaseline(text, style, widthPx, maxLines)
    val baselinePx = measured.firstBaseline.takeIf { it.isFinite() && it > 0f } ?: 0f
    val targetPx = with(density) { baselineDp.dp.toPx() }
    val tagged = if (testTag != null) modifier.then(Modifier.aquaGlassTag(testTag)) else modifier
    Box(
        modifier = tagged.layout { measurable, constraints ->
            val exact = if (widthPx != null) {
                Constraints(minWidth = widthPx, maxWidth = widthPx, minHeight = 0, maxHeight = Constraints.Infinity)
            } else {
                constraints
            }
            val placeable = measurable.measure(exact)
            layout(placeable.width, placeable.height) {
                placeable.place(0, (targetPx - baselinePx).roundToInt())
            }
        },
    ) {
        Text(
            text = text,
            style = style,
            maxLines = maxLines,
            overflow = TextOverflow.Ellipsis,
            textAlign = textAlign,
            modifier = (if (widthPx != null) Modifier.fillMaxWidth() else Modifier).graphicsLayer {
                transformOrigin = androidx.compose.ui.graphics.TransformOrigin(.5f,.6f)
                scaleX=numberScale
                scaleY=numberScale
            },
        )
    }
}

/** [BaselineText] for spans: metric value and unit share one frozen baseline. */
@Composable
internal fun BaselineAnnotatedText(
    text: AnnotatedString,
    style: TextStyle,
    baselineDp: Float,
    modifier: Modifier = Modifier,
    widthDp: Float? = null,
    textAlign: TextAlign = TextAlign.Start,
    maxLines: Int = 1,
    testTag: String? = null,
) {
    val density = LocalDensity.current
    val widthPx = widthDp?.takeIf { it > 0f }?.let { with(density) { it.dp.roundToPx() }.coerceAtLeast(1) }
    val measured = rememberBaselineAnnotated(text, style, widthPx, maxLines)
    val baselinePx = measured.firstBaseline.takeIf { it.isFinite() && it > 0f } ?: 0f
    val targetPx = with(density) { baselineDp.dp.toPx() }
    val tagged = if (testTag != null) modifier.then(Modifier.aquaGlassTag(testTag)) else modifier
    Box(
        modifier = tagged.layout { measurable, constraints ->
            val exact = if (widthPx != null) {
                Constraints(minWidth = widthPx, maxWidth = widthPx, minHeight = 0, maxHeight = Constraints.Infinity)
            } else {
                constraints
            }
            val placeable = measurable.measure(exact)
            layout(placeable.width, placeable.height) {
                placeable.place(0, (targetPx - baselinePx).roundToInt())
            }
        },
    ) {
        Text(
            text = text,
            style = style,
            maxLines = maxLines,
            overflow = TextOverflow.Ellipsis,
            textAlign = textAlign,
            modifier = if (widthPx != null) Modifier.fillMaxWidth() else Modifier,
        )
    }
}

@Composable
private fun rememberBaseline(
    text: String,
    style: TextStyle,
    widthPx: Int?,
    maxLines: Int,
) = rememberTextMeasurement(text, style, widthPx, maxLines)

@Composable
private fun rememberBaselineAnnotated(
    text: AnnotatedString,
    style: TextStyle,
    widthPx: Int?,
    maxLines: Int,
) = rememberTextMeasurement(text, style, widthPx, maxLines)

@Composable
private fun rememberTextMeasurement(
    text: Any,
    style: TextStyle,
    widthPx: Int?,
    maxLines: Int,
) = run {
    val measurer = rememberTextMeasurer(cacheSize = 32)
    val annotated = text as? AnnotatedString ?: AnnotatedString(text.toString())
    remember(annotated, style, widthPx, maxLines) {
        measurer.measure(
            text = annotated,
            style = style,
            overflow = TextOverflow.Ellipsis,
            maxLines = maxLines,
            constraints = if (widthPx != null) {
                Constraints(minWidth = widthPx, maxWidth = widthPx)
            } else {
                Constraints()
            },
        )
    }
}

/** Small helper so call sites can pass a sp size that came from the contract, not a magic number. */
internal fun TextStyle.withSize(size: TextUnit): TextStyle = copy(fontSize = size)

/**
 * R3-02: measures the real production strings with the same `TextMeasurer` and the same style /
 * width constraints the drawing pass uses, then reports dp values to the layout solver.
 *
 * This is the "real measurement" input the contract requires: every value below comes from an
 * actual text layout at the real fontScale, never from a nominal line-height constant. The solver
 * consumes it to size the capture block, the statistics block and the album row, so a 1.3x or 2.0x
 * font scale can no longer overflow a container solved at 1.0x.
 */
internal fun measureAquaGlassTextMetrics(
    measurer: TextMeasurer,
    density: androidx.compose.ui.unit.Density,
    viewportWidthDp: Float,
    ctaLabelText: String = AquaGlassReference.CTA_LABEL,
    statNumberText: String = "999",
    statLabelText: String = AquaGlassReference.STAT_LABEL_CATCHES,
    albumTitleText: String = AquaGlassReference.ALBUM_TITLE,
    allEntryText: String = AquaGlassReference.ALBUM_ALL_LABEL + AquaGlassReference.CHEVRON,
    panelTexts: List<Pair<String, TextStyle>> = emptyList(),
    panelTextWidthDp: Float = 0f,
): AquaGlassTextMetrics {
    fun layoutOf(text: String, style: TextStyle, widthDp: Float?): TextLayoutResult {
        val widthPx = widthDp?.takeIf { it > 0f }?.let { with(density) { it.dp.roundToPx() }.coerceAtLeast(1) }
        return measurer.measure(
            text = AnnotatedString(text),
            style = style,
            overflow = TextOverflow.Ellipsis,
            maxLines = 1,
            constraints = if (widthPx != null) {
                Constraints(minWidth = widthPx, maxWidth = widthPx)
            } else {
                Constraints()
            },
        )
    }
    fun Float.toDpValue(): Float = with(density) { this@toDpValue.toDp().value }

    val cta = layoutOf(ctaLabelText, AquaGlassType.ctaLabel, null)
    val statNumber = layoutOf(statNumberText, AquaGlassType.statNumber, null)
    val statLabel = layoutOf(statLabelText, AquaGlassType.statLabel, null)
    val albumTitle = layoutOf(albumTitleText, AquaGlassType.albumTitle, null)
    val allEntry = layoutOf(allEntryText, AquaGlassType.albumAll, null)
    val panelHeights = panelTexts.map { (text, style) ->
        layoutOf(text, style, panelTextWidthDp.takeIf { it > 0f }).size.height.toFloat().toDpValue()
    }
    return AquaGlassTextMetrics(
        ctaLabelAscentDp = cta.firstBaseline.toDpValue(),
        ctaLabelDescentDp = (cta.size.height - cta.lastBaseline).toDpValue(),
        statNumberAscentDp = statNumber.firstBaseline.toDpValue(),
        statNumberDescentDp = (statNumber.size.height - statNumber.lastBaseline).toDpValue(),
        statLabelAscentDp = statLabel.firstBaseline.toDpValue(),
        statLabelDescentDp = (statLabel.size.height - statLabel.lastBaseline).toDpValue(),
        albumTitleAscentDp = albumTitle.firstBaseline.toDpValue(),
        albumTitleDescentDp = (albumTitle.size.height - albumTitle.lastBaseline).toDpValue(),
        allEntryAscentDp = allEntry.firstBaseline.toDpValue(),
        allEntryDescentDp = (allEntry.size.height - allEntry.lastBaseline).toDpValue(),
        panelTextHeightsDp = panelHeights,
        source = "measured:${viewportWidthDp}",
    )
}

private fun Modifier.aquaGlassTag(tag: String): Modifier = this.testTag(tag)
