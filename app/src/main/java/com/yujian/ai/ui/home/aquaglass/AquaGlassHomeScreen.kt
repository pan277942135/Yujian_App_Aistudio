package com.yujian.ai.ui.home.aquaglass

import android.graphics.Bitmap
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.asPaddingValues
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.PageSize
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.drawscope.drawIntoCanvas
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import com.yujian.ai.catches.CatchStatistics
import com.yujian.ai.catches.RemoteCatch
import com.yujian.ai.ui.components.RemoteImage
import com.yujian.ai.ui.home.HomeMotionState
import com.yujian.ai.ui.home.GeminiHomeScrollPolicy
import com.yujian.ai.ui.home.resolveHomeStatValues
import com.yujian.ai.ui.home.resolveResolvedHomeGeometry
import kotlin.math.abs
import kotlin.math.min

/**
 * KF00 Aqua Glass V2.2 — the complete NORMAL home, built from scratch on the frozen pack.
 *
 * Nothing here derives from `GeminiNormalHomeContent`, the old hero card or the old background: the
 * screen positions every anchor through [solveAquaGlassLayout], composes the frozen resources, and
 * keeps the business wiring (statistics, album selection, capture, avatars) that was already
 * verified.
 */
@Composable
internal fun AquaGlassHomeContent(
    statistics: CatchStatistics,
    recentCatches: List<RemoteCatch>,
    resolveImageUrl: (String?) -> String?,
    accessToken: String,
    isLoggedIn: Boolean,
    avatarUrl: String?,
    onIdentify: () -> Unit,
    onLoginClick: () -> Unit,
    onSpeciesClick: () -> Unit,
    onCatchesClick: () -> Unit,
    onRecordDaysClick: () -> Unit,
    onProfileClick: () -> Unit,
    onCatchClick: (String) -> Unit,
    isResolving: Boolean,
    motionState: HomeMotionState,
    initialSelectedCatchId: String?,
    modifier: Modifier = Modifier,
) {
    val maps = rememberAquaGlassFrozenMaps()
    val capability = remember(maps) { resolveAquaGlassCapability(maps) }
    val density = LocalDensity.current
    val layoutDirection = LocalLayoutDirection.current
    val insets = WindowInsets.safeDrawing.asPaddingValues()

    val coverage = remember(isLoggedIn, isResolving, recentCatches, statistics) {
        resolveAchievementCoverage(
            isLoggedIn = isLoggedIn,
            isResolving = isResolving,
            recentCount = recentCatches.size,
            statistics = statistics,
        )
    }
    val selection = remember(recentCatches, coverage, statistics) {
        selectHomeAchievements(
            catches = recentCatches,
            coverage = coverage,
            statistics = statistics,
        )
    }

    BoxWithConstraints(modifier = modifier.fillMaxSize().background(Color(0xFF0B4E5C))) {
        val verticalInsets = insets
        val viewportWidthDp = maxWidth.value
        val viewportHeightDp = maxHeight.value
        // The hero size and the scroll decision come from the inherited pure geometry solver; this
        // page solver only lays the frozen anchors around the card it is given.
        val inherited = remember(viewportWidthDp, viewportHeightDp, verticalInsets, selection.items.size, density.fontScale) {
            resolveResolvedHomeGeometry(
                availableWidthDp = viewportWidthDp,
                availableCardHeightDp = (viewportHeightDp - verticalInsets.calculateTopPadding().value -
                    verticalInsets.calculateBottomPadding().value - 200f).coerceAtLeast(160f),
                maxCardWidthDp = viewportWidthDp * AquaGlassReference.HERO_WIDTH_FRACTION,
                maxCardHeightDp = viewportHeightDp * 0.5f,
                minReadableCardHeightDp = 240f,
                neighborHeightFraction = AquaGlassReference.SIDE_HEIGHT_FRACTION,
                peekTopOffsetDp = 0f,
                hasNeighbors = selection.items.size > 1,
                cardAspect = AquaGlassReference.HERO_RATIO,
            )
        }
        val layout = remember(viewportWidthDp, viewportHeightDp, verticalInsets, density.fontScale, inherited) {
            solveAquaGlassLayout(
                viewportWidthDp = viewportWidthDp,
                viewportHeightDp = viewportHeightDp,
                safeTopDp = verticalInsets.calculateTopPadding().value,
                safeBottomDp = verticalInsets.calculateBottomPadding().value,
                fontScale = density.fontScale,
                horizontalSafeInsetDp = 0f,
                inheritedHeroWidthDp = inherited.cardWidthDp,
                inheritedScrollRequired = inherited.scrollPolicy == GeminiHomeScrollPolicy.SCROLL,
            )
        }
        AquaGlassBackdrop(
            maps = maps,
            capability = capability,
            motionState = motionState,
            modifier = Modifier.fillMaxSize().testTag("aqua-home-backdrop"),
        )
        val scrollState = rememberScrollState()
        val content: @Composable () -> Unit = {
            AquaGlassAnchoredContent(
                layout = layout,
                maps = maps,
                capability = capability,
                selection = selection,
                statistics = statistics,
                recentCatches = recentCatches,
                resolveImageUrl = resolveImageUrl,
                accessToken = accessToken,
                isLoggedIn = isLoggedIn,
                avatarUrl = avatarUrl,
                onIdentify = onIdentify,
                onLoginClick = onLoginClick,
                onSpeciesClick = onSpeciesClick,
                onCatchesClick = onCatchesClick,
                onRecordDaysClick = onRecordDaysClick,
                onProfileClick = onProfileClick,
                onCatchClick = onCatchClick,
                motionState = motionState,
                initialSelectedCatchId = initialSelectedCatchId,
                capabilityTag = capability.mode.tag,
            )
        }
        if (layout.policy == AquaGlassScrollPolicy.SCROLL) {
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .verticalScroll(scrollState)
                    .testTag("aqua-home-scroll"),
            ) {
                Box(Modifier.fillMaxWidth().size(viewportWidthDp.dp, layout.contentHeightDp.dp)) { content() }
            }
        } else {
            Box(Modifier.fillMaxSize()) { content() }
        }
    }
}

