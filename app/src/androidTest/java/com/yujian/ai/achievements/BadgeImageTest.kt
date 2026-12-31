package com.yujian.ai.achievements

import android.graphics.Bitmap
import android.os.Debug
import android.os.Handler
import android.os.Looper
import android.view.FrameMetrics
import android.view.Window
import android.os.SystemClock
import android.util.Log
import androidx.activity.ComponentActivity
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.size
import androidx.compose.runtime.mutableStateOf
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asAndroidBitmap
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.test.captureToImage
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onAllNodesWithContentDescription
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.unit.dp
import androidx.test.ext.junit.runners.AndroidJUnit4
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.runBlocking
import org.junit.Assert.*
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import java.io.File

@RunWith(AndroidJUnit4::class)
class BadgeImageTest {
    @get:Rule val rule = createAndroidComposeRule<ComponentActivity>()

    private fun Badge.request(px: Int) = BadgeRequest(
        BadgeCatalog.ART, code, key, slot, variant, BadgeUse.JOURNAL, px, true,
        setOfNotNull(species), setOf("B03", "B04"),
    )

    private val catalog by lazy {
        BadgeStore.packaged(rule.activity.assets.open("${BadgeCatalog.ROOT}/catalog.json").use { it.readBytes() })
    }

    @Test fun decodeBothTiersAndTrim() {
        BadgeImages(rule.activity.assets, 2 * 1024 * 1024).use { loader ->
            runBlocking {
                for (b in catalog.badges.values) for (px in listOf(48, 420)) {
                    val request = b.request(px)
                    val start = SystemClock.elapsedRealtimeNanos()
                    val result = coroutineScope { List(3) { async { loader.load(request) } }.awaitAll() }
                    val end = SystemClock.elapsedRealtimeNanos()
                    val cached = loader.load(request)
                    val warm = SystemClock.elapsedRealtimeNanos() - end
                    val image = requireNotNull(cached.bitmap) { b.key }
                    assertEquals(if (px > 96) 512 else 96, cached.tier)
                    assertEquals(if (px > 96) 512 else 96, image.width)
                    assertTrue(image.isPremultiplied)
                    assertTrue(result.all { it.bitmap === image })
                    assertEquals(if (b.key == "yj_badge_e05_neutral") "fallback" else null, cached.reason)
                    Log.i("BadgeLocal", "load $px ${end-start} $warm ${loader.stats()}")
                }
                assertTrue(loader.stats()[2] > 0)
                loader.trim()
                assertEquals(0L, loader.stats()[0])
            }
        }
    }

    @Test fun sevenSizesAndAccountSwitch() {
        val dir = File(rule.activity.cacheDir, "badge-proof").apply { mkdirs() }
        val loader = BadgeImages(rule.activity.assets)
        val times = mutableListOf<Long>()
        val window = rule.activity.window
        val listener = Window.OnFrameMetricsAvailableListener { _, frame, _ ->
            times.add(frame.getMetric(FrameMetrics.TOTAL_DURATION))
        }
        rule.runOnUiThread { window.addOnFrameMetricsAvailableListener(listener, Handler(Looper.getMainLooper())) }
        val owner = BadgeOwner("synthetic", "a", 1)
        val target = mutableStateOf<Badge?>(null)
        val size = mutableStateOf(24)
        val current = mutableStateOf(owner)
        rule.setContent {
            Box(Modifier.size(size.value.dp).background(Color(0xff194453)).testTag("art")) {
                target.value?.let { b -> BadgeImage(loader, current.value, b.request(1), b.key, Modifier.matchParentSize()) }
            }
        }
        fun capture(tag: String): Bitmap {
            val picture = rule.onNodeWithTag("art").captureToImage().asAndroidBitmap()
            File(dir, "$tag.png").outputStream().use { picture.compress(Bitmap.CompressFormat.PNG, 100, it) }
            Log.i("BadgeLocal", "screen $tag pssKiB=${Debug.getPss()}")
            return picture
        }
        try {
            val base = capture("none")
            val focus = listOf("a02_yellowcheek", "a02_redfin_culter", "a02_sharpbelly", "a02_topmouth_culter", "t04", "e08")
            for (dp in listOf(16,20,24,32,48,160,240)) for (suffix in focus) {
                val b = catalog.badges.getValue("yj_badge_$suffix")
                rule.runOnIdle { size.value = dp; target.value = b }
                rule.waitUntil(5000) { rule.onAllNodesWithContentDescription(b.key).fetchSemanticsNodes().size == 1 }
                val image = capture("${suffix}_$dp")
                assertTrue(kotlin.math.abs(image.width - dp * rule.activity.resources.displayMetrics.density) <= 1)
                assertFalse(image.sameAs(base))
            }
            // A fast list replacement must not display a prior account's pending result.
            for (b in catalog.badges.values.take(20)) rule.runOnUiThread { target.value = b }
            rule.runOnIdle {
                current.value = owner.copy(owner = "other", session = 2)
                target.value = null
                size.value = 24
            }
            assertTrue(base.sameAs(capture("cleared")))
        } finally {
            rule.runOnUiThread {
                window.removeOnFrameMetricsAvailableListener(listener)
                Log.i("BadgeLocal", "frame n=${times.size} over60=${times.count { it > 16_666_667L }} " +
                    "worstNs=${times.maxOrNull()} metrics=${loader.stats()}")
            }
            loader.close()
        }
    }
}
