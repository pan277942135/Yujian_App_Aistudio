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
import androidx.compose.ui.graphics.asAndroidBitmap
import androidx.compose.ui.graphics.drawscope.drawIntoCanvas
import androidx.compose.ui.graphics.nativeCanvas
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
    sideDirection: Int = 0,
    pressScale: Float = 1f,
    suppressPhoto: Boolean = false,
    panelAlpha: Float = 1f,
    onPhotoSlotUpdated: ((rectRootPx: Rect, cornerPx: Float, plan: AquaGlassRenderPlan?, bitmap: Bitmap?) -> Unit)? = null,
    onCardTap: (() -> Unit)? = null,
    handleClickDirectly: Boolean = true,
    fishFilmState: FishFilmMotion.FishLightState? = null,
    verifiedGeometry: FishFilmVerification? = null,
    glassEdgeReflect: Float = 0f,
    physicalPage: Int = -1,
    onReturnDraw: ((Int,String) -> Unit)? = null,
    centered: Boolean = false,
    owner: String,
    onFirstPhotoDrawn: ((String) -> Unit)? = null,
) {
    val density = LocalDensity.current
    val cardW = layout.heroWidthDp
    val cardH = layout.heroHeightDp - if ((item.catch.weightKg ?: 0f) <= 0f &&
        (item.catch.lengthCm ?: 0f) <= 0f) cardW * 25f / 270f else 0f
    val cardScale = (cardW / 237.6f).coerceIn(0.88f, 1.24f)
    val titleStyle = AquaGlassType.heroTitle.copy(fontSize = (15.8f * cardScale).sp)
    val dateStyle = AquaGlassType.heroLocation.copy(fontSize = (9.68f * cardScale).sp)
    val metricStyle = AquaGlassType.heroMetric.copy(fontSize = (11.45f * cardScale).sp)
    val unitStyle = AquaGlassType.heroUnit.copy(fontSize = (11.45f * cardScale).sp)
    val catch = item.catch
    val infoMeasurer = androidx.compose.ui.text.rememberTextMeasurer(cacheSize = 12)
    val hasWeight = catch.weightKg?.let { it.isFinite() && it > 0f } == true
    val hasLength = catch.lengthCm?.let { it.isFinite() && it > 0f } == true
    val titleHeightPx = if (item.title.isNotBlank()) {
        infoMeasurer.measure(item.title, style = titleStyle).size.height
    } else 0
    val dateHeightPx = item.dateText?.takeIf { it.isNotBlank() }?.let {
        infoMeasurer.measure(it, style = dateStyle).size.height
    } ?: 0
    val refS = cardW / AquaGlassReference.HERO_W_PX
    val safePadDp = AquaGlassReference.PANEL_TEXT_LEFT_PX * refS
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
    val dualFitCheck = if (weightText != null && lengthText != null) {
        val slotPx = with(density) { dualSlotDp.dp.toPx() }
        AquaGlassTextFit.solveFit(slotPx) { fit ->
            maxOf(
                measureMetricWidth(infoMeasurer, weightText, "kg", fit, cardScale, metricStyle, unitStyle),
                measureMetricWidth(infoMeasurer, lengthText, "cm", fit, cardScale, metricStyle, unitStyle),
            )
        }
    } else 1f
    val stackMetrics = weightText != null && lengthText != null && dualFitCheck < 0.72f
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
    val geometry = measuredGeometry.copy(
        panelTop = minOf(cardW * 328f / 270f * density.density,
            measuredGeometry.height - maxOf(titleHeightPx, dateHeightPx) - row1WrapExtraPx -
                (singleMetricHeightPx ?: 0) - metricWrapExtraPx - 16f * density.density),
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
        it.key.record == catch.id && it.key.version == catch.imageUrl && !it.bitmap.isRecycled }
    val inFlight by remember(centered, trip) {
        androidx.compose.runtime.derivedStateOf { centered && trip != null && SaveMotion.position(trip.progress.value) < 1f }
    }
    // A pager page may exist before the matching flight. Adopt the actual pixels on
    // that composition and retain them through handoff, only within this owner/version.
    var retained by remember(owner, item.recordId, catch.imageUrl) { mutableStateOf<Bitmap?>(null) }
    val local = trip?.bitmap ?: retained?.takeUnless { it.isRecycled }
    if (trip != null && retained !== trip.bitmap) SideEffect { retained = trip.bitmap }
    var photoReady by remember(owner, item.recordId, catch.imageUrl) { mutableStateOf(false) }
    var firstDrawnNotified by remember(owner, item.recordId, catch.imageUrl) { mutableStateOf(false) }
    var intrinsic by remember(owner, item.recordId, catch.imageUrl) { mutableStateOf<Pair<Int, Int>?>(null) }
    val sourceSize = remember(local, intrinsic) { local?.let { it.width to it.height } ?: intrinsic }
    var decodedSource by remember(owner, item.recordId, catch.imageUrl) { mutableStateOf<Bitmap?>(null) }
    val planBitmap = local ?: decodedSource
    var c0Bitmap by remember(owner, item.recordId, catch.imageUrl) { mutableStateOf<Bitmap?>(null) }
    var c0BitmapKey by remember(owner, item.recordId, catch.imageUrl) { mutableStateOf<String?>(null) }
    val underLayer: GraphicsLayer = rememberGraphicsLayer()

    val compositionHint = catch.compositionHint
    val bbox = remember(compositionHint) { compositionHint?.toFishPhotoBoundingBox() }
    val ambiguous = compositionHint?.ambiguous == true

    val homePath = verifiedGeometry?.takeIf { it.decision != FishFilmDecision.OFF }?.pathBytes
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

    // R2-06B: decode the source once at the plan's media-viewport pixel size and draw it through
    // the immutable plan. The planner is never invoked a second time in production.
    LaunchedEffect(local, owner, renderPlan?.planHash, item.recordId, accessToken, catch.imageUrl, density.density, layout.heroWidthDp, layout.heroHeightDp) {
        if (local != null) return@LaunchedEffect
        val plan = renderPlan
        val url = resolveImageUrl(catch.imageUrl)
        if (plan == null) {
            decodedSource = null
            return@LaunchedEffect
        }
        val tw = with(density) { layout.heroWidthDp.dp.toPx() }.toInt().coerceAtLeast(1)
        val th = with(density) { layout.heroHeightDp.dp.toPx() }.toInt().coerceAtLeast(1)
        // F01: request-level arbitration for the decoded source Bitmap. A slow decode for an old
        // url/size must not overwrite the Bitmap a newer request already published.
        val decodeToken = newAquaGlassRenderToken()
        val sourceScope = "source:${item.recordId}"
        val decoded = try {
            withContext(kotlinx.coroutines.Dispatchers.IO) {
                com.yujian.ai.ui.components.loadAquaGlassPlanSourceBitmap(url, accessToken, tw, th)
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
        decodedSource = decoded
        if (decoded != null) {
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
        accessToken, item.recordId, catch.imageUrl, renderPlan?.planHash,
        geometry, catch.weightKg, catch.lengthCm, item.title, item.dateText,
    ) {
        listOf(accessToken.hashCode(), item.recordId, catch.imageUrl, renderPlan?.planHash,
            geometry, catch.weightKg, catch.lengthCm, item.title, item.dateText,
            AquaGlassResourceGeneration.current()).joinToString("|")
    }
    val finalPhotoReceipt = remember(owner, item.recordId, catch.imageUrl) {
        java.util.concurrent.atomic.AtomicReference<AquaGlassPhotoReceipt?>(null)
    }
    val cardDescription = buildString {
        append(item.title)
        item.dateText?.takeIf { it.isNotBlank() }?.let { append("，").append(it) }
        weightText?.let { append("，重量 ").append(it).append(" 公斤") }
        lengthText?.let { append("，长度 ").append(it).append(" 厘米") }
    }
    // A GPU readback can stall the RenderThread even for a hidden pager neighbour.
    // Keep a matching material, but leave fresh captures off the shared-photo path.
    val deferReadback = incoming?.departing == true || landing != null || suppressPhoto
    LaunchedEffect(photoReady, underLayer, planBitmap, materialKey, deferReadback) {
        val source = planBitmap
        val planHash = renderPlan?.planHash
        if (!photoReady || source == null || planHash == null) {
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
            val snapshot = runCatching { underLayer.toImageBitmap().asAndroidBitmap() }.getOrNull()
            currentCoroutineContext().ensureActive()
            if (snapshot != null && !snapshot.isRecycled && !token.isStale &&
                AquaGlassRequestArbiter.tryCommit(token, "material:${item.recordId}")) {
                c0Bitmap = snapshot
                c0BitmapKey = materialKey
                android.util.Log.i("KF00AquaGlass", "material_c0_ready plan=${planHash.take(12)} " +
                    "size=${snapshot.width}x${snapshot.height} panelTop=${geometry.panelTop}")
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
    val cardClickModifier = if (handleClickDirectly) {
        Modifier.clickable {
            if (onCardTap != null) onCardTap() else onCatchClick(item.recordId)
        }
    } else {
        Modifier
    }

    Box(
        modifier = modifier
            .size(cardW.dp, cardH.dp)
            // Keep the glass surround and its photograph together. Layout remains
            // measurable while the overlay travels. At the endpoint draw the entire
            // destination under the shared bitmap before acknowledging the lease.
            .graphicsLayer { alpha = if (suppressPhoto || inFlight) 0f else 1f }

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
        // Dual ambient + contact shadows and outer +5 design px beveled liquid-glass frame
        // drawn strictly outside the clipped rounded card edge (matching HTML Lab demo()).
        Canvas(Modifier.fillMaxSize().graphicsLayer { clip = false }) {
            drawIntoCanvas { canvas ->
                val native = canvas.nativeCanvas
                val sPx = geometry.width / AquaGlassReference.HERO_W_PX
                val outset = AquaGlassReference.HERO_FRAME_OUTSET_PX * sPx
                val outerR = geometry.radius + outset
                val ambientShadow = android.graphics.Paint(android.graphics.Paint.ANTI_ALIAS_FLAG).apply {
                    color = android.graphics.Color.TRANSPARENT
                    setShadowLayer(49f * sPx, 0f, 31f * sPx, 0x50065860)
                }
                native.drawRoundRect(
                    -outset, -outset,
                    geometry.width + outset, geometry.height + outset,
                    outerR, outerR, ambientShadow,
                )
                val contactShadow = android.graphics.Paint(android.graphics.Paint.ANTI_ALIAS_FLAG).apply {
                    color = android.graphics.Color.TRANSPARENT
                    setShadowLayer(16f * sPx, 0f, 10f * sPx, 0x42056D77)
                }
                native.drawRoundRect(
                    -outset, -outset,
                    geometry.width + outset, geometry.height + outset,
                    outerR, outerR, contactShadow,
                )
                val outerGlassRim = android.graphics.Paint(android.graphics.Paint.ANTI_ALIAS_FLAG).apply {
                    style = android.graphics.Paint.Style.STROKE
                    strokeWidth = (6f * sPx).coerceAtLeast(1.5f)
                    shader = android.graphics.LinearGradient(
                        -outset, -outset,
                        geometry.width + outset, geometry.height + outset,
                        intArrayOf(
                            0xFAFFFFFF.toInt(),
                            0x5EFFFFFF,
                            0xDAC7FFFF.toInt(),
                            0x60FFFFFF,
                            0xF5FFFFFF.toInt(),
                        ),
                        floatArrayOf(0f, 0.25f, 0.50f, 0.78f, 1f),
                        android.graphics.Shader.TileMode.CLAMP,
                    )
                }
                native.drawRoundRect(
                    -outset * 0.5f, -outset * 0.5f,
                    geometry.width + outset * 0.5f, geometry.height + outset * 0.5f,
                    geometry.radius + outset * 0.5f, geometry.radius + outset * 0.5f,
                    outerGlassRim,
                )
            }
        }

        Box(
            modifier = Modifier
                .fillMaxSize()
                .clip(RoundedCornerShape((geometry.radius / density.density).dp)),
        ) {
            var lastSlotRect by remember(owner, item.recordId, catch.imageUrl) { mutableStateOf<Rect?>(null) }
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
            LaunchedEffect(trip, centered, stamp, renderPlan?.planHash, lastSlotRect, cornerPx) {
                val box = lastSlotRect ?: return@LaunchedEffect
                if (trip != null && renderPlan != null && centered) {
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
                    .clip(RoundedCornerShape(topStart = (22 * cardW / 270).dp, topEnd = (22 * cardW / 270).dp))
                    .onGloballyPositioned { coords ->
                        val rect = coords.boundsInRoot()
                        lastSlotRect = rect
                        onPhotoSlotUpdated?.invoke(rect, cornerPx, renderPlan, planBitmap)
                    }
                    .drawWithContent {
                        underLayer.record { this@drawWithContent.drawContent() }
                        drawLayer(underLayer)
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
                                if (trip != null) lastSlotRect?.let { box ->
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
                    RemoteImage(
                        url = resolveImageUrl(catch.imageUrl),
                        modifier = Modifier.fillMaxSize().testTag("aqua-home-hero-photo"),
                        contentDescription = catch.speciesName,
                        contentScale = if (fills) ContentScale.Crop else ContentScale.Fit,
                        preservePortraitWithFitBackdrop = false,
                        authToken = accessToken,
                        cacheIdentity = catch.id,
                        smartFishPhoto = fills && planBitmapNow == null,
                        fishBoundingBox = if (fills) bbox else null,
                        fishSubjectAmbiguous = ambiguous,
                        fishPhotoSourceVersion = catch.imageUrl,
                        onLoadResult = { loaded ->
                            photoReady = loaded
                        },
                        onIntrinsicSize = { w, h -> intrinsic = w to h },
                    )
                }
            }

            // V2.2 Fish Film («鱼影浮生»): rendered STRICTLY when verified decision != OFF
            // and clipped to the real persisted cubic contour (never bbox, never fake glint).
            val filmRec = verifiedGeometry?.record
            val filmPathBytes = verifiedGeometry?.pathBytes
            if (fishFilmState != null && fishFilmState.gain > 0.002f &&
                !suppressPhoto &&
                verifiedGeometry != null &&
                verifiedGeometry.decision != FishFilmDecision.OFF &&
                filmRec != null &&
                filmPathBytes != null
            ) {
                val contextForTex = androidx.compose.ui.platform.LocalContext.current
                val caustics = remember(contextForTex) { FishFilmCausticsTexture.get(contextForTex) }
                val planNow = renderPlan
                val planBitmapNow = planBitmap
                Canvas(modifier = Modifier.fillMaxSize()) {
                    val drawW: Float
                    val drawH: Float
                    val offX: Float
                    val offY: Float
                    val planDraw = if (planNow != null) aquaGlassPlanDraw(planNow, density.density) else null
                    val mappedCrop = if (planNow != null && planBitmapNow != null && !planBitmapNow.isRecycled) {
                        aquaGlassMapCrop(planNow, planBitmapNow.width, planBitmapNow.height)
                    } else null
                    if (planNow != null && planBitmapNow != null && planDraw != null && mappedCrop != null &&
                        mappedCrop.width > 0f && mappedCrop.height > 0f
                    ) {
                        val dstLeft: Float
                        val dstTop: Float
                        val dstW: Float
                        val dstH: Float
                        if (planNow.fillMode == AquaGlassPhotoMode.FULL_BLEED.name) {
                            dstLeft = planDraw.dstLeftPx
                            dstTop = planDraw.dstTopPx
                            dstW = planDraw.dstWidthPx
                            dstH = planDraw.dstHeightPx
                        } else {
                            val sourceScale = planNow.scale * density.density
                            dstW = planNow.cropWidthPx * sourceScale
                            dstH = planNow.cropHeightPx * sourceScale
                            dstLeft = planDraw.dstLeftPx + (planDraw.dstWidthPx - dstW) / 2f + planNow.offsetXDp * density.density
                            dstTop = planDraw.dstTopPx + (planDraw.dstHeightPx - dstH) / 2f + planNow.offsetYDp * density.density
                        }
                        val sx = dstW / mappedCrop.width
                        val sy = dstH / mappedCrop.height
                        drawW = planBitmapNow.width * sx
                        drawH = planBitmapNow.height * sy
                        offX = dstLeft - mappedCrop.left * sx
                        offY = dstTop - mappedCrop.top * sy
                    } else {
                        val coverScale = maxOf(
                            size.width / filmRec.uprightWidthPx.coerceAtLeast(1).toFloat(),
                            size.height / filmRec.uprightHeightPx.coerceAtLeast(1).toFloat(),
                        )
                        drawW = filmRec.uprightWidthPx * coverScale
                        drawH = filmRec.uprightHeightPx * coverScale
                        offX = (size.width - drawW) * 0.5f
                        offY = (size.height - drawH) * 0.5f
                    }
                    val path = FishContourMaskBuilder.buildPath(filmPathBytes, drawW, drawH, offX, offY)
                    if (path != null) {
                        val cx = offX + drawW * filmRec.centroidX
                        val cy = offY + drawH * filmRec.centroidY
                        drawIntoCanvas { canvas ->
                            FishFilmRenderer.drawFallbackFilm(
                                canvas = canvas.nativeCanvas,
                                maskPath = path,
                                caustics = caustics,
                                widthPx = size.width,
                                heightPx = size.height,
                                centerX = cx,
                                centerY = cy,
                                isVertical = filmRec.isVerticalFish,
                                strength = fishFilmState.gain,
                                phase = fishFilmState.phase,
                                direction = fishFilmState.direction,
                            )
                        }
                    }
                }
            }

            // V2.2 border-only glass edge specular reflection (0.86 * sin(pi*u)); never covers fish subject.
            if (glassEdgeReflect > 0.01f && !suppressPhoto) {
                Canvas(modifier = Modifier.fillMaxSize()) {
                    val r = geometry.radius
                    val strokeW = 2.0f * density.density
                    val edgeBrush = androidx.compose.ui.graphics.Brush.linearGradient(
                        colors = listOf(
                            Color.White.copy(alpha = 0.0f),
                            Color(0xFFCFFBFF).copy(alpha = 0.36f * glassEdgeReflect),
                            Color.White.copy(alpha = 0.62f * glassEdgeReflect),
                            Color.White.copy(alpha = 0.0f),
                        ),
                        start = androidx.compose.ui.geometry.Offset(0f, 0f),
                        end = androidx.compose.ui.geometry.Offset(size.width, size.height),
                    )
                    drawRoundRect(
                        brush = edgeBrush,
                        cornerRadius = androidx.compose.ui.geometry.CornerRadius(r, r),
                        style = androidx.compose.ui.graphics.drawscope.Stroke(width = strokeW),
                    )
                }
            }

            // C0 photo -> one dynamic cubic-Bezier wave panel (C1) -> one SDF glass edge (C2).
            Box(Modifier.fillMaxSize().graphicsLayer { alpha = panelAlpha }) {
                Box(Modifier.offset(y = cardLayout.panelOffsetYDp.dp)
                    .size(cardW.dp, cardLayout.panelHeightDp.dp)
                    .background(androidx.compose.ui.graphics.Brush.linearGradient(listOf(Color(0xDEFFFFFF), Color(0xE6C5F5F2)))))
                AquaGlassUnifiedMaterial(c0Bitmap.takeIf { c0BitmapKey == materialKey }, geometry)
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
    val titleStyle = AquaGlassType.heroTitle.copy(fontSize = (18 * w / 270).sp)
    val dateStyle = AquaGlassType.heroLocation.copy(fontSize = (11 * w / 270).sp)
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

    val ruleShiftDp = if (row1Wraps) {
        (row1BottomDp + 10f * refS - (panel.top + 79f * refS)).coerceAtLeast(0f)
    } else 0f
    val ruleYDp = panel.top + 79f * refS + ruleShiftDp
    val metricMeasured = measurer.measure("12.88", style = metricBaseStyle)
    val metricHeightDp = metricMeasured.size.height / density.density
    val nominalMetricBaseline = panel.top + 127f * refS + ruleShiftDp
    val metricBaseline = maxOf(nominalMetricBaseline, ruleYDp + 16f * refS + metricMeasured.firstBaseline / density.density)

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
    val measuredTextWidthDp = remember(annotated, metricBaseStyle, density.density) {
        measurer.measure(text = annotated, style = metricBaseStyle).size.width / density.density
    }.coerceAtMost(slotDp)
    val columnWidthDp = (columnRightDp - columnLeftDp).coerceAtLeast(1f)
    val groupWidthDp = (iconSizeDp + iconGapDp + measuredTextWidthDp).coerceAtMost(columnWidthDp)
    val iconStartDp = columnLeftDp + ((columnWidthDp - groupWidthDp) / 2f).coerceAtLeast(0f)
    val textStartDp = iconStartDp + iconSizeDp + iconGapDp
    val textSlotDp = (columnRightDp - textStartDp).coerceAtLeast(1f)
    val iconTopDp = baselineDp - (11.45f * cardScale * fit) * 0.36f - iconSizeDp / 2f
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
