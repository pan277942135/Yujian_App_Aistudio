package com.yujian.ai.ui.recorddate

import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.net.Uri
import android.os.SystemClock
import android.util.Log
import androidx.activity.ComponentActivity
import androidx.activity.compose.BackHandler
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.animation.EnterTransition
import androidx.compose.animation.ExitTransition
import androidx.compose.foundation.layout.Box
import androidx.compose.runtime.*
import androidx.compose.ui.ExperimentalComposeUiApi
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.*
import androidx.navigation.compose.*
import androidx.test.core.app.ActivityScenario
import androidx.test.platform.app.InstrumentationRegistry
import androidx.test.uiautomator.*
import com.yujian.ai.catches.RemoteCatch
import com.yujian.ai.ui.mycatches.MyCatchesCalendarScope
import com.yujian.ai.ui.recorddate.journal.*
import com.yujian.ai.ui.recorddetail.*
import kotlinx.coroutines.*
import org.json.JSONArray
import org.junit.Assert.*
import org.junit.Test
import java.io.File
import java.util.TimeZone

@OptIn(ExperimentalComposeUiApi::class)
class JournalRuntimeTest {
    private val instrumentation = InstrumentationRegistry.getInstrumentation()
    private val device = UiDevice.getInstance(instrumentation)
    private val args = InstrumentationRegistry.getArguments()
    private val sample = args.getString("journalSamples") == "true"
    private val root = File(instrumentation.targetContext.cacheDir,"samples")
    private val stickers = mutableMapOf<String, File>()
    private val owner = "guest:journal-instrumentation"
    private val records by lazy {
        if (sample) {
            val rows = JSONArray(File(root,"rows.json").readText())
            check(rows.length() == 200)
            List(rows.length()) { index ->
                val r = rows.getJSONObject(index)
                val id = r.getString("id")
                val name = r.getString("name")
                val path = r.getString("path")
                val cut = r.getString("decor")
                if (cut.isNotEmpty()) stickers[id] = File(root,cut)
                RemoteCatch(id, if (path.isEmpty()) "" else File(root,path).absolutePath,
                    name,name,1f,"",r.getString("local"),"",
                    if (r.isNull("cm")) null else r.getDouble("cm").toFloat(),
                    if (r.isNull("kg")) null else r.getDouble("kg").toFloat())
            }
        } else List(23) {
            val day = when { it < 4 -> 26; it == 4 -> 23; it < 13 -> 19
                it < 18 -> 12; it < 21 -> 6; else -> 2 }
            RemoteCatch("item$it", "", "s", "鱼", 1f, "", "2026-12-${day.toString().padStart(2,'0')}T12:00:00Z", "")
        }
    }

    private val stepping by lazy { args.getString("journalClock") == "steps" }
    private val times by lazy {
        File(root, "times.csv").readLines().drop(1).groupBy({ it.substringBefore(',') },
            { it.split(',')[1].toInt() }).entries.toList()
    }
    @Volatile private var started = 0
    @Volatile private var stopped = 0
    private lateinit var decor: android.view.View

    private suspend fun waitForCommit() {
        repeat(2) { withFrameNanos { } }
        if (android.os.Build.VERSION.SDK_INT >= 29 && decor.isHardwareAccelerated) {
            val committed = CompletableDeferred<Unit>()
            decor.viewTreeObserver.registerFrameCommitCallback { committed.complete(Unit) }
            decor.postInvalidateOnAnimation()
            withTimeout(8000) { committed.await() }
            // The buffer has reached the render queue. Give the compositor a
            // chance to present it before UiAutomation samples the display.
            repeat(2) { withFrameNanos { } }
        }
    }

