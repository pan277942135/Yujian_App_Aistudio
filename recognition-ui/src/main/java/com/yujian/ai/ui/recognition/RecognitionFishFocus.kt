package com.yujian.ai.ui.recognition

import android.graphics.Bitmap
import android.graphics.Path as AndroidPath
import android.graphics.PathMeasure as AndroidPathMeasure
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ColorFilter
import androidx.compose.ui.graphics.ColorMatrix
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.asAndroidPath
import androidx.compose.ui.graphics.asComposePath
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.drawIntoCanvas
import androidx.compose.ui.graphics.nativeCanvas
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import com.yujian.ai.ai.NormalizedFishBox
import com.yujian.ai.ai.RecognitionPhase
import com.yujian.ai.ui.identify.RecognitionImageTransform
import com.yujian.ai.ui.waterlight.core.WaterLightFrame
import com.yujian.ai.ui.waterlight.core.EnergyEvent
import com.yujian.ai.ui.waterlight.core.EnergyFeedback
import com.yujian.ai.ui.waterlight.core.WaterLightMaterialProfile
import com.yujian.ai.ui.waterlight.core.RecognitionSceneFrame
import com.yujian.ai.ui.waterlight.core.RecognitionSceneStage
import com.yujian.ai.ui.waterlight.core.RecognitionFishGoldRenderReceipt
import com.yujian.ai.ui.waterlight.core.RecognitionContourRenderReceipt
import java.util.concurrent.atomic.AtomicBoolean
import java.util.concurrent.atomic.AtomicLong
import java.util.concurrent.ConcurrentHashMap

internal fun recognitionMaskContourEnabled(
    phase: RecognitionPhase,
    maskTrusted: Boolean,
): Boolean = maskTrusted &&
    (phase == RecognitionPhase.OUTLINE || phase == RecognitionPhase.CLASSIFYING)

internal fun recognitionDisplayedFishFocusLevel(
    requestedLevel: RecognitionFishFocusLevel,
    levelAAvailable: Boolean,
    phaseElapsedMs: Long,
    phaseOverrideActive: Boolean,
): RecognitionFishFocusLevel = when {
    requestedLevel == RecognitionFishFocusLevel.C -> RecognitionFishFocusLevel.C
    requestedLevel == RecognitionFishFocusLevel.B -> RecognitionFishFocusLevel.B
    !levelAAvailable -> RecognitionFishFocusLevel.B
    phaseOverrideActive || phaseElapsedMs >= FISH_FOCUS_A_PROMOTION_DELAY_MS ->
        RecognitionFishFocusLevel.A
    else -> RecognitionFishFocusLevel.B
}

private fun recognitionFishGoldSmoothStep(value: Float): Float {
    val t = value.coerceIn(0f, 1f)
    return t * t * (3f - 2f * t)
}

internal data class RecognitionFishGoldLayers(
    val coreProgress: Float,
    val softProgress: Float,
    val haloProgress: Float,
    val softPeakHoldActive: Boolean,
)

internal fun recognitionFishGoldLayers(
    scene: RecognitionSceneFrame,
    reduceMotion: Boolean = false,
): RecognitionFishGoldLayers {
    if (reduceMotion) return RecognitionFishGoldLayers(.18f, .18f, .18f, false)
    if (scene.stage != RecognitionSceneStage.FISH_GOLD_PEAK) {
        val strength = recognitionFishGoldStrength(scene, reduceMotion)
        return RecognitionFishGoldLayers(strength, strength, strength, false)
    }
    val elapsed = scene.stageElapsedMs.coerceIn(0L, 1_000L)
    val core = recognitionFishGoldSmoothStep(elapsed.toFloat() / 300f)
    val soft = if (elapsed >= 300L) 1f else 0f
    val halo = recognitionFishGoldSmoothStep((elapsed - 800L).coerceAtLeast(0L).toFloat() / 200f)
    return RecognitionFishGoldLayers(
        coreProgress = core,
        softProgress = soft,
        haloProgress = halo,
        softPeakHoldActive = elapsed in 300L..799L,
    )
}

