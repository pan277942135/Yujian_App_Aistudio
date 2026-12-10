package com.yujian.ai.ui.recognition.diagnostics

import java.io.File
import java.io.FileOutputStream
import java.io.ByteArrayOutputStream
import java.io.OutputStream
import java.security.MessageDigest
import java.util.zip.ZipEntry
import java.util.zip.ZipFile
import java.util.zip.ZipOutputStream
import org.json.JSONArray
import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class RecognitionEvidenceZipExporterTest {
    @Test
    fun resultRouteUsesAttemptScopedProducerEventsAndZipRetainsThemWithoutLiveProvider() {
        val identity = RecognitionEvidenceIdentity(
            "session-r24", "attempt-r24", "photo-r24", "a".repeat(64),
        )
        val producerRows = listOf(
            slimSamEvent("VISION_ENCODER", "VISION_ENCODER_END", identity).copy(result = "PASS"),
            slimSamEvent("MASK_DECODER", "MASK_DECODER_END", identity).copy(result = "PASS"),
            slimSamEvent("SLIMSAM_RESULT", "SLIMSAM_RESULT_READY", identity).copy(result = "READY"),
            slimSamEvent("TRUSTED_MASK", "TRUSTED_MASK_READY", identity).copy(result = "READY"),
            slimSamEvent("SLIMSAM_UI_RESULT", "SLIMSAM_UI_RESULT_READY", identity).copy(result = "READY"),
        )
        val store = AttemptScopedSlimSamTimingStore().apply {
            beginAttempt(identity)
            recordAll(producerRows)
        }
        val degraded = mutableListOf<String>()
        val rowsResolvedByResultRoute = RecognitionEvidenceZipExporter.resolveSlimSamTimingEvents(
            argument = emptyList(),
            recorderSnapshot = store::snapshot,
            provider = null,
            degradedReasons = degraded,
            activeIdentity = identity,
        )
        assertEquals(producerRows, rowsResolvedByResultRoute)
        assertTrue(degraded.contains("SLIMSAM_TIMING_SOURCE:RECORDER_MIRROR"))
        assertFalse(RecognitionEvidenceZipExporter.isResultAttemptTimingMissing("RESULT", identity, rowsResolvedByResultRoute))

        val root = java.nio.file.Files.createTempDirectory("r24-result-timing-zip").toFile()
        try {
            val staging = File(root, "snapshot").apply { mkdirs() }
            val jsonl = rowsResolvedByResultRoute.joinToString("\n", postfix = "\n") {
                RecognitionEvidenceZipExporter.slimSamTimingJson(it)
            }
            File(staging, "logs/slimsam_timing.jsonl").apply {
                parentFile!!.mkdirs()
                writeText(jsonl)
            }
            File(staging, "performance/encoder_decoder_analysis.json").apply {
                parentFile!!.mkdirs()
                writeText(RecognitionSlimSamPerformanceReport.encoderDecoderAnalysis(rowsResolvedByResultRoute).toString())
            }
            val archive = File(root, "result.zip")
            RecognitionEvidenceZipExporter.packageSnapshotAndVerify(staging, archive) { hashes ->
                JSONObject().put("schemaVersion", 2).put("fileSha256", JSONObject(hashes))
                    .toString().toByteArray(Charsets.UTF_8)
            }

            ZipFile(archive).use { zip ->
                val archivedRows = zip.getInputStream(zip.getEntry("logs/slimsam_timing.jsonl"))
                    .bufferedReader().readLines().filter(String::isNotBlank)
                assertEquals(5, archivedRows.size)
                assertTrue(archivedRows.all { JSONObject(it).optString("recognitionAttemptId") == identity.attemptId })
                val report = JSONObject(zip.getInputStream(zip.getEntry("performance/encoder_decoder_analysis.json"))
                    .use { it.readBytes().toString(Charsets.UTF_8) })
                assertEquals(RecognitionSlimSamPerformanceReport.STATUS_COMPLETE, report.getString("status"))
            }
        } finally {
            root.deleteRecursively()
        }
    }

    @Test
    fun exactAttemptResolutionKeepsCurrentSessionInitAndRejectsStaleAttemptRows() {
        val identity = RecognitionEvidenceIdentity("session-r24", "attempt-r24", "photo-r24", "a".repeat(64))
        val sessionInit = slimSamEvent(
            "VISION_SESSION_CREATE",
            "VISION_SESSION_CREATE_END",
            RecognitionEvidenceIdentity("", "", "", ""),
        ).copy(
            sessionGeneration = 3L,
            modelSha256 = "vision-model-sha",
        )
        val current = slimSamEvent("VISION_ENCODER", "VISION_ENCODER_TOTAL", identity).copy(sessionGeneration = 3L)
        val stale = slimSamEvent(
            "MASK_DECODER", "MASK_DECODER_TOTAL", identity.copy(attemptId = "older-attempt"),
        ).copy(sessionGeneration = 3L)
        val olderSession = sessionInit.copy(sessionGeneration = 2L, startUptimeNs = 0L)
        val degraded = mutableListOf<String>()

        val resolved = RecognitionEvidenceZipExporter.resolveSlimSamTimingEvents(
            argument = listOf(stale),
            recorderSnapshot = { listOf(sessionInit, current, olderSession) },
            provider = null,
            degradedReasons = degraded,
            activeIdentity = identity,
        )

        assertEquals(setOf(sessionInit, current), resolved.toSet())
        assertFalse("A complete prior Attempt is normal journal history", degraded.contains("SLIMSAM_TIMING_CROSS_ATTEMPT_DROPPED"))
        assertTrue(RecognitionEvidenceZipExporter.isResultAttemptTimingMissing("RESULT", identity, resolved))
        val successfulAttempt = resolved + listOf(
            slimSamEvent("VISION_ENCODER", "VISION_ENCODER_END", identity).copy(sessionGeneration = 3L, result = "PASS"),
            slimSamEvent("MASK_DECODER", "MASK_DECODER_END", identity).copy(sessionGeneration = 3L, result = "PASS"),
            slimSamEvent("SLIMSAM_RESULT", "SLIMSAM_RESULT_READY", identity).copy(sessionGeneration = 3L, result = "READY"),
            slimSamEvent("TRUSTED_MASK", "TRUSTED_MASK_READY", identity).copy(sessionGeneration = 3L, result = "READY"),
            slimSamEvent("SLIMSAM_UI_RESULT", "SLIMSAM_UI_RESULT_READY", identity).copy(sessionGeneration = 3L, result = "READY"),
        )
        assertFalse(RecognitionEvidenceZipExporter.isResultAttemptTimingMissing("RESULT", identity, successfulAttempt))
        val cachedAttempt = successfulAttempt.filterNot {
            it.stageName == "VISION_ENCODER" && it.eventName == "VISION_ENCODER_END"
        } + slimSamEvent("EMBEDDING_CACHE", "EMBEDDING_CACHE_HIT", identity)
            .copy(sessionGeneration = 3L, result = "HIT")
        assertFalse("A real embedding-cache hit is valid Encoder-path evidence",
            RecognitionEvidenceZipExporter.isResultAttemptTimingMissing("RESULT", identity, cachedAttempt))
        assertTrue(RecognitionEvidenceZipExporter.isResultAttemptTimingMissing("RESULT", identity, listOf(sessionInit)))
        assertFalse(RecognitionEvidenceZipExporter.isResultAttemptTimingMissing("RECOGNITION_ISSUE", identity, emptyList()))

        val sessionJson = JSONObject(RecognitionEvidenceZipExporter.slimSamTimingJson(sessionInit))
        assertEquals("RUNTIME_SESSION", sessionJson.getString("eventScope"))
        assertEquals(3L, sessionJson.getLong("sessionGeneration"))
        val attemptJson = JSONObject(RecognitionEvidenceZipExporter.slimSamTimingJson(current))
        assertEquals("ATTEMPT", attemptJson.getString("eventScope"))

        val partialIdentityDegraded = mutableListOf<String>()
        RecognitionEvidenceZipExporter.resolveSlimSamTimingEvents(
            argument = listOf(current.copy(imageId = "")),
            recorderSnapshot = { emptyList() },
            provider = null,
            degradedReasons = partialIdentityDegraded,
            activeIdentity = identity,
        )
        assertTrue(partialIdentityDegraded.contains("SLIMSAM_TIMING_CROSS_ATTEMPT_DROPPED"))
    }

    @Test
    fun completeCurrentAttemptIgnoresPriorJournalRowsWithoutDegradingItsEvidence() {
        val identity = RecognitionEvidenceIdentity("session-r24", "attempt-current", "photo-r24", "a".repeat(64))
        val previousIdentity = identity.copy(attemptId = "attempt-previous")
        val currentRows = listOf(
            slimSamEvent("VISION_ENCODER", "VISION_ENCODER_END", identity).copy(result = "PASS", sessionGeneration = 4L),
            slimSamEvent("MASK_DECODER", "MASK_DECODER_END", identity).copy(result = "PASS", sessionGeneration = 4L),
            slimSamEvent("SLIMSAM_RESULT", "SLIMSAM_RESULT_READY", identity).copy(result = "READY", sessionGeneration = 4L),
            slimSamEvent("TRUSTED_MASK", "TRUSTED_MASK_READY", identity).copy(result = "READY", sessionGeneration = 4L),
            slimSamEvent("SLIMSAM_UI_RESULT", "SLIMSAM_UI_RESULT_READY", identity).copy(result = "READY", sessionGeneration = 4L),
        )
        val priorAttempt = slimSamEvent("VISION_ENCODER", "VISION_ENCODER_END", previousIdentity)
        val priorSession = slimSamEvent(
            "VISION_SESSION_CREATE", "VISION_SESSION_CREATE_END", RecognitionEvidenceIdentity("", "", "", ""),
        ).copy(sessionGeneration = 3L)
        val degraded = mutableListOf<String>()

        val resolved = RecognitionEvidenceZipExporter.resolveSlimSamTimingEvents(
            argument = currentRows + priorAttempt + priorSession,
            recorderSnapshot = { emptyList() },
            provider = null,
            degradedReasons = degraded,
            activeIdentity = identity,
        )

        assertEquals(currentRows.toSet(), resolved.toSet())
        assertTrue(degraded.isEmpty())
        assertFalse(RecognitionEvidenceZipExporter.isResultAttemptTimingMissing("RESULT", identity, resolved))
    }

    @Test
    fun unavailableEvidenceIsDeclaredInsteadOfSynthesizedAsEmptyFiles() {
        val root = java.nio.file.Files.createTempDirectory("yujian-evidence-availability").toFile()
        val logs = File(root, "logs").apply { mkdirs() }
        val reports = File(root, "reports").apply { mkdirs() }
        val emptyEvents = File(logs, "model_inference.jsonl").apply { writeText("") }
        try {
            val degraded = RecognitionEvidenceZipExporter.writeEvidenceAvailability(logs, reports)
            val availability = JSONObject(File(reports, "evidence_availability.json").readText())
            assertEquals("NOT_RUN", availability.getJSONObject("files").getJSONObject("logs/model_inference.jsonl").getString("status"))
            assertEquals("UNAVAILABLE", availability.getJSONObject("files").getJSONObject("reports/model_summary.json").getString("status"))
            assertTrue(degraded.any { it.contains("logs/model_inference.jsonl") })
            assertTrue(!emptyEvents.exists())
            assertTrue(!File(reports, "model_summary.json").exists())
        } finally {
            root.deleteRecursively()
        }
    }

    @Test fun archiveCopyPreservesBytesForDocumentProvider() {
        val bytes = ByteArray(140_000) { it.toByte() }
        val output = ByteArrayOutputStream()
        assertEquals(bytes.size.toLong(), RecognitionEvidenceZipExporter.copyArchive(bytes.inputStream(), output))
        assertTrue(bytes.contentEquals(output.toByteArray()))
    }

    @Test(expected = java.io.IOException::class)
    fun documentProviderWriteFailurePropagates() {
        val output = object : OutputStream() {
            override fun write(value: Int) { throw java.io.IOException("provider rejected write") }
            override fun write(data: ByteArray, offset: Int, length: Int) { throw java.io.IOException("provider rejected write") }
        }
        RecognitionEvidenceZipExporter.copyArchive(byteArrayOf(1, 2).inputStream(), output)
    }
    @Test fun archiveContainsExactlyTheHashedFilesAndMatchingManifest() {
        val content = "{\"schemaVersion\":1,\"sequence\":1,\"eventType\":\"test\"}\n".toByteArray()
        val manifest = "{\"schemaVersion\":1}\n".toByteArray()
        val archive = createArchive(content, manifest)

        RecognitionEvidenceArchiveVerifier.verify(
            archive,
            mapOf("logs/recognition_events.jsonl" to sha256(content)),
            manifest,
        )
        assertTrue(archive.isFile)
    }

    @Test(expected = IllegalStateException::class)
    fun archiveRejectsAChangedManifest() {
        val content = "{\"schemaVersion\":1,\"sequence\":1,\"eventType\":\"test\"}\n".toByteArray()
        val manifest = "{\"schemaVersion\":1}\n".toByteArray()
        val archive = createArchive(content, manifest)
        RecognitionEvidenceArchiveVerifier.verify(
            archive,
            mapOf("logs/recognition_events.jsonl" to sha256(content)),
            "{}\n".toByteArray(),
        )
    }

    @Test(expected = IllegalStateException::class)
    fun archiveRejectsAChangedFileHash() {
        val content = "{\"schemaVersion\":1,\"sequence\":1,\"eventType\":\"test\"}\n".toByteArray()
        val manifest = "{\"schemaVersion\":1}\n".toByteArray()
        val archive = createArchive(content, manifest)
        RecognitionEvidenceArchiveVerifier.verify(
            archive,
            mapOf("logs/recognition_events.jsonl" to "0".repeat(64)),
            manifest,
        )
    }

    @Test fun archiveIndexesResolveToFullResolutionWebpCheckpointsWithinStandardBudget() {
        val fixture = requireNotNull(
            javaClass.getResourceAsStream("/evidence/representative_checkpoint_1080x2400_q92.webp"),
        ).use { it.readBytes() }
        assertTrue(fixture.copyOfRange(0, 4).contentEquals("RIFF".toByteArray()))
        assertTrue(fixture.copyOfRange(8, 12).contentEquals("WEBP".toByteArray()))
        val tempRoot = java.nio.file.Files.createTempDirectory("yujian-26kf-webp-budget-test").toFile()
        val snapshot = File(tempRoot, "snapshot").apply { mkdirs() }
        try {
            val captureIndex = JSONArray()
            val checkpointIndex = JSONArray()
            repeat(26) { index ->
                val checkpointId = "KF${index.toString().padStart(2, '0')}"
                val captureId = "capture-$checkpointId"
                val path = "frames/checkpoints/${checkpointId}_ORB_RETURN.webp"
                File(snapshot, path).apply { parentFile?.mkdirs(); writeBytes(fixture) }
                val hash = sha256(fixture)
                captureIndex.put(
                    JSONObject()
                        .put("captureId", captureId).put("checkpointId", checkpointId)
                        .put("stage", "ORB_RETURN").put("pixelCopyStatus", "SUCCESS")
                        .put("priority", "KEY").put("encoding", "WEBP").put("mimeType", "image/webp")
                        .put("quality", 92)
                        .put("width", 1080).put("height", 2400).put("relativePath", path).put("sha256", hash),
                )
                checkpointIndex.put(
                    JSONObject()
                        .put("checkpointId", checkpointId).put("stage", "ORB_RETURN")
                        .put("status", "CAPTURED").put("captureId", captureId)
                        .put("relativePath", path).put("sha256", hash),
                )
            }
            File(snapshot, "frames/frame_index.json").writeText(captureIndex.toString(), Charsets.UTF_8)
            File(snapshot, "frames/26kf_checkpoint_index.json").writeText(checkpointIndex.toString(), Charsets.UTF_8)
            File(snapshot, "logs/recognition_events.jsonl").apply {
                parentFile?.mkdirs()
                writeText(
                    "{\"schemaVersion\":1,\"sequence\":1,\"eventType\":\"checkpoint-index-retained\"}\n",
                    Charsets.UTF_8,
                )
            }
            val budgetDegradedReasons = mutableListOf<String>()
            val budgetOutcome = RecognitionEvidenceZipExporter.applyStandardFrameBudget(
                snapshot,
                captureIndex,
                budgetDegradedReasons,
                lossless = false,
            )
            assertEquals(0, budgetOutcome.droppedSampleCount)
            assertTrue(budgetDegradedReasons.isEmpty())
            assertTrue(budgetOutcome.retainedFrameBytes <= RecognitionEvidenceZipExporter.STANDARD_FRAME_BUDGET_BYTES)
            val archive = File(tempRoot, "diagnostics/26kf.zip")
            val packaged = RecognitionEvidenceZipExporter.packageSnapshotAndVerify(snapshot, archive) { hashes ->
                JSONObject().put("schemaVersion", 2).put("fileSha256", JSONObject(hashes))
                    .toString().toByteArray(Charsets.UTF_8)
            }
            assertTrue("unexpected ZIP size ${packaged.sizeBytes}", packaged.sizeBytes in (10L * 1024 * 1024)..(20L * 1024 * 1024))
            ZipFile(archive).use { zip ->
                val archivedCheckpoints = JSONArray(
                    zip.getInputStream(zip.getEntry("frames/26kf_checkpoint_index.json"))
                        .use { it.readBytes().toString(Charsets.UTF_8) },
                )
                val archivedFrames = JSONArray(
                    zip.getInputStream(zip.getEntry("frames/frame_index.json"))
                        .use { it.readBytes().toString(Charsets.UTF_8) },
                )
                assertEquals(26, archivedCheckpoints.length())
                assertEquals(26, archivedFrames.length())
                assertEquals(1080, archivedFrames.getJSONObject(0).getInt("width"))
                assertEquals(2400, archivedFrames.getJSONObject(0).getInt("height"))
                assertEquals(26, zip.entries().asSequence().count {
                    it.name.startsWith("frames/checkpoints/") && it.name.endsWith(".webp")
                })
            }
        } finally {
            tempRoot.deleteRecursively()
        }
    }

    @Test fun frameBudgetDropsMotionSamplesBeforeKeyCheckpoints() {
        val root = java.nio.file.Files.createTempDirectory("yujian-frame-budget-test").toFile()
        try {
            val key = File(root, "frames/checkpoints/KF14.webp").apply {
                parentFile?.mkdirs()
                writeBytes(ByteArray(128) { 7 })
            }
            val sample = File(root, "frames/motion_samples/sample.webp").apply {
                parentFile?.mkdirs()
                java.io.RandomAccessFile(this, "rw").use {
                    it.setLength(RecognitionEvidenceZipExporter.STANDARD_FRAME_BUDGET_BYTES + 1L)
                }
            }
            val index = JSONArray()
                .put(JSONObject().put("captureId", "key").put("priority", "KEY")
                    .put("pixelCopyStatus", "SUCCESS").put("relativePath", key.relativeTo(root).invariantSeparatorsPath))
                .put(JSONObject().put("captureId", "sample").put("priority", "SAMPLE")
                    .put("pixelCopyStatus", "SUCCESS").put("relativePath", sample.relativeTo(root).invariantSeparatorsPath))
            val degraded = mutableListOf<String>()
            val outcome = RecognitionEvidenceZipExporter.applyStandardFrameBudget(root, index, degraded, lossless = false)
            assertEquals(1, outcome.droppedSampleCount)
            assertTrue(key.isFile)
            assertTrue(!sample.exists())
            assertEquals("SUCCESS", index.getJSONObject(0).optString("pixelCopyStatus"))
            assertEquals("DROPPED_SAMPLE_BUDGET", index.getJSONObject(1).optString("pixelCopyStatus"))
            assertTrue(degraded.single().startsWith("MOTION_SAMPLES_DROPPED_TO_MEET_FRAME_BUDGET"))
        } finally {
            root.deleteRecursively()
        }
    }

    @Test fun originalMaskPngBytesAndShaSurviveArchivePackagingExactly() {
        val sourceBytes = requireNotNull(javaClass.getResourceAsStream("/evidence/original_mask_fixture.png"))
            .use { it.readBytes() }
        val tempRoot = java.nio.file.Files.createTempDirectory("yujian-mask-archive-test").toFile()
        try {
            val snapshot = File(tempRoot, "snapshot").apply { mkdirs() }
            File(snapshot, "mask/original_mask.png").apply { parentFile?.mkdirs(); writeBytes(sourceBytes) }
            val maskHash = sha256(sourceBytes)
            val archive = File(tempRoot, "mask.zip")
            val packaged = RecognitionEvidenceZipExporter.packageSnapshotAndVerify(snapshot, archive) { hashes ->
                JSONObject().put("originalMaskSha256", maskHash)
                    .put("originalMaskSizeBytes", sourceBytes.size).put("fileSha256", JSONObject(hashes))
                    .toString().toByteArray(Charsets.UTF_8)
            }
            ZipFile(packaged.archive).use { zip ->
                val archived = zip.getInputStream(zip.getEntry("mask/original_mask.png")).use { it.readBytes() }
                assertTrue(sourceBytes.contentEquals(archived))
                assertEquals(maskHash, sha256(archived))
                assertEquals(maskHash, packaged.fileHashes["mask/original_mask.png"])
            }
        } finally {
            tempRoot.deleteRecursively()
        }
    }

    @Test fun blockedProcessingStagesExportVerifiedZipWithoutInventingResultEvidence() {
        val identity = RecognitionEvidenceIdentity("session-1", "attempt-1", "image-1", "photo-sha")
        val attemptBeforeExport = identity.copy()
        val blockedStages = listOf("ORB_RELEASE", "PERIMETER_ARRIVAL", "PATH_TO_FISH")
        val stageCaptures = blockedStages.map { stage ->
            RecognitionEvidenceCaptureSnapshot(stage, "STAGE_ENTRY", "SUCCESS")
        }
        val resultStatus = RecognitionEvidenceResultStatusPolicy.fromCaptureSnapshots(stageCaptures)
        assertEquals("RESULT_EVIDENCE_NOT_AVAILABLE", resultStatus.status)
        assertEquals("RESULT_EVIDENCE_NOT_AVAILABLE", resultStatus.missingReason)
        assertEquals(false, resultStatus.resultStablePixelCopySucceeded)

        val stageTimeline = """{"stages":[{"stage":"ORB_RELEASE","status":"BLOCKED","waitingReason":"WAITING_FOR_RENDERED_RELEASE_EVENT"},{"stage":"PERIMETER_ARRIVAL","status":"BLOCKED","waitingReason":"WAITING_FOR_PERIMETER_ARRIVAL_EVENT"},{"stage":"PATH_TO_FISH","status":"BLOCKED","waitingReason":"WAITING_FOR_PSTAR_PATH"}]}""".toByteArray()
        val pathLog = """{"stage":"PATH_TO_FISH","feedback":"ABSORB","rejectionReason":"EVENT_PATH_PENDING","attemptIdHash":"${sha256(identity.attemptId)}"}
""".toByteArray()
        val report = resultStatus.toJsonString().toByteArray()
        val files = mapOf(
            "session/session_summary.json" to """{"sessionIdHash":"${sha256(identity.sessionId)}","attemptIdHash":"${sha256(identity.attemptId)}"}""".toByteArray(),
            "logs/stage_timeline.json" to stageTimeline,
            "logs/waterlight_paths.jsonl" to pathLog,
            "reports/result_evidence_status.json" to report,
        )
        val manifest = """{"schemaVersion":1,"sessionIdHash":"${sha256(identity.sessionId)}","attemptIdHash":"${sha256(identity.attemptId)}"}""".toByteArray()
        val archive = createArchive(files, manifest)

        RecognitionEvidenceArchiveVerifier.verify(archive, files.mapValues { sha256(it.value) }, manifest)
        assertTrue(archive.isFile)
        assertEquals(attemptBeforeExport, identity)
        assertEquals(
            """{"status":"RESULT_EVIDENCE_NOT_AVAILABLE","missingReason":"RESULT_EVIDENCE_NOT_AVAILABLE","resultStablePixelCopySucceeded":false}""",
            report.decodeToString(),
        )
    }

    @Test fun concurrentWritesDoNotCorruptImmutableSnapshotPackagingOrHashes() {
        val tempRoot = java.nio.file.Files.createTempDirectory("yujian-p0-snapshot-test").toFile()
        val attemptDir = File(tempRoot, "attempt").apply { mkdirs() }
        val stagingDir = File(tempRoot, "staging").apply { mkdirs() }
        val outputDir = File(tempRoot, "diagnostics").apply { mkdirs() }
        var nowMs = 100L
        val sink = RecognitionEvidenceEventSink(attemptDir) { ++nowMs }
        val keepWriting = java.util.concurrent.atomic.AtomicBoolean(true)
        val writerThread = Thread {
            var idx = 0
            while (keepWriting.get()) {
                sink.recordRawLine(
                    "recognition_events.jsonl",
                    """{"schemaVersion":1,"sequence":${++idx},"eventType":"test"}""",
                )
                Thread.sleep(1L)
            }
        }.apply { start() }
        try {
            Thread.sleep(25L)
            val snapshot = sink.snapshotLogsTo(File(stagingDir, "logs"), flushTimeoutMs = 500L)
            assertTrue(snapshot.copiedFiles.contains("recognition_events.jsonl"))
            val frozenLog = File(stagingDir, "logs/recognition_events.jsonl")
            val frozenBytesBeforePack = frozenLog.readBytes()
            Thread.sleep(25L)
            val liveBytesAfter = File(attemptDir, "logs/recognition_events.jsonl").readBytes()
            assertTrue(liveBytesAfter.size >= frozenBytesBeforePack.size)
            assertTrue(frozenLog.readBytes().contentEquals(frozenBytesBeforePack))

            val outputZip = File(outputDir, "YuJian_Recognition_Evidence_test.zip")
            val packaged = RecognitionEvidenceZipExporter.packageSnapshotAndVerify(stagingDir, outputZip) { hashes ->
                """{"schemaVersion":1,"fileCount":${hashes.size}}""".toByteArray(Charsets.UTF_8)
            }
            assertTrue(packaged.archive.isFile)
            assertEquals(packaged.sha256, sha256(packaged.archive.readBytes()))
            val sidecar = File(outputDir, "${outputZip.name}.sha256")
            assertTrue(sidecar.isFile)
            assertTrue(sidecar.readText().startsWith(packaged.sha256))
        } finally {
            keepWriting.set(false)
            writerThread.join(1_000L)
            sink.dispose()
            tempRoot.deleteRecursively()
        }
    }

    @Test fun logSnapshotEnforcesByteCapAndMarksIncompleteReason() {
        val tempRoot = java.nio.file.Files.createTempDirectory("yujian-p0-cap-test").toFile()
        val attemptDir = File(tempRoot, "attempt").apply { mkdirs() }
        val logsDir = File(attemptDir, "logs").apply { mkdirs() }
        val sink = RecognitionEvidenceEventSink(attemptDir) { 1_000L }
        try {
            val payload = (1..200).joinToString("\n") { """{"line":$it,"msg":"abcdefghij"}""" } + "\n"
            File(logsDir, "waterlight_paths.jsonl").writeText(payload, Charsets.UTF_8)
            val stagingLogs = File(tempRoot, "staging_logs")
            val result = sink.snapshotLogsTo(stagingLogs, maxTotalBytes = 512L)
            assertTrue(result.sizeCapReached)
            assertTrue(result.truncatedFiles.contains("waterlight_paths.jsonl"))
            assertTrue(result.diagnostics.incompleteReasons.contains("LOG_SNAPSHOT_SIZE_CAP_REACHED"))
            val copied = File(stagingLogs, "waterlight_paths.jsonl")
            assertTrue(copied.length() <= 512L)
            assertTrue(copied.readText().contains("""{"line":200"""))
        } finally {
            sink.dispose()
            tempRoot.deleteRecursively()
        }
    }

    @Test fun boundedCommandCaptureDegradesGracefullyOnTimeoutTruncationAndMissingBinary() {
        val tempRoot = java.nio.file.Files.createTempDirectory("yujian-p0-logcat-test").toFile()
        try {
            val timeoutFile = File(tempRoot, "timeout.txt")
            val startedNs = System.nanoTime()
            val timeoutResult = RecognitionEvidenceZipExporter.captureBoundedCommandOutput(
                command = listOf("sh", "-c", "echo first_line; sleep 2"),
                target = timeoutFile,
                timeoutMs = 150L,
                maxBytes = 4_096,
            )
            val elapsedMs = (System.nanoTime() - startedNs) / 1_000_000L
            assertEquals("TIMEOUT", timeoutResult.status)
            assertEquals("LOGCAT_TIMEOUT", timeoutResult.degradedReason)
            assertTrue(elapsedMs < 1_500L)
            assertTrue(timeoutFile.readText().contains("LOGCAT_TIMEOUT"))

            val truncatedFile = File(tempRoot, "truncated.txt")
            val truncatedResult = RecognitionEvidenceZipExporter.captureBoundedCommandOutput(
                command = listOf("sh", "-c", "i=0; while [ \$i -lt 400 ]; do echo 'logline1234567890'; i=\$((i+1)); done"),
                target = truncatedFile,
                timeoutMs = 2_000L,
                maxBytes = 1_024,
            )
            assertEquals("TRUNCATED", truncatedResult.status)
            assertTrue(truncatedResult.truncated)
            assertEquals("LOGCAT_SIZE_CAP_REACHED", truncatedResult.degradedReason)
            assertTrue(truncatedFile.length() <= 1_100L)

            val missingFile = File(tempRoot, "missing.txt")
            val missingResult = RecognitionEvidenceZipExporter.captureBoundedCommandOutput(
                command = listOf("/no/such/logcat_binary_for_test"),
                target = missingFile,
                timeoutMs = 500L,
                maxBytes = 1_024,
            )
            assertEquals("FAILED", missingResult.status)
            assertTrue(missingFile.readText().startsWith("LOGCAT_NOT_RECORDED:"))
        } finally {
            tempRoot.deleteRecursively()
        }
    }

    /**
     * Regression for `logs/slimsam_timing.jsonl = NOT_RUN / FILE_NOT_CREATED` in the c644662f field
     * Evidence: the exporter previously wrote the file from the caller argument only, so an empty
     * provider produced an empty body. Resolution must now fall through argument -> recorder
     * mirror -> live provider, and an all-empty outcome must be declared, never silent.
     */
    @Test
    fun slimSamTimingResolutionFallsBackToRecorderMirrorThenProvider() {
        val recorderMirror = listOf(slimSamEvent("RUNTIME_MUTEX_WAIT"), slimSamEvent("VISION_ENCODER"))
        val providerEvents = listOf(slimSamEvent("MASK_DECODER"))

        val fromRecorder = mutableListOf<String>()
        val recorderResolved = RecognitionEvidenceZipExporter.resolveSlimSamTimingEvents(
            argument = emptyList(),
            recorderSnapshot = { recorderMirror },
            provider = { providerEvents },
            degradedReasons = fromRecorder,
        )
        assertEquals(recorderMirror, recorderResolved)
        assertTrue(fromRecorder.contains("SLIMSAM_TIMING_SOURCE:RECORDER_MIRROR"))
        assertTrue(!fromRecorder.contains("SLIMSAM_TIMING_EMPTY"))

        val fromProvider = mutableListOf<String>()
        val providerResolved = RecognitionEvidenceZipExporter.resolveSlimSamTimingEvents(
            argument = emptyList(),
            recorderSnapshot = { emptyList() },
            provider = { providerEvents },
            degradedReasons = fromProvider,
        )
        assertEquals(providerEvents, providerResolved)
        assertTrue(fromProvider.contains("SLIMSAM_TIMING_SOURCE:LIVE_PROVIDER"))

        val argumentWins = mutableListOf<String>()
        val argumentEvents = listOf(slimSamEvent("PREWARM"))
        assertEquals(
            argumentEvents,
            RecognitionEvidenceZipExporter.resolveSlimSamTimingEvents(
                argument = argumentEvents,
                recorderSnapshot = { recorderMirror },
                provider = { providerEvents },
                degradedReasons = argumentWins,
            ),
        )
        assertTrue("no fallback reason when the argument is populated", argumentWins.isEmpty())

        val allEmpty = mutableListOf<String>()
        assertTrue(
            RecognitionEvidenceZipExporter.resolveSlimSamTimingEvents(
                argument = emptyList(),
                recorderSnapshot = { throw IllegalStateException("recorder unavailable") },
                provider = null,
                degradedReasons = allEmpty,
            ).isEmpty(),
        )
        assertTrue(allEmpty.contains("SLIMSAM_TIMING_EMPTY"))
    }

    /**
     * Logcat must be anchored to the attempt start. The c644662f bundle shipped a 30KB logcat with
     * zero SlimSamTiming rows because a plain `-t N` tail landed entirely before the scene.
     */
    @Test
    fun logcatWindowIsAnchoredToAttemptStartWhenSummaryCarriesAnUptimeAnchor() {
        val spec = RecognitionEvidenceZipExporter.logcatTimeSpec(1_700_000_000_000L)
        assertTrue("unexpected -T spec: $spec", Regex("""\d{2}-\d{2} \d{2}:\d{2}:\d{2}\.\d{3}""").matches(spec))

        val nowEpoch = 1_700_000_000_000L
        val nowUptime = 900_000L
        val anchor = nowUptime - 5_000L
        val withAnchor = RecognitionEvidenceZipExporter.attemptStartEpochMs(
            summary = JSONObject().put("attemptStartedAtUptimeMs", anchor),
            nowEpochMs = nowEpoch,
            nowUptimeMs = nowUptime,
        )
        assertEquals(nowEpoch - 5_000L, withAnchor)

        // No usable anchor -> null, so captureLogcat degrades to a plain tail rather than lying.
        assertTrue(RecognitionEvidenceZipExporter.attemptStartEpochMs(JSONObject(), nowEpoch, nowUptime) == null)
        // Future anchor (clock wrap or bogus summary) must be rejected, not silently trusted.
        assertTrue(
            RecognitionEvidenceZipExporter.attemptStartEpochMs(
                JSONObject().put("attemptStartedAtUptimeMs", nowUptime + 60_000L),
                nowEpoch,
                nowUptime,
            ) == null,
        )
        // Anchor beyond the lookback cap is also rejected so logcat never scans hours of buffer.
        assertTrue(
            RecognitionEvidenceZipExporter.attemptStartEpochMs(
                JSONObject().put(
                    "attemptStartedAtUptimeMs",
                    nowUptime - RecognitionEvidenceZipExporter.MAX_LOGCAT_LOOKBACK_MS - 1L,
                ),
                nowEpoch,
                nowUptime,
            ) == null,
        )
    }

    private fun slimSamEvent(
        stage: String,
        name: String = stage,
        identity: RecognitionEvidenceIdentity = RecognitionEvidenceIdentity("session", "attempt", "image", "photo"),
    ) = com.yujian.ai.ai.subject.SlimSamRuntimeEvent(
        recognitionSessionId = identity.sessionId,
        recognitionAttemptId = identity.attemptId,
        imageId = identity.imageId,
        photoSha256 = identity.photoSha256,
        modelSha256 = "model",
        stageName = stage,
        eventName = name,
        startUptimeNs = 1_000_000L,
        endUptimeNs = 2_000_000L,
        durationMs = 1.0,
        threadName = "test",
        result = "OK",
    )

    private fun createArchive(content: ByteArray, manifest: ByteArray): File {        return createArchive(mapOf("logs/recognition_events.jsonl" to content), manifest)
    }

    private fun createArchive(files: Map<String, ByteArray>, manifest: ByteArray): File {
        val archive = File.createTempFile("recognition-evidence-test-", ".zip")
        archive.deleteOnExit()
        ZipOutputStream(FileOutputStream(archive)).use { zip ->
            files.forEach { (path, bytes) ->
                zip.putNextEntry(ZipEntry(path))
                zip.write(bytes)
                zip.closeEntry()
            }
            zip.putNextEntry(ZipEntry("manifest.json"))
            zip.write(manifest)
            zip.closeEntry()
        }
        return archive
    }

    private fun sha256(bytes: ByteArray): String = MessageDigest.getInstance("SHA-256")
        .digest(bytes)
        .joinToString("") { "%02x".format(it) }
}
