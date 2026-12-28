package com.yujian.ai.ui.recorddate

import com.yujian.ai.ui.feedback.*
import com.yujian.ai.ui.recorddate.journal.*

import android.animation.ValueAnimator
import android.os.Build
import android.provider.Settings
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.asPaddingValues
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableDoubleStateOf
import androidx.compose.runtime.mutableIntStateOf
import android.os.SystemClock
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.PointerId
import androidx.compose.ui.input.pointer.changedToUpIgnoreConsumed
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import com.yujian.ai.catches.RemoteCatch
import com.yujian.ai.ui.home.aquaglass.AquaGlassStaticArchiveBackdrop
import com.yujian.ai.ui.mycatches.MyCatchesCalendarScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import java.util.Locale
import java.util.TimeZone
import kotlin.math.abs
import kotlin.math.hypot

private data class PendingFlipTarget(
    val mode: RecordCalendarViewMode,
    val year: Int,
    val month: Int,
    val selectedYear: Int,
    val selectedMonth: Int,
    val selectedDay: Int,
    val reverse: Boolean,
)

@Composable
fun RecordCalendarScreen(
    catches: List<RemoteCatch>,
    resolveImageUrl: (String?) -> String?,
    accessToken: String,
    onCatch: (String) -> Unit,
    onBack: () -> Unit,
    scopedContext: MyCatchesCalendarScope? = null,
    isScopedMissing: Boolean = false,
    ownerKey: String = "",
) {
    val safeInsets = WindowInsets.safeDrawing.asPaddingValues()

    // Strict guard: never fall back to unfiltered full archive if scoped bridge was lost.
    if (isScopedMissing) {
        BackHandler { onBack() }
        Box(Modifier.fillMaxSize()) {
            AquaGlassStaticArchiveBackdrop()
            Column(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(safeInsets)
                    .padding(horizontal = 24.dp),
            ) {
                R3TopBar(onBack = onBack, onToday = null)
                Spacer(Modifier.weight(1f))
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(24.dp))
                        .background(Color.White.copy(alpha = 0.86f))
                        .border(1.dp, Color.White, RoundedCornerShape(24.dp))
                        .padding(24.dp)
                        .testTag("r3_scoped_missing_guard"),
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.spacedBy(12.dp),
                ) {
                    Text(
                        text = rfTitle(144),
                        color = R3Palette.InkPrimary,
                        fontSize = 18.sp,
                        fontWeight = FontWeight.Bold,
                    )
                    Text(
                        text = rfBody(144),
                        color = R3Palette.InkSecondary,
                        fontSize = 14.sp,
                        textAlign = TextAlign.Center,
                    )
                    Button(
                        onClick = onBack,
                        colors = ButtonDefaults.buttonColors(containerColor = R3Palette.AccentTeal),
                        shape = RoundedCornerShape(20.dp),
                        modifier = Modifier.testTag("r3_scoped_missing_back_button"),
                    ) {
                        Text(rfAction(144), color = Color.White, fontWeight = FontWeight.SemiBold)
                    }
                }
                Spacer(Modifier.weight(1.3f))
            }
        }
        return
    }

    val lifecycleOwner = LocalLifecycleOwner.current
    val scope = rememberCoroutineScope()
    val density = LocalDensity.current.density
    val context = LocalContext.current
    fun motionEnabled(): Boolean = run {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            ValueAnimator.areAnimatorsEnabled()
        } else {
            runCatching {
                Settings.Global.getFloat(
                    context.contentResolver,
                    Settings.Global.ANIMATOR_DURATION_SCALE,
                    1f,
                ) != 0f
            }.getOrDefault(true)
        }
    }

    var animationsEnabled by remember(context) { mutableStateOf(motionEnabled()) }

    // Dynamic "today" updated on resume (handles midnight / timezone shifts).
    var timeZoneId by remember { mutableStateOf(TimeZone.getDefault().id) }
    var today by remember { mutableStateOf(currentTodayTriple(TimeZone.getTimeZone(timeZoneId))) }

    DisposableEffect(lifecycleOwner) {
        val observer = LifecycleEventObserver { _, event ->
            if (event == Lifecycle.Event.ON_RESUME) {
                animationsEnabled = motionEnabled()
                val tz = TimeZone.getDefault()
                timeZoneId = tz.id
                today = currentTodayTriple(tz)
            }
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose { lifecycleOwner.lifecycle.removeObserver(observer) }
    }

    val scopeKey = remember(scopedContext) {
        if (scopedContext == null) {
            "all"
        } else {
            "scoped:${scopedContext.year}-${scopedContext.month}:${scopedContext.isFiltered}:${scopedContext.filteredIds?.let { scopeDigest(it.sorted()) } ?: "null"}"
        }
    }

    val dataVersion = remember(catches) { catches.hashCode() }

    val dataset = remember(catches, scopedContext, ownerKey, scopeKey, dataVersion, timeZoneId) {
        buildR3CalendarDataset(
            catches = catches,
            filteredIds = scopedContext?.filteredIds,
            ownerKey = ownerKey,
            scopeKey = scopeKey,
            dataVersion = dataVersion,
            timeZone = TimeZone.getTimeZone(timeZoneId),
        )
    }

    val cacheScopeTag = "$ownerKey:$scopeKey"

    // Authoritative calendar cursor & selection (saved across config/process where feasible)
    val initialDay = remember(scopeKey, ownerKey) {
        when {
            scopedContext != null -> {
                val anchor = scopedContext.anchorDayKey?.split('-')
                    ?.takeIf { it.size == 3 }
                    ?.let { parts ->
                        val y = parts[0].toIntOrNull()
                        val m = parts[1].toIntOrNull()
                        val d = parts[2].toIntOrNull()
                        if (y != null && m != null && d != null) Triple(y, m, d) else null
                    }
                if (anchor != null && dataset.recordsForDay(anchor.first, anchor.second, anchor.third).isNotEmpty()) {
                    anchor
                } else {
                    val d = dataset.latestRecordedDayInMonth(scopedContext.year, scopedContext.month) ?: 1
                    Triple(scopedContext.year, scopedContext.month, d)
                }
            }
            else -> today
        }
    }

    var viewModeName by rememberSaveable(ownerKey, scopeKey) { mutableStateOf(RecordCalendarViewMode.MONTH.name) }
    var cursorYear by rememberSaveable(ownerKey, scopeKey) { mutableIntStateOf(initialDay.first) }
    var cursorMonth by rememberSaveable(ownerKey, scopeKey) { mutableIntStateOf(initialDay.second) }
    var selectedYear by rememberSaveable(ownerKey, scopeKey) { mutableIntStateOf(initialDay.first) }
    var selectedMonth by rememberSaveable(ownerKey, scopeKey) { mutableIntStateOf(initialDay.second) }
    var selectedDay by rememberSaveable(ownerKey, scopeKey) { mutableIntStateOf(initialDay.third) }

    val viewMode = runCatching { RecordCalendarViewMode.valueOf(viewModeName) }
        .getOrDefault(RecordCalendarViewMode.MONTH)

    val currentSnapshot = remember(dataset, viewMode, cursorYear, cursorMonth) {
        buildR3PeriodSnapshot(dataset, viewMode, cursorYear, cursorMonth)
    }

    val identity = remember(ownerKey, scopeKey) { scopeDigest(listOf(ownerKey, scopeKey)) }
    val journal = rememberSaveable(identity, saver = JournalState.saver(identity)) { JournalState(identity) }
    val anchors = remember(identity) { Anchors() }
    val journalOpen = journal.active
    val day = remember(dataset, journal.day) {
        journal.day.takeIf { it in dataset.recordsByDayKey }?.let { JournalDay(dataset, it) }
    }
    LaunchedEffect(day, journalOpen) {
        if (journalOpen && day == null) {
            journal.day = ""
            journal.settle()
            anchors.clear()
        }
    }

    val emptyDay = rfTitle(145)
    val accessibility = androidx.compose.ui.platform.LocalAccessibilityManager.current
    var toastMessage by remember { mutableStateOf<String?>(null) }
    var toastJob by remember { mutableStateOf<Job?>(null) }

    fun showToast(message: String) {
        toastJob?.cancel()
        toastMessage = message
        toastJob = scope.launch {
            delay(accessibility?.calculateRecommendedTimeoutMillis(2000L,containsText=true) ?: 2000L)
            toastMessage = null
        }
    }

    // Animation clocks
    var firstEntryPlayed by rememberSaveable(ownerKey, scopeKey) { mutableStateOf(false) }
    var entryElapsedMs by remember { mutableStateOf<Double?>(null) }
    var revealElapsedMs by remember { mutableStateOf<Double?>(null) }
    var fanElapsedMs by remember { mutableStateOf<Double?>(null) }
    var entryJob by remember { mutableStateOf<Job?>(null) }
    var revealJob by remember { mutableStateOf<Job?>(null) }

    fun triggerPostCommitReveal() {
        revealJob?.cancel()
        if (!animationsEnabled) {
            revealElapsedMs = null
            fanElapsedMs = null
            return
        }
        revealJob = scope.launch {
            val startNanos = withFrameNanos { it }
            revealElapsedMs = 0.0
            fanElapsedMs = 0.0
            while (true) {
                val now = withFrameNanos { it }
                val elapsed = ((now - startNanos) / 1_000_000.0).coerceAtLeast(0.0)
                revealElapsedMs = elapsed
                fanElapsedMs = elapsed
                if (elapsed >= 600.0) {
                    revealElapsedMs = null
                    fanElapsedMs = null
                    break
                }
            }
        }
    }

    // Trigger first entry landing ONCE per fresh entry with valid snapshot
    LaunchedEffect(ownerKey, scopeKey, dataset.totalUniqueRecords) {
        if (!firstEntryPlayed && (dataset.totalUniqueRecords > 0 || catches.isNotEmpty())) {
            firstEntryPlayed = true
            if (animationsEnabled && currentSnapshot.mode == RecordCalendarViewMode.MONTH && currentSnapshot.recordedDaysAscending.isNotEmpty()) {
                entryJob?.cancel()
                entryJob = scope.launch {
                    val startNanos = withFrameNanos { it }
                    entryElapsedMs = 0.0
                    while (true) {
                        val now = withFrameNanos { it }
                        val elapsed = ((now - startNanos) / 1_000_000.0).coerceAtLeast(0.0)
                        entryElapsedMs = elapsed
                        if (elapsed >= 620.0) {
                            entryElapsedMs = null
                            break
                        }
                    }
                }
            }
            triggerPostCommitReveal()
        }
    }

    // Curl transition state
    var curlState by remember { mutableStateOf<R3CurlTransitionState?>(null) }
    var isSettling by remember { mutableStateOf(false) }
    val gesture = remember { CurlGesture() }
    var settleJob by remember { mutableStateOf<Job?>(null) }
    var currentMetricsRef by remember { mutableStateOf(RecordCalendarR3Math.resolveMetrics(390f, 866f)) }

    fun cancelActiveCurl() {
        gesture.cancel()
        settleJob?.cancel()
        settleJob = null
        curlState = null
        isSettling = false
    }

    // Cancel any in-flight transition on pause, stop, account switch, or scope switch
    DisposableEffect(lifecycleOwner, ownerKey, scopeKey, dataset) {
        val observer = LifecycleEventObserver { _, event ->
            if (event == Lifecycle.Event.ON_PAUSE || event == Lifecycle.Event.ON_STOP) {
                cancelActiveCurl()
            }
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose {
            lifecycleOwner.lifecycle.removeObserver(observer)
            cancelActiveCurl()
        }
    }

    fun commitTargetAtomic(target: PendingFlipTarget) {
        viewModeName = target.mode.name
        cursorYear = target.year
        cursorMonth = target.month
        selectedYear = target.selectedYear
        selectedMonth = target.selectedMonth
        selectedDay = target.selectedDay
        entryElapsedMs = null
        curlState = null
        isSettling = false
        triggerPostCommitReveal()
    }

    fun buildFlipTarget(
        targetMode: RecordCalendarViewMode,
        targetYear: Int,
        targetMonth: Int,
        reverse: Boolean,
        explicitSelectedDay: Int? = null,
    ): PendingFlipTarget {
        val day = explicitSelectedDay ?: if (targetMode == RecordCalendarViewMode.MONTH) {
            pickDefaultDayForPeriod(dataset, targetYear, targetMonth)
        } else {
            selectedDay
        }
        return PendingFlipTarget(
            mode = targetMode,
            year = targetYear,
            month = targetMonth,
            selectedYear = targetYear,
            selectedMonth = targetMonth,
            selectedDay = day,
            reverse = reverse,
        )
    }

    fun runSettleCurl(
        target: PendingFlipTarget,
        fromProgress: Double,
        commit: Boolean,
    ) {
        if (isSettling) return
        entryJob?.cancel()
        entryElapsedMs = null

        val sourceSnap = currentSnapshot
        val targetSnap = buildR3PeriodSnapshot(dataset, target.mode, target.year, target.month)
        val paperH = currentMetricsRef.paperHeightDp

        if (!animationsEnabled) {
            if (commit) commitTargetAtomic(target) else curlState = null
            return
        }

        isSettling = true
        val duration = RecordCalendarR3Math.settleDurationMs(fromProgress, commit)
        settleJob?.cancel()
        val generation = gesture.generation
        settleJob = scope.launch {
            try {
                val startNanos = withFrameNanos { it }
                while (true) {
                    val now = withFrameNanos { it }
                    if (gesture.generation != generation) return@launch
                    val elapsedMs = ((now - startNanos) / 1_000_000.0).coerceAtLeast(0.0)
                    val tVal = RecordCalendarR3Math.settleProgress(fromProgress, commit, elapsedMs)
                    curlState = R3CurlTransitionState(
                        sourceSnapshot = sourceSnap,
                        targetSnapshot = targetSnap,
                        sourceHeightDp = paperH,
                        targetHeightDp = paperH,
                        reverse = target.reverse,
                        t = tVal,
                        selectedYear = selectedYear,
                        selectedMonth = selectedMonth,
                        selectedDay = selectedDay,
                        targetSelectedYear = target.selectedYear,
                        targetSelectedMonth = target.selectedMonth,
                        targetSelectedDay = target.selectedDay,
                    )
                    if (elapsedMs >= duration) {
                        if (commit) {
                            commitTargetAtomic(target)
                        } else {
                            curlState = null
                            isSettling = false
                        }
                        break
                    }
                }
            } finally {
                if (gesture.generation == generation) {
                    curlState = null
                    isSettling = false
                }
            }
        }
    }

    fun startAutoFlip(target: PendingFlipTarget) {
        if (curlState != null || isSettling || journalOpen) return
        if (gesture.blocked(SystemClock.uptimeMillis())) return
        runSettleCurl(target = target, fromProgress = 0.0, commit = true)
    }

    fun stepPeriod(direction: Int) {
        // Year mode arrows step by FULL YEAR (±12 months)
        val reverse = direction < 0
        if (viewMode == RecordCalendarViewMode.YEAR) {
            val nextY = cursorYear + direction
            startAutoFlip(buildFlipTarget(RecordCalendarViewMode.YEAR, nextY, cursorMonth, reverse))
        } else {
            val (ny, nm) = shiftYearMonth(cursorYear, cursorMonth, direction)
            startAutoFlip(buildFlipTarget(RecordCalendarViewMode.MONTH, ny, nm, reverse))
        }
    }

    fun handleModeChange(newMode: RecordCalendarViewMode) {
        if (newMode == viewMode) return
        val reverse = newMode == RecordCalendarViewMode.MONTH // Month→Year forward, Year→Month reverse
        startAutoFlip(buildFlipTarget(newMode, cursorYear, cursorMonth, reverse))
    }

    fun handleGoToday() {
        val (ty, tm, td) = today
        if (viewMode == RecordCalendarViewMode.MONTH && cursorYear == ty && cursorMonth == tm) {
            selectedYear = ty
            selectedMonth = tm
            selectedDay = td
            return
        }
        startAutoFlip(
            buildFlipTarget(
                targetMode = RecordCalendarViewMode.MONTH,
                targetYear = ty,
                targetMonth = tm,
                reverse = false,
                explicitSelectedDay = td,
            ),
        )
    }

    fun openJournal(year: Int, month: Int, day: Int, envelope: Boolean = false) {
        val recs = dataset.recordsForDay(year, month, day)
        if (recs.isEmpty()) {
            showToast(emptyDay)
            return
        }
        selectedYear = year
        selectedMonth = month
        selectedDay = day
        entryJob?.cancel()
        entryElapsedMs = null
        revealJob?.cancel()
        fanElapsedMs = null
        revealElapsedMs = null
        toastMessage = null
        journal.select(JournalDay(dataset, recs.first().dayKey), envelope)
    }

    fun handleDayTap(year: Int, month: Int, day: Int, inMonth: Boolean, pileCount: Int) {
        if (curlState != null || isSettling || journalOpen) return
        if (gesture.blocked(SystemClock.uptimeMillis())) return
        if (!inMonth) {
            val isForward = (year > cursorYear) || (year == cursorYear && month > cursorMonth)
            startAutoFlip(
                buildFlipTarget(
                    targetMode = RecordCalendarViewMode.MONTH,
                    targetYear = year,
                    targetMonth = month,
                    reverse = !isForward,
                    explicitSelectedDay = day,
                ),
            )
            return
        }
        selectedYear = year
        selectedMonth = month
        selectedDay = day
        if (pileCount > 0) {
            openJournal(year, month, day)
        } else {
            showToast(emptyDay)
        }
    }

    fun handleYearMonthTap(month: Int) {
        if (curlState != null || isSettling || journalOpen) return
        if (gesture.blocked(SystemClock.uptimeMillis())) return
        startAutoFlip(
            buildFlipTarget(
                targetMode = RecordCalendarViewMode.MONTH,
                targetYear = cursorYear,
                targetMonth = month,
                reverse = true, // Year → Month reverses curl back down
            ),
        )
    }

    fun handlePeakClick() {
        if (gesture.blocked(SystemClock.uptimeMillis())) return
        if (curlState != null || isSettling || journalOpen) return
        val peak = currentSnapshot.peak
        if (!peak.enabled) return
        if (viewMode == RecordCalendarViewMode.YEAR) {
            startAutoFlip(
                buildFlipTarget(
                    targetMode = RecordCalendarViewMode.MONTH,
                    targetYear = peak.targetYear,
                    targetMonth = peak.targetMonth,
                    reverse = true,
                ),
            )
        } else {
            val d = peak.targetDay ?: return
            openJournal(peak.targetYear, peak.targetMonth, d, envelope = true)
        }
    }

    val grain = rememberPaperGrainBitmap()
    val latestViewMode by rememberUpdatedState(viewMode)
    val latestCursorYear by rememberUpdatedState(cursorYear)
    val latestCursorMonth by rememberUpdatedState(cursorMonth)
    val latestDataset by rememberUpdatedState(dataset)
    val latestIsSettling by rememberUpdatedState(isSettling)
    val latestJournalOpen by rememberUpdatedState(journalOpen)

    val grainRef = grain

    CompositionLocalProvider(LocalAnchors provides anchors) {
    BoxWithConstraints(Modifier.fillMaxSize()) {
        val viewportW = maxWidth.value
        val viewportH = maxHeight.value
        val metrics = remember(viewportW, viewportH) {
            RecordCalendarR3Math.resolveMetrics(viewportW, viewportH)
        }
        currentMetricsRef = metrics
        val paperWidthDp = (viewportW - metrics.horizontalMarginDp * 2f).coerceAtLeast(240f).dp
        val needVerticalScroll = viewportH < 720f

        val calendarClock = remember(journal.scene) { Timeline(journal.scene) }
        Box(Modifier.fillMaxSize().then(if (journalOpen) Modifier.clearAndSetSemantics { } else Modifier)
            .graphicsLayer {
                alpha = when (journal.scene) {
                    Scene.Open -> 1f - .72f * calendarClock.calendar(journal.elapsed)
                    Scene.Close -> .28f + .72f * calendarClock.calendar(journal.elapsed)
                    else -> 1f
                }
            }) {
        // 1. Shared static Aqua Glass backdrop (zero animated water / bubbles)
        AquaGlassStaticArchiveBackdrop()

        // 2. Main page layout (unclipped vertically so curl back-sheet rises freely above paper!)
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(
                    top = safeInsets.calculateTopPadding(),
                    bottom = safeInsets.calculateBottomPadding(),
                )
                .then(if (needVerticalScroll) Modifier.verticalScroll(rememberScrollState()) else Modifier),
        ) {
            // Top bar (49dp)
            R3TopBar(
                onBack = onBack,
                onToday = { handleGoToday() },
            )

            // Stats bar (82dp / 72dp compact) — NO glass box card
            R3TopStatsBar(
                mode = viewMode,
                stats = currentSnapshot.stats,
                metrics = metrics,
                revealElapsedMs = revealElapsedMs,
                modifier = Modifier.padding(horizontal = metrics.horizontalMarginDp.dp),
            )

            // Paper stack area with drag-to-scrub gesture detector
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = metrics.horizontalMarginDp.dp)
                    .padding(top = 10.dp)
                    .pointerInput(ownerKey, scopeKey, dataset) {
                        awaitEachGesture {
                            val down = awaitFirstDown(requireUnconsumed = false, pass = PointerEventPass.Initial)
                            if (latestIsSettling || latestJournalOpen) return@awaitEachGesture
                            val primaryId: PointerId = down.id
                            val downPos = down.position
                            val downTimeMs = down.uptimeMillis
                            val initial = gesture.generation
                            var liftedAt = downTimeMs
                            var drag: Long? = null
                            var lockedAxis: Int = 0 // 0=unlocked, 1=X, 2=Y
                            var dirSign = 1.0 // +1 = forward (next), -1 = reverse (prev)
                            var currentFrom = 0.0
                            var activeTarget: PendingFlipTarget? = null
                            var sourceSnap: R3PeriodSnapshot? = null
                            var targetSnap: R3PeriodSnapshot? = null
                            var canceled = false

                            try {

                                while (true) {
                                    val event = awaitPointerEvent(pass = PointerEventPass.Initial)
                                    val pointer = event.changes.firstOrNull { it.id == primaryId }
                                    if (pointer == null || gesture.generation != (drag ?: initial)) {
                                        canceled = true
                                        break
                                    }
                                    if (pointer.changedToUpIgnoreConsumed()) {
                                            canceled = pointer.isConsumed || event.changes.any { it.pressed }
                                            liftedAt = pointer.uptimeMillis
                                        break
                                    }
                                    if (!pointer.pressed) {
                                        canceled = true
                                        break
                                    }
                                    // Ignore secondary pointers; never swap primary pointer
                                    if (lockedAxis == 0) {
                                        val dxPx = downPos.x - pointer.position.x
                                        val dyPx = downPos.y - pointer.position.y
                                        val distDp = hypot(dxPx.toDouble(), dyPx.toDouble()) / density
                                        if (distDp >= 8.0) {
                                            // Lock dominant axis; equal picks Y
                                            lockedAxis = if (abs(dxPx) > abs(dyPx)) 1 else 2
                                            val primaryDelta = if (lockedAxis == 1) dxPx else dyPx
                                            dirSign = if (primaryDelta >= 0f) 1.0 else -1.0
                                            val isForward = dirSign > 0.0
                                            val vm = latestViewMode
                                            val cy = latestCursorYear
                                            val cm = latestCursorMonth
                                            val ds = latestDataset
                                            val t = if (vm == RecordCalendarViewMode.YEAR) {
                                                val ny = cy + if (isForward) 1 else -1
                                                val day = selectedDay
                                                PendingFlipTarget(vm, ny, cm, ny, cm, day, reverse = !isForward)
                                            } else {
                                                val (ny, nm) = shiftYearMonth(cy, cm, if (isForward) 1 else -1)
                                                val day = pickDefaultDayForPeriod(ds, ny, nm)
                                                PendingFlipTarget(vm, ny, nm, ny, nm, day, reverse = !isForward)
                                            }
                                            activeTarget = t
                                            sourceSnap = buildR3PeriodSnapshot(ds, vm, cy, cm)
                                            targetSnap = buildR3PeriodSnapshot(ds, t.mode, t.year, t.month)
                                            entryJob?.cancel()
                                            entryElapsedMs = null
                                            drag = gesture.begin()
                                            pointer.consume()
                                        }
                                    } else {
                                        val dxPx = downPos.x - pointer.position.x
                                        val dyPx = downPos.y - pointer.position.y
                                        val lockedDeltaDp = ((if (lockedAxis == 1) dxPx else dyPx) / density).toDouble()
                                        currentFrom = RecordCalendarR3Math.dragProgress(lockedDeltaDp * dirSign)
                                        val src = sourceSnap
                                        val dst = targetSnap
                                        val tgt = activeTarget
                                        if (src != null && dst != null && tgt != null) {
                                            val ph = currentMetricsRef.paperHeightDp
                                            curlState = R3CurlTransitionState(
                                                sourceSnapshot = src,
                                                targetSnapshot = dst,
                                                sourceHeightDp = ph,
                                                targetHeightDp = ph,
                                                reverse = tgt.reverse,
                                                t = currentFrom,
                                                selectedYear = selectedYear,
                                                selectedMonth = selectedMonth,
                                                selectedDay = selectedDay,
                                                targetSelectedYear = tgt.selectedYear,
                                                targetSelectedMonth = tgt.selectedMonth,
                                                targetSelectedDay = tgt.selectedDay,
                                            )
                                        }
                                        pointer.consume()
                                    }
                                    if (pointer.isConsumed && event.changes.size == 1 && !pointer.pressed) {
                                        break
                                    }
                                }


                                val tgt = activeTarget
                                val token = drag
                                if (!canceled && token != null && tgt != null && gesture.release(token, liftedAt)) {
                                    val commit = RecordCalendarR3Math.shouldCommitCurl(currentFrom, liftedAt - downTimeMs, false)
                                    runSettleCurl(target = tgt, fromProgress = currentFrom, commit = commit)
                                }
                            } finally {
                                if (drag == gesture.generation && gesture.dragging) cancelActiveCurl()
                            }
                        }
                    },
            ) {
                val activeCurl = curlState
                if (activeCurl != null) {
                    R3CurlAnimatedPaper(
                        state = activeCurl,
                        today = today,
                        metrics = metrics,
                        paperWidthDp = paperWidthDp,
                        grain = grainRef,
                        resolveImageUrl = resolveImageUrl,
                        accessToken = accessToken,
                        cacheScopeTag = cacheScopeTag,
                    )
                } else {
                    Box(Modifier.fillMaxWidth().height(metrics.paperHeightDp.dp)) {
                        R3BackingSheetsStack(
                            paperCornerDp = metrics.paperCornerDp.dp,
                            modifier = Modifier.fillMaxSize(),
                        )
                        R3CalendarPaperFace(
                            snapshot = currentSnapshot,
                            selectedYear = selectedYear,
                            selectedMonth = selectedMonth,
                            selectedDay = selectedDay,
                            today = today,
                            metrics = metrics,
                            paperHeightDp = metrics.paperHeightDp.dp,
                            grain = grainRef,
                            resolveImageUrl = resolveImageUrl,
                            accessToken = accessToken,
                            cacheScopeTag = cacheScopeTag,
                            interactive = !isSettling && !journalOpen,
                            entryElapsedMs = entryElapsedMs,
                            onPrevious = { stepPeriod(-1) },
                            onNext = { stepPeriod(+1) },
                            onModeChange = { handleModeChange(it) },
                            onDayTap = { y, m, d, inM, count -> handleDayTap(y, m, d, inM, count) },
                            onYearMonthTap = { m -> handleYearMonthTap(m) },
                        )
                        R3BindingRingsOverlay(paperWidthDp = paperWidthDp)
                    }
                }
            }

            // Bottom frosted overview capsule (44:56)
            Spacer(Modifier.height(metrics.capsuleGapDp.dp))
            R3OverviewCapsule(
                snapshot = currentSnapshot,
                metrics = metrics,
                revealElapsedMs = revealElapsedMs,
                fanElapsedMs = fanElapsedMs,
                resolveImageUrl = resolveImageUrl,
                accessToken = accessToken,
                cacheScopeTag = cacheScopeTag,
                onPeakClick = { handlePeakClick() },
                modifier = Modifier.padding(horizontal = metrics.horizontalMarginDp.dp),
            )

            if (scopedContext?.isFiltered == true) {
                Text(
                    text = "当前筛选范围 · ${dataset.totalUniqueRecords}条鱼获",
                    color = R3Palette.InkSecondary,
                    fontSize = 11.5.sp,
                    textAlign = TextAlign.Center,
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(top = 8.dp, bottom = 4.dp),
                )
            }
            if (needVerticalScroll) {
                Spacer(Modifier.height(16.dp))
            }
        }

        // 3. Empty-day toast (~1400ms)
        val msg = toastMessage
        if (msg != null) {
            Box(
                modifier = Modifier
                    .align(Alignment.BottomCenter)
                    .padding(bottom = safeInsets.calculateBottomPadding() + 26.dp)
                    .clip(RoundedCornerShape(20.dp))
                    .background(Color(0xE0073F42))
                    .padding(horizontal = 18.dp, vertical = 9.dp)
                    .semantics { liveRegion = androidx.compose.ui.semantics.LiveRegionMode.Polite }
                    .testTag("r3_empty_day_toast"),
            ) {
                Text(
                    text = msg,
                    color = Color.White,
                    fontSize = 14.sp,
                    fontWeight = FontWeight.Medium,
                )
            }
        }

        }
        if (day != null) {
            JournalPage(journal, day, dataset, catches, anchors, resolveImageUrl, accessToken, onCatch) { next ->
                cursorYear = next.year
                cursorMonth = next.month
                selectedYear = next.year
                selectedMonth = next.month
                selectedDay = next.day
            }
        }
    }
    }
}

