package com.yujian.ai.ui.recognition.v3

import android.graphics.Paint
import android.graphics.RectF
import android.graphics.Typeface
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.asComposePath
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.clipPath
import androidx.compose.ui.graphics.drawscope.clipRect
import androidx.compose.ui.graphics.drawscope.rotate
import androidx.compose.ui.graphics.drawscope.withTransform
import kotlin.math.cos
import kotlin.math.sin
import kotlin.random.Random

/** V1.1 receipts: which water model actually ran, and how many spray pieces were issued. */
internal object V32WaterReceipt {
    @Volatile
    var mode: String = "NONE"

    @Volatile
    var confettiPieces: Int = 0

    @Volatile
    var confettiIssued: Boolean = false

    /** K11: the landing geometry is logged once, on the frame the card actually reaches the page. */
    @Volatile
    var handoffLogged: Boolean = false

    fun reset() {
        mode = "NONE"
        confettiPieces = 0
        confettiIssued = false
        handoffLogged = false
    }
}

/** V3.2 palette. Named once so the overlay, the shutter and the ink can never drift apart. */
internal object V32Palette {
    val glassCore = Color(0xFFF4FFFC)
    val glassEdge = Color(0xFFBFE6DF)
    val glassDeep = Color(0xFF7FBFB6)
    val gold = Color(0xFFE4C39B)
    val goldBright = Color(0xFFFFE6BE)
    val waterLight = Color(0xFFF0FFF9)
    val waterCyan = Color(0xFF9FE3D6)
    val inkCore = Color(0xFF0B1F1C)
    val inkMid = Color(0xFF163832)
    val inkSoft = Color(0xFF24564D)
    val confettiMint = Color(0xFFBFEAD9)
    val confettiWater = Color(0xFF9AD8D0)
    val confettiGold = Color(0xFFE9CB97)
}

/**
 * The crystal shutter (K02–K08) and its disassembly (K09).
 *
 * One icon for the whole reveal: it breathes inside a real water surface (refraction, crest, trough
 * and contact shadow), and at K09 it comes apart into glass shards that travel along an arc toward
 * the ink centre. The old stroked water rings of V1.0 no longer exist on this path.
 */