    private val steps = JournalClock { duration, enabled, draw ->
        check(enabled)
        val idx = started++
        try {
            times.getOrNull(idx)?.let { (key, samples) ->
                for (ms in samples) {
                    check(ms in 0..duration)
                    draw(ms)
                    waitForCommit()
                    withContext(Dispatchers.IO) { shot("frame_${key}_$ms") }
                }
            }
            draw(duration)
        } finally {
            stopped++
        }
    }
    private fun afterInput(wait: Long, before: Int) {
        if (stepping) {
            val start = SystemClock.uptimeMillis()
            while (stopped == before && SystemClock.uptimeMillis() - start < 60000) Thread.sleep(100)
            check(stopped == before+1) { "no motion after $before" }
            Thread.sleep(600)
        } else Thread.sleep(wait)
    }
    private fun node(tag: String) = requireNotNull(device.wait(Until.findObject(By.res(tag)), 18000)) {
        "Missing tag $tag"
    }
    private fun tap(tag: String, wait: Long = 1750) {
        val center = node(tag).visibleCenter
        Log.i("JournalTest","tap $tag ${SystemClock.elapsedRealtime()} $center")
        val before = stopped
        check(device.click(center.x,center.y))
        afterInput(wait,before)
    }
    private fun shot(name: String) {
        if (!sample) return
        val dir = File(root.parentFile, "captures").apply { mkdirs() }
        val bitmap = instrumentation.uiAutomation.takeScreenshot()
        File(dir,"$name.png").outputStream().use { bitmap.compress(Bitmap.CompressFormat.PNG,100,it) }
    }
    private fun back() {
        Log.i("JournalTest","back ${SystemClock.elapsedRealtime()}")
        val before = stopped
        device.pressBack()
        afterInput(2100,before)
    }
    private fun run(missing: Boolean = false, limit: Int? = null, expand: Boolean = false, delayed: Boolean = false,
                    boundaries: Boolean = false, block: () -> Unit) {
        val zone = TimeZone.getDefault()
        TimeZone.setDefault(TimeZone.getTimeZone("Asia/Shanghai"))
        try {
            val data = if (boundaries) {
                val pair = records.filter { it.capturedAt.startsWith("2026-12-02") }
                pair + pair.first().copy(id = "november", capturedAt = "2026-11-30T12:00:00Z")
            } else if (expand) {
                val originals = records.filter { it.capturedAt.startsWith("2026-12-26") }
                List(50) { i -> originals[i % originals.size].copy(id = "repeat-$i") }
            } else records
            val filter = limit?.let { n ->
                data.filter { it.capturedAt.startsWith("2026-12-26") }.take(n).map { it.id }.toSet()
            }
            val reader = CutoutReader { _,_,row,_,_ ->
                if (delayed) {
                    val i = data.indexOf(row)
                    Thread.sleep(listOf(100L,400L,1200L)[i % 3])
                    if (i % 3 == 1) throw java.io.IOException("synthetic decode failure")
                }
                stickers[row.id]?.let { BitmapFactory.decodeFile(it.path) }
            }
            ActivityScenario.launch(ComponentActivity::class.java).use { scenario ->
                scenario.onActivity { activity ->
                    decor = activity.window.decorView
                    activity.enableEdgeToEdge()
                    activity.setContent {
                        val nav = rememberNavController()
                        Box(Modifier.semantics { testTagsAsResourceId = true }) {
                            CompositionLocalProvider(LocalCutoutReader provides reader,
                                LocalJournalClock provides if (stepping) steps else LocalJournalClock.current) {
                                JournalTransitionHost(owner) { host ->
                                    NavHost(nav, "calendar", enterTransition={ EnterTransition.None },
                                        exitTransition={ ExitTransition.None }) {
                                        composable("calendar") { entry ->
                                            CompositionLocalProvider(LocalCalendarEntry provides entry) {
                                                RecordCalendarScreen(data, { "file://$it" }, "",
                                                    { nav.navigate("catch/${Uri.encode(it)}") }, {},
                                                    MyCatchesCalendarScope(2026,12,filter,filter != null),
                                                    isScopedMissing=missing, ownerKey=owner)
                                            }
                                        }
                                        composable(FishRecordDetailRoute) { entry ->
                                            val id = entry.arguments?.getString("catchId").orEmpty()
                                            val record = data.first { it.id == id }
                                            val trip = remember(entry) { host.bind(entry,nav.previousBackStackEntry,id) }
                                            JournalDetail(trip,entry,record,{ nav.popBackStack() }) { back,box,draw ->
                                                BackHandler { back() }
                                                FishRecordDetailScreen(
                                                    uiState=FishRecordDetailPresentation.resolve(id,data,false,null),
                                                    initialSection="",imageUrlFor={ "file://${it.imageUrl}" },
                                                    bsideUrlFor={ null },accessToken="",onBack=back,onRetry={},
                                                    onOpenFishGuide={},onShare={},onEditRecord={},onAddMedia={},
                                                    onContinuePhoto={},onRecordVideo={},onGenerateMemory=null,
                                                    onRefreshBsideStatus={ false },fromHome=trip != null,
                                                    onDirectBox={ box(it.box) },onRequestBack=back,ownerScope=owner,
                                                    onFirstPhotoDrawn=draw)
                                            }
                                        }
                                    }
                                }
                            }
                        }
                    }
                }
                block()
            }
        } finally { TimeZone.setDefault(zone) }
    }

