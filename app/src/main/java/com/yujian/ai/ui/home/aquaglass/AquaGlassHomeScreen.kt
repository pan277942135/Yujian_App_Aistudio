package com.yujian.ai.ui.home.aquaglass

import androidx.compose.ui.unit.sp
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.changedToUpIgnoreConsumed
import com.yujian.ai.ui.home.r3ShutterLens
import com.yujian.ai.ui.home.r3WaterOwner
import com.yujian.ai.ui.home.captureHomeExit
import com.yujian.ai.ui.home.CaptureNavigationTransition
import com.yujian.ai.R
import android.graphics.Bitmap
import android.os.Build
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.asPaddingValues
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.ui.platform.LocalContext
import com.yujian.ai.visualdiagnostics.VisualDiagnostics
import com.yujian.ai.visualdiagnostics.VisualDiagnosticsFab
import com.yujian.ai.visualdiagnostics.findActivity
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.requiredSize
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.PageSize
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.ui.zIndex
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.key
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
import androidx.compose.ui.layout.layout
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
import com.yujian.ai.ui.home.NormalHomeAvatarButton
import com.yujian.ai.ui.home.resolveResolvedHomeGeometry
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.tween
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.pager.PagerDefaults
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.input.pointer.pointerInput
import kotlinx.coroutines.launch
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
    transitionController: CatchDetailTransitionController? = null,
    onCatchOpen: ((CatchTransitionSource) -> Unit)? = null,
    ownerScope: String,
    onFirstPhotoDrawn: ((String) -> Unit)? = null,
    firstSavePromptVisible: Boolean = false,
    onFirstSaveRegister: (() -> Unit)? = null,
    onFirstSaveDismiss: (() -> Unit)? = null,
    onFirstSaveDisplayed: (() -> Unit)? = null,
    reserveFirstSavePrompt: Boolean = firstSavePromptVisible,
    syncSummary: com.yujian.ai.ui.p1.CatchSyncSummary? = null,
    onRetryUnconfirmed: (() -> Unit)? = null,
) {
    val saving = LocalSaveFlight.current
    androidx.compose.runtime.LaunchedEffect(saving, ownerScope) {
        saving?.observe("home", "owner=${saving.key.owner == ownerScope} scoped=${':' in ownerScope}")
    }
    // R2-09: explicit Loading / Failed / Ready states. A decode failure shows one retry entry
    // instead of leaving the home on the loading tint forever.
    var mapsRetryNonce by remember { mutableStateOf(0) }
    val mapsLoadState = rememberAquaGlassFrozenMapsLoadState(retryNonce = mapsRetryNonce)
    val maps = when (val state = mapsLoadState.value) {
        is AquaGlassMapsLoadState.Ready -> state.maps
        else -> null
    }
    val home = rememberHomeR3Optics(maps?.fieldRgb, motionState.reduceMotion)
    if (maps == null) {
        val failed = mapsLoadState.value as? AquaGlassMapsLoadState.Failed
        // R2-09A: maps decode off the main thread; first frame shows the frozen base tint.
        Box(
            modifier.fillMaxSize().background(Color(0xFFBFE9EA)).testTag("aqua-home-loading"),
            contentAlignment = androidx.compose.ui.Alignment.Center,
        ) {
            home.clean?.let {
                Image(it.asImageBitmap(), contentDescription = null, modifier = Modifier.fillMaxSize(), contentScale = ContentScale.Crop)
            }
            if (failed != null) {
                androidx.compose.foundation.layout.Column(
                    horizontalAlignment = androidx.compose.ui.Alignment.CenterHorizontally,
                ) {
                    androidx.compose.material3.Text(
                        text = "首页资源加载失败",
                        color = Color(0xFF0B4E5C),
                        modifier = Modifier.testTag("aqua-home-load-failed"),
                    )
                    androidx.compose.material3.TextButton(
                        onClick = { mapsRetryNonce += 1 },
                        modifier = Modifier.testTag("aqua-home-load-retry"),
                    ) { androidx.compose.material3.Text("重试") }
                }
            }
        }
        return
    }
    // R2-09F: first composed frame stopwatch (home enter -> this composition, real wall clock).
    remember { java.lang.System.nanoTime() }.let { startedNs ->
        androidx.compose.runtime.SideEffect {
            AquaGlassMetrics.recordFirstFrame(
                ((java.lang.System.nanoTime() - startedNs) / 1_000_000L).coerceAtLeast(0L),
            )
        }
    }
    // R2-09F: real frame pacing samples taken from the motion clock the bubbles/waves already
    // consume. Each emitted sceneTimeNanos is one drawn frame; the interval between two
    // consecutive values is the measured frame time (no synthetic counter, no expected value).
    androidx.compose.runtime.snapshotFlow {
        motionState.sceneTimeNanos
    }.let { clockFlow ->
        LaunchedEffect(clockFlow, motionState) {
            clockFlow.collect { AquaGlassMetrics.recordFrameClockSample(it) }
        }
    }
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
    // R3 FINAL FIX2 P0-01: cards are the real record stream, not achievement winners. Pager,
    // dots, selected index and detail navigation all read this one selection.
    val focusId = remember(recentCatches,initialSelectedCatchId,transitionController?.lastOpenedRecordId) {
        initialSelectedCatchId ?: transitionController?.lastOpenedRecordId
    }
    val cardSequence = remember(recentCatches, coverage, statistics,focusId) {
        buildHomeCardSelection(
            catches = recentCatches,
            coverage = coverage,
            statistics = statistics,
            focusRecordId = focusId,
        )
    }
    val selection = cardSequence.selection
    LaunchedEffect(cardSequence, isLoggedIn) {
        if (com.yujian.ai.BuildConfig.DEBUG) {
            android.util.Log.i("KF00HomeCards", cardSequence.audit.toLogLine())
            android.util.Log.i("KF00HomeCards", homeCardFieldAudit(selection.items.map { it.catch }, isLoggedIn))
        }
    }

    // VisualDiagnostics: register the read-only background probe and arm T1/T2 sampling.
    // DisposableEffect only wires diagnostics; it never changes home layout or data flow.
    androidx.compose.runtime.DisposableEffect(Unit) {
        val probe = AquaBackgroundDiagnosticProbe()
        com.yujian.ai.visualdiagnostics.VisualDiagnostics.registerBackgroundProbe(probe)
        onDispose {
            com.yujian.ai.visualdiagnostics.VisualDiagnostics.unregisterBackgroundProbe(probe)
        }
    }
    LaunchedEffect(Unit) {
        com.yujian.ai.visualdiagnostics.VisualDiagnostics.onHomeFirstDisplay()
    }

    BoxWithConstraints(modifier = modifier.fillMaxSize().background(Color(0xFF0B4E5C))) {
        val verticalInsets = insets
        val viewportWidthDp = maxWidth.value
        val viewportHeightDp = maxHeight.value
        val textMeasurer = androidx.compose.ui.text.rememberTextMeasurer(cacheSize = 32)
        val textMetrics = remember(viewportWidthDp, density.fontScale, density.density, textMeasurer) {
            measureAquaGlassTextMetrics(
                measurer = textMeasurer,
                density = density,
                viewportWidthDp = viewportWidthDp,
            )
        }
        val layout = remember(viewportWidthDp, viewportHeightDp, verticalInsets, density.fontScale, textMetrics, reserveFirstSavePrompt) {
            solveAquaGlassLayout(
                viewportWidthDp = viewportWidthDp,
                viewportHeightDp = viewportHeightDp,
                safeTopDp = verticalInsets.calculateTopPadding().value,
                safeBottomDp = verticalInsets.calculateBottomPadding().value,
                fontScale = density.fontScale,
                horizontalSafeInsetDp = maxOf(
                    verticalInsets.calculateLeftPadding(layoutDirection).value,
                    verticalInsets.calculateRightPadding(layoutDirection).value,
                ),
                // V3.2 uses the 620x920 card directly; do not clamp via the legacy 555x744 solver.
                inheritedHeroWidthDp = null,
                inheritedScrollRequired = false,
                textMetrics = textMetrics,
            ).homeComposition(density.fontScale).let { baseline ->
                if (reserveFirstSavePrompt) baseline.withFirstSaveSpace(density.fontScale) else baseline
            }
        }
        LaunchedEffect(layout.geometryEvidence?.geometryVersion) {
            layout.geometryEvidence?.let { evidence ->
                AquaGlassMetrics.recordGeometry(evidence)
                AquaGlassEvidenceLog.recordGeometry(evidence)
            }
        }
        AquaGlassBackdrop(
            maps = maps,
            capability = capability,
            transition = transitionController,
            motionState = motionState,
            home = home,
            showBubbles = home.bubbles,
            modifier = Modifier.fillMaxSize()
                .testTag("aqua-home-backdrop")
                .r3ShutterLens(r3WaterOwner()),
        )
        val scrollState = rememberScrollState()
        val content: @Composable () -> Unit = {
            androidx.compose.runtime.CompositionLocalProvider(LocalHomeR3 provides home) {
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
                    transitionController = transitionController,
                    onCatchOpen = onCatchOpen,
                    ownerScope = ownerScope,
                    onFirstPhotoDrawn = onFirstPhotoDrawn,
                    firstSavePromptVisible = firstSavePromptVisible,
                    onFirstSaveRegister = onFirstSaveRegister,
                    onFirstSaveDismiss = onFirstSaveDismiss,
                onFirstSaveDisplayed = onFirstSaveDisplayed,
                reserveFirstSavePrompt = reserveFirstSavePrompt,
                    syncSummary = syncSummary,
                    onRetryUnconfirmed = onRetryUnconfirmed,
                )
            }
        }
        if (layout.policy == AquaGlassScrollPolicy.SCROLL) {
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .captureHomeExit().verticalScroll(scrollState)
                    .testTag("aqua-home-scroll"),
            ) {
                Box(Modifier.fillMaxWidth().size(viewportWidthDp.dp, layout.contentHeightDp.dp)) { content() }
            }
        } else {
            Box(Modifier.fillMaxSize().captureHomeExit()) { content() }
        }

        // VisualDiagnostics: debug/internal-only bottom-end export entry. Overlay only; the
        // 96dp bottom clearance keeps it clear of the central capture orb.
        val diagActivity = if (com.yujian.ai.BuildConfig.DEBUG) LocalContext.current.findActivity() else null
        if (diagActivity?.intent?.getBooleanExtra("yujian_visual_diagnostics", false) == true) {
            VisualDiagnosticsFab(
                activity = diagActivity,
                modifier = Modifier
                    .align(androidx.compose.ui.Alignment.BottomEnd)
                    .padding(end = 12.dp, bottom = 96.dp),
            )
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
    transitionController: CatchDetailTransitionController? = null,
    onCatchOpen: ((CatchTransitionSource) -> Unit)? = null,
    ownerScope: String,
    onFirstPhotoDrawn: ((String) -> Unit)? = null,
    firstSavePromptVisible: Boolean = false,
    onFirstSaveRegister: (() -> Unit)? = null,
    onFirstSaveDismiss: (() -> Unit)? = null,
    onFirstSaveDisplayed: (() -> Unit)? = null,
    reserveFirstSavePrompt: Boolean = firstSavePromptVisible,
    syncSummary: com.yujian.ai.ui.p1.CatchSyncSummary? = null,
    onRetryUnconfirmed: (() -> Unit)? = null,
) {
    val chromeExit = if (transitionController != null &&
        (transitionController.phase == CatchDetailTransitionPhase.SHARED ||
            transitionController.phase == CatchDetailTransitionPhase.DETAIL_A ||
            transitionController.phase == CatchDetailTransitionPhase.RETURN) &&
        transitionController.session?.fallbackFade == false
    ) {
        CatchDetailTransitionTimings.chromeExit(transitionController.progress, transitionController.returningFromDetail)
    } else 0f
    val chromeAlpha = (1f - chromeExit).coerceIn(0f, 1f)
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
    val avatarTouchDp = maxOf(layout.avatar.width, 48f)
    NormalHomeAvatarButton(
        isLoggedIn = isLoggedIn,
        avatarUrl = avatarUrl,
        resolveImageUrl = resolveImageUrl,
        accessToken = accessToken,
        avatarSize = layout.avatar.width.dp,
        touchTargetSize = avatarTouchDp.dp,
        onLoginClick = onLoginClick,
        onProfileClick = onProfileClick,
        // NormalHomeAvatarButton aligns its visual to CenterEnd; anchor by right edge and center Y
        // so enlarged 48dp touch targets never shift the visible avatar past layout.avatar.right.
        modifier = Modifier.offset(
            (layout.avatar.right - avatarTouchDp).dp,
            (layout.avatar.centerY - avatarTouchDp / 2f).dp,
        ),
        testTagPrefix = "aqua-home-avatar",
        glassRim = true,
    )

    // ---- statistics ---------------------------------------------------------
    val statValues = remember(statistics, recentCatches) { resolveHomeStatValues(statistics, recentCatches) }
    val anchoring = LocalSaveFlight.current
    LaunchedEffect(anchoring, ownerScope) {
        anchoring?.observe("anchor", "owner=${anchoring.key.owner == ownerScope} scoped=${':' in ownerScope}")
    }
    val feedback = LocalLanding.current?.takeIf { it.key.home && it.key.owner == ownerScope && !it.cancelled }
    val hold = LocalSaveFlight.current?.takeIf { it.key.home && it.key.owner == ownerScope }
    val delta = (hold?.changes ?: feedback?.stats)?.takeIf {
        it.updated == StatTriple(statValues.speciesCount,statValues.catchCount,statValues.recordDays)
    }
    val d = if (hold != null) -1L else feedback?.elapsed ?: 720L
    val statItems = listOf(
        Triple(statValues.speciesCount, AquaGlassReference.STAT_LABEL_SPECIES, onSpeciesClick),
        Triple(statValues.catchCount, AquaGlassReference.STAT_LABEL_CATCHES, onCatchesClick),
        Triple(statValues.recordDays, AquaGlassReference.STAT_LABEL_DAYS, onRecordDaysClick),
    )
    // One column width shared by number, label and touch; 0.26 W keeps 0.29 W centre spacing.
    val statColumnWidth = layout.viewportWidthDp * 0.26f
    statItems.forEachIndexed { index, (value, label, action) ->
        val centerX = layout.statCentersXDp[index]
        val columnLeft = centerX - statColumnWidth / 2f
        BaselineText(
            text = (delta?.value(index,d) ?: value).toString(),
            numberScale = delta?.scale(index,d) ?: 1f,
            style = AquaGlassType.statNumber.copy(fontFeatureSettings="tnum",fontSize = (24f * layout.heroWidthDp / 270f).sp),
            baselineDp = layout.statNumberBaselineYDp,
            modifier = Modifier.offset(columnLeft.dp, 0.dp),
            widthDp = statColumnWidth,
            textAlign = TextAlign.Center,
            testTag = "aqua-home-stat-$index-value",
        )
        BaselineText(
            text = label,
            style = AquaGlassType.statLabel.copy(fontSize = (12f * layout.heroWidthDp / 270f).sp),
            baselineDp = layout.statLabelBaselineYDp,
            modifier = Modifier.offset(columnLeft.dp, 0.dp),
            widthDp = statColumnWidth,
            textAlign = TextAlign.Center,
            testTag = "aqua-home-stat-$index-label",
        )
        // Touch target covers the full number + label column with a guaranteed >= 48dp height.
        val statNumAscent = layout.textMetrics?.statNumberAscentDp
            ?: (AquaGlassReference.STAT_NUMBER_SP * 0.912f)
        val statLblDescent = layout.textMetrics?.statLabelDescentDp ?: 4f
        val blockTop = layout.statNumberBaselineYDp - statNumAscent - 6f
        val blockBottom = layout.statLabelBaselineYDp + statLblDescent + 6f
        val blockHeight = maxOf(blockBottom - blockTop, 48f)
        val centeredTop = (blockTop + blockBottom) / 2f - blockHeight / 2f
        Box(
            modifier = Modifier
                .offset(columnLeft.dp, centeredTop.dp)
                .size(statColumnWidth.dp, blockHeight.dp)
                .clickable { action() }
                .testTag("aqua-home-stat-$index"),
        )
    }
    val divLeftX = (layout.statCentersXDp[0] + layout.statCentersXDp[1]) / 2f
    val divRightX = (layout.statCentersXDp[1] + layout.statCentersXDp[2]) / 2f
    val divHeight = (layout.statDividerBottomDp - layout.statDividerTopDp).coerceAtLeast(16f)
    val divWidth = maxOf(1f, layout.referencePxToDp(2f))
    Box(
        modifier = Modifier
            .offset((divLeftX - divWidth / 2f).dp, layout.statDividerTopDp.dp)
            .size(divWidth.dp, divHeight.dp)
            .background(AquaGlassReference.STAT_DIVIDER_COLOR),
    )
    Box(
        modifier = Modifier
            .offset((divRightX - divWidth / 2f).dp, layout.statDividerTopDp.dp)
            .size(divWidth.dp, divHeight.dp)
            .background(AquaGlassReference.STAT_DIVIDER_COLOR),
    )

    // ---- album title + "全部 >" -----------------------------------------------
    val albumTitleAscentDp = layout.textMetrics?.albumTitleAscentDp
        ?: (AquaGlassReference.ALBUM_TITLE_SP * 0.85f)
    val albumTitleCenterYDp = layout.albumTitleBaselineYDp - albumTitleAscentDp * 0.42f
    val allSlotDensity = LocalDensity.current
    BaselineText(
        text = "我的鱼获",
        style = AquaGlassType.albumTitle.copy(fontSize = (18f * layout.heroWidthDp / 270f).sp),
        baselineDp = layout.albumTitleBaselineYDp,
        modifier = Modifier.offset(layout.albumLeftDp.dp, 0.dp),
        widthDp = (layout.albumRightDp - layout.albumLeftDp - 72f).coerceAtLeast(80f),
        testTag = "aqua-home-album-title",
    )
    // Keep "全部" and the chevron inside one vertically centered, right-aligned Row so they share
    // the exact same optical centerline across all screen widths, densities, and font scales.
    // all_chevron_v12 has a 64x64 viewport whose inked stroke spans x=21.5..42.5 (5.25dp wide at
    // 16dp render size), so hosting requiredSize(16.dp) inside a 6.dp box eliminates excess blank
    // padding and aligns the inked tip flush with layout.albumRightDp.
    val allTouchRightPx = with(allSlotDensity) { layout.albumRightDp.dp.roundToPx() }
    val allTouchCenterYPx = with(allSlotDensity) { albumTitleCenterYDp.dp.roundToPx() }
    val minTouchPx = with(allSlotDensity) { 48.dp.roundToPx() }
    val minTouchWidthPx = with(allSlotDensity) { 64.dp.roundToPx() }
    Box(
        modifier = Modifier
            .layout { measurable, constraints ->
                val placeable = measurable.measure(
                    constraints.copy(
                        minWidth = minTouchWidthPx,
                        minHeight = minTouchPx,
                        maxWidth = constraints.maxWidth,
                        maxHeight = constraints.maxHeight,
                    ),
                )
                layout(placeable.width, placeable.height) {
                    placeable.place(
                        x = allTouchRightPx - placeable.width,
                        y = allTouchCenterYPx - placeable.height / 2,
                    )
                }
            }
            .clickable { onCatchesClick() }
            .testTag("aqua-home-album-all-touch"),
        contentAlignment = Alignment.CenterEnd,
    ) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.End,
        ) {
            androidx.compose.material3.Text(
                text = AquaGlassReference.ALBUM_ALL_LABEL,
                style = AquaGlassType.albumAll,
                maxLines = 1,
                textAlign = TextAlign.End,
                modifier = Modifier.testTag("aqua-home-album-all"),
            )
            Spacer(Modifier.width(3.dp))
            Box(
                modifier = Modifier.size(width = 6.dp, height = 16.dp),
                contentAlignment = Alignment.Center,
            ) {
                Image(
                    painter = androidx.compose.ui.res.painterResource(id = R.drawable.all_chevron_v12),
                    contentDescription = null,
                    modifier = Modifier
                        .requiredSize(16.dp)
                        .testTag("aqua-home-album-chevron"),
                    contentScale = ContentScale.Fit,
                    // R3 FINAL FIX2 P1-04: the shared vector ships near-white for the old home; on
                    // Aqua Glass it is tinted to the same deep teal as the "全部" label.
                    colorFilter = androidx.compose.ui.graphics.ColorFilter.tint(
                        AquaGlassReference.ALBUM_ALL_COLOR,
                    ),
                )
            }
        }
    }

    // ---- record carousel ------------------------------------------------------
    // One card, no neighbors, no dots: a single record must look like a single record.
    if (selection.items.isEmpty()) {
        AquaGlassAlbumPlaceholder(layout = layout)
    } else {
        AquaGlassAlbumPager(
            layout = layout,
            selection = selection,
            resolveImageUrl = resolveImageUrl,
            accessToken = accessToken,
            onCatchClick = onCatchClick,
            initialSelectedCatchId = initialSelectedCatchId ?: transitionController?.lastOpenedRecordId,
            transitionController = transitionController,
            onCatchOpen = onCatchOpen,
            chromeAlpha = chromeAlpha,
            ownerScope = ownerScope,
            onFirstPhotoDrawn = onFirstPhotoDrawn,
        )
    }

    // ---- P1 First-Save R2 inline prompt / sync retry slot --------------------
    if (onFirstSaveRegister != null || syncSummary != null) {
        val bannerTopDp = layout.heroTopDp + layout.heroHeightDp + 12f
        Column(
            modifier = Modifier
                .offset(16.dp, bannerTopDp.dp)
                .width((layout.viewportWidthDp - 32f).coerceAtLeast(200f).dp)
                .zIndex(8f),
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            if (onFirstSaveRegister != null && onFirstSaveDismiss != null) {
                com.yujian.ai.ui.home.FirstSavePromptBanner(
                    visible = firstSavePromptVisible,
                    onDisplayed = onFirstSaveDisplayed,
                    reduceMotion = motionState.reduceMotion,
                    onRegisterClick = onFirstSaveRegister,
                    onDismiss = onFirstSaveDismiss,
                )
            }
            if (syncSummary != null) {
                com.yujian.ai.ui.home.CatchSyncStatusBar(
                    summary = syncSummary,
                    onRetryUnconfirmed = onRetryUnconfirmed,
                )
            }
        }
    }

    // ---- capture entry -------------------------------------------------------
    AquaGlassCaptureCta(
        layout = layout,
        maps = maps,
        motionState = motionState,
        onIdentify = onIdentify,
        modifier = Modifier.offset(
            (layout.ctaArt.centerX - maxOf(layout.ctaArt.width, layout.ctaArt.height) / 2f).dp,
            (layout.ctaArt.centerY - maxOf(layout.ctaArt.width, layout.ctaArt.height) / 2f).dp,
        ),
    )
    BaselineText(
        text = AquaGlassReference.CTA_LABEL,
        style = AquaGlassType.ctaLabel,
        baselineDp = layout.ctaLabelBaselineYDp,
        modifier = Modifier.offset((layout.viewportWidthDp / 2f - 60f).dp, 0.dp),
        widthDp = 120f,
        textAlign = TextAlign.Center,
        testTag = "aqua-home-cta-label",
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
    selection: HomeAchievementSelection,
    resolveImageUrl: (String?) -> String?,
    accessToken: String,
    onCatchClick: (String) -> Unit,
    initialSelectedCatchId: String?,
    transitionController: CatchDetailTransitionController? = null,
    onCatchOpen: ((CatchTransitionSource) -> Unit)? = null,
    chromeAlpha: Float = 1f,
    ownerScope: String,
    onFirstPhotoDrawn: ((String) -> Unit)? = null,
) {
    val items = selection.items
    val ids = items.map { it.recordId }
    val incoming = LocalSaveFlight.current
    LaunchedEffect(incoming, ids, ownerScope) {
        incoming?.observe("pager", "owner=${incoming.key.owner == ownerScope} scoped=${':' in ownerScope} " +
            "index=${ids.indexOf(incoming.key.record)} size=${ids.size}")
    }
    val looping = items.size >= 3
    val centerCycle = if (looping) items.size * 100 else 0
    val physicalPageCount = if (looping) items.size * 201 else items.size
    val initialIndex = remember(ids, initialSelectedCatchId) {
        val explicit = selection.indexOfRecord(initialSelectedCatchId)
        centerCycle + (if (explicit >= 0) explicit else 0).coerceIn(0, (items.size - 1).coerceAtLeast(0))
    }
    val pagerState = key(ids) { rememberPagerState(initialPage = initialIndex) { physicalPageCount } }
    val scope = rememberCoroutineScope()
    val context = LocalContext.current
    val stepDp = layout.pagerStepDp
    val pageSpacingDp = stepDp - layout.heroWidthDp
    val sideScale = .902f
    val rotation = 5f
    val single = items.size == 1
    val allowDip = layout.policy != AquaGlassScrollPolicy.SCROLL
    val reduceMotion = LocalHomeR3.current?.still ?: com.yujian.ai.ui.designsystem.motion.rememberYuJianReduceMotion()

    // Bounded photoSlots cache: pruned to {current - 1, current, current + 1} + active transition lease.
    val photoVersions = items.map { it.catch.imageUrl }
    val photoSlots = remember(ownerScope, ids, photoVersions) {
        mutableMapOf<Int, Quad<Rect, Float, AquaGlassRenderPlan?, Bitmap?>>()
    }
    androidx.compose.runtime.DisposableEffect(ownerScope, ids, photoVersions) {
        onDispose { photoSlots.clear() }
    }
    LaunchedEffect(pagerState.currentPage, transitionController?.phase) {
        val activePage = transitionController?.session?.physicalPage
        val keep = buildSet {
            add(pagerState.currentPage - 1)
            add(pagerState.currentPage)
            add(pagerState.currentPage + 1)
            if (activePage != null) add(activePage)
        }
        val iter = photoSlots.keys.iterator()
        while (iter.hasNext()) {
            if (iter.next() !in keep) iter.remove()
        }
    }

    // Bounded ±1 real CatchVisualGeometryStore verification cache (never hardcoded true or false!).
    val verifications = remember(ids, ownerScope, reduceMotion) {
        androidx.compose.runtime.mutableStateMapOf<String, FishFilmVerification>()
    }
    LaunchedEffect(pagerState.currentPage, ids, ownerScope, reduceMotion) {
        val indices = listOf(pagerState.currentPage - 1, pagerState.currentPage, pagerState.currentPage + 1)
            .filter { it in 0 until physicalPageCount }
        val toCheck = indices.mapNotNull { items.getOrNull(it % items.size) }.distinctBy { it.recordId }
        val loaded = kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.IO) {
            toCheck.associate { entry ->
                val resolvedPath = resolveImageUrl(entry.catch.imageUrl)
                    ?.removePrefix("file://")
                    ?.let { java.io.File(it) }
                    ?.takeIf { it.exists() }
                entry.recordId to CatchVisualGeometryStore.verifyAndLoad(
                    context = context,
                    ownerScope = ownerScope,
                    recordId = entry.recordId,
                    clientRecordId = entry.catch.clientRecordId,
                    localPhotoFile = resolvedPath,
                    reduceMotion = reduceMotion,
                )
            }
        }
        verifications.putAll(loaded)
        // Prune far verification entries.
        val keepIds = toCheck.map { it.recordId }.toSet()
        verifications.keys.toList().forEach { k -> if (k !in keepIds) verifications.remove(k) }
    }

    val pressAnim = remember { Animatable(0f) }
    var navigatingGuard by remember { mutableStateOf(false) }
    var lastSettledId by remember(ids) {
        mutableStateOf(items.getOrNull(initialIndex % items.size)?.recordId)
    }
    var lastSettledPage by remember(ids) { mutableIntStateOf(initialIndex) }
    val tailProgressMs = remember { Animatable(FishFilmMotion.TAIL_DURATION_MS.toFloat()) }
    var tailDirection by remember { mutableIntStateOf(1) }
    var tailRecordId by remember { mutableStateOf<String?>(null) }

    // Cancel press & tail immediately whenever user starts dragging.
    val feedback = LocalLanding.current
    LaunchedEffect(pagerState.isScrollInProgress,feedback) {
        if (pagerState.isScrollInProgress) feedback?.cancelled = true
        if (pagerState.isScrollInProgress) {
            pressAnim.snapTo(0f)
            if (tailProgressMs.value < FishFilmMotion.TAIL_DURATION_MS) {
                tailProgressMs.snapTo(FishFilmMotion.TAIL_DURATION_MS.toFloat())
                tailRecordId = null
            }
        }
    }

    // One-shot 495ms tail strictly on genuine settled switch to a NEW verified record ID.
    LaunchedEffect(pagerState.settledPage, ids, reduceMotion) {
        val settledItem = items.getOrNull(pagerState.settledPage % items.size) ?: return@LaunchedEffect
        val isReturn = transitionController?.returningFromDetail == true
        val isSameRefresh = settledItem.recordId == lastSettledId
        val deltaDir = if (pagerState.settledPage >= lastSettledPage) 1 else -1
        val v = verifications[settledItem.recordId]
        val eligibleForTail = !reduceMotion &&
            !isReturn &&
            !isSameRefresh &&
            v != null &&
            v.decision != FishFilmDecision.OFF

        if (eligibleForTail) {
            tailRecordId = settledItem.recordId
            tailDirection = deltaDir
            tailProgressMs.snapTo(0f)
            tailProgressMs.animateTo(
                targetValue = FishFilmMotion.TAIL_DURATION_MS.toFloat(),
                animationSpec = tween(
                    durationMillis = FishFilmMotion.TAIL_DURATION_MS.toInt(),
                    easing = androidx.compose.animation.core.LinearEasing,
                ),
            )
            tailRecordId = null
        } else if (!isSameRefresh && !isReturn && com.yujian.ai.BuildConfig.DEBUG) {
            android.util.Log.i(
                "KF00AquaGlass",
                "fish_film record=${homeAuditHash(settledItem.recordId)} decision=${v?.decision ?: FishFilmDecision.OFF} " +
                    "reason=${v?.reason ?: FishFilmRejectReason.NO_RECORD}",
            )
        }
        lastSettledId = settledItem.recordId
        lastSettledPage = pagerState.settledPage
        if (isReturn) {
            transitionController?.consumeHomeReturnFlag()
        }
        navigatingGuard = false
    }

    LaunchedEffect(transitionController?.phase) {
        if (transitionController?.phase == CatchDetailTransitionPhase.HOME) {
            navigatingGuard = false
        }
    }

    var fingerDown by remember(ids) { mutableStateOf(false) }
    val returning = transitionController?.session?.takeIf { transitionController.phase == CatchDetailTransitionPhase.RETURN }
    LaunchedEffect(initialSelectedCatchId, ids) {
        if (initialSelectedCatchId != null && selection.indexOfRecord(initialSelectedCatchId) >= 0) {
            val physical = returning?.physicalPage?.takeIf { it in 0 until physicalPageCount &&
                items[it%items.size].recordId == initialSelectedCatchId }
            pagerState.scrollToPage(physical ?: initialIndex)
        }
    }
    LaunchedEffect(CaptureNavigationTransition.active.value, transitionController?.phase) {
        if (CaptureNavigationTransition.active.value || transitionController?.session != null) tailRecordId = null
    }
    fun settle(page: Int) {
        val target = page.coerceIn(0, physicalPageCount - 1)
        val remaining = abs(target - pagerState.currentPage - pagerState.currentPageOffsetFraction)
        val duration = FishFilmMotion.settleDurationMs(remaining)
        scope.launch {
            pagerState.animateScrollToPage(target, animationSpec = tween(duration, easing = { x ->
                if (duration == FishFilmMotion.SETTLE_LONG_MS) FishFilmMotion.smoothstep(0f, 1f, x)
                else FishFilmMotion.easeOutCubic(x)
            }))
        }
    }

    // Continuous drag lighting state computed once per frame anchored at drag start (no half-page sign flip!).
    val dragAnchor = remember(ids) {
        object {
            var startPage: Int = initialIndex
            var active: Boolean = false
        }
    }
    val isPagerDragging = fingerDown || pagerState.isScrollInProgress
    if (isPagerDragging && !dragAnchor.active) {
        dragAnchor.startPage = pagerState.currentPage
        dragAnchor.active = true
    } else if (!isPagerDragging && dragAnchor.active) {
        dragAnchor.startPage = pagerState.currentPage
        dragAnchor.active = false
    }
    val signedDragPages = if (single || !isPagerDragging) {
        0f
    } else {
        ((pagerState.currentPage - dragAnchor.startPage) + pagerState.currentPageOffsetFraction)
            .coerceIn(-1f, 1f)
    }
    val dragLight = if (!reduceMotion && abs(signedDragPages) > 0.002f) {
        FishFilmMotion.drag(signedDragPages)
    } else null
    val activeDragPhysicalPage = dragLight?.let { dragAnchor.startPage + it.relativePage }

    Box(
        modifier = Modifier
            .offset(0.dp, layout.heroTopDp.dp)
            .fillMaxWidth()
            .size(layout.viewportWidthDp.dp, layout.heroHeightDp.dp)
            .graphicsLayer { clip = false },
    ) {
        HorizontalPager(
            state = pagerState,
            userScrollEnabled = false,
            modifier = Modifier
                .fillMaxSize()
                .graphicsLayer { clip = false }
                .testTag("aqua-home-album-pager")
                .pointerInput(ids, stepDp, pagerState) {
                    if (single) return@pointerInput
                    val step = stepDp.dp.toPx()
                    awaitEachGesture {
                        val down = awaitFirstDown(requireUnconsumed = false, pass = PointerEventPass.Initial)
                        val origin = pagerState.currentPage
                        var previous = down
                        var moved = false
                        var velocity = 0f
                        var target = origin
                        try {
                            while (true) {
                                val change = awaitPointerEvent(PointerEventPass.Initial).changes.firstOrNull { it.id == down.id } ?: break
                                if (change.isConsumed) break
                                val age = change.uptimeMillis - previous.uptimeMillis
                                val dx = down.position.x - change.position.x
                                // The first event beyond drag slop can be UP when MOVE
                                // samples are coalesced. Consume it before card tap handling.
                                if (!moved && abs(dx) > step * 7f / 288f) {
                                    moved = true
                                    fingerDown = true
                                    tailRecordId = null
                                    dragAnchor.startPage = origin
                                    dragAnchor.active = true
                                }
                                if (change.changedToUpIgnoreConsumed()) {
                                    if (moved) {
                                        change.consume()
                                        target += AquaGlassCarouselMotion.targetPageDelta(dx / step, if (age < 90) velocity else 0f)
                                    }
                                    break
                                }
                                if (moved) {
                                    change.consume()
                                    val current = pagerState.currentPage - origin + pagerState.currentPageOffsetFraction
                                    pagerState.dispatchRawDelta(dx.coerceIn(-step, step) - current * step)
                                    velocity = (previous.position.x - change.position.x) * 1000f / (step * age.coerceAtLeast(1L))
                                    previous = change
                                }
                            }
                        } finally {
                            if (moved) settle(target)
                            fingerDown = false
                        }
                    }
                },
            pageSize = PageSize.Fixed(layout.heroWidthDp.dp),
            contentPadding = PaddingValues(horizontal = layout.pagerContentPaddingDp.dp),
            pageSpacing = pageSpacingDp.dp,
            beyondViewportPageCount = if (single) 0 else 1,
            key = { "physical:$it:${items[it % items.size].recordId}" },
        ) { index ->
            val item = items[index % items.size]
            val offsetFraction = if (single) {
                0f
            } else {
                (pagerState.currentPage - index) + pagerState.currentPageOffsetFraction
            }
            val u = AquaGlassCarouselMotion.smoothDistance(offsetFraction)
            val isSideCard = abs(offsetFraction) >= 0.5f
            val isSettledCenter = !isSideCard && !pagerState.isScrollInProgress &&
                pagerState.currentPage == index && pagerState.settledPage == index
            val dipDp = if (single) 0f else AquaGlassCarouselMotion.dipDp(offsetFraction, allowDip)
            val cardAlpha = if (isSideCard) {
                if (abs(offsetFraction) > 1.35f) 0f else chromeAlpha
            } else {
                1f
            }
            val panelBlend = if (transitionController != null &&
                transitionController.suppressesHomePhoto(item.recordId)
            ) {
                (1f - CatchDetailTransitionTimings.panelBlend(transitionController.progress)).coerceIn(0f, 1f)
            } else 1f
            val returningHere = returning?.recordId == item.recordId && isSettledCenter
            val suppressPhoto = transitionController?.suppressesHomePhoto(item.recordId) == true &&
                !(returningHere && transitionController.progress <= 0f)

            // Strictly one lit fish at any frame: drag light wins over tail; tail runs only on settled ID.
            val cardFilmState: FishFilmMotion.FishLightState? = when {
                reduceMotion -> null
                dragLight != null && activeDragPhysicalPage == index -> dragLight
                dragLight == null && tailRecordId == item.recordId &&
                    tailProgressMs.value < FishFilmMotion.TAIL_DURATION_MS ->
                    FishFilmMotion.tail(tailProgressMs.value, tailDirection)
                else -> null
            }
            // A physical page's pose stays continuous when currentPage rolls over.
            val angle = -rotation * kotlin.math.sign(offsetFraction) * u

            val onTapAction: () -> Unit = {
                val action = AquaGlassCarouselMotion.resolveTapAction(
                    isSideCard = isSideCard,
                    isScrollingOrDragging = pagerState.isScrollInProgress,
                    isPageSettled = isSettledCenter,
                    isTransitionActive = transitionController?.phase != null &&
                        transitionController.phase != CatchDetailTransitionPhase.HOME,
                    alreadyNavigating = navigatingGuard,
                )
                when (action) {
                    AquaGlassCarouselMotion.TapAction.CENTER_SIDE_CARD -> {
                        settle(index)
                    }
                    AquaGlassCarouselMotion.TapAction.SETTLE_ONLY -> {
                        scope.launch {
                            pagerState.animateScrollToPage(
                                page = pagerState.currentPage,
                                animationSpec = tween(durationMillis = FishFilmMotion.SETTLE_SHORT_MS),
                            )
                        }
                    }
                    AquaGlassCarouselMotion.TapAction.OPEN_DETAIL -> {
                        navigatingGuard = true
                        val slot = photoSlots[index]
                        if (onCatchOpen != null && slot != null) {
                            onCatchOpen(
                                CatchTransitionSource(
                                    recordId = item.recordId,
                                    physicalPage = index,
                                    photoKey = item.catch.imageUrl,
                                    sourceVersion = item.catch.imageUrl,
                                    photoRectRootPx = slot.first,
                                    clipRectRootPx = slot.first,
                                    cornerRadiusPx = slot.second,
                                    renderPlanHash = slot.third?.planHash,
                                    bitmap = slot.fourth,
                                    sourceAspectRatio = slot.fourth?.let { b ->
                                        b.width.toFloat() / b.height.coerceAtLeast(1).toFloat()
                                    },
                                    sourceFitsCover = slot.third?.fillMode == AquaGlassPhotoMode.FULL_BLEED.name,
                                    sourcePose = slot.third?.let { PhotoEndpoint.home(slot.first,slot.second,it) },
                                    ownerScope = ownerScope,
                                ),
                            )
                        } else {
                            onCatchClick(item.recordId)
                        }
                    }
                    AquaGlassCarouselMotion.TapAction.NONE -> Unit
                }
            }

            Box(
                modifier = Modifier
                    .zIndex(AquaGlassCarouselMotion.cardZIndex(offsetFraction))
                    .graphicsLayer {
                        transformOrigin = androidx.compose.ui.graphics.TransformOrigin(0.5f, 0.5f)
                        scaleX = 1f - (1f - sideScale) * u
                        scaleY = 1f - (1f - sideScale) * u
                        rotationZ = angle
                        translationY = (dipDp + 6f * u) * layout.heroWidthDp / 270f * density
                        alpha = cardAlpha
                    }
                    .pointerInput(index, isSideCard, item.recordId) {
                        detectTapGestures(
                            onPress = {
                                if (!isSideCard && !pagerState.isScrollInProgress) {
                                    scope.launch {
                                        pressAnim.animateTo(
                                            targetValue = 1f,
                                            animationSpec = tween(AquaGlassCarouselMotion.PRESS_HOLD_MS.toInt()),
                                        )
                                    }
                                    tryAwaitRelease()
                                    scope.launch {
                                        pressAnim.animateTo(
                                            targetValue = 0f,
                                            animationSpec = tween(AquaGlassCarouselMotion.PRESS_HOLD_MS.toInt()),
                                        )
                                    }
                                }
                            },
                            onTap = { onTapAction() },
                        )
                    }
                    .fillMaxSize(),
                contentAlignment = Alignment.TopCenter,
            ) {
                AquaGlassHeroCard(
                    item = item,
                    layout = layout,
                    resolveImageUrl = resolveImageUrl,
                    accessToken = accessToken,
                    onCatchClick = onCatchClick,
                    compact = false,
                    sideProgress = u,
                    pressScale = AquaGlassCarouselMotion.pressScale(!isSideCard, pressAnim.value),
                    suppressPhoto = suppressPhoto,
                    panelAlpha = panelBlend,
                    handleClickDirectly = false,
                    fishFilmState = cardFilmState,
                    verifiedGeometry = verifications[item.recordId],
                    angle = angle,
                    physicalPage = index,
                    onReturnDraw = if (!returningHere) null else { page,geometry ->
                        transitionController?.receivedHome(returning?.token,ownerScope,item.recordId,item.catch.imageUrl,CardStamp(page,geometry))
                    },
                    centered = isSettledCenter && abs(offsetFraction) < .001f,
                    owner = ownerScope,
                    onFirstPhotoDrawn = onFirstPhotoDrawn,
                    onPhotoSlotUpdated = { rect, cornerPx, plan, bitmap ->
                        photoSlots[index] = Quad(rect, cornerPx, plan, bitmap)
                        if (transitionController?.phase == CatchDetailTransitionPhase.RETURN ||
                            transitionController?.phase == CatchDetailTransitionPhase.RETURN_PREVIEW
                        ) {
                            if (isSettledCenter) transitionController.onHomeTargetMeasured(item.recordId, rect, cornerPx)
                        }
                    },
                )
            }
        }
        Box(Modifier.graphicsLayer { alpha = chromeAlpha }) {
            AquaGlassPagerDots(
                layout = layout,
                pageCount = items.size,
                activeIndex = if (items.isEmpty()) 0 else pagerState.settledPage % items.size,
            )
        }
    }
}

