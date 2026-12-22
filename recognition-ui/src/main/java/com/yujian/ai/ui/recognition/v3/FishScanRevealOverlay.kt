package com.yujian.ai.ui.recognition.v3

import androidx.compose.ui.graphics.drawscope.scale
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
 *  - B08: One tiered celebration (`28 / 36 / 44` pieces, 650ms) + 180ms quiet reading tail.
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
    wave: ScanWave? = null,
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
    /** Subject-safe crop in photo pixels for K11 -> Result Face A (null keeps whole-frame FIT). */
    targetCropRect: Rect? = null,
    /** V2.2 side-channel draw receipt collector (never alters visuals or timing). */
    drawReceiptCollector: FishDrawReceiptCollector? = null,
    drawReceiptKey: String? = null,
    drawFrameSeq: Long = -1L,
    onPhotoDrawn: () -> Unit = {},
    onInkDrawn: (Offset) -> Unit = {},
    timeline: CrystalTimeline? = null,
    camera: Boolean = false,
    onFinalDrawn: () -> Unit = {},
) {
    val density = LocalDensity.current
    val dp = density.density
    val appContext = LocalContext.current.applicationContext
    remember { V32WaterReceipt.reset() }
    val light = timeline ?: remember { CrystalTimeline(android.os.SystemClock.uptimeMillis()) }
    val tick = crystalTime(light)
    val hidden = androidx.compose.runtime.produceState(false,appContext) {
        value = kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.IO) { FishScanDebugClock.waterIconHidden(appContext) }
    }
    val resolvedShutter = shutterImage ?: SharedShutterAsset.current()
    val resolvedShards = shardSamples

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

        val stage = ScanProjection.create(w, h, aspect, camera, assets?.fishBounds)
        val unit = stage.unit
        val stageCard = resultHeroRect ?: Rect(w * .064f, h * .1f, w * .936f, h * .395f)
        val fitW = stage.photo.width
        val fitH = stage.photo.height
        val fitLeft = stage.photo.left
        val fitTop = stage.photo.top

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

        val clipLeft = lerp(0f, stageCard.left, cardEase)
        val clipTop = lerp(0f, stageCard.top, cardEase)
        val clipRight = lerp(w, stageCard.right, cardEase)
        val clipBottom = lerp(h, stageCard.bottom, cardEase)
        val clipH = (clipBottom - clipTop).coerceAtLeast(1f)

        val dstW = lerp(fitW, cardW, cardEase)
        val dstH = lerp(fitH, cardH, cardEase)
        val dstLeft = lerp(fitLeft, cardLeft, cardEase)
        val dstTop = lerp(fitTop, cardTop, cardEase)

        fun mapX(nx: Float) = dstLeft + nx * dstW
        fun mapY(ny: Float) = dstTop + ny * dstH

        // 1. Base Aqua Glass frosted backdrop (ALWAYS underneath before K06 and after K11).
        drawAquaGlassBackdrop(w, h)

        val stageRadius = CornerRadius(24f * unit * cornerEase)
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
            drawIntoCanvas { it.nativeCanvas.frozenPhoto(photo.asAndroidBitmap(), stage.photo, stage.fadeStart, stage.fadeEnd) }
            onPhotoDrawn()
        } else if (frame.wave < 1f && wave != null) {
            wave.draw(this, sEl)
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
                            image = assets?.flatBackground ?: photo,
                            srcOffset = IntOffset.Zero,
                            srcSize = assets?.flatBackground?.let { IntSize(it.width,it.height) } ?: IntSize(photo.width, photo.height),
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
                                photoPhase = hMs / 440f,
                                alphaMask = cutoutMaskBmp,
                                alphaMaskSrcRect = assets?.cutoutSrcPx,
                                clipTop = dstTop,
                                clipH = dstH,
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
                            alpha = smoothRange(85f, 330f, hMs),
                        )
                    }
                }
            }
        }

        // 3. P0-04: Real fish cutout, pixel-locked to photo mapping. Bounce strictly by frame.fishScale.
        val cutout = assets?.fishCutout
        if (cutout != null && frame.sceneVisible) {
            val cw = dstW * (assets.cutoutSrcPx.width / assets.photoWidth)
            val chh = dstH * (assets.cutoutSrcPx.height / assets.photoHeight)
            val cx = dstLeft + (assets.cutoutSrcPx.left / assets.photoWidth) * dstW
            val cy = dstTop + (assets.cutoutSrcPx.top / assets.photoHeight) * dstH
            val s = frame.fishScale
            val dl = fishPivot.x + (cx - fishPivot.x) * s
            val dt = fishPivot.y + (cy - fishPivot.y) * s
            val cutoutAlpha = if (photoReturnShaderDrawn || hMs >= 330f) 0f else 1f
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
                    if (sEl in 3590f..3610f) android.util.Log.i("FishScan",
                        "V32_SCALE_PEAK draw=$drawFrameSeq elapsed=$sEl scale=$s pivot=$fishPivot bounds=$fishCanvasBounds size=${cw*s}x${chh*s}")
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
                    dp = unit,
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
        val inkAspect = inkAsset?.aspect ?: 2f
        val baseInkW = min(249f * unit, 117f * unit * inkAspect)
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
        val pose = rawPose

        // 8. P0-02/P0-05: Real shared crystal shutter (HOME_IDLE) + 264 shard arcs at opticalCenter C.
        val now = tick.value
        val shutterAge = light.age(now).toFloat()
        val shutterGain = (.69f - .53f * smoothRange(0f, 400f, sEl)) *
            (1f - smoothRange(3600f, 3860f, sEl)) *
            (1f - waterExit)
        // V24-03 §5: sample ONLY the currently visible live scene behind the shutter (shared AquaGlass
        // backdrop before the K06 wave reaches the shutter, and locked fish realm once wave covers it).
        val useRealmForShutter = frame.sceneVisible && frame.wave >= 1f && plateBitmap != null
        val backdropPlate = SharedAquaGlassPlate.current()
        val waterPlate: android.graphics.Bitmap?
        val waterScaleX: Float
        val waterScaleY: Float
        val waterOffsetX: Float
        val waterOffsetY: Float
        if (frame.sceneVisible && frame.wave < 1f && wave != null) {
            waterPlate = wave.surface
            waterScaleX = w / wave.w
            waterScaleY = h / wave.h
            waterOffsetX = 0f
            waterOffsetY = 0f
        } else if (useRealmForShutter) {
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
            phase = light.phase(now),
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
            hideGlass = hidden.value,
        )

        if (shutterGain > 0f) light.drawn(android.os.SystemClock.uptimeMillis())

        // 9. P0-05/P0-06: Soft glow behind ink + tiered celebration (14/26/34) + rank-driven wet ink.
        if (frame.rScaledMs >= 65f) {
            val glowOut = FishScanHandoffTrack.ease(0f to 155f, hMs)
            val glowAlpha = smoothRange(65f, 335f, frame.rScaledMs) * (1f - glowOut)
            if (glowAlpha > 0.01f) {
                val center = Offset(pose.centerX, pose.centerY)
                scale(1.1f, .54f, center) {
                    drawCircle(Brush.radialGradient(listOf(Color(0xEEE6FFF6), Color.Transparent),
                        center, 182 * unit), 182 * unit, center, glowAlpha)
                }
            }
        }

        val burstMs = frame.gElapsedMs
        val maxPieces = celebrationTier.pieceCount
        var drawnPieces = 0
        if (maxPieces > 0 && frame.confetti > 0f && burstMs in 0f..CatchSpray.DURATION_MS) {
            if (CatchSpray.count > 0) {
                drawnPieces += CatchSpray.draw(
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
            } else {
                drawnPieces += drawConfettiFallback(
                    progress = burstMs / CatchSpray.DURATION_MS,
                    count = maxPieces,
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
            val haloAlpha = 4f * cardEase * (1f - cardEase) *
                (1f - FishScanHandoffTrack.ease(FishScanHandoffTrack.inkGlowOut,hMs))
            if (inkAsset != null) {
                drawInkName(
                    inkAsset = inkAsset,
                    centerX = pose.centerX,
                    centerY = pose.centerY,
                    drawWidth = inkDrawW,
                    drawHeight = inkDrawH,
                    rScaledMs = frame.rScaledMs,
                    alpha = 1f,
                    haloAlpha = haloAlpha,
                )
                if (frame.rScaledMs >= 360f) {
                    onInkDrawn(Offset(pose.centerX, pose.centerY))
                    if (frame.transition >= 1f) onFinalDrawn()
                }
            }
        }

        if (frame.rScaledMs > 265f && burstMs < 800f && hMs == 0f) {
            val strength = smoothRange(265f, 360f, frame.rScaledMs) * (1f - smoothRange(490f, 800f, burstMs))
            repeat(3) { j ->
                val radius = (42 + 29 * j + max(0f,burstMs) * .06f) * unit
                drawOval(Color(0xAAE7FFFF), Offset(pose.centerX-radius,pose.centerY+60*unit-radius*.096f),
                    Size(radius*2,radius*.192f),strength,Stroke(1.2f*unit))
            }
        }

        // Celebration front layer.
        if (maxPieces > 0 && frame.confetti > 0f && burstMs in 0f..CatchSpray.DURATION_MS && CatchSpray.count > 0) {
            drawnPieces += CatchSpray.draw(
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
        }
        if (maxPieces > 0 && burstMs >= 0f) {
            V32WaterReceipt.confettiPieces = maxOf(drawnPieces,V32WaterReceipt.confettiPieces)
            if (!V32WaterReceipt.confettiIssued && burstMs >= CatchSpray.DURATION_MS) {
                V32WaterReceipt.confettiIssued = true
                android.util.Log.i(
                    "YujianV3Reveal",
                    "V32_CATCH_SPRAY tier=${celebrationTier.name} pieces=$maxPieces peakDrawn=${V32WaterReceipt.confettiPieces} window=650ms water=${V32WaterReceipt.mode}",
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
            0.50f to Color(0xFFFFFCE5).copy(alpha = 0.502f * env),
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
            0.50f to Color(0xFFFFFCE5).copy(alpha = 0.502f * env),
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
    // Keep the first orbit behind the second pass.
    if (fast) {
        drawPath(fullPath, Color(0xFFB8F9FF).copy(alpha = 0.28f * alpha), style = Stroke(width = 1.4f * dp, cap = StrokeCap.Round, join = StrokeJoin.Round))
    }
    drawPath(headSeg, Color(0xFF00575F).copy(alpha = 0.57f * alpha), style = Stroke(width = 5f * dp, cap = StrokeCap.Round, join = StrokeJoin.Round))
    drawPath(headSeg, (if (fast) Color(0xFFFFF9E4) else Color(0xFFEAFFFF)).copy(alpha = alpha), style = Stroke(width = 2.65f * dp, cap = StrokeCap.Round, join = StrokeJoin.Round))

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
        drawPath(seg, col.copy(alpha = .07f*z*alpha), style = Stroke(width=22f*dp, cap=StrokeCap.Round))
        drawPath(seg, col.copy(alpha = .15f*z*alpha), style = Stroke(width=13f*dp, cap=StrokeCap.Round))
        drawPath(seg, col.copy(alpha = .38f*z*alpha), style = Stroke(width=6f*dp, cap=StrokeCap.Round))
        drawPath(seg, Color.White.copy(alpha = .94f*z*alpha), style = Stroke(width=2.7f*dp, cap=StrokeCap.Round))
    }
    return true
}

private fun lerp(a: Float, b: Float, t: Float): Float = a + (b - a) * t

private fun smoothRange(a: Float, b: Float, x: Float): Float {
    if (b <= a) return if (x >= b) 1f else 0f
    val t = ((x - a) / (b - a)).coerceIn(0f, 1f)
    return t * t * (3f - 2f * t)
}
