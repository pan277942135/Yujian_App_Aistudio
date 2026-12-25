package com.yujian.ai.ui.recognition.v3

import com.yujian.ai.ui.designsystem.components.R212CrystalClock
import com.yujian.ai.ui.designsystem.components.YuJianCaptureButtonAssets
import com.yujian.ai.ui.designsystem.components.drawR212CrystalHighlights
import com.yujian.ai.ui.home.drawR24FineRipple
import kotlin.math.roundToInt

import androidx.compose.ui.graphics.drawscope.scale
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
import androidx.compose.ui.graphics.drawscope.drawIntoCanvas
import androidx.compose.ui.graphics.drawscope.rotate
import androidx.compose.ui.graphics.drawscope.withTransform
import androidx.compose.ui.graphics.nativeCanvas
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
    val inkCore = Color(0xFF082E3B)
    val inkMid = Color(0xFF07495B)
    val inkSoft = Color(0xFF146778)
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
    rScaledMs: Float,
    inkCenter: Offset,
    inkWidth: Float = radius * 3.8f,
    inkHeight: Float = radius * 1.4f,
    shutterImage: androidx.compose.ui.graphics.ImageBitmap? = null,
    shardSamples: List<ShutterParticleSample> = emptyList(),
    water: WaterRelief.Spec? = null,
    scene: android.graphics.Bitmap? = null,
    sceneScaleX: Float = 1f,
    sceneScaleY: Float = 1f,
    sceneOffsetX: Float = 0f,
    sceneOffsetY: Float = 0f,
    hideGlass: Boolean = false,
    shine: Float = 1f,
    fineRipple: com.yujian.ai.ui.home.R24FineRipple.Sample? = null,
) {
    if (rScaledMs >= 360f) return
    val breakProgress = (rScaledMs / 360f).coerceIn(0f, 1f)
    val idle = (1f - v32Smooth(170f, 300f, rScaledMs)).coerceIn(0f, 1f)
    val waterFade = (1f - v32Smooth(0f, 180f, rScaledMs)).coerceIn(0f, 1f)

    // R255-04 / R255-05: Render only frozen R24 transparent thin water slopes (no WaterRelief
    // thick ellipse or rectangular RuntimeShader window behind the crystal shutter).
    if (fineRipple != null && waterFade > 0.01f) {
        val faded = if (waterFade < 0.999f) {
            fineRipple.copy(rings = fineRipple.rings.map { it.copy(light = it.light * waterFade) })
        } else fineRipple
        with(this) {
            drawR24FineRipple(
                center = center,
                diameterPx = radius * 2f,
                sample = faded,
            )
        }
    }
    drawWaterContactShadow(center = center, radius = radius, alpha = idle)
    V32WaterReceipt.mode = if (fineRipple != null) "R24_FINE_RIPPLE" else "NONE"
    if (phase < 0f) return

    // Only the physical camera press changes the diameter. Gallery keeps the measured shell.
    if (!hideGlass && rScaledMs < 300f && idle > 0.01f) {
        val scaleFactor = com.yujian.ai.ui.home.CaptureNavigationTransition.run {
            pressedAt?.let { pressScale(android.os.SystemClock.uptimeMillis() - it) } ?: 1f
        }
        val diam = radius * 2f * scaleFactor
        val crystalTimeSec = R212CrystalClock.seconds()
        val drawShell: DrawScope.() -> Unit = {
            if (shutterImage != null) {
                drawImage(
                    image = shutterImage,
                    srcOffset = androidx.compose.ui.unit.IntOffset.Zero,
                    srcSize = androidx.compose.ui.unit.IntSize(shutterImage.width, shutterImage.height),
                    dstOffset = androidx.compose.ui.unit.IntOffset(
                        (center.x - diam * 0.5f).roundToInt(),
                        (center.y - diam * 0.5f).roundToInt(),
                    ),
                    dstSize = androidx.compose.ui.unit.IntSize(diam.roundToInt().coerceAtLeast(1), diam.roundToInt().coerceAtLeast(1)),
                    alpha = idle,
                )
            } else {
                // Only used if resource decode failed; keeps exact optical radius & palette.
                drawCircle(
                    brush = Brush.radialGradient(
                        listOf(V32Palette.glassCore, V32Palette.glassEdge, V32Palette.glassDeep.copy(alpha = 0.9f)),
                        center = center - Offset(radius * 0.16f, radius * 0.18f),
                        radius = radius * 1.2f,
                    ),
                    radius = radius,
                    center = center,
                    alpha = idle,
                )
            }
            // V8 R21.2: exact continuous annulus highlights (48 <= r <= 97) inside the same
            // layer as the shell so K09 shatter apertures punch out both cleanly.
            drawR212CrystalHighlights(
                center = center,
                boxDiameter = diam,
                timeSec = crystalTimeSec,
                alpha = idle,
                shine = shine,
            )
            if (water != null) {
                drawWaterSunFleck(
                    center = center,
                    radius = radius * 1.4f,
                    activeMs = water.ageMs,
                    alpha = idle * shine,
                )
            }
        }
        if (com.yujian.ai.recognition.ui.BuildConfig.R161_REVEAL && rScaledMs > 0f) {
            // Isolate Clear from the water and the camera image. Convert the
            // 256-unit mask directly into the measured optical disc.
            val canvas = drawContext.canvas.nativeCanvas
            val layer = canvas.saveLayer(center.x - diam, center.y - diam,
                center.x + diam, center.y + diam, null)
            try {
                drawShell()
                for (sample in shardSamples) {
                    val z = v32Smooth(sample.birth - 12f, sample.birth + 70f, rScaledMs)
                    if (z <= 0f) continue
                    drawCircle(Color.Black, z * (12f + 2f * sample.sizeScale) * radius / 128f,
                        center + Offset(sample.ux, sample.uy) * radius,
                        blendMode = androidx.compose.ui.graphics.BlendMode.Clear)
                }
            } finally {
                canvas.restoreToCount(layer)
            }
        } else if (!com.yujian.ai.recognition.ui.BuildConfig.R161_REVEAL && rScaledMs > 30f) {
            val sectors = 56
            val cutFraction = v32Smooth(30f, 300f, rScaledMs)
            val keepPath = Path().apply {
                for (i in 0 until sectors) {
                    val threshold = ((i * 37) % 57) / 57f
                    if (threshold < cutFraction * 0.80f) continue
                    val a0 = (i.toFloat() / sectors) * 360f
                    val sweep = 360f / sectors
                    val innerR = (radius * cutFraction * (0.68f + 0.28f * sin(i * 7.5f))).coerceAtLeast(1f)
                    val outerR = radius * 1.08f
                    val rad0 = Math.toRadians(a0.toDouble())
                    val rad1 = Math.toRadians((a0 + sweep).toDouble())
                    moveTo(center.x + (outerR * cos(rad0)).toFloat(), center.y + (outerR * sin(rad0)).toFloat())
                    lineTo(center.x + (outerR * cos(rad1)).toFloat(), center.y + (outerR * sin(rad1)).toFloat())
                    lineTo(center.x + (innerR * cos(rad1)).toFloat(), center.y + (innerR * sin(rad1)).toFloat())
                    lineTo(center.x + (innerR * cos(rad0)).toFloat(), center.y + (innerR * sin(rad0)).toFloat())
                    close()
                }
            }
            clipPath(keepPath) { drawShell() }
        } else {
            drawShell()
        }
    }

    // K09 parallel shatter: 264/160/96 real shutter pixels flying along short arcs (<=0.18D) to ink points.
    if (rScaledMs > 0f && breakProgress < 1f && shardSamples.isNotEmpty()) {
        drawShutterShardsR4(
            center = center,
            radius = radius,
            rScaledMs = rScaledMs,
            inkCenter = inkCenter,
            inkWidth = inkWidth,
            inkHeight = inkHeight,
            samples = shardSamples,
        )
    }
}

