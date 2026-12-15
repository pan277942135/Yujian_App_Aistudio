package com.yujian.ai.ui.home.aquaglass

import android.graphics.Bitmap
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asAndroidBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.layer.GraphicsLayer
import androidx.compose.ui.graphics.layer.drawLayer
import androidx.compose.ui.graphics.rememberGraphicsLayer
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.yujian.ai.ui.components.RemoteImage
import com.yujian.ai.ui.home.toFishPhotoBoundingBox
import kotlinx.coroutines.delay
import kotlin.math.roundToInt

/**
 * One Aqua Glass achievement card.
 *
 * Layer order is frozen (`08_ANDROID_CONTRACT/Android.md`): photo under-layer > wave panel > frame
 * optics > text. The photo under-layer is recorded into a graphics layer and snapshotted once per
 * settled card, because both AGSL programs need the composed pixels (`uUnder`). If a program or the
 * snapshot is unavailable the frozen RGBA map is drawn instead.
 */
@Composable
internal fun AquaGlassHeroCard(
    item: HomeAchievementItem,
    layout: AquaGlassLayout,
    maps: AquaGlassFrozenMaps,
    opticsMode: AquaGlassOpticsMode,
    resolveImageUrl: (String?) -> String?,
    accessToken: String,
    onCatchClick: (String) -> Unit,
    modifier: Modifier = Modifier,
    compact: Boolean = false,
) {
    val density = LocalDensity.current
    val cardW = layout.heroWidthDp
    val cardH = layout.heroHeightDp
    val corner = layout.heroCornerRadiusDp
    val catch = item.catch

    var photoReady by remember(item.recordId) { mutableStateOf(false) }
    var underBitmap by remember(item.recordId) { mutableStateOf<Bitmap?>(null) }
    val underLayer: GraphicsLayer = rememberGraphicsLayer()

    val cardPrograms = remember(opticsMode, maps.waveSource, maps.frameSource) {
        if (opticsMode == AquaGlassOpticsMode.SHADER_RUNTIME && maps.hasCardPrograms) {
            runCatching { AquaGlassCardPrograms(maps.waveSource!!, maps.frameSource!!) }.getOrNull()
        } else {
            null
        }
    }

    LaunchedEffect(photoReady, cardW, cardH, item.recordId, cardPrograms != null) {
        if (!photoReady || cardPrograms == null) return@LaunchedEffect
        delay(90)
        underBitmap = runCatching { underLayer.toImageBitmap().asAndroidBitmap() }.getOrNull()
    }

    val panel = layout.panelRectDp()
    val compositionHint = catch.compositionHint
    val bbox = remember(compositionHint) { compositionHint?.toFishPhotoBoundingBox() }

    Box(
        modifier = modifier
            .size(cardW.dp, cardH.dp)
            .testTag(if (compact) "aqua-home-side-card" else "aqua-home-hero-card")
            .semantics { contentDescription = "${item.title} ${catch.speciesName}" }
            .clickable { onCatchClick(item.recordId) },
    ) {
        // ---- frozen shadow + bloom, drawn under the glass edge ----------------------------
        Canvas(Modifier.fillMaxSize()) {
            val padX = size.width * 35f / 555f
            val padY = size.height * 35f / 744f
            maps.cardShadow?.let {
                drawFrozenMap(it, size.width + 2 * padX, size.height + 2 * padY, -padX, -padY)
            }
            maps.cardBloom?.let {
                drawFrozenMap(it, size.width + 2 * padX, size.height + 2 * padY, -padX, -padY)
            }
        }

        Box(
            modifier = Modifier
                .fillMaxSize()
                .clip(RoundedCornerShape(corner.dp))
                .background(Color(0xFF0E3A44)),
        ) {
            // ---- photo under-layer ------------------------------------------------------
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .drawWithContent {
                        underLayer.record { this@drawWithContent.drawContent() }
                        drawLayer(underLayer)
                    },
            ) {
                RemoteImage(
                    url = resolveImageUrl(catch.imageUrl),
                    modifier = Modifier.fillMaxSize().testTag("aqua-home-hero-photo"),
                    contentDescription = catch.speciesName,
                    // No trusted subject -> conservative fit with same-source band fusion;
                    // trusted subject -> the inherited planner decides fill or keep.
                    contentScale = if (bbox == null) ContentScale.Fit else ContentScale.Crop,
                    preservePortraitWithFitBackdrop = bbox == null,
                    authToken = accessToken,
                    cacheIdentity = catch.id,
                    smartFishPhoto = bbox != null,
                    fishBoundingBox = bbox,
                    fishSubjectAmbiguous = compositionHint?.ambiguous == true,
                    fishPhotoSourceVersion = catch.imageUrl,
                    onLoadResult = { photoReady = it },
                )
            }

            // ---- wave information panel ---------------------------------------------------
            // The frozen RGBA map is always drawn first: if the AGSL pass cannot bind on this
            // device, the card still shows the authored glass instead of a hole.
            maps.waveFallback?.let { wave ->
                Image(
                    bitmap = wave.asImageBitmap(),
                    contentDescription = null,
                    modifier = Modifier
                        .offset(panel.left.dp, panel.top.dp)
                        .size(panel.width.dp, panel.height.dp)
                        .testTag("aqua-home-wave-fallback"),
                    contentScale = ContentScale.FillBounds,
                )
            }
            val under = underBitmap
            if (cardPrograms != null && under != null) {
                val origin = with(density) {
                    androidx.compose.ui.geometry.Offset(panel.left.dp.toPx(), panel.top.dp.toPx())
                }
                val panelSizePx = with(density) { Size(panel.width.dp.toPx(), panel.height.dp.toPx()) }
                val refractPx = with(density) {
                    (WAVE_REFRACT_REF_PX * layout.scale / AquaGlassReference.PX_PER_DP).dp.toPx()
                }
                val blurPx = with(density) {
                    (WAVE_BLUR_REF_PX * layout.scale / AquaGlassReference.PX_PER_DP).dp.toPx()
                }
                Canvas(Modifier.fillMaxSize().testTag("aqua-home-wave-shader")) {
                    cardPrograms.drawWave(
                        scope = this,
                        maps = maps,
                        under = under,
                        panelOriginPx = origin,
                        panelSizePx = panelSizePx,
                        refractPx = refractPx,
                        blurPx = blurPx,
                    )
                }
            }

            // ---- frame optics -------------------------------------------------------------
            maps.frameFallback?.let { frame ->
                Image(
                    bitmap = frame.asImageBitmap(),
                    contentDescription = null,
                    modifier = Modifier.fillMaxSize().testTag("aqua-home-frame-fallback"),
                    contentScale = ContentScale.FillBounds,
                )
            }
            if (cardPrograms != null && under != null) {
                val refractPx = with(density) {
                    (FRAME_REFRACT_REF_PX * layout.scale / AquaGlassReference.PX_PER_DP).dp.toPx()
                }
                Canvas(Modifier.fillMaxSize().testTag("aqua-home-frame-shader")) {
                    cardPrograms.drawFrame(
                        scope = this,
                        maps = maps,
                        under = under,
                        sizePx = Size(size.width, size.height),
                        refractPx = refractPx,
                    )
                }
            }

            // ---- text, always last --------------------------------------------------------
            AquaGlassPanelText(item = item, layout = layout, compact = compact)
        }
    }
}