@Composable
private fun AquaGlassAnchoredContent(
    layout: AquaGlassLayout,
    maps: AquaGlassFrozenMaps,
    capability: AquaGlassCapability,
    selection: HomeAchievementSelection,
    statistics: CatchStatistics,
    recentCatches: List<RemoteCatch>,
    resolveImageUrl: (String?) -> String?,
    accessToken: String,
    isLoggedIn: Boolean,
    avatarUrl: String?,
    onIdentify: () -> Unit,
    onLoginClick: () -> Unit,
    onSpeciesClick: () -> Unit,
    onCatchesClick: () -> Unit,
    onRecordDaysClick: () -> Unit,
    onProfileClick: () -> Unit,
    onCatchClick: (String) -> Unit,
    motionState: HomeMotionState,
    initialSelectedCatchId: String?,
    capabilityTag: String,
) {
    // ---- brand + avatar ------------------------------------------------------
    maps.brandWordmark?.let { wordmark -> Image(
        bitmap = wordmark.asImageBitmap(),
        contentDescription = "渔见",
        modifier = Modifier
            .offset(layout.brandWordmark.left.dp, layout.brandWordmark.top.dp)
            .size(layout.brandWordmark.width.dp, layout.brandWordmark.height.dp)
            .testTag("aqua-home-brand-wordmark"),
        contentScale = ContentScale.Fit,
    ) }
    maps.brandStroke?.let { stroke -> Image(
        bitmap = stroke.asImageBitmap(),
        contentDescription = null,
        modifier = Modifier
            .offset(layout.brandStroke.left.dp, layout.brandStroke.top.dp)
            .size(layout.brandStroke.width.dp, layout.brandStroke.height.dp)
            .testTag("aqua-home-brand-stroke"),
        contentScale = ContentScale.Fit,
    ) }
    Box(
        modifier = Modifier
            .offset(layout.avatar.left.dp, layout.avatar.top.dp)
            .size(layout.avatar.width.dp)
            .clip(CircleShape)
            .background(Color(0x33206E78))
            .clickable { if (isLoggedIn) onProfileClick() else onLoginClick() }
            .testTag("aqua-home-avatar"),
    ) {
        if (isLoggedIn && avatarUrl != null) {
            RemoteImage(
                url = resolveImageUrl(avatarUrl),
                modifier = Modifier.fillMaxSize(),
                contentDescription = "头像",
                contentScale = ContentScale.Crop,
                authToken = accessToken,
                cacheIdentity = "avatar",
            )
        }
    }

    // ---- statistics ---------------------------------------------------------
    val statValues = remember(statistics, recentCatches) { resolveHomeStatValues(statistics, recentCatches) }
    val statItems = listOf(
        Triple(statValues.speciesCount, AquaGlassReference.STAT_LABEL_SPECIES, onSpeciesClick),
        Triple(statValues.catchCount, AquaGlassReference.STAT_LABEL_CATCHES, onCatchesClick),
        Triple(statValues.recordDays, AquaGlassReference.STAT_LABEL_DAYS, onRecordDaysClick),
    )
    statItems.forEachIndexed { index, (value, label, action) ->
        val centerX = layout.statCentersXDp[index]
        val columnWidth = layout.viewportWidthDp * 0.28f
        BaselineText(
            text = value.toString(),
            style = AquaGlassType.statNumber,
            baselineDp = layout.statNumberBaselineYDp,
            modifier = Modifier
                .offset((centerX - columnWidth / 2f).dp, 0.dp)
                .width(columnWidth.dp)
                .testTag("aqua-home-stat-$index-value"),
            maxWidthDp = columnWidth,
            textAlign = TextAlign.Center,
        )
        BaselineText(
            text = label,
            style = AquaGlassType.statLabel,
            baselineDp = layout.statLabelBaselineYDp,
            modifier = Modifier
                .offset((centerX - columnWidth / 2f).dp, 0.dp)
                .width(columnWidth.dp)
                .testTag("aqua-home-stat-$index-label"),
            maxWidthDp = columnWidth,
            textAlign = TextAlign.Center,
        )
        Box(
            modifier = Modifier
                .offset((centerX - columnWidth / 2f).dp, 0.dp)
                .size(columnWidth.dp, (layout.statLabelBaselineYDp + 6f).dp)
                .clickable { action() }
                .testTag("aqua-home-stat-$index"),
        )
    }
    Box(
        modifier = Modifier
            .offset((layout.viewportWidthDp * 0.3545f).dp, layout.statDividerTopDp.dp)
            .size(1.dp, (layout.statDividerBottomDp - layout.statDividerTopDp).dp)
            .background(Color(0x4D0A565A)),
    )
    Box(
        modifier = Modifier
            .offset((layout.viewportWidthDp * 0.6465f).dp, layout.statDividerTopDp.dp)
            .size(1.dp, (layout.statDividerBottomDp - layout.statDividerTopDp).dp)
            .background(Color(0x4D0A565A)),
    )

    // ---- album title + "全部" -------------------------------------------------
    BaselineText(
        text = AquaGlassReference.ALBUM_TITLE,
        style = AquaGlassType.albumTitle,
        baselineDp = layout.albumTitleBaselineYDp,
        modifier = Modifier.offset(layout.albumLeftDp.dp, 0.dp).testTag("aqua-home-album-title"),
    )
    BaselineText(
        text = "${AquaGlassReference.ALBUM_ALL_LABEL} >",
        style = AquaGlassType.albumAll,
        baselineDp = layout.allEntryBaselineYDp,
        modifier = Modifier
            .offset((layout.albumRightDp - 52f).dp, 0.dp)
            .testTag("aqua-home-album-all"),
        maxWidthDp = 52f,
        textAlign = TextAlign.End,
    )
    Box(
        modifier = Modifier
            .offset((layout.albumRightDp - 64f).dp, (layout.albumRowTopDp - 8f).dp)
            .size(64.dp, (layout.albumRowBottomDp - layout.albumRowTopDp + 16f).dp)
            .clickable { onCatchesClick() }
            .testTag("aqua-home-album-all-touch"),
    )

    // ---- achievement album (pager of real cards) -----------------------------
    if (selection.items.isEmpty()) {
        AquaGlassAlbumPlaceholder(layout = layout)
    } else {
        AquaGlassAlbumPager(
            layout = layout,
            maps = maps,
            capability = capability,
            selection = selection,
            resolveImageUrl = resolveImageUrl,
            accessToken = accessToken,
            onCatchClick = onCatchClick,
            initialSelectedCatchId = initialSelectedCatchId,
        )
        AquaGlassPagerDots(layout = layout, pageCount = selection.items.size)
    }

    // ---- capture entry -------------------------------------------------------
    AquaGlassCaptureCta(
        layout = layout,
        maps = maps,
        motionState = motionState,
        onIdentify = onIdentify,
    )
    BaselineText(
        text = AquaGlassReference.CTA_LABEL,
        style = AquaGlassType.ctaLabel,
        baselineDp = layout.ctaLabelBaselineYDp,
        modifier = Modifier
            .offset((layout.viewportWidthDp / 2f - 48f).dp, 0.dp)
            .size(96.dp)
            .testTag("aqua-home-cta-label"),
        maxWidthDp = 96f,
        textAlign = TextAlign.Center,
    )
    // capability is recorded for the runtime log line and the delivery report
    LaunchedEffect(capabilityTag) {
        android.util.Log.i(
            "KF00AquaGlass",
            "home_optics=$capabilityTag coverage=${selection.coverage} cards=${selection.items.size} " +
                "history_blocked=${selection.historyBlocked} policy=${layout.policy} hero=${layout.heroWidthDp}x${layout.heroHeightDp}",
        )
    }
}