    @Test fun missingScope() = run(true) {
        node("r3_scoped_missing_guard")
        assertFalse(device.hasObject(By.res("r3_top_stats")))
        shot("scope")
    }

    @Test fun journalFlow() = run {
        node("r3_day_2026-12-26")
        Thread.sleep(1800)
        shot("00_calendar")
        tap("r3_day_2026-12-26",2400)
        node("journal")
        shot("01_four")
        tap(if (sample) "journal_Sticker_0" else "journal_Photo_0",2500)
        node("detail_note_edit_button")
        shot("02_detail")
        back()
        node("journal")
        shot("03_restored")
        tap("journal_day_2026-12-23")
        shot("04_single")
        tap("journal_close")
        shot("05_calendar")
        tap("r3_peak_envelope",2300)
        node("journal")
        shot("06_peak")
        val h = device.displayHeight
        if (!sample) {
            node("journal_day_2026-12-19")
            node("journal_summary_8")
        }
        val safeBottom = h - 35 * instrumentation.targetContext.resources.displayMetrics.density
        val viewport = node("journal_entries").visibleBounds
        val tag = "journal_Photo_7"
        fun currentBounds(): android.graphics.Rect? {
            // A recycled lazy item can be absent from the accessibility snapshot.
            // Read the tag and clipped bounds from the live Compose tree on the UI thread.
            var box: android.graphics.Rect? = null
            instrumentation.runOnMainSync {
                fun inspect(node: SemanticsNode) {
                    val name = node.config.getOrNull(SemanticsProperties.TestTag)
                    if (name == "journal_entries") {
                        val range = node.config.getOrNull(SemanticsProperties.VerticalScrollAxisRange)
                        Log.i("JournalTest", "scroll=${range?.value?.invoke()} max=${range?.maxValue?.invoke()}")
                    }
                    if (name == tag) {
                        val bounds = node.boundsInWindow
                        val rect = android.graphics.Rect(bounds.left.toInt(), bounds.top.toInt(),
                            kotlin.math.ceil(bounds.right).toInt(), kotlin.math.ceil(bounds.bottom).toInt())
                        if (rect.intersect(viewport)) box = rect
                    }
                    node.children.forEach { inspect(it) }
                }
                fun visit(view: android.view.View) {
                    if (view is androidx.compose.ui.node.RootForTest) {
                        inspect(view.semanticsOwner.unmergedRootSemanticsNode)
                    } else if (view is android.view.ViewGroup) {
                        for (index in 0 until view.childCount) visit(view.getChildAt(index))
                    }
                }
                visit(decor)
            }
            return box
        }
        fun stableRow(): android.graphics.Rect {
            var last: android.graphics.Rect? = null
            var stable: android.graphics.Rect? = null
            device.waitForIdle()
            val deadline = SystemClock.uptimeMillis() + 18000
            while (SystemClock.uptimeMillis() < deadline) {
                val now = currentBounds()
                if (now != null && now == last && now.bottom < safeBottom) {
                    stable = now
                    break
                }
                last = now
                SystemClock.sleep(80)
            }
            return checkNotNull(stable)
        }
        Log.i("JournalTest", "viewport=$viewport initial=${currentBounds()}")
        for (attempt in 0 until 8) {
            val bounds = currentBounds()
            if (bounds != null && bounds.bottom < safeBottom) break
            val x = viewport.left + viewport.width() / 4
            check(device.swipe(x, viewport.bottom - viewport.height()/8, x,
                viewport.top + viewport.height()/8, 32))
            device.waitForIdle()
        }
        shot("07_bottom")
        val before = stableRow()
        check(before.bottom < h - 35 * instrumentation.targetContext.resources.displayMetrics.density)
        Log.i("JournalTest", "live $tag=$before exported=${device.hasObject(By.res(tag))}")
        val motionCount = stopped
        check(device.click(before.centerX(),before.centerY()))
        afterInput(2500,motionCount)
        node("detail_note_edit_button")
        shot("08_detail")
        back()
        node("journal")
        val after = stableRow()
        Log.i("JournalTest","row7 $before $after")
        assertTrue(kotlin.math.abs(before.top-after.top) <= 2*instrumentation.targetContext.resources.displayMetrics.density)
        shot("09_return")
        tap("journal_next_week")
        shot("10_week")
        tap(if (sample) "journal_Sticker_0" else "journal_Photo_0",2500)
        node("detail_note_edit_button")
        shot("11_single")
        back()
        node("journal")
        back()
        node("r3_day_2026-12-23")
    }

