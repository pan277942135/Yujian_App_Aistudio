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
import androidx.compose.ui.geometry.RoundRect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.BlendMode
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.PathMeasure
import androidx.compose.ui.graphics.PathOperation
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.asAndroidBitmap
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.clipPath
import androidx.compose.ui.graphics.drawscope.drawIntoCanvas
import androidx.compose.ui.graphics.drawscope.rotate
import androidx.compose.ui.graphics.drawscope.withTransform
import androidx.compose.ui.graphics.nativeCanvas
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
import kotlin.math.sqrt

/**
 * V3.2 R4 reveal compositor (frozen R3.3 visual rhythm: S → O = 6200ms).
 *
 * Key invariants enforced:
 *  - P0-01: Photo stays EXIF-upright Fit (`min(Vw/Iw, Vh/Ih)`) with soft Aqua Glass edge fade.
 *  - P0-02: Single shared optical center `C` for shutter, shatter, ink tight-bounds, and burst.
 *  - P0-03: STRICT ZERO visibility of the new fish realm before S+2300ms. From 2300..3420ms,
 *           a belly-pivot elliptical wave + baked granular old-scene flecks peel back the old
 *           scene outside the fish mask and clear to zero by 3420ms.
 *  - P0-04: K07/K08 bounce scales strictly by `frame.fishScale` (1.0 -> safePeak(<=1.06) -> 1.0)
 *           around centroid; NO `heroGrow` multiplied in.
 *  - P0-05: K09 parallel real-shutter disassembly (264 samples, short arcs <= 0.18D) and
 *           rank-driven wet ink (`InkRevealR32.agsl` + fallback) locked to `C`.
 *  - B08: One tiered celebration (`28 / 36 / 44` pieces, 780ms) + 180ms quiet reading tail.
 *  - P0-08/09: Single-pass `PhotoReturn` (`alpha = M + (1-M)*E`), NO `drawFormSkeleton`.
 *  - P0-10: `LongScanR33` directional scan (0..720ms) + strict 2-loop arc-length perimeter
 *           (720..1720ms slow + 1720..2220ms fast @ 2x) + scale glint (2220..2420ms).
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
    sceneCrop: FishRealmCropRect? = null,
    shutterImage: ImageBitmap? = null,
    shardSamples: List<ShutterParticleSample> = emptyList(),
    inkAsset: InkRankAsset? = null,
    waveFlecks: List<WaveFleck> = emptyList(),
    celebrationTier: FishScanCelebrationTier = FishScanCelebrationTier.NORMAL,
    /** Measured Result hero card rectangle in root canvas coordinates (optional). */
    resultHeroRect: Rect? = null,
    /** Measured Result title center in root canvas coordinates (optional). */
    resultTitleCenter: Offset? = null,
    /** Measured Result title width in px (optional). */
    resultTitleWidthPx: Float? = null,
    /** Single shared optical center override in normalized viewport coords (x, y). */
    opticalCenterNorm: Offset = Offset(0.5f, 0.845f),
    /** Real optical shutter diameter in px handed off from Home/Camera (0 = responsive fallback). */
    opticalDiameterPx: Float = 0f,
    /** Precomputed real outer-contour Euclidean distance field for B05 K06 wave reveal. */
    distanceField: FishContourDistanceField? = null,
    /** Subject-safe crop in photo pixels for K11 -> Result Face A (null keeps whole-frame FIT). */
    targetCropRect: Rect? = null,
    /** V2.2 side-channel draw receipt collector (never alters visuals or timing). */
    drawReceiptCollector: FishDrawReceiptCollector? = null,
    drawReceiptKey: String? = null,
    drawFrameSeq: Long = -1L,
) {
    val density = LocalDensity.current
    val dp = density.density
    val appContext = LocalContext.current.applicationContext
    remember(appContext) { CatchSpray.load(appContext) }
    remember { V32WaterReceipt.reset() }
    val resolvedShutter = shutterImage ?: remember(appContext) { SharedShutterAsset.load(appContext) }
    val resolvedShards = if (shardSamples.isNotEmpty()) shardSamples
    else remember(resolvedShutter, inkAsset) { SharedShutterAsset.samples(inkAsset, 264) }
    val glyphs = remember(speciesName, typeface) {
        if (speciesName == null) emptyList() else InkGlyphFactory.glyphs(speciesName, typeface)
    }

    Canvas(modifier = modifier.fillMaxSize()) {
        val w = size.width
        val h = size.height
        val aspect = assets?.aspect ?: (photo.width.toFloat() / photo.height.coerceAtLeast(1).toFloat())
        val sEl = (frame.sElapsedMs ?: 0L).toFloat()

        // Single shared optical center C (shutter, shatter, ink tight-bounds, celebration).
        // B02: prefer the actual measured Home/Camera optical anchor and visible diameter.
        val anchorX = if (SharedShutterAnchor.active) SharedShutterAnchor.centerNormX else opticalCenterNorm.x
        val anchorY = if (SharedShutterAnchor.active) SharedShutterAnchor.centerNormY else opticalCenterNorm.y
        val opticalCenter = Offset(w * anchorX, h * anchorY)
        val measuredDiam = when {
            opticalDiameterPx > 1f -> opticalDiameterPx
            SharedShutterAnchor.active && SharedShutterAnchor.opticalDiameterPx > 1f -> SharedShutterAnchor.opticalDiameterPx
            else -> min(w, h * 0.42f) * 0.17f
        }
        val shutterRadius = measuredDiam * 0.5f
        val shutterTopY = opticalCenter.y - shutterRadius

        // P0-01: Source photo stage — EXIF-upright FIT (min scale) anchored gently above shutter.
        val stageFull = Rect(w * 0.02f, h * 0.045f, w * 0.98f, h * 0.72f)
        val stageCard = resultHeroRect ?: Rect(w * 0.064f, h * 0.125f, w * 0.938f, h * 0.385f)
        val fitScale = min(stageFull.width / aspect, stageFull.height)
        val fitW = aspect * fitScale
        val fitH = fitScale
        val fitLeft = stageFull.left + (stageFull.width - fitW) * 0.5f
        val fitTop = stageFull.top + (stageFull.height - fitH) * 0.46f

        val cardW: Float
        val cardH: Float
        val cardLeft: Float
        val cardTop: Float
        if (targetCropRect != null && targetCropRect.width > 1f && targetCropRect.height > 1f) {
            val sx = stageCard.width / targetCropRect.width
            val sy = stageCard.height / targetCropRect.height
            cardW = photo.width * sx
            cardH = photo.height * sy
            cardLeft = stageCard.left - targetCropRect.left * sx
            cardTop = stageCard.top - targetCropRect.top * sy
        } else {
            val cardFitScale = min(stageCard.width / aspect, stageCard.height)
            cardW = aspect * cardFitScale
            cardH = cardFitScale
            cardLeft = stageCard.left + (stageCard.width - cardW) * 0.5f
            cardTop = stageCard.top + (stageCard.height - cardH) * 0.5f
        }

        val hMs = frame.h440Ms
        val cardEase = FishScanHandoffTrack.ease(FishScanHandoffTrack.photo, hMs)
        val cornerEase = FishScanHandoffTrack.ease(FishScanHandoffTrack.corner, hMs)
        val waterEase = FishScanHandoffTrack.ease(FishScanHandoffTrack.waterOut, hMs)
        val waterExit = FishScanHandoffTrack.ease(0f to 36f, hMs)
        val realmOut = FishScanHandoffTrack.ease(FishScanHandoffTrack.glass, hMs)

        val clipLeft = lerp(fitLeft, stageCard.left, cardEase)
        val clipTop = lerp(fitTop, stageCard.top, cardEase)
        val clipRight = lerp(fitLeft + fitW, stageCard.right, cardEase)
        val clipBottom = lerp(fitTop + fitH, stageCard.bottom, cardEase)
        val clipH = (clipBottom - clipTop).coerceAtLeast(1f)

        val dstW = lerp(fitW, cardW, cardEase)
        val dstH = lerp(fitH, cardH, cardEase)
        val dstLeft = lerp(fitLeft, cardLeft, cardEase)
        val dstTop = lerp(fitTop, cardTop, cardEase)

        fun mapX(nx: Float) = dstLeft + nx * dstW
        fun mapY(ny: Float) = dstTop + ny * dstH

        // 1. Base Aqua Glass frosted backdrop (ALWAYS underneath before K06 and after K11).
        drawAquaGlassBackdrop(w, h)

        val stageRadius = CornerRadius(lerp(24f * dp, 22f * dp, cornerEase))
        val stagePath = Path().apply {
            addRoundRect(RoundRect(clipLeft, clipTop, clipRight, clipBottom, stageRadius))
        }

        // Contour path shared across scan, 2-loop orbit, glint, wave mask, and fish cutout.
        val contour = assets?.contour
        val canvasContour = if (contour != null && contour.segments.isNotEmpty()) {
            FishScanGeometryPaths.contourPathMapped(contour, dstW, dstH, dstLeft, dstTop)
        } else null
        val canvasMeasure = PathMeasure()
        val canvasLength = if (canvasContour != null) {
            canvasMeasure.setPath(canvasContour, true)
            canvasMeasure.length.takeIf { it.isFinite() && it > 0f } ?: 0f
        } else 0f

        val fishBounds = assets?.fishBounds ?: Rect(0.2f, 0.25f, 0.8f, 0.72f)
        val fishCanvasBounds = Rect(
            mapX(fishBounds.left),
            mapY(fishBounds.top),
            mapX(fishBounds.right),
            mapY(fishBounds.bottom),
        )
        val centroid = assets?.centroid ?: fishBounds.center
        val fishPivot = Offset(mapX(centroid.x), mapY(centroid.y))

        val plate = environment
        val plateBitmap = if (frame.sceneVisible) plate?.asAndroidBitmap() else null
        val cropW = sceneCrop?.width?.takeIf { it > 0f } ?: (plate?.width?.toFloat() ?: w)
        val cropH = sceneCrop?.height?.takeIf { it > 0f } ?: (plate?.height?.toFloat() ?: h)
        val plateScaleX = w / cropW
        val plateScaleY = h / cropH
        val plateOffsetX = -(sceneCrop?.left ?: 0f) * plateScaleX
        val plateOffsetY = -(sceneCrop?.top ?: 0f) * plateScaleY

        var photoReturnShaderDrawn = false
        // 2. P0-03 STRICT GATE: Zero pixels of the new fish realm may draw before S+2300ms!
        if (!frame.sceneVisible) {
            clipPath(stagePath) {
                drawImage(
                    image = photo,
                    srcOffset = IntOffset.Zero,
                    srcSize = IntSize(photo.width, photo.height),
                    dstOffset = IntOffset(dstLeft.roundToInt(), dstTop.roundToInt()),
                    dstSize = IntSize(dstW.roundToInt().coerceAtLeast(1), dstH.roundToInt().coerceAtLeast(1)),
                    alpha = 1f,
                )
            }
        } else if (frame.wave < 1f) {
            // K06 (2300..3420ms): old scene remains, new fish realm expands from belly pivot outside fish.
            clipPath(stagePath) {
                drawImage(
                    image = photo,
                    srcOffset = IntOffset.Zero,
                    srcSize = IntSize(photo.width, photo.height),
                    dstOffset = IntOffset(dstLeft.roundToInt(), dstTop.roundToInt()),
                    dstSize = IntSize(dstW.roundToInt().coerceAtLeast(1), dstH.roundToInt().coerceAtLeast(1)),
                    alpha = 1f,
                )
            }
            val wavePivotY = FishScanWaveProfile.r4SafePivot(
                centerY = fishPivot.y,
                bottomY = fishCanvasBounds.bottom,
                shutterTopY = shutterTopY,
                gapPx = 12f * dp,
            )
            val wavePivot = Offset(fishPivot.x, wavePivotY)
            drawR4ContourDistanceWave(
                w = w,
                h = h,
                dp = dp,
                sMs = sEl,
                pivot = wavePivot,
                wave = frame.wave,
                waveFront = frame.waveFront,
                gain = frame.waveGain,
                plate = plate,
                sceneCrop = sceneCrop,
                fishMaskPath = canvasContour,
                distanceField = distanceField,
                flecks = waveFlecks,
            )
        } else {
            // Post-K06 (>=3420ms): old scene dissolved to zero; fish realm fills background until K11 glass out.
            val realmAlpha = (1f - realmOut).coerceIn(0f, 1f)
            if (realmAlpha > 0.005f) {
                if (plate != null) {
                    val srcOff = sceneCrop?.let { IntOffset(it.left.roundToInt(), it.top.roundToInt()) } ?: IntOffset.Zero
                    val srcSz = sceneCrop?.let { IntSize(it.width.roundToInt(), it.height.roundToInt()) }
                        ?: IntSize(plate.width, plate.height)
                    drawImage(
                        image = plate,
                        srcOffset = srcOff,
                        srcSize = srcSz,
                        dstOffset = IntOffset.Zero,
                        dstSize = IntSize(w.roundToInt().coerceAtLeast(1), h.roundToInt().coerceAtLeast(1)),
                        alpha = realmAlpha,
                    )
                } else {
                    drawAquaGlassBackdrop(w, h)
                }
            }
            // K11 single-pass PhotoReturn (`alpha = M + (1 - M) * E`, fish stays 1.0).
            if (cardEase > 0.001f) {
                clipPath(stagePath) {
                    if (targetCropRect == null) {
                        val bgCover = max(stageCard.width / aspect, stageCard.height)
                        val bgW = lerp(fitW, aspect * bgCover, cardEase)
                        val bgH = lerp(fitH, bgCover, cardEase)
                        val bgL = lerp(fitLeft, stageCard.left + (stageCard.width - bgW) * 0.5f, cardEase)
                        val bgT = lerp(fitTop, stageCard.top + (stageCard.height - bgH) * 0.5f, cardEase)
                        drawImage(
                            image = photo,
                            srcOffset = IntOffset.Zero,
                            srcSize = IntSize(photo.width, photo.height),
                            dstOffset = IntOffset(bgL.roundToInt(), bgT.roundToInt()),
                            dstSize = IntSize(bgW.roundToInt().coerceAtLeast(1), bgH.roundToInt().coerceAtLeast(1)),
                            alpha = cardEase * 0.24f,
                        )
                    }
                    val photoBmp = photo.asAndroidBitmap()
                    val cutoutMaskBmp = assets?.fishCutout?.asAndroidBitmap()
                    photoReturnShaderDrawn = PhotoReturnShader.let { s ->
                        var ok = false
                        drawIntoCanvas { canvas ->
                            ok = s.draw(
                                canvas = canvas.nativeCanvas,
                                photo = photoBmp,
                                dstLeft = dstLeft,
                                dstTop = dstTop,
                                dstW = dstW,
                                dstH = dstH,
                                photoPhase = cardEase,
                                alphaMask = cutoutMaskBmp,
                                alphaMaskSrcRect = assets?.cutoutSrcPx,
                                clipTop = clipTop,
                                clipH = clipH,
                            )
                        }
                        ok
                    }
                    if (!photoReturnShaderDrawn) {
                        drawImage(
                            image = photo,
                            srcOffset = IntOffset.Zero,
                            srcSize = IntSize(photo.width, photo.height),
                            dstOffset = IntOffset(dstLeft.roundToInt(), dstTop.roundToInt()),
                            dstSize = IntSize(dstW.roundToInt().coerceAtLeast(1), dstH.roundToInt().coerceAtLeast(1)),
                            alpha = cardEase,
                        )
                    }
                }
            }
        }

        // 3. P0-04: Real fish cutout, pixel-locked to photo mapping. Bounce strictly by frame.fishScale.
        val cutout = assets?.fishCutout
        if (cutout != null) {
            val cw = dstW * (assets.cutoutSrcPx.width / assets.photoWidth)
            val chh = dstH * (assets.cutoutSrcPx.height / assets.photoHeight)
            val cx = dstLeft + (assets.cutoutSrcPx.left / assets.photoWidth) * dstW
            val cy = dstTop + (assets.cutoutSrcPx.top / assets.photoHeight) * dstH
            val s = frame.fishScale
            val dl = fishPivot.x + (cx - fishPivot.x) * s
            val dt = fishPivot.y + (cy - fishPivot.y) * s
            val cutoutAlpha = when {
                hMs <= 0f -> 1f
                photoReturnShaderDrawn -> (1f - (cardEase * 6f).coerceIn(0f, 1f))
                else -> 1f - FishScanHandoffTrack.ease(260f to 360f, hMs)
            }
            if (cutoutAlpha > 0.01f) {
                clipPath(stagePath) {
                    drawImage(
                        image = cutout,
                        srcOffset = IntOffset.Zero,
                        srcSize = IntSize(cutout.width, cutout.height),
                        dstOffset = IntOffset(dl.roundToInt(), dt.roundToInt()),
                        dstSize = IntSize((cw * s).roundToInt().coerceAtLeast(1), (chh * s).roundToInt().coerceAtLeast(1)),
                        alpha = cutoutAlpha,
                    )
                }
            }
        }

        // 4. P0-10 K03: LongScanR33 directional soft band (0..720ms, strictly inside fish mask).
        if (canvasContour != null && sEl >= 0f && sEl < 720f) {
            drawR4LongScan(
                fishPath = canvasContour,
                bounds = fishCanvasBounds,
                sMs = sEl,
            )
        }

        // 5. P0-10 K04/K05: Strict 2-loop arc-length perimeter (720..1720 slow, 1720..2220 fast @ 2x).
        if (canvasContour != null && canvasLength > 0f && frame.orbitPass > 0 && frame.orbitFade > 0.01f) {
            val outsidePath = Path().apply {
                addRect(Rect(0f, 0f, w, h))
                op(this, canvasContour, PathOperation.Difference)
            }
            val effAlpha = frame.orbitFade * (1f - waterEase)
            var didDraw = false
            clipPath(outsidePath) {
                didDraw = drawR4TwoLoopPerimeter(
                    measure = canvasMeasure,
                    length = canvasLength,
                    orbitProgress = frame.orbitProgress,
                    orbitPass = frame.orbitPass,
                    dp = dp,
                    alpha = effAlpha,
                )
            }
            if (didDraw && drawReceiptCollector != null && drawReceiptKey != null && drawFrameSeq >= 0L &&
                canvasLength.isFinite() && canvasLength > 0f
            ) {
                val loopP = if (frame.orbitPass >= 2) (frame.orbitProgress - 1f).coerceIn(0f, 1f)
                else frame.orbitProgress.coerceIn(0f, 1f)
                val visible = w > 1f && h > 1f && effAlpha > FishDrawReceiptCollector.MIN_EFFECTIVE_ALPHA
                drawReceiptCollector.issued(
                    key = drawReceiptKey,
                    frameSeq = drawFrameSeq,
                    pass = frame.orbitPass,
                    p = loopP,
                    alpha = effAlpha.coerceIn(0f, 1f),
                    visible = visible,
                )
            }
        }

        // 6. Glint (鳞光): 2220..2420ms, peak 2290ms, strictly inside fish mask.
        if (canvasContour != null && frame.glintAlpha > 0.01f) {
            clipPath(canvasContour) {
                val gx = lerp(
                    fishCanvasBounds.left - fishCanvasBounds.width * 0.25f,
                    fishCanvasBounds.right + fishCanvasBounds.width * 0.25f,
                    frame.glintProgress,
                )
                val bandHalf = (fishCanvasBounds.width * 0.20f).coerceAtLeast(24f * dp)
                drawRect(
                    brush = Brush.linearGradient(
                        0.0f to Color.Transparent,
                        0.35f to Color(0xFFD3FFFF).copy(alpha = 0.22f * frame.glintAlpha),
                        0.55f to Color(0xFFFFF7D7).copy(alpha = 0.56f * frame.glintAlpha),
                        0.80f to Color(0xFFD4FFF7).copy(alpha = 0.25f * frame.glintAlpha),
                        1.0f to Color.Transparent,
                        start = Offset(gx - bandHalf, fishCanvasBounds.top),
                        end = Offset(gx + bandHalf, fishCanvasBounds.bottom),
                    ),
                    topLeft = Offset(fishCanvasBounds.left, fishCanvasBounds.top),
                    size = fishCanvasBounds.size,
                    blendMode = BlendMode.Screen,
                )
            }
        }

        // 7. Species ink sizing locked to the SAME optical center C (zero drift during K09->K10!).
        val inkAspect = inkAsset?.aspect ?: run {
            val spacingRatio = if (glyphs.size >= 3) 0.03f else 0.06f
            val rW = glyphs.sumOf { it.widthRatio.toDouble() }.toFloat() +
                spacingRatio * (glyphs.size - 1).coerceAtLeast(0)
            rW.coerceAtLeast(0.8f)
        }
        val baseInkW = min(w * 0.62f, h * 0.115f * inkAspect)
        val baseInkH = (baseInkW / inkAspect.coerceAtLeast(0.1f)).coerceAtLeast(1f)
        val endWidth = resultTitleWidthPx ?: (w * 0.24f)
        val endCenter = resultTitleCenter ?: Offset(w * 0.072f + endWidth * 0.5f, h * 0.421f)
        val rawPose = FishScanHandoffTrack.inkPose(
            hMs = hMs,
            startCenterX = opticalCenter.x,
            startCenterY = opticalCenter.y,
            endCenterX = endCenter.x,
            endCenterY = endCenter.y,
            endScale = endWidth / baseInkW.coerceAtLeast(1f),
        )
        val inkDrawW = baseInkW * rawPose.scale
        val inkDrawH = baseInkH * rawPose.scale
        // B03 / B09: guarantee ink top never crosses inside photo clip bottom (gap >= 6dp).
        val clampedInkCenterY = if (hMs > 0f) {
            SharedShutterAnchor.clampInkCenterY(
                rawCenterY = rawPose.centerY,
                inkDrawHeight = inkDrawH,
                photoClipBottom = clipBottom,
                minGapPx = 6f * dp,
            )
        } else rawPose.centerY
        val pose = rawPose.copy(centerY = clampedInkCenterY)

        // 8. P0-02/P0-05: Real shared crystal shutter (HOME_IDLE) + 264 shard arcs at opticalCenter C.
        val shutterAge = frame.shutterAgeMs.toFloat()
        val shutterGain = (shutterAge / 140f).coerceIn(0f, 1f) *
            (1f - smoothRange(3600f, 3860f, sEl)) *
            (1f - waterExit)
        // V24-03 §5: sample ONLY the currently visible live scene behind the shutter (shared AquaGlass
        // backdrop before the K06 wave reaches the shutter, and locked fish realm once wave covers it).
        val useRealmForShutter = frame.sceneVisible && frame.wave >= 0.45f && plateBitmap != null
        val backdropPlate = SharedAquaGlassPlate.current()
        val waterPlate: android.graphics.Bitmap?
        val waterScaleX: Float
        val waterScaleY: Float
        val waterOffsetX: Float
        val waterOffsetY: Float
        if (useRealmForShutter) {
            waterPlate = plateBitmap
            waterScaleX = plateScaleX
            waterScaleY = plateScaleY
            waterOffsetX = plateOffsetX
            waterOffsetY = plateOffsetY
        } else if (backdropPlate != null && backdropPlate.width > 0 && backdropPlate.height > 0) {
            val coverScale = max(w / backdropPlate.width, h / backdropPlate.height)
            waterPlate = backdropPlate.asAndroidBitmap()
            waterScaleX = coverScale
            waterScaleY = coverScale
            waterOffsetX = (w - backdropPlate.width * coverScale) * 0.5f
            waterOffsetY = (h - backdropPlate.height * coverScale) * 0.5f
        } else {
            waterPlate = null
            waterScaleX = 1f
            waterScaleY = 1f
            waterOffsetX = 0f
            waterOffsetY = 0f
        }
        drawCrystalShutter(
            center = opticalCenter,
            radius = shutterRadius,
            phase = frame.shutterPhase,
            rScaledMs = frame.rScaledMs,
            inkCenter = opticalCenter,
            inkWidth = baseInkW,
            inkHeight = baseInkH,
            shutterImage = resolvedShutter,
            shardSamples = resolvedShards,
            water = WaterRelief.Spec(
                center = opticalCenter,
                unit = (shutterRadius * 2f) / 118f,
                ageMs = shutterAge,
                gain = shutterGain,
                ink = false,
            ),
            scene = waterPlate,
            sceneScaleX = waterScaleX,
            sceneScaleY = waterScaleY,
            sceneOffsetX = waterOffsetX,
            sceneOffsetY = waterOffsetY,
            hideGlass = FishScanDebugClock.waterIconHidden(appContext),
        )

        // 9. P0-05/P0-06: Soft glow behind ink + tiered celebration (14/26/34) + rank-driven wet ink.
        if (frame.rScaledMs >= 65f) {
            val glowOut = FishScanHandoffTrack.ease(0f to 155f, hMs)
            val glowAlpha = smoothRange(65f, 335f, frame.rScaledMs) * (1f - glowOut)
            if (glowAlpha > 0.01f) {
                drawOval(
                    brush = Brush.radialGradient(
                        listOf(
                            Color(0xFFE6FFF6).copy(alpha = 0.78f * glowAlpha),
                            Color.Transparent,
                        ),
                        center = Offset(pose.centerX, pose.centerY),
                        radius = baseInkW * 0.80f,
                    ),
                    topLeft = Offset(pose.centerX - baseInkW * 0.80f, pose.centerY - baseInkH * 1.15f),
                    size = Size(baseInkW * 1.60f, baseInkH * 2.30f),
                )
            }
        }

        // Celebration back layer (B08 780ms window, 28/36/44 tier pieces, 180ms quiet read to H).
        val burstMs = frame.gElapsedMs
        val maxPieces = celebrationTier.pieceCount
        if (frame.confetti > 0f && burstMs in 0f..CatchSpray.DURATION_MS) {
            if (CatchSpray.count > 0) {
                CatchSpray.draw(
                    scope = this,
                    fromG = burstMs,
                    layerFront = false,
                    inkCenterX = pose.centerX,
                    rippleY = pose.centerY + inkDrawH * 0.25f,
                    availWidth = w * 0.94f,
                    availHeight = h,
                    maxPieces = maxPieces,
                    inkHalfWidthPx = inkDrawW * 0.5f,
                    inkHalfHeightPx = inkDrawH * 0.5f,
                )
                V32WaterReceipt.confettiPieces = maxPieces
            } else {
                drawConfettiFallback(
                    progress = frame.confetti,
                    area = Rect(0f, h * 0.45f, w, h * 0.94f),
                    glyphBand = Rect(
                        pose.centerX - inkDrawW * 0.55f,
                        pose.centerY - inkDrawH * 0.65f,
                        pose.centerX + inkDrawW * 0.55f,
                        pose.centerY + inkDrawH * 0.65f,
                    ),
                    seed = (speciesName?.hashCode() ?: 0) xor 0x5A31,
                )
            }
        }

        // Rank-driven ink (InkRevealR32.agsl on API 33+, rank buckets on API < 33).
        if (frame.rScaledMs >= 100f) {
            val haloAlpha = 4f * cardEase * (1f - cardEase)
            if (inkAsset != null) {
                drawInkNameR4(
                    inkAsset = inkAsset,
                    centerX = pose.centerX,
                    centerY = pose.centerY,
                    drawWidth = inkDrawW,
                    drawHeight = inkDrawH,
                    rScaledMs = frame.rScaledMs,
                    alpha = 1f,
                    haloAlpha = haloAlpha,
                )
            } else if (glyphs.isNotEmpty()) {
                val spacingRatio = if (glyphs.size >= 3) 0.03f else 0.06f
                drawInkName(
                    glyphs = glyphs,
                    centerX = pose.centerX,
                    baselineY = pose.centerY + inkDrawH * 0.48f,
                    glyphHeight = inkDrawH,
                    spacingRatio = spacingRatio,
                    inkProgress = ((frame.rScaledMs - 114f) / 246f).coerceIn(0f, 1f),
                    alpha = 1f,
                    haloAlpha = haloAlpha,
                )
            }
        }

        // B07: Dedicated perspective water ripple arcs right beneath the calligraphic fish name
        // (independent of zeroed shutterGain; fades cleanly over H+0..36 of 440 ~ 43ms real).
        if (frame.rScaledMs >= 200f && hMs < 38f) {
            drawInkWaterRippleArcs(
                centerX = pose.centerX,
                inkBottomY = pose.centerY + inkDrawH * 0.46f,
                inkWidth = inkDrawW,
                viewportWidth = w,
                dp = dp,
                rScaledMs = frame.rScaledMs,
                ageMs = shutterAge,
                hMs = hMs,
            )
        }

        // Celebration front layer.
        if (frame.confetti > 0f && burstMs in 0f..CatchSpray.DURATION_MS && CatchSpray.count > 0) {
            CatchSpray.draw(
                scope = this,
                fromG = burstMs,
                layerFront = true,
                inkCenterX = pose.centerX,
                rippleY = pose.centerY + inkDrawH * 0.25f,
                availWidth = w * 0.94f,
                availHeight = h,
                maxPieces = maxPieces,
                inkHalfWidthPx = inkDrawW * 0.5f,
                inkHalfHeightPx = inkDrawH * 0.5f,
            )
            if (!V32WaterReceipt.confettiIssued) {
                V32WaterReceipt.confettiIssued = true
                android.util.Log.i(
                    "YujianV3Reveal",
                    "V32_CATCH_SPRAY tier=${celebrationTier.name} pieces=$maxPieces window=780ms water=${V32WaterReceipt.mode}",
                )
            }
        }
    }
}

