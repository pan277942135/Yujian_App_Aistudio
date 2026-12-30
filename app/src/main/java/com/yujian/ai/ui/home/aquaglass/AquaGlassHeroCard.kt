package com.yujian.ai.ui.home.aquaglass

import android.graphics.Bitmap
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.drawscope.drawIntoCanvas
import androidx.compose.ui.graphics.nativeCanvas
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.yujian.ai.ui.components.RemoteImage
import com.yujian.ai.ui.home.toFishPhotoBoundingBox
import kotlinx.coroutines.withContext
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.layout.boundsInRoot
import androidx.compose.ui.layout.onGloballyPositioned

/**
 * One Aqua Glass catch record card.
 *
 * Layer order is photo C0 > one panel/edge material pass C1/C2 > clear text.
 *
 * R1-06: the render flags are no longer guessed here. The card captures the real intrinsic size of
 * the decoded photo via [RemoteImage.onIntrinsicSize], runs [decideAquaGlassPhoto] (which calls the
 * inherited `FishPhotoCropPlanner`), and then feeds the resulting decision back into the renderer.
 * The decision's [AquaGlassPhotoDecision.planId] is logged next to the flags, so the evidence can
 * prove that the production render and the tested plan are the same object.
 *
 * The C0 snapshot is taken only after the production photo draw receipt confirms the final plan
 * reached the layer, not after a guessed delay.
 */