internal fun recognitionFishGoldStrength(scene: RecognitionSceneFrame, reduceMotion: Boolean = false): Float {
    if (reduceMotion) return 0.18f
    val p = scene.stageProgress.coerceIn(0f, 1f)
    return when (scene.stage) {
        RecognitionSceneStage.CONTOUR_A -> .15f * p
        RecognitionSceneStage.CONTOUR_B -> .15f + .30f * p
        RecognitionSceneStage.CONTOUR_C -> .45f + .55f * p
        RecognitionSceneStage.FISH_GOLD_PEAK,
        RecognitionSceneStage.ORB_RETURN,
        RecognitionSceneStage.ORB_TO_NAME,
        RecognitionSceneStage.SPECIES_NAME_REVEAL,
        RecognitionSceneStage.RESIDUE_SETTLE -> 1f
        else -> 0f
    }
}

internal data class RecognitionContourOpticalAlphas(
    val coreAlpha: Float,
    val softGlowAlpha: Float,
    val outerHaloAlpha: Float,
)

/**
 * Maps semantic gold-layer progress into optically legible stroke alphas so the real Mask
 * contour is unmistakably visible from the start of CONTOUR_A and never blinks to 0% when
 * entering FISH_GOLD_PEAK.
 */
internal fun recognitionContourOpticalAlphas(
    scene: RecognitionSceneFrame?,
    goldLayers: RecognitionFishGoldLayers,
    eventScale: Float,
    reduceMotion: Boolean = false,
): RecognitionContourOpticalAlphas {
    val scale = eventScale.coerceIn(0f, 1f)
    if (scene == null || scale <= 0f) return RecognitionContourOpticalAlphas(0f, 0f, 0f)
    if (reduceMotion) {
        return when (scene.stage) {
            RecognitionSceneStage.CONTOUR_A,
            RecognitionSceneStage.CONTOUR_B,
            RecognitionSceneStage.CONTOUR_C,
            RecognitionSceneStage.FISH_GOLD_PEAK,
            RecognitionSceneStage.ORB_RETURN,
            RecognitionSceneStage.ORB_TO_NAME,
            RecognitionSceneStage.SPECIES_NAME_REVEAL,
            RecognitionSceneStage.RESIDUE_SETTLE -> RecognitionContourOpticalAlphas(
                coreAlpha = (0.80f * scale).coerceIn(0f, 1f),
                softGlowAlpha = (0.30f * scale).coerceIn(0f, 0.60f),
                outerHaloAlpha = (0.14f * scale).coerceIn(0f, 0.35f),
            )
            else -> RecognitionContourOpticalAlphas(0f, 0f, 0f)
        }
    }
    return when (scene.stage) {
        RecognitionSceneStage.CONTOUR_A,
        RecognitionSceneStage.CONTOUR_B,
        RecognitionSceneStage.CONTOUR_C -> {
            val t = goldLayers.coreProgress.coerceIn(0f, 1f)
            RecognitionContourOpticalAlphas(
                coreAlpha = ((0.76f + 0.20f * t) * scale).coerceIn(0f, 1f),
                softGlowAlpha = ((0.32f + 0.22f * t) * scale).coerceIn(0f, 0.65f),
                outerHaloAlpha = ((0.14f + 0.14f * t) * scale).coerceIn(0f, 0.38f),
            )
        }
        RecognitionSceneStage.FISH_GOLD_PEAK -> {
            val core = goldLayers.coreProgress.coerceIn(0f, 1f)
            val soft = goldLayers.softProgress.coerceIn(0f, 1f)
            val halo = goldLayers.haloProgress.coerceIn(0f, 1f)
            RecognitionContourOpticalAlphas(
                coreAlpha = ((0.88f + 0.12f * core) * scale).coerceIn(0f, 1f),
                softGlowAlpha = ((0.38f + 0.24f * soft) * scale).coerceIn(0f, 0.68f),
                outerHaloAlpha = ((0.18f + 0.18f * halo) * scale).coerceIn(0f, 0.42f),
            )
        }
        RecognitionSceneStage.ORB_RETURN,
        RecognitionSceneStage.ORB_TO_NAME,
        RecognitionSceneStage.SPECIES_NAME_REVEAL,
        RecognitionSceneStage.RESIDUE_SETTLE -> RecognitionContourOpticalAlphas(
            coreAlpha = (0.92f * goldLayers.coreProgress.coerceIn(0f, 1f) * scale).coerceIn(0f, 1f),
            softGlowAlpha = (0.48f * goldLayers.softProgress.coerceIn(0f, 1f) * scale).coerceIn(0f, 0.60f),
            outerHaloAlpha = (0.24f * goldLayers.haloProgress.coerceIn(0f, 1f) * scale).coerceIn(0f, 0.36f),
        )
        else -> RecognitionContourOpticalAlphas(0f, 0f, 0f)
    }
}

