package com.yujian.ai.ui.components

import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Matrix
import android.graphics.Paint
import android.graphics.RectF
import android.util.Log
import android.util.LruCache
import androidx.compose.foundation.Image
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.background
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asAndroidBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.Alignment
import androidx.compose.foundation.layout.size
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.unit.dp
import com.yujian.ai.recognition.ui.R
import com.yujian.ai.ui.designsystem.color.YuJianColors
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import com.yujian.ai.ui.imagery.FishPhotoBoundingBox
import com.yujian.ai.ui.imagery.FishPhotoCropPlan
import com.yujian.ai.ui.imagery.FishPhotoCropPlanner
import com.yujian.ai.ui.imagery.FishPhotoDisplayMode
import com.yujian.ai.ui.imagery.PhotoCropRect
import kotlin.math.max
import kotlin.math.roundToInt

internal data class RenderedFishPhoto(
    val bitmap: Bitmap,
    val plan: FishPhotoCropPlan,
    val cacheKey: String,
)

/** Bounded cache for display-only variants. Entries include source and crop algorithm versions. */
internal object FishPhotoDerivativeCache {
    private const val MAX_BYTES = 32 * 1024 * 1024
    private val cache = object : LruCache<String, Bitmap>(MAX_BYTES) {
        override fun sizeOf(key: String, value: Bitmap): Int = value.byteCount
    }

    @Synchronized fun get(key: String): Bitmap? = cache.get(key)
    @Synchronized fun put(key: String, bitmap: Bitmap) { cache.put(key, bitmap) }
}

internal object FishPhotoRenderer {
    const val BACKDROP_PARAMETERS_VERSION = "source-edge-extension-fusion-v4"
    private const val MAX_OUTPUT_EDGE_PX = 2048
    private const val MIN_FUSION_BAND_PX = 2f
    /**
     * The edge band continues the photo's own edge colour at the seam but must not read as a
     * smeared copy of whatever object happens to touch that edge, so it peaks below full opacity
     * and hands over to the low-frequency same-source field.
     */
    private const val EDGE_BAND_PEAK_ALPHA = 0xAA
    private const val FUSION_EDGE_STRIP_RATIO = 0.03f

    fun cacheKey(
        sourceVersion: String,
        targetWidthPx: Int,
        targetHeightPx: Int,
        boundingBox: FishPhotoBoundingBox?,
        primaryAmbiguous: Boolean,
        allowSubjectCrop: Boolean = true,
        displayConfidenceThreshold: Float = FishPhotoCropPlanner.DISPLAY_CROP_CONFIDENCE_THRESHOLD,
        coverageFillThreshold: Float = FishPhotoCropPlanner.COVERAGE_FILL_THRESHOLD,
        subjectRetentionThreshold: Float = FishPhotoCropPlanner.SUBJECT_RETENTION_FILL_THRESHOLD,
        sourceWidthPx: Int? = null,
        sourceHeightPx: Int? = null,
    ): String = buildString {
        append(sourceVersion).append('|')
        append("source=").append(sourceWidthPx ?: 0).append('x').append(sourceHeightPx ?: 0).append('|')
        append(targetWidthPx).append('x').append(targetHeightPx).append('|')
        append("aspect=").append(targetWidthPx.toFloat() / targetHeightPx.coerceAtLeast(1)).append('|')
        append(FishPhotoCropPlanner.ALGORITHM_VERSION).append('|')
        append(FishPhotoCropPlanner.BBOX_COORDINATE_VERSION).append('|')
        append(BACKDROP_PARAMETERS_VERSION).append('|')
        append("ambiguous=").append(primaryAmbiguous).append('|')
        append("crop=").append(allowSubjectCrop).append('|')
        append("confidenceThreshold=").append(displayConfidenceThreshold).append('|')
        append("coverageFillThreshold=").append(coverageFillThreshold).append('|')
        append("subjectRetentionThreshold=").append(subjectRetentionThreshold).append('|')
        append(boundingBox?.version ?: "no-bbox").append('|')
        append(boundingBox?.coordinateSpace?.name ?: "none").append('|')
        append(boundingBox?.exifOrientation?.value ?: 1).append('|')
        append(boundingBox?.confidence ?: -1f).append('|')
        boundingBox?.box?.let { append(it.x1).append(',').append(it.y1).append(',').append(it.x2).append(',').append(it.y2) }
    }