@Composable
private fun AquaGlassAlbumPager(
    layout: AquaGlassLayout,
    maps: AquaGlassFrozenMaps,
    capability: AquaGlassCapability,
    selection: HomeAchievementSelection,
    resolveImageUrl: (String?) -> String?,
    accessToken: String,
    onCatchClick: (String) -> Unit,
    initialSelectedCatchId: String?,
) {
    val items = selection.items
    val initialIndex = remember(items, initialSelectedCatchId) {
        val explicit = selection.indexOfRecord(initialSelectedCatchId)
        if (explicit >= 0) explicit else 0
    }
    val pagerState = rememberPagerState(initialPage = initialIndex.coerceIn(0, (items.size - 1).coerceAtLeast(0))) {
        items.size
    }
    val overlapPx = with(LocalDensity.current) { (layout.heroWidthDp - layout.pagerStepDp).dp.toPx() }
    val sideScaleX = AquaGlassReference.SIDE_SCALE_X
    val sideScaleY = AquaGlassReference.SIDE_SCALE_Y
    val rotation = AquaGlassReference.SIDE_ROTATION_DEG

    HorizontalPager(
        state = pagerState,
        modifier = Modifier
            .offset(0.dp, layout.heroTopDp.dp)
            .fillMaxWidth()
            .size(layout.viewportWidthDp.dp, layout.heroHeightDp.dp)
            .testTag("aqua-home-album-pager"),
        pageSize = PageSize.Fixed(layout.heroWidthDp.dp),
        contentPadding = PaddingValues(horizontal = layout.pagerContentPaddingDp.dp),
        pageSpacing = 0.dp,
        beyondViewportPageCount = 1,
    ) { index ->
        val item = items[index]
        val offsetFraction = ((pagerState.currentPage - index) + pagerState.currentPageOffsetFraction)
            .coerceIn(-1f, 1f)
        val distance = min(1f, abs(offsetFraction))
        Box(
            modifier = Modifier
                .graphicsLayer {
                    translationX = overlapPx * offsetFraction
                    scaleX = 1f - (1f - sideScaleX) * distance
                    scaleY = 1f - (1f - sideScaleY) * distance
                    rotationZ = -rotation * offsetFraction
                    alpha = if (items.size == 1) 1f else 1f - 0.15f * distance
                }
                .fillMaxSize(),
            contentAlignment = Alignment.Center,
        ) {
            AquaGlassHeroCard(
                item = item,
                layout = layout,
                maps = maps,
                opticsMode = capability.mode,
                resolveImageUrl = resolveImageUrl,
                accessToken = accessToken,
                onCatchClick = onCatchClick,
                compact = false,
            )
        }
    }
}

