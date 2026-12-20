package com.yujian.ai.ui.recognition.v3

import android.graphics.Typeface
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.PathOperation
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.clipPath
import androidx.compose.ui.graphics.drawscope.clipRect
import androidx.compose.ui.graphics.drawscope.withTransform
import androidx.compose.ui.graphics.asAndroidBitmap
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.IntSize
import com.yujian.ai.ui.recognition.realm.FishRealmCropRect
import kotlin.math.cos
import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToInt
import kotlin.math.sin

/**
 * V3.2 reveal compositor (K02 → K11).
 *
 * Layer order is fixed and shared by every stage, so the environment retreat can never eat the fish:
 *   1. the real lake-glass environment plate (the "鱼境")
 *   2. the original photographed environment, still the real photo, inside a rounded stage
 *   3. the water retreat: the plate, clipped by a ring that is the *fish's own outline* offset outward
 *   4. the refraction band riding that ring
 *   5. the real cutout fish, pixel-locked to the photo mapping, one single bounce
 *   6. the anti-aliased real contour + the two travelling water-light rounds
 *   7. the crystal shutter (idle → K09 disassembly)
 *   8. the brush name (K10) and its single confetti burst
 *
 * The old V3.1 sweep, tint dissolve, grain cloud and plain text fade are not part of this file.
 */
