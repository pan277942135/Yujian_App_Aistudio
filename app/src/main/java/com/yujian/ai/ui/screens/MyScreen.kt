package com.yujian.ai.ui.screens

import android.content.Context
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
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.ExpandLess
import androidx.compose.material.icons.rounded.ExpandMore
import androidx.compose.material.icons.rounded.FilterList
import androidx.compose.material.icons.rounded.KeyboardArrowDown
import androidx.compose.material.icons.rounded.LocationOn
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.OutlinedTextField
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
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.yujian.ai.R
import com.yujian.ai.catches.CatchCompositionStore
import com.yujian.ai.catches.RemoteCatch
import com.yujian.ai.presentation.presentationSpeciesName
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
import com.yujian.ai.ui.mycatches.CatchLengthRange
import com.yujian.ai.ui.mycatches.CatchTimeRange
import com.yujian.ai.ui.mycatches.CatchWeightRange
import com.yujian.ai.ui.mycatches.GrowthMark
import com.yujian.ai.ui.mycatches.GrowthMarkResolver
import com.yujian.ai.ui.mycatches.MyCatchesCalendarScope
import com.yujian.ai.ui.mycatches.MyCatchesDayGroup
import com.yujian.ai.ui.mycatches.MyCatchesEmptyState
import com.yujian.ai.ui.mycatches.MyCatchesFilterState
import com.yujian.ai.ui.mycatches.MyCatchesMonthGroup
import com.yujian.ai.ui.mycatches.MyCatchesRailMetrics
import com.yujian.ai.ui.mycatches.SpecialCatchMark
import com.yujian.ai.ui.mycatches.buildArchiveListItemKeys
import com.yujian.ai.ui.mycatches.commitRecentSearch
import com.yujian.ai.ui.mycatches.daySpeciesCount
import com.yujian.ai.ui.mycatches.filterAndSortCatches
import com.yujian.ai.ui.mycatches.groupCatchesByMonthAndDay
import com.yujian.ai.ui.mycatches.groupMonthsByYearDescending
import com.yujian.ai.ui.mycatches.isValidCatchDate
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
import com.yujian.ai.ui.theme.SoftWater
import com.yujian.ai.ui.theme.WaterTeal
import java.util.Calendar
import java.util.Locale

private const val RECENT_SEARCH_PREFERENCES = "my_catches_search_v1"
private const val RECENT_SEARCH_KEY = "queries"

private val R3HeadlineInk = Color(0xFF073F42)
private val R3SecondaryInk = Color(0xFF225B5D)
private val R3RailColor = Color(0x4F216D6B) // #216D6B alpha 0.31
private val R3NodeGold = Color(0xFFC19C54)
private val R3MistTop = Color(0xE0C6EAE9)
private val R3MistBottom = Color(0x88CBEFEB)

