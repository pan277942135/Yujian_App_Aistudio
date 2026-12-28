package com.yujian.ai.ui.mycatches.filter

import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectVerticalDragGestures
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.asPaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.activity.compose.BackHandler
import androidx.compose.runtime.Composable
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.nestedscroll.NestedScrollConnection
import androidx.compose.ui.input.nestedscroll.NestedScrollSource
import androidx.compose.ui.input.nestedscroll.nestedScroll
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.unit.Velocity
import androidx.compose.runtime.rememberUpdatedState
import kotlinx.coroutines.Job
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.input.pointer.util.VelocityTracker
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import com.yujian.ai.ui.mycatches.CatchLengthRange
import com.yujian.ai.ui.mycatches.CatchTimeRange
import com.yujian.ai.ui.mycatches.CatchWeightRange
import com.yujian.ai.ui.mycatches.SpecialCatchMark
import kotlinx.coroutines.launch
import java.util.TimeZone

/**
 * Unified Aqua Glass bottom sheet host for all 5 R4 filter views (`01_Filter`..`05_Weight`).
 * - Single scrim blocks background interaction and accessibility when open.
 * - Single clipped rounded frosted sheet shell hosts Overview <-> sub-editor transitions.
 * - Supports drag-down-to-dismiss on the top handle (`> 28%` height or `> 950 dp/s`).
 */