@Composable
fun FishScanRevealOverlay(
    photo: ImageBitmap,
    environment: ImageBitmap?,
    assets: FishScanRenderAssets?,
    frame: FishScanFrame,
    speciesName: String?,
    typeface: Typeface,
    modifier: Modifier = Modifier,
    /** Cover-crop window of the selected fish-realm scene, in decoded-asset pixels (V1.1 §8.3). */
    sceneCrop: FishRealmCropRect? = null,
) {
    val density = LocalDensity.current
    val glyphs = remember(speciesName, typeface) {
        if (speciesName == null) emptyList() else InkGlyphFactory.glyphs(speciesName, typeface)
    }
    val dp = density.density

    // V1.1 §6.1: one atlas + one fixed 120-piece list, parsed once off the frame loop.
    val appContext = LocalContext.current.applicationContext
    remember(appContext) { CatchSpray.load(appContext) }
    remember { V32WaterReceipt.reset() }

    Canvas(modifier = modifier.fillMaxSize()) {
        val w = size.width
        val h = size.height
        val aspect = assets?.aspect ?: (photo.width.toFloat() / photo.height.toFloat())

        // The photo stage is full-bleed during the reveal; once the environment retreats, the same
        // pixels are re-composed into one fish portrait (K07/K08), and at K11 that portrait zooms
        // into the Result card. Photo, cutout, outline and water ring all use this one mapping, so
        // the fish can never drift away from its own pixels.
        val stageFull = Rect(w * 0.02f, h * 0.055f, w * 0.98f, h * 0.715f)
        val stageCard = Rect(w * 0.06f, h * 0.11f, w * 0.94f, h * 0.43f)
        val t = frame.transition
        val coverScale = max(stageFull.width / aspect, stageFull.height)
        val coverW = aspect * coverScale
        val coverH = coverScale
        val coverLeft = stageFull.left + (stageFull.width - coverW) / 2f
        val coverTop = stageFull.top + (stageFull.height - coverH) / 2f

        val fishBounds = assets?.fishBounds
        val fishW = fishBounds?.width?.takeIf { it > 0f } ?: 0.6f
        val fishH = fishBounds?.height?.takeIf { it > 0f } ?: 0.5f
        val heroScale = min(0.80f * w / (fishW * aspect), 0.36f * h / fishH)
        val heroW = aspect * heroScale
        val heroH = heroScale
        val centroid = assets?.centroid ?: Offset(0.5f, 0.5f)
        val heroLeft = w * 0.5f - centroid.x * heroW
        val heroTop = h * 0.45f - centroid.y * heroH

        val cardScale = max(stageCard.width / aspect, stageCard.height)
        val cardW = aspect * cardScale
        val cardH = cardScale
        val cardLeft = stageCard.left + (stageCard.width - cardW) / 2f
        val cardTop = stageCard.top + (stageCard.height - cardH) / 2f

        val sEl0 = (frame.sElapsedMs ?: 0L).toFloat()
        // V1.1 §6: the photographed stage keeps its own frame while the wave eats it — a shrinking
        // dst is what turned K06 into a zoom-out of the photo. Only the cut-out fish grows, and only
        // once the environment is gone (K07 1240–1400, K08 settles inside fishScale).
        val heroEase = easeInOutCubic(smoothRange(1_240f, 1_420f, sEl0))
        val heroGrow = heroScale / coverScale
        val cardEase = easeInOutCubic(t)
        val dstW = lerp(coverW, cardW, cardEase)
        val dstH = lerp(coverH, cardH, cardEase)
        val dstLeft = lerp(coverLeft, cardLeft, cardEase)
        val dstTop = lerp(coverTop, cardTop, cardEase)

        fun mapX(nx: Float) = dstLeft + nx * dstW
        fun mapY(ny: Float) = dstTop + ny * dstH

        // 1. Fish-realm plate: the selected underwater scene is behind everything from K02 on.
        val plate = environment
        if (plate != null) {
            val srcOffset = sceneCrop?.let { IntOffset(it.left.roundToInt(), it.top.roundToInt()) } ?: IntOffset.Zero
            val srcSize = sceneCrop?.let { IntSize(it.width.roundToInt(), it.height.roundToInt()) }
                ?: IntSize(plate.width, plate.height)
            drawImage(
                image = plate,
                srcOffset = srcOffset,
                srcSize = srcSize,
                dstOffset = IntOffset.Zero,
                dstSize = IntSize(w.roundToInt(), h.roundToInt()),
                alpha = 1f,
            )
        } else {
            // K02 fallback: while the plate decodes, keep the same mint water family instead of a
            // near-black wall, so the very first reveal frames never read as a dark frame.
            drawRect(
                brush = Brush.verticalGradient(
                    listOf(Color(0xFFEAFDF7), Color(0xFFAEE7DE), Color(0xFF8FD9CF)),
                ),
            )
        }

        // 2. The real photographed environment, in a rounded stage.
        val stageRadius = CornerRadius(lerp(26f * dp, 18f * dp, easeInOutCubic(t)))
        val stagePath = Path().apply {
            addRoundRect(
                androidx.compose.ui.geometry.RoundRect(
                    left = dstLeft,
                    top = dstTop,
                    right = dstLeft + dstW,
                    bottom = dstTop + dstH,
                    cornerRadius = stageRadius,
                ),
            )
        }
        clipPath(stagePath) {
            drawImage(
                image = photo,
                srcOffset = IntOffset.Zero,
                srcSize = IntSize(photo.width, photo.height),
                dstOffset = IntOffset(dstLeft.roundToInt(), dstTop.roundToInt()),
                dstSize = IntSize(dstW.roundToInt(), dstH.roundToInt()),
                alpha = 1f,
            )
            // A short lift of light where the water meets the photo edge.
            drawRect(
                brush = Brush.verticalGradient(
                    listOf(Color.White.copy(alpha = 0.10f), Color.Transparent),
                    startY = dstTop,
                    endY = dstTop + dstH * 0.22f,
                ),
                topLeft = Offset(dstLeft, dstTop),
                size = Size(dstW, dstH * 0.22f),
            )
        }

        // 3./4. Water retreat: the plate advances out of the fish's own outline.
        val contour = assets?.contour
        val canvasContour = if (contour != null && contour.segments.isNotEmpty()) {
            FishScanGeometryPaths.contourPathMapped(contour, dstW, dstH, dstLeft, dstTop)
        } else null
        val canvasMeasure = androidx.compose.ui.graphics.PathMeasure()
        val canvasLength = if (canvasContour != null) {
            canvasMeasure.setPath(canvasContour, true)
            canvasMeasure.length.let { if (it.isFinite() && it > 0f) it else 0f }
        } else 0f
        val ringPoints = if (canvasLength > 0f) {
            FishScanGeometryPaths.sample(canvasMeasure, canvasLength, 96)
        } else emptyList()
        val retreat = frame.wave
        val ringAlpha = (1f - easeInOutCubic(t)).coerceIn(0f, 1f)
        val crestGain = frame.waveGain.coerceIn(0f, 1f) * ringAlpha
        if (retreat > 0f && ringAlpha > 0f) {
            // V1.1 §3.1 distance field, flattened onto the photo plane: one continuous circular crest
            // with a low-frequency wobble. Offsetting the fish mask instead (the old path) produced
            // angular wedges of photo vanishing, which read as torn polygons rather than a wave.
            val waveCenter = Offset(mapX(centroid.x), mapY(centroid.y))
            val cover = coverRadiusToStage(dstLeft, dstTop, dstW, dstH, waveCenter)
            val r = FishScanWaveProfile.radiusFraction(frame.waveR) * cover
            val phase = FishScanGeometryPaths.ripplePhase(retreat)
            val membrane = FishScanWaveProfile.membraneHalfWidthPx(w)
            val bandHalf = (FishScanWaveProfile.crestWidthPx(w) * 3f).coerceAtLeast(membrane * 0.5f)
            val rippleAmp = cover * 0.018f * (1f - retreat * 0.55f)

            fun polar(rad: Float, amp: Float, shift: Float): Path {
                val path = Path()
                val n = 128
                val rr = rad.coerceAtLeast(0.5f)
                for (i in 0..n) {
                    val th = i.toFloat() / n * 6.2831853f
                    val wob = amp * (0.7f * sin(3f * th + phase + shift) +
                        0.3f * sin(7f * th - phase * 1.4f + shift))
                    val q = rr + wob
                    val x = waveCenter.x + q * cos(th)
                    val y = waveCenter.y + q * sin(th)
                    if (i == 0) path.moveTo(x, y) else path.lineTo(x, y)
                }
                path.close()
                return path
            }

            // 3a. The plate is revealed *behind* the wave front, never by a screen-wide fade.
            if (r > 0.5f * membrane) {
                val front = polar((r - membrane).coerceAtLeast(0.5f), rippleAmp, 0f)
                clipPath(front) {
                    val p = plate ?: photo
                    val srcOffset = if (plate != null) {
                        sceneCrop?.let { IntOffset(it.left.roundToInt(), it.top.roundToInt()) } ?: IntOffset.Zero
                    } else IntOffset.Zero
                    val srcSize = if (plate != null) {
                        sceneCrop?.let { IntSize(it.width.roundToInt(), it.height.roundToInt()) }
                            ?: IntSize(p.width, p.height)
                    } else IntSize(p.width, p.height)
                    drawImage(
                        image = p,
                        srcOffset = srcOffset,
                        srcSize = srcSize,
                        dstOffset = IntOffset.Zero,
                        dstSize = IntSize(w.roundToInt(), h.roundToInt()),
                        alpha = ringAlpha,
                    )
                }
            }

            // 3b. Refraction: the crest compresses one side and stretches the other. Two halves of
            // one band, drawn from the real photo so the coast, the sleeve and the water actually
            // bend instead of being tinted.
            if (crestGain > 0.02f && r > bandHalf) {
                val shift = 0.012f * crestGain
                fun drawRefracted(outer: Float, inner: Float, scaleDelta: Float) {
                    val band = Path().apply {
                        op(
                            polar(outer, rippleAmp * 0.5f, 0f),
                            polar(inner.coerceAtLeast(0.5f), rippleAmp * 0.5f, 0f),
                            PathOperation.Difference,
                        )
                    }
                    clipPath(band) {
                        withTransform({ scale(1f + scaleDelta, 1f + scaleDelta, waveCenter) }) {
                            drawImage(
                                image = photo,
                                srcOffset = IntOffset.Zero,
                                srcSize = IntSize(photo.width, photo.height),
                                dstOffset = IntOffset(dstLeft.roundToInt(), dstTop.roundToInt()),
                                dstSize = IntSize(dstW.roundToInt(), dstH.roundToInt()),
                                alpha = 0.92f * ringAlpha,
                            )
                        }
                    }
                }
                drawRefracted(r + bandHalf, r, shift)
                drawRefracted(r, r - bandHalf, -shift)
            }

            // 3c. The crest, then two decaying tails behind it (never a single white sweep line).
            if (crestGain > 0.02f) {
                val crestRing = polar(r, rippleAmp, 0f)

                drawPath(
                    path = crestRing,
                    color = V32Palette.waterCyan.copy(alpha = 0.34f * crestGain),
                    style = Stroke(width = FishScanWaveProfile.crestWidthPx(w) * 3.2f, cap = StrokeCap.Round),
                )
                drawPath(
                    path = crestRing,
                    brush = Brush.linearGradient(
                        listOf(
                            V32Palette.waterLight.copy(alpha = 0.86f * crestGain),
                            Color.White.copy(alpha = 0.62f * crestGain),
                            V32Palette.waterCyan.copy(alpha = 0.80f * crestGain),
                        ),
                        start = Offset(dstLeft, dstTop),
                        end = Offset(dstLeft + dstW, dstTop + dstH),
                    ),
                    style = Stroke(width = FishScanWaveProfile.crestWidthPx(w), cap = StrokeCap.Round),
                )
                val tailOne = (r - FishScanWaveProfile.tailOnePx(w)).coerceAtLeast(0f)
                if (tailOne > 1f) {
                    drawPath(
                        path = polar(tailOne, rippleAmp * 0.8f, 0.5f),
                        color = Color.White.copy(alpha = 0.30f * crestGain),
                        style = Stroke(width = crestWidthPxLocal(w, 4f), cap = StrokeCap.Round),
                    )
                }
                val tailTwo = (r - FishScanWaveProfile.tailTwoPx(w)).coerceAtLeast(0f)
                if (tailTwo > 1f) {
                    drawPath(
                        path = polar(tailTwo, rippleAmp * 0.7f, 1.1f),
                        color = V32Palette.waterCyan.copy(alpha = 0.16f * crestGain),
                        style = Stroke(width = crestWidthPxLocal(w, 5f), cap = StrokeCap.Round),
                    )
                }
            }
        }

        // 5. The real fish, cut by the real mask, one bounce about its own centroid.
        val cutout = assets?.fishCutout
        if (cutout != null) {
            val cw = dstW * (assets.cutoutSrcPx.width / assets.photoWidth)
            val chh = dstH * (assets.cutoutSrcPx.height / assets.photoHeight)
            val cx = dstLeft + (assets.cutoutSrcPx.left / assets.photoWidth) * dstW
            val cy = dstTop + (assets.cutoutSrcPx.top / assets.photoHeight) * dstH
            val pivot = Offset(mapX(assets.centroid.x), mapY(assets.centroid.y))
            // K07: the fish itself grows to the portrait while the water stays still; K08 keeps its
            // single settle inside fishScale, so there is exactly one bounce.
            val s = frame.fishScale * (1f + (heroGrow - 1f) * heroEase)
            val aim = Offset(w * 0.5f, h * 0.46f)
            val dl = pivot.x + (cx - pivot.x) * s + (aim.x - pivot.x) * heroEase
            val dt = pivot.y + (cy - pivot.y) * s + (aim.y - pivot.y) * heroEase
            drawImage(
                image = cutout,
                srcOffset = IntOffset.Zero,
                srcSize = IntSize(cutout.width, cutout.height),
                dstOffset = IntOffset(dl.roundToInt(), dt.roundToInt()),
                dstSize = IntSize((cw * s).roundToInt().coerceAtLeast(1), (chh * s).roundToInt().coerceAtLeast(1)),
                alpha = 1f,
            )
        }

        // 6. The real outline, then the two water-light rounds on the same path.
        if (canvasContour != null && canvasLength > 0f) {
            val outlineAlpha = ((1f - retreat * 1.6f).coerceIn(0f, 1f)) * ringAlpha
            if (outlineAlpha > 0.01f) {
                val drawn = if (frame.drawProgress < 1f) {
                    FishScanGeometryPaths.partialOf(canvasMeasure, canvasLength, 0f, frame.drawProgress)
                } else canvasContour
                // Wide soft water glow first, then the crisp anti-aliased hairline on top: no jaggies
                // and no second outline anywhere.
                drawPath(
                    path = drawn,
                    color = V32Palette.waterLight.copy(alpha = 0.34f * outlineAlpha),
                    style = Stroke(width = 12f * dp, cap = StrokeCap.Round),
                )
                drawPath(
                    path = drawn,
                    brush = Brush.linearGradient(
                        listOf(
                            V32Palette.waterCyan.copy(alpha = 0.95f * outlineAlpha),
                            V32Palette.waterLight.copy(alpha = 0.95f * outlineAlpha),
                            V32Palette.waterCyan.copy(alpha = 0.85f * outlineAlpha),
                            V32Palette.waterLight.copy(alpha = 0.95f * outlineAlpha),
                        ),
                        start = Offset(dstLeft, dstTop),
                        end = Offset(dstLeft + dstW, dstTop + dstH),
                    ),
                    style = Stroke(width = 2.6f * dp, cap = StrokeCap.Round),
                )
                if (frame.drawProgress < 1f) {
                    // The drawing head: a wet bead at the tip of the ring being painted.
                    val tip = FishScanGeometryPaths.pointAt(canvasMeasure, canvasLength, frame.drawProgress)
                    drawCircle(
                        color = V32Palette.waterLight.copy(alpha = 0.9f * outlineAlpha),
                        radius = 4.5f * dp,
                        center = tip,
                    )
                    drawCircle(
                        color = V32Palette.waterCyan.copy(alpha = 0.35f * outlineAlpha),
                        radius = 12f * dp,
                        center = tip,
                    )
                }
                if (frame.orbitPass > 0 && outlineAlpha > 0.01f) {
                    val pass = if (frame.orbitPass >= 2) 2 else 1
                    val progress = (frame.orbitProgress - (pass - 1)).coerceIn(0f, 1f)
                    drawWaterLightOrbit(
                        measure = canvasMeasure,
                        length = canvasLength,
                        progress = progress,
                        pass = pass,
                        start = Offset(dstLeft, dstTop),
                        extent = Offset(dstLeft + dstW, dstTop + dstH),
                        dp = dp,
                        alpha = outlineAlpha,
                    )
                }
            }
        }

        // 7. Crystal shutter: one icon for the whole reveal, then K09 disassembly.
        // V1.1 §3.1: the button sits in a real water surface — the local scene is refracted around
        // it. The input is the *selected* realm plate, so the water can never substitute a fill.
        val inkCenter = Offset(w * 0.5f, h * 0.62f)
        val plateBitmap = environment?.asAndroidBitmap()
        val cropW = sceneCrop?.width?.takeIf { it > 0f } ?: (plateBitmap?.width?.toFloat() ?: w)
        val cropH = sceneCrop?.height?.takeIf { it > 0f } ?: (plateBitmap?.height?.toFloat() ?: h)
        val plateScaleX = w / cropW
        val plateScaleY = h / cropH
        val plateOffsetX = -(sceneCrop?.left ?: 0f) * plateScaleX
        val plateOffsetY = -(sceneCrop?.top ?: 0f) * plateScaleY

        val shutterCenter = Offset(w * 0.5f, h * 0.845f)
        val shutterRadius = min(w, h * 0.42f) * 0.085f
        val shutterUnit = (shutterRadius * 2f) / 118f
        val sEl = (frame.sElapsedMs ?: 0L).toFloat()
        val shutterAge = frame.shutterAgeMs.toFloat()
        // Gain: fade in over P+0–140, collect the swell at S+1400–1680 (V1.1 §3.1).
        val shutterGain = (shutterAge / 140f).coerceIn(0f, 1f) *
            (1f - smoothRange(1400f, 1680f, sEl))

        drawCrystalShutter(
            center = shutterCenter,
            radius = shutterRadius,
            phase = frame.shutterPhase,
            breakProgress = frame.shutterBreak,
            inkCenter = inkCenter,
            water = WaterRelief.Spec(
                center = shutterCenter,
                unit = shutterUnit,
                ageMs = shutterAge,
                gain = shutterGain,
                ink = false,
            ),
            scene = plateBitmap,
            sceneScaleX = plateScaleX,
            sceneScaleY = plateScaleY,
            sceneOffsetX = plateOffsetX,
            sceneOffsetY = plateOffsetY,
            hideGlass = FishScanDebugClock.waterIconHidden(appContext),
        )

        // 8. The brush name, its water plane and its one celebration.
        if (glyphs.isNotEmpty() && frame.ink > 0f) {
            // V1.1 §5.2: the ink box is 0.72W x 0.18H with its visible centre on (0.50W, 0.65H),
            // the water plane sits at 0.74H. The name no longer drifts left during the handoff.
            val spacingRatio = if (glyphs.size >= 3) 0.02f else 0.06f
            val ratioWidth = glyphs.sumOf { it.widthRatio.toDouble() }.toFloat() +
                spacingRatio * (glyphs.size - 1).coerceAtLeast(0)
            val glyphHeight = minOf(h * 0.18f, w * 0.72f / ratioWidth.coerceAtLeast(0.1f))
            val nameCenterX = w * 0.5f
            val baseline = h * 0.65f + glyphHeight * 0.5f
            val rippleY = h * 0.74f
            val inkWidth = ratioWidth * glyphHeight

            // V1.1 §5.2 / §3.1: the ink shares the same optical model, flattened to sy 0.165, and
            // only starts at R+80. This replaces the three fixed white ellipses of V1.0.
            if (plateBitmap != null) {
                val inkAge = (sEl - 1680f).coerceAtLeast(0f)
                val handoffMs = t * 440f
                val inkGain = 0.90f * smoothRange(80f, 256f, inkAge) *
                    (1f - (handoffMs / 120f).coerceIn(0f, 1f))
                if (inkGain > 0.01f) {
                    val spec = WaterRelief.Spec(
                        center = Offset(nameCenterX, rippleY),
                        unit = inkWidth / 420f,
                        ageMs = inkAge,
                        gain = inkGain,
                        ink = true,
                    )
                    val window = spec.window(extraShadow = 0f)
                    val ok = WaterRelief.draw(
                        scope = this,
                        spec = spec,
                        scene = plateBitmap,
                        window = window,
                        sceneScaleX = plateScaleX,
                        sceneScaleY = plateScaleY,
                        sceneOffsetX = plateOffsetX,
                        sceneOffsetY = plateOffsetY,
                    )
                    if (!ok) drawWaterReliefVector(spec, window)
                    V32WaterReceipt.mode = if (ok) "SHADER" else "VECTOR"
                }
            }

            // Celebration behind the ink: the far and mid layers rise out of the water first.
            if (frame.confetti > 0f) {
                if (CatchSpray.count > 0) {
                    CatchSpray.draw(
                        scope = this,
                        fromG = frame.confetti * CatchSpray.DURATION_MS,
                        layerFront = false,
                        inkCenterX = nameCenterX,
                        rippleY = rippleY,
                        availWidth = w * 0.94f,
                        availHeight = h,
                    )
                    V32WaterReceipt.confettiPieces = CatchSpray.count
                } else {
                    // Atlas missing: never celebrate with nothing at all.
                    drawConfettiFallback(
                        progress = frame.confetti,
                        area = Rect(0f, h * 0.18f, w, h * 0.92f),
                        glyphBand = Rect(
                            nameCenterX - w * 0.38f,
                            baseline - glyphHeight * 1.15f,
                            nameCenterX + w * 0.38f,
                            baseline + glyphHeight * 0.25f,
                        ),
                        seed = (speciesName?.hashCode() ?: 0) xor 0x5A31,
                    )
                }
            }

            drawInkName(
                glyphs = glyphs,
                centerX = nameCenterX,
                baselineY = baseline,
                glyphHeight = glyphHeight,
                spacingRatio = spacingRatio,
                inkProgress = frame.ink,
                alpha = (1f - 0.35f * easeInOutCubic(t)).coerceIn(0f, 1f),
            )

            // Front layer: the near pieces pass over the name, then fall across the card.
            if (frame.confetti > 0f && CatchSpray.count > 0) {
                CatchSpray.draw(
                    scope = this,
                    fromG = frame.confetti * CatchSpray.DURATION_MS,
                    layerFront = true,
                    inkCenterX = nameCenterX,
                    rippleY = rippleY,
                    availWidth = w * 0.94f,
                    availHeight = h,
                )
                if (!V32WaterReceipt.confettiIssued && CatchSpray.count > 0) {
                    V32WaterReceipt.confettiIssued = true
                    android.util.Log.i(
                        "YujianV3Reveal",
                        "V32_CATCH_SPRAY issue pieces=${CatchSpray.count} window=${CatchSpray.DURATION_MS.toInt()}ms water=${V32WaterReceipt.mode}",
                    )
                }
            }
        }

        // K11 tail: the Result form starts filling in while the card is still moving.
        if (t > 0.15f) {
            drawFormSkeleton(w, h, dp, ((t - 0.15f) / 0.85f).coerceIn(0f, 1f))
        }
    }
}