internal fun DrawScope.drawCrystalShutter(
    center: Offset,
    radius: Float,
    phase: Float,
    breakProgress: Float,
    inkCenter: Offset,
    water: WaterRelief.Spec? = null,
    scene: android.graphics.Bitmap? = null,
    sceneScaleX: Float = 1f,
    sceneScaleY: Float = 1f,
    sceneOffsetX: Float = 0f,
    sceneOffsetY: Float = 0f,
    hideGlass: Boolean = false,
) {
    if (breakProgress >= 0.999f) return
    val idle = (1f - breakProgress).coerceIn(0f, 1f)

    // V1.1 §3.1: the two flat stroked ellipses are gone. The button now sits in a real water
    // surface: the local background is refracted, the near crest lifts and the back side drops
    // into a teal trough. Nothing here restarts per stage, so the water never pulses.
    var reliefMode = "VECTOR"
    if (water != null) {
        val window = water.window(extraShadow = radius * 0.35f)
        val drawn = WaterRelief.draw(
            scope = this,
            spec = water,
            scene = scene,
            window = window,
            sceneScaleX = sceneScaleX,
            sceneScaleY = sceneScaleY,
            sceneOffsetX = sceneOffsetX,
            sceneOffsetY = sceneOffsetY,
        )
        if (drawn) {
            reliefMode = "SHADER"
        } else {
            drawWaterReliefVector(water, window)
        }
    }
    // Contact shadow: the glass displaces the water, so the near side must read darker.
    drawWaterContactShadow(center = center, radius = radius, alpha = idle)
    V32WaterReceipt.mode = reliefMode
    if (phase < 0f) return

    // Glass halo.
    if (!hideGlass) {
    drawCircle(
        brush = Brush.radialGradient(
            listOf(
                V32Palette.waterLight.copy(alpha = 0.28f * idle),
                Color.Transparent,
            ),
            center = center,
            radius = radius * 1.65f,
        ),
        radius = radius * 1.65f,
        center = center,
    )

    val coreR = radius * (1f - 0.55f * easeInOutCubic(breakProgress))
    if (coreR > 0.5f) {
        drawCircle(
            brush = Brush.radialGradient(
                listOf(
                    V32Palette.glassCore,
                    V32Palette.glassEdge,
                    V32Palette.glassDeep.copy(alpha = 0.92f),
                ),
                center = center - Offset(coreR * 0.18f, coreR * 0.22f),
                radius = coreR * 1.35f,
            ),
            radius = coreR,
            center = center,
            alpha = 0.94f * idle + 0.06f,
        )
        drawCircle(
            color = V32Palette.gold.copy(alpha = 0.55f * idle),
            radius = coreR,
            center = center,
            style = Stroke(width = coreR * 0.06f),
        )
        // Rotating refraction band inside the glass: a thin lensing streak.
        rotate(degrees = 20f * sin(phase * 6.2831853f), pivot = center) {
            drawRoundRect(
                brush = Brush.verticalGradient(
                    listOf(Color.Transparent, V32Palette.waterLight.copy(alpha = 0.34f * idle), Color.Transparent),
                    startY = center.y - coreR,
                    endY = center.y + coreR,
                ),
                topLeft = Offset(center.x - coreR * 0.92f, center.y - coreR * 0.34f),
                size = Size(coreR * 1.84f, coreR * 0.68f),
                cornerRadius = androidx.compose.ui.geometry.CornerRadius(coreR * 0.34f),
            )
        }
        drawCameraGlyph(center, coreR, idle)
        // V1.1 §3.1 阳光: one warm patch plus one weaker champagne streak inside the ring band,
        // never a spinning highlight and never a full-screen breath.
        if (water != null) {
            drawWaterSunFleck(
                center = center,
                radius = radius * 1.5f,
                activeMs = water.ageMs,
                alpha = idle * (1f - breakProgress * 2f).coerceIn(0f, 1f),
            )
        }
    }
    } // evidence mode: water + shadow only, no glass and no icon

    if (breakProgress > 0f) {
        drawShutterShards(center, radius, breakProgress, inkCenter)
    }
}

/** Gold camera mark: body, lens, flash. Simple, readable at 80dp. */
private fun DrawScope.drawCameraGlyph(center: Offset, coreR: Float, alpha: Float) {
    if (alpha <= 0.02f) return
    val bodyW = coreR * 0.96f
    val bodyH = coreR * 0.62f
    val gold = V32Palette.goldBright.copy(alpha = 0.92f * alpha)
    drawRoundRect(
        color = gold,
        topLeft = Offset(center.x - bodyW / 2f, center.y - bodyH / 2f + coreR * 0.06f),
        size = Size(bodyW, bodyH),
        cornerRadius = androidx.compose.ui.geometry.CornerRadius(coreR * 0.14f),
        style = Stroke(width = coreR * 0.055f),
    )
    drawCircle(
        color = gold,
        radius = coreR * 0.19f,
        center = center + Offset(0f, coreR * 0.06f),
        style = Stroke(width = coreR * 0.05f),
    )
    drawRoundRect(
        color = gold,
        topLeft = Offset(center.x + bodyW * 0.16f, center.y - bodyH / 2f - coreR * 0.03f),
        size = Size(bodyW * 0.22f, coreR * 0.08f),
        cornerRadius = androidx.compose.ui.geometry.CornerRadius(coreR * 0.04f),
    )
}

/**
 * K09: the only icon comes apart. Wedge shards start on the glass core, then climb along an arc
 * toward the ink centre while the core shrinks; the mid frames really do show broken shell pieces.
 */
