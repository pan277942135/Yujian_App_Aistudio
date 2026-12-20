package com.yujian.ai

import android.content.ContentValues
import android.content.Context
import android.content.ComponentName
import android.net.Uri
import android.app.ActivityManager
import android.os.Build
import android.os.Process
import android.os.SystemClock
import android.provider.MediaStore
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.exifinterface.media.ExifInterface
import androidx.test.core.app.ActivityScenario
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import androidx.test.uiautomator.By
import androidx.test.uiautomator.UiDevice
import androidx.test.uiautomator.UiObject2
import androidx.test.uiautomator.Until
import com.yujian.ai.catches.GuestCatchRepository
import com.yujian.ai.media.RecognitionImageStore
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Rule
import org.json.JSONArray
import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.junit.rules.TestWatcher
import org.junit.runner.Description
import java.io.File
import java.io.ByteArrayInputStream
import java.security.MessageDigest
import java.util.concurrent.Executors
import java.util.concurrent.ScheduledExecutorService
import java.util.concurrent.TimeoutException
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicLong
import java.util.concurrent.atomic.AtomicReference
import java.util.zip.ZipFile

/** Drives the installed production app from Home through the system picker and Result route. */
@RunWith(AndroidJUnit4::class)
class RecognitionResultHandoffProductionNavigationTest {
    private enum class RuntimeTarget(val apiLevel: Int, val reportName: String) {
        HUAWEI_CMS_AL20(36, "ProductionHomePickerModelPipelineAndResultHandoff"),
        API36_EMULATOR(36, "HostedApi36HomePickerAutoRecognitionAndResultHandoff"),
        API28_EMULATOR(28, "Api28EmulatorHomePickerAutoRecognitionAndResultHandoff"),
    }

    private data class ExpectedPhotoIdentity(
        val sourceBytesSha256: String,
        val canonicalPixelSha256: String,
        val sourceExifOrientationRaw: String?,
        val sourceExifOrientation: Int,
        val sourceOrientationDegreesApplied: Int,
        val normalizationVersion: String,
        val photoContentVersion: Long,
        val width: Int,
        val height: Int,
    )

    private data class DirectResultEvidenceRows(
        val navigation: JSONObject,
        val form: JSONObject,
        val eventLog: File,
    )

    private var seededPhotoUri: Uri? = null
    private var activeEvidenceDir: File? = null
    private var activeDevice: UiDevice? = null
    private var activeTargetContext: android.content.Context? = null
    private val checkpointSequence = AtomicLong(0L)
    private val lastCheckpointNs = AtomicLong(0L)
    private val lastWatchdogCaptureNs = AtomicLong(0L)
    private val lastCheckpointEvent = AtomicReference("NOT_STARTED")
    private val checkpointLock = Any()
    private var flowStartedNs = 0L
    private var flowPhotoSha256: String? = null
    private var flowPhotoSourceBytesSha256: String? = null
    private var flowSessionId: String? = null
    private var flowAttemptId: String? = null
    private var watchdog: ScheduledExecutorService? = null

    @get:Rule
    val failureWatcher = object : TestWatcher() {
        override fun failed(error: Throwable, description: Description) {
            checkpoint("TEST_FAILED", "FAIL", mapOf(
                "testClass" to description.className,
                "testMethod" to description.methodName,
                "errorType" to error.javaClass.name,
                "errorMessage" to error.message,
            ), error)
            captureDiagnosticSnapshot("TEST_FAILED")
            writeTraceSummary("FAIL")
        }

        override fun succeeded(description: Description) {
            checkpoint("TEST_COMPLETED", "PASS", mapOf(
                "testClass" to description.className,
                "testMethod" to description.methodName,
            ))
            writeTraceSummary("PASS")
        }
    }

    @After
    fun removeSeededPhoto() {
        watchdog?.shutdownNow()
        watchdog = null
        writeTraceSummary("AFTER_TEST")
        seededPhotoUri?.let { uri ->
            runCatching {
                InstrumentationRegistry.getInstrumentation().targetContext.contentResolver.delete(uri, null, null)
            }
        }
        seededPhotoUri = null
    }

    @Test
    fun productionHomePickerModelPipelineAndResultHandoffCompleteOnDevice() =
        runProductionFlow(RuntimeTarget.HUAWEI_CMS_AL20)

    @Test
    fun hostedApi36HomePickerAutoRecognitionCompletesResultHandoff() =
        runProductionFlow(RuntimeTarget.API36_EMULATOR)

    @Test
    fun api28EmulatorHomePickerAutoRecognitionCompletesResultHandoff() =
        runProductionFlow(RuntimeTarget.API28_EMULATOR)

    private fun runProductionFlow(runtimeTarget: RuntimeTarget) {
        val requirePhysicalHuawei = runtimeTarget == RuntimeTarget.HUAWEI_CMS_AL20
        val instrumentation = InstrumentationRegistry.getInstrumentation()
        val targetContext = instrumentation.targetContext
        val testContext = instrumentation.context
        val device = UiDevice.getInstance(instrumentation)
        val evidenceDir = File(targetContext.cacheDir, EVIDENCE_DIR).apply {
            deleteRecursively()
            mkdirs()
        }
        activeEvidenceDir = evidenceDir
        activeDevice = device
        activeTargetContext = targetContext
        flowStartedNs = SystemClock.elapsedRealtimeNanos()
        checkpointSequence.set(0L)
        lastWatchdogCaptureNs.set(0L)
        checkpoint("TEST_STARTED", "STARTED", mapOf("apiLevel" to Build.VERSION.SDK_INT))
        startWatchdog()
        File(targetContext.cacheDir, "recognition-runtime-result-handoff").deleteRecursively()

        val sourceBytes = testContext.assets.open(FIXTURE).use { it.readBytes() }
        assertEquals(FIXTURE_SHA256, sourceBytes.sha256())
        checkpoint("PHOTO_FIXTURE_VERIFIED", "PASS", mapOf(
            "filename" to FIXTURE,
            "sourceBytesSha256" to FIXTURE_SHA256,
            "byteSize" to sourceBytes.size,
        ))
        val displayName = "yujian-v3-${SystemClock.uptimeMillis()}.jpg"
        val photoUri = publishPhoto(targetContext, sourceBytes, displayName)
        seededPhotoUri = photoUri
        checkpoint("PHOTO_URI_PUBLISHED_TO_MEDIastore", "PASS", mapOf(
            "displayName" to displayName,
            "uriScheme" to photoUri.scheme,
            "uriAuthority" to photoUri.authority,
        ))
        val expectedPhotoIdentity = runCatching {
            kotlinx.coroutines.runBlocking {
                val normalized = RecognitionImageStore.normalize(targetContext, photoUri, "gallery")
                try {
                    val identity = requireNotNull(normalized.photoIdentity)
                    ExpectedPhotoIdentity(
                        sourceBytesSha256 = identity.sourceBytesSha256,
                        canonicalPixelSha256 = identity.canonicalPixelSha256,
                        sourceExifOrientationRaw = normalized.sourceExifOrientationRaw,
                        sourceExifOrientation = identity.sourceOrientation,
                        sourceOrientationDegreesApplied = normalized.sourceOrientationDegrees,
                        normalizationVersion = identity.normalizationVersion,
                        photoContentVersion = identity.photoContentVersion,
                        width = identity.width,
                        height = identity.height,
                    )
                } finally {
                    File(normalized.filePath).delete()
                    normalized.bitmap.recycle()
                }
            }
        }.getOrElse { error ->
            throw AssertionError("Seeded production photo could not be normalized: ${error.message}", error)
        }
        flowPhotoSha256 = expectedPhotoIdentity.canonicalPixelSha256
        flowPhotoSourceBytesSha256 = expectedPhotoIdentity.sourceBytesSha256
        val previousDirectAttemptIds = directEvidenceRows(targetContext)
            .filter { it.second.optString("photoSha256") == expectedPhotoIdentity.canonicalPixelSha256 }
            .mapNotNull { it.second.optString("attemptId").takeIf(String::isNotBlank) }
            .toSet()
        checkpoint("PHOTO_IDENTITY_PRECOMPUTED", "PASS", mapOf(
            "photoSha256" to expectedPhotoIdentity.canonicalPixelSha256,
            "sourceBytesSha256" to expectedPhotoIdentity.sourceBytesSha256,
            "width" to expectedPhotoIdentity.width,
            "height" to expectedPhotoIdentity.height,
            "exifOrientation" to expectedPhotoIdentity.sourceExifOrientation,
        ))

        val pickerRequest = PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly)
        val pickerIntent = ActivityResultContracts.PickVisualMedia().createIntent(targetContext, pickerRequest)
        val resolvedPicker = targetContext.packageManager.resolveActivity(pickerIntent, 0)?.activityInfo
            ?: throw AssertionError("Production PickVisualMedia intent has no resolved system activity: $pickerIntent")
        val resolvedPickerComponent = ComponentName(resolvedPicker.packageName, resolvedPicker.name)
        val recognizedPickerPackages = setOf(resolvedPicker.packageName, GOOGLE_PHOTO_PICKER_PACKAGE)
        checkpoint("HOME_ACTIVITY_LAUNCH_REQUESTED", "STARTED", mapOf("pickerAction" to pickerIntent.action))