/** Web-derived contour values are Android calibration candidates, not frozen device values. */
internal object RecognitionContourMaterialCandidate {
    const val UNDER_STROKE_COLOR: Long = 0xFF063B46
    const val UNDER_STROKE_OPACITY = .80f
    const val ICE_HIGHLIGHT_COLOR: Long = 0xFFDDFBFF
    const val ICE_HIGHLIGHT_OPACITY = .60f
    const val GOLD_GLINT_COLOR: Long = 0xFFFFD166
    const val GOLD_GLINT_ARC_RATIO = .20f
    const val GOLD_GLINT_PERIOD_MS = 2_200L
    const val GOLD_GLINT_INTENSITY = .80f

    val CORE_GRADIENT_COLORS = listOf(
        0xFF0284C7L, 0xFF38BDF8L, 0xFFFDE68AL, 0xFFF59E0BL,
        0xFF0284C7L, 0xFF38BDF8L, 0xFFFDE68AL, 0xFFF59E0BL, 0xFF0284C7L,
    )
    val CORE_GRADIENT_OFFSETS = listOf(0f, .14f, .28f, .44f, .52f, .66f, .80f, .94f, 1f)
}

/** Full identity boundary for the real Mask Path cache. */
internal data class RecognitionContourCacheIdentity(
    val sessionId: String,
    val attemptId: String,
    val imageId: String,
    val photoSha256: String,
    val maskSha256: String,
    val maskVersion: Long,
    val contourHash: Int,
    val geometryVersion: Long,
)

internal fun recognitionMaskAcceptanceOpen(phase: RecognitionPhase): Boolean = when (phase) {
    RecognitionPhase.CAPTURED,
    RecognitionPhase.DETECTING,
    RecognitionPhase.OUTLINE,
    RecognitionPhase.CLASSIFYING -> true
    RecognitionPhase.RESULT,
    RecognitionPhase.FAILURE -> false
}

internal fun recognitionMaskContourRevealProgress(
    stage: RecognitionSceneStage,
    stageProgress: Float,
    trustedMask: Boolean,
    reduceMotion: Boolean = false,
): Float {
    if (!trustedMask) return 0f
    if (reduceMotion) return 1f
    val p = stageProgress.coerceIn(0f, 1f)
    return when (stage) {
        RecognitionSceneStage.CONTOUR_A -> p / 3f
        RecognitionSceneStage.CONTOUR_B -> 1f / 3f + p / 3f
        RecognitionSceneStage.CONTOUR_C -> 2f / 3f + p / 3f
        RecognitionSceneStage.FISH_GOLD_PEAK,
        RecognitionSceneStage.ORB_RETURN,
        RecognitionSceneStage.ORB_TO_NAME,
        RecognitionSceneStage.SPECIES_NAME_REVEAL,
        RecognitionSceneStage.RESIDUE_SETTLE -> 1f
        else -> 0f
    }.coerceIn(0f, 1f)
}

internal const val FISH_FOCUS_A_PROMOTION_DELAY_MS = 420L

/** Reveal every closed island in the trusted mask, including fins separated by the raster grid. */
internal fun revealedRecognitionContour(path: AndroidPath, progress: Float): AndroidPath {
    val cache = RecognitionContourPathCache(path.asComposePath())
    return cache.reveal(progress).asAndroidPath()
}

/** Reuses Android paths and PathMeasure for each frame of the trusted contour reveal. */
internal class RecognitionContourPathCache(fullPath: Path) {
    private val sourceComposePath = fullPath
    private val sourcePath = fullPath.asAndroidPath()
    private val revealPath: Path = AndroidPath().asComposePath()
    private val revealAndroidPath = revealPath.asAndroidPath()
    private val glintPath: Path = AndroidPath().asComposePath()
    private val glintAndroidPath = glintPath.asAndroidPath()
    private val measure = AndroidPathMeasure()
    private val contourLengthScratch = ArrayList<Float>(4)
    private val sourceContourLengths = measureAllContours(sourcePath).toList()
    private val sourceLength = sourceContourLengths.sum()