private fun DrawScope.drawAquaGlassBackdrop(w: Float, h: Float) {
    val plate = SharedAquaGlassPlate.current()
    if (plate != null) {
        SharedAquaGlassPlate.drawCover(this, plate)
        drawRect(
            brush = Brush.verticalGradient(
                0.0f to Color(0x16FFFFFF),
                0.42f to Color(0x00000000),
                1.0f to Color(0x1C11454F),
            ),
            size = Size(w, h),
        )
    } else {
        drawRect(
            brush = Brush.verticalGradient(
                listOf(Color(0xFFEAFDF7), Color(0xFFB5E9E0), Color(0xFF8FD9CF)),
            ),
            size = Size(w, h),
        )
    }
}

/** LongScanR33 directional soft band (horizontal L->R or vertical B->T) clipped to real fish mask. */
private fun DrawScope.drawR4LongScan(fishPath: Path, bounds: Rect, sMs: Float) {
    val env = FishScanWaveProfile.r4LongScanEnvelope(sMs)
    if (env <= 0.005f || bounds.width <= 1f || bounds.height <= 1f) return
    val horizontal = FishScanWaveProfile.r4LongScanAxis(bounds.left, bounds.top, bounds.right, bounds.bottom)
    val extent = if (horizontal) bounds.width else bounds.height
    val center = FishScanWaveProfile.r4LongScanCenter(bounds.left, bounds.top, bounds.right, bounds.bottom, sMs)
    val half = extent * 0.16f
    val brush = if (horizontal) {
        Brush.horizontalGradient(
            0.00f to Color.Transparent,
            0.22f to Color(0xFFB6FAFF).copy(alpha = 0.10f * env),
            0.39f to Color(0xFFECFFFF).copy(alpha = 0.28f * env),
            0.50f to Color(0xFFFFFCE5).copy(alpha = 0.56f * env),
            0.61f to Color(0xFFECFFFF).copy(alpha = 0.28f * env),
            0.78f to Color(0xFFB6FAFF).copy(alpha = 0.10f * env),
            1.00f to Color.Transparent,
            startX = center - half,
            endX = center + half,
        )
    } else {
        Brush.verticalGradient(
            0.00f to Color.Transparent,
            0.22f to Color(0xFFB6FAFF).copy(alpha = 0.10f * env),
            0.39f to Color(0xFFECFFFF).copy(alpha = 0.28f * env),
            0.50f to Color(0xFFFFFCE5).copy(alpha = 0.56f * env),
            0.61f to Color(0xFFECFFFF).copy(alpha = 0.28f * env),
            0.78f to Color(0xFFB6FAFF).copy(alpha = 0.10f * env),
            1.00f to Color.Transparent,
            startY = center - half,
            endY = center + half,
        )
    }
    clipPath(fishPath) {
        drawRect(
            brush = brush,
            topLeft = bounds.topLeft,
            size = bounds.size,
            blendMode = BlendMode.Screen,
        )
    }
}