@Composable
internal fun AquaGlassHeroCard(
    item: HomeAchievementItem,
    layout: AquaGlassLayout,
    resolveImageUrl: (String?) -> String?,
    accessToken: String,
    onCatchClick: (String) -> Unit,
    modifier: Modifier = Modifier,
    compact: Boolean = false,
    sideProgress: Float = 0f,
    pressScale: Float = 1f,
    suppressPhoto: Boolean = false,
    panelAlpha: Float = 1f,
    onPhotoSlotUpdated: ((rectRootPx: Rect, cornerPx: Float, plan: AquaGlassRenderPlan?, bitmap: Bitmap?) -> Unit)? = null,
    onCardTap: (() -> Unit)? = null,
    handleClickDirectly: Boolean = true,
    gold: HomeGoldMotion,
    goldPage: GoldPage,
    c0Frames: HomeC0Frames<AquaGlassRenderPlan, Bitmap>,
    goldEnabled: Boolean,
    clock: com.yujian.ai.ui.home.HomeMotionState,
    verifiedGeometry: FishFilmVerification? = null,
    angle: Float = 0f,
    physicalPage: Int = -1,
    onReturnDraw: ((Int,String) -> Unit)? = null,
    centered: Boolean = false,
    owner: String,
    onFirstPhotoDrawn: ((String) -> Unit)? = null,
) {
    val density = LocalDensity.current
    val dawn = com.yujian.ai.ui.welcome.LocalDawn.current
    val cardW = layout.heroWidthDp
    val hasWeight = item.catch.weightKg?.let { it.isFinite() && it > 0f } == true
    val hasLength = item.catch.lengthCm?.let { it.isFinite() && it > 0f } == true
    val cardH = layout.heroHeightDp - if (!hasWeight && !hasLength) cardW * 18f / 278f else 0f
    val cardScale = (cardW / (AquaGlassReference.HERO_W_PX / AquaGlassReference.PX_PER_DP)).coerceIn(0.84f, 1.30f)
    val titleStyle = AquaGlassType.heroTitle.copy(color = androidx.compose.ui.graphics.Color(0xFF002B32), fontSize = (18 * cardW / 270).sp)
    val dateStyle = AquaGlassType.heroLocation.copy(color = androidx.compose.ui.graphics.Color(0xFF093B42), fontSize = (11 * cardW / 270).sp)
    val metricStyle = AquaGlassType.heroMetric.copy(fontSize = (13 * cardW / 270).sp)
    val unitStyle = AquaGlassType.heroUnit.copy(fontSize = (13 * cardW / 270).sp)
    val catch = item.catch
    val infoMeasurer = androidx.compose.ui.text.rememberTextMeasurer(cacheSize = 12)
    val titleHeightPx = if (item.title.isNotBlank()) {
        infoMeasurer.measure(item.title, style = titleStyle).size.height
    } else 0
    val dateHeightPx = item.dateText?.takeIf { it.isNotBlank() }?.let {
        infoMeasurer.measure(it, style = dateStyle).size.height
    } ?: 0
    val refS = cardW / AquaGlassReference.HERO_W_PX
    val safePadDp = cardW / 18f
    val safeWidthDp = (cardW - safePadDp * 2f).coerceAtLeast(1f)
    val safeWidthPx = with(density) { safeWidthDp.dp.toPx() }
    val titleMeasuredWidthPx = if (item.title.isNotBlank()) {
        infoMeasurer.measure(item.title, style = titleStyle).size.width.toFloat()
    } else 0f
    val dateMeasuredWidthPx = item.dateText?.takeIf { it.isNotBlank() }?.let {
        infoMeasurer.measure(it, style = dateStyle).size.width.toFloat()
    } ?: 0f
    val row1GapPx = with(density) { (12f * refS).coerceAtLeast(6f).dp.toPx() }
    val row1Wraps = item.title.isNotBlank() && !item.dateText.isNullOrBlank() &&
        (titleMeasuredWidthPx + row1GapPx + dateMeasuredWidthPx > safeWidthPx)
    val row1WrapExtraPx = if (row1Wraps) dateHeightPx + with(density) { (6f * refS).dp.toPx() }.toInt() else 0

    val weightText = catch.weightKg
        ?.takeIf { it.isFinite() && it > 0f }
        ?.let { formatHomeMetric(it.toDouble(), maxDecimals = 3) }
        ?.takeIf { it.isNotEmpty() }
    val lengthText = catch.lengthCm
        ?.takeIf { it.isFinite() && it > 0f }
        ?.let { formatHomeMetric(it.toDouble(), maxDecimals = 3) }
        ?.takeIf { it.isNotEmpty() }
    val metricIconSizeDp = 36f * refS
    val metricIconGapDp = 10f * refS
    val dualSlotDp = (safeWidthDp / 2f - metricIconSizeDp - metricIconGapDp - 14f * refS).coerceAtLeast(1f)
    fun atFloor(text: String?, unit: String) = text?.let {
        measureMetricWidth(infoMeasurer, it, unit, AquaGlassTextFit.FLOOR, cardScale, metricStyle, unitStyle)
    }
    val stackMetrics = AquaGlassTextFit.needsStack(
        with(density) { dualSlotDp.dp.toPx() }, atFloor(lengthText, "cm"), atFloor(weightText, "kg"),
    )
    val singleMetricHeightPx = if (hasWeight || hasLength) {
        maxOf(
            infoMeasurer.measure("12.88", style = metricStyle).size.height,
            infoMeasurer.measure("cm", style = unitStyle).size.height,
        )
    } else null
    val metricWrapExtraPx = if (stackMetrics && singleMetricHeightPx != null) {
        singleMetricHeightPx + with(density) { (8f * refS).dp.toPx() }.toInt()
    } else 0
    val measuredGeometry = AquaGlassCardGeometryPx.solve(
        widthDp = cardW,
        heightDp = cardH,
        density = density.density,
        fontScale = density.fontScale,
        firstRowHeightPx = maxOf(titleHeightPx, dateHeightPx),
        metricRowHeightPx = singleMetricHeightPx,
        extraWrapHeightPx = row1WrapExtraPx + metricWrapExtraPx,
    )
    val measuredPanelDp = homePanelHeight(
        cardH, refS, (maxOf(titleHeightPx, dateHeightPx) + row1WrapExtraPx) / density.density,
        singleMetricHeightPx?.let { it / density.density }, stackMetrics,
    )
    val geometry = measuredGeometry.copy(
        panelTop = (cardH - measuredPanelDp) * density.density,
        waveAmplitude = 0f,
    )
    val cardLayout = layout.copy(
        panelOffsetXDp = 0f,
        panelWidthDp = cardW,
        panelOffsetYDp = geometry.panelTop / density.density,
        panelHeightDp = geometry.panelHeight / density.density,
    )
    val panelRect = cardLayout.panelRectDp()

    val cardInstanceId = remember(owner, catch.id, physicalPage) { System.identityHashCode(layout) xor (physicalPage * 31) }
    val stamp = CardStamp(physicalPage, layout.geometryEvidence?.geometryVersion ?: "no-geometry")
    val landing = LocalLanding.current
    val flash = landing?.takeIf { centered && it.matches(owner, catch.id, catch.imageUrl, true, stamp, cardInstanceId = cardInstanceId) }
    val incoming = LocalSaveFlight.current
    val trip = incoming?.takeIf { it.key.home && it.key.owner == owner &&
        it.key.record == catch.id && (it.key.client == null || it.key.client == catch.clientRecordId) &&
        it.key.version == catch.imageUrl && !it.bitmap.isRecycled }
    val inFlight by remember(centered, trip) {
        androidx.compose.runtime.derivedStateOf { centered && trip != null && SaveMotion.position(trip.progress.value) < 1f }
    }
    // A pager page may exist before the matching flight. Adopt the actual pixels on
    // that composition and retain them through handoff, only within this owner/version.
    var retained by remember(goldPage,accessToken) { mutableStateOf<Bitmap?>(null) }
    var retainedKey by remember(goldPage,accessToken) { mutableStateOf<SaveDestinationKey?>(null) }
    val local = trip?.bitmap ?: retained?.takeUnless { it.isRecycled }
    if (trip != null && retained !== trip.bitmap) SideEffect { retained = trip.bitmap; retainedKey = trip.key }
    var photoReady by remember(goldPage, accessToken) { mutableStateOf(false) }
    var firstDrawnNotified by remember(goldPage, accessToken) { mutableStateOf(false) }
    var intrinsic by remember(goldPage, accessToken) { mutableStateOf<Pair<Int, Int>?>(null) }
    val sourceSize = remember(local, intrinsic) { local?.let { it.width to it.height } ?: intrinsic }
    var decodedSource by remember(goldPage,accessToken) { mutableStateOf<Bitmap?>(null) }
    var decodedDigest by remember(goldPage,accessToken) { mutableStateOf<String?>(null) }
    val planBitmap = local ?: decodedSource
    var c0Bitmap by remember(goldPage, accessToken) { mutableStateOf<Bitmap?>(null) }
    var c0BitmapKey by remember(goldPage, accessToken) { mutableStateOf<String?>(null) }
    val drawnSize = remember { java.util.concurrent.atomic.AtomicReference(androidx.compose.ui.unit.IntSize.Zero) }

    val compositionHint = catch.compositionHint
    val bbox = remember(compositionHint) { compositionHint?.toFishPhotoBoundingBox() }
    val ambiguous = compositionHint?.ambiguous == true

    val flightKey = if (local!=null) trip?.key ?: retainedKey else null
    val matched = goldBound(goldPage,verifiedGeometry,decodedDigest,flightKey,ambiguous)
    val homePath = verifiedGeometry?.pathBytes?.takeIf { matched }
    val decision = remember(homePath, sourceSize, layout.heroWidthDp, layout.heroHeightDp, layout.heroPhotoInsetDp, bbox, ambiguous, panelRect) {
        val size = sourceSize
        if (size == null) {
            null
        } else {
            decideAquaGlassPhoto(
                cardWidthDp = layout.heroWidthDp,
                cardHeightDp = cardLayout.panelOffsetYDp,
                separatePhotoSlot = true,
                homePath = homePath,
                photoInsetDp = 0f,
                panelRectCardDp = panelRect,
                sourceWidthPx = size.first,
                sourceHeightPx = size.second,
                boundingBox = bbox,
                subjectAmbiguous = ambiguous,
            )
        }
    }
    val fills = decision?.fillsCard == true
    val renderPlan = decision?.renderPlan
    var planDecodeFailed by remember(owner, item.recordId, catch.imageUrl, accessToken) {
        mutableStateOf(false)
    }

    // R2-06B: decode the source once at the plan's media-viewport pixel size and draw it through
    // the immutable plan. The planner is never invoked a second time in production.
    LaunchedEffect(local, goldPage, accessToken, density.density, layout.heroWidthDp, layout.heroHeightDp) {
        if (local != null) return@LaunchedEffect
        val url = resolveImageUrl(catch.imageUrl)
        val tw = with(density) { layout.heroWidthDp.dp.toPx() }.toInt().coerceAtLeast(1)
        val th = with(density) { layout.heroHeightDp.dp.toPx() }.toInt().coerceAtLeast(1)
        // F01: request-level arbitration for the decoded source Bitmap. A slow decode for an old
        // url/size must not overwrite the Bitmap a newer request already published.
        planDecodeFailed = false
        val decodeToken = newAquaGlassRenderToken()
        val sourceScope = "source:$owner:$physicalPage:${item.recordId}"
        var digest:String?=null
        val decoded = try {
            withContext(kotlinx.coroutines.Dispatchers.IO) {
                com.yujian.ai.ui.components.loadAquaGlassPlanSourceBitmap(url, accessToken, tw, th) { digest=it }
            }
        } catch (cancelled: kotlinx.coroutines.CancellationException) {
            // Structured concurrency: a cancelled decode must not be swallowed into a null publish.
            throw cancelled
        } catch (failure: Throwable) {
            null
        }
        if (decodeToken.isStale || !AquaGlassRequestArbiter.tryCommit(decodeToken, sourceScope)) {
            android.util.Log.i(
                "KF00AquaGlass",
                "photo_decode_drop record=${homeAuditHash(item.recordId)} $decodeToken",
            )
            return@LaunchedEffect
        }
        planDecodeFailed = decoded == null
        if (decoded != null) {
            decodedDigest = digest
            intrinsic = decoded.width to decoded.height
            decodedSource = decoded
        }
    }

    LaunchedEffect(planBitmap, renderPlan) {
        val plan = renderPlan
        val decoded = planBitmap
        if (plan != null && decoded != null && com.yujian.ai.BuildConfig.DEBUG) {
            android.util.Log.i("HomeFocus", "slot=" + homePhotoSlot(plan, decoded.width, decoded.height, density.density)?.dst)
            val mapping = aquaGlassSourceMapping(
                plan.sourceWidthPx, plan.sourceHeightPx, decoded.width, decoded.height,
            )
            val mappedCrop = aquaGlassMapCrop(plan, decoded.width, decoded.height)
            android.util.Log.i(
                "KF00AquaGlass",
                "photo_plan_draw record=${homeAuditHash(item.recordId)} planHash=${plan.planHash.take(12)} bitmap=${decoded.width}x${decoded.height} " +
                    "planSrc=${plan.sourceWidthPx}x${plan.sourceHeightPx} mode=${plan.fillMode} " +
                    "mapScale=${"%.4f".format(mapping?.scale ?: 0f)} aniso=${"%.4f".format(mapping?.anisotropy ?: 1f)} " +
                    "exact=${mapping?.exact} crop=${"%.1f".format(mappedCrop?.left ?: -1f)},${"%.1f".format(mappedCrop?.top ?: -1f)}" +
                    "x${"%.1f".format(mappedCrop?.width ?: -1f)}x${"%.1f".format(mappedCrop?.height ?: -1f)}",
            )
        }
    }

    val materialKey = remember(
        accessToken, planBitmap, item.recordId, catch.imageUrl, renderPlan?.planHash,
        geometry, catch.weightKg, catch.lengthCm, item.title, item.dateText,
    ) {
        listOf(accessToken.hashCode(), planBitmap?.generationId, item.recordId, catch.imageUrl, renderPlan?.planHash,
            geometry, catch.weightKg, catch.lengthCm, item.title, item.dateText,
            AquaGlassResourceGeneration.current()).joinToString("|")
    }
    val finalPhotoReceipt = remember(goldPage, accessToken) {
        java.util.concurrent.atomic.AtomicReference<AquaGlassPhotoReceipt?>(null)
    }
    val sourceStamp = remember(planBitmap,renderPlan,stamp,decodedDigest,verifiedGeometry,flightKey,matched) {
        val source=planBitmap
        val rec=verifiedGeometry?.record?.takeIf { matched }
        if(source==null || source.isRecycled || renderPlan==null) null else GoldStamp(
            System.identityHashCode(source),source.generationId,renderPlan.planHash,stamp.layout,
            rec?.attemptId,rec?.generation,rec?.pathSha256,if(local!=null) flightKey?.token else decodedDigest)
    }
    val goldSlot=remember(sourceStamp,density.density) {
        if(sourceStamp!=null && renderPlan!=null && planBitmap!=null && !planBitmap.isRecycled)
            homePhotoSlot(renderPlan,planBitmap.width,planBitmap.height,density.density) else null
    }
    val glint=rememberGoldLayer(sourceStamp.takeIf { goldEnabled && matched && !suppressPhoto && !inFlight },
        goldSlot,planBitmap,homePath,clock)
    val cardDescription = buildString {
        append(item.title)
        item.dateText?.takeIf { it.isNotBlank() }?.let { append("，").append(it) }
        weightText?.let { append("，重量 ").append(it).append(" 公斤") }
        lengthText?.let { append("，长度 ").append(it).append(" 厘米") }
    }
    // A GPU readback can stall the RenderThread even for a hidden pager neighbour.
    // Keep a matching material, but leave fresh captures off the shared-photo path.
    val deferReadback = incoming?.departing == true || landing != null || suppressPhoto
    // An offscreen page can exhaust its frame budget before the photo is drawn.
    // Retry on focus changes. A valid C0 still returns before requesting any work.
    LaunchedEffect(photoReady, drawnSize, planBitmap, materialKey, deferReadback, c0Frames, centered) {
        val source = planBitmap
        val planHash = renderPlan?.planHash
        if (!photoReady || source == null || renderPlan == null || planHash == null) {
            c0Bitmap = null
            c0BitmapKey = null
            return@LaunchedEffect
        }
        if (c0BitmapKey == materialKey && c0Bitmap?.isRecycled == false) return@LaunchedEffect
        if (deferReadback) {
            incoming?.observe("materialDeferred-$physicalPage", "centered=$centered")
            return@LaunchedEffect
        }
        val token = newAquaGlassRenderToken()
        val geometryVersion = layout.geometryEvidence?.geometryVersion ?: "no-geometry"
        repeat(CAPTURE_FRAME_BUDGET) {
            withFrameNanos { }
            val receipt = finalPhotoReceipt.get()
            if (receipt?.matches(item.recordId, planHash, source, geometryVersion) != true) return@repeat
            // Replay the receipted plan off the render thread, without a GPU readback.
            val dimensions = drawnSize.get()
            // A fresh receipt is mandatory even on a hit. A flight bitmap has no decoded-byte identity.
            val cacheKey = decodedDigest?.takeIf {
                local == null && source === decodedSource && it.length == 64 && !token.isStale
            }?.let { digest ->
                HomeC0Key(owner, item.recordId, digest, source.width, source.height,
                    dimensions.width, dimensions.height, density.density, renderPlan,
                    token.generation, token.sessionEpoch)
            }
            val reused = cacheKey?.let { c0Frames[it] }?.takeUnless { it.isRecycled }
            val snapshot = reused ?: withContext(kotlinx.coroutines.Dispatchers.Default) {
                runCatching {
                    val image = Bitmap.createBitmap(dimensions.width, dimensions.height, Bitmap.Config.ARGB_8888)
                    val outcome = drawAquaGlassPlan(android.graphics.Canvas(image), source, renderPlan, density.density)
                    image.takeIf { outcome is AquaGlassPlanDrawResult.Success }
                }.getOrNull()
            }
            currentCoroutineContext().ensureActive()
            if (snapshot != null && !snapshot.isRecycled && !token.isStale &&
                AquaGlassRequestArbiter.tryCommit(token, "material:${item.recordId}")) {
                if (cacheKey != null && reused == null) {
                    c0Frames.store(cacheKey, snapshot, snapshot.allocationByteCount)
                }
                c0Bitmap = snapshot
                c0BitmapKey = materialKey
                android.util.Log.i("KF00AquaGlass", "material_c0_ready plan=${planHash.take(12)} " +
                    "size=${snapshot.width}x${snapshot.height} panelTop=${geometry.panelTop} reused=${reused != null}")
                return@LaunchedEffect
            }
        }
        c0Bitmap = null
        c0BitmapKey = null
        android.util.Log.i("KF00AquaGlass", "material_c0_wait plan=${planHash.take(12)}")
    }

    LaunchedEffect(decision?.planId, item.recordId) {
        decision?.let {
            android.util.Log.i(
                "KF00AquaGlass",
                "photo_plan record=${homeAuditHash(item.recordId)} ${it.planId} render=${if (fills) "FULL_BLEED" else "FIT_WITH_BANDS"} " +
                    "card=${"%.1f".format(cardW)}x${"%.1f".format(cardH)}",
            )
        }
    }

    val cornerPx = geometry.radius
    val light = HomeR3Motion.glass(angle, geometry.width / 642f, LocalHomeR3.current?.still == true)
    val shadow = remember { android.graphics.Paint(android.graphics.Paint.ANTI_ALIAS_FLAG) }
    val silhouette = remember(geometry) {
        android.graphics.Path().apply {
            addRoundRect(0f, 0f, geometry.width.toFloat(), geometry.height.toFloat(),
                cornerPx, cornerPx, android.graphics.Path.Direction.CW)
        }
    }
    val cardClickModifier = if (handleClickDirectly) {
        Modifier.clickable {
            if (onCardTap != null) onCardTap() else onCatchClick(item.recordId)
        }
    } else {
        Modifier
    }

    Box(
        modifier = modifier.graphicsLayer {
            translationY = dawn?.let { (17 * size.width / 289 * (1 - com.yujian.ai.ui.welcome.sm(1070.0,1380.0,it.dawnTime))).toFloat() } ?: 0f
        }
            .size(cardW.dp, cardH.dp)
            // The glass catches the moving waterline. Only the incoming photograph
            // remains suppressed until the shared layer reaches its measured slot.
            .graphicsLayer {
                alpha = when {
                    suppressPhoto -> 0f
                    inFlight && trip != null -> SaveMotion.seam(trip.progress.value, 0f, 1f)
                    else -> 1f
                }
            }

            .graphicsLayer {
                clip = false
                scaleX = pressScale
                scaleY = pressScale
            }
            .waterEdge(
                event = flash,
                designWidth = 270f,
                cornerRadiusPx = cornerPx,
                actualStamp = stamp,
                cardInstanceId = cardInstanceId,
                isVisible = {
                    centered && !suppressPhoto && !inFlight &&
                        (finalPhotoReceipt.get() != null || (renderPlan == null && photoReady))
                },
            )
            .testTag(if (sideProgress > 0.5f) "aqua-home-side-card" else "aqua-home-hero-card")
            .semantics { contentDescription = cardDescription }
            .then(cardClickModifier),
    ) {
        // Contact and ambient shadows share the clipped photograph's contour. Avoid an
        // extra outer stroke: the optical material owns the edge including its highlight.
        Canvas(Modifier.fillMaxSize().graphicsLayer { clip = false }) {
            drawIntoCanvas { canvas ->
                val native = canvas.nativeCanvas
                val save = native.save()
                try {
                    // Keep the interior clear even while C0 loads. A fully transparent
                    // shadow caster is discarded by some hardware renderers.
                    if (android.os.Build.VERSION.SDK_INT >= 26) native.clipOutPath(silhouette)
                    else {
                        @Suppress("DEPRECATION")
                        native.clipPath(silhouette, android.graphics.Region.Op.DIFFERENCE)
                    }
                    if (android.os.Build.VERSION.SDK_INT >= 28) {
                        shadow.setShadowLayer(light.ambientBlur, light.ambientDx, light.ambientDy, 0x4C00191D)
                        native.drawRoundRect(0f, 0f, geometry.width.toFloat(), geometry.height.toFloat(), cornerPx, cornerPx, shadow)
                        shadow.setShadowLayer(light.contactBlur, light.contactDx, light.contactDy, 0x76001417)
                        native.drawRoundRect(0f, 0f, geometry.width.toFloat(), geometry.height.toFloat(), cornerPx, cornerPx, shadow)
                    } else {
                        // Older hardware canvases cannot blur a path shadow. Two
                        // restrained, offset silhouettes keep the direction readable.
                        shadow.color = 0x11002B2C
                        native.translate(light.ambientDx, light.ambientDy)
                        native.drawPath(silhouette, shadow)
                        shadow.color = 0x21052925
                        native.translate(light.contactDx - light.ambientDx, light.contactDy - light.ambientDy)
                        native.drawPath(silhouette, shadow)
                    }
                } finally {
                    native.restoreToCount(save)
                }
            }
        }

        Box(
            modifier = Modifier
                .fillMaxSize()
                .clip(RoundedCornerShape((geometry.radius / density.density).dp)),
        ) {
            var lastSlotRect by remember(goldPage, accessToken) { mutableStateOf<Rect?>(null) }
            LaunchedEffect(incoming, centered, physicalPage, renderPlan, lastSlotRect, planBitmap) {
                if (incoming != null && incoming.key.record == catch.id) {
                    val placed = lastSlotRect != null && renderPlan != null
                    incoming.observe("card-$physicalPage-$centered-$placed",
                        "owner=${incoming.key.owner == owner} scoped=${':' in owner} record=true " +
                        "version=${incoming.key.version == catch.imageUrl} centered=$centered " +
                        "plan=${renderPlan != null} local=${local != null} bound=${trip != null} " +
                        "live=${!incoming.bitmap.isRecycled} drawnSource=${planBitmap === incoming.bitmap}")
                }
            }
            // A bounds-only provisional crop can change even for a full-bleed portrait.
            // Keep the original overlay until verification has produced a result. OFF
            // is a settled result too: only an authenticated contour may affect the crop.
            val endpointReady = trip != null && verifiedGeometry != null && planBitmap === trip.bitmap
            LaunchedEffect(trip, centered, stamp, renderPlan?.planHash, lastSlotRect, cornerPx, endpointReady) {
                val box = lastSlotRect ?: return@LaunchedEffect
                if (trip != null && renderPlan != null && centered && endpointReady) {
                    trip.measured(trip.key.copy(owner=owner,record=catch.id,version=catch.imageUrl,home=true),
                        PhotoEndpoint.home(box,cornerPx,renderPlan),true,physicalPage,layout.geometryEvidence?.geometryVersion ?: "no-geometry")
                }
            }
            LaunchedEffect(owner, item.recordId, catch.imageUrl, physicalPage, planBitmap, renderPlan?.planHash, lastSlotRect, cornerPx) {
                val rect = lastSlotRect ?: return@LaunchedEffect
                onPhotoSlotUpdated?.invoke(rect, cornerPx, renderPlan, planBitmap)
            }
            // ---- photo under-layer ------------------------------------------------------
            Box(
                modifier = Modifier
                    .size(cardW.dp, cardLayout.panelOffsetYDp.dp)
                    .graphicsLayer { alpha = if (inFlight) 0f else 1f }
                .then(if (centered && com.yujian.ai.ui.auth.LocalAuthRecord.current == item.recordId) com.yujian.ai.ui.auth.LocalAuthPhoto.current else Modifier)
                    .clip(RoundedCornerShape(topStart = (22 * cardW / 270).dp, topEnd = (22 * cardW / 270).dp))
                    .onGloballyPositioned { coords ->
                        val rect = coords.boundsInRoot()
                        lastSlotRect = rect
                        onPhotoSlotUpdated?.invoke(rect, cornerPx, renderPlan, planBitmap)
                    }
                    .drawWithContent {
                        finalPhotoReceipt.set(null)
                        // C0 replays the plan on a worker. Keep only the physical dimensions
                        // of this receipted draw, without recording a second display list.
                        drawnSize.set(androidx.compose.ui.unit.IntSize(size.width.toInt(), size.height.toInt()))
                        drawContent()
                        // Never bake the fish layer into the optical material or shared photo.
                        val change=gold.ticket
                        if(change!=null && change.page==goldPage) {
                            val photo=planBitmap
                            val proof=finalPhotoReceipt.get()
                            when {
                                !goldEnabled || suppressPhoto || inFlight || flash?.completed==false || !clock.running ||
                                    com.yujian.ai.ui.home.CaptureNavigationTransition.active.value -> gold.cancel("INTERRUPTED")
                                !centered || pressScale!=1f || kotlin.math.abs(angle)>.0001f -> Unit
                                planDecodeFailed || photo?.isRecycled==true -> gold.cancel("BITMAP_REJECTED")
                                photo==null || sourceStamp==null -> Unit
                                photo.generationId!=sourceStamp.generation ||
                                    proof?.matches(item.recordId,sourceStamp.plan,photo,stamp.layout)!=true ->
                                    gold.cancel("DRAW_REJECTED")
                                else -> {
                                    val pose=gold.frame(change,sourceStamp,clock.sceneTimeNanos,glint?.stamp==sourceStamp,glint?.preparedNs ?: 0L)
                                    if (com.yujian.ai.BuildConfig.DEBUG) android.util.Log.i("HomeGold",
                                        "page=$physicalPage seq=${change.serial} ns=${clock.sceneTimeNanos} ms=${gold.elapsed} phase=${gold.reason} layer=${pose != null && glint != null}")
                                    if(pose!=null && glint!=null) {
                                        try {
                                            glint.draw(drawContext.canvas.nativeCanvas,pose)
                                        } catch(_:RuntimeException) {
                                            gold.cancel("DRAW_ERROR")
                                        } catch(_:OutOfMemoryError) {
                                            gold.cancel("LOW_MEMORY")
                                        }
                                    }
                                    if(gold.reason=="PREPARATION_MISSED") {
                                        val why=when {
                                            verifiedGeometry==null -> "VERIFY_LATE"
                                            verifiedGeometry.decision==FishFilmDecision.OFF -> verifiedGeometry.reason.name
                                            ambiguous -> "AMBIGUOUS"
                                            !matched -> "UNBOUND_SOURCE"
                                            else -> gold.reason
                                        }
                                        android.util.Log.i("HG22","Skipped: "+why)
                                    }
                                }
                            }
                        }
                    },
            ) {
                val planNow = renderPlan
                val planBitmapNow = planBitmap
                if (planNow != null && planBitmapNow != null && !planBitmapNow.isRecycled) {
                    val geometryNow = layout.geometryEvidence?.geometryVersion ?: "no-geometry"
                    Canvas(
                        Modifier
                            .fillMaxSize()
                            .testTag("aqua-home-hero-photo"),
                    ) {
                        var drawResult: AquaGlassPlanDrawResult? = null
                        drawIntoCanvas { canvas ->
                            drawResult = drawAquaGlassPlan(
                                canvas.nativeCanvas, planBitmapNow, planNow, density.density,
                            )
                        }
                        if (drawResult is AquaGlassPlanDrawResult.Success) {
                            finalPhotoReceipt.set(
                                AquaGlassPhotoReceipt(
                                    recordId = item.recordId,
                                    planHash = planNow.planHash,
                                    bitmap = planBitmapNow,
                                    geometryVersion = geometryNow,
                                ),
                            )
                            if (centered && !suppressPhoto && !inFlight) {
                                // Completing the handoff can resume navigation inline. Publish
                                // the visible paint before either continuation is released.
                                if (!firstDrawnNotified) {
                                    firstDrawnNotified = true
                                    if (com.yujian.ai.BuildConfig.DEBUG) {
                                        android.util.Log.i(
                                            "YujianR4Event", "PHOTO_HOME_DRAW page=$physicalPage " +
                                                "up=${android.os.SystemClock.uptimeMillis()} flight=${trip != null}",
                                        )
                                    }
                                    onFirstPhotoDrawn?.invoke(item.recordId)
                                }
                                onReturnDraw?.invoke(physicalPage, geometryNow)
                                if (trip != null && endpointReady) lastSlotRect?.let { box ->
                                    trip.drawn(
                                        trip.key.copy(owner = owner, record = catch.id, version = catch.imageUrl, home = true),
                                        PhotoEndpoint.home(box, cornerPx, planNow), true, planBitmapNow,
                                        physicalPage, geometryNow,
                                    )
                                }
                            }
                        } else {
                            android.util.Log.i(
                                "KF00AquaGlass",
                                "photo_draw_rejected record=${homeAuditHash(item.recordId)} " +
                                    "reason=${(drawResult as? AquaGlassPlanDrawResult.Rejected)?.reason}",
                            )
                        }
                    }
                    SideEffect { photoReady = true }
                } else {
                    // One oriented, digested source drives both sizing and the first real
                    // paint. A failed replacement never clears the last valid same-key image.
                    if (planDecodeFailed || (intrinsic != null && planNow == null)) {
                        RemoteImage(
                            url = resolveImageUrl(catch.imageUrl),
                            modifier = Modifier.fillMaxSize().testTag("aqua-home-hero-photo"),
                            contentDescription = catch.speciesName,
                            contentScale = ContentScale.Fit,
                            preservePortraitWithFitBackdrop = false,
                            authToken = accessToken,
                            cacheIdentity = catch.id,
                            onLoadResult = { photoReady = it },
                        )
                    } else {
                        androidx.compose.material3.Text(
                            "照片加载中…", modifier = Modifier.align(Alignment.Center),
                            color = androidx.compose.ui.graphics.Color(0xFF195156),
                        )
                    }
                }
            }

            // C0 remains keyed to the photo and geometry; drag updates only the light.
            Box(Modifier.fillMaxSize().graphicsLayer { alpha = panelAlpha }) {
                AquaGlassUnifiedMaterial(c0Bitmap.takeIf { c0BitmapKey == materialKey }, geometry, light)
            }

            // ---- text, always last --------------------------------------------------------
            Box(Modifier.fillMaxSize().graphicsLayer { alpha = panelAlpha }) {
                AquaGlassPanelText(
                    item = item,
                    layout = cardLayout,
                    geometry = geometry,
                    compact = compact,
                    sideProgress = sideProgress,
                    row1Wraps = row1Wraps,
                    stackMetrics = stackMetrics,
                    weightText = weightText,
                    lengthText = lengthText,
                )
            }
        }
    }
}