/**
 * The travelling water light: a tapered segment that rides the real contour. Pass 2 is wider and
 * warmer, and the tail of the pass fades out so the ring reads as a wave, not a progress bar.
 */
private fun DrawScope.drawWaterLightOrbit(
    measure: androidx.compose.ui.graphics.PathMeasure,
    length: Float,
    progress: Float,
    pass: Int,
    start: Offset,
    extent: Offset,
    dp: Float,
    alpha: Float,
) {
    val head = progress.coerceIn(0f, 1f)
    val tailLength = if (pass == 1) 0.16f else 0.22f
    val from = (head - tailLength).coerceAtLeast(0.001f)
    if (head <= 0.02f) return
    val canvasSegment = FishScanGeometryPaths.partialOf(measure, length, from, head)
    val width = if (pass == 1) 5.0f else 8.0f
    // Wide halo, then the core, then the tip bead: all three on the same arc.
    drawPath(
        path = canvasSegment,
        color = if (pass == 1) {
            V32Palette.waterCyan.copy(alpha = 0.40f * alpha)
        } else {
            V32Palette.gold.copy(alpha = 0.42f * alpha)
        },
        style = Stroke(width = width * 2.6f * dp, cap = StrokeCap.Round),
    )
    drawPath(
        path = canvasSegment,
        brush = Brush.linearGradient(
            listOf(
                Color.Transparent,
                (if (pass == 1) V32Palette.waterLight else V32Palette.goldBright)
                    .copy(alpha = 0.95f * alpha),
            ),
            start = start,
            end = extent,
        ),
        style = Stroke(width = width * dp, cap = StrokeCap.Round),
    )
    val tip = FishScanGeometryPaths.pointAt(measure, length, head)
    drawCircle(
        color = Color.White.copy(alpha = 0.92f * alpha),
        radius = (if (pass == 1) 4.0f else 5.5f) * dp,
        center = tip,
    )
    if (pass == 2) {
        drawCircle(
            color = V32Palette.goldBright.copy(alpha = 0.30f * alpha),
            radius = 15f * dp,
            center = tip,
        )
    }
}