/** R4 K04/K05 strict 2-loop arc-length perimeter (`108/1000` cyan slow, `180/1000` warm gold fast). */
private fun DrawScope.drawR4TwoLoopPerimeter(
    measure: PathMeasure,
    length: Float,
    orbitProgress: Float,
    orbitPass: Int,
    dp: Float,
    alpha: Float,
): Boolean {
    val fast = orbitPass >= 2
    val loopP = if (fast) (orbitProgress - 1f).coerceIn(0f, 1f) else orbitProgress.coerceIn(0f, 1f)
    if (loopP <= 0.002f || !length.isFinite() || length <= 0f || !alpha.isFinite() || alpha <= 0.01f) return false
    val fullPath = FishScanGeometryPaths.partialOf(measure, length, 0f, 1f)
    val headSeg = FishScanGeometryPaths.partialOf(measure, length, 0f, loopP)
    // B04: Pass 2 keeps pass 1 subtly dimmed behind it; crisp 1.15dp bright core + 2.8dp soft halo
    // (removes the clunky 14dp stacked bands and heavy 5dp dark outline).
    if (fast) {
        drawPath(fullPath, Color(0xFFB8F9FF).copy(alpha = 0.28f * alpha), style = Stroke(width = 1.4f * dp, cap = StrokeCap.Round, join = StrokeJoin.Round))
    }
    drawPath(headSeg, (if (fast) Color(0xFF9DF6F0) else Color(0xFF56DCF7)).copy(alpha = 0.34f * alpha), style = Stroke(width = 2.8f * dp, cap = StrokeCap.Round, join = StrokeJoin.Round))
    drawPath(headSeg, (if (fast) Color(0xFFFFFAE8) else Color(0xFFEFFFFF)).copy(alpha = 0.92f * alpha), style = Stroke(width = 1.15f * dp, cap = StrokeCap.Round, join = StrokeJoin.Round))

    val tailFrac = if (fast) 0.180f else 0.108f
    val colors = if (fast) {
        listOf(Color(0xFFFFFEED), Color(0xFFFFDF97), Color(0xFF89F6F4), Color(0xFF72CAFF))
    } else {
        listOf(Color(0xFFF2FFFF), Color(0xFF91FAFF), Color(0xFF52D5FD), Color(0xFF4AE9D9))
    }
    val slices = 18
    val span = min(loopP, tailFrac)
    for (i in 0 until slices) {
        val f0 = i.toFloat() / slices
        val f1 = (i + 1).toFloat() / slices
        val segEnd = (loopP - span * f0).coerceIn(0f, 1f)
        val segStart = (loopP - span * f1).coerceIn(0f, 1f)
        if (segEnd <= segStart) continue
        val z = 1f - f0
        val seg = FishScanGeometryPaths.partialOf(measure, length, segStart, segEnd)
        val col = colors[(f0 * colors.size).toInt().coerceIn(0, colors.lastIndex)]
        // Soft low-alpha outer glow (2.6dp max) + razor crisp wet core (1.25dp max).
        drawPath(seg, col.copy(alpha = 0.24f * z * alpha), style = Stroke(width = (2.8f * (0.35f + 0.65f * z)) * dp, cap = StrokeCap.Round))
        drawPath(seg, Color.White.copy(alpha = 0.94f * z * alpha), style = Stroke(width = (1.25f * (0.4f + 0.6f * z)) * dp, cap = StrokeCap.Round))
    }
    return true
}

