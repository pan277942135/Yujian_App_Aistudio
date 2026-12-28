package com.yujian.ai.ui.screens

import com.yujian.ai.ui.feedback.*
import androidx.compose.ui.zIndex
import android.content.Context
import android.view.HapticFeedbackConstants
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.MutableTransitionState
import androidx.compose.animation.core.tween
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.platform.LocalView
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.asPaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.ime
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.ExpandLess
import androidx.compose.material.icons.rounded.ExpandMore
import androidx.compose.material.icons.rounded.FilterList
import androidx.compose.material.icons.rounded.KeyboardArrowDown
import androidx.compose.material.icons.rounded.LocationOn
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material.icons.rounded.SwapVert
import androidx.compose.runtime.key
import com.yujian.ai.ui.mycatches.displayMonths
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewmodel.compose.viewModel
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.yujian.ai.R
import com.yujian.ai.catches.CatchCompositionStore
import com.yujian.ai.catches.RemoteCatch
import com.yujian.ai.ui.designsystem.components.YuJianBackAction
import com.yujian.ai.ui.designsystem.components.YuJianFishRecordRowCard
import com.yujian.ai.ui.designsystem.components.YuJianIconAction
import com.yujian.ai.ui.designsystem.components.YuJianIconActionFamily
import com.yujian.ai.ui.designsystem.components.YuJianPinnedCenterTitleTopBar
import com.yujian.ai.ui.designsystem.components.YuJianTextAction
import com.yujian.ai.ui.designsystem.components.YuJianTextActionRole
import com.yujian.ai.ui.designsystem.typography.YuJianTypography
import com.yujian.ai.ui.home.aquaglass.AquaGlassStaticArchiveBackdrop
import com.yujian.ai.ui.home.toFishPhotoBoundingBox
import com.yujian.ai.ui.mycatches.CatchTimeRange
import com.yujian.ai.ui.mycatches.GrowthMark
import com.yujian.ai.ui.mycatches.GrowthMarkResolver
import com.yujian.ai.ui.mycatches.MyCatchesCalendarScope
import com.yujian.ai.ui.mycatches.MyCatchesDayGroup
import com.yujian.ai.ui.mycatches.MyCatchesEmptyState
import com.yujian.ai.ui.mycatches.MyCatchesFilterState
import com.yujian.ai.ui.mycatches.MyCatchesMonthGroup
import com.yujian.ai.ui.mycatches.MyCatchesRailMetrics
import com.yujian.ai.ui.mycatches.buildArchiveListItemKeys
import com.yujian.ai.ui.mycatches.commitRecentSearch
import com.yujian.ai.ui.mycatches.daySpeciesCount
import androidx.compose.foundation.gestures.scrollBy
import androidx.compose.runtime.DisposableEffect
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.positionInRoot
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.lifecycle.compose.LocalLifecycleOwner
import com.yujian.ai.ui.mycatches.filter.FilterConfirmation
import com.yujian.ai.ui.mycatches.restartArchive
import com.yujian.ai.ui.mycatches.restoreRecord
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.withContext
import kotlinx.coroutines.Dispatchers
import com.yujian.ai.ui.mycatches.groupSortedCatches
import com.yujian.ai.ui.mycatches.filter.AppliedSummary
import com.yujian.ai.ui.mycatches.filter.FilterAssets
import com.yujian.ai.ui.mycatches.filter.FilterDimension
import com.yujian.ai.ui.mycatches.filter.FilterIndex
import com.yujian.ai.ui.mycatches.filter.FilterSessionReducer
import com.yujian.ai.ui.mycatches.filter.FilterSessionState
import com.yujian.ai.ui.mycatches.filter.FilterSheetHost
import com.yujian.ai.ui.mycatches.filter.MeasureDimension
import com.yujian.ai.ui.mycatches.filter.R4Tokens
import com.yujian.ai.ui.mycatches.filter.areSystemAnimationsEnabled
import com.yujian.ai.ui.mycatches.filter.epochMillisToIsoDate
import com.yujian.ai.ui.mycatches.groupCatchesByMonthAndDay
import com.yujian.ai.ui.mycatches.groupMonthsByYearDescending
import com.yujian.ai.ui.mycatches.resolveDayRailDate
import com.yujian.ai.ui.mycatches.resolveMyCatchesEmptyState
import com.yujian.ai.ui.mycatches.resolveMyCatchesRailMetrics
import com.yujian.ai.ui.mycatches.resolveRequiredVisibleMonthCount
import com.yujian.ai.ui.mycatches.resolveRestoreScrollIndex
import com.yujian.ai.ui.mycatches.resolveScrollIndexForMonthKey
import com.yujian.ai.ui.mycatches.rowGrowthMark
import com.yujian.ai.ui.mycatches.sharedDayLocation
import com.yujian.ai.ui.mycatches.toFishRecordPresentation
import com.yujian.ai.ui.mycatches.trustedCatchTimeLabel
import com.yujian.ai.ui.theme.CardWhite
import com.yujian.ai.ui.theme.DeepInk
import com.yujian.ai.ui.theme.Hairline
import com.yujian.ai.ui.theme.MutedInk
import com.yujian.ai.ui.theme.WaterTeal
import java.util.Calendar
import java.util.TimeZone

internal val LocalArchivePhotoModifier =
    staticCompositionLocalOf<@Composable (RemoteCatch) -> Modifier> { { Modifier } }

private const val RECENT_SEARCH_PREFERENCES = "my_catches_search_v1"
private const val RECENT_SEARCH_KEY = "queries"

private val R3HeadlineInk = Color(0xFF073F42)
private val R3SecondaryInk = Color(0xFF225B5D)
private val R3RailColor = Color(0x4F216D6B) // #216D6B alpha 0.31
private val R3NodeGold = Color(0xFFC19C54)
// Soft feathered mist used ONLY when a sticky MonthHeader has scrolled content occluded behind it
private val R4PinnedMistTop = Color(0xD8C6EAE9)
private val R4PinnedMistMid = Color(0x74CBEFEB)

// Scoped to the archive NavBackStackEntry. Keep the applied filter only,
// never a draft session, list of catch IDs, image data or an access token.
private class CalendarReturn : ViewModel() {
    var row: RowReturn? = null
    var pending: Pair<MyCatchesFilterState, SavedScrollAnchor>? = null
}

private data class RowReturn(val id: String, val day: String, val y: Float)

private data class SavedScrollAnchor(
    val key: String?,
    val index: Int,
    val offset: Int,
) : java.io.Serializable