@Composable
private fun AquaGlassPanelText(
    item: HomeAchievementItem,
    layout: AquaGlassLayout,
    geometry: AquaGlassCardGeometryPx,
    compact: Boolean,
    sideProgress: Float,
    row1Wraps: Boolean,
    stackMetrics: Boolean,
    weightText: String?,
    lengthText: String?,
) {
    // V3.2 contract: neighbor side cards never render titles, dates, or metrics.
    if (sideProgress >= 0.99f) return
    val textAlpha = (1f - sideProgress * 1.4f).coerceIn(0f, 1f)

    val w = layout.heroWidthDp
    val refS = w / AquaGlassReference.HERO_W_PX
    val cardScale = (w / (AquaGlassReference.HERO_W_PX / AquaGlassReference.PX_PER_DP)).coerceIn(0.84f, 1.30f)
    val titleStyle = AquaGlassType.heroTitle.copy(color = androidx.compose.ui.graphics.Color(0xFF002B32), fontSize = (18 * w / 270).sp)
    val dateStyle = AquaGlassType.heroLocation.copy(color = androidx.compose.ui.graphics.Color(0xFF093B42), fontSize = (11 * w / 270).sp)
    val metricBaseStyle = AquaGlassType.heroMetric.copy(fontSize = (13 * w / 270).sp)
    val unitBaseStyle = AquaGlassType.heroUnit.copy(fontSize = (13 * w / 270).sp)
    val density = LocalDensity.current
    val measurer = androidx.compose.ui.text.rememberTextMeasurer(cacheSize = 12)

    val safePad = w / 18f
    val safeRight = w - safePad
    val safeWidthDp = (safeRight - safePad).coerceAtLeast(1f)
    val panel = layout.panelRectDp()
    val hasMetrics = weightText != null || lengthText != null
    val isCompactMode = compact || !hasMetrics

    // Nominal V3.2 baselines relative to panel.top (shifted down cleanly if content wraps / expands).
    val titleMeasured = measurer.measure(item.title, style = titleStyle)
    val dateMeasured = item.dateText?.takeIf { it.isNotBlank() }?.let { measurer.measure(it, style = dateStyle) }
    val waveClearanceDp = geometry.waveAmplitude / density.density
    val minRow1Top = panel.top + waveClearanceDp + 14f * refS
    val nominalTitleBaseline = panel.top + 53f * refS
    val nominalDateBaseline = panel.top + 50f * refS
    val titleAscentDp = titleMeasured.firstBaseline / density.density
    val dateAscentDp = (dateMeasured?.firstBaseline ?: 0f) / density.density
    val titleBaseline = maxOf(nominalTitleBaseline, minRow1Top + titleAscentDp)
    val titleBottomDp = titleBaseline + (titleMeasured.size.height - titleMeasured.firstBaseline) / density.density
    val dateBaseline = if (row1Wraps) {
        titleBottomDp + 6f * refS + dateAscentDp
    } else {
        maxOf(nominalDateBaseline, minRow1Top + dateAscentDp)
    }
    val row1HeightDp = maxOf(
        titleMeasured.size.height / density.density,
        (dateMeasured?.size?.height ?: 0) / density.density,
    )
    val row1TopDp = titleBaseline - titleAscentDp
    val row1BottomDp = maxOf(
        titleBottomDp,
        dateBaseline + ((dateMeasured?.size?.height ?: 0) - (dateMeasured?.firstBaseline ?: 0f)) / density.density,
    )

    val ruleShiftDp = (row1BottomDp + 8f * refS - (panel.top + 79f * refS)).coerceAtLeast(0f)
    val ruleYDp = panel.top + 79f * refS + ruleShiftDp
    val metricMeasured = measurer.measure("12.88", style = metricBaseStyle)
    val metricHeightDp = maxOf(36f * refS, metricMeasured.size.height / density.density)
    val nominalMetricBaseline = panel.top + 127f * refS + ruleShiftDp
    val unitMeasured = measurer.measure("kg", style = unitBaseStyle)
    val descent = maxOf(
        (metricMeasured.size.height - metricMeasured.firstBaseline) / density.density,
        (unitMeasured.size.height - unitMeasured.firstBaseline) / density.density,
        18f * refS,
    )
    val bottomLimit = panel.bottom - 12f - descent - if (stackMetrics) metricHeightDp + 8f * refS else 0f
    val metricBaseline = maxOf(nominalMetricBaseline, ruleYDp + 16f * refS +
        metricMeasured.firstBaseline / density.density).coerceAtMost(bottomLimit)

    Box(Modifier.fillMaxSize().graphicsLayer { alpha = textAlpha }) {
        // Row 1: species (left) + timestamp (right, no calendar icon).
        if (!row1Wraps) {
            Row(
                modifier = Modifier
                    .offset(safePad.dp, row1TopDp.dp)
                    .size(safeWidthDp.dp, row1HeightDp.coerceAtLeast(8f).dp)
                    .testTag("aqua-home-hero-date-row"),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                if (item.title.isNotBlank()) {
                    androidx.compose.material3.Text(
                        text = item.title,
                        style = titleStyle,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier
                            .weight(1f)
                            .testTag("aqua-home-hero-title"),
                    )
                } else {
                    Spacer(Modifier.weight(1f))
                }
                if (!item.dateText.isNullOrBlank()) {
                    Spacer(Modifier.width((12f * refS).coerceAtLeast(6f).dp))
                    androidx.compose.material3.Text(
                        text = item.dateText,
                        style = dateStyle,
                        maxLines = 1,
                        textAlign = TextAlign.End,
                        modifier = Modifier.testTag("aqua-home-hero-date"),
                    )
                }
            }
        } else {
            Box(
                modifier = Modifier
                    .offset(safePad.dp, row1TopDp.dp)
                    .size(safeWidthDp.dp, (row1BottomDp - row1TopDp).coerceAtLeast(8f).dp)
                    .testTag("aqua-home-hero-date-row"),
            ) {
                if (item.title.isNotBlank()) {
                    BaselineText(
                        text = item.title,
                        style = titleStyle,
                        baselineDp = titleBaseline - row1TopDp,
                        widthDp = safeWidthDp,
                        testTag = "aqua-home-hero-title",
                    )
                }
                if (!item.dateText.isNullOrBlank()) {
                    BaselineText(
                        text = item.dateText,
                        style = dateStyle,
                        baselineDp = dateBaseline - row1TopDp,
                        widthDp = safeWidthDp,
                        textAlign = TextAlign.End,
                        testTag = "aqua-home-hero-date",
                    )
                }
            }
        }

        if (!isCompactMode) {
            // Beveled horizontal divider between Row 1 and Row 2 matching HTML Lab demo().
            Box(
                modifier = Modifier
                    .offset((38f * refS).dp, ruleYDp.dp)
                    .size((544f * refS).coerceAtLeast(1f).dp, (1.6f * refS).coerceAtLeast(0.8f).dp)
                    .background(androidx.compose.ui.graphics.Color(0x3D297E81))
                    .testTag("aqua-home-hero-divider-h"),
            )
            Box(
                modifier = Modifier
                    .offset((38f * refS).dp, (ruleYDp + 2f * refS).dp)
                    .size((544f * refS).coerceAtLeast(1f).dp, (1.5f * refS).coerceAtLeast(0.75f).dp)
                    .background(androidx.compose.ui.graphics.Color(0xADFFFFFF)),
            )

            val columnSplit = w / 2f
            val metricIconSize = 36f * refS
            val metricIconGap = 10f * refS
            val metricHalfWidth = safeWidthDp / 2f

            if (!stackMetrics) {
                // Vertical divider between weight and length (Mode 3 only).
                if (weightText != null && lengthText != null) {
                    val vTop = panel.top + 113f * refS + ruleShiftDp
                    val vBottom = maxOf(panel.top + 162f * refS + ruleShiftDp, metricBaseline + 2f * refS)
                    Box(
                        modifier = Modifier
                            .offset((columnSplit - 0.75f * refS).dp, vTop.dp)
                            .size((1.5f * refS).coerceAtLeast(1f).dp, (vBottom - vTop).coerceAtLeast(12f).dp)
                            .background(androidx.compose.ui.graphics.Color(0x4A1B6E79))
                            .testTag("aqua-home-hero-divider-v"),
                    )
                }

                val dualSlot = (metricHalfWidth - metricIconSize - metricIconGap - 14f * refS).coerceAtLeast(1f)
                val singleSlot = (safeWidthDp - metricIconSize - metricIconGap).coerceAtLeast(1f)
                val sharedFit = if (weightText != null && lengthText != null) {
                    val slotPx = with(density) { dualSlot.dp.toPx() }
                    AquaGlassTextFit.solveFit(slotPx) { fit ->
                        maxOf(
                            measureMetricWidth(measurer, weightText, "kg", fit, cardScale, metricBaseStyle, unitBaseStyle),
                            measureMetricWidth(measurer, lengthText, "cm", fit, cardScale, metricBaseStyle, unitBaseStyle),
                        )
                    }
                } else null
                if (weightText != null) AquaGlassMetricColumn(
                    iconRes = com.yujian.ai.R.drawable.aqua_ic_weight,
                    valueText = weightText,
                    unit = "kg",
                    measurer = measurer,
                    columnLeftDp = safePad,
                    columnRightDp = if (lengthText != null) columnSplit - 6f * refS else safeRight,
                    slotDp = if (lengthText != null) dualSlot else singleSlot,
                    fitOverride = sharedFit,
                    baselineDp = metricBaseline,
                    iconGapDp = metricIconGap,
                    iconSizeDp = metricIconSize,
                    cardScale = cardScale,
                    metricBaseStyle = metricBaseStyle,
                    unitBaseStyle = unitBaseStyle,
                    recordId = item.recordId,
                    field = "weight",
                    testTag = "aqua-home-hero-weight",
                )
                if (lengthText != null) AquaGlassMetricColumn(
                    iconRes = com.yujian.ai.R.drawable.aqua_ic_length,
                    valueText = lengthText,
                    unit = "cm",
                    measurer = measurer,
                    columnLeftDp = if (weightText != null) columnSplit + 6f * refS else safePad,
                    columnRightDp = safeRight,
                    slotDp = if (weightText != null) dualSlot else singleSlot,
                    fitOverride = sharedFit,
                    baselineDp = metricBaseline,
                    iconGapDp = metricIconGap,
                    iconSizeDp = metricIconSize,
                    cardScale = cardScale,
                    metricBaseStyle = metricBaseStyle,
                    unitBaseStyle = unitBaseStyle,
                    recordId = item.recordId,
                    field = "length",
                    testTag = "aqua-home-hero-length",
                )
            } else {
                val singleSlot = (safeWidthDp - metricIconSize - metricIconGap).coerceAtLeast(1f)
                if (weightText != null) AquaGlassMetricColumn(
                    iconRes = com.yujian.ai.R.drawable.aqua_ic_weight,
                    valueText = weightText,
                    unit = "kg",
                    measurer = measurer,
                    columnLeftDp = safePad,
                    columnRightDp = safeRight,
                    slotDp = singleSlot,
                    baselineDp = metricBaseline,
                    iconGapDp = metricIconGap,
                    iconSizeDp = metricIconSize,
                    cardScale = cardScale,
                    metricBaseStyle = metricBaseStyle,
                    unitBaseStyle = unitBaseStyle,
                    recordId = item.recordId,
                    field = "weight",
                    testTag = "aqua-home-hero-weight",
                )
                if (lengthText != null) AquaGlassMetricColumn(
                    iconRes = com.yujian.ai.R.drawable.aqua_ic_length,
                    valueText = lengthText,
                    unit = "cm",
                    measurer = measurer,
                    columnLeftDp = safePad,
                    columnRightDp = safeRight,
                    slotDp = singleSlot,
                    baselineDp = metricBaseline + metricHeightDp + 8f * refS,
                    iconGapDp = metricIconGap,
                    iconSizeDp = metricIconSize,
                    cardScale = cardScale,
                    metricBaseStyle = metricBaseStyle,
                    unitBaseStyle = unitBaseStyle,
                    recordId = item.recordId,
                    field = "length",
                    testTag = "aqua-home-hero-length",
                )
            }
        }
    }
}