/**
 * R4 K09: 264/160/96 real shutter samples paired L/R to real glyph ink points.
 * `end = 114 + 218 * rank`, `birth <= end - 86`, short vertical arc <= 0.18 * D.
 */
private fun DrawScope.drawShutterShardsR4(
    center: Offset,
    radius: Float,
    rScaledMs: Float,
    inkCenter: Offset,
    inkWidth: Float,
    inkHeight: Float,
    samples: List<ShutterParticleSample>,
) {
    val diameter = radius * 2f
    val maxArc = diameter * 0.18f
    for (p in samples) {
        if (com.yujian.ai.recognition.ui.BuildConfig.R161_REVEAL) {
            if (rScaledMs <= p.birth || rScaledMs >= p.landing) continue
            val u = (rScaledMs - p.birth) / (p.landing - p.birth)
            val a = v32Smooth(0f, 1f, u)
            val light = sin(u * Math.PI.toFloat())
            val start = center + Offset(p.ux, p.uy) * radius
            val end = inkCenter + Offset(p.targetNx * inkWidth, p.targetNy * inkHeight)
            val at = start + (end - start) * a + Offset(0f, light * p.bend * 36f * radius / 59f)
            val k = p.sizeScale * (1.16f - .6f * u) * .59f * radius / 59f
            drawCircle(Color.White, k + .3f * radius / 59f, at, alpha = light * .6f)
            drawCircle(Color(p.colorArgb), k, at, alpha = light)
            continue
        }
        val endR = FishScanWaveProfile.r4InkLandingMs(p.targetRank)
        val startOffset = when (p.zone) {
            0 -> p.phase * 42f // icon separates earliest (around R+143ms)
            1 -> 24f + p.phase * 76f
            else -> 40f + p.phase * 108f
        }
        val birthR = (endR - 86f).coerceAtMost(startOffset).coerceAtLeast(0f)
        if (rScaledMs <= birthR || rScaledMs >= endR) continue
        val u = ((rScaledMs - birthR) / (endR - birthR).coerceAtLeast(1f)).coerceIn(0f, 1f)
        val eased = easeInOutCubic(u)
        val sx = center.x + p.ux * radius
        val sy = center.y + p.uy * radius
        val tx = inkCenter.x + p.targetNx * inkWidth
        val ty = inkCenter.y + p.targetNy * inkHeight
        val arc = sin(u * Math.PI.toFloat()) * p.arcSign * maxArc * (0.4f + 0.6f * p.phase)
        val px = sx + (tx - sx) * eased
        val py = sy + (ty - sy) * eased + arc
        val alpha = sin(u * Math.PI.toFloat()).coerceIn(0f, 1f) * 0.94f
        val k = radius * 0.036f * p.sizeScale * (1.15f - 0.55f * u)
        val color = Color(p.colorArgb).copy(alpha = alpha)
        val angle = p.phase * 360f + u * 180f * p.arcSign
        rotate(degrees = angle, pivot = Offset(px, py)) {
            val tri = Path().apply {
                moveTo(px - k, py)
                lineTo(px + k, py - k * 0.6f)
                lineTo(px, py + k * 0.65f)
                close()
            }
            drawPath(path = tri, color = color)
            drawPath(path = tri, color = Color.White.copy(alpha = alpha * 0.45f), style = Stroke(width = 0.8f))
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
 * R4 K10: rank-driven wet-ink deposition (InkRevealR32.agsl on API 33+, rank-bucket fallback on
 * API < 33). Tight-bounds center stays locked to (centerX, centerY) — zero horizontal drift or
 * re-centering while forming.
 */
internal fun DrawScope.drawInkName(
    inkAsset: InkRankAsset,
    centerX: Float,
    centerY: Float,
    drawWidth: Float,
    drawHeight: Float,
    rScaledMs: Float,
    alpha: Float,
    haloAlpha: Float = 0f,
): Boolean {
    if (alpha <= 0.01f || rScaledMs < 100f || drawWidth <= 1f || drawHeight <= 1f) return false
    val left = centerX - drawWidth * 0.5f
    val top = centerY - drawHeight * 0.5f
    val dst = RectF(left, top, left + drawWidth, top + drawHeight)
    if (haloAlpha > 0f && !inkAsset.inkBitmap.isRecycled) {
        // The ink edge follows the same glyph alpha and the receding R13 glow, without an oval plate.
        val pen = Paint(Paint.FILTER_BITMAP_FLAG).apply {
            colorFilter = android.graphics.PorterDuffColorFilter(android.graphics.Color.WHITE,
                android.graphics.PorterDuff.Mode.SRC_IN)
            this.alpha = (255f * alpha * haloAlpha * .45f).toInt().coerceIn(0,255)
        }
        val radius = drawHeight * .012f
        val rim = RectF()
        for (side in 0..3) {
            rim.set(dst)
            rim.offset(when (side) { 0 -> radius; 1 -> -radius; else -> 0f },
                       when (side) { 2 -> radius; 3 -> -radius; else -> 0f })
            drawContext.canvas.nativeCanvas.drawBitmap(inkAsset.inkBitmap,null,rim,pen)
        }
    }
    return InkRevealShader.draw(drawContext.canvas.nativeCanvas, inkAsset, dst, rScaledMs, alpha)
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

/**
 * KF00 V2.3 B07 — Dedicated layered perspective water ripple arcs right beneath the calligraphic
 * species name (`refs/02_Ink_Water.webp`).
 *
 * Independent of `shutterGain` so the arcs stay crisp throughout K10 ink hold and only fade over
 * the first ~43ms of handoff (`hMs` 0..36 of 440):
 *  - Width: 1.30–1.55× ink width (clamped <= 0.88 * viewportWidth)
 *  - Height: 0.13–0.19× ripple width
 *  - Warm vertical specular reflection + broken concentric teal/white arcs.
 */
internal fun DrawScope.drawInkWaterRippleArcs(
    centerX: Float,
    inkBottomY: Float,
    inkWidth: Float,
    viewportWidth: Float,
    dp: Float,
    rScaledMs: Float,
    ageMs: Float,
    hMs: Float,
) {
    // Rises smoothly ~150ms before the last stroke finishes (rScaledMs ~280..360),
    // fades cleanly over H+0..36 of 440 (~43ms real).
    val rise = v32Smooth(210f, 345f, rScaledMs)
    val exitFade = 1f - v32Smooth(0f, 36f, hMs)
    val gain = (rise * exitFade).coerceIn(0f, 1f)
    if (gain <= 0.01f || inkWidth <= 1f) return

    val baseW = (inkWidth * 1.44f).coerceIn(inkWidth * 1.30f, viewportWidth * 0.88f)
    val baseH = baseW * 0.16f
    val rippleY = inkBottomY + baseH * 0.24f

    // Warm vertical specular reflection pool right underneath the ink characters.
    drawOval(
        brush = Brush.radialGradient(
            listOf(
                Color(0xFFFFF6DC).copy(alpha = 0.28f * gain),
                Color(0xFFA8F1EE).copy(alpha = 0.16f * gain),
                Color.Transparent,
            ),
            center = Offset(centerX, rippleY),
            radius = baseW * 0.44f,
        ),
        topLeft = Offset(centerX - baseW * 0.44f, rippleY - baseH * 0.72f),
        size = Size(baseW * 0.88f, baseH * 1.44f),
    )

    // Three gentle concentric perspective arcs expanding subtly over monotonic time.
    val phase = ((ageMs / 2400f) % 1f)
    for (ring in 0 until 3) {
        val localScale = 0.56f + ring * 0.24f + 0.05f * sin((phase + ring * 0.33f) * 6.2831853f)
        val rw = baseW * localScale
        val rh = baseH * localScale
        val ringAlpha = gain * (0.72f - ring * 0.18f)
        val rectTopLeft = Offset(centerX - rw * 0.5f, rippleY - rh * 0.5f)
        val rectSize = Size(rw, rh)

        // Subtle dark teal trough underneath crest for water depth.
        drawArc(
            color = Color(0xFF07495B).copy(alpha = 0.24f * ringAlpha),
            startAngle = 12f,
            sweepAngle = 156f,
            useCenter = false,
            topLeft = Offset(rectTopLeft.x, rectTopLeft.y + 1.4f * dp),
            size = rectSize,
            style = Stroke(width = (1.9f - ring * 0.35f) * dp, cap = StrokeCap.Round),
        )
        // Broken sunlit front crest arcs.
        val sweepA = 62f + ring * 8f
        drawArc(
            color = Color(0xFFE9FFFF).copy(alpha = 0.82f * ringAlpha),
            startAngle = 18f + ring * 10f,
            sweepAngle = sweepA,
            useCenter = false,
            topLeft = rectTopLeft,
            size = rectSize,
            style = Stroke(width = (1.5f - ring * 0.25f) * dp, cap = StrokeCap.Round),
        )
        drawArc(
            color = Color(0xFFFFF1CE).copy(alpha = 0.62f * ringAlpha),
            startAngle = 104f - ring * 6f,
            sweepAngle = 56f + ring * 6f,
            useCenter = false,
            topLeft = rectTopLeft,
            size = rectSize,
            style = Stroke(width = (1.2f - ring * 0.2f) * dp, cap = StrokeCap.Round),
        )
        // Faint rear back-arc completing the perspective ellipse.
        drawArc(
            color = Color(0xFFC8FAFA).copy(alpha = 0.36f * ringAlpha),
            startAngle = 202f,
            sweepAngle = 136f,
            useCenter = false,
            topLeft = rectTopLeft,
            size = rectSize,
            style = Stroke(width = 0.9f * dp, cap = StrokeCap.Round),
        )
    }
}