@Composable
private fun AquaGlassPagerDots(layout: AquaGlassLayout, pageCount: Int) {
    if (pageCount <= 1) return
    val dots = min(pageCount, 5)
    val totalWidth = (dots - 1) * layout.pagerDotGapDp
    Box(
        modifier = Modifier
            .offset(((layout.viewportWidthDp - totalWidth) / 2f).dp, (layout.pagerCenterYDp - layout.pagerDotSizeDp / 2f).dp)
            .size(totalWidth.dp + layout.pagerDotSizeDp.dp, layout.pagerDotSizeDp.dp)
            .testTag("aqua-home-pager-dots"),
    ) {
        repeat(dots) { index ->
            Box(
                modifier = Modifier
                    .offset((index * layout.pagerDotGapDp).dp, 0.dp)
                    .size(layout.pagerDotSizeDp.dp)
                    .clip(CircleShape)
                    .background(if (index == 0) Color(0xCC0A565A) else Color(0x4D0A565A)),
            )
        }
    }
}

@Composable
private fun AquaGlassAlbumPlaceholder(layout: AquaGlassLayout) {
    Box(
        modifier = Modifier
            .offset(layout.heroLeftDp.dp, layout.heroTopDp.dp)
            .size(layout.heroWidthDp.dp, layout.heroHeightDp.dp)
            .clip(androidx.compose.foundation.shape.RoundedCornerShape(layout.heroCornerRadiusDp.dp))
            .background(Color(0x33204C57))
            .testTag("aqua-home-album-placeholder"),
        contentAlignment = Alignment.Center,
    ) {
        androidx.compose.material3.Text(
            text = "正在载入渔获",
            style = AquaGlassType.heroTitle.copy(color = Color(0xCC0A565A)),
        )
    }
}