    @Test fun dayGesturesAndClose() = run {
        val w = device.displayWidth
        val h = device.displayHeight
        node("r3_day_2026-12-26")
        Thread.sleep(1300)
        tap("r3_day_2026-12-26",2300)
        node("journal")
        device.swipe(w/3,h/2,w*4/5,h/2,28)
        Thread.sleep(1700)
        node("journal_day_2026-12-23")
        shot("gesture_right")
        node("journal_summary_1")
        device.swipe(w*4/5,h/2,w/3,h/2,28)
        Thread.sleep(1700)
        shot("gesture_left")
        node("journal_summary_4")
        tap("journal_prev_week")
        node("journal_day_2026-12-19")
        shot("gesture_prev")
        device.swipe(w/14,h*3/4,w/14,h/3,24)
        Thread.sleep(1700)
        node("journal_day_2026-12-23")
        shot("gesture_next")
        tap("journal_back")
        node("r3_day_2026-12-23")
        shot("gesture_close")
    }

    @Test fun annualAndEmpty() = run {
        node("r3_mode_year")
        Thread.sleep(1500)
        tap("r3_mode_year")
        node("r3_year_month_12")
        shot("year")
        tap("r3_peak_envelope")
        node("r3_day_2026-12-26")
        assertFalse(device.hasObject(By.res("journal")))
        tap("r3_day_2026-12-25",260)
        node("r3_empty_day_toast")
        shot("empty")
        assertFalse(device.hasObject(By.res("journal")))
    }

    @Test fun displaySize() = run {
        node("r3_day_2026-12-26")
        Thread.sleep(1200)
        tap("r3_day_2026-12-26",2200)
        node("journal")
        shot("four")
        tap("journal_day_2026-12-23")
        shot("single")
        tap("journal_prev_week")
        node("journal_day_2026-12-19")
        tap("journal_day_2026-12-19")
        shot("long")
        val w = device.displayWidth
        val h = device.displayHeight
        repeat(2) {
            device.swipe(w/2,h*4/5,w/2,h/3,24)
            Thread.sleep(1000)
        }
        node("journal_Photo_7")
        shot("bottom")
        back()
        node("r3_day_2026-12-19")
        shot("calendar")
    }

    @Test fun repeatedVisits() = run {
        val w = device.displayWidth
        val h = device.displayHeight
        val count = args.getString("journalIterations")?.toInt() ?: 1
        val pause = if (android.provider.Settings.Global.getFloat(
                instrumentation.targetContext.contentResolver, "animator_duration_scale", 1f) == 0f) 400L else 1800L
        node("r3_peak_envelope")
        Thread.sleep(1500)
        repeat(count) { index ->
            tap("r3_peak_envelope",pause+450)
            node("journal")
            check(device.swipe(w/2,h*4/5,w/2,h/3,24))
            Thread.sleep(900)
            tap("journal_next_week",pause)
            node("journal_day_2026-12-23")
            tap("journal_close",pause)
            node("r3_peak_envelope")
            val mem = android.os.Debug.MemoryInfo()
            android.os.Debug.getMemoryInfo(mem)
            Log.i("JournalTest","cycle=${index+1} pssKb=${mem.totalPss} java=${mem.dalvikPss} native=${mem.nativePss} graphics=${mem.getMemoryStat("summary.graphics")}")
            if (index == count-1) shot("cycles")
        }
    }

    @Test fun scopedTrip() = run(limit = 2) {
        node("r3_day_2026-12-26")
        Thread.sleep(1400)
        shot("filterCalendar")
        tap("r3_day_2026-12-26",2300)
        node("journal")
        node("journal_summary_2")
        shot("filterTwo")
        tap(if (sample) "journal_Sticker_0" else "journal_Photo_0",2500)
        node("detail_note_edit_button")
        back()
        node("journal")
        node("journal_summary_2")
        shot("filterReturn")
        back()
        node("r3_day_2026-12-26")
        shot("filterClosed")
    }

