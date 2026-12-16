package com.yujian.ai

import android.os.SystemClock
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.mutableStateOf
import androidx.test.ext.junit.rules.ActivityScenarioRule
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.yujian.ai.media.RecognitionImageStore
import com.yujian.ai.ui.screens.RecognitionProcessingScene
import com.yujian.ai.ui.theme.YujianTheme
import java.io.File
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicInteger
import java.util.concurrent.atomic.AtomicReference
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

/** Migrated generic UI lifecycle contract; compiled in CI and run only on user-selected devices. */
@RunWith(AndroidJUnit4::class)
class RecognitionTerminalFailureDisposalRuntimeTest {
    @get:Rule
    val activityRule = ActivityScenarioRule(ComponentActivity::class.java)

    @Test
    fun terminalPipelineFailureIsDeliveredOnceAndDisposesProcessingScene() {
        val instrumentation = InstrumentationRegistry.getInstrumentation()
        val selectedImage = runBlocking {
            RecognitionImageStore.normalizeAsset(
                instrumentation.context,
                instrumentation.targetContext,
                "detector_case_b_night_flash.jpg",
            )
        }
        val stopped = mutableStateOf(false)
        val failureDelivered = CountDownLatch(1)
        val recognitionStarted = CountDownLatch(1)
        val processingDisposed = CountDownLatch(1)
        val deliveredFailure = AtomicReference<Throwable?>()
        val deliveryCount = AtomicInteger()
        val startedAt = SystemClock.elapsedRealtime()

        try {
            activityRule.scenario.onActivity { activity ->
                activity.setContent {
                    YujianTheme {
                        if (!stopped.value) {
                            DisposableEffect(Unit) {
                                onDispose { processingDisposed.countDown() }
                            }
                            RecognitionProcessingScene(
                                image = selectedImage,
                                onBack = {},
                                recognize = {
                                    recognitionStarted.countDown()
                                    throw IllegalStateException("instrumentation-terminal-failure")
                                },
                                onFinished = { error("Terminal recognition failure reached onFinished") },
                                onFailure = { failure ->
                                    deliveredFailure.set(failure)
                                    deliveryCount.incrementAndGet()
                                    stopped.value = true
                                    failureDelivered.countDown()
                                },
                                recognitionSessionId = "terminal-failure-session",
                                recognitionAttemptId = "terminal-failure-attempt",
                            )
                        }
                    }
                }
            }

            assertTrue("Production recognize callback did not start", recognitionStarted.await(5, TimeUnit.SECONDS))
            assertTrue("Production terminal failure was not delivered promptly", failureDelivered.await(5, TimeUnit.SECONDS))
            assertTrue("Processing composable was not disposed", processingDisposed.await(5, TimeUnit.SECONDS))
            assertEquals("instrumentation-terminal-failure", deliveredFailure.get()?.message)
            assertEquals("terminal failure must be delivered once", 1, deliveryCount.get())
            assertTrue("terminal error-to-dispose path exceeded 5s", SystemClock.elapsedRealtime() - startedAt < 5_000L)
        } finally {
            File(selectedImage.filePath).delete()
            selectedImage.bitmap.recycle()
        }
    }
}