@OptIn(ExperimentalFoundationApi::class)
@Composable
fun MyScreen(
    catches: List<RemoteCatch>,
    loading: Boolean,
    error: String?,
    resolveImageUrl: (String?) -> String?,
    accessToken: String,
    initialSpeciesFilterId: String? = null,
    onBack: () -> Unit,
    onCatch: (String) -> Unit,
    onRetry: () -> Unit,
    onDayDetail: (MyCatchesDayGroup) -> Unit,
    onOpenCalendar: ((MyCatchesCalendarScope) -> Unit)? = null,
    onFirstPhoto: (() -> Unit)? = null,
    calendarOwner: String = "",
    nowMillis: () -> Long = System::currentTimeMillis,
) = key(calendarOwner) {
    val view = LocalView.current
    var clearedFeedback by remember { mutableStateOf(false) }
    val calendarReturn = viewModel(key = "calendar-return:$calendarOwner") { CalendarReturn() }
    val restored = remember(calendarReturn) { calendarReturn.pending }
    LaunchedEffect(calendarReturn) { calendarReturn.pending = null }
    var resumingSearch by remember(calendarReturn) { mutableStateOf(true) }
    // The initial composition (also after a detail pop) must retain the saved scroll position.
    var resumingList by remember(calendarReturn) { mutableStateOf(true) }
    var query by rememberSaveable(calendarOwner) { mutableStateOf("") }
    var searchMode by rememberSaveable(calendarOwner) { mutableStateOf(false) }
    var filterSession by remember { mutableStateOf(FilterSessionState()) }
    var monthPickerAnchorKey by remember { mutableStateOf<String?>(null) }
    var initialSpeciesApplied by rememberSaveable(initialSpeciesFilterId) { mutableStateOf(false) }
    var filter by rememberSaveable(calendarOwner, initialSpeciesFilterId) {
        mutableStateOf(
            restored?.first ?: if (!initialSpeciesApplied && !initialSpeciesFilterId.isNullOrBlank()) {
                MyCatchesFilterState(speciesIds = setOf(initialSpeciesFilterId))
            } else {
                MyCatchesFilterState()
            },
        )
    }
    LaunchedEffect(initialSpeciesFilterId) {
        if (!initialSpeciesApplied && !initialSpeciesFilterId.isNullOrBlank()) {
            initialSpeciesApplied = true
        }
    }
    var expandedDays by rememberSaveable { mutableStateOf(emptyList<String>()) }
    var visibleMonthCount by rememberSaveable { mutableStateOf(3) }
    val context = LocalContext.current
    val animationsEnabled = remember(context) { areSystemAnimationsEnabled(context) }
    val preferences = remember(context) { context.getSharedPreferences(RECENT_SEARCH_PREFERENCES, Context.MODE_PRIVATE) }
    val historyKey = "$RECENT_SEARCH_KEY:$calendarOwner"
    val compositionStore = remember(context) { CatchCompositionStore(context) }
    var recentSearches by remember(historyKey) {
        mutableStateOf(preferences.getString(historyKey, "").orEmpty().lineSequence().filter(String::isNotBlank).take(6).toList())
    }
    val focusRequester = remember { FocusRequester() }
    val keyboard = LocalSoftwareKeyboardController.current
    val focusManager = LocalFocusManager.current
    val density = LocalDensity.current
    val imeVisible = WindowInsets.ime.getBottom(density) > 0
    val listState = rememberLazyListState()
    var preSearchAnchor by rememberSaveable(calendarOwner) {
        mutableStateOf(restored?.second ?: SavedScrollAnchor(key = null, index = 0, offset = 0))
    }
    var pendingSearchRestore by remember { mutableStateOf<SavedScrollAnchor?>(null) }
    var pendingMonthJumpKey by remember { mutableStateOf<String?>(null) }
    var skipNextArchiveScroll by remember { mutableStateOf(false) }
    val safeInsets = WindowInsets.safeDrawing.asPaddingValues()

    var clock by remember(catches, loading, error) { mutableStateOf(nowMillis()) }
    val lifecycle = LocalLifecycleOwner.current.lifecycle
    DisposableEffect(lifecycle, context, catches, loading, error) {
        val receiver = object : android.content.BroadcastReceiver() {
            override fun onReceive(context: Context?, intent: android.content.Intent?) {
                clock = nowMillis()
            }
        }
        context.registerReceiver(receiver, android.content.IntentFilter().apply {
            addAction(android.content.Intent.ACTION_TIME_TICK)
            addAction(android.content.Intent.ACTION_DATE_CHANGED)
            addAction(android.content.Intent.ACTION_TIME_CHANGED)
            addAction(android.content.Intent.ACTION_TIMEZONE_CHANGED)
        })
        val observer = androidx.lifecycle.LifecycleEventObserver { _, event ->
            if (event == androidx.lifecycle.Lifecycle.Event.ON_RESUME) clock = nowMillis()
        }
        lifecycle.addObserver(observer)
        onDispose {
            lifecycle.removeObserver(observer)
            context.unregisterReceiver(receiver)
        }
    }
    val timeZone = remember(clock) { TimeZone.getDefault() }
    val archive = remember(catches, timeZone.id) { FilterIndex.build(catches, clock, timeZone) }
    val filterIndex = remember(archive, clock) { archive.copy(nowMillis = clock) }
    val todayIso = remember(filterIndex.nowMillis, timeZone.id) {
        epochMillisToIsoDate(filterIndex.nowMillis, timeZone)
    }
    val growthMarks = filterIndex.growthMarks
    val filtered = remember(filterIndex, query, filter) { filterIndex.matchingCatches(query, filter) }
    var oldestFirst by rememberSaveable(calendarOwner) { mutableStateOf(false) }
    val groups = remember(filtered, archive) { groupSortedCatches(filtered, archive.timestamps) }
    val liveRows = remember(catches, calendarOwner) { catches.associateBy { it.id } }
    val monthGroups = remember(groups, oldestFirst) { displayMonths(groups, oldestFirst) }
    val visibleMonthGroups = monthGroups.take(visibleMonthCount)
    val activeFilterCount = remember(filter) { FilterIndex.activeDimensionCount(filter) }
    val summaryChips = remember(filterIndex, filter) { filterIndex.buildSummaryChips(filter) }
    val draft = filterSession.draft
    val failed = !error.isNullOrBlank()
    val preview = remember(filterIndex, query, draft, filterSession.isOpen, loading, failed) {
        mutableStateOf<Int?>(null)
    }
    LaunchedEffect(preview) {
        if (filterSession.isOpen && !loading && !failed) {
            val term = query
            preview.value = withContext(Dispatchers.Default) {
                filterIndex.preview(term, draft, loading = false, failed = false)
            }
        }
    }
    val draftPreviewCount = preview.value
    val confirmation = remember(filterIndex, query, filterSession, draftPreviewCount) {
        FilterConfirmation(draftPreviewCount)
    }
    val filterEntry = remember { FocusRequester() }
    var summaryEntry by remember { mutableStateOf<FocusRequester?>(null) }
    var applying by remember { mutableStateOf(false) }
    val reveal = remember { androidx.compose.animation.core.Animatable(1f) }
    val emptyState = resolveMyCatchesEmptyState(
        rawCount = catches.size,
        query = query,
        filter = filter,
        resultCount = filtered.size,
        loading = loading,
        hasError = !error.isNullOrBlank(),
    )

    val showRecentSearches = searchMode && query.isBlank() && recentSearches.isNotEmpty()
    val leadingKeys = remember(showRecentSearches, searchMode, query, loading, error, emptyState) {
        buildList {
            if (showRecentSearches) add("recent-searches")
            if (searchMode && query.isNotBlank()) add("search-count")
            if (loading) add("loading")
            else if (!error.isNullOrBlank()) add("error")
            else when (emptyState) {
                MyCatchesEmptyState.Archive -> add("archive-empty")
                MyCatchesEmptyState.Search -> add("search-empty")
                MyCatchesEmptyState.Filter -> add("filter-empty")
                MyCatchesEmptyState.None -> Unit
            }
        }
    }

    val currentTopMonthKey by remember(monthGroups, listState) {
        derivedStateOf {
            val firstVisibleKey = listState.layoutInfo.visibleItemsInfo.firstOrNull { it.index == listState.firstVisibleItemIndex }?.key as? String
            when {
                firstVisibleKey?.startsWith("month-") == true -> firstVisibleKey.removePrefix("month-")
                firstVisibleKey?.startsWith("day-") == true -> {
                    val dayKey = firstVisibleKey.removePrefix("day-")
                    monthGroups.firstOrNull { m -> m.days.any { it.key == dayKey } }?.key
                }
                else -> monthGroups.firstOrNull()?.key
            }
        }
    }

    fun saveRecentSearch(value: String) {
        recentSearches = commitRecentSearch(recentSearches, value)
        preferences.edit().putString(historyKey, recentSearches.joinToString("\n")).apply()
    }

    fun exitSearch() {
        if (query.isNotBlank() && filtered.isNotEmpty()) saveRecentSearch(query)
        pendingSearchRestore = preSearchAnchor
        skipNextArchiveScroll = true
        query = ""
        searchMode = false
        focusManager.clearFocus()
        keyboard?.hide()
    }

    fun handleSearchBack() {
        if (imeVisible) keyboard?.hide() else exitSearch()
    }

    fun requestMonthJump(targetKey: String) {
        monthPickerAnchorKey = null
        val required = resolveRequiredVisibleMonthCount(monthGroups, visibleMonthCount, targetKey) ?: return
        if (required > visibleMonthCount) {
            visibleMonthCount = required
        }
        pendingMonthJumpKey = targetKey
    }

    fun openScopedCalendar(month: MyCatchesMonthGroup) {
        val now = Calendar.getInstance()
        val (year, monthNumber) = parseYearMonth(month.key, now)
        val anchorDay = month.days.firstOrNull()?.key
        val scope = MyCatchesCalendarScope(
            year = year,
            month = monthNumber,
            filteredIds = filtered.mapTo(linkedSetOf()) { it.id },
            isFiltered = filter.isActive || query.isNotBlank(),
            anchorDayKey = anchorDay,
            anchorMonthKey = month.key,
        )
        onOpenCalendar?.let { open ->
            calendarReturn.pending = filter to preSearchAnchor
            open(scope)
        }
    }

    fun openFilterSheet(initialFocus: FilterDimension? = null, trigger: FocusRequester? = null) {
        summaryEntry = trigger
        focusManager.clearFocus()
        keyboard?.hide()
        monthPickerAnchorKey = null
        val opened = FilterSessionReducer.openSheet(
            applied = filter,
            index = filterIndex,
            initialFocus = initialFocus,
        )
        filterSession = when (initialFocus) {
            FilterDimension.SPECIES -> FilterSessionReducer.openSpeciesEditor(opened)
            FilterDimension.TIME -> if (filter.timeRange == CatchTimeRange.Custom) {
                FilterSessionReducer.openDateEditor(opened, todayIso)
            } else {
                opened
            }
            FilterDimension.LENGTH -> if (filter.customLengthMinCm != null || filter.customLengthMaxCm != null) {
                FilterSessionReducer.openMeasureEditor(opened, MeasureDimension.LENGTH)
            } else {
                opened
            }
            FilterDimension.WEIGHT -> if (filter.customWeightMinKg != null || filter.customWeightMaxKg != null) {
                FilterSessionReducer.openMeasureEditor(opened, MeasureDimension.WEIGHT)
            } else {
                opened
            }
            else -> opened
        }
    }

    BackHandler(enabled = monthPickerAnchorKey != null || filterSession.isOpen || searchMode) {
        when {
            monthPickerAnchorKey != null -> monthPickerAnchorKey = null
            filterSession.isOpen && imeVisible -> keyboard?.hide()
            filterSession.isOpen -> filterSession = FilterSessionReducer.navigateBack(filterSession)
            searchMode -> handleSearchBack()
        }
    }

    LaunchedEffect(searchMode) {
        if (resumingSearch) {
            resumingSearch = false
            return@LaunchedEffect
        }
        if (searchMode) {
            val firstInfo = listState.layoutInfo.visibleItemsInfo.firstOrNull { it.index == listState.firstVisibleItemIndex }
            preSearchAnchor = SavedScrollAnchor(
                key = firstInfo?.key as? String,
                index = listState.firstVisibleItemIndex,
                offset = listState.firstVisibleItemScrollOffset,
            )
            listState.scrollToItem(0)
            focusRequester.requestFocus()
            keyboard?.show()
        }
    }
    LaunchedEffect(query) {
        if (resumingList) {
            // Let rememberLazyListState restore its saved item and pixel offset.
            resumingList = false
            return@LaunchedEffect
        }
        monthPickerAnchorKey = null
        if (skipNextArchiveScroll) {
            skipNextArchiveScroll = false
        } else {
            listState.scrollToItem(0)
        }
    }
    LaunchedEffect(monthGroups.size, visibleMonthCount, applying) {
        if (visibleMonthCount < monthGroups.size) {
            snapshotFlow { listState.layoutInfo.visibleItemsInfo.any { it.key == "load-older-months" } }
                .collect { reachedHistoryBoundary ->
                    if (!applying && reachedHistoryBoundary && visibleMonthCount < monthGroups.size) {
                        visibleMonthCount = (visibleMonthCount + 3).coerceAtMost(monthGroups.size)
                    }
                }
        }
    }
    LaunchedEffect(pendingSearchRestore, visibleMonthGroups, leadingKeys) {
        val anchor = pendingSearchRestore ?: return@LaunchedEffect
        val orderedKeys = buildArchiveListItemKeys(leadingKeys, visibleMonthGroups)
        val targetIndex = resolveRestoreScrollIndex(orderedKeys, anchor.key, anchor.index)
        listState.scrollToItem(targetIndex, anchor.offset.coerceAtLeast(0))
        pendingSearchRestore = null
    }
    LaunchedEffect(pendingMonthJumpKey, visibleMonthGroups, leadingKeys) {
        val targetKey = pendingMonthJumpKey ?: return@LaunchedEffect
        val index = resolveScrollIndexForMonthKey(
            leadingItemCount = leadingKeys.size,
            visibleMonthGroups = visibleMonthGroups,
            targetMonthKey = targetKey,
        )
        if (index != null) {
            listState.scrollToItem(index, 0)
            pendingMonthJumpKey = null
        }
    }

    var panelMounted by remember { mutableStateOf(false) }
    val blocked = panelMounted || filterSession.isOpen
    val returning = remember { mutableStateOf(calendarReturn.row) }
    val rowY = remember { androidx.compose.runtime.mutableStateMapOf<String, Float>() }
    LaunchedEffect(monthGroups, loading, error, leadingKeys, visibleMonthCount, expandedDays) {
        val anchor = returning.value ?: return@LaunchedEffect
        if (loading || !error.isNullOrBlank()) return@LaunchedEffect
        val target = restoreRecord(monthGroups.flatMap { it.days }, anchor.id, anchor.day)
        if (target != null) {
            val month = monthGroups.indexOfFirst { m -> m.days.any { it.key == target.first } }
            if (month >= visibleMonthCount) {
                visibleMonthCount = month + 1
                return@LaunchedEffect
            }
            if (target.second >= 5 && target.first !in expandedDays) {
                expandedDays = expandedDays + target.first
                return@LaunchedEffect
            }
            val index = buildArchiveListItemKeys(leadingKeys, visibleMonthGroups).indexOf("day-${target.first}")
            if (index >= 0) {
                listState.scrollToItem(index)
                if (filtered.any { it.id == anchor.id }) {
                    androidx.compose.runtime.withFrameNanos { }
                    val y = snapshotFlow { rowY[anchor.id] }.first { it != null }
                    if (y != null) listState.scrollBy(y - anchor.y)
                }
            }
        }
        returning.value = null
        calendarReturn.row = null
    }
    LaunchedEffect(applying, monthGroups, leadingKeys, loading, error) {
        if (!applying || loading || !error.isNullOrBlank()) return@LaunchedEffect
        val first = monthGroups.firstOrNull()
        if (first != null) {
            val index = resolveScrollIndexForMonthKey(leadingKeys.size, visibleMonthGroups, first.key)
                ?: return@LaunchedEffect
            if (animationsEnabled) reveal.snapTo(0.5f)
            listState.scrollToItem(index)
            reveal.animateTo(1f, tween(if (animationsEnabled) 200 else 0))
        } else reveal.snapTo(1f)
        applying = false
    }
    LaunchedEffect(blocked) { if (blocked) focusManager.clearFocus() }
    Box(Modifier.fillMaxSize()) {
        if (clearedFeedback) RfNotice(143, { clearedFeedback=false },
            Modifier.align(Alignment.BottomCenter).padding(bottom=84.dp).zIndex(5f))

        AquaGlassStaticArchiveBackdrop()

        Column(Modifier.fillMaxSize().then(if (blocked) Modifier.clearAndSetSemantics {} else Modifier)) {
            Box(
                Modifier.fillMaxWidth()
                    .padding(top = safeInsets.calculateTopPadding() + 6.dp, start = 12.dp, end = 12.dp),
            ) {
                if (searchMode) {
                    SearchHeader(
                        query = query,
                        focusRequester = focusRequester,
                        onQueryChange = { query = it },
                        onClearQuery = { query = "" },
                        onBack = ::handleSearchBack,
                        onCancel = ::exitSearch,
                        filterEntry = filterEntry,
                        onFilter = { openFilterSheet() },
                    )
                } else {
                    MainHeader(
                        onBack = onBack,
                        activeFilterCount = activeFilterCount,
                        onSearch = { searchMode = true },
                        filterEntry = filterEntry,
                        onFilter = { openFilterSheet() },
                    )
                }
            }

            // Frozen 06_Applied summary row placed OUTSIDE LazyColumn so scroll offset never jumps
            AppliedSummary(
                chips = summaryChips,
                animationsEnabled = animationsEnabled,
                onChipClick = { dim, trigger -> openFilterSheet(dim, trigger) },
                onRemoveDimension = { dim -> filter = FilterIndex.clearDimension(filter, dim) },
                onOverflowClick = { openFilterSheet(trigger = it) },
                onClearAll = { filter = filter.cleared(); clearedFeedback = true },
            )

            val occlusionFadePx = with(density) { 82.dp.toPx() }.coerceAtLeast(1f)
            BoxWithConstraints(modifier = Modifier.weight(1f).fillMaxWidth()) {
                val railMetrics = remember(maxWidth, density.fontScale) {
                    resolveMyCatchesRailMetrics(maxWidth.value, density.fontScale)
                }

                LazyColumn(
                    state = listState,
                    userScrollEnabled = !blocked,
                    modifier = Modifier.fillMaxSize().graphicsLayer { alpha = reveal.value }.testTag("my_catches_timeline"),
                    contentPadding = PaddingValues(
                        start = 0.dp,
                        end = 0.dp,
                        top = 4.dp,
                        bottom = safeInsets.calculateBottomPadding() + 20.dp,
                    ),
                    verticalArrangement = Arrangement.spacedBy(0.dp),
                ) {
                    if (showRecentSearches) {
                        item(key = "recent-searches") {
                            Box(Modifier.padding(horizontal = 20.dp, vertical = 4.dp)) {
                                RecentSearches(
                                    queries = recentSearches,
                                    onChoose = { query = it },
                                    onClear = {
                                        recentSearches = emptyList()
                                        preferences.edit().remove(historyKey).apply()
                                    },
                                )
                            }
                        }
                    }

                    if (searchMode && query.isNotBlank()) {
                        item(key = "search-count") {
                            Text(
                                "${filtered.size} 次鱼获",
                                color = R3SecondaryInk,
                                fontSize = 14.sp,
                                modifier = Modifier.padding(horizontal = 20.dp, vertical = 4.dp),
                            )
                        }
                    }

                    if (loading) {
                        item(key = "loading") {
                            Box(Modifier.padding(horizontal = 20.dp, vertical = 8.dp)) { ArchiveLoading() }
                        }
                    } else if (!error.isNullOrBlank()) {
                        item(key = "error") {
                            Box(Modifier.padding(horizontal = 20.dp, vertical = 8.dp)) { ArchiveError(onRetry) }
                        }
                    } else when (emptyState) {
                        MyCatchesEmptyState.Archive -> item(key = "archive-empty") {
                            Box(Modifier.padding(horizontal = 20.dp)) { ArchiveEmpty(onFirstPhoto) }
                        }
                        MyCatchesEmptyState.Search -> item(key = "search-empty") {
                            Box(Modifier.padding(horizontal = 20.dp, vertical = 12.dp)) {
                                SearchEmpty(onClear = { query = "" })
                            }
                        }
                        MyCatchesEmptyState.Filter -> item(key = "filter-empty") {
                            Box(Modifier.padding(horizontal = 20.dp, vertical = 12.dp)) {
                                FilterEmpty(
                                    onClear = { filter = filter.cleared(); clearedFeedback = true },
                                    onModify = { openFilterSheet() },
                                )
                            }
                        }
                        MyCatchesEmptyState.None -> {
                            visibleMonthGroups.forEachIndexed { monthIndex, month ->
                                val isLastVisibleMonth = monthIndex == visibleMonthGroups.lastIndex &&
                                    visibleMonthCount >= monthGroups.size
                                val headerKey = "month-${month.key}"
                                stickyHeader(key = headerKey) {
                                    val pinnedMistAlpha by remember(headerKey, occlusionFadePx) {
                                        derivedStateOf {
                                            val visible = listState.layoutInfo.visibleItemsInfo
                                            val headerIdx = visible.indexOfFirst { it.key == headerKey }
                                            if (headerIdx < 0) return@derivedStateOf 0f
                                            val headerItem = visible[headerIdx]
                                            val nextItem = visible.getOrNull(headerIdx + 1) ?: return@derivedStateOf 0f
                                            val isPinnedAtTop = headerItem.offset <= 1
                                            if (!isPinnedAtTop) return@derivedStateOf 0f
                                            val overlapPx = (headerItem.offset + headerItem.size) - nextItem.offset
                                            (overlapPx / occlusionFadePx).coerceIn(0f, 1f)
                                        }
                                    }
                                    MonthHeader(
                                        month = month,
                                        allMonthGroups = monthGroups,
                                        activeMonthKey = currentTopMonthKey ?: month.key,
                                        metrics = railMetrics,
                                        pinnedMistAlpha = pinnedMistAlpha,
                                        pickerExpanded = monthPickerAnchorKey == month.key,
                                        onTogglePicker = {
                                            monthPickerAnchorKey = if (monthPickerAnchorKey == month.key) null else month.key
                                        },
                                        onDismissPicker = { monthPickerAnchorKey = null },
                                        onSelectMonth = ::requestMonthJump,
                                        oldestFirst = oldestFirst,
                                        onReverseOrder = {
                                            oldestFirst = !oldestFirst
                                            view.performHapticFeedback(HapticFeedbackConstants.CLOCK_TICK)
                                        },
                                        showCalendarAction = onOpenCalendar != null,
                                        onOpenCalendar = { openScopedCalendar(month) },
                                    )
                                }
                                month.days.forEachIndexed { dayIndex, day ->
                                    val isExpanded = day.key in expandedDays
                                    val collapsed = day.catches.size > 5
                                    val visibleRecords = if (collapsed && !isExpanded) day.catches.take(5) else day.catches
                                    val isLastDay = isLastVisibleMonth && dayIndex == month.days.lastIndex
                                    item(key = "day-${day.key}") {
                                        DayTimelineGroup(
                                            modifier = if (animationsEnabled) Modifier.animateItem(
                                                fadeInSpec = tween(250),
                                                placementSpec = tween(320),
                                                fadeOutSpec = tween(145),
                                            ) else Modifier,
                                            day = day,
                                            records = visibleRecords,
                                            owner = calendarOwner,
                                            liveRows = liveRows,
                                            animateRows = animationsEnabled,
                                            growthMarks = growthMarks,
                                            compositionStore = compositionStore,
                                            accessToken = accessToken,
                                            resolveImageUrl = resolveImageUrl,
                                            metrics = railMetrics,
                                            isLastInTimeline = isLastDay,
                                            foldCount = day.catches.size.takeIf { collapsed },
                                            expanded = isExpanded,
                                            opensDayDetail = day.catches.size > 10,
                                            onRowPosition = { id, y -> if (id == returning.value?.id) rowY[id] = y },
                                            onRecordClick = { record, y ->
                                                calendarReturn.row = RowReturn(record.id, day.key, y)
                                                if (query.isNotBlank()) saveRecentSearch(query)
                                                onCatch(record.id)
                                            },
                                            onFoldClick = {
                                                when {
                                                    day.catches.size > 10 -> onDayDetail(day)
                                                    isExpanded -> expandedDays = expandedDays - day.key
                                                    else -> expandedDays = expandedDays + day.key
                                                }
                                            },
                                        )
                                    }
                                }
                            }
                            if (visibleMonthCount < monthGroups.size) {
                                item(key = "load-older-months") { Spacer(Modifier.height(1.dp)) }
                            }
                        }
                    }
                }
            }
        }

        // Unified R4 Aqua Glass Filter Bottom Sheet
        FilterSheetHost(
            session = filterSession,
            onMounted = {
                panelMounted = it
                if (!it) {
                    val restoredFocus = summaryEntry?.let { source -> runCatching { source.requestFocus() }.isSuccess }
                    if (restoredFocus != true) filterEntry.requestFocus()
                    summaryEntry = null
                }
            },
            previewUnavailable = when {
                loading -> "加载中"
                !error.isNullOrBlank() -> "加载失败"
                draft.timeRange == CatchTimeRange.Custom &&
                    (draft.customStartDate == null || draft.customEndDate == null || draft.customEndDate > todayIso) ->
                    "请调整筛选条件"
                else -> "正在计算"
            },
            index = filterIndex,
            previewCount = draftPreviewCount,
            todayIso = todayIso,
            timeZone = timeZone,
            animationsEnabled = animationsEnabled,
            onDismiss = {
                keyboard?.hide()
                filterSession = FilterSessionReducer.closeSheet(filterSession)
            },
            onResetDraft = {
                filterSession = FilterSessionReducer.resetDraft(filterSession)
            },
            onApplyDraft = apply@{
                if (!filterSession.isOpen || draft != filterSession.draft) return@apply
                val now = nowMillis()
                val fresh = filterIndex.copy(nowMillis = now)
                clock = now
                if (TimeZone.getDefault().id != timeZone.id ||
                    todayIso != epochMillisToIsoDate(now, timeZone) ||
                    !confirmation.accept(fresh.preview(query, filterSession.draft, loading, !error.isNullOrBlank()))
                ) return@apply
                keyboard?.hide()
                val nextFilter = filterSession.draft
                filterSession = FilterSessionReducer.closeSheet(filterSession)
                restartArchive(filter, nextFilter)?.let { initialMonths ->
                    pendingMonthJumpKey = null
                    pendingSearchRestore = null
                    visibleMonthCount = initialMonths
                    expandedDays = emptyList()
                    applying = true
                    filter = nextFilter
                    view.performHapticFeedback(HapticFeedbackConstants.CLOCK_TICK)
                }
            },
            onToggleQuickSpecies = { key ->
                filterSession = FilterSessionReducer.toggleQuickSpecies(filterSession, key)
            },
            onClearSpecies = {
                filterSession = FilterSessionReducer.clearSpeciesInDraft(filterSession)
            },
            onSelectTimePreset = { range ->
                filterSession = FilterSessionReducer.selectTimePreset(filterSession, range)
            },
            onSelectSizeTab = { tab ->
                filterSession = FilterSessionReducer.selectSizeTab(filterSession, tab)
            },
            onSelectLengthPreset = { range ->
                filterSession = FilterSessionReducer.selectLengthPreset(filterSession, range)
            },
            onSelectWeightPreset = { range ->
                filterSession = FilterSessionReducer.selectWeightPreset(filterSession, range)
            },
            onToggleMark = { mark ->
                filterSession = FilterSessionReducer.toggleMark(filterSession, mark)
            },
            onClearMarks = {
                filterSession = FilterSessionReducer.clearMarksInDraft(filterSession)
            },
            onUpdateSession = { updated ->
                if (filterSession.isOpen) filterSession = updated
            },
        )
    }
}