private data class Quad<A, B, C, D>(val first: A, val second: B, val third: C, val fourth: D)

@Composable
private fun AquaGlassPagerDots(layout: AquaGlassLayout, pageCount: Int, activeIndex: Int) {
    if (pageCount <= 1) return
    val maxVisible = 8
    // R2-05: 2..8 pages show every dot; a deep pager slides a 5-dot window that follows
    // the settled page so exactly one capsule indicator is always selected.
    val window = if (pageCount <= maxVisible) 0..(pageCount - 1) else {
        val half = 2
        val start = (activeIndex - half).coerceIn(0, pageCount - 5)
        start..(start + 4)
    }
    val dots = window.count()
    val d = layout.pagerDotSizeDp
    val activeW = d * 2.5f
    val gap = layout.pagerDotGapDp
    val groupWidth = (dots - 1) * (d + gap) + activeW
    val startX = layout.viewportWidthDp / 2f - groupWidth / 2f
    val top = layout.pagerCenterYDp - layout.heroTopDp - d / 2f
    val safeActive = activeIndex.coerceIn(0, pageCount - 1)
    Box(
        modifier = Modifier
            .offset(startX.dp, top.dp)
            .size(groupWidth.dp, d.dp)
            .testTag("aqua-home-pager-dots"),
    ) {
        var cursorX = 0f
        window.forEach { index ->
            val isActive = index == safeActive
            val dotW = if (isActive) activeW else d
            Box(
                modifier = Modifier
                    .offset(cursorX.dp, 0.dp)
                    .size(dotW.dp, d.dp)
                    .clip(androidx.compose.foundation.shape.RoundedCornerShape(percent = 50))
                    .background(
                        if (isActive) Color(0xFF009FA7)
                        else AquaGlassReference.PAGER_DOT_INACTIVE_COLOR,
                    )
                    .testTag(if (isActive) "aqua-home-dot-active" else "aqua-home-dot-$index"),
            )
            cursorX += dotW + gap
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

/** Only the populated home opts into the R3 water and its clustered bubble source. */
@Composable
internal fun AquaGlassBackdrop(
    maps: AquaGlassFrozenMaps,
    capability: AquaGlassCapability,
    motionState: HomeMotionState,
    modifier: Modifier = Modifier,
    transition: CatchDetailTransitionController? = null,
    detail: Boolean = false,
    waterFrame: com.yujian.ai.ui.recognition.v3.WaterFrame? = null,
    showBubbles: Boolean = true,
    home: HomeR3Optics? = null,
) {
    val flight = LocalSaveFlight.current
    val landing = LocalLanding.current
    val density = LocalDensity.current
    val platesVersion by com.yujian.ai.ui.recognition.v3.AquaWater.platesVersionFlow.collectAsState()
    val source = if (home == null) maps.backgroundSource else home.water
    val bubbleSource = if (home == null) maps.bubbleSource else home.bubble
    val backgroundProgram = remember(capability.mode, source, maps, home?.focus, density.density) {
        if (Build.VERSION.SDK_INT >= 33 && capability.mode == AquaGlassOpticsMode.SHADER_RUNTIME && source != null) {
            runCatching { AquaGlassBackgroundProgram(source, home?.focus) }
                .onFailure { AquaBackgroundDiagnosticHub.onCompileFailure(it) }
                .getOrNull()
        } else null
    }
    androidx.compose.runtime.DisposableEffect(backgroundProgram) {
        onDispose { if (Build.VERSION.SDK_INT >= 33) backgroundProgram?.releaseB0() }
    }
    val bubblePrograms = remember(capability.mode, bubbleSource) {
        if (Build.VERSION.SDK_INT >= 33 && capability.mode == AquaGlassOpticsMode.SHADER_RUNTIME && bubbleSource != null) {
            BubbleDepth.values().associateWith {
                runCatching { AquaGlassBubbleProgram(bubbleSource) }.getOrNull()
            }
        } else emptyMap()
    }
    val plate = if (home == null) maps.cleanPlate else home.clean
    val cleanPlate = remember(plate) { plate?.asImageBitmap() }
    val clusters = remember(maps, home != null) { if (home != null) HomeR3Bubbles(maps) else null }
    val safeDrawing = WindowInsets.safeDrawing
    Canvas(modifier = modifier) {
        val viewport = size
        if (detail) {
            // R25.4 P0-01: Detail background is always a single complete static Aqua Glass plate
            // with zero lifted water wave, zero dynamic membrane, and zero animated bubbles.
            val staticPlate = com.yujian.ai.ui.recognition.v3.SharedAquaGlassPlate.current() ?: cleanPlate
            if (staticPlate != null) {
                val targetAspect = staticPlate.width.toFloat() / staticPlate.height.coerceAtLeast(1).toFloat()
                val vpAspect = viewport.width / viewport.height.coerceAtLeast(1f)
                val (srcW, srcH) = if (vpAspect > targetAspect) {
                    staticPlate.width to (staticPlate.width / vpAspect).toInt().coerceIn(1, staticPlate.height)
                } else {
                    (staticPlate.height * vpAspect).toInt().coerceIn(1, staticPlate.width) to staticPlate.height
                }
                val srcX = ((staticPlate.width - srcW) / 2).coerceAtLeast(0)
                val srcY = ((staticPlate.height - srcH) / 2).coerceAtLeast(0)
                drawImage(
                    image = staticPlate,
                    srcOffset = androidx.compose.ui.unit.IntOffset(srcX, srcY),
                    srcSize = androidx.compose.ui.unit.IntSize(srcW, srcH),
                    dstOffset = androidx.compose.ui.unit.IntOffset.Zero,
                    dstSize = androidx.compose.ui.unit.IntSize(
                        viewport.width.toInt().coerceAtLeast(1),
                        viewport.height.toInt().coerceAtLeast(1),
                    ),
                    filterQuality = androidx.compose.ui.graphics.FilterQuality.High,
                )
            } else {
                drawRect(
                    brush = Brush.verticalGradient(
                        0.0f to Color(0xFF9EE6EA),
                        0.5f to Color(0xFF6FD3DD),
                        1.0f to Color(0xFF2FA4B6),
                    ),
                )
            }
            drawRect(
                brush = Brush.verticalGradient(
                    0.0f to Color(0x16FFFFFF),
                    0.42f to Color(0x00000000),
                    1.0f to Color(0x1C11454F),
                ),
            )
            return@Canvas
        }
        val time = when {
            home?.still == true || motionState.reduceMotion -> 0f
            home != null || motionState.running -> motionState.sceneTimeSeconds
            else -> 0f
        }
        val _waterPlatesToken = platesVersion
        val lift = when {
            flight != null && flight.departing -> if (flight.key.home) 1f - SaveMotion.position(flight.progress.value) else 1f
            transition?.isOverlayVisible == true -> CatchDetailTransitionTimings.photoMove(transition.progress)
            else -> 0f
        }
        val phase = if (landing != null && !landing.cancelled && !motionState.reduceMotion)
            (1f - landing.elapsed / 540f).coerceIn(0f, 1f) else 0f
        var backgroundBound = false
        val backgroundShader = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            backgroundProgram?.let { program ->
                val traveling = flight != null || landing != null || transition?.isOverlayVisible == true
                val drawn = if (program.configure(
                        maps, viewport, density.density, time,
                        refreshSnapshot = !traveling && (home == null || showBubbles),
                        lift = if (home?.still == true) 0f else lift,
                        landing = if (home?.still == true) 0f else phase,
                    )) {
                    program.draw(this, viewport)
                } else {
                    null
                }
                if (drawn != null) backgroundBound = true
                drawn
            }
        } else {
            null
        }
        if (!backgroundBound) {
            if (cleanPlate != null) {
                AquaBackgroundDiagnosticHub.onCleanPlateFallback(
                    "shader/configure/draw unavailable; drawing frozen clean plate",
                )
                val targetAspect = cleanPlate.width.toFloat() / cleanPlate.height.coerceAtLeast(1).toFloat()
                val vpAspect = viewport.width / viewport.height.coerceAtLeast(1f)
                val (srcW, srcH) = if (vpAspect > targetAspect) {
                    cleanPlate.width to (cleanPlate.width / vpAspect).toInt().coerceIn(1, cleanPlate.height)
                } else {
                    (cleanPlate.height * vpAspect).toInt().coerceIn(1, cleanPlate.width) to cleanPlate.height
                }
                val srcX = ((cleanPlate.width - srcW) / 2).coerceAtLeast(0)
                val srcY = ((cleanPlate.height - srcH) / 2).coerceAtLeast(0)
                drawImage(
                    image = cleanPlate,
                    srcOffset = androidx.compose.ui.unit.IntOffset(srcX, srcY),
                    srcSize = androidx.compose.ui.unit.IntSize(srcW, srcH),
                    dstOffset = androidx.compose.ui.unit.IntOffset.Zero,
                    dstSize = androidx.compose.ui.unit.IntSize(viewport.width.toInt().coerceAtLeast(1), viewport.height.toInt().coerceAtLeast(1)),
                    filterQuality = androidx.compose.ui.graphics.FilterQuality.High,
                )
            } else {
                AquaBackgroundDiagnosticHub.onGradientFallback(
                    "clean plate missing; drawing code gradient",
                )
                drawRect(
                    brush = Brush.verticalGradient(
                        listOf(Color(0xFF9EE6EA), Color(0xFF6FD3DD), Color(0xFF2FA4B6)),
                    ),
                )
            }
            if (home == null) drawRect(
                brush = Brush.verticalGradient(
                    0f to Color(0x11FFFFFF),
                    0.35f to Color(0x00000000),
                    1f to Color(0x2211454F),
                ),
            )
        }
        if (home != null) {
            // draw() may return a live RuntimeShader or a fallback plate. Neither
            // is the GPU snapshot the home bubbles are allowed to refract.
            val b0 = if (Build.VERSION.SDK_INT >= 33 &&
                backgroundProgram?.isMaterialised(backgroundShader) == true && lift == 0f && phase == 0f
            ) backgroundShader else null
            if (showBubbles && (backgroundBound || cleanPlate != null)) {
                clusters?.render(
                    this, maps, bubblePrograms, b0, time,
                    safeDrawing.getTop(density).toFloat(), safeDrawing.getBottom(density).toFloat(),
                )
            }
            return@Canvas
        }
        if (lift > 0f || (phase > 0f && phase < 1f)) {
            com.yujian.ai.ui.recognition.v3.AquaWater.draw(this, lift, phase)
        }
        if (!motionState.reduceMotion && lift <= 0.01f) {
            val flowState = when {
                !motionState.running -> com.yujian.ai.ui.recognition.v3.WaterFlowState.BACKGROUND
                phase > 0.35f -> com.yujian.ai.ui.recognition.v3.WaterFlowState.ACTIVATED
                phase > 0.01f -> com.yujian.ai.ui.recognition.v3.WaterFlowState.DECAYING
                else -> com.yujian.ai.ui.recognition.v3.WaterFlowState.IDLE
            }
            com.yujian.ai.ui.recognition.v3.AquaWater.drawAmbientFlow(
                scope = this,
                timeSec = time,
                waterTopRatio = 0.72f,
                strength = 1.0f,
                flowState = flowState,
                useCalmPlate = false,
            )
        }
        val sceneScale = aquaGlassSceneScale(viewport.width)
        // R2-03: bubbles sample the materialised B0 shader returned by [backgroundProgram.draw];
        // the background program is never executed again per bubble while B0 exists. The
        // policy decision lives in AquaGlassLayerPolicy so the "no re-run" contract is testable.
        val b0Materialised = backgroundShader != null
        if (showBubbles) {
            AquaGlassBubbles.forEach { record ->
                val frame = bubbleFrameAt(record, time, density.density, sceneScale)
                // R2-04: draw on the continuous fade (onScreen), not the visibility acceptance gate.
                if (!frame.onScreen) return@forEach
                val program = bubblePrograms[record.depth]
                val bubbleUsesB0 = AquaGlassLayerPolicy.bubbleSamplesMaterialisedBase(
                    hasBackgroundShader = backgroundProgram != null,
                    hasMaterialisedB0 = b0Materialised,
                )
                if (program != null && bubbleUsesB0 &&
                    Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU
                ) {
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
}

internal fun Bitmap.toImageBitmapOrNull(): androidx.compose.ui.graphics.ImageBitmap? =
    runCatching { this.asImageBitmap() }.getOrNull()

/** A06 needs its own vertical space. Never lay the dismiss target over the photo or shutter. */
internal fun AquaGlassLayout.withFirstSaveSpace(fontScale: Float): AquaGlassLayout {
    val gap = 12f + maxOf(79f, 52f * fontScale + 22f) + 12f
    val available = ctaArt.top - heroTopDp - gap
    val cardHeight = available.coerceIn(minOf(240f, heroHeightDp), heroHeightDp)
    val shift = (cardHeight - available).coerceAtLeast(0f)
    return copy(
        heroHeightDp = cardHeight,
        panelOffsetYDp = (cardHeight - panelHeightDp).coerceAtLeast(0f),
        pagerCenterYDp = pagerCenterYDp - (heroHeightDp - cardHeight),
        ctaArt = ctaArt.copy(top = ctaArt.top + shift, bottom = ctaArt.bottom + shift),
        ctaLabelBaselineYDp = ctaLabelBaselineYDp + shift,
        policy = if (shift > 0f) AquaGlassScrollPolicy.SCROLL else policy,
        contentHeightDp = contentHeightDp + shift,
    )
}