@Composable
private fun AquaGlassPanelText(
    item: HomeAchievementItem,
    layout: AquaGlassLayout,
    compact: Boolean,
) {
    val w = layout.heroWidthDp
    val h = layout.heroHeightDp
    fun x(refPx: Float) = (refPx - AquaGlassReference.HERO_LEFT_PX) / AquaGlassReference.HERO_W_PX * w
    fun y(refPx: Float) = (refPx - AquaGlassReference.HERO_TOP_PX) / AquaGlassReference.HERO_H_PX * h

    val metricText = remember(item.recordId, item.primaryMetric, item.unit) {
        buildAnnotatedString {
            val value = item.primaryMetric
            if (value != null) {
                append(formatMetric(value))
                item.unit?.let {
                    append(" ")
                    pushStyle(SpanStyle(fontSize = AquaGlassReference.HERO_UNIT_SP.sp))
                    append(it)
                    pop()
                }
            } else {
                append("—")
            }
        }
    }

    BaselineText(
        text = item.title,
        style = AquaGlassType.heroTitle,
        baselineDp = y(1229f),
        modifier = Modifier.offset(x(207f).dp, 0.dp).testTag("aqua-home-hero-title"),
        maxWidthDp = x(503f) - x(207f),
    )
    BaselineAnnotatedText(
        text = metricText,
        style = AquaGlassType.heroMetric,
        baselineDp = y(1297f),
        modifier = Modifier.offset(x(207f).dp, 0.dp).testTag("aqua-home-hero-metric"),
        maxWidthDp = x(420f) - x(207f),
    )
    if (!compact) {
        Box(
            modifier = Modifier
                .offset(x(430f).dp, y(1258f).dp)
                .size(x(4f).coerceAtLeast(1f).dp, (y(1300f) - y(1258f)).dp)
                .background(AquaGlassReference.HERO_SECONDARY_COLOR.copy(alpha = 0.35f)),
        )
        item.secondaryLine?.let { line ->
            BaselineText(
                text = line,
                style = AquaGlassType.heroSecondary,
                baselineDp = y(1286f),
                modifier = Modifier.offset(x(460f).dp, 0.dp).testTag("aqua-home-hero-secondary"),
                maxWidthDp = x(642f) - x(460f),
            )
        }
        item.metadataLine?.let { line ->
            Box(
                modifier = Modifier
                    .offset(x(210f).dp, y(1322f).dp)
                    .size(x(9f).coerceAtLeast(2f).dp)
                    .background(AquaGlassReference.HERO_LOCATION_COLOR.copy(alpha = 0.5f), RoundedCornerShape(50)),
            )
            BaselineText(
                text = line,
                style = AquaGlassType.heroLocation,
                baselineDp = y(1337f),
                modifier = Modifier.offset(x(244f).dp, 0.dp).testTag("aqua-home-hero-metadata"),
                maxWidthDp = x(626f) - x(244f),
            )
        }
    }
}

private fun Float.roundToIntSafe(): Int = if (isFinite()) roundToInt() else 0