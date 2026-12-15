package com.yujian.ai.ui.home.aquaglass

import androidx.compose.foundation.layout.Box
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.layout.layout
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.PlatformTextStyle
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.Font
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.unit.TextUnit
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.yujian.ai.R

/**
 * Frozen V2.2 typography. Noto Sans CJK SC v2.004 Regular/Bold, official release, verified
 * (`name` family/version, 44,810 glyphs, covers 鳜 / kg / cm / all digits).
 *
 * Sizes are the frozen sp values at the 360 dp reference width. Fonts never shrink per digit and
 * never fall back to the system default silently: if the bundled family were missing the screen
 * would render the platform font, which the delivery report must disclose, so the family is a
 * hard requirement of this module.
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
    val heroUnit = style(AquaGlassReference.HERO_UNIT_SP, FontWeight.Bold, AquaGlassReference.HERO_METRIC_COLOR)
    val heroSecondary = style(AquaGlassReference.HERO_SECONDARY_SP, FontWeight.Normal, AquaGlassReference.HERO_SECONDARY_COLOR)
    val heroLocation = style(AquaGlassReference.HERO_LOCATION_SP, FontWeight.Normal, AquaGlassReference.HERO_LOCATION_COLOR)
    val ctaLabel = style(AquaGlassReference.CTA_LABEL_SP, FontWeight.Bold, AquaGlassReference.CTA_LABEL_COLOR)
}

/**
 * Text whose *ink baseline* lands exactly on [baselineDp] measured from the parent's top edge.
 *
 * The contract freezes baselines (412 / 458 / 588 / 580 / 1229 / 1297 / 1337 / 1731 reference px),
 * so every frozen string is placed by baseline instead of by a guessed padding. The offset is taken
 * from the real Compose measurement, which is what `Responsive.md` requires.
 */
@Composable
internal fun BaselineText(
    text: String,
    style: TextStyle,
    baselineDp: Float,
    modifier: Modifier = Modifier,
    maxWidthDp: Float? = null,
    textAlign: androidx.compose.ui.text.style.TextAlign = androidx.compose.ui.text.style.TextAlign.Start,
    maxLines: Int = 1,
) {
    val density = LocalDensity.current
    val measurer = rememberTextMeasurer(cacheSize = 16)
    val widthPx = maxWidthDp?.let { with(density) { it.dp.roundToPx() } }
    val measured = remember(text, style, widthPx) {
        measurer.measure(
            text = text,
            style = style,
            overflow = TextOverflow.Ellipsis,
            maxLines = maxLines,
            constraints = Constraints(maxWidth = widthPx ?: Constraints.Infinity),
        )
    }
    val baselinePx = measured.firstBaseline.takeIf { it.isFinite() && it > 0f } ?: 0f
    val targetPx = with(density) { baselineDp.dp.toPx() }
    Box(
        modifier = modifier.layout { measurable, constraints ->
            val placeable = measurable.measure(constraints)
            layout(placeable.width, placeable.height) {
                placeable.place(0, (targetPx - baselinePx).toInt())
            }
        },
    ) {
        Text(
            text = text,
            style = style,
            maxLines = maxLines,
            overflow = TextOverflow.Ellipsis,
            textAlign = textAlign,
        )
    }
}

/** [BaselineText] for spans: the metric value and its unit share one frozen baseline (1297 px). */
@Composable
internal fun BaselineAnnotatedText(
    text: androidx.compose.ui.text.AnnotatedString,
    style: TextStyle,
    baselineDp: Float,
    modifier: Modifier = Modifier,
    maxWidthDp: Float? = null,
    maxLines: Int = 1,
) {
    val density = LocalDensity.current
    val measurer = rememberTextMeasurer(cacheSize = 8)
    val widthPx = maxWidthDp?.let { with(density) { it.dp.roundToPx() } }
    val measured = remember(text, style, widthPx) {
        measurer.measure(
            text = text,
            style = style,
            overflow = TextOverflow.Ellipsis,
            maxLines = maxLines,
            constraints = Constraints(maxWidth = widthPx ?: Constraints.Infinity),
        )
    }
    val baselinePx = measured.firstBaseline.takeIf { it.isFinite() && it > 0f } ?: 0f
    val targetPx = with(density) { baselineDp.dp.toPx() }
    Box(
        modifier = modifier.layout { measurable, constraints ->
            val placeable = measurable.measure(constraints)
            layout(placeable.width, placeable.height) {
                placeable.place(0, (targetPx - baselinePx).toInt())
            }
        },
    ) {
        Text(text = text, style = style, maxLines = maxLines, overflow = TextOverflow.Ellipsis)
    }
}

/** Small helper so call sites can pass a sp size that came from the contract, not a magic number. */
internal fun TextStyle.withSize(size: TextUnit): TextStyle = copy(fontSize = size)