/**
 * One column of the symmetric weight/length row: a unified vector icon followed by the
 * baseline-aligned numeric value/unit. Missing metrics never instantiate a column.
 */
@Composable
private fun AquaGlassMetricColumn(
    @androidx.annotation.DrawableRes iconRes: Int,
    valueText: String,
    unit: String,
    measurer: androidx.compose.ui.text.TextMeasurer,
    columnLeftDp: Float,
    columnRightDp: Float,
    slotDp: Float,
    fitOverride: Float? = null,
    baselineDp: Float,
    iconGapDp: Float,
    iconSizeDp: Float,
    cardScale: Float,
    metricBaseStyle: androidx.compose.ui.text.TextStyle,
    unitBaseStyle: androidx.compose.ui.text.TextStyle,
    recordId: String,
    field: String,
    testTag: String,
) {
    val density = LocalDensity.current
    fun build(fit: Float) = buildAnnotatedString {
        pushStyle(
            SpanStyle(
                fontSize = (11.45f * cardScale * fit).sp,
                color = AquaGlassReference.HERO_METRIC_COLOR,
                fontWeight = androidx.compose.ui.text.font.FontWeight.Bold,
            ),
        )
        append(valueText)
        pop()
        append(" ")
        pushStyle(
            SpanStyle(
                fontSize = (AquaGlassReference.HERO_UNIT_SP * cardScale * fit).sp,
                color = AquaGlassReference.HERO_SECONDARY_COLOR,
                fontWeight = androidx.compose.ui.text.font.FontWeight.Medium,
            ),
        )
        append(unit)
        pop()
    }
    val fit = fitOverride ?: remember(valueText, unit, slotDp, cardScale, density.fontScale) {
        val slotPx = with(density) { slotDp.dp.toPx() }
        var lastWidth = 0f
        val solved = AquaGlassTextFit.solveFit(slotPx) { candidate ->
            lastWidth = measurer.measure(
                text = build(candidate),
                style = metricBaseStyle,
            ).size.width.toFloat()
            lastWidth
        }
        android.util.Log.i(
            "KF00AquaGlass",
            "text_fit record=${homeAuditHash(recordId)} field=$field fit=${"%.2f".format(solved)} " +
                "slotPx=${slotPx.toInt()} widthPx=${lastWidth.toInt()}",
        )
        solved
    }
    val annotated = remember(valueText, unit, cardScale, fit) { build(fit) }
    val measuredTextWidthDp = remember(annotated, metricBaseStyle, density.density, density.fontScale) {
        measurer.measure(text = annotated, style = metricBaseStyle).size.width / density.density
    }.coerceAtMost(slotDp)
    val columnWidthDp = (columnRightDp - columnLeftDp).coerceAtLeast(1f)
    val groupWidthDp = (iconSizeDp + iconGapDp + measuredTextWidthDp).coerceAtMost(columnWidthDp)
    val iconStartDp = columnLeftDp + ((columnWidthDp - groupWidthDp) / 2f).coerceAtLeast(0f)
    val textStartDp = iconStartDp + iconSizeDp + iconGapDp
    val textSlotDp = (columnRightDp - textStartDp).coerceAtLeast(1f)
    val run = measurer.measure(text = annotated, style = metricBaseStyle, softWrap = false)
    val iconTopDp = baselineDp - (run.firstBaseline - run.size.height * .5f) / density.density - iconSizeDp / 2f
    Image(
        painter = androidx.compose.ui.res.painterResource(iconRes),
        contentDescription = null,
        modifier = Modifier
            .offset(iconStartDp.dp, iconTopDp.dp)
            .size(iconSizeDp.dp)
            .testTag("$testTag-icon"),
        colorFilter = androidx.compose.ui.graphics.ColorFilter.tint(
            AquaGlassReference.HERO_SECONDARY_COLOR,
        ),
    )
    BaselineAnnotatedText(
        text = annotated,
        style = metricBaseStyle,
        baselineDp = baselineDp,
        modifier = Modifier.offset(textStartDp.dp, 0.dp),
        widthDp = textSlotDp,
        testTag = testTag,
    )
}

