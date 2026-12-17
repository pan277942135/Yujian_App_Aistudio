package com.yujian.ai

import android.graphics.BitmapFactory
import android.util.Log
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.yujian.ai.ai.FishRecognitionPipeline
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeoutOrNull
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith

/**
 * P0 cold-start contract §08 tests C/D on a real device/emulator:
 *  - C: after Application prewarm, first recognition must reuse the warm pipeline and
 *       must not restart model preload (single-flight; logcat PREWARM_START count is
 *       checked outside the test as corroborating evidence).
 *  - D: two consecutive recognitions reuse the same process pipeline while each call
 *       gets its own result; prewarm stays WARM_READY and model version is stable.
 *
 * This uses the Application-owned singleton, not a test-created pipeline, so it cannot
 * accidentally prove reuse for an object the production app never uses.
 */
@RunWith(AndroidJUnit4::class)
class PrewarmReuseRuntimeTest {

    private val app = ApplicationProvider.getApplicationContext<android.app.Application>()
    private val testContext =
        androidx.test.platform.app.InstrumentationRegistry.getInstrumentation().context

    @Test
    fun prewarmedPipelineServesConsecutiveRecognitionsWithoutRestart() = runBlocking {
        val yujian = app as YujianApplication
        val pipeline = yujian.recognitionPipeline

        // Application.onCreate already dispatched startPrewarm. Calling again must join
        // the in-flight/ready single-flight job rather than create model sessions.
        pipeline.startPrewarm(CoroutineScope(Dispatchers.IO))

        val terminal = withTimeoutOrNull(PREWARM_TIMEOUT_MS) {
            pipeline.prewarmStateFlow.first { state ->
                state == FishRecognitionPipeline.PrewarmState.WARM_READY ||
                    state == FishRecognitionPipeline.PrewarmState.FAILED
            }
        }
        assertEquals(
            "Pipeline prewarm did not reach a terminal state in $PREWARM_TIMEOUT_MS ms",
            FishRecognitionPipeline.PrewarmState.WARM_READY,
            terminal,
        )

        val imageBytes = testContext.assets.open(FIXTURE).use { it.readBytes() }
        val bitmap = BitmapFactory.decodeByteArray(imageBytes, 0, imageBytes.size)
            ?: error("Cannot decode $FIXTURE")

        val firstStart = System.currentTimeMillis()
        val first = pipeline.recognize(bitmap)
        val firstMs = System.currentTimeMillis() - firstStart

        val secondStart = System.currentTimeMillis()
        val second = pipeline.recognize(bitmap)
        val secondMs = System.currentTimeMillis() - secondStart

        if (!bitmap.isRecycled) bitmap.recycle()

        assertNotNull("first recognition must produce a classifier prediction", first.prediction)
        assertNotNull("second recognition must produce a classifier prediction", second.prediction)
        assertEquals(
            "consecutive recognitions must use the same loaded model version",
            first.prediction?.modelVersion,
            second.prediction?.modelVersion,
        )
        assertEquals(
            "pipeline must remain warm across recognitions (no release/restart)",
            FishRecognitionPipeline.PrewarmState.WARM_READY,
            pipeline.prewarmState(),
        )

        Log.i(
            TAG,
            "REUSE_RUN status1=${first.status} ready1=${first.ready} " +
                "species1=${first.prediction?.top1?.speciesKey} conf1=${first.prediction?.top1?.confidence} " +
                "first_ms=$firstMs status2=${second.status} ready2=${second.ready} " +
                "species2=${second.prediction?.top1?.speciesKey} conf2=${second.prediction?.top1?.confidence} " +
                "second_ms=$secondMs model=${first.prediction?.modelVersion}",
        )
        assertTrue(firstMs >= 0L && secondMs >= 0L)
    }

    companion object {
        private const val TAG = "PrewarmReuseRuntime"
        private const val FIXTURE = "recognition_real_catch_fixture.jpg"
        private const val PREWARM_TIMEOUT_MS = 180_000L
    }
}