@Composable
fun FilterSheetHost(
    session: FilterSessionState,
    index: FilterIndex,
    previewCount: Int?,
    previewUnavailable: String,
    todayIso: String,
    timeZone: TimeZone,
    animationsEnabled: Boolean,
    onDismiss: () -> Unit,
    onResetDraft: () -> Unit,
    onApplyDraft: () -> Unit,
    onToggleQuickSpecies: (String) -> Unit,
    onClearSpecies: () -> Unit,
    onSelectTimePreset: (CatchTimeRange) -> Unit,
    onSelectSizeTab: (MeasureDimension) -> Unit,
    onSelectLengthPreset: (CatchLengthRange) -> Unit,
    onSelectWeightPreset: (CatchWeightRange) -> Unit,
    onToggleMark: (SpecialCatchMark) -> Unit,
    onClearMarks: () -> Unit,
    onUpdateSession: (FilterSessionState) -> Unit,
    modifier: Modifier = Modifier,
    onMounted: (Boolean) -> Unit = {},
) {
    val scope = rememberCoroutineScope()
    val density = LocalDensity.current
    var mounted by remember { mutableStateOf(session.isOpen) }
    val progress = remember { Animatable(if (session.isOpen) 1f else 0f) }
    var dragOffsetPx by remember { mutableFloatStateOf(0f) }
    var rebound by remember { mutableStateOf<Job?>(null) }
    val scrim = remember { Animatable(if (session.isOpen) 1f else 0f) }
    val keyboard = LocalSoftwareKeyboardController.current
    val dismiss by rememberUpdatedState(onDismiss)
    // The screen handles open/editor back. Eat repeated back during the exit only.
    BackHandler(enabled = mounted && !session.isOpen) {}

    LaunchedEffect(session.isOpen, animationsEnabled) {
        rebound?.cancel()
        launch {
            scrim.animateTo(if (session.isOpen) 1f else 0f, tween(if (animationsEnabled) R4Tokens.ScrimDurationMs else 0))
        }
        if (session.isOpen) {
            mounted = true
            onMounted(true)
            dragOffsetPx = 0f
            if (animationsEnabled) {
                progress.animateTo(1f, tween(R4Tokens.OpenDurationMs, easing = FastOutSlowInEasing))
            } else {
                progress.snapTo(1f)
            }
        } else if (mounted) {
            if (animationsEnabled) {
                progress.animateTo(0f, tween(R4Tokens.CloseDurationMs, easing = FastOutSlowInEasing))
            } else {
                progress.snapTo(0f)
            }
            dragOffsetPx = 0f
            mounted = false
            onMounted(false)
        }
    }

    if (!mounted) return

    val overviewScroll = remember { androidx.compose.foundation.ScrollState(0) }
    val triggers = remember { FilterDimension.entries.associateWith { FocusRequester() } }
    var restoreFocus by remember { mutableStateOf<FilterDimension?>(null) }
    LaunchedEffect(session.editor::class, session.isOpen) {
        if (!session.isOpen) return@LaunchedEffect
        when (val route = session.editor) {
            FilterEditorRoute.Overview -> restoreFocus?.let {
                keyboard?.hide()
                triggers.getValue(it).requestFocus()
                restoreFocus = null
            }
            is FilterEditorRoute.Dates -> restoreFocus = FilterDimension.TIME
            is FilterEditorRoute.Species -> restoreFocus = FilterDimension.SPECIES
            is FilterEditorRoute.Measure -> restoreFocus =
                if (route.dimension == MeasureDimension.LENGTH) FilterDimension.LENGTH else FilterDimension.WEIGHT
        }
    }
    val navInsets = WindowInsets.navigationBars.asPaddingValues()

    BoxWithConstraints(modifier = modifier.fillMaxSize()) {
        val screenHeightPx = with(density) { maxHeight.toPx() }
        val targetHeightFraction = if (session.editor is FilterEditorRoute.Overview) 0.787f else 0.83f
        val sheetHeight = (maxHeight * targetHeightFraction).coerceAtMost(maxHeight * 0.85f)
        val sheetHeightPx = with(density) { sheetHeight.toPx() }.coerceAtLeast(1f)
        val dismissVelocityPx = with(density) { 950.dp.toPx() }

        // Background scrim blocking taps underneath
        val scrimAlpha = scrim.value * (1f - (dragOffsetPx / sheetHeightPx).coerceIn(0f, 1f))

        Box(
            modifier = Modifier
                .fillMaxSize()
                .graphicsLayer { alpha = scrimAlpha }
                .background(R4Tokens.Scrim)
                .clickable(
                    interactionSource = remember { MutableInteractionSource() },
                    indication = null,
                    onClick = { if (session.isOpen) onDismiss() },
                ),
        )

        fun settle() {
            rebound?.cancel()
            rebound = scope.launch {
                Animatable(dragOffsetPx).animateTo(0f, tween(if (animationsEnabled) 225 else 0)) {
                    dragOffsetPx = value
                }
            }
        }
        val minTravel = with(density) { 36.dp.toPx() }
        var nestedDrag by remember { mutableStateOf(false) }
        val nested = remember(sheetHeightPx, session.isOpen, dismissVelocityPx, animationsEnabled) {
            object : NestedScrollConnection {
                fun move(dy: Float): Offset {
                    rebound?.cancel()
                    nestedDrag = true
                    val old = dragOffsetPx
                    dragOffsetPx = (old + dy).coerceIn(0f, sheetHeightPx)
                    return Offset(0f, dragOffsetPx - old)
                }

                override fun onPreScroll(available: Offset, source: NestedScrollSource): Offset =
                    if (session.isOpen && source == NestedScrollSource.UserInput && dragOffsetPx > 0f)
                        move(available.y) else Offset.Zero

                override fun onPostScroll(consumed: Offset, available: Offset, source: NestedScrollSource): Offset =
                    if (session.isOpen && source == NestedScrollSource.UserInput && takesSheetDrag(available.y, available.x))
                        move(available.y) else Offset.Zero

                override suspend fun onPreFling(available: Velocity): Velocity {
                    if (!session.isOpen || !nestedDrag || dragOffsetPx <= 0f) return Velocity.Zero
                    nestedDrag = false
                    if (shouldDismissFilter(dragOffsetPx, sheetHeightPx, available.y, dismissVelocityPx, minTravel))
                        dismiss() else settle()
                    return Velocity(0f, available.y)
                }
            }
        }

        val sheetShape = RoundedCornerShape(
            topStart = R4Tokens.SheetRadius,
            topEnd = R4Tokens.SheetRadius,
        )

        // Single clipped frosted pearl sheet shell
        Column(
            modifier = Modifier
                .align(Alignment.BottomCenter)
                .fillMaxWidth()
                .imePadding()
                .height(sheetHeight)
                .nestedScroll(nested)
                .pointerInput(nested) {
                    awaitEachGesture {
                        val first = awaitFirstDown(false, PointerEventPass.Initial)
                        nestedDrag = false
                        var released = false
                        try {
                            while (true) {
                                val event = awaitPointerEvent(PointerEventPass.Initial)
                                val primary = event.changes.firstOrNull { it.id == first.id } ?: break
                                if (!primary.pressed) {
                                    released = !primary.isConsumed && event.changes.none { it.pressed }
                                    break
                                }
                            }
                        } finally {
                            if (!released && nestedDrag) {
                                nestedDrag = false
                                settle()
                            }
                        }
                    }
                }
                .graphicsLayer {
                    val slidePx = (1f - progress.value) * (sheetHeightPx + screenHeightPx * 0.08f)
                    translationY = slidePx + dragOffsetPx * progress.value
                }
                .shadow(
                    elevation = 16.dp,
                    shape = sheetShape,
                    ambientColor = R4Tokens.Ink.copy(alpha = 0.20f),
                    spotColor = R4Tokens.Ink.copy(alpha = 0.22f),
                )
                .clip(sheetShape)
                .background(R4Tokens.SheetSurfaceBrush)
                .drawBehind {
                    // Soft inner aqua caustic sheen across the frosted pearl surface
                    drawCircle(
                        brush = Brush.radialGradient(
                            colors = listOf(Color(0x458CE1E1), Color.Transparent),
                            center = Offset(size.width * 0.92f, size.height * 0.26f),
                            radius = size.width * 0.56f,
                        ),
                        radius = size.width * 0.56f,
                        center = Offset(size.width * 0.92f, size.height * 0.26f),
                    )
                    drawCircle(
                        brush = Brush.radialGradient(
                            colors = listOf(Color(0x389CEAE4), Color.Transparent),
                            center = Offset(size.width * 0.08f, size.height * 0.72f),
                            radius = size.width * 0.52f,
                        ),
                        radius = size.width * 0.52f,
                        center = Offset(size.width * 0.08f, size.height * 0.72f),
                    )
                    // Fine white top specular highlight
                    drawLine(
                        color = R4Tokens.SheetRimTop,
                        start = Offset(24.dp.toPx(), 1.dp.toPx()),
                        end = Offset(size.width - 24.dp.toPx(), 1.dp.toPx()),
                        strokeWidth = 1.4.dp.toPx(),
                    )
                }
                .border(1.dp, R4Tokens.SheetRimSide, sheetShape)
                .pointerInput(Unit) {
                    // Participate in hit testing without adding a second accessibility action.
                    awaitPointerEventScope { while (true) awaitPointerEvent(PointerEventPass.Final) }
                }
                .semantics {}
                .testTag("mc4_sheet"),
        ) {
            // Drag handle (supports drag-down-to-dismiss)
            val velocityTracker = remember { VelocityTracker() }
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(48.dp)
                    .pointerInput(sheetHeightPx, dismissVelocityPx, session.isOpen, animationsEnabled) {
                        if (!session.isOpen) return@pointerInput
                        detectVerticalDragGestures(
                            onDragStart = {
                                rebound?.cancel()
                                velocityTracker.resetTracking()
                            },
                            onVerticalDrag = { change, dragAmount ->
                                change.consume()
                                // Position in the moving handle itself understates fling speed.
                                velocityTracker.addPosition(change.uptimeMillis, change.position + Offset(0f, dragOffsetPx))
                                dragOffsetPx = (dragOffsetPx + dragAmount).coerceIn(0f, sheetHeightPx)
                            },
                            onDragEnd = {
                                if (shouldDismissFilter(
                                        dragOffsetPx, sheetHeightPx, velocityTracker.calculateVelocity().y,
                                        dismissVelocityPx, 36.dp.toPx(),
                                    )
                                ) dismiss() else settle()
                            },
                            onDragCancel = ::settle,
                        )
                    },
                contentAlignment = Alignment.Center,
            ) {
                Box(
                    modifier = Modifier
                        .width(42.dp)
                        .height(5.dp)
                        .clip(RoundedCornerShape(3.dp))
                        .background(R4Tokens.Handle.copy(alpha = 0.72f)),
                )
            }

            // Internal push/pop route switcher inside the same clipped shell
            AnimatedContent(
                targetState = session.editor,
                contentKey = { route ->
                    when (route) {
                        FilterEditorRoute.Overview -> "overview"
                        is FilterEditorRoute.Species -> "species"
                        is FilterEditorRoute.Dates -> "dates"
                        is FilterEditorRoute.Measure -> "measure-${route.dimension.name}"
                    }
                },
                transitionSpec = {
                    val pushToChild = targetState !is FilterEditorRoute.Overview
                    if (!animationsEnabled) {
                        fadeIn(tween(0)) togetherWith fadeOut(tween(0))
                    } else if (pushToChild) {
                        (slideInHorizontally(tween(R4Tokens.PushDurationMs, easing = FastOutSlowInEasing)) { it / 3 } +
                            fadeIn(tween(R4Tokens.PushDurationMs))) togetherWith
                            (slideOutHorizontally(tween(R4Tokens.PushDurationMs, easing = FastOutSlowInEasing)) { -it / 6 } +
                                fadeOut(tween(R4Tokens.PushDurationMs)))
                    } else {
                        (slideInHorizontally(tween(R4Tokens.PopDurationMs, easing = FastOutSlowInEasing)) { -it / 6 } +
                            fadeIn(tween(R4Tokens.PopDurationMs))) togetherWith
                            (slideOutHorizontally(tween(R4Tokens.PopDurationMs, easing = FastOutSlowInEasing)) { it / 3 } +
                                fadeOut(tween(R4Tokens.PopDurationMs)))
                    }
                },
                modifier = Modifier.weight(1f).fillMaxWidth(),
                label = "filterRouteTransition",
            ) { route ->
                val interactive = session.isOpen && route == session.editor
                Box(if (interactive) Modifier else Modifier.clearAndSetSemantics {}.pointerInput(Unit) {
                    awaitPointerEventScope {
                        while (true) awaitPointerEvent(PointerEventPass.Initial).changes.forEach { it.consume() }
                    }
                }) {
                    when (route) {
                        FilterEditorRoute.Overview -> {
                            FilterOverview(
                                session = session,
                                index = index,
                                previewCount = previewCount,
                                previewUnavailable = previewUnavailable,
                                scrollState = overviewScroll,
                                triggers = triggers,
                                animationsEnabled = animationsEnabled,
                                bottomInsetPadding = navInsets,
                                onClose = onDismiss,
                                onResetDraft = onResetDraft,
                                onApplyDraft = onApplyDraft,
                                onToggleQuickSpecies = onToggleQuickSpecies,
                                onClearSpecies = onClearSpecies,
                                onOpenSpeciesEditor = {
                                    onUpdateSession(FilterSessionReducer.openSpeciesEditor(session))
                                },
                                onSelectTimePreset = onSelectTimePreset,
                                onOpenDateEditor = {
                                    onUpdateSession(FilterSessionReducer.openDateEditor(session, todayIso))
                                },
                                onSelectSizeTab = onSelectSizeTab,
                                onSelectLengthPreset = onSelectLengthPreset,
                                onSelectWeightPreset = onSelectWeightPreset,
                                onOpenMeasureEditor = { dim ->
                                    onUpdateSession(FilterSessionReducer.openMeasureEditor(session, dim))
                                },
                                onToggleMark = onToggleMark,
                                onClearMarks = onClearMarks,
                            )
                        }

                        is FilterEditorRoute.Species -> {
                            SpeciesEditor(
                                editor = route,
                                candidates = index.speciesCandidates,
                                animationsEnabled = animationsEnabled,
                                bottomInsetPadding = navInsets,
                                onBack = { keyboard?.hide(); onUpdateSession(FilterSessionReducer.navigateBack(session)) },
                                onQueryChange = { q ->
                                    onUpdateSession(session.copy(editor = route.copy(searchQuery = q)))
                                },
                                onToggleSpecies = { key ->
                                    val nextSet = if (key in route.localSelected) {
                                        route.localSelected - key
                                    } else {
                                        route.localSelected + key
                                    }
                                    onUpdateSession(session.copy(editor = route.copy(localSelected = nextSet)))
                                },
                                onClearSelection = {
                                    onUpdateSession(session.copy(editor = route.copy(localSelected = emptySet())))
                                },
                                onConfirm = {
                                    onUpdateSession(FilterSessionReducer.confirmSpeciesEditor(session, index))
                                },
                            )
                        }

                        is FilterEditorRoute.Dates -> {
                            DateRangeEditor(
                                editor = route,
                                todayIso = todayIso,
                                timeZone = timeZone,
                                animationsEnabled = animationsEnabled,
                                bottomInsetPadding = navInsets,
                                onBack = { keyboard?.hide(); onUpdateSession(FilterSessionReducer.navigateBack(session)) },
                                onFocusChange = { focus ->
                                    onUpdateSession(session.copy(editor = route.copy(focus = focus)))
                                },
                                onChangeMonth = { y, m ->
                                    onUpdateSession(session.copy(editor = route.copy(cursorYear = y, cursorMonth = m)))
                                },
                                onTapDate = { iso ->
                                    val updated = FilterSessionReducer.tapDateInEditor(route, iso, todayIso)
                                    onUpdateSession(session.copy(editor = updated))
                                },
                                onReset = {
                                    onUpdateSession(
                                        session.copy(
                                            editor = route.copy(
                                                startDate = null,
                                                endDate = null,
                                                focus = DateFieldFocus.START,
                                            ),
                                        ),
                                    )
                                },
                                onConfirm = {
                                    onUpdateSession(FilterSessionReducer.confirmDateEditor(session))
                                },
                            )
                        }

                        is FilterEditorRoute.Measure -> {
                            MeasureEditor(
                                editor = route,
                                selectedSpeciesIds = session.draft.speciesIds,
                                speciesNamesByKey = index.speciesNamesByKey,
                                animationsEnabled = animationsEnabled,
                                bottomInsetPadding = navInsets,
                                onBack = { keyboard?.hide(); onUpdateSession(FilterSessionReducer.navigateBack(session)) },
                                onEditorChange = { updated ->
                                    onUpdateSession(session.copy(editor = updated))
                                },
                                onReset = {
                                    onUpdateSession(
                                        session.copy(
                                            editor = route.copy(
                                                minText = "",
                                                maxText = "",
                                                focus = MeasureFieldFocus.MAX,
                                                sliderMaxBound = route.dimension.defaultMax,
                                            ),
                                        ),
                                    )
                                },
                                onConfirm = {
                                    onUpdateSession(FilterSessionReducer.confirmMeasureEditor(session))
                                },
                            )
                        }
                    }
                }
            }
        }
        if (!session.isOpen) {
            Box(Modifier.fillMaxSize().clickable(remember { MutableInteractionSource() }, null) {}.clearAndSetSemantics {})
        }
    }
}


internal fun shouldDismissFilter(
    distance: Float, height: Float, velocity: Float, flingThreshold: Float, minTravel: Float,
): Boolean = height > 0f && (distance > height * 0.28f || distance > minTravel && velocity > flingThreshold)

// Nested scroll supplies only the child's unconsumed remainder at the top.
internal fun takesSheetDrag(unconsumedY: Float, unconsumedX: Float): Boolean =
    unconsumedY > kotlin.math.abs(unconsumedX)
