package com.yujian.ai.ui.recognition.v3

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.width
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.withTransform
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp

internal fun inkAspect(glyphs: List<InkGlyph>): Float {
    if (glyphs.isEmpty()) return 1f
    val spacing = if (glyphs.size >= 3) .03f else .06f
    return (glyphs.sumOf { it.widthRatio.toDouble() }.toFloat() +
        spacing * (glyphs.size - 1)).coerceAtLeast(.5f)
}

@Composable
internal fun rememberTitleGlyphs(text: String): List<InkGlyph> {
    val assets = LocalContext.current.applicationContext.assets
    val typeface = remember(assets) { InkGlyphFactory.typeface(assets) }
    return remember(text, typeface) { InkGlyphFactory.glyphs(text.trim(), typeface) }
}

/**
 * KF00 V2.3 B07 / B10 / B14 — Shared calligraphic brush title renderer.
 *
 * Uses the exact same bundled `fonts/MaShanZheng-Regular.ttf` outline factory (`InkGlyphFactory`)
 * as the K09→K10 reveal so Reveal → Result → Detail never switch to plain system sans `Text`.
 */
@Composable
fun InkSpeciesTitle(
    text: String,
    height: Dp = 34.dp,
    modifier: Modifier = Modifier,
    topColor: Color = Color(0xFF082E3B),
    bottomColor: Color = Color(0xFF07495B),
    rimColor: Color = Color(0xFFE4C39B),
    rimAlpha: Float = 0.12f,
    maxWidthDp: Float? = null,
    alpha: Float = 1f,
) {
    val density = LocalDensity.current
    val glyphs = rememberTitleGlyphs(text)
    val spacingRatio = if (glyphs.size >= 3) 0.03f else 0.06f
    val totalAspect = remember(glyphs) { inkAspect(glyphs) }
    val rawWidthDp = height.value * totalAspect
    val resolvedHeightDp = if (maxWidthDp != null && rawWidthDp > maxWidthDp && totalAspect > 0f) {
        (maxWidthDp / totalAspect).coerceAtLeast(0f)
    } else {
        height.value
    }
    val resolvedWidthDp = resolvedHeightDp * totalAspect

    Canvas(
        modifier = modifier
            .width(resolvedWidthDp.dp)
            .height(resolvedHeightDp.dp)
            .semantics { contentDescription = text },
    ) {
        if (glyphs.isEmpty() || alpha <= 0.01f) return@Canvas
        val gH = minOf(size.height, size.width / totalAspect)
        if (gH <= 0f) return@Canvas
        val totalW = glyphs.sumOf { (it.widthRatio * gH).toDouble() }.toFloat() +
            spacingRatio * gH * (glyphs.size - 1).coerceAtLeast(0)
        var cursorX = (size.width - totalW) * 0.5f
        val strokePx = (0.38f * density.density) / gH.coerceAtLeast(1f)
        for (glyph in glyphs) {
            val gw = glyph.widthRatio * gH
            withTransform({
                translate(cursorX, (size.height - gH) / 2f)
                scale(gH, gH, pivot = Offset.Zero)
            }) {
                drawPath(
                    path = glyph.path,
                    brush = Brush.verticalGradient(
                        listOf(topColor.copy(alpha = alpha), bottomColor.copy(alpha = alpha)),
                        startY = 0f,
                        endY = 1f,
                    ),
                )
                if (rimAlpha > 0.01f) {
                    drawPath(
                        path = glyph.path,
                        color = rimColor.copy(alpha = rimAlpha * alpha),
                        style = Stroke(width = strokePx, cap = StrokeCap.Round, join = StrokeJoin.Round),
                    )
                }
            }
            cursorX += gw + spacingRatio * gH
        }
    }
}