    fun render(
        source: Bitmap,
        targetWidthPx: Int,
        targetHeightPx: Int,
        sourceVersion: String,
        boundingBox: FishPhotoBoundingBox? = null,
        primaryAmbiguous: Boolean = false,
        allowSubjectCrop: Boolean = true,
        displayConfidenceThreshold: Float = FishPhotoCropPlanner.DISPLAY_CROP_CONFIDENCE_THRESHOLD,
        coverageFillThreshold: Float = FishPhotoCropPlanner.COVERAGE_FILL_THRESHOLD,
        subjectRetentionThreshold: Float = FishPhotoCropPlanner.SUBJECT_RETENTION_FILL_THRESHOLD,
    ): RenderedFishPhoto {
        require(source.width > 0 && source.height > 0)
        val width = targetWidthPx.coerceAtLeast(1)
        val height = targetHeightPx.coerceAtLeast(1)
        val key = cacheKey(
            sourceVersion,
            width,
            height,
            boundingBox,
            primaryAmbiguous,
            allowSubjectCrop,
            displayConfidenceThreshold,
            coverageFillThreshold,
            subjectRetentionThreshold,
            source.width,
            source.height,
        )
        val (outputWidth, outputHeight) = boundedOutputSize(width, height)
        val plan = FishPhotoCropPlanner.plan(
            sourceWidthPx = source.width,
            sourceHeightPx = source.height,
            targetAspectRatio = outputWidth.toFloat() / outputHeight,
            boundingBox = boundingBox,
            primaryAmbiguous = primaryAmbiguous,
            allowSubjectCrop = allowSubjectCrop,
            displayConfidenceThreshold = displayConfidenceThreshold,
            coverageFillThreshold = coverageFillThreshold,
            subjectRetentionThreshold = subjectRetentionThreshold,
        )
        Log.d(
            "FishPhotoCrop",
            "mode=${plan.mode}; reason=${plan.fallbackReason}; margin=${plan.marginLevelPercent}; " +
                "coverageSafe=${plan.coverageSafe}; retention=${plan.subjectRetention}; " +
                "retentionThreshold=${plan.subjectRetentionThreshold}; " +
                "attempts=${plan.attemptedMarginLevels}; source=${source.width}x${source.height}; target=${width}x${height}",
        )
        val cached = FishPhotoDerivativeCache.get(key)
        if (cached != null) return RenderedFishPhoto(cached, plan, key)

        val output = Bitmap.createBitmap(outputWidth, outputHeight, Bitmap.Config.ARGB_8888)
        val canvas = Canvas(output)
        val paint = Paint(Paint.ANTI_ALIAS_FLAG or Paint.FILTER_BITMAP_FLAG).apply {
            isDither = true
        }
        if (plan.mode == FishPhotoDisplayMode.SUBJECT_SAFE_FILL && plan.cropRect != null) {
            val rect = plan.cropRect
            val scale = outputWidth.toFloat() / rect.width
            val matrix = Matrix().apply {
                setScale(scale, scale)
                postTranslate(-rect.left * scale, -rect.top * scale)
            }
            canvas.drawBitmap(source, matrix, paint)
        } else {
            // FULL_FRAME_NATURAL_FUSION: the complete, undistorted photo stays sharp at full
            // opacity. Only the uncovered band is filled, using the photo's own adjacent edge
            // colors (stretched outward with an alpha falloff) over a low-frequency same-source
            // field. No flat plate, no mirrored or repeated fish, no hard seam at the photo edge.
            drawNaturalFusion(canvas, source, outputWidth, outputHeight, paint)
        }
        FishPhotoDerivativeCache.put(key, output)
        return RenderedFishPhoto(output, plan, key)
    }