private fun DrawScope.drawShutterShards(
    center: Offset,
    radius: Float,
    progress: Float,
    inkCenter: Offset,
) {
    val p = progress.coerceIn(0f, 1f)
    val fade = (1f - p) * (1f - p * 0.2f)
    val shardCount = 7
    for (i in 0 until shardCount) {
        val angle = (i.toFloat() / shardCount.toFloat()) * 360f + 12f
        val rad = Math.toRadians(angle.toDouble())
        val dir = Offset(cos(rad).toFloat(), sin(rad).toFloat())
        val ease = easeOutCubic(((p - i * 0.03f) / 0.9f).coerceIn(0f, 1f))
        val travel = radius * (0.9f + 0.55f * i)
        val towardInk = (inkCenter - center) * (0.55f * ease)
        val shardCenter = center + dir * (travel * ease) + towardInk
        val w = radius * (0.52f - 0.16f * ease)
        val h = radius * (0.46f - 0.18f * ease)
        val shard = Path().apply {
            moveTo(-w * 0.5f, -h * 0.5f)
            lineTo(w * 0.42f, -h * 0.34f)
            lineTo(w * 0.5f, h * 0.22f)
            lineTo(-w * 0.28f, h * 0.5f)
            close()
        }
        withTransform({
            translate(shardCenter.x, shardCenter.y)
            rotate(degrees = angle + ease * 150f, pivot = Offset.Zero)
        }) {
            clipPath(shard) {
                drawRect(
                    brush = Brush.linearGradient(
                        listOf(
                            V32Palette.glassCore.copy(alpha = 0.92f * fade),
                            V32Palette.glassEdge.copy(alpha = 0.85f * fade),
                            V32Palette.glassDeep.copy(alpha = 0.55f * fade),
                        ),
                        start = Offset(-w * 0.5f, -h * 0.5f),
                        end = Offset(w * 0.5f, h * 0.5f),
                    ),
                    topLeft = Offset(-w, -h),
                    size = Size(w * 2f, h * 2f),
                )
            }
            drawPath(
                path = shard,
                color = V32Palette.gold.copy(alpha = 0.55f * fade),
                style = Stroke(width = radius * 0.03f, cap = StrokeCap.Round),
            )
        }
        // Gold sparks that ride the same arc toward the glyph.
        if (ease in 0.05f..0.99f) {
            drawCircle(
                color = V32Palette.goldBright.copy(alpha = 0.7f * fade),
                radius = radius * 0.035f * (1f - ease * 0.5f),
                center = shardCenter,
            )
        }
    }
}

/** One brush glyph: a real font outline, normalized to a unit-height box. */
internal class InkGlyph(
    val path: Path,
    /** Width relative to height, so the two characters keep their true proportions. */
    val widthRatio: Float,
)

internal object InkGlyphFactory {
    private var cachedKey: String? = null
    private var cached: List<InkGlyph> = emptyList()

    fun glyphs(text: String, typeface: Typeface): List<InkGlyph> {
        if (text.isEmpty()) return emptyList()
        val key = "$text|${typeface.hashCode()}"
        if (key == cachedKey) return cached
        val paint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            this.typeface = typeface
            textSize = 512f
            letterSpacing = 0.02f
        }
        val out = ArrayList<InkGlyph>(text.length)
        for (ch in text) {
            if (ch.isWhitespace()) continue
            val native = android.graphics.Path()
            paint.getTextPath(ch.toString(), 0, 1, 0f, 0f, native)
            if (native.isEmpty) continue
            val bounds = RectF()
            native.computeBounds(bounds, true)
            if (bounds.width() <= 0f || bounds.height() <= 0f) continue
            val matrix = android.graphics.Matrix()
            matrix.postTranslate(-bounds.left, -bounds.top)
            matrix.postScale(1f / bounds.height(), 1f / bounds.height())
            native.transform(matrix)
            out += InkGlyph(native.asComposePath(), bounds.width() / bounds.height())
        }
        cachedKey = key
        cached = out
        return out
    }

    /** Asset path of the real brush typeface; fall back to the platform serif face. */
    fun typeface(assets: android.content.res.AssetManager?): Typeface {
        val fromAsset = runCatching {
            if (assets != null) Typeface.createFromAsset(assets, "fonts/MaShanZheng-Regular.ttf") else null
        }.getOrNull()
        return fromAsset ?: Typeface.create(Typeface.SERIF, Typeface.BOLD) ?: Typeface.DEFAULT_BOLD
    }
}

