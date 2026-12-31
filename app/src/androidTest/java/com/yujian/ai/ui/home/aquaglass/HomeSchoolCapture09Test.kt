package com.yujian.ai.ui.home.aquaglass

import android.os.SystemClock
import android.util.Log
import android.view.accessibility.AccessibilityNodeInfo
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.test.core.app.ActivityScenario
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.yujian.ai.catches.CatchStatistics
import com.yujian.ai.catches.GuestCatchRepository
import com.yujian.ai.session.UserSessionManager
import com.yujian.ai.ui.screens.HomeScreen
import com.yujian.ai.ui.theme.YujianTheme
import java.io.File
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assume.assumeTrue
import org.junit.Test
import org.junit.runner.RunWith

/** Opt-in device measurement. Only supply a guest test archive with playable records. */
@RunWith(AndroidJUnit4::class)
class HomeSchoolCapture09Test {
    @Test fun measureExistingSchool() {
        val input = InstrumentationRegistry.getArguments().getString("realmSampleCount")
        assumeTrue(input in listOf("1", "3", "5"))
        val size = requireNotNull(input).toInt()
        val context = InstrumentationRegistry.getInstrumentation().targetContext
        val owner = "guest:${UserSessionManager(context).guestId()}"
        val records = GuestCatchRepository(context).listCatchesDirect()
        // New saves append to the archive. Compare the same cohort without
        // modifying guest data or silently switching to the latest water scene.
        val limit = InstrumentationRegistry.getArguments().getString("realmArchiveCount")
            ?.toInt() ?: records.size
        require(limit in size..records.size)
        val archive = records.take(limit)
        // Guest storage appends new records. Old rows may have a species
        // label but no playable archive. Use the local file resolver from
        // the guest home and require the same restoration as RealmPage.
        fun localPhoto(path: String?): String? = path?.takeIf { File(it).isFile }?.let { "file://$it" }
        val seen = mutableSetOf<String>()
        val rows = archive.asReversed().asSequence().filter { row ->
            val key = row.schoolKey() ?: return@filter false
            if (key in seen) return@filter false
            val photo = localPhoto(row.imageUrl) ?: return@filter false
            val page = runBlocking { RealmPage.load(context, owner, row, photo, "") }
            try {
                page.playable && seen.add(key)
            } finally {
                page.release()
            }
        }.take(size).toList()
        assertEquals("Missing distinct guest samples", size, rows.size)
        val automation = InstrumentationRegistry.getInstrumentation().uiAutomation
        fun occupants(node: AccessibilityNodeInfo?): Int {
            if (node == null) return 0
            if (node.contentDescription?.toString() == "我的鱼境游鱼" && node.isClickable) {
                return 1 + node.actionList.count { it.label?.startsWith("选择") == true }
            }
            for (index in 0 until node.childCount) {
                val found = occupants(node.getChild(index))
                if (found > 0) return found
            }
            return 0
        }
        // Run on the activity's real frame clock and check actual companion actions.
        ActivityScenario.launch(ComponentActivity::class.java).use { scenario ->
            lateinit var host: ComponentActivity
            scenario.onActivity { activity ->
                host = activity
                activity.setContent {
                    YujianTheme {
                        HomeScreen(
                            nickname = "访客", statistics = CatchStatistics(totalCatches = size, speciesCount = size),
                            recentCatches = rows, resolveImageUrl = ::localPhoto, accessToken = "",
                            isLoggedIn = false, avatarUrl = null, showEmptyState = false, onIdentify = {},
                            onAlbumClick = {}, onLoginClick = {}, onSpeciesClick = {}, onCatchesClick = {},
                            onProfileClick = {}, onCatchClick = {}, initialSelectedCatchId = rows.first().id,
                            ownerScope = owner, onFirstPhotoDrawn = {},
                        )
                    }
                }
            }
            val end = SystemClock.uptimeMillis() + 25_000
            while (occupants(automation.rootInActiveWindow) != size && SystemClock.uptimeMillis() < end) {
                SystemClock.sleep(250)
            }
            assertEquals(size, occupants(automation.rootInActiveWindow))
            Log.i("SchoolCapture09", "ready count=$size")
            // The host records a complete patrol and frame stats within this window.
            try {
                SystemClock.sleep(39_000)
                assertEquals(size, occupants(automation.rootInActiveWindow))
            } finally {
                // Stop the continuous frame clock before ActivityScenario waits for idle.
                host.runOnUiThread { host.finish() }
            }
        }
    }
}