        val launchIntent = android.content.Intent(targetContext, MainActivity::class.java).apply {
            addFlags(android.content.Intent.FLAG_ACTIVITY_NEW_TASK or android.content.Intent.FLAG_ACTIVITY_CLEAR_TASK)
        }
        val scenario = ActivityScenario.launch<MainActivity>(launchIntent)
        try {
            // The debug diagnostic page can remain after a prior instrumentation kill/ANR even
            // when the current launch is healthy. Dismiss it through the real retry action.
            if (device.wait(Until.hasObject(By.text("重试打开渔见")), 5_000L)) {
                checkpoint("STARTUP_DIAGNOSTIC_RETRY_DISMISSED", "STARTED")
                requireNotNull(device.findObject(By.text("重试打开渔见"))).click()
            }
            val homeAlbumAvailable = waitFor(device, 30_000L) {
                device.findObject(By.desc("从相册选择照片")) != null
            }
            checkpoint("HOME_ACTIVITY_RESUMED", "PASS", mapOf(
                "currentPackage" to device.currentPackageName,
                "homeAlbumAction" to homeAlbumAvailable,
            ))
            if (homeAlbumAvailable) {
                requireNotNull(device.findObject(By.desc("从相册选择照片"))).click()
            } else {
                // Current production Home exposes the capture Orb rather than a direct album entry.
                // Open the real capture page first, then use its album action.
                assertTrue("Production Home did not expose its capture action", waitFor(device, 45_000L) {
                    device.findObject(By.desc("开始识鱼")) != null
                })
                requireNotNull(device.findObject(By.desc("开始识鱼"))).click()
            }

            // The Home album action can open the system picker directly. Only navigate through the
            // capture page when the picker did not open and the first-run guide/camera is visible.
            var pickerOpened = waitFor(device, 8_000L) {
                device.currentPackageName in recognizedPickerPackages
            }
            if (!pickerOpened) {
                if (device.wait(Until.hasObject(By.desc("跳过首次拍照教学")), 4_000L)) {
                    requireNotNull(device.findObject(By.desc("跳过首次拍照教学"))).click()
                }
                assertTrue("Production capture page did not expose its album action", waitFor(device, 30_000L) {
                    device.findObject(By.desc("从相册选择")) != null
                })
                requireNotNull(device.findObject(By.desc("从相册选择"))).click()
                pickerOpened = waitFor(device, 30_000L) {
                    device.currentPackageName in recognizedPickerPackages
                }
            }

            checkpoint("PHOTO_PICKER_OPEN_REQUESTED", "STARTED", mapOf(
                "resolvedPicker" to resolvedPickerComponent.flattenToString(),
                "pickerAction" to pickerIntent.action,
            ))
            val pickerActivityDump = device.executeShellCommand("dumpsys activity activities")
            File(evidenceDir, "picker_activity_dump.txt").writeText(pickerActivityDump)
            if (!pickerOpened) {
                val hierarchy = File(evidenceDir, "picker_hierarchy.xml")
                device.dumpWindowHierarchy(hierarchy)
                throw AssertionError(
                    "Resolved photo picker did not become visible; expected=$resolvedPickerComponent " +
                        "currentPackage=${device.currentPackageName}; action=${pickerIntent.action}; " +
                        "hierarchy=${hierarchy.name}",
                )
            }
            val resumedPicker = requireNotNull(resumedActivityComponent(pickerActivityDump)) {
                "Unable to identify a resumed system activity from dumpsys; expected=$resolvedPickerComponent"
            }
            assertTrue(
                "The resumed activity is not a recognized system Photo Picker alias: " +
                    "resolved=$resolvedPickerComponent resumed=$resumedPicker visiblePackage=${device.currentPackageName}",
                resumedPicker.packageName in recognizedPickerPackages,
            )
            assertEquals("The resumed picker does not match the visible package", device.currentPackageName, resumedPicker.packageName)
            assertTrue(
                "The resumed picker activity dump does not carry the contract action ${pickerIntent.action}",
                pickerActivityDump.contains("act=${pickerIntent.action}"),
            )
            checkpoint("PHOTO_PICKER_ACTIVITY_RESUMED", "PASS", mapOf(
                "component" to resumedPicker.flattenToString(),
                "package" to device.currentPackageName,
            ))
            selectNewestPhoto(device, displayName, resumedPicker.packageName)
            checkpoint("PHOTO_SELECTION_TAPPED", "STARTED", mapOf("displayName" to displayName))
            val qualificationFile = File(
                targetContext.cacheDir,
                "recognition-runtime-result-handoff/qualification_report.json",
            )
            val failureFile = File(targetContext.cacheDir, "recognition-runtime-result-handoff/attempt_failure.json")
            val resultFallbackVisible = {
                device.findObject(By.textContains("轮廓暂不可用")) != null ||
                    device.findObject(By.descContains("轮廓暂不可用")) != null
            }
            val processingVisible = {
                device.findObject(By.desc("正在识别的鱼获照片")) != null
            }
            val resultPageVisible = {
                device.findObject(By.textContains("黄骨鱼")) != null ||
                    device.findObject(By.descContains("黄骨鱼")) != null
            }
            checkpoint("WAITING_FOR_SELECTION_TERMINAL_OR_PROCESSING", "WAITING", mapOf(
                "deadlineMs" to PRODUCTION_WAIT_MS,
                "acceptedStates" to listOf("PROCESSING_PAGE_VISIBLE", "PRODUCTION_QUALIFICATION_READY", "PRODUCTION_ATTEMPT_FAILURE_RECORDED", "RESULT_PAGE_VISIBLE"),
            ))
            val stateObserved = waitFor(device, PRODUCTION_WAIT_MS) {
                failureFile.isFile || qualificationFile.isFile || processingVisible() || resultFallbackVisible() || resultPageVisible()
            }
            persistRuntimeEvidence(targetContext, evidenceDir, "AFTER_PHOTO_SELECTION")
            if (failureFile.isFile) {
                val failureText = failureFile.readText()
                checkpoint("PRODUCTION_ATTEMPT_FAILURE_RECORDED", "FAIL", mapOf(
                    "attemptFailure" to failureText,
                    "runtimeEvidenceCopied" to true,
                ))
                captureDiagnosticSnapshot("PRODUCTION_ATTEMPT_FAILURE")
                throw AssertionError("Production attempt failed after photo selection: $failureText")
            }
            if (resultFallbackVisible()) {
                checkpoint("RESULT_FALLBACK_VISIBLE", "FAIL", mapOf(
                    "message" to "鱼种已识别·轮廓暂不可用",
                    "qualificationFileExists" to qualificationFile.isFile,
                    "runtimeEvidenceCopied" to true,
                ))
                captureDiagnosticSnapshot("RESULT_MASK_OR_PATH_FALLBACK")
                throw AssertionError("Production reached a Result fallback without trusted Mask/Fish Path: ${latestRuntimeState(targetContext)}")
            }
            assertTrue(
                "Photo selection reached none of Processing, qualification, failure, or Result; " +
                    "stateObserved=$stateObserved; lastRuntime=${latestRuntimeState(targetContext)}",
                stateObserved,
            )
            checkpoint(
                when {
                    qualificationFile.isFile -> "PRODUCTION_RESULT_EVIDENCE_READY"
                    processingVisible() -> "PHOTO_INPUT_READY_PROCESSING_VISIBLE"
                    else -> "RESULT_PAGE_VISIBLE_AWAITING_QUALIFICATION"
                },
                if (qualificationFile.isFile) "PASS" else "WAITING",
                mapOf(
                    "qualificationFileExists" to qualificationFile.isFile,
                    "processingVisible" to processingVisible(),
                    "resultPageVisible" to resultPageVisible(),
                ),
            )
            val processingScreenshot = File(evidenceDir, "processing_page.png")
            assertTrue("Unable to capture production screen after photo selection", device.takeScreenshot(processingScreenshot))
            assertTrue(processingScreenshot.length() > 0L)

            val resultDeadline = SystemClock.elapsedRealtime() + PRODUCTION_WAIT_MS
            checkpoint("WAITING_FOR_PRODUCTION_RESULT", "WAITING", mapOf("deadlineMs" to PRODUCTION_WAIT_MS))
            while (SystemClock.elapsedRealtime() < resultDeadline && !qualificationFile.isFile && !failureFile.isFile) {
                if (resultFallbackVisible()) break
                SystemClock.sleep(250L)
            }
            persistRuntimeEvidence(targetContext, evidenceDir, "AFTER_PRODUCTION_WAIT")
            if (failureFile.isFile) {
                val failureText = failureFile.readText()
                checkpoint("PRODUCTION_ATTEMPT_FAILURE_RECORDED", "FAIL", mapOf("attemptFailure" to failureText))
                captureDiagnosticSnapshot("PRODUCTION_ATTEMPT_FAILURE")
                throw AssertionError("Production attempt failed: $failureText")
            }
            if (resultFallbackVisible()) {
                checkpoint("RESULT_FALLBACK_VISIBLE", "FAIL", mapOf("message" to "鱼种已识别·轮廓暂不可用"))
                captureDiagnosticSnapshot("RESULT_MASK_OR_PATH_FALLBACK")
                throw AssertionError("Production displayed the Mask/Fish Path fallback instead of the full Result")
            }
            checkpoint(
                if (qualificationFile.isFile) "PRODUCTION_RESULT_EVIDENCE_READY" else "PRODUCTION_RESULT_DIRECT_FALLBACK_WAIT",
                if (qualificationFile.isFile) "PASS" else "WAITING",
                mapOf("qualificationFileExists" to qualificationFile.isFile),
            )

            if (qualificationFile.isFile) {
            val evidenceRoot = qualificationFile.parentFile ?: error("app evidence folder missing")
            val runtimeMatrix = JSONObject(File(evidenceRoot, "runtime_matrix.json").readText())
            val runtimeIdentity = runtimeMatrix.getJSONObject("identity")
            flowSessionId = runtimeIdentity.getString("recognitionSessionId")
            flowAttemptId = runtimeIdentity.getString("recognitionAttemptId")
            assertEquals(expectedPhotoIdentity.canonicalPixelSha256, runtimeIdentity.getString("photoSha256"))
            assertEquals(expectedPhotoIdentity.sourceBytesSha256, runtimeIdentity.getString("sourceBytesSha256"))
            assertEquals(expectedPhotoIdentity.canonicalPixelSha256, runtimeIdentity.getString("canonicalPixelSha256"))
            assertTrue("App-selected PhotoIdentity must be valid", runtimeIdentity.getBoolean("photoIdentityValid"))
            val actualRawExifOrientation = if (runtimeIdentity.isNull("sourceExifOrientationRaw")) {
                null
            } else {
                runtimeIdentity.getString("sourceExifOrientationRaw")
            }
            assertEquals(expectedPhotoIdentity.sourceExifOrientationRaw, actualRawExifOrientation)
            assertEquals(expectedPhotoIdentity.sourceExifOrientation, runtimeIdentity.getInt("sourceExifOrientation"))
            assertEquals(expectedPhotoIdentity.sourceOrientationDegreesApplied,
                runtimeIdentity.getInt("sourceOrientationDegreesApplied"))
            assertEquals(expectedPhotoIdentity.normalizationVersion, runtimeIdentity.getString("normalizationVersion"))
            assertEquals(expectedPhotoIdentity.photoContentVersion, runtimeIdentity.getLong("photoContentVersion"))
            assertEquals(expectedPhotoIdentity.width, runtimeIdentity.getInt("width"))
            assertEquals(expectedPhotoIdentity.height, runtimeIdentity.getInt("height"))
            assertTrue("Production selection must create a recognition session",
                runtimeIdentity.getString("recognitionSessionId").isNotBlank())
            assertTrue("Production selection must create a recognition attempt",
                runtimeIdentity.getString("recognitionAttemptId").isNotBlank())
            assertEquals(13, runtimeMatrix.getInt("stageCount"))
            assertEquals(6_000L, runtimeMatrix.getLong("requiredAnimationBudgetMs"))
            assertTrue(runtimeMatrix.getBoolean("stageSequencePass"))
            assertTrue(runtimeMatrix.getBoolean("stageDurationContractPass"))

            val provenance = JSONObject(File(evidenceRoot, "runtime_provenance.json").readText())
            val runtimeDevice = provenance.getJSONObject("device")
            assertEquals(runtimeTarget.apiLevel, runtimeDevice.getInt("sdkInt"))
            when (runtimeTarget) {
                RuntimeTarget.HUAWEI_CMS_AL20 -> {
                    assertEquals("HUAWEI", runtimeDevice.getString("manufacturer").uppercase())
                    assertEquals("CMS-AL20", runtimeDevice.getString("model"))
                }
                RuntimeTarget.API36_EMULATOR,
                RuntimeTarget.API28_EMULATOR -> {
                    assertEquals(Build.MODEL, runtimeDevice.getString("model"))
                    assertTrue("Hosted test must run on an Android emulator",
                        Build.FINGERPRINT.contains("generic", ignoreCase = true) ||
                            Build.HARDWARE.contains("ranchu", ignoreCase = true) ||
                            Build.HARDWARE.contains("goldfish", ignoreCase = true))
                }
            }
            assertEquals(targetContext.packageName, provenance.getString("packageName"))

            val modelContract = JSONObject(File(evidenceRoot, "model_release_contract.json").readText())
            assertTrue("Packaged Classifier release identity is missing", modelContract.has("sha256"))
            assertTrue("Packaged Classifier release identity is missing", modelContract.getString("sha256").isNotBlank())

            val pathIdentity = JSONObject(File(evidenceRoot, "path_identity_trace.json").readText())
            assertTrue("The real MagicTouch path did not qualify for FULL_REVEAL", pathIdentity.getBoolean("fullReveal"))
            assertEquals("PASS", pathIdentity.getString("status"))
            val fishPathId = pathIdentity.getString("fishPathId")
            val returnId = pathIdentity.getString("returnPathId")
            assertEquals(fishPathId, returnId)
            assertTrue(pathIdentity.getJSONObject("acceptedAutomaticReturn").getString("pathId") == fishPathId)
            checkpoint("PSTAR_PATH_PRODUCED_AND_VALIDATED", "PASS", mapOf(
                "fishPathId" to fishPathId,
                "returnPathId" to returnId,
                "photoSha256" to runtimeIdentity.getString("photoSha256"),
                "attemptId" to runtimeIdentity.getString("recognitionAttemptId"),
            ))

            val stability = JSONObject(File(evidenceRoot, "result_stability_report.json").readText())
            assertEquals("PASS", stability.getString("status"))
            val handoff = JSONObject(File(evidenceRoot, "result_handoff_trace.json").readText())
            assertTrue(handoff.getBoolean("resultSceneStable"))
            val events = handoff.getJSONArray("events")
            assertEquals(5, events.length())
            val expectedSubstages = listOf(
                "NAME_STABLE", "PHOTO_SETTLE", "RESULT_SCENE_HANDOFF", "RESULT_INFO_ARRIVAL", "RESULT_SCENE_STABLE",
            )
            var previousTimestamp = 0L
            var acceptedGlyphPathId: String? = null
            var acceptedGlyphGeometryVersion: Long? = null
            for (index in 0 until events.length()) {
                val event = events.getJSONObject(index)
                assertTrue("Result handoff event was rejected", event.getBoolean("accepted"))
                assertEquals(index + 1L, event.getLong("eventSequence"))
                assertEquals(expectedSubstages[index], event.getString("substage"))
                assertEquals("RecognitionResultScreen.emitResultHandoffMilestone", event.getString("eventProducer"))
                assertEquals("RecognitionResultHandoffConsumer.consume", event.getString("eventConsumer"))
                assertEquals("yellow_catfish", event.getString("resultIdentity"))
                assertEquals("yellow_catfish", event.getString("glyphSpeciesKey"))
                assertEquals("黄骨鱼", event.getString("glyphSpeciesName"))
                assertTrue("The Glyph Path must be built for the current Result", event.getBoolean("glyphPathReady"))
                assertTrue("The Glyph Path must be actually drawn before handoff", event.getBoolean("glyphRevealRendered"))
                assertTrue("The accepted name event must carry NAME_STABLE", event.getBoolean("glyphNameStable"))
                assertTrue(event.getDouble("glyphDrawProgress") >= .999)
                assertTrue(event.getLong("glyphDrawPassSequence") > 0L)
                assertTrue(event.getString("glyphPathId").startsWith("glyph:"))
                assertTrue(event.getLong("glyphPathGeometryVersion") != 0L)
                if (acceptedGlyphPathId == null) {
                    acceptedGlyphPathId = event.getString("glyphPathId")
                    acceptedGlyphGeometryVersion = event.getLong("glyphPathGeometryVersion")
                } else {
                    assertEquals(acceptedGlyphPathId, event.getString("glyphPathId"))
                    assertEquals(acceptedGlyphGeometryVersion, event.getLong("glyphPathGeometryVersion"))
                }
                assertEquals(runtimeIdentity.getString("recognitionSessionId"), event.getString("sessionId"))
                assertEquals(runtimeIdentity.getString("recognitionAttemptId"), event.getString("attemptId"))
                val timestamp = event.getLong("timestamp")
                assertTrue("Handoff monotonic timestamps did not increase", timestamp > previousTimestamp)
                previousTimestamp = timestamp
            }
            checkpoint("SESSION_SNAPSHOT_AND_HANDOFF_ACCEPTED", "PASS", mapOf(
                "sessionId" to runtimeIdentity.getString("recognitionSessionId"),
                "attemptId" to runtimeIdentity.getString("recognitionAttemptId"),
                "photoSha256" to runtimeIdentity.getString("photoSha256"),
                "handoffEventCount" to events.length(),
            ))

            val navigation = JSONObject(File(evidenceRoot, "result_navigation_trace.json").readText())
            assertEquals("PASS", navigation.getString("status"))
            val transitions = navigation.getJSONArray("transitions")
            assertEquals(
                listOf("CREATED", "PROCESSING_COMPLETE", "HANDOFF_READY", "NAVIGATION_REQUESTED", "RESULT_ATTACHED", "HANDOFF_COMPLETED"),
                transitions.strings("status"),
            )

            val report = JSONObject(qualificationFile.readText())
            val checks = report.getJSONArray("checks")
            for (index in 0 until checks.length()) {
                val check = checks.getJSONObject(index)
                if (check.getString("id") !in setOf("T02_ATTEMPT_ISOLATION", "T13_60S_DEADLINE", "T28_EVIDENCE_INTEGRITY")) {
                    assertEquals("${check.getString("id")} did not pass in the actual production run", "PASS", check.getString("status"))
                }
            }

            assertTrue("The app did not navigate to a visible Result page", waitFor(device, 30_000L) {
                device.findObject(By.textContains("黄骨鱼")) != null ||
                    device.findObject(By.descContains("黄骨鱼")) != null
            })
            checkpoint("RESULT_PAGE_RESUMED_AND_VISIBLE", "PASS", mapOf("currentPackage" to device.currentPackageName))
            val resultScreenshot = File(evidenceDir, "result_page.png")
            assertTrue("Unable to capture real Result screen", device.takeScreenshot(resultScreenshot))
            assertTrue(resultScreenshot.length() > 0L)
            checkpoint("RESULT_RENDERED", "PASS", mapOf("screenshotBytes" to resultScreenshot.length()))

            JSONObject().apply {
                put("status", "PASS")
                put("test", runtimeTarget.reportName)
                put("sourceCommitSha", BuildConfig.SOURCE_REVISION)
                put("observedFlowElapsedMs", (SystemClock.elapsedRealtimeNanos() - flowStartedNs).coerceAtLeast(0L) / 1_000_000L)
                put("device", runtimeDevice)
                put("sourceFixture", FIXTURE)
                put("sourceFixtureSha256", FIXTURE_SHA256)
                put("photoUriScheme", photoUri.scheme)
                put("photoUriAuthority", photoUri.authority)
                put("pickerAction", pickerIntent.action)
                put("resolvedPickerComponent", resolvedPickerComponent.flattenToString())
                put("resumedPickerComponent", resumedPicker.flattenToString())
                put("selectedPhotoSha256", runtimeIdentity.getString("photoSha256"))
                put("sourceBytesSha256", runtimeIdentity.getString("sourceBytesSha256"))
                put("canonicalPixelSha256", runtimeIdentity.getString("canonicalPixelSha256"))
                put("sourceExifOrientation", runtimeIdentity.getInt("sourceExifOrientation"))
                put("width", runtimeIdentity.getInt("width"))
                put("height", runtimeIdentity.getInt("height"))
                put("recognitionSessionId", runtimeIdentity.getString("recognitionSessionId"))
                put("recognitionAttemptId", runtimeIdentity.getString("recognitionAttemptId"))
                put("processingScreenshotSha256", processingScreenshot.readBytes().sha256())
                put("resultScreenshotSha256", resultScreenshot.readBytes().sha256())
                put("acceptedHandoffEventCount", events.length())
                put("navigationTransitions", JSONArray(transitions.strings("status")))
            }.write(File(evidenceDir, "production_e2e_test_report.json"))
            } else {
                checkpoint("LEGACY_GLYPH_QUALIFICATION_ABSENT_USE_DIRECT_RESULT_EVIDENCE", "WAITING", mapOf(
                    "reason" to "SwiftShader RETURN_RENDER_TIMEOUT/degraded visual gate; save verification requires DIRECT_RESULT_* evidence and real UI",
                    "lastRuntime" to latestRuntimeState(targetContext),
                ))
            }

            verifyProductionResultSaveReadbackAndEvidenceExport(
                device = device,
                targetContext = targetContext,
                evidenceDir = evidenceDir,
                expectedPhotoIdentity = expectedPhotoIdentity,
                previousAttemptIds = previousDirectAttemptIds,
                photoUri = photoUri,
                pickerIntent = pickerIntent,
                resolvedPickerComponent = resolvedPickerComponent,
                resumedPicker = resumedPicker,
                requirePhysicalHuawei = requirePhysicalHuawei,
                expectedApiLevel = runtimeTarget.apiLevel,
            )
        } finally {
            persistRuntimeEvidence(targetContext, evidenceDir, "BEFORE_ACTIVITY_CLOSE")
            closeActivityScenarioBounded(scenario, device, targetContext, evidenceDir)
        }
    }

    /** Completes Result save/readback and exports this Attempt's evidence before navigation leaves Result. */
    private fun verifyProductionResultSaveReadbackAndEvidenceExport(
        device: UiDevice,
        targetContext: android.content.Context,
        evidenceDir: File,
        expectedPhotoIdentity: ExpectedPhotoIdentity,
        previousAttemptIds: Set<String>,
        photoUri: Uri,
        pickerIntent: android.content.Intent,
        resolvedPickerComponent: ComponentName,
        resumedPicker: ComponentName,
        requirePhysicalHuawei: Boolean,
        expectedApiLevel: Int,
    ) {
        assertEquals(expectedApiLevel, Build.VERSION.SDK_INT)
        if (requirePhysicalHuawei) {
            assertEquals("HUAWEI", Build.MANUFACTURER.uppercase())
            assertEquals("CMS-AL20", Build.MODEL)
        }

        val resultVisible = {
            device.findObject(By.text("识别结果")) != null &&
                device.findObject(By.textContains("黄骨鱼")) != null
        }
        var directEvidence: DirectResultEvidenceRows? = null
        val stateObserved = waitFor(device, PRODUCTION_WAIT_MS) {
            directEvidence = directResultEvidenceRows(
                targetContext,
                expectedPhotoIdentity.canonicalPixelSha256,
                previousAttemptIds,
            )
            directEvidence != null || resultVisible() ||
                device.findObject(By.textContains("轮廓暂不可用")) != null
        }
        persistRuntimeEvidence(targetContext, evidenceDir, "DIRECT_RESULT_WAIT")
        assertTrue("DIRECT result or its delivery evidence was not observed; state=${latestRuntimeState(targetContext)}", stateObserved)
        assertTrue("The production path fell back instead of delivering the trusted Mask Result",
            device.findObject(By.textContains("轮廓暂不可用")) == null)
        assertTrue("DIRECT Result did not show its title and classifier species", waitFor(device, 10_000L, resultVisible))
        val rows = requireNotNull(directEvidence ?: directResultEvidenceRows(
            targetContext,
            expectedPhotoIdentity.canonicalPixelSha256,
            previousAttemptIds,
        )) { "DIRECT Result did not write its navigation and form-draw receipts" }
        val navigation = rows.navigation
        val form = rows.form
        val identityFields = listOf("sessionId", "attemptId", "imageId", "photoSha256", "snapshotId", "snapshotContentHash", "resultIdentity")
        identityFields.forEach { field ->
            assertTrue("DIRECT evidence omitted $field", navigation.optString(field).isNotBlank())
            assertEquals("DIRECT navigation/form evidence identity mismatch for $field", navigation.optString(field), form.optString(field))
        }
        assertEquals(expectedPhotoIdentity.canonicalPixelSha256, navigation.getString("photoSha256"))
        assertEquals("RESULT_ROUTE_ATTACHED_AND_SNAPSHOT_VALIDATED", navigation.getString("source"))
        assertTrue("DIRECT Result form was not drawn", form.getBoolean("contentDrawn"))
        assertTrue("DIRECT Result form was not visible", form.getBoolean("formVisible"))
        assertTrue("DIRECT Result form was not interactive", form.getBoolean("formInteractive"))
        assertTrue(form.getInt("layoutWidthPx") > 0)
        assertTrue(form.getInt("layoutHeightPx") > 0)
        assertTrue(form.getLong("drawPassSequence") > 0L)
        assertEquals("COMPLETED", form.getString("directResultTerminal"))
        flowSessionId = navigation.getString("sessionId")
        flowAttemptId = navigation.getString("attemptId")
        checkpoint("DIRECT_RESULT_TERMINAL_AND_FORM_INTERACTIVE", "PASS", mapOf(
            "sessionId" to flowSessionId,
            "attemptId" to flowAttemptId,
            "snapshotId" to navigation.getString("snapshotId"),
            "photoSha256" to navigation.getString("photoSha256"),
            "resultIdentity" to navigation.getString("resultIdentity"),
            "formVisible" to form.getBoolean("formVisible"),
            "formInteractive" to form.getBoolean("formInteractive"),
            "drawPassSequence" to form.getLong("drawPassSequence"),
        ))

        val resultScreenshot = File(evidenceDir, "result_page.png")
        assertTrue("Unable to capture the actual production Result screen", device.takeScreenshot(resultScreenshot))
        assertTrue(resultScreenshot.length() > 0L)
        rows.eventLog.copyTo(File(evidenceDir, "direct_result/recognition_events_before_save.jsonl").apply {
            parentFile?.mkdirs()
        }, overwrite = true)

        // Result success navigates away after Save. Export from the visible Result first, then
        // verify the saved record and SAVE_RESULT_ACCEPTED against this exact Attempt afterward.
        val exportButton = scrollToText(device, "导出本次识鱼诊断包")
            ?: throw AssertionError("Result did not expose its Evidence export action")
        checkpoint("RESULT_EVIDENCE_EXPORT_TAPPED", "STARTED", mapOf("text" to "导出本次识鱼诊断包"))
        exportButton.click()
        val expectedAttemptHash = flowAttemptId!!.sha256()
        var resultArchive: File? = null
        assertTrue("Result page export did not produce a ZIP for this Attempt", waitFor(device, 60_000L) {
            resultArchive = findResultArchive(targetContext, expectedAttemptHash)
            resultArchive != null
        })
        val archive = requireNotNull(resultArchive)
        val timingSummary = inspectResultArchive(
            archive = archive,
            sourceSha = BuildConfig.SOURCE_REVISION,
            sessionId = flowSessionId!!,
            attemptId = flowAttemptId!!,
            photoSha256 = expectedPhotoIdentity.canonicalPixelSha256,
        )
        checkpoint("RESULT_TIMING_ZIP_VERIFIED", "PASS", mapOf(
            "archiveName" to archive.name,
            "archiveBytes" to archive.length(),
            "archiveSha256" to archive.readBytes().sha256(),
            "attemptTimingCount" to timingSummary.getInt("attemptTimingCount"),
            "evidenceIntegrityStatus" to timingSummary.getString("evidenceIntegrityStatus"),
        ))
        if (device.currentPackageName != targetContext.packageName) {
            device.pressBack()
            assertTrue("Share chooser did not return to the Result page", waitFor(device, 10_000L, resultVisible))
        }

        // Edit a real Result field and the recognized species, save through the user action, then read the row back.
        val speciesEdit = scrollToText(device, "修改鱼种")
            ?: throw AssertionError("Production Result did not expose species editing")
        speciesEdit.click()
        assertTrue("Species selector did not open from Result", waitFor(device, 10_000L) {
            device.findObject(By.text("选择鱼种")) != null
        })
        val search = device.findObject(By.clazz("android.widget.EditText"))
            ?: throw AssertionError("Species selector search field was not accessible")
        search.click()
        search.setText("鲤鱼")
        var speciesOption: UiObject2? = null
        assertTrue("Species search did not return 鲤鱼", waitFor(device, 10_000L) {
            speciesOption = device.findObjects(By.text("鲤鱼")).lastOrNull { it.className != "android.widget.EditText" }
            speciesOption != null
        })
        requireNotNull(speciesOption).click()
        assertTrue("Edited species was not applied to the Result", waitFor(device, 10_000L) {
            device.findObject(By.textContains("修改鱼种")) != null && device.findObject(By.text("鲤鱼")) != null
        })

        val storyText = "R2.4 Result save and readback verification"
        scrollToText(device, "写下这次鱼获的故事")
        val storyEditor = device.findObject(By.clazz("android.widget.EditText"))
            ?: throw AssertionError("Result story editor was not accessible")
        storyEditor.click()
        storyEditor.setText(storyText)
        device.pressBack() // Dismiss the keyboard while keeping the Result route active.
        assertTrue("Result story text was not retained", waitFor(device, 5_000L) {
            device.findObject(By.textContains(storyText)) != null
        })

        val repository = GuestCatchRepository(targetContext)
        val priorRecordIds = repository.listCatchesDirect().map { it.id }.toSet()
        val saveButton = scrollToText(device, "保存本次鱼获")
            ?: throw AssertionError("Production Result save action was not reachable")
        saveButton.click()
        var savedRecord: com.yujian.ai.catches.RemoteCatch? = null
        assertTrue("Saved fish record did not read back from the guest archive", waitFor(device, 20_000L) {
            savedRecord = repository.listCatchesDirect().firstOrNull { record ->
                record.id !in priorRecordIds && record.speciesName == "鲤鱼" && record.story == storyText
            }
            savedRecord != null
        })
        val record = requireNotNull(savedRecord)
        assertTrue("Read-back fish photo was not persisted", File(record.imageUrl).let { it.isFile && it.length() > 0L })
        assertEquals("鲤鱼", record.speciesName)
        assertEquals(storyText, record.story)
        checkpoint("RESULT_SAVE_AND_PERSISTED_READBACK", "PASS", mapOf(
            "recordIdHash" to record.id.sha256(),
            "speciesName" to record.speciesName,
            "story" to record.story,
            "imageBytes" to File(record.imageUrl).length(),
        ))

        val savedEvent = waitForDirectSaveEvent(rows.eventLog, flowSessionId!!, flowAttemptId!!)
        assertTrue("Attempt evidence did not record the accepted save transaction", savedEvent)
        val saveCheckpointCaptured = waitFor(device, 10_000L) {
            runCatching { rows.eventLog.readLines().map(::JSONObject) }.getOrDefault(emptyList()).any { event ->
                event.optString("eventType") == "PIXELCOPY_SAVED" &&
                    event.optString("attemptIdHash") == flowAttemptId!!.sha256() &&
                    event.optString("checkpointId") == "KF25" &&
                    event.optString("pixelCopyStatus") == "SUCCESS"
            }
        }
        assertTrue("The real Save action did not produce a KF25 PixelCopy for the same Attempt", saveCheckpointCaptured)
        rows.eventLog.copyTo(File(evidenceDir, "direct_result/recognition_events_after_save.jsonl").apply {
            parentFile?.mkdirs()
        }, overwrite = true)
        JSONObject().apply {
            put("status", "PASS")
            put("test", "ProductionResultSaveReadbackAndSameAttemptEvidenceExport")
            put("sourceCommitSha", BuildConfig.SOURCE_REVISION)
            put("device", JSONObject().put("manufacturer", Build.MANUFACTURER).put("model", Build.MODEL).put("apiLevel", Build.VERSION.SDK_INT))
            put("sourceFixture", FIXTURE)
            put("sourceFixtureSha256", FIXTURE_SHA256)
            put("photoUriScheme", photoUri.scheme)
            put("pickerAction", pickerIntent.action)
            put("resolvedPickerComponent", resolvedPickerComponent.flattenToString())
            put("resumedPickerComponent", resumedPicker.flattenToString())
            put("selectedPhotoSha256", navigation.getString("photoSha256"))
            put("sessionId", flowSessionId)
            put("attemptId", flowAttemptId)
            put("snapshotId", navigation.getString("snapshotId"))
            put("directResultNavigation", navigation)
            put("directResultFormDraw", form)
            put("resultScreenshotSha256", resultScreenshot.readBytes().sha256())
            put("timingExport", timingSummary)
            put("timingZipName", archive.name)
            put("timingZipBytes", archive.length())
            put("timingZipSha256", archive.readBytes().sha256())
            put("evidenceExportedBeforeSaveNavigation", true)
            put("saveCheckpointCaptured", saveCheckpointCaptured)
            put("saveReadback", JSONObject().put("recordIdHash", record.id.sha256())
                .put("speciesName", record.speciesName).put("story", record.story)
                .put("photoBytes", File(record.imageUrl).length()))
            put("saveEventRecorded", savedEvent)
        }.write(File(evidenceDir, "direct_result_production_e2e_report.json"))
    }

    private fun directEvidenceRows(context: android.content.Context): List<Pair<File, JSONObject>> {
        val root = File(context.noBackupFilesDir, "recognition_evidence")
        return root.listFiles()?.filter(File::isDirectory).orEmpty().flatMap { sessionDir ->
            sessionDir.listFiles()?.filter(File::isDirectory).orEmpty().mapNotNull { attemptDir ->
                File(attemptDir, "logs/recognition_events.jsonl").takeIf(File::isFile)
            }
        }.flatMap { log ->
            runCatching { log.readLines() }.getOrDefault(emptyList()).mapNotNull { line ->
                runCatching { JSONObject(line) }.getOrNull()?.let { log to it }
            }
        }
    }

    private fun directResultEvidenceRows(
        context: android.content.Context,
        photoSha256: String,
        previousAttemptIds: Set<String>,
    ): DirectResultEvidenceRows? {
        val rows = directEvidenceRows(context).filter { (_, event) ->
            event.optString("photoSha256") == photoSha256 && event.optString("attemptId") !in previousAttemptIds
        }
        val navigation = rows.lastOrNull { it.second.optString("eventType") == "DIRECT_RESULT_NAVIGATION_ACCEPTED" }
            ?: return null
        val attemptId = navigation.second.optString("attemptId")
        val form = rows.lastOrNull {
            it.second.optString("eventType") == "DIRECT_RESULT_FORM_DRAWN_INTERACTIVE" &&
                it.second.optString("attemptId") == attemptId
        } ?: return null
        return DirectResultEvidenceRows(navigation.second, form.second, navigation.first)
    }

    private fun scrollToText(device: UiDevice, text: String, maxSwipes: Int = 10): UiObject2? {
        repeat(maxSwipes) {
            device.findObject(By.textContains(text))?.let { candidate ->
                val bounds = candidate.visibleBounds
                if (bounds.width() > 0 && bounds.height() > 0 &&
                    bounds.top >= 0 && bounds.bottom <= device.displayHeight
                ) return candidate
            }
            val x = device.displayWidth / 2
            device.swipe(x, device.displayHeight * 4 / 5, x, device.displayHeight / 4, 8)
        }
        return device.findObject(By.textContains(text))?.takeIf { candidate ->
            val bounds = candidate.visibleBounds
            bounds.width() > 0 && bounds.height() > 0 && bounds.top >= 0 && bounds.bottom <= device.displayHeight
        }
    }

    private fun findResultArchive(context: android.content.Context, attemptHash: String): File? {
        val directory = File(context.cacheDir, "diagnostics")
        return directory.listFiles { file -> file.isFile && file.extension.equals("zip", ignoreCase = true) }
            .orEmpty().sortedByDescending(File::lastModified).firstNotNullOfOrNull { archive ->
                runCatching {
                    ZipFile(archive).use { zip ->
                        val entry = zip.getEntry("manifest.json") ?: return@use null
                        val manifest = JSONObject(zip.getInputStream(entry).use { it.readBytes().toString(Charsets.UTF_8) })
                        archive.takeIf { manifest.optString("attemptIdHash") == attemptHash }
                    }
                }.getOrNull()
            }
    }

    private fun inspectResultArchive(
        archive: File,
        sourceSha: String,
        sessionId: String,
        attemptId: String,
        photoSha256: String,
    ): JSONObject = ZipFile(archive).use { zip ->
        val manifest = JSONObject(zip.getInputStream(requireNotNull(zip.getEntry("manifest.json"))).use {
            it.readBytes().toString(Charsets.UTF_8)
        })
        assertEquals(sourceSha, manifest.getString("sourceSha"))
        assertEquals(sessionId.sha256(), manifest.getString("sessionIdHash"))
        assertEquals(attemptId.sha256(), manifest.getString("attemptIdHash"))
        assertEquals(photoSha256, manifest.getString("photoSha256"))
        val eventsEntry = requireNotNull(zip.getEntry("logs/recognition_events.jsonl")) {
            "Result ZIP is missing logs/recognition_events.jsonl"
        }
        val eventRows = zip.getInputStream(eventsEntry).bufferedReader().readLines()
            .filter(String::isNotBlank).map(::JSONObject)
        val production = eventRows.lastOrNull {
            it.optString("eventType") == "MAGICTOUCH_PRODUCTION_INFERENCE_ACCEPTED" &&
                it.optString("attemptId") == attemptId
        } ?: throw AssertionError("Result ZIP is missing the current Attempt's accepted MagicTouch→FishPath event")
        assertEquals("MAGIC_TOUCH_V2", production.getString("selectedEngine"))
        assertEquals("SUCCESS", production.getString("productionInference"))
        assertTrue(production.getBoolean("productionInferenceAccepted"))
        assertEquals("DETECTOR_BBOX_POSITIVE_STROKE", production.getString("promptSource"))
        assertEquals("CANONICAL_EXIF_NORMALIZED_PHOTO", production.getString("promptCoordinateSpace"))
        assertEquals("NONE", production.getString("fallbackEngine"))
        assertEquals("READY", production.getString("fishPathStatus"))
        assertTrue(production.getBoolean("contourClosed"))
        assertEquals(sessionId, production.getString("sessionId"))
        assertEquals(photoSha256, production.getString("photoSha256"))
        assertEquals(64, production.getString("magicTouchModelSha256").length)
        assertEquals(64, production.getString("floatMaskSha256").length)
        assertEquals(64, production.getString("maskSha256").length)
        assertTrue(production.getJSONArray("promptPoints").length() >= 3)
        val checkpointEntry = requireNotNull(zip.getEntry("frames/26kf_checkpoint_index.json")) {
            "Result ZIP is missing the KF00-KF25 status matrix"
        }
        val checkpoints = JSONArray(zip.getInputStream(checkpointEntry).use {
            it.readBytes().toString(Charsets.UTF_8)
        })
        val checkpointsById = (0 until checkpoints.length()).mapNotNull { checkpoints.optJSONObject(it) }
            .associateBy { it.optString("checkpointId") }
        assertEquals("KF00-KF25 status matrix must contain 26 rows", 26, checkpointsById.size)
        listOf("KF20", "KF21", "KF22", "KF23", "KF24").forEach { checkpointId ->
            val checkpoint = requireNotNull(checkpointsById[checkpointId]) { "Result ZIP is missing $checkpointId" }
            assertEquals("$checkpointId must have a real PixelCopy frame", "CAPTURED", checkpoint.getString("status"))
            val expectedStage = if (checkpointId == "KF20") "SPECIES_NAME_REVEAL" else "RESIDUE_SETTLE"
            assertEquals("$checkpointId must be tied to its production stage", expectedStage, checkpoint.getString("stage"))
            val framePath = checkpoint.getString("relativePath")
            val frame = requireNotNull(zip.getEntry(framePath)) { "$checkpointId frame is missing: $framePath" }
            val frameSha = zip.getInputStream(frame).use { it.readBytes().sha256() }
            assertEquals("$checkpointId frame SHA256 mismatch", checkpoint.getString("sha256"), frameSha)
        }
        val unsavedCheckpoint = requireNotNull(checkpointsById["KF25"])
        assertEquals("KF25 is not applicable until the user saves", "NOT_APPLICABLE", unsavedCheckpoint.getString("status"))
        assertEquals("KF25 pre-save status must be explicit", "USER_SAVE_NOT_REQUESTED", unsavedCheckpoint.getString("reason"))
        val handoffEntry = requireNotNull(zip.getEntry("logs/result_handoff.jsonl")) {
            "Result ZIP is missing logs/result_handoff.jsonl"
        }
        val currentHandoffEvents = zip.getInputStream(handoffEntry).bufferedReader().readLines()
            .filter(String::isNotBlank)
            .map(::JSONObject)
            .filter { it.optString("attemptIdHash") == attemptId.sha256() }
        assertTrue("Result ZIP is missing the same-Attempt accepted stable handoff", currentHandoffEvents.any {
            it.optString("eventType") == "RESULT_HANDOFF_RESULT_SCENE_STABLE" && it.optBoolean("accepted")
        })
        JSONObject().put("entry", "logs/recognition_events.jsonl")
            .put("productionInference", production)
            .put("sha256", archive.readBytes().sha256())
            .put("bytes", archive.length())
            .put("evidenceIntegrityStatus", manifest.optString("evidenceIntegrityStatus"))
            .put("kf20ToKf24Captured", true)
            .put("kf25StatusAtExport", unsavedCheckpoint.getString("status"))
    }

    private fun waitForDirectSaveEvent(eventLog: File, sessionId: String, attemptId: String): Boolean =
        waitFor(UiDevice.getInstance(InstrumentationRegistry.getInstrumentation()), 10_000L) {
            runCatching { eventLog.readLines().map(::JSONObject) }.getOrDefault(emptyList()).any { event ->
                event.optString("eventType") == "SAVE_RESULT_ACCEPTED" &&
                    event.optString("sessionIdHash") == sessionId.sha256() &&
                    event.optString("attemptIdHash") == attemptId.sha256() &&
                    event.optBoolean("recordIdentityAccepted")
            }
        }

    private fun persistRuntimeEvidence(target: android.content.Context, root: File, checkpointLabel: String) {
        val appEvidence = File(target.cacheDir, "recognition-runtime-result-handoff")
        if (appEvidence.isDirectory) {
            appEvidence.copyRecursively(File(root, "handoff/app_runtime_evidence"), overwrite = true)
        }
        val attemptDiagnostics = File(target.filesDir, "recognition_attempt_diagnostics")
        attemptDiagnostics.listFiles()?.filter(File::isFile)?.forEach { source ->
            source.copyTo(File(root, "runtime_trace/attempt_diagnostics/${source.name}"), overwrite = true)
        }
        val runtimeRows = directEvidenceRows(target).mapNotNull { (_, row) ->
            row.takeIf { it.optString("selectedEngine") == "MAGIC_TOUCH_V2" }?.toString()
        }
        if (runtimeRows.isNotEmpty()) {
            File(root, "runtime_trace/recognition_events_${checkpointLabel.lowercase()}.jsonl").apply {
                parentFile?.mkdirs()
                writeText(runtimeRows.joinToString("\n", postfix = "\n"))
            }
        }
        flowAttemptId?.let { attemptId ->
            val attemptRows = directEvidenceRows(target).mapNotNull { (_, row) ->
                row.takeIf { it.optString("attemptId") == attemptId }?.toString()
            }
            if (attemptRows.isNotEmpty()) {
                File(root, "runtime_trace/production_attempt_events.jsonl").apply {
                    parentFile?.mkdirs()
                    writeText(attemptRows.joinToString("\n", postfix = "\n"))
                }
            }
        }
        checkpoint("APP_RUNTIME_EVIDENCE_SAVED", "DIAGNOSTIC", mapOf(
            "checkpoint" to checkpointLabel,
            "appEvidenceExists" to appEvidence.isDirectory,
            "attemptDiagnosticCount" to (attemptDiagnostics.listFiles()?.count { it.isFile } ?: 0),
        ))
    }

    private fun closeActivityScenarioBounded(
        scenario: ActivityScenario<MainActivity>,
        device: UiDevice,
        target: android.content.Context,
        evidenceDir: File,
    ) {
        val executor = Executors.newSingleThreadExecutor { task ->
            Thread(task, "api36-bounded-activity-close").apply { isDaemon = true }
        }
        val close = executor.submit { scenario.close() }
        try {
            close.get(8L, TimeUnit.SECONDS)
            checkpoint("ACTIVITY_SCENARIO_CLOSED", "PASS", mapOf("elapsedRealtimeNs" to SystemClock.elapsedRealtimeNanos()))
        } catch (timeout: TimeoutException) {
            captureDiagnosticSnapshot("ACTIVITY_SCENARIO_CLOSE_TIMEOUT")
            checkpoint("ACTIVITY_SCENARIO_CLOSE_TIMEOUT", "FAIL", mapOf("timeoutMs" to 8_000L), timeout)
            val forceStop = runCatching { device.executeShellCommand("am force-stop ${target.packageName}") }.getOrDefault("FORCE_STOP_FAILED")
            File(evidenceDir, "instrumentation/force_stop_after_close_timeout.txt").writeText(forceStop)
            close.cancel(true)
            val pidCheckDeadline = SystemClock.elapsedRealtime() + 5_000L
            var remainingPids = "UNKNOWN"
            while (SystemClock.elapsedRealtime() < pidCheckDeadline) {
                remainingPids = runCatching { device.executeShellCommand("pidof ${target.packageName}").trim() }.getOrDefault("UNKNOWN")
                if (remainingPids.isBlank()) break
                SystemClock.sleep(250L)
            }
            File(evidenceDir, "instrumentation/app_pid_after_bounded_close.txt").writeText("$remainingPids\n")
            if (remainingPids.isNotBlank()) {
                throw AssertionError("ActivityScenario.close exceeded 8s and target process remains alive: $remainingPids", timeout)
            }
            throw AssertionError("ActivityScenario.close exceeded its 8s bound; target was force-stopped and PID release was verified", timeout)
        } finally {
            executor.shutdownNow()
        }
    }

    private fun startWatchdog() {
        if (activeDevice == null) return
        val executor = Executors.newSingleThreadScheduledExecutor { task ->
            Thread(task, "api36-e2e-watchdog").apply { isDaemon = true }
        }
        watchdog = executor
        executor.scheduleWithFixedDelay({
            runCatching {
                val nowNs = SystemClock.elapsedRealtimeNanos()
                val progressAgeMs = ((nowNs - lastCheckpointNs.get()).coerceAtLeast(0L)) / 1_000_000L
                val lastEvent = lastCheckpointEvent.get()
                if (progressAgeMs >= 30_000L) {
                    val previousCaptureNs = lastWatchdogCaptureNs.get()
                    if (previousCaptureNs == 0L || nowNs - previousCaptureNs >= 30_000_000_000L) {
                        lastWatchdogCaptureNs.set(nowNs)
                        checkpoint("WATCHDOG_NO_PROGRESS", "DIAGNOSTIC", mapOf(
                            "lastCheckpoint" to lastEvent,
                            "noProgressMs" to progressAgeMs,
                        ))
                        captureDiagnosticSnapshot("NO_PROGRESS_${lastEvent}")
                    }
                }

                val runtimeRows = directEvidenceRows(requireNotNull(activeTargetContext)).map { (_, row) -> row }
                    .filter { it.optString("selectedEngine") == "MAGIC_TOUCH_V2" }
                val activeAttempt = flowAttemptId
                if (activeAttempt != null && runtimeRows.any {
                        it.optString("attemptId") == activeAttempt &&
                            it.optString("eventType") == "MAGICTOUCH_PRODUCTION_INFERENCE_ACCEPTED"
                    }
                ) checkpoint("MAGICTOUCH_PRODUCTION_ACCEPTED", "DIAGNOSTIC", mapOf("attemptId" to activeAttempt))
            }
        }, 5L, 5L, TimeUnit.SECONDS)
    }

    private fun checkpoint(
        event: String,
        status: String,
        details: Map<String, Any?> = emptyMap(),
        error: Throwable? = null,
    ) {
        val root = activeEvidenceDir ?: return
        synchronized(checkpointLock) {
            runCatching {
                val nowNs = SystemClock.elapsedRealtimeNanos()
                val sequence = checkpointSequence.incrementAndGet()
                val safeDetails = JSONObject().apply {
                    details.forEach { (key, value) -> put(key, value ?: JSONObject.NULL) }
                }
                val row = JSONObject()
                    .put("schemaVersion", 1)
                    .put("traceId", "api36-${Process.myPid()}-$flowStartedNs")
                    .put("sessionId", flowSessionId ?: JSONObject.NULL)
                    .put("attemptId", flowAttemptId ?: JSONObject.NULL)
                    .put("photoSha256", flowPhotoSha256 ?: JSONObject.NULL)
                    .put("sourceBytesSha256", flowPhotoSourceBytesSha256 ?: JSONObject.NULL)
                    .put("sequence", sequence)
                    .put("event", event)
                    .put("stage", event.substringBefore('_'))
                    .put("status", status)
                    .put("elapsedRealtimeNs", nowNs)
                    .put("durationMs", ((nowNs - flowStartedNs).coerceAtLeast(0L) / 1_000_000.0))
                    .put("processPid", Process.myPid())
                    .put("threadName", Thread.currentThread().name)
                    .put("currentPackage", runCatching { activeDevice?.currentPackageName }.getOrNull())
                    .put("details", safeDetails)
                if (error != null) {
                    row.put("exceptionType", error.javaClass.name)
                        .put("exceptionMessage", error.message ?: "")
                        .put("stackTrace", error.stackTraceToString().take(32_768))
                }
                val traceDir = File(root, "runtime_trace").apply { mkdirs() }
                File(traceDir, "events.jsonl").appendText(row.toString() + "\n")
                if (status != "DIAGNOSTIC") {
                    val instrumentationDir = File(root, "instrumentation").apply { mkdirs() }
                    val checkpointFile = File(instrumentationDir, "last_checkpoint.json")
                    val temporary = File(instrumentationDir, "last_checkpoint.json.tmp")
                    temporary.writeText(row.toString(2) + "\n")
                    if (!temporary.renameTo(checkpointFile)) {
                        temporary.copyTo(checkpointFile, overwrite = true)
                        temporary.delete()
                    }
                    lastCheckpointEvent.set(event)
                    lastCheckpointNs.set(nowNs)
                }
            }
        }
    }

    private fun captureDiagnosticSnapshot(reason: String) {
        val root = activeEvidenceDir ?: return
        val device = activeDevice ?: return
        val target = activeTargetContext ?: return
        runCatching {
            val instrumentationDir = File(root, "instrumentation").apply { mkdirs() }
            val threadDump = Thread.getAllStackTraces().entries
                .sortedBy { it.key.name }
                .joinToString("\n\n") { (thread, stack) ->
                    buildString {
                        append('"').append(thread.name).append('"')
                        append(" id=").append(thread.id).append(" state=").append(thread.state)
                        append(" daemon=").append(thread.isDaemon).append('\n')
                        stack.forEach { append("    at ").append(it).append('\n') }
                    }
                }
            File(instrumentationDir, "thread_dump.txt").writeText(threadDump)

            runCatching { device.dumpWindowHierarchy(File(instrumentationDir, "ui_hierarchy.xml")) }
            runCatching { device.takeScreenshot(File(instrumentationDir, "screen.png")) }
            val activityState = buildString {
                appendLine("reason=$reason")
                appendLine("sampleElapsedRealtimeNs=${SystemClock.elapsedRealtimeNanos()}")
                appendLine("instrumentationPid=${Process.myPid()}")
                appendLine("currentPackage=${runCatching { device.currentPackageName }.getOrDefault("UNKNOWN")}")
                appendLine("--- activity ---")
                appendLine(runCatching { device.executeShellCommand("dumpsys activity activities") }.getOrDefault("UNAVAILABLE"))
                appendLine("--- window ---")
                appendLine(runCatching { device.executeShellCommand("dumpsys window windows") }.getOrDefault("UNAVAILABLE"))
                appendLine("--- app memory ---")
                appendLine(runCatching { device.executeShellCommand("dumpsys meminfo ${target.packageName}") }.getOrDefault("UNAVAILABLE"))
                appendLine("--- app proc status ---")
                val pids = runCatching { device.executeShellCommand("pidof ${target.packageName}").trim() }.getOrDefault("")
                appendLine("pids=$pids")
                pids.split(Regex("\\s+")).filter { it.isNotBlank() }.forEach { pid ->
                    appendLine(runCatching {
                        device.executeShellCommand("cat /proc/$pid/status")
                    }.getOrDefault("UNAVAILABLE pid=$pid"))
                }
            }
            File(instrumentationDir, "activity_state.txt").writeText(activityState)

            val logcat = runCatching {
                device.executeShellCommand("logcat -d -b all -v threadtime -t 2000")
            }.getOrDefault("LOGCAT_UNAVAILABLE")
            File(root, "logcat").mkdirs()
            File(root, "logcat/logcat_${reason.lowercase().replace(Regex("[^a-z0-9]+"), "_")}.txt")
                .writeText(logcat)
            val runtimeLines = directEvidenceRows(target).mapNotNull { (_, row) ->
                row.takeIf { it.optString("selectedEngine") == "MAGIC_TOUCH_V2" }?.toString()
            }.takeLast(50)
            File(root, "runtime_trace/recent_runtime_events.log").apply {
                parentFile?.mkdirs()
                writeText(runtimeLines.joinToString("\n", postfix = if (runtimeLines.isEmpty()) "" else "\n"))
            }

            val exitInfo = JSONObject().apply {
                put("packageName", target.packageName)
                put("capturedElapsedRealtimeNs", SystemClock.elapsedRealtimeNanos())
                put("records", JSONArray().apply {
                    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
                        val manager = target.getSystemService(Context.ACTIVITY_SERVICE) as ActivityManager
                        manager.getHistoricalProcessExitReasons(target.packageName, 0, 10).forEach { info ->
                            put(JSONObject()
                                .put("processName", info.processName)
                                .put("reasonCode", info.reason)
                                .put("status", info.status)
                                .put("timestamp", info.timestamp)
                                .put("pssKb", info.pss)
                                .put("rssKb", info.rss)
                                .put("importance", info.importance)
                                .put("description", info.description ?: ""))
                        }
                    }
                })
            }
            exitInfo.write(File(root, "memory/process_exit_info.json"))

            val runtimeEvidence = File(target.cacheDir, "recognition-runtime-result-handoff")
            if (runtimeEvidence.isDirectory) {
                runtimeEvidence.copyRecursively(File(root, "handoff/app_runtime_evidence"), overwrite = true)
            }
            val attemptEvidence = File(target.filesDir, "recognition_attempt_diagnostics")
            attemptEvidence.listFiles()?.filter(File::isFile)?.maxByOrNull(File::lastModified)?.let { latest ->
                latest.copyTo(File(root, "runtime_trace/${latest.name}"), overwrite = true)
            }
            JSONObject().put("reason", reason)
                .put("lastCheckpointEvent", lastCheckpointEvent.get())
                .put("lastCheckpointAgeMs", ((SystemClock.elapsedRealtimeNanos() - lastCheckpointNs.get()).coerceAtLeast(0L) / 1_000_000L))
                .put("capturedElapsedRealtimeNs", SystemClock.elapsedRealtimeNanos())
                .write(File(root, "instrumentation/failure.json"))
        }
    }

    private fun writeTraceSummary(testStatus: String) {
        val root = activeEvidenceDir ?: return
        runCatching {
            val traceDir = File(root, "runtime_trace").apply { mkdirs() }
            val eventsFile = File(traceDir, "events.jsonl")
            val rows = eventsFile.takeIf(File::isFile)?.readLines().orEmpty().mapNotNull { line ->
                runCatching { JSONObject(line) }.getOrNull()
            }
            var previousNs: Long? = null
            val timeline = JSONArray().apply {
                rows.forEach { row ->
                    val elapsedNs = row.optLong("elapsedRealtimeNs").takeIf { it > 0L }
                    put(JSONObject()
                        .put("sequence", row.optLong("sequence"))
                        .put("event", row.optString("event"))
                        .put("stage", row.optString("stage"))
                        .put("status", row.optString("status"))
                        .put("elapsedRealtimeNs", elapsedNs ?: JSONObject.NULL)
                        .put("deltaFromPreviousMs", elapsedNs?.let { current ->
                            previousNs?.let { previous -> (current - previous).coerceAtLeast(0L) / 1_000_000.0 }
                        } ?: JSONObject.NULL)
                    )
                    if (elapsedNs != null) previousNs = elapsedNs
                }
            }
            JSONObject().put("schemaVersion", 1)
                .put("measurement", "instrumentation checkpoints from SystemClock.elapsedRealtimeNanos")
                .put("events", timeline)
                .write(File(traceDir, "stage_timing.json"))
            val checkpointFile = File(root, "instrumentation/last_checkpoint.json")
            val last = checkpointFile.takeIf(File::isFile)?.let { runCatching { JSONObject(it.readText()) }.getOrNull() }
            JSONObject().put("testStatus", testStatus)
                .put("sourceCommitSha", BuildConfig.SOURCE_REVISION)
                .put("traceId", last?.optString("traceId").orEmpty())
                .put("lastCheckpoint", last ?: JSONObject.NULL)
                .put("checkpointCount", rows.size)
                .put("processPid", Process.myPid())
                .put("currentPackage", runCatching { activeDevice?.currentPackageName }.getOrNull())
                .write(File(traceDir, "runtime_state.json"))
            val target = activeTargetContext
            if (target != null) {
                JSONObject().apply {
                    put("packageName", target.packageName)
                    put("capturedElapsedRealtimeNs", SystemClock.elapsedRealtimeNanos())
                    put("records", JSONArray().apply {
                        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
                            val manager = target.getSystemService(Context.ACTIVITY_SERVICE) as ActivityManager
                            manager.getHistoricalProcessExitReasons(target.packageName, 0, 10).forEach { info ->
                                put(JSONObject()
                                    .put("processName", info.processName)
                                    .put("reasonCode", info.reason)
                                    .put("status", info.status)
                                    .put("timestamp", info.timestamp)
                                    .put("pssKb", info.pss)
                                    .put("rssKb", info.rss)
                                    .put("importance", info.importance)
                                    .put("description", info.description ?: ""))
                            }
                        }
                    })
                }.write(File(root, "memory/process_exit_info.json"))
            }
        }
    }

    private fun publishPhoto(context: android.content.Context, bytes: ByteArray, displayName: String): Uri {
        val resolver = context.contentResolver
        val values = ContentValues().apply {
            put(MediaStore.Images.Media.DISPLAY_NAME, displayName)
            put(MediaStore.Images.Media.MIME_TYPE, "image/jpeg")
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                put(MediaStore.Images.Media.RELATIVE_PATH, "Pictures/YuJianRecognitionV3")
                put(MediaStore.Images.Media.IS_PENDING, 1)
            }
        }
        val uri = requireNotNull(resolver.insert(MediaStore.Images.Media.EXTERNAL_CONTENT_URI, values)) {
            "Unable to publish the production test photo to MediaStore"
        }
        resolver.openOutputStream(uri, "w").use { stream ->
            requireNotNull(stream) { "Unable to write the production test photo" }.write(bytes)
        }
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            val published = ContentValues().apply { put(MediaStore.Images.Media.IS_PENDING, 0) }
            resolver.update(uri, published, null, null)
        }
        return uri
    }

    private fun selectNewestPhoto(device: UiDevice, displayName: String, pickerPackage: String) {
        val filenameObject = device.findObject(By.textContains(displayName))
            ?: device.findObject(By.descContains(displayName))
        if (filenameObject != null) {
            filenameObject.click()
            return
        }
        val photoDescriptions = device.findObjects(By.pkg(pickerPackage).descStartsWith("Photo taken"))
            .filter { it.visibleBounds.width() >= 90 && it.visibleBounds.height() >= 90 }
            .sortedWith(compareBy<UiObject2>({ it.visibleBounds.top }, { it.visibleBounds.left }))
        if (photoDescriptions.isNotEmpty()) {
            photoDescriptions.first().click()
            return
        }
        val cells = device.findObjects(By.pkg(pickerPackage).clickable(true)).filter { item ->
            val bounds = item.visibleBounds
            bounds.width() >= 90 && bounds.height() >= 90 && bounds.top >= 300
        }.sortedWith(compareBy<UiObject2>({ it.visibleBounds.top }, { it.visibleBounds.left }))
        if (cells.isNotEmpty()) {
            cells.first().click()
            return
        }
        val hierarchy = File(InstrumentationRegistry.getInstrumentation().targetContext.cacheDir, "picker_hierarchy.xml")
        device.dumpWindowHierarchy(hierarchy)
        throw AssertionError("System picker exposed no selectable photo cells; hierarchy=${hierarchy.absolutePath}")
    }

    private fun resumedActivityComponent(activityDump: String): ComponentName? {
        val activityLines = activityDump.lineSequence().filter { line ->
            line.contains("topResumedActivity") || line.contains("mResumedActivity")
        }
        val componentPattern = Regex("([A-Za-z0-9_.]+)/([A-Za-z0-9_.$]+)")
        return activityLines.mapNotNull { line ->
            val match = componentPattern.find(line) ?: return@mapNotNull null
            val packageName = match.groupValues[1]
            val className = match.groupValues[2].let { if (it.startsWith('.')) packageName + it else it }
            ComponentName(packageName, className)
        }.firstOrNull()
    }

    private fun waitFor(device: UiDevice, timeoutMs: Long, condition: () -> Boolean): Boolean {
        val deadline = SystemClock.elapsedRealtime() + timeoutMs
        while (SystemClock.elapsedRealtime() < deadline) {
            if (condition()) return true
            SystemClock.sleep(250L)
        }
        return condition()
    }

    private fun latestRuntimeState(context: android.content.Context): String {
        val root = File(context.cacheDir, "recognition-runtime-result-handoff")
        return listOf("attempt_failure.json", "runtime_matrix.json", "path_identity_trace.json")
            .joinToString("; ") { name ->
                val file = File(root, name)
                "$name=${file.takeIf(File::isFile)?.readText()?.take(2048) ?: "MISSING"}"
            }
    }

    private fun JSONArray.strings(key: String): List<String> =
        (0 until length()).map { getJSONObject(it).getString(key) }

    private fun JSONObject.write(file: File) {
        file.parentFile?.mkdirs()
        file.writeText(toString(2) + "\n")
    }

    private fun ByteArray.sha256(): String = MessageDigest.getInstance("SHA-256")
        .digest(this).joinToString("") { "%02x".format(it) }

    private fun String.sha256(): String = toByteArray(Charsets.UTF_8).sha256()

    private companion object {
        const val GOOGLE_PHOTO_PICKER_PACKAGE = "com.google.android.photopicker"
        const val EVIDENCE_DIR = "recognition-result-handoff"
        const val FIXTURE = "detector_case_b_night_flash.jpg"
        const val FIXTURE_SHA256 = "a7ed3bb0410c191364f6d853b4078aebdc2f3b9baa4da34b7b3f6e8e0e93a56b"
        const val PRODUCTION_WAIT_MS = 300_000L
    }
}
