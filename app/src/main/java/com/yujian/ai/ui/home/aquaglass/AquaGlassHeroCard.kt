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
    val cardScale = (cardW / 237.6f).coerceIn(0.88f, 1.24f)
    val titleStyle = AquaGlassType.heroTitle.copy(fontSize = (15.8f * cardScale).sp)
    val dateStyle = AquaGlassType.heroLocation.copy(fontSize = (11.5f * cardScale).sp)
    val metricStyle = AquaGlassType.heroMetric.copy(fontSize = (AquaGlassReference.HERO_WEIGHT_SP * cardScale).sp)
    val unitStyle = AquaGlassType.heroUnit.copy(fontSize = (15.5f * cardScale).sp)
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
    val metricHeightPx = if (hasWeight || hasLength) {
        maxOf(
            infoMeasurer.measure("12.88", style = metricStyle).size.height,
            infoMeasurer.measure("cm", style = unitStyle).size.height,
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
                    setShadowLayer(16f * density.density * cardScale, 0f, 6f * density.density * cardScale, 0x38288C8E)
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
                        preservePortraitWithFitBackdrop = false,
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
            AquaGlassPanelText(
                item = item,
                layout = cardLayout,
                geometry = geometry,
                compact = compact,
                sideProgress = sideProgress,
                sideDirection = sideDirection,
            )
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
    sideDirection: Int,
) {
    val w = layout.heroWidthDp
    val h = layout.heroHeightDp
    val cardScale = (w / 237.6f).coerceIn(0.88f, 1.24f)
    val titleStyle = AquaGlassType.heroTitle.copy(fontSize = (15.8f * cardScale).sp)
    val dateStyle = AquaGlassType.heroLocation.copy(fontSize = (11.5f * cardScale).sp)
    val metricBaseStyle = AquaGlassType.heroMetric.copy(fontSize = (AquaGlassReference.HERO_WEIGHT_SP * cardScale).sp)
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
    val metricText = remember(item.recordId, compactValue, compactUnit, cardScale) {
        buildAnnotatedString {
            if (compactValue != null) {
                append(compactValue)
                compactUnit?.let {
                    append(" ")
                    pushStyle(SpanStyle(fontSize = (15.5f * cardScale).sp))
                    append(it)
                    pop()
                }
            }
        }
    }

    // Symmetric safe horizontal margins so the divider and metric columns align cleanly to w / 2f.
    val safePad = 18f * cardScale
    val safeLeft = safePad
    val safeRight = w - safePad
    val panel = layout.panelRectDp()
    val titleMeasured = dateMeasurer.measure(item.title, style = titleStyle)
    val dateMeasured = item.dateText?.takeIf { it.isNotBlank() }
        ?.let { dateMeasurer.measure(it, style = dateStyle) }
    val firstRowHeight = if (item.title.isBlank() && dateMeasured == null) 0f else
        maxOf(if (item.title.isBlank()) 0 else titleMeasured.size.height, dateMeasured?.size?.height ?: 0) / density.density
    val firstRowTop = panel.top + 12f * cardScale + (geometry.waveAmplitude / density.density)
    val titleBaseline = firstRowTop + titleMeasured.firstBaseline / density.density
    val metricMeasured = dateMeasurer.measure("12.88", style = metricBaseStyle)
    val metricRowTop = firstRowTop + firstRowHeight + if (firstRowHeight > 0f) 13f * cardScale else 0f
    val metricBaseline = metricRowTop + metricMeasured.firstBaseline / density.density

    Box(Modifier.fillMaxSize().graphicsLayer { alpha = 1f - sideProgress.coerceIn(0f, 1f) }) {
    if (compact) {
        if (item.title.isNotBlank()) BaselineText(
            text = item.title,
            style = titleStyle,
            baselineDp = titleBaseline,
            modifier = Modifier.offset(safeLeft.dp, 0.dp),
            widthDp = (safeRight - safeLeft).coerceAtLeast(1f),
            testTag = "aqua-home-hero-title",
        )
        if (compactValue != null) {
            // Side cards keep the single primary metric (no date / dual columns by design).
            BaselineAnnotatedText(
                text = metricText,
                style = metricBaseStyle,
                baselineDp = metricBaseline,
                modifier = Modifier.offset(safeLeft.dp, 0.dp),
                widthDp = (safeRight - safeLeft).coerceAtLeast(1f),
                testTag = "aqua-home-hero-metric",
            )
        }
    }
    if (!compact) {
        // Two-row crystal panel per 00-首页-无徽章.png:
        // Row 1: species (left) + calendar date (right) in one vertically centered Row.
        // Row 2: weight | length with balanced icons centered around w / 2f.
        val ruleColor = AquaGlassReference.HERO_SECONDARY_COLOR.copy(alpha = 0.24f)

        if (firstRowHeight > 0f) Row(
            modifier = Modifier
                .offset(safeLeft.dp, firstRowTop.dp)
                .size((safeRight - safeLeft).coerceAtLeast(1f).dp, firstRowHeight.coerceAtLeast(8f).dp)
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
                Spacer(Modifier.width((8f * cardScale).dp))
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.End,
                ) {
                    Image(
                        painter = androidx.compose.ui.res.painterResource(
                            com.yujian.ai.R.drawable.aqua_ic_calendar,
                        ),
                        contentDescription = null,
                        modifier = Modifier.size((14.5f * cardScale).dp),
                        colorFilter = androidx.compose.ui.graphics.ColorFilter.tint(
                            AquaGlassReference.HERO_SECONDARY_COLOR,
                        ),
                    )
                    Spacer(Modifier.width((4f * cardScale).dp))
                    androidx.compose.material3.Text(
                        text = item.dateText,
                        style = dateStyle,
                        maxLines = 1,
                        textAlign = TextAlign.End,
                        modifier = Modifier.testTag("aqua-home-hero-date"),
                    )
                }
            }
        }

        // Horizontal divider between the two rows.
        if ((weightText != null || lengthText != null) && firstRowHeight > 0f) Box(
            modifier = Modifier
                .offset(safeLeft.dp, (metricRowTop - 6.5f * cardScale).dp)
                .size((safeRight - safeLeft).coerceAtLeast(1f).dp, 1.dp)
                .background(ruleColor)
                .testTag("aqua-home-hero-divider-h"),
        )

        val columnSplit = w / 2f
        val metricIconSize = 18.5f * cardScale
        val metricIconGap = 5f * cardScale
        val metricHalfWidth = (safeRight - safeLeft) / 2f

        // Centered vertical divider between weight and length.
        if (weightText != null && lengthText != null) Box(
            modifier = Modifier
                .offset((columnSplit - 0.5f).dp, (metricRowTop + 2f * cardScale).dp)
                .size(1.dp, (metricMeasured.size.height / density.density - 4f * cardScale).coerceAtLeast(10f).dp)
                .background(ruleColor)
                .testTag("aqua-home-hero-divider-v"),
        )

        val dualSlot = (metricHalfWidth - metricIconSize - metricIconGap - 8f * cardScale).coerceAtLeast(1f)
        val singleSlot = ((safeRight - safeLeft) - metricIconSize - metricIconGap).coerceAtLeast(1f)
        val sharedFit = if (weightText != null && lengthText != null) {
            val slotPx = with(density) { dualSlot.dp.toPx() }
            AquaGlassTextFit.solveFit(slotPx) { fit ->
                maxOf(
                    measureMetricWidth(dateMeasurer, weightText, "kg", fit, cardScale, metricBaseStyle),
                    measureMetricWidth(dateMeasurer, lengthText, "cm", fit, cardScale, metricBaseStyle),
                )
            }
        } else null
        if (weightText != null) AquaGlassMetricColumn(
            iconRes = com.yujian.ai.R.drawable.aqua_ic_weight,
            valueText = weightText,
            unit = "kg",
            measurer = dateMeasurer,
            columnLeftDp = safeLeft,
            columnRightDp = if (lengthText != null) columnSplit - 4f * cardScale else safeRight,
            slotDp = if (lengthText != null) dualSlot else singleSlot,
            fitOverride = sharedFit,
            baselineDp = metricBaseline,
            iconGapDp = metricIconGap,
            iconSizeDp = metricIconSize,
            cardScale = cardScale,
            metricBaseStyle = metricBaseStyle,
            recordId = item.recordId,
            field = "weight",
            testTag = "aqua-home-hero-weight",
        )
        if (lengthText != null) AquaGlassMetricColumn(
            iconRes = com.yujian.ai.R.drawable.aqua_ic_length,
            valueText = lengthText,
            unit = "cm",
            measurer = dateMeasurer,
            columnLeftDp = if (weightText != null) columnSplit + 4f * cardScale else safeLeft,
            columnRightDp = safeRight,
            slotDp = if (weightText != null) dualSlot else singleSlot,
            fitOverride = sharedFit,
            baselineDp = metricBaseline,
            iconGapDp = metricIconGap,
            iconSizeDp = metricIconSize,
            cardScale = cardScale,
            metricBaseStyle = metricBaseStyle,
            recordId = item.recordId,
            field = "length",
            testTag = "aqua-home-hero-length",
        )
    }
    }
    if (sideProgress > 0f) {
        val visibleWidth = (layout.sideVisibleDp / AquaGlassReference.SIDE_SCALE_X)
            .coerceIn(40f, w * 0.35f)
        val sideStart = if (sideDirection > 0) w - visibleWidth - 6f * cardScale else 6f * cardScale
        Box(Modifier.fillMaxSize().graphicsLayer { alpha = sideProgress.coerceIn(0f, 1f) }) {
            if (item.title.isNotBlank()) BaselineText(
                text = item.title,
                style = AquaGlassType.heroTitle.copy(fontSize = (11.5f * cardScale).sp),
                baselineDp = titleBaseline,
                modifier = Modifier.offset(sideStart.dp, 0.dp),
                widthDp = visibleWidth,
                testTag = "aqua-home-side-title",
            )
            if (compactValue != null) BaselineText(
                text = "$compactValue $compactUnit",
                style = AquaGlassType.heroMetric.copy(fontSize = (11f * cardScale).sp),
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
    columnLeftDp: Float,
    columnRightDp: Float,
    slotDp: Float,
    fitOverride: Float? = null,
    baselineDp: Float,
    iconGapDp: Float,
    iconSizeDp: Float,
    cardScale: Float,
    metricBaseStyle: androidx.compose.ui.text.TextStyle,
    recordId: String,
    field: String,
    testTag: String,
) {
    val density = androidx.compose.ui.platform.LocalDensity.current
    fun build(fit: Float) = buildAnnotatedString {
        pushStyle(
            SpanStyle(
                fontSize = (AquaGlassReference.HERO_WEIGHT_SP * cardScale * fit).sp,
                color = AquaGlassReference.HERO_METRIC_COLOR,
                fontWeight = androidx.compose.ui.text.font.FontWeight.Bold,
            ),
        )
        append(valueText)
        pop()
        append(" ")
        pushStyle(
            SpanStyle(
                fontSize = (15.5f * cardScale * fit).sp,
                color = AquaGlassReference.HERO_SECONDARY_COLOR,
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
    // Align icon center to the optical cap-height midpoint of the fitted bold numerals.
    val iconTopDp = baselineDp - (AquaGlassReference.HERO_WEIGHT_SP * cardScale * fit) * 0.36f - iconSizeDp / 2f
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
): Float = measurer.measure(
    text = buildAnnotatedString {
        pushStyle(
            SpanStyle(
                fontSize = (AquaGlassReference.HERO_WEIGHT_SP * cardScale * fit).sp,
                color = AquaGlassReference.HERO_METRIC_COLOR,
                fontWeight = androidx.compose.ui.text.font.FontWeight.Bold,
            ),
        )
        append(value)
        pop()
        append(" ")
        pushStyle(
            SpanStyle(
                fontSize = (15.5f * cardScale * fit).sp,
                color = AquaGlassReference.HERO_SECONDARY_COLOR,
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