/**
 * KF00 V2.3 B05 — Real outer-contour Euclidean distance field wave reveal + granular flecks.
 *
 * Replaces the single-point belly-pivot ellipse hard clip with the true contour distance field
 * (`u = radius - d + eta`, `reveal = smoothstep(-b, b, u)`, `b = 11dp`), keeping the locked fish
 * realm strictly invisible inside the fish silhouette and ahead of the wave front.
 */
private fun DrawScope.drawR4ContourDistanceWave(
    w: Float,
    h: Float,
    dp: Float,
    sMs: Float,
    pivot: Offset,
    wave: Float,
    waveFront: Float,
    gain: Float,
    plate: ImageBitmap?,
    sceneCrop: FishRealmCropRect?,
    fishMaskPath: Path?,
    distanceField: FishContourDistanceField?,
    flecks: List<WaveFleck>,
) {
    if (sMs < FishScanWaveProfile.R4_WAVE_START_MS) return

    val diag = sqrt(w * w + h * h).coerceAtLeast(1f)
    val dWave = (diag + 142f) * waveFront
    val bandNorm = (11f * dp / diag).coerceIn(0.012f, 0.055f)

    if (distanceField != null && plate != null) {
        val maskBmp = distanceField.renderRevealMask(sMs = sMs, bandWidthNorm = bandNorm)
        val srcOff = sceneCrop?.let { IntOffset(it.left.roundToInt(), it.top.roundToInt()) } ?: IntOffset.Zero
        val srcSz = sceneCrop?.let { IntSize(it.width.roundToInt(), it.height.roundToInt()) }
            ?: IntSize(plate.width, plate.height)
        drawIntoCanvas { canvas ->
            val nc = canvas.nativeCanvas
            val saveCount = nc.saveLayer(0f, 0f, w, h, null)
            val srcRect = android.graphics.Rect(srcOff.x, srcOff.y, srcOff.x + srcSz.width, srcOff.y + srcSz.height)
            val dstRect = android.graphics.RectF(0f, 0f, w, h)
            val paint = android.graphics.Paint(android.graphics.Paint.FILTER_BITMAP_FLAG or android.graphics.Paint.ANTI_ALIAS_FLAG)
            nc.drawBitmap(plate.asAndroidBitmap(), srcRect, dstRect, paint)
            paint.xfermode = android.graphics.PorterDuffXfermode(android.graphics.PorterDuff.Mode.DST_IN)
            nc.drawBitmap(maskBmp, null, dstRect, paint)
            paint.xfermode = null
            nc.restoreToCount(saveCount)
        }
    } else {
        // Safe fallback if contour field was unavailable: clip strictly outside real fish path.
        val maxReach = sqrt(w * w + (h * 1.85f) * (h * 1.85f))
        val dFallback = (maxReach + 142f) * FishContourDistanceField.waveCurveQ(wave)
        val rx = dFallback.coerceAtLeast(1f)
        val ry = (dFallback / 1.85f).coerceAtLeast(1f)
        val waveEllipse = Path().apply {
            val steps = 96
            for (i in 0..steps) {
                val th = (i.toFloat() / steps) * 6.2831853f
                val wob = 1f + 0.015f * sin(5f * th + dFallback * 0.018f) + 0.006f * sin(11f * th - dFallback * 0.027f)
                val px = pivot.x + rx * wob * cos(th)
                val py = pivot.y + ry * wob * sin(th)
                if (i == 0) moveTo(px, py) else lineTo(px, py)
            }
            close()
        }
        val revealPath = if (fishMaskPath != null) {
            Path().apply { op(waveEllipse, fishMaskPath, PathOperation.Difference) }
        } else waveEllipse
        clipPath(revealPath) {
            if (plate != null) {
                val srcOff = sceneCrop?.let { IntOffset(it.left.roundToInt(), it.top.roundToInt()) } ?: IntOffset.Zero
                val srcSz = sceneCrop?.let { IntSize(it.width.roundToInt(), it.height.roundToInt()) }
                    ?: IntSize(plate.width, plate.height)
                drawImage(
                    image = plate,
                    srcOffset = srcOff,
                    srcSize = srcSz,
                    dstOffset = IntOffset.Zero,
                    dstSize = IntSize(w.roundToInt().coerceAtLeast(1), h.roundToInt().coerceAtLeast(1)),
                    alpha = 1f,
                )
            } else {
                drawAquaGlassBackdrop(w, h)
            }
        }
    }

    // Trailing 3 elliptical water ripples (40+66j .. 610+64j ms inside wave window).
    val sRel = wave * FishScanWaveProfile.R4_WAVE_MS
    for (j in 0 until 3) {
        val a = ((sRel - (40f + j * 66f)) / (570f - j * 2f)).coerceIn(0f, 1f)
        if (a <= 0f || a >= 1f) continue
        val env = smoothRange(0f, 0.14f, a) * (1f - smoothRange(0.48f, 1f, a)) * (1f - 0.16f * j) * gain
        if (env <= 0.01f) continue
        val rad = (8f + 215f * Math.pow(a.toDouble(), 1.58).toFloat()) * dp
        val sy = 0.36f + 0.093f * a
        drawOval(
            color = Color(0xFFE2FFFE).copy(alpha = 0.62f * env),
            topLeft = Offset(pivot.x - rad, pivot.y - rad * sy),
            size = Size(rad * 2f, rad * 2f * sy),
            style = Stroke(width = 2.4f * dp),
        )
        drawOval(
            color = Color(0xFF003D58).copy(alpha = 0.25f * env),
            topLeft = Offset(pivot.x - rad - 4f * dp, pivot.y - (rad + 4f * dp) * sy),
            size = Size((rad + 4f * dp) * 2f, (rad + 4f * dp) * 2f * sy),
            style = Stroke(width = 3.2f * dp),
        )
    }

    // Baked granular old-scene flecks riding the narrow tail outside the fish mask.
    if (flecks.isNotEmpty() && gain > 0.01f) {
        val maxReach = sqrt(w * w + (h * 1.85f) * (h * 1.85f))
        val dNorm = (dWave / maxReach.coerceAtLeast(1f)).coerceIn(0f, 1.4f)
        for (f in flecks) {
            val u = (dNorm - f.arrival - 0.015f) / (0.11f + dNorm * 0.09f)
            if (u <= 0f || u >= 1f) continue
            val fx = f.nx * w + u * (f.dirX * f.travelDp * 0.52f + f.bias * 12f) * dp
            val fy = f.ny * h + u * (f.dirY * f.travelDp * 0.52f - 6f) * dp
            val r = (f.radiusDp * (1f - u * 0.74f) * dp).coerceAtLeast(0.5f)
            val a = 0.94f * smoothRange(0f, 0.19f, u) * (1f - smoothRange(0.32f, 0.95f, u)) * gain
            if (a <= 0.02f) continue
            rotate(degrees = f.bias * 220f, pivot = Offset(fx, fy)) {
                drawOval(
                    color = Color(f.colorArgb).copy(alpha = a),
                    topLeft = Offset(fx - r * 1.28f, fy - r),
                    size = Size(r * 2.56f, r * 2f),
                )
            }
        }
    }
}

private fun lerp(a: Float, b: Float, t: Float): Float = a + (b - a) * t

private fun smoothRange(a: Float, b: Float, x: Float): Float {
    if (b <= a) return if (x >= b) 1f else 0f
    val t = ((x - a) / (b - a)).coerceIn(0f, 1f)
    return t * t * (3f - 2f * t)
}