/**
 * Background + bubbles: one AGSL pass for the whole viewport, then the seven frozen bubbles sampled
 * from that same shader. Falls back to the clean plate and the RGBA bubble maps below API 33.
 */
@Composable
private fun AquaGlassBackdrop(
    maps: AquaGlassFrozenMaps,
    capability: AquaGlassCapability,
    motionState: HomeMotionState,
    modifier: Modifier = Modifier,
) {
    val density = LocalDensity.current
    val backgroundProgram = remember(capability.mode, maps.backgroundSource) {
        if (capability.mode == AquaGlassOpticsMode.SHADER_RUNTIME && maps.hasBackgroundProgram) {
            runCatching { AquaGlassBackgroundProgram(maps.backgroundSource!!) }.getOrNull()
        } else {
            null
        }
    }
    val bubblePrograms = remember(capability.mode, maps.bubbleSource) {
        if (capability.mode == AquaGlassOpticsMode.SHADER_RUNTIME && maps.hasBubbleProgram) {
            BubbleDepth.values().associateWith {
                runCatching { AquaGlassBubbleProgram(maps.bubbleSource!!) }.getOrNull()
            }
        } else {
            emptyMap()
        }
    }
    val cleanPlate = remember(maps) { maps.cleanPlate?.asImageBitmap() }
    Canvas(modifier = modifier) {
        val viewport = size
        val time = if (motionState.running && !motionState.reduceMotion) motionState.sceneTimeSeconds else 0f
        var backgroundBound = false
        val backgroundShader = backgroundProgram?.let { program ->
            if (program.configure(maps, viewport, density.density, time)) {
                backgroundBound = true
                program.draw(this, viewport)
            } else {
                null
            }
        }
        if (!backgroundBound) {
            if (cleanPlate != null) {
                drawImage(
                    image = cleanPlate,
                    srcOffset = androidx.compose.ui.unit.IntOffset.Zero,
                    srcSize = androidx.compose.ui.unit.IntSize(cleanPlate.width, cleanPlate.height),
                    dstOffset = androidx.compose.ui.unit.IntOffset.Zero,
                    dstSize = androidx.compose.ui.unit.IntSize(viewport.width.toInt(), viewport.height.toInt()),
                )
            } else {
                drawRect(
                    brush = Brush.verticalGradient(
                        listOf(Color(0xFF9EE6EA), Color(0xFF6FD3DD), Color(0xFF2FA4B6)),
                    ),
                )
            }
            drawRect(
                brush = Brush.verticalGradient(
                    0f to Color(0x11FFFFFF),
                    0.35f to Color(0x00000000),
                    1f to Color(0x2211454F),
                ),
            )
        }
        val sceneScale = aquaGlassSceneScale(viewport.width)
        AquaGlassBubbles.forEach { record ->
            val frame = bubbleFrameAt(record, time, density.density, sceneScale)
            if (!frame.visible) return@forEach
            val program = bubblePrograms[record.depth]
            if (program != null && backgroundShader != null) {
                val refractPx = with(density) { bubbleRefractDp(record.depth).dp.toPx() }
                val bound = program.bind(
                    maps = maps,
                    depth = record.depth,
                    background = backgroundShader,
                    centerPx = androidx.compose.ui.geometry.Offset(frame.centerXPx, frame.centerYPx),
                    radiusPx = frame.radiusPx,
                    refractPx = refractPx,
                    fade = frame.fade,
                )
                if (bound) {
                    program.draw(
                        this,
                        androidx.compose.ui.geometry.Rect(
                            left = frame.centerXPx - frame.radiusPx,
                            top = frame.centerYPx - frame.radiusPx,
                            right = frame.centerXPx + frame.radiusPx,
                            bottom = frame.centerYPx + frame.radiusPx,
                        ),
                    )
                }
            } else {
                val fallback = maps.bubbleFallback[record.depth]
                if (fallback != null) {
                    drawImage(
                        image = fallback.asImageBitmap(),
                        srcOffset = androidx.compose.ui.unit.IntOffset.Zero,
                        srcSize = androidx.compose.ui.unit.IntSize(fallback.width, fallback.height),
                        dstOffset = androidx.compose.ui.unit.IntOffset(
                            (frame.centerXPx - frame.radiusPx).toInt(),
                            (frame.centerYPx - frame.radiusPx).toInt(),
                        ),
                        dstSize = androidx.compose.ui.unit.IntSize(
                            (frame.radiusPx * 2f).toInt().coerceAtLeast(1),
                            (frame.radiusPx * 2f).toInt().coerceAtLeast(1),
                        ),
                        alpha = frame.fade,
                    )
                }
            }
        }
    }
}

internal fun Bitmap.toImageBitmapOrNull(): androidx.compose.ui.graphics.ImageBitmap? =
    runCatching { this.asImageBitmap() }.getOrNull()