@Composable
fun MyCatchesDayDetailScreen(
    dayKey: String,
    catches: List<RemoteCatch>,
    resolveImageUrl: (String?) -> String?,
    accessToken: String,
    onCatch: (String) -> Unit,
    onBack: () -> Unit,
    allCatchesForMarks: List<RemoteCatch> = catches,
) {
    val day = remember(catches, dayKey) {
        groupCatchesByMonthAndDay(catches).flatMap { it.days }.firstOrNull { it.key == dayKey }
    }
    val sharedLoc = remember(day) { day?.let { sharedDayLocation(it.catches) } }
    // Compute growth marks against the FULL valid archive dataset so subsets never re-mint FirstSpecies.
    val marks = remember(allCatchesForMarks) { GrowthMarkResolver.resolve(allCatchesForMarks) }
    val context = LocalContext.current
    val compositionStore = remember(context) { CatchCompositionStore(context) }
    val safeInsets = WindowInsets.safeDrawing.asPaddingValues()
    Box(Modifier.fillMaxSize()) {
        AquaGlassStaticArchiveBackdrop()
        val fontScale = LocalDensity.current.fontScale
        BoxWithConstraints(Modifier.fillMaxSize()) {
            val metrics = remember(maxWidth, fontScale) {
                resolveMyCatchesRailMetrics(maxWidth.value, fontScale)
            }
            LazyColumn(
                modifier = Modifier.fillMaxSize(),
                contentPadding = PaddingValues(
                    start = metrics.cardEndInset,
                    end = metrics.cardEndInset,
                    top = safeInsets.calculateTopPadding() + 8.dp,
                    bottom = safeInsets.calculateBottomPadding() + 24.dp,
                ),
                verticalArrangement = Arrangement.spacedBy(9.dp),
            ) {
                item(key = "day-detail-header") {
                    Row(
                        Modifier.fillMaxWidth().heightIn(min = 56.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        YuJianBackAction(onClick = onBack)
                        Column(Modifier.weight(1f)) {
                            Text(
                                day?.label ?: "鱼获详情",
                                color = R3HeadlineInk,
                                fontSize = 21.sp,
                                fontWeight = FontWeight.SemiBold,
                            )
                            day?.let {
                                Text(
                                    it.summary,
                                    color = R3SecondaryInk,
                                    fontSize = 14.sp,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                )
                            }
                        }
                    }
                }
                if (day == null) {
                    item(key = "day-detail-empty") {
                        Text(
                            "该日期暂无鱼获",
                            color = R3SecondaryInk,
                            fontSize = 14.sp,
                            modifier = Modifier.padding(horizontal = 8.dp),
                        )
                    }
                } else {
                    items(day.catches, key = { "detail-${it.id}" }) { record ->
                        val imageUrl = resolveImageUrl(record.imageUrl)
                        val hint = remember(record.id, imageUrl, record.compositionHint) {
                            record.compositionHint ?: compositionStore.hintFor(record.clientRecordId ?: record.id, imageUrl)
                        }
                        YuJianFishRecordRowCard(
                            photoModifier = LocalArchivePhotoModifier.current(record),
                            record = record,
                            presentation = record.toFishRecordPresentation(
                                imageUrl = imageUrl,
                                annotations = listOfNotNull(
                                    marks[record.id].orEmpty().rowGrowthMark()?.let(FilterAssets::toArchiveR4Badge),
                                ),
                            ),
                            accessToken = accessToken,
                            onClick = { onCatch(record.id) },
                            archiveR3Style = true,
                            thumbnailWidth = metrics.photoWidth,
                            thumbnailHeight = metrics.photoHeight,
                            isCompactLayout = metrics.isCompact,
                            nameFontSizeSp = metrics.nameFontSizeSp,
                            measureFontSizeSp = metrics.measureFontSizeSp,
                            unitFontSizeSp = metrics.unitFontSizeSp,
                            hideDate = true,
                            sharedDayLocation = sharedLoc,
                            timeFallbackLabel = trustedCatchTimeLabel(record),
                            fishBoundingBox = remember(hint) { hint?.toFishPhotoBoundingBox() },
                            fishSubjectAmbiguous = hint?.ambiguous == true,
                            cacheIdentity = "${record.id}:${imageUrl.orEmpty()}",
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun MainHeader(
    onBack: () -> Unit,
    activeFilterCount: Int,
    filterEntry: FocusRequester,
    onSearch: () -> Unit,
    onFilter: () -> Unit,
) {
    YuJianPinnedCenterTitleTopBar(
        title = "我的鱼获",
        onBack = onBack,
        statusBarInset = false,
        titleStyle = YuJianTypography.sectionTitle.copy(
            fontSize = 21.sp,
            fontWeight = FontWeight.SemiBold,
            color = R3HeadlineInk,
        ),
        actions = {
            YuJianIconAction(
                icon = Icons.Rounded.Search,
                contentDescription = "搜索鱼获",
                onClick = onSearch,
                family = YuJianIconActionFamily.UTILITY,
            )
            Box(Modifier.size(48.dp), contentAlignment = Alignment.Center) {
                YuJianIconAction(
                    icon = Icons.Rounded.FilterList,
                    modifier = Modifier.focusRequester(filterEntry),
                    contentDescription = if (activeFilterCount > 0) "筛选，已启用${activeFilterCount}项" else "筛选",
                    onClick = onFilter,
                    family = YuJianIconActionFamily.UTILITY,
                )
                if (activeFilterCount > 0) {
                    Box(
                        modifier = Modifier
                            .align(Alignment.TopEnd)
                            .padding(top = 5.dp, end = 4.dp)
                            .size(18.dp)
                            .clip(CircleShape)
                            .background(R4Tokens.ActiveMid)
                            .border(1.dp, Color.White.copy(alpha = 0.85f), CircleShape)
                            .testTag("mc4_badge"),
                        contentAlignment = Alignment.Center,
                    ) {
                        Text(
                            text = activeFilterCount.toString(),
                            color = Color.White,
                            fontSize = 10.sp,
                            fontWeight = FontWeight.Bold,
                            maxLines = 1,
                        )
                    }
                }
            }
        },
    )
}

// Retain only IDs for the short exit. Deleted and other-account data never enter the overlay.
internal fun <T> timelineSlots(target: List<T>, previous: List<T>, live: Set<T>): List<T> {
    if (previous == target) return target
    val combined = target.toMutableList()
    previous.forEachIndexed { index, id ->
        if (id in live && id !in target) combined.add(index.coerceAtMost(combined.size), id)
    }
    return combined
}

@Composable
private fun DayTimelineGroup(
    day: MyCatchesDayGroup,
    records: List<RemoteCatch>,
    owner: String,
    liveRows: Map<String, RemoteCatch>,
    animateRows: Boolean,
    growthMarks: Map<String, List<GrowthMark>>,
    compositionStore: CatchCompositionStore,
    accessToken: String,
    resolveImageUrl: (String?) -> String?,
    metrics: MyCatchesRailMetrics,
    isLastInTimeline: Boolean,
    foldCount: Int?,
    expanded: Boolean,
    opensDayDetail: Boolean,
    onRecordClick: (RemoteCatch, Float) -> Unit,
    onRowPosition: (String, Float) -> Unit,
    onFoldClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val sharedLoc = remember(day.key, day.catches) { sharedDayLocation(day.catches) }
    var summaryCenterYPx by remember { mutableFloatStateOf(0f) }
    val bottomGapDp = if (isLastInTimeline) 4.dp else 20.dp

    Box(
        modifier.fillMaxWidth()
            .drawBehind {
                val axisX = metrics.railCenterX.toPx()
                val axisY = if (summaryCenterYPx > 0f) summaryCenterYPx else 15.dp.toPx()
                val lineEndY = if (isLastInTimeline) {
                    (size.height - bottomGapDp.toPx()).coerceAtLeast(axisY)
                } else {
                    size.height
                }
                if (lineEndY > axisY) {
                    drawLine(
                        color = R3RailColor,
                        start = Offset(axisX, axisY),
                        end = Offset(axisX, lineEndY),
                        strokeWidth = 1.dp.toPx(),
                    )
                }
                // Warm gold node (8dp diameter) + 2dp crisp white ring
                drawCircle(Color.White.copy(alpha = 0.96f), radius = 6.dp.toPx(), center = Offset(axisX, axisY))
                drawCircle(R3NodeGold, radius = 4.dp.toPx(), center = Offset(axisX, axisY))
            }
            .padding(bottom = bottomGapDp),
    ) {
        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.Top) {
            DateRail(
                day = day,
                modifier = Modifier
                    .padding(start = metrics.dateStartPadding)
                    .width(metrics.dateColumnWidth),
            )
            Spacer(Modifier.width(metrics.dateToCardGap))
            Column(
                modifier = Modifier
                    .weight(1f)
                    .padding(end = metrics.cardEndInset),
            ) {
                DaySummaryRow(
                    day = day,
                    sharedLocation = sharedLoc,
                    modifier = Modifier.onSizeChanged { size ->
                        if (size.height > 0) summaryCenterYPx = size.height / 2f
                    },
                )
                key(owner, day.key) {
                    val target = records.map { it.id }
                    var previous by remember { mutableStateOf(target) }
                    val slots = if (animateRows) timelineSlots(target, previous, liveRows.keys) else target
                    LaunchedEffect(target, animateRows) {
                        if (previous != target && animateRows) {
                            previous = slots
                            kotlinx.coroutines.delay(320)
                        }
                        previous = target
                    }
                    slots.forEach { id ->
                        val record = liveRows[id] ?: return@forEach
                        if (id !in target && com.yujian.ai.ui.mycatches.resolveCatchTimestamp(record).dayKey != day.key) return@forEach
                        key(id) {
                            val present = id in target
                            val visibility = remember(animateRows) {
                                MutableTransitionState(!animateRows || id in previous)
                            }
                            visibility.targetState = present
                            AnimatedVisibility(
                                visibleState = visibility,
                                enter = fadeIn(tween(250)) + expandVertically(tween(320), Alignment.Top),
                                exit = fadeOut(tween(145)) + shrinkVertically(tween(320), Alignment.Top),
                            ) {
                                val position = remember { mutableFloatStateOf(0f) }
                                Box(Modifier.onGloballyPositioned {
                                    position.floatValue = it.positionInRoot().y
                                    onRowPosition(id, position.floatValue)
                                }.padding(top = 9.dp)) {
                                    val annotation = growthMarks[record.id].orEmpty().rowGrowthMark()?.let(FilterAssets::toArchiveR4Badge)
                                    val imageUrl = resolveImageUrl(record.imageUrl)
                                    val hint = remember(record.id, imageUrl, record.compositionHint) {
                                        record.compositionHint ?: compositionStore.hintFor(record.clientRecordId ?: record.id, imageUrl)
                                    }
                                    YuJianFishRecordRowCard(
                                        photoModifier = if (present) LocalArchivePhotoModifier.current(record) else Modifier,
                                        record = record,
                                        presentation = record.toFishRecordPresentation(
                                            imageUrl = imageUrl,
                                            annotations = listOfNotNull(annotation),
                                        ),
                                        accessToken = accessToken,
                                        onClick = { if (present) onRecordClick(record, position.floatValue) },
                                        archiveR3Style = true,
                                        thumbnailWidth = metrics.photoWidth,
                                        thumbnailHeight = metrics.photoHeight,
                                        isCompactLayout = metrics.isCompact,
                                        nameFontSizeSp = metrics.nameFontSizeSp,
                                        measureFontSizeSp = metrics.measureFontSizeSp,
                                        unitFontSizeSp = metrics.unitFontSizeSp,
                                        hideDate = true,
                                        sharedDayLocation = sharedLoc,
                                        timeFallbackLabel = trustedCatchTimeLabel(record),
                                        fishBoundingBox = remember(hint) { hint?.toFishPhotoBoundingBox() },
                                        fishSubjectAmbiguous = hint?.ambiguous == true,
                                        cacheIdentity = "${record.id}:${imageUrl.orEmpty()}",
                                    )
                                }
                            }
                        }
                    }
                }
                if (foldCount != null) {
                    Spacer(Modifier.height(9.dp))
                    DayFoldAction(
                        count = foldCount,
                        expanded = expanded,
                        opensDayDetail = opensDayDetail,
                        onClick = onFoldClick,
                    )
                }
            }
        }
    }
}

@Composable
private fun DateRail(day: MyCatchesDayGroup, modifier: Modifier = Modifier) {
    val display = remember(day.key, day.catches) { resolveDayRailDate(day) }
    Column(
        modifier = modifier
            .padding(top = 2.dp)
            .semantics(mergeDescendants = true) {
                contentDescription = display.accessibilityLabel
            },
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Text(
            text = display.dayText,
            color = R3HeadlineInk,
            fontSize = 29.sp,
            lineHeight = 31.sp,
            fontWeight = FontWeight.SemiBold,
            maxLines = 1,
        )
        display.weekdayText?.let { weekday ->
            Text(
                text = weekday,
                color = R3SecondaryInk,
                fontSize = 14.sp,
                lineHeight = 14.sp,
                maxLines = 1,
            )
        }
    }
}

@Composable
private fun DaySummaryRow(
    day: MyCatchesDayGroup,
    sharedLocation: String?,
    modifier: Modifier = Modifier,
) {
    Row(
        modifier.fillMaxWidth().heightIn(min = 30.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(4.dp),
    ) {
        if (sharedLocation != null) {
            Icon(
                Icons.Rounded.LocationOn,
                contentDescription = null,
                tint = R3SecondaryInk.copy(alpha = 0.80f),
                modifier = Modifier.size(14.dp),
            )
            Text(
                sharedLocation,
                color = R3HeadlineInk,
                fontSize = 14.sp,
                fontWeight = FontWeight.Medium,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.weight(1f, fill = false),
            )
            Text("·", color = R3SecondaryInk.copy(alpha = 0.72f), fontSize = 14.sp)
        }
        Text(
            "${day.catches.size} 条鱼获 · ${daySpeciesCount(day.catches)} 种鱼",
            color = R3SecondaryInk,
            fontSize = 14.sp,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
        )
    }
}

@Composable
private fun SearchHeader(
    filterEntry: FocusRequester,
    onFilter: () -> Unit,
    query: String,
    focusRequester: FocusRequester,
    onQueryChange: (String) -> Unit,
    onClearQuery: () -> Unit,
    onBack: () -> Unit,
    onCancel: () -> Unit,
) {
    Row(
        Modifier.fillMaxWidth().heightIn(min = 56.dp).padding(horizontal = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        YuJianBackAction(onClick = onBack)
        SearchField(
            value = query,
            onValueChange = onQueryChange,
            onClear = onClearQuery,
            modifier = Modifier.weight(1f),
            focusRequester = focusRequester,
        )
        YuJianIconAction(Icons.Rounded.FilterList, "筛选", onFilter, Modifier.focusRequester(filterEntry))
        YuJianTextAction(text = "取消", onClick = onCancel)
    }
}

@Composable
private fun SearchField(
    value: String,
    onValueChange: (String) -> Unit,
    onClear: () -> Unit,
    modifier: Modifier = Modifier,
    focusRequester: FocusRequester,
) {
    var focused by remember { mutableStateOf(false) }
    Row(
        modifier = modifier
            .height(44.dp)
            .clip(RoundedCornerShape(14.dp))
            .background(Color.White.copy(alpha = 0.80f))
            .border(1.dp, if (focused) WaterTeal.copy(alpha = 0.26f) else Hairline, RoundedCornerShape(14.dp))
            .padding(horizontal = 10.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Icon(Icons.Rounded.Search, contentDescription = null, tint = DeepInk.copy(alpha = 0.72f), modifier = Modifier.size(19.dp))
        Spacer(Modifier.width(7.dp))
        Box(Modifier.weight(1f), contentAlignment = Alignment.CenterStart) {
            if (value.isEmpty()) Text("搜索鱼种、地点或日期", color = MutedInk, fontSize = 14.sp, maxLines = 1)
            BasicTextField(
                value = value,
                onValueChange = onValueChange,
                singleLine = true,
                textStyle = TextStyle(color = DeepInk, fontSize = 15.sp),
                modifier = Modifier.fillMaxWidth()
                    .focusRequester(focusRequester)
                    .onFocusChanged { focused = it.isFocused },
            )
        }
        if (value.isNotEmpty()) {
            YuJianIconAction(
                icon = Icons.Rounded.Close,
                contentDescription = "清除搜索",
                onClick = onClear,
                family = YuJianIconActionFamily.CONTEXT,
            )
        }
    }
}

@Composable
private fun RecentSearches(queries: List<String>, onChoose: (String) -> Unit, onClear: () -> Unit) {
    Column(Modifier.fillMaxWidth().padding(top = 4.dp, bottom = 2.dp)) {
        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
            Text("最近搜索", color = DeepInk, fontSize = 14.sp, fontWeight = FontWeight.Medium, modifier = Modifier.weight(1f))
            if (queries.isNotEmpty()) {
                YuJianTextAction(
                    text = "清空",
                    onClick = onClear,
                    role = YuJianTextActionRole.MUTED,
                )
            }
        }
        if (queries.isEmpty()) {
            Text("搜索记录会显示在这里", color = MutedInk, fontSize = 14.sp, modifier = Modifier.padding(top = 4.dp))
        } else {
            Row(Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                queries.forEach { query ->
                    FilterChip(
                        selected = false,
                        onClick = { onChoose(query) },
                        label = { Text(query, maxLines = 1) },
                        colors = FilterChipDefaults.filterChipColors(containerColor = Color.White.copy(alpha = 0.66f)),
                    )
                }
            }
        }
    }
}

@Composable
private fun MonthHeader(
    month: MyCatchesMonthGroup,
    allMonthGroups: List<MyCatchesMonthGroup>,
    activeMonthKey: String,
    metrics: MyCatchesRailMetrics,
    pinnedMistAlpha: Float,
    pickerExpanded: Boolean,
    onTogglePicker: () -> Unit,
    onDismissPicker: () -> Unit,
    onSelectMonth: (String) -> Unit,
    oldestFirst: Boolean,
    onReverseOrder: () -> Unit,
    showCalendarAction: Boolean,
    onOpenCalendar: () -> Unit,
) {
    val canJump = allMonthGroups.isNotEmpty()
    val yearSections = remember(allMonthGroups) { groupMonthsByYearDescending(allMonthGroups) }
    val startPad = if (metrics.isCompact) 14.dp else 22.dp

    Row(
        modifier = Modifier
            .fillMaxWidth()
            .heightIn(min = 52.dp)
            .then(
                if (pinnedMistAlpha > 0.01f) {
                    Modifier.background(
                        Brush.verticalGradient(
                            0.0f to R4PinnedMistTop.copy(alpha = R4PinnedMistTop.alpha * pinnedMistAlpha),
                            0.72f to R4PinnedMistMid.copy(alpha = R4PinnedMistMid.alpha * pinnedMistAlpha),
                            1.0f to Color.Transparent,
                        ),
                    )
                } else {
                    Modifier
                },
            )
            .padding(start = startPad, end = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Box(Modifier.weight(1f)) {
            Row(
                modifier = Modifier
                    .heightIn(min = 48.dp)
                    .widthIn(min = 48.dp)
                    .clip(RoundedCornerShape(12.dp))
                    .then(
                        if (canJump) {
                            Modifier.clickable(role = Role.Button, onClick = onTogglePicker)
                        } else {
                            Modifier
                        },
                    )
                    .padding(horizontal = 4.dp)
                    .testTag("month_picker_button_${month.key}"),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(2.dp),
            ) {
                Text(
                    text = month.label,
                    color = R3HeadlineInk,
                    fontSize = 21.sp,
                    fontWeight = FontWeight.SemiBold,
                    maxLines = 1,
                )
                if (canJump) {
                    Icon(
                        imageVector = Icons.Rounded.KeyboardArrowDown,
                        contentDescription = "选择月份",
                        tint = R3HeadlineInk.copy(alpha = 0.78f),
                        modifier = Modifier.size(20.dp),
                    )
                }
            }
            DropdownMenu(
                expanded = pickerExpanded,
                onDismissRequest = onDismissPicker,
                modifier = Modifier
                    .widthIn(min = 180.dp)
                    .background(Color(0xF5F6FFFF)),
            ) {
                yearSections.forEach { section ->
                    section.yearLabel?.let { yearLabel ->
                        Text(
                            text = yearLabel,
                            color = R3SecondaryInk.copy(alpha = 0.78f),
                            fontSize = 11.sp,
                            fontWeight = FontWeight.SemiBold,
                            modifier = Modifier.padding(horizontal = 16.dp, vertical = 4.dp),
                        )
                    }
                    section.months.forEach { candidate ->
                        val isCurrent = candidate.key == activeMonthKey
                        DropdownMenuItem(
                            text = {
                                Row(
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                                ) {
                                    Text(
                                        text = candidate.label,
                                        color = R3HeadlineInk,
                                        fontWeight = if (isCurrent) FontWeight.SemiBold else FontWeight.Normal,
                                        modifier = Modifier.weight(1f),
                                    )
                                    val count = candidate.days.sumOf { it.catches.size }
                                    Text(
                                        text = "${count}条",
                                        color = R3SecondaryInk.copy(alpha = 0.75f),
                                        fontSize = 14.sp,
                                    )
                                    if (isCurrent) {
                                        Icon(
                                            imageVector = Icons.Rounded.Check,
                                            contentDescription = "当前月份",
                                            tint = R3HeadlineInk,
                                            modifier = Modifier.size(16.dp),
                                        )
                                    }
                                }
                            },
                            onClick = { onSelectMonth(candidate.key) },
                        )
                    }
                }
            }
        }
        YuJianIconAction(
            icon = Icons.Rounded.SwapVert,
            contentDescription = if (oldestFirst) "当前从早到晚，切换为从晚到早" else "当前从晚到早，切换为从早到晚",
            onClick = onReverseOrder,
            family = YuJianIconActionFamily.UTILITY,
            modifier = Modifier.testTag("archive_order_${month.key}"),
        )
        if (showCalendarAction && canJump) {
            Box(
                modifier = Modifier
                    .size(48.dp)
                    .clip(CircleShape)
                    .clickable(role = Role.Button, onClick = onOpenCalendar)
                    .semantics { contentDescription = "打开鱼获日历" }
                    .testTag("month_calendar_button"),
                contentAlignment = Alignment.Center,
            ) {
                Icon(
                    painter = painterResource(id = R.drawable.aqua_ic_calendar),
                    contentDescription = null,
                    tint = R3HeadlineInk,
                    modifier = Modifier.size(22.dp),
                )
            }
        }
    }
}

private fun parseYearMonth(monthKey: String, fallback: Calendar): Pair<Int, Int> {
    val parts = monthKey.split('-')
    if (parts.size == 2) {
        val y = parts[0].toIntOrNull()
        val m = parts[1].toIntOrNull()
        if (y != null && m != null && m in 1..12) return y to m
    }
    return fallback.get(Calendar.YEAR) to (fallback.get(Calendar.MONTH) + 1)
}

@Composable
private fun DayFoldAction(count: Int, expanded: Boolean, opensDayDetail: Boolean, onClick: () -> Unit) {
    val label = when {
        opensDayDetail -> "查看全部 $count 条鱼获"
        expanded -> "收起"
        else -> "查看另外 ${count - 5} 条"
    }
    val actionDescription = when {
        opensDayDetail -> "打开这一天的全部 $count 条鱼获"
        expanded -> "收起当天展开的鱼获"
        else -> "展开这一天另外 ${count - 5} 条鱼获"
    }
    Row(
        Modifier.fillMaxWidth().heightIn(min = 48.dp)
            .clip(RoundedCornerShape(12.dp))
            .clickable(role = Role.Button, onClick = onClick)
            .semantics { contentDescription = actionDescription }
            .padding(horizontal = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(
            label,
            color = R3SecondaryInk,
            fontSize = 14.sp,
            fontWeight = FontWeight.Medium,
            modifier = Modifier.weight(1f),
        )
        if (!opensDayDetail) {
            Icon(
                if (expanded) Icons.Rounded.ExpandLess else Icons.Rounded.ExpandMore,
                contentDescription = null,
                tint = R3SecondaryInk,
                modifier = Modifier.size(18.dp),
            )
        }
    }
}

@Composable
private fun ArchiveLoading() {
    Surface(color = CardWhite.copy(alpha = 0.76f), shape = RoundedCornerShape(18.dp)) {
        Row(Modifier.fillMaxWidth().padding(18.dp), verticalAlignment = Alignment.CenterVertically) {
            CircularProgressIndicator(modifier = Modifier.size(20.dp), color = WaterTeal, strokeWidth = 2.dp)
            Text("正在整理你的时间档案…", color = MutedInk, fontSize = 14.sp, modifier = Modifier.padding(start = 10.dp))
        }
    }
}

@Composable
private fun ArchiveError(onRetry: () -> Unit) {
    Surface(color = CardWhite.copy(alpha = 0.78f), shape = RoundedCornerShape(18.dp)) {
        Column(Modifier.fillMaxWidth().padding(18.dp)) {
            Text(rfTitle(129), color = R3HeadlineInk, fontWeight = FontWeight.SemiBold)
            Text(rfBody(129), color = R3SecondaryInk, fontSize = 14.sp, modifier = Modifier.padding(top = 5.dp))
            TextButton(onClick = onRetry, modifier = Modifier.padding(top = 4.dp)) { Text(rfAction(129), color = WaterTeal) }
        }
    }
}

@Composable
private fun ArchiveEmpty(onFirstPhoto: (() -> Unit)?) {
    Column(horizontalAlignment = Alignment.CenterHorizontally, modifier = Modifier.fillMaxWidth().padding(top = 45.dp)) {
        Surface(color = CardWhite.copy(alpha = 0.76f), shape = RoundedCornerShape(22.dp)) {
            Column(Modifier.fillMaxWidth().padding(horizontal = 20.dp, vertical = 28.dp), horizontalAlignment = Alignment.CenterHorizontally) {
                Text(rfTitle(130), color = R3HeadlineInk, fontSize = 18.sp, fontWeight = FontWeight.SemiBold)
                if (onFirstPhoto != null) androidx.compose.material3.TextButton(onClick = onFirstPhoto) { Text(rfAction(130)) }
                Text(rfBody(130), color = R3SecondaryInk, fontSize = 14.sp, modifier = Modifier.padding(top = 6.dp))
            }
        }
    }
}

@Composable
private fun SearchEmpty(onClear: () -> Unit) = EmptyMessage(
    title = rfTitle(131),
    subtitle = rfBody(131),
    actions = listOf("清除搜索" to onClear),
)

@Composable
private fun FilterEmpty(onClear: () -> Unit, onModify: () -> Unit) = EmptyMessage(
    title = rfTitle(132),
    subtitle = rfBody(132),
    actions = listOf("清除筛选" to onClear, "修改筛选" to onModify),
)

@Composable
private fun EmptyMessage(title: String, subtitle: String, actions: List<Pair<String, () -> Unit>>) {
    Surface(color = CardWhite.copy(alpha = 0.76f), shape = RoundedCornerShape(22.dp)) {
        Column(Modifier.fillMaxWidth().padding(22.dp), horizontalAlignment = Alignment.CenterHorizontally) {
            Text(title, color = R3HeadlineInk, fontSize = 16.sp, fontWeight = FontWeight.SemiBold)
            Text(subtitle, color = R3SecondaryInk, fontSize = 14.sp, modifier = Modifier.padding(top = 5.dp))
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.padding(top = 4.dp)) {
                actions.forEach { (label, action) -> TextButton(onClick = action) { Text(label, color = WaterTeal) } }
            }
        }
    }
}