    fun reveal(progress: Float): Path {
        revealAndroidPath.reset()
        var remaining = sourceLength * progress.coerceIn(0f, 1f)
        if (remaining <= 0f) return revealPath
        measure.setPath(sourcePath, false)
        var contourIndex = 0
        do {
            val contourLength = sourceContourLengths.getOrElse(contourIndex) { measure.length }
            if (remaining > 0f && contourLength > 0f &&
                measure.getSegment(0f, remaining.coerceAtMost(contourLength), revealAndroidPath, true)
            ) {
                // Hardware-accelerated Canvas requires a trivial op after PathMeasure.getSegment
                // so Skia marks the destination path ready for rendering.
                revealAndroidPath.rLineTo(0f, 0f)
            }
            remaining -= contourLength
            contourIndex++
        } while (remaining > 0f && measure.nextContour())
        return revealPath
    }

    fun glint(displayPath: Path, progress: Float, arcRatio: Float): Path {
        glintAndroidPath.reset()
        val androidPath = when {
            displayPath === sourceComposePath -> sourcePath
            displayPath === revealPath -> revealAndroidPath
            else -> displayPath.asAndroidPath()
        }
        measureAllContours(androidPath, contourLengthScratch)
        val totalLength = contourLengthScratch.sum()
        if (totalLength <= 1f) return glintPath

        val start = progress.coerceIn(0f, 1f) * totalLength
        val arcLength = arcRatio.coerceIn(0f, 1f) * totalLength
        val end = start + arcLength
        appendRange(androidPath, contourLengthScratch, start, minOf(end, totalLength), glintAndroidPath)
        if (end > totalLength) appendRange(androidPath, contourLengthScratch, 0f, end - totalLength, glintAndroidPath)
        return glintPath
    }

    private fun measureAllContours(path: AndroidPath): List<Float> =
        ArrayList<Float>(4).also { lengths -> measureAllContours(path, lengths) }

    private fun measureAllContours(path: AndroidPath, lengths: ArrayList<Float>) {
        lengths.clear()
        measure.setPath(path, false)
        do { lengths += measure.length } while (measure.nextContour())
    }

    private fun appendRange(
        path: AndroidPath,
        contourLengths: List<Float>,
        rangeStart: Float,
        rangeEnd: Float,
        out: AndroidPath,
    ) {
        if (rangeEnd <= rangeStart) return
        measure.setPath(path, false)
        var consumed = 0f
        var index = 0
        do {
            val length = contourLengths.getOrElse(index) { measure.length }
            val localStart = (rangeStart - consumed).coerceAtLeast(0f)
            val localEnd = (rangeEnd - consumed).coerceAtMost(length)
            if (localEnd > localStart && measure.getSegment(localStart, localEnd, out, true)) {
                out.rLineTo(0f, 0f)
            }
            consumed += length
            index++
        } while (consumed < rangeEnd && measure.nextContour())
    }
}

data class RecognitionContourSegment(
    val startX: Float,
    val startY: Float,
    val endX: Float,
    val endY: Float,
    val control1X: Float = startX,
    val control1Y: Float = startY,
    val control2X: Float = endX,
    val control2Y: Float = endY,
    val beginsContour: Boolean = false,
    val closesContour: Boolean = false,
)

internal fun buildRecognitionContourPath(
    transform: RecognitionImageTransform,
    subjectBox: NormalizedFishBox,
    contour: List<RecognitionContourSegment>,
): Path {
    val crop = subjectBox.normalized()
    return Path().apply {
        contour.forEach { segment ->
            val start = transform.mapNormalized(
                crop.x1 + segment.startX * crop.width,
                crop.y1 + segment.startY * crop.height,
            )
            val end = transform.mapNormalized(
                crop.x1 + segment.endX * crop.width,
                crop.y1 + segment.endY * crop.height,
            )
            if (segment.beginsContour) moveTo(start.x, start.y) else lineTo(start.x, start.y)
            val control1 = transform.mapNormalized(
                crop.x1 + segment.control1X * crop.width,
                crop.y1 + segment.control1Y * crop.height,
            )
            val control2 = transform.mapNormalized(
                crop.x1 + segment.control2X * crop.width,
                crop.y1 + segment.control2Y * crop.height,
            )
            cubicTo(control1.x, control1.y, control2.x, control2.y, end.x, end.y)
            if (segment.closesContour) close()
        }
    }
}