@Composable
private fun R3TopBar(
    onBack: () -> Unit,
    onToday: (() -> Unit)?,
) {
    Box(
        modifier = Modifier
            .fillMaxWidth()
            .height(49.dp)
            .padding(horizontal = 8.dp),
    ) {
        Box(
            modifier = Modifier
                .align(Alignment.CenterStart)
                .size(48.dp)
                .clip(RoundedCornerShape(24.dp))
                .testTag("r3_back_button")
                .semantics { contentDescription = "返回" }
                .clickable(role = Role.Button, onClick = onBack),
            contentAlignment = Alignment.Center,
        ) {
            Icon(
                imageVector = Icons.AutoMirrored.Rounded.ArrowBack,
                contentDescription = null,
                tint = R3Palette.InkPrimary,
                modifier = Modifier.size(23.dp),
            )
        }
        Text(
            text = "鱼获日历",
            color = R3Palette.InkPrimary,
            fontSize = 21.sp,
            fontWeight = FontWeight.Bold,
            maxLines = 1,
            modifier = Modifier
                .align(Alignment.Center)
                .testTag("r3_screen_title"),
        )
        if (onToday != null) {
            Box(
                modifier = Modifier
                    .align(Alignment.CenterEnd)
                    .height(48.dp)
                    .widthIn(min = 56.dp)
                    .clip(RoundedCornerShape(24.dp))
                    .testTag("r3_today_button")
                    .semantics { contentDescription = "回到今天" }
                    .clickable(role = Role.Button, onClick = onToday)
                    .padding(horizontal = 10.dp),
                contentAlignment = Alignment.Center,
            ) {
                Text(
                    text = "今天",
                    color = R3Palette.AccentTeal,
                    fontSize = 15.sp,
                    fontWeight = FontWeight.SemiBold,
                )
            }
        }
    }
}