/**
 * K10: the water-glass icon has just dissolved, the name is written by brush.
 *
 * Each glyph is filled in reading order. The reveal is clipped per glyph so the ink really flows
 * across the paper instead of a whole word fading in; a hairline of champagne sits on the finished
 * stroke, and light dry-brush gaps keep it from reading as a vector logo.
 */
internal fun DrawScope.drawInkName(
    glyphs: List<InkGlyph>,
    centerX: Float,
    baselineY: Float,
    glyphHeight: Float,
    spacingRatio: Float,
    inkProgress: Float,
    alpha: Float,
    haloAlpha: Float = 0f,
) {
    if (glyphs.isEmpty() || alpha <= 0.01f || glyphHeight <= 1f) return
    val totalWidth = glyphs.sumOf { (it.widthRatio * glyphHeight).toDouble() }.toFloat() +
        spacingRatio * glyphHeight * (glyphs.size - 1).coerceAtLeast(0)
    var cursor = centerX - totalWidth / 2f
    val seed = 20260820
    var index = 0
    for (glyph in glyphs) {
        val w = glyph.widthRatio * glyphHeight
        val windowStart = index.toFloat() / glyphs.size.toFloat() * 0.45f
        val window = 0.62f
        val local = ((inkProgress - windowStart) / window).coerceIn(0f, 1f)
        val top = baselineY - glyphHeight
        if (local > 0f) {
            withTransform({
                translate(cursor, top)
                scale(glyphHeight, glyphHeight, pivot = Offset.Zero)
            }) {
                clipRect(right = w / glyphHeight * local) {
                    // Readability halo (V1.1 §3.1 "墨字可读性"): while the name crosses the photo on
                    // its way to the title box it would otherwise be dark ink on a dark bag. The halo
                    // is a soft light rim behind the very same path, driven by the caller so it is
                    // gone again by the time the name sits on the mint title box.
                    if (haloAlpha > 0.01f) {
                        drawPath(
                            path = glyph.path,
                            color = Color.White.copy(alpha = 0.30f * alpha * haloAlpha),
                            style = Stroke(width = 0.085f, cap = StrokeCap.Round,
                                join = StrokeJoin.Round, miter = 6f,
                                pathEffect = PathEffect.cornerPathEffect(0.03f)),
                        )
                        drawPath(
                            path = glyph.path,
                            color = Color.White.copy(alpha = 0.55f * alpha * haloAlpha),
                            style = Stroke(width = 0.030f, cap = StrokeCap.Round,
                                join = StrokeJoin.Round, miter = 6f,
                                pathEffect = PathEffect.cornerPathEffect(0.02f)),
                        )
                    }
                    drawPath(
                        path = glyph.path,
                        brush = Brush.verticalGradient(
                            listOf(
                                V32Palette.inkCore.copy(alpha = alpha),
                                V32Palette.inkMid.copy(alpha = alpha),
                                V32Palette.inkSoft.copy(alpha = alpha * 0.92f),
                            ),
                            startY = 0f,
                            endY = 1f,
                        ),
                    )
                    // Dry-brush gaps: light water tones cut by the glyph itself.
                    val rnd = Random(seed + index)
                    clipPath(glyph.path) {
                        repeat(4) {
                            val y = rnd.nextFloat()
                            drawRect(
                                color = V32Palette.confettiMint.copy(alpha = 0.10f * alpha),
                                topLeft = Offset(-0.1f, y),
                                size = Size(1.2f, 0.012f + rnd.nextFloat() * 0.010f),
                            )
                        }
                    }
                }
                if (local >= 1f) {
                    drawPath(
                        path = glyph.path,
                        color = V32Palette.gold.copy(alpha = 0.32f * alpha),
                        style = Stroke(width = 0.012f, cap = StrokeCap.Round,
                            pathEffect = PathEffect.cornerPathEffect(0.02f)),
                    )
                }
            }
            // Wet edge: the leading tip of the current glyph.
            if (local > 0.05f && local < 1f) {
                drawCircle(
                    color = V32Palette.inkMid.copy(alpha = 0.55f * alpha * (1f - local)),
                    radius = glyphHeight * 0.018f,
                    center = Offset(cursor + w * local, top + glyphHeight * 0.55f),
                )
            }
        }
        cursor += w + spacingRatio * glyphHeight
        index++
    }
}