/**
 * Draws the fish layer only from the current trusted MagicTouch contour.
 *
 * [subjectBitmap] is a borrowed, published Mask reference. This composable wraps
 * it for drawing but never recycles it; the producer cannot know when Compose
 * has dropped every retained ImageBitmap/draw reference.
 */
@Composable
fun RecognitionFishFocus(
    phase: RecognitionPhase,
    focusBox: NormalizedFishBox?,
    subjectBitmap: Bitmap?,
    subjectBox: NormalizedFishBox?,
    contour: List<RecognitionContourSegment>,
    maskSha256: String,
    transform: RecognitionImageTransform,
    modifier: Modifier = Modifier,
    processingElapsedMs: Long = 0L,
    opticalReferenceElapsedMs: Long = processingElapsedMs,
    maskRevealProgress: Float = 0f,
    reduceMotion: Boolean = false,
    lowPerformance: Boolean = false,
    trustedMask: Boolean = false,
    waterLightFrame: WaterLightFrame? = null,
    energyEvent: EnergyEvent? = null,
    material: WaterLightMaterialProfile = WaterLightMaterialProfile.CONTOUR,
    contourPhotoSpace: Boolean = false,
    externalContourRendererOwnsStroke: Boolean = false,
    emitCanvasRenderReceipts: Boolean = true,
    maskVersion: Long = -1L,
    fishPathId: String? = null,
    onGoldRenderComplete: ((RecognitionFishGoldRenderReceipt) -> Boolean)? = null,
    onContourRenderComplete: ((RecognitionContourRenderReceipt) -> Boolean)? = null,
) {
    if (waterLightFrame != null && !waterLightFrame.sceneFrame.isIdentityValid) return
    if (!recognitionMaskContourEnabled(phase, trustedMask) || focusBox == null) return
    if (subjectBitmap == null || subjectBox == null || contour.isEmpty()) return

    val contourCacheIdentity = RecognitionContourCacheIdentity(
        sessionId = waterLightFrame?.sessionId.orEmpty(),
        attemptId = waterLightFrame?.attemptId.orEmpty(),
        imageId = waterLightFrame?.imageId.orEmpty(),
        photoSha256 = waterLightFrame?.photoSha256.orEmpty(),
        maskSha256 = maskSha256,
        maskVersion = subjectBitmap.generationId.toLong(),
        contourHash = contour.hashCode(),
        geometryVersion = waterLightFrame?.geometryVersion ?: 0L,
    )
    val cachedContourPath = remember(
        contourCacheIdentity, transform, subjectBox, contour, contourPhotoSpace,
    ) {
        if (subjectBox != null && contour.isNotEmpty()) {
            buildRecognitionContourPath(transform,
                if (contourPhotoSpace) NormalizedFishBox(0f, 0f, 1f, 1f) else subjectBox,
                contour)
        } else {
            null
        }
    }
    val contourPathCache = remember(cachedContourPath) {
        cachedContourPath?.let(::RecognitionContourPathCache)
    }
    val goldDrawSequence = remember(contourCacheIdentity) { AtomicLong(0L) }
    val goldReceiptAccepted = remember(contourCacheIdentity) { AtomicBoolean(false) }
    val contourReceiptStagesAccepted = remember(contourCacheIdentity) {
        ConcurrentHashMap.newKeySet<RecognitionSceneStage>()
    }
    val latestOnGoldRenderComplete = androidx.compose.runtime.rememberUpdatedState(onGoldRenderComplete)
    val latestOnContourRenderComplete = androidx.compose.runtime.rememberUpdatedState(onContourRenderComplete)
    val contourBlurPaints = remember { RecognitionBlurPaintCache() }
    val subjectImage = remember(subjectBitmap) { subjectBitmap.asImageBitmap() }
    val warmGoldMaskFilter = remember {
        ColorFilter.colorMatrix(
            ColorMatrix(
                floatArrayOf(
                    1.06f, 0f, 0f, 0f, 0f,
                    0f, 1.02f, 0f, 0f, 0f,
                    0f, 0f, .90f, 0f, 0f,
                    0f, 0f, 0f, 1f, 0f,
                ),
            ),
        )
    }

    Canvas(
        modifier
            .fillMaxSize()
            .testTag(if (lowPerformance) "recognition-fish-focus-trusted-mask-low-performance" else "recognition-fish-focus-trusted-mask"),
    ) {
        val drawPassSequence = goldDrawSequence.incrementAndGet()
        // The contour path already reveals spatially through maskRevealProgress.
        // Multiplying the optical intensity by that progress a second time made
        // the trusted mask nearly invisible during the reveal.
        val sceneFrame = waterLightFrame?.sceneFrame
        val timelineGold = sceneFrame?.let { recognitionFishGoldStrength(it, reduceMotion) } ?: 0f
        val eventMatches = energyEvent?.let { event -> waterLightFrame?.let(event::matches) } == true
        val eventScale = if (!eventMatches) 1f else when (energyEvent?.feedback) {
            EnergyFeedback.RETURN -> 1f - .72f * energyEvent.level.coerceIn(0f, 1f)
            EnergyFeedback.TRANSLATE,
            EnergyFeedback.REVEAL,
            EnergyFeedback.SETTLE -> .12f
            else -> 1f
        }
        val goldStrength = timelineGold * eventScale
        val goldLayers = sceneFrame?.let { recognitionFishGoldLayers(it, reduceMotion) }
            ?: RecognitionFishGoldLayers(0f, 0f, 0f, false)

        val realContour = requireNotNull(cachedContourPath)
            val pathBounds = realContour.getBounds()
            val fishAxis = maxOf(pathBounds.width, pathBounds.height).coerceAtLeast(1f)
            // Demo SVG scales its path by imageWidth/displayedWidth, leaving these
            // source line widths at 3.8 / 2.2 / 1.01 CSS px on screen; boost slightly
            // on Android real photos so the traced fish border remains crisp and legible.
            val coreWidth = 2.8f.dp.toPx()
            val underWidth = 4.8f.dp.toPx()
            val softWidth = (fishAxis * .030f).coerceIn(5.5f, 13f)
            val haloWidth = (fishAxis * .058f).coerceIn(14f, 32f)
            val growthProgress = maskRevealProgress.coerceIn(0f, 1f)
            val pathToDraw = if (growthProgress >= .999f) realContour else if (growthProgress <= .001f) null else {
                contourPathCache?.reveal(growthProgress)
            }
            val opticalAlphas = recognitionContourOpticalAlphas(
                scene = sceneFrame,
                goldLayers = goldLayers,
                eventScale = eventScale,
                reduceMotion = reduceMotion,
            )
            val coreAlpha = opticalAlphas.coreAlpha
            val softGlowAlpha = opticalAlphas.softGlowAlpha
            val outerHaloAlpha = opticalAlphas.outerHaloAlpha

            // Re-sample the original-photo pixels through MagicTouch's alpha mask. The
            // low-opacity channel warmth keeps scales, eye and fin texture intact.
            val roi = subjectBox.normalized()
            val roiTopLeft = transform.mapNormalized(roi.x1, roi.y1)
            val roiBottomRight = transform.mapNormalized(roi.x2, roi.y2)
            val roiOffset = IntOffset(roiTopLeft.x.toInt(), roiTopLeft.y.toInt())
            val roiSize = IntSize(
                (roiBottomRight.x - roiTopLeft.x).toInt().coerceAtLeast(1),
                (roiBottomRight.y - roiTopLeft.y).toInt().coerceAtLeast(1),
            )
            if (goldStrength > 0f) {
                drawImage(
                    image = subjectImage,
                    dstOffset = roiOffset,
                    dstSize = roiSize,
                    alpha = (.14f * goldStrength).coerceIn(0f, .14f),
                    colorFilter = warmGoldMaskFilter,
                )
            }

            var outerHaloDrawn = false
            var softGlowDrawn = false
            var goldCoreDrawn = false
            var glintDrawn = false
            if (pathToDraw != null && !externalContourRendererOwnsStroke) {
                // Gold Halo, width scales with the real Mask contour bounds.
                if (outerHaloAlpha > 0.005f) {
                    outerHaloDrawn = drawLocalContourBlur(
                        pathToDraw,
                        Color(material.highlightColor).copy(alpha = outerHaloAlpha),
                        widthPx = haloWidth,
                        blurRadiusPx = haloWidth,
                        blurPaints = contourBlurPaints,
                    )
                }

                // Gold Soft Glow.
                if (softGlowAlpha > 0.005f) {
                    softGlowDrawn = drawLocalContourBlur(
                        pathToDraw,
                        Color(material.secondaryColor).copy(alpha = softGlowAlpha),
                        widthPx = softWidth,
                        blurRadiusPx = softWidth,
                        blurPaints = contourBlurPaints,
                    )
                }

                // Dark teal under-stroke preserves contrast against bright scales and
                // water while remaining strictly attached to the trusted Mask contour.
                if (coreAlpha > 0.005f) {
                    drawPath(
                        pathToDraw,
                        Color(RecognitionContourMaterialCandidate.UNDER_STROKE_COLOR)
                            .copy(alpha = coreAlpha * RecognitionContourMaterialCandidate.UNDER_STROKE_OPACITY),
                        style = Stroke(
                            width = underWidth,
                            cap = StrokeCap.Round,
                            join = StrokeJoin.Round,
                        ),
                    )

                    // The Web palette is mapped to a spatial Android gradient over the
                    // same real contour path; no BBox or synthetic outline is introduced.
                    val contourBounds = pathToDraw.getBounds()
                    val gradientStart = Offset(contourBounds.left, contourBounds.top)
                    val gradientEnd = Offset(
                        contourBounds.right.coerceAtLeast(contourBounds.left + 1f),
                        contourBounds.bottom.coerceAtLeast(contourBounds.top + 1f),
                    )
                    val gradient = Brush.linearGradient(
                        colorStops = RecognitionContourMaterialCandidate.CORE_GRADIENT_COLORS
                            .zip(RecognitionContourMaterialCandidate.CORE_GRADIENT_OFFSETS)
                            .map { (color, offset) -> offset to Color(color).copy(alpha = coreAlpha) }
                            .toTypedArray(),
                        start = gradientStart,
                        end = gradientEnd,
                    )
                    drawPath(
                        pathToDraw,
                        gradient,
                        style = Stroke(width = coreWidth, cap = StrokeCap.Round, join = StrokeJoin.Round),
                    )

                    drawPath(
                        pathToDraw,
                        Color(RecognitionContourMaterialCandidate.ICE_HIGHLIGHT_COLOR)
                            .copy(alpha = coreAlpha * RecognitionContourMaterialCandidate.ICE_HIGHLIGHT_OPACITY),
                        style = Stroke(
                            width = coreWidth * .46f,
                            cap = StrokeCap.Round,
                            join = StrokeJoin.Round,
                        ),
                    )
                    goldCoreDrawn = true

                    // A narrow sunlit glint moves deterministically from the shared
                    // scene reference time; it does not start an independent animator.
                    val sharedOpticalReferenceMs = waterLightFrame?.sceneFrame?.opticalReferenceElapsedMs
                        ?: opticalReferenceElapsedMs
                    val glintProgress = (sharedOpticalReferenceMs.coerceAtLeast(0L) %
                        RecognitionContourMaterialCandidate.GOLD_GLINT_PERIOD_MS).toFloat() /
                        RecognitionContourMaterialCandidate.GOLD_GLINT_PERIOD_MS
                    val glintPath = requireNotNull(contourPathCache).glint(
                        pathToDraw,
                        glintProgress,
                        RecognitionContourMaterialCandidate.GOLD_GLINT_ARC_RATIO,
                    )
                    if (!glintPath.isEmpty) {
                        drawPath(
                            glintPath,
                            Brush.linearGradient(
                                colors = listOf(.1f, .9f, 1f, .9f, .1f).map { alpha ->
                                    Color(RecognitionContourMaterialCandidate.GOLD_GLINT_COLOR).copy(
                                        alpha = alpha * coreAlpha * RecognitionContourMaterialCandidate.GOLD_GLINT_INTENSITY,
                                    )
                                },
                                start = gradientStart,
                                end = gradientEnd,
                            ),
                            style = Stroke(
                                width = maxOf(1.4f.dp.toPx(), coreWidth * .95f),
                                cap = StrokeCap.Round,
                                join = StrokeJoin.Round,
                            ),
                        )
                        glintDrawn = true
                    }
                }
            }
            val activeScene = sceneFrame
            val contourTargetProgress = when (activeScene?.stage) {
                RecognitionSceneStage.CONTOUR_A -> 1f / 3f
                RecognitionSceneStage.CONTOUR_B -> 2f / 3f
                RecognitionSceneStage.CONTOUR_C -> 1f
                else -> null
            }
            if (emitCanvasRenderReceipts && activeScene != null && contourTargetProgress != null &&
                activeScene.stageProgress >= .999f && growthProgress + .0001f >= contourTargetProgress &&
                pathToDraw != null && goldCoreDrawn && maskSha256.isNotBlank() && maskVersion >= 0L &&
                !fishPathId.isNullOrBlank() && contourReceiptStagesAccepted.add(activeScene.stage)
            ) {
                val receipt = RecognitionContourRenderReceipt(
                    identity = activeScene.identity,
                    stage = activeScene.stage,
                    maskSha256 = maskSha256,
                    maskVersion = maskVersion,
                    geometryVersion = activeScene.geometryVersion,
                    fishPathId = fishPathId,
                    stageProgress = activeScene.stageProgress,
                    renderedContourProgress = growthProgress,
                    contourStrokeDrawn = true,
                    drawPassSequence = drawPassSequence,
                )
                if (latestOnContourRenderComplete.value?.invoke(receipt) != true) {
                    contourReceiptStagesAccepted.remove(activeScene.stage)
                }
            }
            if (emitCanvasRenderReceipts && activeScene?.stage == RecognitionSceneStage.FISH_GOLD_PEAK &&
                activeScene.stageProgress >= .999f && growthProgress >= .999f && pathToDraw != null &&
                goldCoreDrawn && softGlowDrawn && outerHaloDrawn && glintDrawn &&
                maskSha256.isNotBlank() && maskVersion >= 0L && !fishPathId.isNullOrBlank() &&
                !goldReceiptAccepted.get()
            ) {
                val receipt = RecognitionFishGoldRenderReceipt(
                    identity = activeScene.identity,
                    stage = activeScene.stage,
                    maskSha256 = maskSha256,
                    maskVersion = maskVersion,
                    geometryVersion = activeScene.geometryVersion,
                    fishPathId = fishPathId,
                    renderedProgress = activeScene.stageProgress,
                    contourDrawn = true,
                    goldCoreDrawn = goldCoreDrawn,
                    softGlowDrawn = softGlowDrawn,
                    outerHaloDrawn = outerHaloDrawn,
                    glintDrawn = glintDrawn,
                    drawPassSequence = drawPassSequence,
                )
                if (latestOnGoldRenderComplete.value?.invoke(receipt) == true) goldReceiptAccepted.set(true)
            }
    }
}

/** Extracts a wrapped arc from the current Mask path for the contour confirmation glint. */
internal fun recognitionContourGlintPath(
    path: AndroidPath,
    progress: Float,
    arcRatio: Float,
): AndroidPath {
    return RecognitionContourPathCache(path.asComposePath()).glint(
        displayPath = path.asComposePath(), progress = progress, arcRatio = arcRatio,
    ).asAndroidPath()
}

private fun DrawScope.drawLocalContourBlur(
    path: Path,
    color: Color,
    widthPx: Float,
    blurRadiusPx: Float,
    blurPaints: RecognitionBlurPaintCache,
): Boolean {
    val paint = blurPaints.obtain(color, widthPx, blurRadiusPx)
    if (paint != null) {
        drawIntoCanvas { canvas ->
            canvas.nativeCanvas.drawPath(path.asAndroidPath(), paint)
        }
        return true
    }
    if (widthPx <= 0f || color.alpha <= 0f) return false
    drawPath(
        path = path,
        color = color.copy(alpha = (color.alpha * 0.65f).coerceIn(0f, 1f)),
        style = Stroke(width = widthPx, cap = StrokeCap.Round, join = StrokeJoin.Round),
    )
    return true
}