    /**
     * Fills only the uncovered band with the same photo's own edge content.
     *
     * Layers, bottom to top:
     *  1. a very low-frequency cover-scaled field of the same photo (no structure, no flat navy);
     *  2. the outermost strip of each adjacent photo edge, stretched outward with a quadratic
     *     alpha falloff, so the first pixels next to the sharp photo continue its exact edge color;
     *  3. the untouched sharp photo, fitted and centred.
     */
    private fun drawNaturalFusion(
        canvas: Canvas,
        source: Bitmap,
        width: Int,
        height: Int,
        paint: Paint,
    ) {
        drawLowFrequencyField(canvas, source, width, height)

        val fitScale = minOf(width.toFloat() / source.width, height.toFloat() / source.height)
        val fitWidth = source.width * fitScale
        val fitHeight = source.height * fitScale
        val left = (width - fitWidth) / 2f
        val top = (height - fitHeight) / 2f
        val fitRect = RectF(left, top, left + fitWidth, top + fitHeight)

        val bandSide = (width - fitWidth) / 2f
        val bandTop = (height - fitHeight) / 2f
        val stripX = edgeStripWidth(source.width)
        val stripY = edgeStripWidth(source.height)
        if (bandSide >= MIN_FUSION_BAND_PX) {
            drawEdgeBand(
                canvas, source, seam = left, outer = 0f, crossExtent = height, horizontal = true,
                sourceX = 0, sourceY = 0, sourceWidth = stripX, sourceHeight = source.height,
            )
            drawEdgeBand(
                canvas, source, seam = left + fitWidth, outer = width.toFloat(), crossExtent = height,
                horizontal = true, sourceX = source.width - stripX, sourceY = 0,
                sourceWidth = stripX, sourceHeight = source.height,
            )
        }
        if (bandTop >= MIN_FUSION_BAND_PX) {
            drawEdgeBand(
                canvas, source, seam = top, outer = 0f, crossExtent = width, horizontal = false,
                sourceX = 0, sourceY = 0, sourceWidth = source.width, sourceHeight = stripY,
            )
            drawEdgeBand(
                canvas, source, seam = top + fitHeight, outer = height.toFloat(), crossExtent = width,
                horizontal = false, sourceX = 0, sourceY = source.height - stripY,
                sourceWidth = source.width, sourceHeight = stripY,
            )
        }

        paint.alpha = 255
        canvas.drawBitmap(source, null, fitRect, paint)
    }

    /** Coarse same-source colour field. 48px max edge upscaled bilinearly is a cheap soft blur. */
    private fun drawLowFrequencyField(canvas: Canvas, source: Bitmap, width: Int, height: Int) {
        val target = 48
        val scale = minOf(1f, target.toFloat() / max(source.width, source.height))
        val lowWidth = max(1, (source.width * scale).roundToInt())
        val lowHeight = max(1, (source.height * scale).roundToInt())
        val low = Bitmap.createScaledBitmap(source, lowWidth, lowHeight, true)
        val cover = max(width.toFloat() / lowWidth, height.toFloat() / lowHeight)
        val drawWidth = lowWidth * cover
        val drawHeight = lowHeight * cover
        val rect = RectF(
            (width - drawWidth) / 2f,
            (height - drawHeight) / 2f,
            (width + drawWidth) / 2f,
            (height + drawHeight) / 2f,
        )
        val paint = Paint(Paint.ANTI_ALIAS_FLAG or Paint.FILTER_BITMAP_FLAG).apply { isDither = true }
        canvas.drawBitmap(low, null, rect, paint)
        if (low !== source) low.recycle()
    }