    @Test fun oddAndPairLayouts() = run {
        for ((day,n) in listOf("12" to 5,"06" to 3,"02" to 2)) {
            node("r3_day_2026-12-$day")
            Thread.sleep(1600)
            tap("r3_day_2026-12-$day",2200)
            node("journal")
            node("journal_summary_$n")
            shot("layout$n")
            if (n == 5) {
                val w = device.displayWidth
                val h = device.displayHeight
                device.swipe(w/2,h*4/5,w/2,h/3,25)
                Thread.sleep(1000)
                node(if (sample) "journal_Sticker_4" else "journal_Photo_4")
                shot("lastOdd")
            }
            back()
        }
    }

    @Test fun sameRecordPhotoThenSticker() = run {
        node("r3_day_2026-12-23")
        Thread.sleep(1500)
        tap("r3_day_2026-12-23",2200)
        for (part in if (sample) listOf("Photo","Sticker","note") else listOf("Photo","note")) {
            tap("journal_${part}_0",2500)
            node("detail_note_edit_button")
            shot("single_$part")
            back()
            node("journal")
            node("journal_summary_1")
        }
    }

    @Test fun fiftyEntriesAndShortDrag() = run(expand = true) {
        val w = device.displayWidth
        val h = device.displayHeight
        val dp = instrumentation.targetContext.resources.displayMetrics.density
        node("r3_day_2026-12-26")
        Thread.sleep(1600)
        tap("r3_day_2026-12-26",2500)
        node("journal_summary_50")
        node("journal_entries")
        device.swipe(w/2,h/2,w/2+(30*dp).toInt(),h/2,10)
        Thread.sleep(800)
        node("journal_summary_50")
        shot("fiftyTop")
        for (index in 0..17) {
            if (device.hasObject(By.res("journal_note_49"))) break
            check(device.swipe(w/2,h*4/5,w/2,h/4,14))
            Thread.sleep(700)
        }
        node("journal_note_49")
        node("journal_summary_50")
        shot("fiftyLast")
        back()
        node("r3_day_2026-12-26")
    }

    @Test fun slowAndFailedArt() = run(delayed = true) {
        node("r3_day_2026-12-26")
        Thread.sleep(1800)
        tap("r3_day_2026-12-26",2200)
        node("journal_summary_4")
        node("journal_Photo_2")
        shot("failed")
        tap("journal_day_2026-12-23")
        node("journal_summary_1")
        shot("delayed")
        back()
        node("r3_day_2026-12-23")
    }

    @Test fun calendarBoundaries() = run(boundaries = true) {
        node("r3_day_2026-12-26")
        val w = device.displayWidth
        val y = device.displayHeight/2
        val dp = instrumentation.targetContext.resources.displayMetrics.density
        Thread.sleep(2000)
        check(device.swipe(w/2,y,w/2+(23*dp).toInt(),y,30))
        Thread.sleep(1700)
        node("r3_day_2026-12-26")
        assertFalse(device.hasObject(By.res("journal")))
        shot("lightDrag")
        check(device.swipe(w/5,y,w*4/5,y,25))
        node("r3_day_2026-11-16")
        Thread.sleep(1700)
        shot("november")
        check(device.swipe(w*4/5,y,w/5,y,22))
        node("r3_day_2026-12-26")
        Thread.sleep(1600)
        shot("december")
        tap("r3_day_2026-12-02",2500)
        node("journal_summary_2")
        tap("journal_day_2026-11-30",2100)
        node("journal_summary_1")
        shot("acrossMonth")
        back()
        node("r3_day_2026-11-16")
        // Compose 1.7 exposes selected for a Button as AccessibilityNodeInfo.checked.
        // Only Role.Tab is surfaced as AccessibilityNodeInfo.selected.
        assertTrue(node("r3_day_2026-11-30").isChecked)
        assertFalse(node("r3_day_2026-11-29").isChecked)
        shot("novemberRestored")
        tap("r3_day_2026-12-01",2300)
        node("r3_day_2026-12-26")
        assertFalse(device.hasObject(By.res("journal")))
        tap("r3_next_period_button",2300)
        node("r3_day_2027-01-15")
        shot("emptyMonth")
        assertFalse(node("r3_peak_envelope").isEnabled)
    }
}