/**
 * Fallback burst used only when the 鳞光 atlas cannot be loaded: keeps a readable celebration
 * instead of silently showing nothing. The production path is [CatchSpray] (120 pieces).
 */
internal fun DrawScope.drawConfettiFallback(
    progress: Float,
    area: Rect,
    glyphBand: Rect,
    seed: Int,
    density: Float = 1f,
) {
    if (progress <= 0f || progress >= 1f) return
    val rnd = Random(seed)
    val count = (16 * density).toInt().coerceIn(12, 20)
    val fade = when {
        progress < 0.12f -> progress / 0.12f
        progress > 0.72f -> (1f - progress) / 0.28f
        else -> 1f
    }.coerceIn(0f, 1f)
    repeat(count) {
        val colors = listOf(
            V32Palette.confettiMint,
            V32Palette.confettiWater,
            V32Palette.confettiGold,
        )
        val color = colors[it % 3]
        val startX = area.left + rnd.nextFloat() * area.width
        val startY = area.top + rnd.nextFloat() * area.height * 0.30f
        val drift = (rnd.nextFloat() - 0.2f) * area.width * 0.16f
        val fall = area.height * (0.30f + rnd.nextFloat() * 0.28f)
        val t = progress
        val x = startX + drift * t + sin((t * 3.1f + it) * 2.2f) * area.width * 0.012f
        val y = startY + fall * easeInOutCubic(t)
        val size = 3.2f + rnd.nextFloat() * 5.4f
        // Never over the name band or over the fish eye region.
        val blocked = (x > glyphBand.left && x < glyphBand.right && y > glyphBand.top && y < glyphBand.bottom) ||
            (x > area.center.x - area.width * 0.10f && x < area.center.x + area.width * 0.10f &&
                y > area.center.y - area.height * 0.06f && y < area.center.y + area.height * 0.06f)
        if (blocked) return@repeat
        rotate(degrees = (it * 37f + t * 240f) % 360f, pivot = Offset(x, y)) {
            drawRoundRect(
                color = color.copy(alpha = 0.88f * fade),
                topLeft = Offset(x - size / 2f, y - size * 0.32f),
                size = Size(size * 1.5f, size * 0.62f),
                cornerRadius = androidx.compose.ui.geometry.CornerRadius(size * 0.3f),
            )
        }
    }
}

internal fun easeInOutCubic(p: Float): Float {
    val x = p.coerceIn(0f, 1f)
    return if (x < 0.5f) 4f * x * x * x else 1f - (-2f * x + 2f).let { it * it * it } / 2f
}

internal fun easeOutCubic(p: Float): Float {
    val x = p.coerceIn(0f, 1f)
    val inv = 1f - x
    return 1f - inv * inv * inv
}

@Suppress("unused")
internal fun DrawScope.strokeSoft(color: Color, path: Path, width: Float) {
    drawPath(path, SolidColor(color), style = Stroke(width = width, cap = StrokeCap.Round))
}