    /**
     * One uncovered band between [seam] (shared with the sharp photo) and [outer] (the card edge).
     *
     * The photo's own outermost strip is stretched outwards exactly once, then masked with a
     * gradient that holds full opacity at the seam and falls to zero at the card edge. Stretching
     * once (instead of repeating the strip) keeps the extension free of repeated stripes or
     * duplicated fish textures, and the gradient keeps the seam invisible.
     */
    private fun drawEdgeBand(
        canvas: Canvas,
        source: Bitmap,
        seam: Float,
        outer: Float,
        crossExtent: Int,
        horizontal: Boolean,
        sourceX: Int,
        sourceY: Int,
        sourceWidth: Int,
        sourceHeight: Int,
    ) {
        val stripWidth = sourceWidth.coerceIn(1, source.width)
        val stripHeight = sourceHeight.coerceIn(1, source.height)
        val strip = runCatching {
            Bitmap.createBitmap(
                source,
                sourceX.coerceIn(0, source.width - stripWidth),
                sourceY.coerceIn(0, source.height - stripHeight),
                stripWidth,
                stripHeight,
            )
        }.getOrNull() ?: return
        val band = if (horizontal) {
            RectF(minOf(seam, outer), 0f, maxOf(seam, outer), crossExtent.toFloat())
        } else {
            RectF(0f, minOf(seam, outer), crossExtent.toFloat(), maxOf(seam, outer))
        }
        if (band.width() < 1f || band.height() < 1f) {
            if (strip !== source) strip.recycle()
            return
        }
        // Collapse the strip along the extension axis first: the band keeps the photo's local
        // edge colour per column/row but loses recognisable structures (a hairline, a hand or a
        // face edge must not be smeared outwards as a visible streak).
        val smoothed = runCatching {
            if (horizontal) {
                Bitmap.createScaledBitmap(strip, 2, strip.height, true)
            } else {
                Bitmap.createScaledBitmap(strip, strip.width, 2, true)
            }
        }.getOrNull() ?: strip
        val layer = canvas.saveLayer(band, null)
        val paint = Paint(Paint.ANTI_ALIAS_FLAG or Paint.FILTER_BITMAP_FLAG).apply { isDither = true }
        // One stretch, no repetition: the strip keeps its own aspect along the band and is
        // stretched only along the extension direction.
        canvas.drawBitmap(smoothed, null, band, paint)

        val from = if (horizontal) seam else seam
        val shader = android.graphics.LinearGradient(
            if (horizontal) from else band.left,
            if (horizontal) band.top else from,
            if (horizontal) outer else band.left,
            if (horizontal) band.top else outer,
            intArrayOf(EDGE_BAND_PEAK_ALPHA, android.graphics.Color.TRANSPARENT),
            floatArrayOf(0f, 1f),
            android.graphics.Shader.TileMode.CLAMP,
        )
        val mask = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            this.shader = shader
            xfermode = android.graphics.PorterDuffXfermode(android.graphics.PorterDuff.Mode.DST_IN)
        }
        canvas.drawRect(band, mask)
        canvas.restoreToCount(layer)
        if (smoothed !== strip && smoothed !== source) smoothed.recycle()
        if (strip !== source) strip.recycle()
    }

    private fun edgeStripWidth(extent: Int): Int = max(1, (extent * FUSION_EDGE_STRIP_RATIO).roundToInt())

    fun outputAspectRatio(width: Int, height: Int): Float {
        val (outputWidth, outputHeight) = boundedOutputSize(width.coerceAtLeast(1), height.coerceAtLeast(1))
        return outputWidth.toFloat() / outputHeight
    }

    private fun boundedOutputSize(width: Int, height: Int): Pair<Int, Int> {
        val scale = minOf(1f, MAX_OUTPUT_EDGE_PX.toFloat() / max(width, height))
        return max(1, (width * scale).roundToInt()) to max(1, (height * scale).roundToInt())
    }
}

@Composable
fun FishPhotoErrorPlaceholder() {
    Box(
        Modifier.fillMaxSize().background(YuJianColors.MistBlueGray.copy(alpha = 0.24f)),
        contentAlignment = Alignment.Center,
    ) {
        Image(
            painter = painterResource(R.drawable.image_error_v12),
            contentDescription = null,
            modifier = Modifier.size(44.dp).alpha(0.58f),
        )
    }
}

