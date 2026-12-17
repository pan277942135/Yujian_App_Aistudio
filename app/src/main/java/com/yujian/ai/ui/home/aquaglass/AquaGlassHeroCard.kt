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
            // F02: report the plan -> bitmap mapping actually used, so a wrong crop can never hide
            // behind a plausible log line.
            val mapping = aquaGlassSourceMapping(
                plan.sourceWidthPx, plan.sourceHeightPx, decoded.width, decoded.height,
            )
            val mappedCrop = aquaGlassMapCrop(plan, decoded.width, decoded.height)
            android.util.Log.i(
                "KF00AquaGlass",
                "photo_plan_draw record=${item.recordId} planHash=${plan.planHash.take(12)} bitmap=${decoded.width}x${decoded.height} " +
                    "planSrc=${plan.sourceWidthPx}x${plan.sourceHeightPx} mode=${plan.fillMode} " +
                    "mapScale=${"%.4f".format(mapping?.scale ?: 0f)} aniso=${"%.4f".format(mapping?.anisotropy ?: 1f)} " +
                    "exact=${mapping?.exact} crop=${"%.1f".format(mappedCrop?.left ?: -1f)},${"%.1f".format(mappedCrop?.top ?: -1f)}" +
                    "x${"%.1f".format(mappedCrop?.width ?: -1f)}x${"%.1f".format(mappedCrop?.height ?: -1f)}",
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
    // F04: receipt of the final plan photo, written by the draw itself (see the photo Canvas below).
    val finalPhotoReceipt =
        remember(item.recordId) { java.util.concurrent.atomic.AtomicReference<AquaGlassPhotoReceipt?>(null) }

    // Frame-commit driven snapshot: wait until the recorded layer actually contains the FINAL plan
    // photo (F04 receipt), then compose C0 -> C1 (wave) -> frame binding once for this identity.
    LaunchedEffect(
        photoReady, underLayer, cardW, cardH, item.recordId, cardPrograms != null, layout.scale,
        cardLayerCacheKey, planBitmap, renderPlan?.planHash,
    ) {
        val requestedCacheKey = cardLayerCacheKey
        if (!photoReady) {
            c1Bitmap = null
            c1BitmapKey = null
            frameBound = false
            waveBound = false
            return@LaunchedEffect
        }
        // F04: never accept a snapshot of a temporary placeholder. The receipt must describe the
        // final RenderPlan photo for exactly this record / plan / bitmap instance / geometry.
        val expectPlanHash = renderPlan?.planHash
        val expectBitmap = planBitmap
        val expectGeometry = layout.geometryEvidence?.geometryVersion ?: "no-geometry"
        var c0: Bitmap? = null
        var attempts = 0
        while (attempts < CAPTURE_FRAME_BUDGET && c0 == null) {
            withFrameNanos { }
            attempts++
            val receipt = finalPhotoReceipt.get()
            if (receipt == null || expectBitmap == null) continue
            if (!receipt.matches(item.recordId, expectPlanHash, expectBitmap, expectGeometry)) continue
            val snap = runCatching { underLayer.toImageBitmap().asAndroidBitmap() }
                .onFailure {
                    android.util.Log.i(
                        "KF00AquaGlass",
                        "card_layers_snapshot_fail record=${item.recordId} frame=$attempts ${it::class.java.simpleName}: ${it.message}",
                    )
                }
                .getOrNull()
            if (snap != null && !snap.isRecycled) c0 = snap
        }
        currentCoroutineContext().ensureActive()
        val c0Snap = c0
        if (c0Snap == null) {
            // No receipt for the final photo yet (or the layer snapshot failed): publish nothing and
            // keep the frozen fallback for this frame. Never cache a placeholder composition.
            c1Bitmap = null
            c1BitmapKey = requestedCacheKey
            frameBound = false
            waveBound = false
            android.util.Log.i(
                "KF00AquaGlass",
                "card_layers_wait record=${item.recordId} plan=${expectPlanHash?.take(12)} " +
                    "receipt=${finalPhotoReceipt.get()?.planHash?.take(12)} frames=$attempts",
            )
            return@LaunchedEffect
        }
        // F03: one render identity for this job. Every later commit checks it, so a slow job cannot
        // publish over a newer one, nor survive a low-memory generation bump.
        val jobToken = newAquaGlassRenderToken()
        val jobKey = requestedCacheKey?.copy(resourceGeneration = jobToken.generation)
        val programs = cardPrograms
        if (programs == null || Build.VERSION.SDK_INT < Build.VERSION_CODES.TIRAMISU) {
            c1Bitmap = c0Snap
            c1BitmapKey = requestedCacheKey
            frameBound = false
            waveBound = false
            return@LaunchedEffect
        }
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
        val frameRefract = with(density) {
            (FRAME_REFRACT_REF_PX * layout.scale / AquaGlassReference.PX_PER_DP).dp.toPx()
        }

        // F01: BOTH paths bind the wave program against C0 (the pure photo snapshot) and the frame
        // program against C1. The cache-hit path used to feed C1 to the wave program, which meant the
        // shader sampled a layer that already contained the panel — a second refraction on scroll
        // return and a different tone than the first draw.
        fun bindOptics(c1: Bitmap): Pair<Boolean, Boolean> {
            val frameOk = programs.prepareFrame(maps, c1, Size(c1.width.toFloat(), c1.height.toFloat()), frameRefract)
            val waveOk = programs.prepareWaveHardware(maps, c0Snap, origin, panelSize, refractWave, blurWave)
            waveOrigin = origin
            waveSize = panelSize
            return frameOk to waveOk
        }

        // R2-02 hit path: identity unchanged since a previous compose -> reuse C1, do not redraw.
        // The cache hands out an immutable shared snapshot. Eviction only drops its reference.
        val cached = jobKey?.let { AquaGlassCardLayerCache.get(it) }
        if (cached != null && !cached.c1.isRecycled) {
            val (frameOk, waveOk) = bindOptics(cached.c1)
            c1Bitmap = cached.c1
            c1BitmapKey = requestedCacheKey
            frameBound = frameOk
            waveBound = waveOk
            cardLayerCacheHit = true
            AquaGlassMetrics.recordCardLayerCacheHit()
            layerKey++
            android.util.Log.i(
                "KF00AquaGlass",
                "card_layers_hit record=${item.recordId} c0=${c0Snap.width}x${c0Snap.height} " +
                    "wave=${cached.waveDrawn}/${cached.waveReason} waveSrc=C0 frameBound=$frameBound " +
                    "waveBound=$waveBound token=$jobToken layerKey=$layerKey",
            )
            return@LaunchedEffect
        }
        cardLayerCacheHit = false
        AquaGlassMetrics.recordCardLayerCacheMiss()
        val result = programs.composeWave(c0Snap, maps, origin, panelSize, refractWave, blurWave)
        if (jobToken.isStale) {
            android.util.Log.i("KF00AquaGlass", "card_layers_drop record=${item.recordId} stale=$jobToken")
            return@LaunchedEffect
        }
        val c1 = result.c1
        if (c1 != null && jobKey != null) {
            // F03: commit only while this job is still the current render identity.
            val stored = AquaGlassCardLayerCache.putIfCurrent(
                token = jobToken,
                key = jobKey,
                c1 = c1,
                waveDrawn = result.wave.drawn,
                waveReason = result.wave.reason,
                frameShaderReady = result.frameShaderReady,
            )
            if (!stored) {
                android.util.Log.i(
                    "KF00AquaGlass",
                    "card_layers_skip_put record=${item.recordId} token=$jobToken gen=${AquaGlassResourceGeneration.current()}",
                )
            }
        }
        c1Bitmap = c1
        c1BitmapKey = requestedCacheKey
        if (c1 != null) {
            val (frameOk, waveOk) = bindOptics(c1)
            frameBound = frameOk
            waveBound = waveOk
        } else {
            frameBound = false
            waveBound = false
        }
        layerKey++
        android.util.Log.i(
            "KF00AquaGlass",
            "card_layers record=${item.recordId} c0=${c0Snap.width}x${c0Snap.height} wave=${result.wave.drawn}/${result.wave.reason} " +
                "waveSrc=C0 frameBound=$frameBound waveBound=$waveBound token=$jobToken layerKey=$layerKey",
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
                    val geometryNow = layout.geometryEvidence?.geometryVersion ?: "no-geometry"
                    Canvas(
                        Modifier
                            .fillMaxSize()
                            .testTag("aqua-home-hero-photo"),
                    ) {
                        drawIntoCanvas { canvas ->
                            drawAquaGlassPlan(canvas.nativeCanvas, planBitmapNow, planNow, density.density)
                        }
                        // F04: the receipt is written by the draw itself, so it can only exist once the
                        // FINAL plan photo has really been painted into the under-layer that C0 snapshots.
                        finalPhotoReceipt.set(
                            AquaGlassPhotoReceipt(
                                recordId = item.recordId,
                                planHash = planNow.planHash,
                                bitmap = planBitmapNow,
                                geometryVersion = geometryNow,
                            ),
                        )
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
            // card's right glass inset, divider clearance kept).
            // F05b: fitting is by real measurement again (font family, weight, letter spacing and
            // fontScale all come from the actual style) with the frozen 0.85 floor restored.
            val secondarySlot = (x(686f) - x(452f)).coerceAtLeast(1f)
            val secondaryFit = remember(line, secondarySlot, density.fontScale) {
                val slotPx = with(density) { secondarySlot.dp.toPx() }
                fitTextToSlot(line, dateMeasurer, AquaGlassType.heroSecondary, slotPx, "secondary", item.recordId)
            }
            val secondaryStyle = if (secondaryFit < 1f) {
                AquaGlassType.heroSecondary.copy(fontSize = AquaGlassType.heroSecondary.fontSize * secondaryFit)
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
            // F05b: real measurement again, frozen 0.85 floor. An address too long even at the floor
            // degrades by ellipsis — the contract's own fallback — instead of shrinking to unreadable.
            val locationFit = remember(line, locationSlot, density.fontScale) {
                val slotPx = with(density) { locationSlot.dp.toPx() }
                fitTextToSlot(line, dateMeasurer, AquaGlassType.heroLocation, slotPx, "location", item.recordId)
            }
            val locationStyle = if (locationFit < 1f) {
                AquaGlassType.heroLocation.copy(fontSize = AquaGlassType.heroLocation.fontSize * locationFit)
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

/**
 * F05b: shrink-to-fit by REAL measurement.
 *
 * The style passed in already carries the frozen font family, weight, letter spacing and text size;
 * the measurer resolves them against the live density and fontScale, so 1.0x / 1.15x / 1.3x all use
 * the true advance widths. The floor (0.85) and step live in [AquaGlassTextFit] and are never
 * overridden here — an over-long string is truncated by the contract's ellipsis rule instead.
 */
private fun fitTextToSlot(
    text: String,
    measurer: androidx.compose.ui.text.TextMeasurer,
    style: androidx.compose.ui.text.TextStyle,
    slotPx: Float,
    field: String,
    recordId: String,
): Float {
    var lastWidth = 0f
    val fit = AquaGlassTextFit.solveFit(slotPx) { candidate ->
        lastWidth = measurer.measure(
            text = androidx.compose.ui.text.AnnotatedString(text),
            style = style.copy(fontSize = style.fontSize * candidate),
        ).size.width.toFloat()
        lastWidth
    }
    android.util.Log.i(
        "KF00AquaGlass",
        "text_fit record=$recordId field=$field fit=${"%.2f".format(fit)} slotPx=${slotPx.toInt()} " +
            "widthPx=${lastWidth.toInt()} atFloor=${AquaGlassTextFit.atFloor(fit)}",
    )
    return fit
}

/**
 * F04: upper bound on how many frames the optical composer waits for the draw receipt. The gate is
 * the receipt identity, not this number — a fixed frame count or delay never stands in for it; this
 * only stops a card whose plan photo never reaches the screen (e.g. a decode failure) from waiting
 * forever.
 */
private const val CAPTURE_FRAME_BUDGET = 120
