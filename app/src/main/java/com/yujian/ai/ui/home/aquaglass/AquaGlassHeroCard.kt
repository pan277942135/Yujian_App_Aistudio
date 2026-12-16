package com.yujian.ai.ui.home.aquaglass

import android.graphics.Bitmap
import android.graphics.Canvas as AndroidCanvas
import android.os.Build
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
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asAndroidBitmap
import androidx.compose.ui.graphics.drawscope.drawIntoCanvas
import androidx.compose.ui.graphics.nativeCanvas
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
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.yujian.ai.ui.components.RemoteImage
import com.yujian.ai.ui.home.toFishPhotoBoundingBox
import kotlinx.coroutines.withContext
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlin.math.roundToInt

/**
 * One Aqua Glass achievement card.
 *
 * Layer order is frozen (`08_ANDROID_CONTRACT/Android.md`): photo under-layer > wave panel > frame
 * optics > text.
 *
 * R1-06: the render flags are no longer guessed here. The card captures the real intrinsic size of
 * the decoded photo via [RemoteImage.onIntrinsicSize], runs [decideAquaGlassPhoto] (which calls the
 * inherited `FishPhotoCropPlanner`), and then feeds the resulting decision back into the renderer.
 * The decision's [AquaGlassPhotoDecision.planId] is logged next to the flags, so the evidence can
 * prove that the production render and the tested plan are the same object.
 *
 * R1-04: each optical layer is *either* shader *or* frozen RGBA fallback, never both. The under-layer
 * snapshot is taken when the photo is actually ready (frame commit), not after a guessed delay.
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
    var sourceSize by remember(item.recordId) { mutableStateOf<Pair<Int, Int>?>(null) }
    var c1Bitmap by remember(item.recordId) { mutableStateOf<Bitmap?>(null) }
    var c1BitmapKey by remember(item.recordId) { mutableStateOf<AquaGlassCardCacheKey?>(null) }
    var frameBound by remember(item.recordId) { mutableStateOf(false) }
    // R3-13: the wave program is drawn on the hardware Compose canvas (RuntimeShader needs it); the
    // software C0 -> C1 composite can only carry the frozen map.
    var waveBound by remember(item.recordId) { mutableStateOf(false) }
    var waveOrigin by remember(item.recordId) { mutableStateOf(androidx.compose.ui.geometry.Offset.Zero) }
    var waveSize by remember(item.recordId) { mutableStateOf(Size.Zero) }
    var layerKey by remember(item.recordId) { mutableStateOf(0) }
    var planBitmap by remember(item.recordId) { mutableStateOf<Bitmap?>(null) }
    var planBitmapDecoded by remember(item.recordId) { mutableStateOf(false) }
    var planDrawWidth by remember(item.recordId) { mutableStateOf(0) }
    var planDrawHeight by remember(item.recordId) { mutableStateOf(0) }
    val underLayer: GraphicsLayer = rememberGraphicsLayer()

    val runtimeOptics = Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU &&
        opticsMode == AquaGlassOpticsMode.SHADER_RUNTIME && maps.hasCardPrograms
    val cardPrograms = remember(runtimeOptics, maps.waveSource, maps.frameSource) {
        if (runtimeOptics && Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            runCatching { AquaGlassCardPrograms(maps.waveSource!!, maps.frameSource!!) }.getOrNull()
        } else {
            null
        }
    }

    val compositionHint = catch.compositionHint
    val bbox = remember(compositionHint) { compositionHint?.toFishPhotoBoundingBox() }
    val ambiguous = compositionHint?.ambiguous == true

    val decision = remember(sourceSize, layout.heroWidthDp, layout.heroHeightDp, layout.heroPhotoInsetDp, bbox, ambiguous) {
        val size = sourceSize
        if (size == null) {
            null
        } else {
            decideAquaGlassPhoto(
                cardWidthDp = layout.heroWidthDp,
                cardHeightDp = layout.heroHeightDp,
                photoInsetDp = layout.heroPhotoInsetDp,
                panelRectCardDp = layout.panelRectDp(),
                sourceWidthPx = size.first,
                sourceHeightPx = size.second,
                boundingBox = bbox,
                subjectAmbiguous = ambiguous,
            )
        }
    }
    val fills = decision?.fillsCard == true && bbox != null
    val renderPlan = decision?.renderPlan

    // R2-06B: decode the source once at the plan's media-viewport pixel size and draw it through
    // the immutable plan. The planner is never invoked a second time in production.
    LaunchedEffect(renderPlan?.planHash, item.recordId, accessToken, catch.imageUrl, density.density, layout.heroWidthDp, layout.heroHeightDp) {
        val plan = renderPlan
        val url = resolveImageUrl(catch.imageUrl)
        if (plan == null) {
            planBitmap = null
            planBitmapDecoded = false
            return@LaunchedEffect
        }
        val tw = with(density) { layout.heroWidthDp.dp.toPx() }.toInt().coerceAtLeast(1)
        val th = with(density) { layout.heroHeightDp.dp.toPx() }.toInt().coerceAtLeast(1)
        planDrawWidth = tw
        planDrawHeight = th
        val decoded = withContext(kotlinx.coroutines.Dispatchers.IO) {
            runCatching { com.yujian.ai.ui.components.loadAquaGlassPlanSourceBitmap(url, accessToken, tw, th) }.getOrNull()
        }
        planBitmap = decoded
        planBitmapDecoded = true
        if (decoded != null) {
            // The decoded source is already oriented + sampled; its real size is the plan's source
            // size basis only when the plan was built from the same (cached) source size.
            android.util.Log.i(
                "KF00AquaGlass",
                "photo_plan_draw record=${item.recordId} planHash=${plan.planHash.take(12)} bitmap=${decoded.width}x${decoded.height} " +
                    "planSrc=${plan.sourceWidthPx}x${plan.sourceHeightPx} mode=${plan.fillMode}",
            )
        }
    }

    // R2-02: one identity key for the whole C0->C1 optical layer. The same key is used by
    // AquaGlassCardLayerCache so a card that was already composed (same account, photo, crop plan,
    // material, shader, manifest, density and size) reuses its C1 instead of re-running the wave
    // shader. Any identity change is a miss and recomposes once.
    val cardLayerCacheKey = remember(
        accessToken, item.recordId, catch.id, catch.imageUrl, sourceSize, cardW, cardH,
        decision?.renderPlan?.planHash, maps.manifestFingerprint(),
        // R3-04: the geometry version is part of the identity — a different solved layout means a
        // different C1, even when the photo, plan and material are unchanged.
        layout.geometryEvidence?.geometryVersion,
    ) {
        val size = sourceSize
        if (size == null) null else AquaGlassCardLayerCache.keyFor(
            accountKey = accessToken.takeIf { it.isNotBlank() }?.let { "acct-" + it.hashCode().toUInt().toString(16) } ?: "guest",
            cardId = "${item.recordId}|${catch.id}",
            photoKey = AquaGlassCardLayerCache.sha256Hex(catch.imageUrl ?: catch.id),
            sourceWidthPx = size.first,
            sourceHeightPx = size.second,
            cropPlanHash = decision?.renderPlan?.planHash ?: "no-plan",
            materialVersion = AquaGlassCardLayerCache.MATERIAL_VERSION,
            shaderVersion = AquaGlassCardLayerCache.SHADER_VERSION,
            manifestSha256 = AquaGlassReference.FROZEN_PACK_SHA256,
            density = density.density,
            cardWidthPx = with(density) { cardW.dp.toPx() }.roundToInt(),
            cardHeightPx = with(density) { cardH.dp.toPx() }.roundToInt(),
            geometryVersion = layout.geometryEvidence?.geometryVersion ?: "no-geometry",
        )
    }
    var cardLayerCacheHit by remember(item.recordId) { mutableStateOf(false) }

    // Frame-commit driven snapshot: wait until the recorded layer actually contains the photo,
    // then compose C0 -> C1 (wave) -> frame binding once for this (record, size, plan) version.
    LaunchedEffect(photoReady, underLayer, cardW, cardH, item.recordId, cardPrograms != null, layout.scale, cardLayerCacheKey) {
        val requestedCacheKey = cardLayerCacheKey
        if (!photoReady) {
            c1Bitmap = null
            c1BitmapKey = null
            frameBound = false
            return@LaunchedEffect
        }
        withFrameNanos { }
        withFrameNanos { }
        currentCoroutineContext().ensureActive()
        val c0 = runCatching { underLayer.toImageBitmap().asAndroidBitmap() }.getOrNull()
        if (c0 == null) {
            c1Bitmap = null
            c1BitmapKey = requestedCacheKey
            frameBound = false
            return@LaunchedEffect
        }
        val programs = cardPrograms
        if (programs == null || Build.VERSION.SDK_INT < Build.VERSION_CODES.TIRAMISU) {
            c1Bitmap = c0
            c1BitmapKey = requestedCacheKey
            frameBound = false
            return@LaunchedEffect
        }
        // R2-02 hit path: identity unchanged since a previous compose -> reuse C1, do not redraw.
        // The cache hands out an immutable shared snapshot. Eviction only drops its reference.
        val cached = requestedCacheKey?.let { AquaGlassCardLayerCache.get(it) }
        if (cached != null && !cached.c1.isRecycled) {
            c1Bitmap = cached.c1
            c1BitmapKey = requestedCacheKey
            frameBound = if (cached.frameShaderReady) {
                val frameRefract = with(density) {
                    (FRAME_REFRACT_REF_PX * layout.scale / AquaGlassReference.PX_PER_DP).dp.toPx()
                }
                programs.prepareFrame(maps, cached.c1, Size(cached.c1.width.toFloat(), cached.c1.height.toFloat()), frameRefract)
            } else {
                false
            }
            cardLayerCacheHit = true
            AquaGlassMetrics.recordCardLayerCacheHit()
            // R3-13: rebind the wave program for this cached card. `uUnder` falls back to C1 here because
            // the C0 snapshot is not retained by the cache; BlendMode.SRC replaces the frozen map first.
            val hitPanel = layout.panelRectDp()
            waveOrigin = androidx.compose.ui.geometry.Offset(
                with(density) { hitPanel.left.dp.toPx() },
                with(density) { hitPanel.top.dp.toPx() },
            )
            waveSize = Size(
                with(density) { hitPanel.width.dp.toPx() },
                with(density) { hitPanel.height.dp.toPx() },
            )
            waveBound = programs.prepareWaveHardware(
                maps,
                cached.c1,
                waveOrigin,
                waveSize,
                with(density) { (WAVE_REFRACT_REF_PX * layout.scale / AquaGlassReference.PX_PER_DP).dp.toPx() },
                with(density) { (WAVE_BLUR_REF_PX * layout.scale / AquaGlassReference.PX_PER_DP).dp.toPx() },
            )
            layerKey++
            android.util.Log.i(
                "KF00AquaGlass",
                "card_layers_hit record=${item.recordId} c0=${c0.width}x${c0.height} wave=${cached.waveDrawn}/${cached.waveReason} frameBound=$frameBound layerKey=$layerKey",
            )
            return@LaunchedEffect
        }
        cardLayerCacheHit = false
        AquaGlassMetrics.recordCardLayerCacheMiss()
        val panelNow = layout.panelRectDp()
        val origin = androidx.compose.ui.geometry.Offset(
            with(density) { panelNow.left.dp.toPx() },
            with(density) { panelNow.top.dp.toPx() },
        )
        val panelSize = Size(
            with(density) { panelNow.width.dp.toPx() },
            with(density) { panelNow.height.dp.toPx() },
        )
        val refractWave = with(density) {
            (WAVE_REFRACT_REF_PX * layout.scale / AquaGlassReference.PX_PER_DP).dp.toPx()
        }
        val blurWave = with(density) {
            (WAVE_BLUR_REF_PX * layout.scale / AquaGlassReference.PX_PER_DP).dp.toPx()
        }
        // R3-13: bind the wave program for the hardware canvas. `c0` is the pure photo snapshot, which is
        // the correct refraction source; C1 below only carries the frozen map as the software fallback.
        waveOrigin = origin
        waveSize = panelSize
        waveBound = programs.prepareWaveHardware(maps, c0, origin, panelSize, refractWave, blurWave)
        val result = programs.composeWave(c0, maps, origin, panelSize, refractWave, blurWave)
        currentCoroutineContext().ensureActive()
        val c1 = result.c1
        if (c1 != null && requestedCacheKey != null) {
            // The cache stores a shared immutable copy; eviction only drops the cache reference.
            AquaGlassCardLayerCache.put(
                key = requestedCacheKey,
                c1 = c1,
                waveDrawn = result.wave.drawn,
                waveReason = result.wave.reason,
                frameShaderReady = result.frameShaderReady,
            )
        }
        c1Bitmap = c1
        c1BitmapKey = requestedCacheKey
        frameBound = if (c1 != null) {
            val frameRefract = with(density) {
                (FRAME_REFRACT_REF_PX * layout.scale / AquaGlassReference.PX_PER_DP).dp.toPx()
            }
            programs.prepareFrame(maps, c1, Size(c1.width.toFloat(), c1.height.toFloat()), frameRefract)
        } else {
            false
        }
        layerKey++
        android.util.Log.i(
            "KF00AquaGlass",
            "card_layers record=${item.recordId} c0=${c0.width}x${c0.height} wave=${result.wave.drawn}/${result.wave.reason} frameBound=$frameBound layerKey=$layerKey",
        )
    }

    val panel = layout.panelRectDp()

    LaunchedEffect(decision?.planId, item.recordId) {
        decision?.let {
            android.util.Log.i(
                "KF00AquaGlass",
                "photo_plan record=${item.recordId} ${it.planId} render=${if (fills) "FULL_BLEED" else "FIT_WITH_BANDS"} " +
                    "card=${"%.1f".format(cardW)}x${"%.1f".format(cardH)}",
            )
        }
    }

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
                val planNow = renderPlan
                val planBitmapNow = planBitmap
                if (planNow != null && planBitmapNow != null && !planBitmapNow.isRecycled) {
                    // R2-06B: draw with the immutable plan only (no second crop inference).
                    Canvas(
                        Modifier
                            .fillMaxSize()
                            .testTag("aqua-home-hero-photo"),
                    ) {
                        drawIntoCanvas { canvas ->
                            drawAquaGlassPlan(canvas.nativeCanvas, planBitmapNow, planNow, density.density)
                        }
                    }
                    SideEffect { photoReady = true }
                } else {
                    RemoteImage(
                        url = resolveImageUrl(catch.imageUrl),
                        modifier = Modifier.fillMaxSize().testTag("aqua-home-hero-photo"),
                        contentDescription = catch.speciesName,
                        // Fallback path only: while the plan source is decoding (or the plan is
                        // absent) the card shows the conservative fit. Once the plan exists the
                        // executor above draws verbatim.
                        contentScale = if (fills) ContentScale.Crop else ContentScale.Fit,
                        preservePortraitWithFitBackdrop = !fills,
                        authToken = accessToken,
                        cacheIdentity = catch.id,
                        smartFishPhoto = fills && planBitmapNow == null,
                        fishBoundingBox = if (fills) bbox else null,
                        fishSubjectAmbiguous = ambiguous,
                        fishPhotoSourceVersion = catch.imageUrl,
                        onLoadResult = { photoReady = it },
                        onIntrinsicSize = { w, h -> sourceSize = w to h },
                    )
                }
            }

            // ---- wave + frame layers: C1 already contains exactly one wave output ----------
            val c1 = c1Bitmap.takeIf { c1BitmapKey == cardLayerCacheKey }
            if (c1 != null) {
                Image(
                    bitmap = c1.asImageBitmap(),
                    contentDescription = null,
                    modifier = Modifier.fillMaxSize().testTag("aqua-home-card-c1"),
                    contentScale = ContentScale.FillBounds,
                )
                val drawFrameShader = frameBound && cardPrograms != null &&
                    Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU
                // R3-13: the wave panel is produced by the program on the hardware canvas, so the panel
                // gets real thickness/refraction instead of the flat frozen map only.
                if (waveBound && cardPrograms != null && Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                    Canvas(Modifier.fillMaxSize().testTag("aqua-home-wave-shader")) {
                        val ok = cardPrograms!!.drawWaveHardware(this, waveOrigin, waveSize)
                        if (!ok) {
                            maps.waveFallback?.let { fb ->
                                drawFrozenMap(fb, waveSize.width, waveSize.height, waveOrigin.x, waveOrigin.y)
                            }
                        }
                    }
                }
                if (drawFrameShader) {
                    Canvas(Modifier.fillMaxSize().testTag("aqua-home-frame-shader")) {
                        val ok = cardPrograms!!.drawFrame(this, Size(size.width, size.height))
                        if (!ok) {
                            // draw failed this frame: overlay the frozen RGBA frame instead of nothing
                            maps.frameFallback?.let { fb -> drawFrozenMap(fb, size.width, size.height) }
                        }
                    }
                } else {
                    maps.frameFallback?.let { frame ->
                        Image(
                            bitmap = frame.asImageBitmap(),
                            contentDescription = null,
                            modifier = Modifier.fillMaxSize().testTag("aqua-home-frame-fallback"),
                            contentScale = ContentScale.FillBounds,
                        )
                    }
                }
            } else {
                // C0 not snapshotted yet: static frozen RGBA panel + frame (not ready fallback).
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
                maps.frameFallback?.let { frame ->
                    Image(
                        bitmap = frame.asImageBitmap(),
                        contentDescription = null,
                        modifier = Modifier.fillMaxSize().testTag("aqua-home-frame-fallback"),
                        contentScale = ContentScale.FillBounds,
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
    val density = androidx.compose.ui.platform.LocalDensity.current
    val dateMeasurer = androidx.compose.ui.text.rememberTextMeasurer(cacheSize = 8)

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

    // Panel text safe rect: (50,42)-(503,180) card-local px -> dp. Every string is bounded by it.
    val safeLeft = x(AquaGlassReference.HERO_LEFT_PX + AquaGlassReference.PANEL_OFFSET_X_PX +
        AquaGlassReference.PANEL_TEXT_LEFT_PX)
    val safeRight = x(AquaGlassReference.HERO_LEFT_PX + AquaGlassReference.PANEL_OFFSET_X_PX +
        AquaGlassReference.PANEL_TEXT_RIGHT_PX)

    BaselineText(
        text = item.title,
        style = AquaGlassType.heroTitle,
        baselineDp = y(1229f),
        modifier = Modifier.offset(safeLeft.dp, 0.dp),
        widthDp = safeRight - safeLeft,
        testTag = "aqua-home-hero-title",
    )
    BaselineAnnotatedText(
        text = metricText,
        style = AquaGlassType.heroMetric,
        baselineDp = y(1297f),
        modifier = Modifier.offset(safeLeft.dp, 0.dp),
        widthDp = x(430f) - safeLeft,
        testTag = "aqua-home-hero-metric",
    )
    if (!compact) {
        // 1 dp divider (previous code passed an absolute x through a width function).
        Box(
            modifier = Modifier
                .offset(x(430f).dp, y(1258f).dp)
                .size(1.dp, (y(1300f) - y(1258f)).coerceAtLeast(1f).dp)
                .background(AquaGlassReference.HERO_SECONDARY_COLOR.copy(alpha = 0.35f)),
        )
        item.secondaryLine?.let { line ->
            // R3-10: the frozen slot ended at ref x640, which is exactly the width of the contract
            // fixture "草鱼 · 82 cm". Real records carry a longer measurement ("草鱼 · 42.6 cm"), and
            // at 1.3x the string grows another 30%, so the unit used to fall to an ellipsis — which
            // the contract forbids (信息完整). The slot now spans ref x452..x686 (still inside the
            // card's right glass inset, divider clearance kept), and when even that is not enough the
            // line shrinks down to 0.85 of the frozen size instead of dropping characters.
            val secondarySlot = (x(686f) - x(452f)).coerceAtLeast(1f)
            val needed = with(density) {
                dateMeasurer.measure(
                    text = androidx.compose.ui.text.AnnotatedString(line),
                    style = AquaGlassType.heroSecondary,
                ).size.width.toDp().value
            }
            // R3-13f: measured width under-reported for CJK runs with the bundled font, so the 0.55
            // floor never engaged and "长吻鮠（黄颡鱼） · 31.0 cm" stayed clipped. The fit is now derived
            // from an em budget (full-width CJK = 1.0em, Latin/punctuation = 0.55em) which cannot
            // under-estimate a CJK string; short names such as the fixture still stay at 1.0.
            val secondaryEm = line.count { it.code > 0x2E80 } * 1.0 + line.count { it.code <= 0x2E80 } * 0.55
            val secondaryEst =
                (secondaryEm * AquaGlassType.heroSecondary.fontSize.value * density.fontScale).toFloat()
            val fit = if (secondaryEst > secondarySlot) {
                (secondarySlot / secondaryEst).coerceIn(0.5f, 1f)
            } else {
                1f
            }
            val secondaryStyle = if (fit < 1f) {
                AquaGlassType.heroSecondary.copy(fontSize = AquaGlassType.heroSecondary.fontSize * fit)
            } else {
                AquaGlassType.heroSecondary
            }
            BaselineText(
                text = line,
                style = secondaryStyle,
                baselineDp = y(1286f),
                modifier = Modifier.offset(x(452f).dp, 0.dp),
                widthDp = secondarySlot,
                testTag = "aqua-home-hero-secondary",
            )
        }
        // Location is a bounded single line; the date keeps its own reserved slot at the right end so
        // a long address can never push the date out of the card (R1-03).
        // R3-10: the date slot is now sized from the *measured* date string instead of a frozen
        // 100 ref px constant, so a 5-character date ("12月16日") — and the same date at 1.3x/2.0x
        // font scale — is never truncated. The location takes whatever is left, so a long address
        // still loses characters first, exactly as R1-03 requires.
        val panelRight = x(660f)
        val dateMax = (panelRight - x(540f)).coerceAtLeast(1f)
        val dateW = item.dateText?.let { text ->
            val w = with(density) {
                dateMeasurer.measure(
                    text = androidx.compose.ui.text.AnnotatedString(text),
                    style = AquaGlassType.heroLocation,
                ).size.width.toDp().value
            }
            w.coerceIn(1f, dateMax)
        } ?: 0f
        val dateLeft = panelRight - dateW
        val locationRight = (dateLeft - 8f).coerceAtLeast(x(244f) + 1f)
        item.locationText?.let { line ->
            // R2-07: the location marker is no longer an ad-hoc Box-backed shape — it draws the
            // formal vector drawable `location_dot_v12` (single filled circle, 50% of
            // HERO_LOCATION_COLOR) at the frozen anchor, so it scales and anti-aliases like the
            // other formal icons (all_chevron_v12).
            val dotSize = (x(9f) - x(0f)).coerceIn(2f, 5f)
            Image(
                painter = androidx.compose.ui.res.painterResource(com.yujian.ai.R.drawable.location_dot_v12),
                contentDescription = "位置",
                modifier = Modifier
                    .offset(x(210f).dp, y(1322f).dp)
                    .size(dotSize.dp)
                    .testTag("aqua-home-hero-location-dot"),
            )
            val locationSlot = (locationRight - x(244f)).coerceAtLeast(1f)
            // R3-13f: same em-budget fit for the address line, so a 25-character street address loses
            // no characters instead of being ellipsised.
            val locationEm = line.count { it.code > 0x2E80 } * 1.0 + line.count { it.code <= 0x2E80 } * 0.55
            val locationEst =
                (locationEm * AquaGlassType.heroLocation.fontSize.value * density.fontScale).toFloat()
            val locationStyle = if (locationEst > locationSlot) {
                AquaGlassType.heroLocation.copy(
                    fontSize = AquaGlassType.heroLocation.fontSize *
                        (locationSlot / locationEst).coerceIn(0.5f, 1f),
                )
            } else {
                AquaGlassType.heroLocation
            }
            BaselineText(
                text = line,
                style = locationStyle,
                baselineDp = y(1337f),
                modifier = Modifier.offset(x(244f).dp, 0.dp),
                widthDp = locationSlot,
                testTag = "aqua-home-hero-metadata",
            )
        }
        item.dateText?.let { line ->
            BaselineText(
                text = line,
                style = AquaGlassType.heroLocation,
                baselineDp = y(1337f),
                modifier = Modifier.offset(dateLeft.dp, 0.dp),
                widthDp = dateW.coerceAtLeast(1f),
                textAlign = TextAlign.End,
                testTag = "aqua-home-hero-date",
            )
        }
    }
}

private fun Float.roundToIntSafe(): Int = if (isFinite()) roundToInt() else 0