@Composable
private fun R3TopStatsBar(
    mode: RecordCalendarViewMode,
    stats: R3PeriodStats,
    metrics: RecordCalendarR3Math.Metrics,
    revealElapsedMs: Double?,
    modifier: Modifier = Modifier,
) {
    val firstLabel = if (mode == RecordCalendarViewMode.YEAR) "全年记录" else "本月记录"
    Row(
        modifier = modifier
            .fillMaxWidth()
            .height(metrics.statsHeightDp.dp)
            .testTag("r3_top_stats"),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        R3StatColumn(
            value = stats.days,
            unit = "天",
            label = firstLabel,
            revealIndex = 0,
            revealElapsedMs = revealElapsedMs,
            tag = "r3_stat_days",
            modifier = Modifier.weight(1f),
        )
        Box(
            Modifier
                .width(1.dp)
                .height(26.dp)
                .background(Color(0x362B706C)),
        )
        R3StatColumn(
            value = stats.catches,
            unit = "条",
            label = "鱼获总数",
            revealIndex = 1,
            revealElapsedMs = revealElapsedMs,
            tag = "r3_stat_catches",
            modifier = Modifier.weight(1f),
        )
        Box(
            Modifier
                .width(1.dp)
                .height(26.dp)
                .background(Color(0x362B706C)),
        )
        R3StatColumn(
            value = stats.confirmedSpecies,
            unit = "种",
            label = "鱼种数",
            revealIndex = 2,
            revealElapsedMs = revealElapsedMs,
            tag = "r3_stat_species",
            modifier = Modifier.weight(1f),
        )
    }
}

