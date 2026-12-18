package com.yujian.ai

import android.util.Log
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.yujian.ai.magictouch.runtime.MagicTouchModelReadiness
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeoutOrNull
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith

/**
 * P0 cold-start contract §08 C/D for the MagicTouch V2 segmentation engine:
 * repeated preload requests (Application dispatch + test/recognition dispatch) must
 * join the same single-flight runtime and must not create a second native instance.
 *
 * Runs on the real native runtime; software emulator timings are not Huawei evidence.
 */
@RunWith(AndroidJUnit4::class)
class MagicTouchReuseRuntimeTest {

    private val app = ApplicationProvider.getApplicationContext<android.app.Application>()

    @Test
    fun repeatedPreloadDoesNotCreateSecondRuntimeInstance() = runBlocking {
        val manager = (app as YujianApplication).magicTouchRuntimeManager

        val terminal = withTimeoutOrNull(PREWARM_TIMEOUT_MS) {
            manager.state.first { snapshot ->
                snapshot.readiness == MagicTouchModelReadiness.WARM_READY ||
                    snapshot.readiness == MagicTouchModelReadiness.FAILED
            }
        }
        assertEquals(
            "MagicTouch did not reach WARM_READY: $terminal",
            MagicTouchModelReadiness.WARM_READY,
            terminal?.readiness,
        )

        val before = manager.state.value
        // Production recognition / a second startup request must be a no-op join.
        manager.startPreload()
        Thread.sleep(1_000L)
        val after = manager.state.value

        Log.i(
            TAG,
            "MT_REUSE instancesBefore=${before.runtimeInstancesCreated} " +
                "instancesAfter=${after.runtimeInstancesCreated} " +
                "generationBefore=${before.runtimeGeneration} generationAfter=${after.runtimeGeneration} " +
                "warmUpMs=${after.warmUpMs} sha=${after.modelSha256}",
        )

        assertEquals(
            "MagicTouch must keep exactly one native runtime instance",
            before.runtimeInstancesCreated,
            after.runtimeInstancesCreated,
        )
        assertEquals(1, after.runtimeInstancesCreated)
        assertEquals(before.runtimeGeneration, after.runtimeGeneration)
        assertEquals(MagicTouchModelReadiness.WARM_READY, after.readiness)
        val warmUpMs = after.warmUpMs
        assertTrue(warmUpMs != null && warmUpMs >= 0L)
    }

    companion object {
        private const val TAG = "MagicTouchReuseRuntime"
        private const val PREWARM_TIMEOUT_MS = 180_000L
    }
}
