package com.yujian.ai

import android.location.Address
import android.os.SystemClock
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.runtime.CompositionLocalProvider
import androidx.test.core.app.ActivityScenario
import androidx.test.platform.app.InstrumentationRegistry
import com.yujian.ai.catches.GuestCatchRepository
import com.yujian.ai.privacy.LocationAutoFillMode
import com.yujian.ai.privacy.OwnerLocationPreferences
import com.yujian.ai.ui.recognition.result.LocalAddressLookup
import com.yujian.ai.ui.theme.YujianTheme
import java.io.File
import java.util.Locale
import java.util.concurrent.atomic.AtomicInteger
import org.junit.Assume.assumeTrue
import org.junit.Test

/** Host drives two actual album recognitions on an offline AVD with a simulated GPS fix.
 * Only reverse geocoding is deterministic. No permission, GPS or repository result is stubbed.
 */
class R1OfflineAddressTest {
    @Test fun oneShotThenNextRecognition() {
        assumeTrue(InstrumentationRegistry.getArguments().getString("r1OfflineAddress") == "isolated")
        val context = InstrumentationRegistry.getInstrumentation().targetContext
        val done = File(context.cacheDir, "r1-next-result-verified")
        val calls = AtomicInteger()
        val preferences = OwnerLocationPreferences(context)
        val owner = preferences.currentOwnerKey()
        val archive = GuestCatchRepository(context)
        check(!done.exists() && archive.listCatchesDirect().isEmpty())
        ActivityScenario.launch(ComponentActivity::class.java).use { scenario ->
            scenario.onActivity { activity ->
                activity.enableEdgeToEdge()
                activity.setContent {
                    CompositionLocalProvider(LocalAddressLookup provides { _, fix ->
                        check(fix.time > 0 && fix.provider != null)
                        android.util.Log.i("R1Address", "provider=${fix.provider} lookups=${calls.incrementAndGet()}")
                        Address(Locale.CHINA).apply { featureName = "模拟湖岸" }
                    }) {
                        YujianTheme { YujianApp() }
                    }
                }
            }
            val end = SystemClock.elapsedRealtime() + 300000
            while (!done.exists() && SystemClock.elapsedRealtime() < end) SystemClock.sleep(200)
            check(done.exists() && calls.get() == 1)
            check(preferences.currentOwnerKey() == owner)
            check(preferences.getAutoFillMode(owner) == LocationAutoFillMode.DISABLED)
            check(archive.listCatchesDirect().single().location == "模拟湖岸")
        }
    }
}