@Composable
fun FishPhotoBitmapImage(
    bitmap: ImageBitmap,
    modifier: Modifier,
    contentDescription: String?,
    boundingBox: FishPhotoBoundingBox? = null,
    primaryAmbiguous: Boolean = false,
    allowSubjectCrop: Boolean = true,
    onRenderGeometry: ((PhotoCropRect?, Boolean) -> Unit)? = null,
) {
    BoxWithConstraints(modifier = modifier) {
        val density = LocalDensity.current
        val width = with(density) { maxWidth.toPx() }.takeIf { it.isFinite() }?.toInt()?.coerceAtLeast(1) ?: 480
        val height = with(density) { maxHeight.toPx() }.takeIf { it.isFinite() }?.toInt()?.coerceAtLeast(1) ?: 480
        val androidBitmap = remember(bitmap) { bitmap.asAndroidBitmap() }
        val sourceVersion = remember(androidBitmap) {
            "bitmap-${System.identityHashCode(androidBitmap)}-${androidBitmap.generationId}-${androidBitmap.width}x${androidBitmap.height}"
        }
        val key = remember(sourceVersion, width, height, boundingBox, primaryAmbiguous, allowSubjectCrop) {
            FishPhotoRenderer.cacheKey(
                sourceVersion,
                width,
                height,
                boundingBox,
                primaryAmbiguous,
                allowSubjectCrop,
                sourceWidthPx = androidBitmap.width,
                sourceHeightPx = androidBitmap.height,
            )
        }
        val targetAspect = width.toFloat() / height.coerceAtLeast(1)
        var rendered by remember(sourceVersion, boundingBox, primaryAmbiguous, allowSubjectCrop, targetAspect) {
            mutableStateOf(
                FishPhotoDerivativeCache.get(key)?.let { cached ->
                    RenderedFishPhoto(
                        cached,
                        FishPhotoCropPlanner.plan(
                            androidBitmap.width,
                            androidBitmap.height,
                            FishPhotoRenderer.outputAspectRatio(width, height),
                            boundingBox,
                            primaryAmbiguous,
                            allowSubjectCrop,
                        ),
                        key,
                    )
                },
            )
        }
        LaunchedEffect(key, androidBitmap, width, height, boundingBox, primaryAmbiguous, allowSubjectCrop) {
            val cached = FishPhotoDerivativeCache.get(key)
            rendered = cached?.let {
                RenderedFishPhoto(
                    it,
                    FishPhotoCropPlanner.plan(
                        androidBitmap.width,
                        androidBitmap.height,
                        FishPhotoRenderer.outputAspectRatio(width, height),
                        boundingBox,
                        primaryAmbiguous,
                        allowSubjectCrop,
                    ),
                    key,
                )
            } ?: runCatching {
                withContext(Dispatchers.Default) {
                    FishPhotoRenderer.render(
                        source = androidBitmap,
                        targetWidthPx = width,
                        targetHeightPx = height,
                        sourceVersion = sourceVersion,
                        boundingBox = boundingBox,
                        primaryAmbiguous = primaryAmbiguous,
                        allowSubjectCrop = allowSubjectCrop,
                    )
                }
            }.onFailure { Log.w("FishPhotoCrop", "bitmap_render_failed", it) }.getOrNull()
        }
        val cachedRender = remember(key, androidBitmap) {
            FishPhotoDerivativeCache.get(key)?.let { cached ->
                RenderedFishPhoto(
                    cached,
                    FishPhotoCropPlanner.plan(
                        androidBitmap.width,
                        androidBitmap.height,
                        FishPhotoRenderer.outputAspectRatio(width, height),
                        boundingBox,
                        primaryAmbiguous,
                        allowSubjectCrop,
                    ),
                    key,
                )
            }
        }
        val image = cachedRender ?: rendered
        val activePlan = image?.plan ?: remember(
            androidBitmap, width, height, boundingBox, primaryAmbiguous, allowSubjectCrop,
        ) {
            FishPhotoCropPlanner.plan(
                androidBitmap.width,
                androidBitmap.height,
                FishPhotoRenderer.outputAspectRatio(width, height),
                boundingBox,
                primaryAmbiguous,
                allowSubjectCrop,
            )
        }
        LaunchedEffect(image?.cacheKey, activePlan) {
            onRenderGeometry?.invoke(activePlan.cropRect, image != null)
        }
        if (image == null) {
            // Keep the actual capture visible while its derived crop rasterizes. Geometry
            // readiness is reported from the plan/layout and does not depend on this job.
            Image(
                bitmap = bitmap,
                contentDescription = contentDescription,
                modifier = Modifier.fillMaxSize().testTag("fish-photo-source-fit-fallback"),
                contentScale = ContentScale.Fit,
            )
        } else {
            Image(
                bitmap = image.bitmap.asImageBitmap(),
                contentDescription = contentDescription,
                modifier = Modifier.fillMaxSize().testTag("fish-photo-${image.plan.mode.name.lowercase()}"),
                contentScale = ContentScale.Crop,
            )
        }
    }
}