private fun measureMetricWidth(
    measurer: androidx.compose.ui.text.TextMeasurer,
    value: String,
    unit: String,
    fit: Float,
    cardScale: Float,
    metricBaseStyle: androidx.compose.ui.text.TextStyle,
    unitBaseStyle: androidx.compose.ui.text.TextStyle,
): Float = measurer.measure(
    text = buildAnnotatedString {
        pushStyle(
            SpanStyle(
                fontSize = (11.45f * cardScale * fit).sp,
                color = AquaGlassReference.HERO_METRIC_COLOR,
                fontWeight = androidx.compose.ui.text.font.FontWeight.Bold,
            ),
        )
        append(value)
        pop()
        append(" ")
        pushStyle(
            SpanStyle(
                fontSize = (AquaGlassReference.HERO_UNIT_SP * cardScale * fit).sp,
                color = AquaGlassReference.HERO_SECONDARY_COLOR,
                fontWeight = androidx.compose.ui.text.font.FontWeight.Medium,
            ),
        )
        append(unit)
        pop()
    },
    style = metricBaseStyle,
).size.width.toFloat()

/**
 * F04: upper bound on how many frames the optical composer waits for the draw receipt. The gate is
 * the receipt identity, not this number — a fixed frame count or delay never stands in for it; this
 * only stops a card whose plan photo never reaches the screen (e.g. a decode failure) from waiting
 * forever.
 */
private const val CAPTURE_FRAME_BUDGET = 120

/** Keep clearance below the final glyph descent and the icon, even for stacked metrics. */
internal fun homePanelHeight(height: Float, scale: Float, title: Float, metric: Float?, stack: Boolean): Float {
    val firstRow = maxOf(79f * scale, title + 30f * scale)
    val measured = if (metric == null) maxOf(.15f * height, title + 28f * scale + 12f)
    else {
        val row = maxOf(36f * scale, metric)
        firstRow + maxOf(48f * scale + row / 2f, 18f * scale + row) +
            (if (stack) row + 8f * scale else 0f) + 12f
    }
    return measured.coerceAtMost(height * .85f)
}