private data class SavedScrollAnchor(
    val key: String?,
    val index: Int,
    val offset: Int,
)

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
) {
    var query by rememberSaveable { mutableStateOf("") }
    var searchMode by rememberSaveable { mutableStateOf(false) }
    var filterExpanded by rememberSaveable { mutableStateOf(false) }
    var monthPickerAnchorKey by remember { mutableStateOf<String?>(null) }
    var filter by remember(initialSpeciesFilterId) {
        mutableStateOf(
            initialSpeciesFilterId?.takeIf(String::isNotBlank)
                ?.let { MyCatchesFilterState(speciesIds = setOf(it)) }
                ?: MyCatchesFilterState(),
        )
    }
    var expandedDays by rememberSaveable { mutableStateOf(emptyList<String>()) }
    var visibleMonthCount by rememberSaveable { mutableStateOf(3) }
    val context = LocalContext.current
    val preferences = remember(context) { context.getSharedPreferences(RECENT_SEARCH_PREFERENCES, Context.MODE_PRIVATE) }
    val compositionStore = remember(context) { CatchCompositionStore(context) }
    var recentSearches by remember {
        mutableStateOf(preferences.getString(RECENT_SEARCH_KEY, "").orEmpty().lineSequence().filter(String::isNotBlank).take(6).toList())
    }
    val focusRequester = remember { FocusRequester() }
    val keyboard = LocalSoftwareKeyboardController.current
    val focusManager = LocalFocusManager.current
    val density = LocalDensity.current
    val imeVisible = WindowInsets.ime.getBottom(density) > 0
    val listState = rememberLazyListState()
    var preSearchAnchor by remember { mutableStateOf(SavedScrollAnchor(key = null, index = 0, offset = 0)) }
    var pendingSearchRestore by remember { mutableStateOf<SavedScrollAnchor?>(null) }
    var pendingMonthJumpKey by remember { mutableStateOf<String?>(null) }
    var skipNextArchiveScroll by remember { mutableStateOf(false) }
    val safeInsets = WindowInsets.safeDrawing.asPaddingValues()

    val growthMarks = remember(catches) { GrowthMarkResolver.resolve(catches) }
    val filtered = remember(catches, query, filter) { filterAndSortCatches(catches, query, filter) }
    val monthGroups = remember(filtered) { groupCatchesByMonthAndDay(filtered) }
    val visibleMonthGroups = monthGroups.take(visibleMonthCount)
    val emptyState = resolveMyCatchesEmptyState(
        rawCount = catches.size,
        query = query,
        filter = filter,
        resultCount = filtered.size,
        loading = loading,
        hasError = !error.isNullOrBlank(),
    )

    val leadingKeys = remember(searchMode, query, filter.isActive, filterExpanded, loading, error, emptyState) {
        buildList {
            if (searchMode && query.isBlank()) add("recent-searches")
            if (searchMode && filter.isActive) add("search-filter-summary")
            if (!searchMode && filterExpanded) add("filter-panel")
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

    val currentTopMonthKey by remember {
        derivedStateOf {
            val firstVisibleKey = listState.layoutInfo.visibleItemsInfo.firstOrNull()?.key as? String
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
        preferences.edit().putString(RECENT_SEARCH_KEY, recentSearches.joinToString("\n")).apply()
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
        onOpenCalendar?.invoke(scope)
    }

    BackHandler(enabled = monthPickerAnchorKey != null || searchMode || filterExpanded) {
        when {
            monthPickerAnchorKey != null -> monthPickerAnchorKey = null
            searchMode -> handleSearchBack()
            filterExpanded -> filterExpanded = false
        }
    }

    LaunchedEffect(searchMode) {
        if (searchMode) {
            val firstInfo = listState.layoutInfo.visibleItemsInfo.firstOrNull()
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
    LaunchedEffect(query, filter) {
        expandedDays = emptyList()
        visibleMonthCount = 3
        monthPickerAnchorKey = null
        if (skipNextArchiveScroll) {
            skipNextArchiveScroll = false
        } else {
            listState.scrollToItem(0)
        }
    }
    LaunchedEffect(monthGroups.size, visibleMonthCount) {
        if (visibleMonthCount < monthGroups.size) {
            snapshotFlow { listState.layoutInfo.visibleItemsInfo.any { it.key == "load-older-months" } }
                .collect { reachedHistoryBoundary ->
                    if (reachedHistoryBoundary && visibleMonthCount < monthGroups.size) {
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

    Box(Modifier.fillMaxSize()) {
        AquaGlassStaticArchiveBackdrop()

        Column(Modifier.fillMaxSize()) {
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
                    )
                } else {
                    MainHeader(
                        onBack = onBack,
                        filterActive = filter.isActive || filterExpanded,
                        onSearch = { searchMode = true },
                        onFilter = { filterExpanded = !filterExpanded },
                    )
                }
            }

            BoxWithConstraints(modifier = Modifier.weight(1f).fillMaxWidth()) {
                val railMetrics = remember(maxWidth, density.fontScale) {
                    resolveMyCatchesRailMetrics(maxWidth.value, density.fontScale)
                }

                LazyColumn(
                    state = listState,
                    modifier = Modifier.fillMaxSize().testTag("my_catches_timeline"),
                    contentPadding = PaddingValues(
                        start = 0.dp,
                        end = 0.dp,
                        top = 4.dp,
                        bottom = safeInsets.calculateBottomPadding() + 20.dp,
                    ),
                    verticalArrangement = Arrangement.spacedBy(0.dp),
                ) {
                    if (searchMode && query.isBlank()) {
                        item(key = "recent-searches") {
                            Box(Modifier.padding(horizontal = 20.dp, vertical = 4.dp)) {
                                RecentSearches(
                                    queries = recentSearches,
                                    onChoose = { query = it },
                                    onClear = {
                                        recentSearches = emptyList()
                                        preferences.edit().remove(RECENT_SEARCH_KEY).apply()
                                    },
                                )
                            }
                        }
                    }

                    if (searchMode && filter.isActive) {
                        item(key = "search-filter-summary") {
                            Box(Modifier.padding(horizontal = 20.dp, vertical = 4.dp)) {
                                FilterSummary(
                                    filter = filter,
                                    onOpen = {
                                        searchMode = false
                                        filterExpanded = true
                                    },
                                )
                            }
                        }
                    }

                    if (!searchMode && filterExpanded) {
                        item(key = "filter-panel") {
                            Box(Modifier.padding(horizontal = 16.dp, vertical = 6.dp)) {
                                FilterPanel(catches = catches, filter = filter, onFilterChange = { filter = it })
                            }
                        }
                    }

                    if (searchMode && query.isNotBlank()) {
                        item(key = "search-count") {
                            Text(
                                "${filtered.size} 次鱼获",
                                color = R3SecondaryInk,
                                fontSize = 12.sp,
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
                            Box(Modifier.padding(horizontal = 20.dp)) { ArchiveEmpty() }
                        }
                        MyCatchesEmptyState.Search -> item(key = "search-empty") {
                            Box(Modifier.padding(horizontal = 20.dp, vertical = 12.dp)) {
                                SearchEmpty(onClear = { query = "" })
                            }
                        }
                        MyCatchesEmptyState.Filter -> item(key = "filter-empty") {
                            Box(Modifier.padding(horizontal = 20.dp, vertical = 12.dp)) {
                                FilterEmpty(
                                    onClear = { filter = filter.cleared() },
                                    onModify = { filterExpanded = true },
                                )
                            }
                        }
                        MyCatchesEmptyState.None -> {
                            visibleMonthGroups.forEachIndexed { monthIndex, month ->
                                val isLastVisibleMonth = monthIndex == visibleMonthGroups.lastIndex &&
                                    visibleMonthCount >= monthGroups.size
                                stickyHeader(key = "month-${month.key}") {
                                    MonthHeader(
                                        month = month,
                                        allMonthGroups = monthGroups,
                                        activeMonthKey = currentTopMonthKey ?: month.key,
                                        metrics = railMetrics,
                                        pickerExpanded = monthPickerAnchorKey == month.key,
                                        onTogglePicker = {
                                            monthPickerAnchorKey = if (monthPickerAnchorKey == month.key) null else month.key
                                        },
                                        onDismissPicker = { monthPickerAnchorKey = null },
                                        onSelectMonth = ::requestMonthJump,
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
                                            day = day,
                                            records = visibleRecords,
                                            growthMarks = growthMarks,
                                            compositionStore = compositionStore,
                                            accessToken = accessToken,
                                            resolveImageUrl = resolveImageUrl,
                                            metrics = railMetrics,
                                            isLastInTimeline = isLastDay,
                                            foldCount = day.catches.size.takeIf { collapsed },
                                            expanded = isExpanded,
                                            opensDayDetail = day.catches.size > 10,
                                            onRecordClick = { record ->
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
                                    fontSize = 12.sp,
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
                            fontSize = 13.sp,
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
                            record = record,
                            presentation = record.toFishRecordPresentation(
                                imageUrl = imageUrl,
                                annotations = listOfNotNull(marks[record.id].orEmpty().rowGrowthMark()),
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
    filterActive: Boolean,
    onSearch: () -> Unit,
    onFilter: () -> Unit,
) {
    YuJianPinnedCenterTitleTopBar(
        title = "我的鱼获",
        onBack = onBack,
        statusBarInset = false,
        titleStyle = YuJianTypography.sectionTitle.copy(
            fontSize = 22.sp,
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
                    contentDescription = "筛选",
                    onClick = onFilter,
                    family = YuJianIconActionFamily.UTILITY,
                )
                if (filterActive) {
                    Box(
                        Modifier.align(Alignment.TopEnd)
                            .padding(top = 6.dp, end = 6.dp)
                            .size(7.dp)
                            .background(R3NodeGold, CircleShape),
                    )
                }
            }
        },
    )
}

@Composable
private fun DayTimelineGroup(
    day: MyCatchesDayGroup,
    records: List<RemoteCatch>,
    growthMarks: Map<String, List<GrowthMark>>,
    compositionStore: CatchCompositionStore,
    accessToken: String,
    resolveImageUrl: (String?) -> String?,
    metrics: MyCatchesRailMetrics,
    isLastInTimeline: Boolean,
    foldCount: Int?,
    expanded: Boolean,
    opensDayDetail: Boolean,
    onRecordClick: (RemoteCatch) -> Unit,
    onFoldClick: () -> Unit,
) {
    val sharedLoc = remember(day.key, day.catches) { sharedDayLocation(day.catches) }
    var summaryCenterYPx by remember { mutableFloatStateOf(0f) }
    val bottomGapDp = if (isLastInTimeline) 4.dp else 20.dp

    Box(
        Modifier.fillMaxWidth()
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
                verticalArrangement = Arrangement.spacedBy(9.dp),
            ) {
                DaySummaryRow(
                    day = day,
                    sharedLocation = sharedLoc,
                    modifier = Modifier.onSizeChanged { size ->
                        if (size.height > 0) summaryCenterYPx = size.height / 2f
                    },
                )
                records.forEach { record ->
                    val annotation = growthMarks[record.id].orEmpty().rowGrowthMark()
                    val imageUrl = resolveImageUrl(record.imageUrl)
                    val hint = remember(record.id, imageUrl, record.compositionHint) {
                        record.compositionHint ?: compositionStore.hintFor(record.clientRecordId ?: record.id, imageUrl)
                    }
                    YuJianFishRecordRowCard(
                        record = record,
                        presentation = record.toFishRecordPresentation(
                            imageUrl = imageUrl,
                            annotations = listOfNotNull(annotation),
                        ),
                        accessToken = accessToken,
                        onClick = { onRecordClick(record) },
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
                if (foldCount != null) {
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
                fontSize = 12.sp,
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
                fontSize = 13.sp,
                fontWeight = FontWeight.Medium,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.weight(1f, fill = false),
            )
            Text("·", color = R3SecondaryInk.copy(alpha = 0.72f), fontSize = 12.sp)
        }
        Text(
            "${day.catches.size} 条鱼获 · ${daySpeciesCount(day.catches)} 种鱼",
            color = R3SecondaryInk,
            fontSize = 12.sp,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
        )
    }
}

@Composable
private fun SearchHeader(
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
            Text("最近搜索", color = DeepInk, fontSize = 13.sp, fontWeight = FontWeight.Medium, modifier = Modifier.weight(1f))
            if (queries.isNotEmpty()) {
                YuJianTextAction(
                    text = "清空",
                    onClick = onClear,
                    role = YuJianTextActionRole.MUTED,
                )
            }
        }
        if (queries.isEmpty()) {
            Text("搜索记录会显示在这里", color = MutedInk, fontSize = 12.sp, modifier = Modifier.padding(top = 4.dp))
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
private fun FilterSummary(filter: MyCatchesFilterState, onOpen: () -> Unit) {
    Text(
        "筛选中 · ${activeFilterConditionCount(filter)}个条件",
        color = R3SecondaryInk,
        fontSize = 12.sp,
        maxLines = 1,
        overflow = TextOverflow.Ellipsis,
        modifier = Modifier
            .clip(RoundedCornerShape(9.dp))
            .clickable(onClick = onOpen)
            .padding(vertical = 3.dp, horizontal = 2.dp),
    )
}

@Composable
private fun FilterPanel(catches: List<RemoteCatch>, filter: MyCatchesFilterState, onFilterChange: (MyCatchesFilterState) -> Unit) {
    val species = catches.map { it.speciesId.ifBlank { it.speciesName.trim().lowercase(Locale.ROOT) } to presentationSpeciesName(it.speciesName) }
        .distinctBy { it.first }
        .sortedBy { it.second }
    val commonSpecies = listOf(
        "grass_carp" to "草鱼",
        "crucian_carp" to "鲫鱼",
        "common_carp" to "鲤鱼",
    ).map { (id, commonName) -> species.firstOrNull { it.second == commonName } ?: (id to commonName) }
    var showSpeciesPicker by remember { mutableStateOf(false) }
    var showCustomDate by remember { mutableStateOf(false) }
    var showCustomSize by remember { mutableStateOf(false) }
    var sizeTab by rememberSaveable { mutableStateOf("length") }

    Surface(
        modifier = Modifier.fillMaxWidth(),
        shape = RoundedCornerShape(24.dp),
        color = Color.White.copy(alpha = 0.79f),
        border = BorderStroke(1.dp, Hairline.copy(alpha = 0.72f)),
    ) {
        Column(Modifier.padding(horizontal = 16.dp, vertical = 16.dp), verticalArrangement = Arrangement.spacedBy(24.dp)) {
            FilterDimension("鱼种") {
                FilterChipRow {
                    ChoiceChip("不限", filter.speciesIds.isEmpty()) { onFilterChange(filter.copy(speciesIds = emptySet())) }
                    commonSpecies.forEach { (key, label) ->
                        ChoiceChip(label, key in filter.speciesIds) { onFilterChange(filter.copy(speciesIds = filter.speciesIds.toggle(key))) }
                    }
                    ChoiceChip("更多 ›", false) { showSpeciesPicker = true }
                }
            }
            FilterDimension("时间") {
                FilterChipRow {
                    listOf(CatchTimeRange.All, CatchTimeRange.ThisMonth, CatchTimeRange.Last3Months, CatchTimeRange.ThisYear).forEach { range ->
                        ChoiceChip(range.label, filter.timeRange == range) {
                            onFilterChange(filter.copy(timeRange = range, customStartDate = null, customEndDate = null))
                        }
                    }
                    ChoiceChip("自定义 ›", filter.timeRange == CatchTimeRange.Custom) { showCustomDate = true }
                }
            }
            FilterDimension("尺寸") {
                Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    ChoiceChip("长度", sizeTab == "length") { sizeTab = "length" }
                    ChoiceChip("重量", sizeTab == "weight") { sizeTab = "weight" }
                }
                Spacer(Modifier.height(5.dp))
                FilterChipRow {
                    if (sizeTab == "length") {
                        CatchLengthRange.entries.forEach { range ->
                            ChoiceChip(range.label, filter.lengthRange == range && filter.customLengthMinCm == null && filter.customLengthMaxCm == null) {
                                onFilterChange(filter.copy(lengthRange = range, customLengthMinCm = null, customLengthMaxCm = null))
                            }
                        }
                        ChoiceChip("自定义 ›", filter.customLengthMinCm != null || filter.customLengthMaxCm != null) { showCustomSize = true }
                    } else {
                        CatchWeightRange.entries.forEach { range ->
                            ChoiceChip(range.label, filter.weightRange == range && filter.customWeightMinKg == null && filter.customWeightMaxKg == null) {
                                onFilterChange(filter.copy(weightRange = range, customWeightMinKg = null, customWeightMaxKg = null))
                            }
                        }
                        ChoiceChip("自定义 ›", filter.customWeightMinKg != null || filter.customWeightMaxKg != null) { showCustomSize = true }
                    }
                }
            }
            FilterDimension("特殊记录") {
                FilterChipRow {
                    ChoiceChip("不限", filter.specialMarks.isEmpty()) { onFilterChange(filter.copy(specialMarks = emptySet())) }
                    SpecialCatchMark.entries.forEach { mark ->
                        ChoiceChip(mark.label, mark in filter.specialMarks) {
                            onFilterChange(filter.copy(specialMarks = filter.specialMarks.toggle(mark)))
                        }
                    }
                }
            }
            TextButton(
                onClick = { onFilterChange(filter.cleared()) },
                enabled = filter.isActive,
                contentPadding = PaddingValues(horizontal = 0.dp, vertical = 0.dp),
                modifier = Modifier.align(Alignment.End),
            ) { Text("重置", color = if (filter.isActive) WaterTeal else MutedInk, fontSize = 12.sp) }
        }
    }

    if (showSpeciesPicker) {
        AlertDialog(
            onDismissRequest = { showSpeciesPicker = false },
            title = { Text("选择鱼种", color = DeepInk) },
            text = {
                LazyColumn(Modifier.heightIn(max = 400.dp)) {
                    items(species, key = { it.first }) { (key, label) ->
                        Row(
                            Modifier.fillMaxWidth().heightIn(min = 48.dp).clickable {
                                onFilterChange(filter.copy(speciesIds = filter.speciesIds.toggle(key)))
                            }.padding(horizontal = 4.dp),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Text(if (key in filter.speciesIds) "✓" else "", color = WaterTeal, modifier = Modifier.width(28.dp))
                            Text(label, color = DeepInk)
                        }
                    }
                }
            },
            confirmButton = { TextButton(onClick = { showSpeciesPicker = false }) { Text("完成", color = WaterTeal) } },
        )
    }
    if (showCustomDate) {
        CustomDateDialog(
            initialStart = filter.customStartDate.orEmpty(),
            initialEnd = filter.customEndDate.orEmpty(),
            onDismiss = { showCustomDate = false },
            onApply = { start, end ->
                onFilterChange(filter.copy(timeRange = CatchTimeRange.Custom, customStartDate = start, customEndDate = end))
                showCustomDate = false
            },
        )
    }
    if (showCustomSize) {
        CustomSizeDialog(
            isLength = sizeTab == "length",
            initialMin = if (sizeTab == "length") filter.customLengthMinCm?.toString().orEmpty() else filter.customWeightMinKg?.toString().orEmpty(),
            initialMax = if (sizeTab == "length") filter.customLengthMaxCm?.toString().orEmpty() else filter.customWeightMaxKg?.toString().orEmpty(),
            onDismiss = { showCustomSize = false },
            onApply = { min, max ->
                if (sizeTab == "length") onFilterChange(filter.copy(lengthRange = CatchLengthRange.All, customLengthMinCm = min, customLengthMaxCm = max))
                else onFilterChange(filter.copy(weightRange = CatchWeightRange.All, customWeightMinKg = min, customWeightMaxKg = max))
                showCustomSize = false
            },
        )
    }
}

@Composable
private fun FilterDimension(title: String, content: @Composable () -> Unit) {
    Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
        Text(title, color = DeepInk, fontSize = 13.sp, fontWeight = FontWeight.Medium)
        content()
    }
}

@Composable
private fun FilterChipRow(content: @Composable () -> Unit) {
    Row(Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(7.dp)) { content() }
}

@Composable
private fun ChoiceChip(label: String, selected: Boolean, onClick: () -> Unit) {
    FilterChip(
        selected = selected,
        onClick = onClick,
        label = { Text(label, fontSize = 12.sp, maxLines = 1) },
        modifier = Modifier.heightIn(min = 48.dp),
        colors = FilterChipDefaults.filterChipColors(
            selectedContainerColor = SoftWater.copy(alpha = 0.88f),
            selectedLabelColor = WaterTeal,
            containerColor = Color(0xFFEDEFEF).copy(alpha = 0.76f),
            labelColor = DeepInk,
        ),
        border = FilterChipDefaults.filterChipBorder(
            enabled = true,
            selected = selected,
            borderColor = Hairline,
            selectedBorderColor = WaterTeal.copy(alpha = 0.35f),
        ),
    )
}

@Composable
private fun CustomDateDialog(initialStart: String, initialEnd: String, onDismiss: () -> Unit, onApply: (String, String) -> Unit) {
    var start by rememberSaveable { mutableStateOf(initialStart) }
    var end by rememberSaveable { mutableStateOf(initialEnd) }
    val valid = isValidCatchDate(start) && isValidCatchDate(end) && start <= end
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("自定义日期") },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                OutlinedTextField(start, { start = it.take(10) }, label = { Text("开始日期 YYYY-MM-DD") }, singleLine = true)
                OutlinedTextField(end, { end = it.take(10) }, label = { Text("结束日期 YYYY-MM-DD") }, singleLine = true)
            }
        },
        confirmButton = { TextButton(enabled = valid, onClick = { onApply(start, end) }) { Text("应用", color = WaterTeal) } },
        dismissButton = { TextButton(onClick = onDismiss) { Text("取消") } },
    )
}

@Composable
private fun CustomSizeDialog(
    isLength: Boolean,
    initialMin: String,
    initialMax: String,
    onDismiss: () -> Unit,
    onApply: (Float?, Float?) -> Unit,
) {
    var minText by rememberSaveable { mutableStateOf(initialMin) }
    var maxText by rememberSaveable { mutableStateOf(initialMax) }
    val min = minText.toFloatOrNull()?.takeIf { it.isFinite() && it >= 0f }
    val max = maxText.toFloatOrNull()?.takeIf { it.isFinite() && it > 0f }
    val valid = (minText.isBlank() || min != null) && (maxText.isBlank() || max != null) &&
        (min != null || max != null) && (min == null || max == null || min <= max)
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(if (isLength) "自定义长度" else "自定义重量") },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                OutlinedTextField(minText, { minText = it }, label = { Text("最小值 ${if (isLength) "cm" else "kg"}") }, singleLine = true, keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal))
                OutlinedTextField(maxText, { maxText = it }, label = { Text("最大值 ${if (isLength) "cm" else "kg"}") }, singleLine = true, keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal))
            }
        },
        confirmButton = { TextButton(enabled = valid, onClick = { onApply(min, max) }) { Text("应用", color = WaterTeal) } },
        dismissButton = { TextButton(onClick = onDismiss) { Text("取消") } },
    )
}

@Composable
private fun MonthHeader(
    month: MyCatchesMonthGroup,
    allMonthGroups: List<MyCatchesMonthGroup>,
    activeMonthKey: String,
    metrics: MyCatchesRailMetrics,
    pickerExpanded: Boolean,
    onTogglePicker: () -> Unit,
    onDismissPicker: () -> Unit,
    onSelectMonth: (String) -> Unit,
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
            .background(
                Brush.verticalGradient(
                    0.0f to R3MistTop,
                    0.72f to R3MistBottom,
                    1.0f to Color.Transparent,
                ),
            )
            .padding(start = startPad, end = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Box {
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
                                        fontSize = 12.sp,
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
        Spacer(Modifier.weight(1f))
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
            fontSize = 13.sp,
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
            Text("正在整理你的时间档案…", color = MutedInk, fontSize = 13.sp, modifier = Modifier.padding(start = 10.dp))
        }
    }
}

@Composable
private fun ArchiveError(onRetry: () -> Unit) {
    Surface(color = CardWhite.copy(alpha = 0.78f), shape = RoundedCornerShape(18.dp)) {
        Column(Modifier.fillMaxWidth().padding(18.dp)) {
            Text("鱼获档案暂时无法加载", color = R3HeadlineInk, fontWeight = FontWeight.SemiBold)
            Text("请检查网络后重试。", color = R3SecondaryInk, fontSize = 12.sp, modifier = Modifier.padding(top = 5.dp))
            TextButton(onClick = onRetry, modifier = Modifier.padding(top = 4.dp)) { Text("重新加载", color = WaterTeal) }
        }
    }
}

@Composable
private fun ArchiveEmpty() {
    Column(horizontalAlignment = Alignment.CenterHorizontally, modifier = Modifier.fillMaxWidth().padding(top = 45.dp)) {
        Surface(color = CardWhite.copy(alpha = 0.76f), shape = RoundedCornerShape(22.dp)) {
            Column(Modifier.fillMaxWidth().padding(horizontal = 20.dp, vertical = 28.dp), horizontalAlignment = Alignment.CenterHorizontally) {
                Text("还没有鱼获记录", color = R3HeadlineInk, fontSize = 18.sp, fontWeight = FontWeight.SemiBold)
                Text("拍下第一条鱼，开始你的鱼获时间线", color = R3SecondaryInk, fontSize = 13.sp, modifier = Modifier.padding(top = 6.dp))
            }
        }
    }
}

@Composable
private fun SearchEmpty(onClear: () -> Unit) = EmptyMessage(
    title = "没有找到相关鱼获",
    subtitle = "你可以搜索：鱼种、地点、日期",
    actions = listOf("清除搜索" to onClear),
)

@Composable
private fun FilterEmpty(onClear: () -> Unit, onModify: () -> Unit) = EmptyMessage(
    title = "没有找到符合条件的鱼获",
    subtitle = "试试调整筛选条件",
    actions = listOf("清除筛选" to onClear, "修改筛选" to onModify),
)

@Composable
private fun EmptyMessage(title: String, subtitle: String, actions: List<Pair<String, () -> Unit>>) {
    Surface(color = CardWhite.copy(alpha = 0.76f), shape = RoundedCornerShape(22.dp)) {
        Column(Modifier.fillMaxWidth().padding(22.dp), horizontalAlignment = Alignment.CenterHorizontally) {
            Text(title, color = R3HeadlineInk, fontSize = 16.sp, fontWeight = FontWeight.SemiBold)
            Text(subtitle, color = R3SecondaryInk, fontSize = 12.sp, modifier = Modifier.padding(top = 5.dp))
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.padding(top = 4.dp)) {
                actions.forEach { (label, action) -> TextButton(onClick = action) { Text(label, color = WaterTeal) } }
            }
        }
    }
}

/** Counts active filter dimensions for the low-weight search-mode summary. */
private fun activeFilterConditionCount(filter: MyCatchesFilterState): Int {
    var count = 0
    if (filter.speciesIds.isNotEmpty()) count++
    if (filter.timeRange != CatchTimeRange.All || filter.customStartDate != null || filter.customEndDate != null) count++
    if (filter.lengthRange != CatchLengthRange.All || filter.customLengthMinCm != null || filter.customLengthMaxCm != null) count++
    if (filter.weightRange != CatchWeightRange.All || filter.customWeightMinKg != null || filter.customWeightMaxKg != null) count++
    if (filter.specialMarks.isNotEmpty()) count++
    return count
}

private fun <T> Set<T>.toggle(value: T): Set<T> = if (value in this) this - value else this + value