/** K11: the Result form lines fade in inside the card, in the frozen layout order. */
private fun DrawScope.drawFormSkeleton(w: Float, h: Float, dp: Float, alpha: Float) {
    if (alpha <= 0.01f) return
    val a = alpha.coerceIn(0f, 1f)
    val left = w * 0.07f
    val right = w * 0.93f
    // 长度 / 重量 (two columns, same row) and 钓获地点 (next row).
    drawRoundRect(
        color = Color.White.copy(alpha = 0.10f * a),
        topLeft = Offset(left, h * 0.535f),
        size = Size((right - left - w * 0.03f) / 2f, h * 0.072f),
        cornerRadius = CornerRadius(14f * dp),
    )
    drawRoundRect(
        color = Color.White.copy(alpha = 0.10f * a),
        topLeft = Offset(left + (right - left + w * 0.03f) / 2f, h * 0.535f),
        size = Size((right - left - w * 0.03f) / 2f, h * 0.072f),
        cornerRadius = CornerRadius(14f * dp),
    )
    drawRoundRect(
        color = Color.White.copy(alpha = 0.10f * a),
        topLeft = Offset(left, h * 0.615f),
        size = Size(right - left, h * 0.072f),
        cornerRadius = CornerRadius(14f * dp),
    )
    // 手记 area.
    drawRoundRect(
        color = Color.White.copy(alpha = 0.085f * a),
        topLeft = Offset(left, h * 0.705f),
        size = Size(right - left, h * 0.135f),
        cornerRadius = CornerRadius(16f * dp),
    )
    // Bottom pair of buttons: light cyan + warm gold, equal height.
    val btnW = (right - left - w * 0.04f) / 2f
    drawRoundRect(
        color = V32Palette.confettiMint.copy(alpha = 0.28f * a),
        topLeft = Offset(left, h * 0.875f),
        size = Size(btnW, h * 0.062f),
        cornerRadius = CornerRadius(22f * dp),
    )
    drawRoundRect(
        color = V32Palette.gold.copy(alpha = 0.34f * a),
        topLeft = Offset(left + btnW + w * 0.04f, h * 0.875f),
        size = Size(btnW, h * 0.062f),
        cornerRadius = CornerRadius(22f * dp),
    )
}