@Composable
private fun R3StatColumn(
    value: Int,
    unit: String,
    label: String,
    revealIndex: Int,
    revealElapsedMs: Double?,
    tag: String,
    modifier: Modifier = Modifier,
) {
    val reveal = revealElapsedMs?.let { RecordCalendarR3Math.evaluateStatReveal(revealIndex, it) }
    Column(
        modifier = modifier
            .graphicsLayer {
                if (reveal != null) {
                    alpha = reveal.alpha.toFloat().coerceIn(0f, 1f)
                    translationY = reveal.dyDp.dp.toPx()
                }
            }
            .testTag(tag),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.Center,
    ) {
        Row(
            verticalAlignment = Alignment.Bottom,
            horizontalArrangement = Arrangement.spacedBy(2.dp),
        ) {
            Text(
                text = value.toString(),
                color = R3Palette.InkPrimary,
                fontSize = 29.sp,
                lineHeight = 32.sp,
                fontWeight = FontWeight.Bold,
            )
            Text(
                text = unit,
                color = R3Palette.InkSecondary,
                fontSize = 13.sp,
                lineHeight = 16.sp,
                modifier = Modifier.padding(bottom = 3.dp),
            )
        }
        Spacer(Modifier.height(2.dp))
        Text(
            text = label,
            color = R3Palette.InkSecondary,
            fontSize = 12.5.sp,
            lineHeight = 15.sp,
        )
    }
}

internal class CurlGesture {
    var generation = 0L
        private set
    var dragging = false
        private set
    private var until = 0L

    fun begin(): Long {
        dragging = true
        return ++generation
    }

    fun blocked(now: Long) = dragging || now < until

    fun release(token: Long, now: Long): Boolean {
        if (!dragging || token != generation) return false
        dragging = false
        until = now + 150L
        return true
    }

    fun cancel() {
        generation++
        dragging = false
        until = 0L
    }
}
