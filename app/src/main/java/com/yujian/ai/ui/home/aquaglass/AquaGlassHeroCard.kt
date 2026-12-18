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
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawWithContent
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
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.yujian.ai.ui.components.RemoteImage
import com.yujian.ai.ui.home.toFishPhotoBoundingBox
import kotlinx.coroutines.withContext
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive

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
) {
    val density = LocalDensity.current
    val cardW = layout.heroWidthDp
    val cardH = layout.heroHeightDp
    val catch = item.catch
    val infoMeasurer = androidx.compose.ui.text.rememberTextMeasurer(cacheSize = 12)
    val hasWeight = catch.weightKg?.let { it.isFinite() && it > 0f } == true
    val hasLength = catch.lengthCm?.let { it.isFinite() && it > 0f } == true
    val titleHeightPx = if (item.title.isNotBlank()) {
        infoMeasurer.measure(item.title, style = AquaGlassType.heroTitle).size.height
    } else 0
    val dateHeightPx = item.dateText?.takeIf { it.isNotBlank() }?.let {
        infoMeasurer.measure(it, style = AquaGlassType.heroLocation).size.height
    } ?: 0
    val metricHeightPx = if (hasWeight || hasLength) {
        maxOf(
            infoMeasurer.measure("12.88", style = AquaGlassType.heroMetric).size.height,
            infoMeasurer.measure("cm", style = AquaGlassType.heroUnit).size.height,
        )
    } else null
    val geometry = AquaGlassCardGeometryPx.solve(
        cardW, cardH, density.density, density.fontScale,
        maxOf(titleHeightPx, dateHeightPx), metricHeightPx,
    )
    val cardLayout = layout.copy(
        panelOffsetXDp = 0f,
        panelWidthDp = cardW,
        panelOffsetYDp = geometry.panelTop / density.density,
        panelHeightDp = geometry.panelHeight / density.density,
    )
    val panelRect = cardLayout.panelRectDp()

    var photoReady by remember(item.recordId, catch.imageUrl) { mutableStateOf(false) }
    var sourceSize by remember(item.recordId, catch.imageUrl) { mutableStateOf<Pair<Int, Int>?>(null) }
    var planBitmap by remember(item.recordId, catch.imageUrl) { mutableStateOf<Bitmap?>(null) }
    var c0Bitmap by remember(item.recordId, catch.imageUrl) { mutableStateOf<Bitmap?>(null) }
    var c0BitmapKey by remember(item.recordId, catch.imageUrl) { mutableStateOf<String?>(null) }
    val underLayer: GraphicsLayer = rememberGraphicsLayer()

    val compositionHint = catch.compositionHint
    val bbox = remember(compositionHint) { compositionHint?.toFishPhotoBoundingBox() }
    val ambiguous = compositionHint?.ambiguous == true

    val decision = remember(sourceSize, layout.heroWidthDp, layout.heroHeightDp, layout.heroPhotoInsetDp, bbox, ambiguous, panelRect) {
        val size = sourceSize
        if (size == null) {
            null
        } else {
            decideAquaGlassPhoto(
                cardWidthDp = layout.heroWidthDp,
                cardHeightDp = layout.heroHeightDp,
                photoInsetDp = 0f,
                panelRectCardDp = panelRect,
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
        planBitmap = decoded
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
    val finalPhotoReceipt = remember(item.recordId, catch.imageUrl) {
        java.util.concurrent.atomic.AtomicReference<AquaGlassPhotoReceipt?>(null)
    }
    val cardDescription = listOf(item.title, catch.speciesName)
        .filter { it.isNotBlank() }
        .joinToString(" ")
    LaunchedEffect(photoReady, underLayer, planBitmap, materialKey) {
        val source = planBitmap
        val planHash = renderPlan?.planHash
        if (!photoReady || source == null || planHash == null) {
            c0Bitmap = null
            c0BitmapKey = null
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

    val panel = panelRect

    LaunchedEffect(decision?.planId, item.recordId) {
        decision?.let {
            android.util.Log.i(
                "KF00AquaGlass",
                "photo_plan record=${homeAuditHash(item.recordId)} ${it.planId} render=${if (fills) "FULL_BLEED" else "FIT_WITH_BANDS"} " +
                    "card=${"%.1f".format(cardW)}x${"%.1f".format(cardH)}",
            )
        }
    }

    Box(
        modifier = modifier
            .size(cardW.dp, cardH.dp)
            .testTag(if (sideProgress > 0.5f) "aqua-home-side-card" else "aqua-home-hero-card")
            .semantics { contentDescription = cardDescription }
            .clickable { onCatchClick(item.recordId) },
    ) {
        // The shadow source shares the exact outer SDF radius. It stays outside the card edge.
        Canvas(Modifier.fillMaxSize()) {
            drawIntoCanvas { canvas ->
                val shadow = android.graphics.Paint(android.graphics.Paint.ANTI_ALIAS_FLAG).apply {
                    color = android.graphics.Color.TRANSPARENT
                    setShadowLayer(12f * density.density, 0f, 5f * density.density, 0x443B9B9C)
                }
                canvas.nativeCanvas.drawRoundRect(
                    0f, 0f, geometry.width.toFloat(), geometry.height.toFloat(),
                    geometry.radius, geometry.radius, shadow,
                )
            }
        }

        Box(
            modifier = Modifier
                .fillMaxSize()
                .clip(RoundedCornerShape((geometry.radius / density.density).dp)),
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
                        // F03/F04: the receipt is written ONLY when the executor reports that the
                        // final plan photo was actually drawn. An invalid crop/plan/recycled bitmap
                        // or canvas failure returns a rejection and must not renew a success receipt.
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

            // C0 photo -> one dynamic wave panel (C1) -> one SDF glass edge (C2).
            // The material chooses hardware AGSL or the matching Canvas fallback per draw.
            AquaGlassUnifiedMaterial(c0Bitmap.takeIf { c0BitmapKey == materialKey }, geometry)

            // ---- text, always last --------------------------------------------------------
            AquaGlassPanelText(item = item, layout = cardLayout, compact = compact,
                sideProgress = sideProgress, sideDirection = sideDirection)
        }
    }
}

@Composable
private fun AquaGlassPanelText(
    item: HomeAchievementItem,
    layout: AquaGlassLayout,
    compact: Boolean,
    sideProgress: Float,
    sideDirection: Int,
) {
    val w = layout.heroWidthDp
    val h = layout.heroHeightDp
    fun x(refPx: Float) = (refPx - AquaGlassReference.HERO_LEFT_PX) / AquaGlassReference.HERO_W_PX * w
    fun y(refPx: Float) = (refPx - AquaGlassReference.HERO_TOP_PX) / AquaGlassReference.HERO_H_PX * h
    fun width(refPx: Float) = refPx / AquaGlassReference.HERO_W_PX * w
    val density = androidx.compose.ui.platform.LocalDensity.current
    val dateMeasurer = androidx.compose.ui.text.rememberTextMeasurer(cacheSize = 8)

    val weightText = item.catch.weightKg
        ?.takeIf { it.isFinite() && it > 0f }
        ?.let { formatMetric(it.toDouble(), maxDecimals = 2) }
    val lengthText = item.catch.lengthCm
        ?.takeIf { it.isFinite() && it > 0f }
        ?.let { formatMetric(it.toDouble(), maxDecimals = 1) }
    val compactValue = weightText ?: lengthText
    val compactUnit = if (weightText != null) "kg" else if (lengthText != null) "cm" else null
    val metricText = remember(item.recordId, compactValue, compactUnit) {
        buildAnnotatedString {
            if (compactValue != null) {
                append(compactValue)
                compactUnit?.let {
                    append(" ")
                    pushStyle(SpanStyle(fontSize = 16.sp))
                    append(it)
                    pop()
                }
            }
        }
    }

    // Panel text safe rect: (50,42)-(503,180) card-local px -> dp. Every string is bounded by it.
    val safeLeft = x(AquaGlassReference.HERO_LEFT_PX + AquaGlassReference.PANEL_OFFSET_X_PX +
        AquaGlassReference.PANEL_TEXT_LEFT_PX)
    val safeRight = x(AquaGlassReference.HERO_LEFT_PX + AquaGlassReference.PANEL_OFFSET_X_PX +
        AquaGlassReference.PANEL_TEXT_RIGHT_PX)
    val panel = layout.panelRectDp()
    val titleMeasured = dateMeasurer.measure(item.title, style = AquaGlassType.heroTitle)
    val dateMeasured = item.dateText?.takeIf { it.isNotBlank() }
        ?.let { dateMeasurer.measure(it, style = AquaGlassType.heroLocation) }
    val firstRowHeight = if (item.title.isBlank() && dateMeasured == null) 0f else
        maxOf(if (item.title.isBlank()) 0 else titleMeasured.size.height, dateMeasured?.size?.height ?: 0) / density.density
    val firstRowTop = panel.top + 12f
    val titleBaseline = firstRowTop + titleMeasured.firstBaseline / density.density
    val metricMeasured = dateMeasurer.measure("12.88", style = AquaGlassType.heroMetric)
    val metricRowTop = firstRowTop + firstRowHeight + if (firstRowHeight > 0f) 13f else 0f
    val metricBaseline = metricRowTop + metricMeasured.firstBaseline / density.density

    Box(Modifier.fillMaxSize().graphicsLayer { alpha = 1f - sideProgress.coerceIn(0f, 1f) }) {
    if (item.title.isNotBlank()) BaselineText(
        text = item.title,
        style = AquaGlassType.heroTitle,
        baselineDp = titleBaseline,
        modifier = Modifier.offset(safeLeft.dp, 0.dp),
        // R3 FINAL FIX2: reserve the right side of row 1 for the calendar date.
        widthDp = (x(440f) - safeLeft).coerceAtLeast(1f),
        testTag = "aqua-home-hero-title",
    )
    if (compact && compactValue != null) {
        // Side cards keep the single primary metric (no date / dual columns by design).
        BaselineAnnotatedText(
            text = metricText,
            style = AquaGlassType.heroMetric,
            baselineDp = metricBaseline,
            modifier = Modifier.offset(safeLeft.dp, 0.dp),
            widthDp = x(430f) - safeLeft,
            testTag = "aqua-home-hero-metric",
        )
    }
    if (!compact) {
        // R3 FINAL FIX2 P0-03: two-row crystal panel per 00-首页-无徽章.png.
        // Row 1: species (left) + calendar date (right). A light horizontal rule separates it
        // from row 2: weight | length with a vertical rule. No achievement title/badge, no
        // location, no reserved achievement blank.
        val ruleColor = AquaGlassReference.HERO_SECONDARY_COLOR.copy(alpha = 0.28f)

        // Row 1 right: calendar vector + date, vertically centered as one end-aligned group.
        val dateGroupStart = x(452f)
        val dateGroupTop = firstRowTop
        val dateGroupH = firstRowHeight.coerceAtLeast(8f)
        if (!item.dateText.isNullOrBlank()) Box(
            modifier = Modifier
                .offset(dateGroupStart.dp, dateGroupTop.dp)
                .size((safeRight - dateGroupStart).coerceAtLeast(1f).dp, dateGroupH.dp)
                .testTag("aqua-home-hero-date-row"),
        ) {
            Row(
                modifier = Modifier.fillMaxSize(),
                horizontalArrangement = Arrangement.End,
                verticalAlignment = androidx.compose.ui.Alignment.CenterVertically,
            ) {
                Image(
                    painter = androidx.compose.ui.res.painterResource(
                        com.yujian.ai.R.drawable.aqua_ic_calendar,
                    ),
                    contentDescription = null,
                    modifier = Modifier.size(width(15f).coerceAtLeast(9f).dp),
                    colorFilter = androidx.compose.ui.graphics.ColorFilter.tint(
                        AquaGlassReference.HERO_SECONDARY_COLOR,
                    ),
                )
                Spacer(Modifier.width(width(6f).coerceAtLeast(3f).dp))
                androidx.compose.material3.Text(
                    text = item.dateText,
                    style = AquaGlassType.heroLocation,
                    maxLines = 1,
                    textAlign = TextAlign.End,
                    modifier = Modifier.testTag("aqua-home-hero-date"),
                )
            }
        }

        // Horizontal divider between the two rows.
        if ((weightText != null || lengthText != null) && firstRowHeight > 0f) Box(
            modifier = Modifier
                .offset(safeLeft.dp, (metricRowTop - 6f).dp)
                .size((safeRight - safeLeft).coerceAtLeast(1f).dp, 1.dp)
                .background(ruleColor)
                .testTag("aqua-home-hero-divider-h"),
        )

        // Vertical divider between weight and length.
        if (weightText != null && lengthText != null) Box(
            modifier = Modifier
                .offset(x(431f).dp, metricRowTop.dp)
                .size(1.dp, metricMeasured.size.height.div(density.density).coerceAtLeast(1f).dp)
                .background(ruleColor)
                .testTag("aqua-home-hero-divider-v"),
        )

        val metricIconSize = width(21f).coerceAtLeast(12f)
        val metricIconTop = metricRowTop + (metricMeasured.size.height / density.density - metricIconSize) / 2f
        val metricTextStartGap = width(29f).coerceAtLeast(16f)
        val columnSplit = (safeLeft + safeRight) / 2f
        val secondStart = columnSplit + 4f
        val firstSlot = if (lengthText != null) {
            (columnSplit - safeLeft - metricTextStartGap - 4f).coerceAtLeast(1f)
        } else (safeRight - safeLeft - metricTextStartGap).coerceAtLeast(1f)
        val secondSlot = (safeRight - secondStart - metricTextStartGap).coerceAtLeast(1f)
        val sharedFit = if (weightText != null && lengthText != null) {
            val slotPx = with(density) { minOf(firstSlot, secondSlot).dp.toPx() }
            AquaGlassTextFit.solveFit(slotPx) { fit ->
                maxOf(
                    measureMetricWidth(dateMeasurer, weightText, "kg", fit),
                    measureMetricWidth(dateMeasurer, lengthText, "cm", fit),
                )
            }
        } else 1f
        if (weightText != null) AquaGlassMetricColumn(
            iconRes = com.yujian.ai.R.drawable.aqua_ic_weight,
            valueText = weightText,
            unit = "kg",
            measurer = dateMeasurer,
            slotDp = firstSlot,
            fitOverride = if (lengthText != null) sharedFit else null,
            baselineDp = metricBaseline,
            iconStartDp = safeLeft,
            textStartDp = safeLeft + metricTextStartGap,
            iconTopDp = metricIconTop,
            iconSizeDp = metricIconSize,
            recordId = item.recordId,
            field = "weight",
            testTag = "aqua-home-hero-weight",
        )
        if (lengthText != null) AquaGlassMetricColumn(
            iconRes = com.yujian.ai.R.drawable.aqua_ic_length,
            valueText = lengthText,
            unit = "cm",
            measurer = dateMeasurer,
            slotDp = if (weightText != null) secondSlot else firstSlot,
            fitOverride = if (weightText != null) sharedFit else null,
            baselineDp = metricBaseline,
            iconStartDp = if (weightText != null) secondStart else safeLeft,
            textStartDp = (if (weightText != null) secondStart else safeLeft) + metricTextStartGap,
            iconTopDp = metricIconTop,
            iconSizeDp = metricIconSize,
            recordId = item.recordId,
            field = "length",
            testTag = "aqua-home-hero-length",
        )
    }
    }
    if (sideProgress > 0f) {
        val visibleWidth = (layout.sideVisibleDp / AquaGlassReference.SIDE_SCALE_X)
            .coerceIn(40f, w * 0.35f)
        val sideStart = if (sideDirection > 0) w - visibleWidth - 5f else 5f
        Box(Modifier.fillMaxSize().graphicsLayer { alpha = sideProgress.coerceIn(0f, 1f) }) {
            if (item.title.isNotBlank()) BaselineText(
                text = item.title,
                style = AquaGlassType.heroTitle.copy(fontSize = 9.sp),
                baselineDp = titleBaseline,
                modifier = Modifier.offset(sideStart.dp, 0.dp),
                widthDp = visibleWidth,
                testTag = "aqua-home-side-title",
            )
            if (compactValue != null) BaselineText(
                text = "$compactValue $compactUnit",
                style = AquaGlassType.heroMetric.copy(fontSize = 10.sp),
                baselineDp = metricBaseline,
                modifier = Modifier.offset(sideStart.dp, 0.dp),
                widthDp = visibleWidth,
                testTag = "aqua-home-side-metric",
            )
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
    slotDp: Float,
    fitOverride: Float? = null,
    baselineDp: Float,
    iconStartDp: Float,
    textStartDp: Float,
    iconTopDp: Float,
    iconSizeDp: Float,
    recordId: String,
    field: String,
    testTag: String,
) {
    val density = androidx.compose.ui.platform.LocalDensity.current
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
    fun build(fit: Float) = buildAnnotatedString {
        pushStyle(
            SpanStyle(
                fontSize = (AquaGlassReference.HERO_WEIGHT_SP * fit).sp,
                color = AquaGlassReference.HERO_METRIC_COLOR,
                fontWeight = androidx.compose.ui.text.font.FontWeight.Bold,
            ),
        )
        append(valueText)
        pop()
        append(" ")
        pushStyle(
            SpanStyle(
                fontSize = (16f * fit).sp,
                color = AquaGlassReference.HERO_SECONDARY_COLOR,
            ),
        )
        append(unit)
        pop()
    }
    val fit = fitOverride ?: remember(valueText, unit, slotDp, density.fontScale) {
        val slotPx = with(density) { slotDp.dp.toPx() }
        var lastWidth = 0f
        val solved = AquaGlassTextFit.solveFit(slotPx) { candidate ->
            lastWidth = measurer.measure(
                text = build(candidate),
                style = AquaGlassType.heroMetric,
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
    BaselineAnnotatedText(
        text = build(fit),
        style = AquaGlassType.heroMetric,
        baselineDp = baselineDp,
        modifier = Modifier.offset(textStartDp.dp, 0.dp),
        widthDp = slotDp,
        testTag = testTag,
    )
}

private fun measureMetricWidth(
    measurer: androidx.compose.ui.text.TextMeasurer,
    value: String,
    unit: String,
    fit: Float,
): Float = measurer.measure(
    text = buildAnnotatedString {
        pushStyle(
            SpanStyle(
                fontSize = (AquaGlassReference.HERO_WEIGHT_SP * fit).sp,
                color = AquaGlassReference.HERO_METRIC_COLOR,
                fontWeight = androidx.compose.ui.text.font.FontWeight.Bold,
            ),
        )
        append(value)
        pop()
        append(" ")
        pushStyle(
            SpanStyle(
                fontSize = (16f * fit).sp,
                color = AquaGlassReference.HERO_SECONDARY_COLOR,
            ),
        )
        append(unit)
        pop()
    },
    style = AquaGlassType.heroMetric,
).size.width.toFloat()

/**
 * F04: upper bound on how many frames the optical composer waits for the draw receipt. The gate is
 * the receipt identity, not this number — a fixed frame count or delay never stands in for it; this
 * only stops a card whose plan photo never reaches the screen (e.g. a decode failure) from waiting
 * forever.
 */
private const val CAPTURE_FRAME_BUDGET = 120