private fun lerp(a: Float, b: Float, t: Float): Float = a + (b - a) * t

/**
 * Radius that still covers the whole photographed stage from the wave centre. The old value was
 * derived from the photo aspect alone, which left a wedge of the real environment behind (the
 * black bag and tile visible long after K06 ended).
 */
private fun coverRadiusToStage(left: Float, top: Float, w: Float, h: Float, c: Offset): Float {
    var r = 0f
    r = maxOf(r, (Offset(left, top) - c).getDistance())
    r = maxOf(r, (Offset(left + w, top) - c).getDistance())
    r = maxOf(r, (Offset(left, top + h) - c).getDistance())
    r = maxOf(r, (Offset(left + w, top + h) - c).getDistance())
    return r
}

/** Smoothstep over an absolute ms window. */
private fun smoothRange(a: Float, b: Float, x: Float): Float {
    if (b <= a) return if (x >= b) 1f else 0f
    val t = ((x - a) / (b - a)).coerceIn(0f, 1f)
    return t * t * (3f - 2f * t)
}

/** Authoring basis is 841px; the tails keep their authored weight relative to viewport width. */
private fun crestWidthPxLocal(w: Float, px841: Float): Float = w * (px841 / 841f)

private fun lerpRect(a: Rect, b: Rect, t: Float): Rect = Rect(
    lerp(a.left, b.left, t),
    lerp(a.top, b.top, t),
    lerp(a.right, b.right, t),
    lerp(a.bottom, b.bottom, t),
)
