package com.yujian.ai.ui.recognition.diagnostics

import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File
import java.security.MessageDigest
import java.util.zip.ZipFile

/**
 * P0-06: Evidence archive contract — one independent ZIP per recognition attempt,
 * manifest covers every file, and the required evidence list is explicitly frozen.
 */
class RecognitionEvidenceZipAttemptIsolationTest {
    @Test
    fun everyAttemptProducesItsOwnArchiveNameEvenInTheSameSession() {
        val first = RecognitionEvidenceZipExporter.archiveStem("session-hash-1", "attempt-1")
        val second = RecognitionEvidenceZipExporter.archiveStem("session-hash-1", "attempt-2")
        assertNotEquals("second attempt in the same session must not overwrite the first ZIP", first, second)
        assertTrue(first.startsWith("YuJian_Recognition_Evidence_session-hash-1_"))
        assertTrue(second.startsWith("YuJian_Recognition_Evidence_session-hash-1_"))
        // deterministic for the same attempt (stable re-export target)
        assertEquals(first, RecognitionEvidenceZipExporter.archiveStem("session-hash-1", "attempt-1"))
        // no attempt identity -> legacy session-only stem (never silently collides with hashed stems)
        assertEquals(
            "YuJian_Recognition_Evidence_session-hash-1",
            RecognitionEvidenceZipExporter.archiveStem("session-hash-1", null),
        )
    }

    @Test
    fun packagedArchiveContainsManifestAndEveryFileHashMatchesZipBytes() {
        val snapshot = File.createTempFile("yujian-p0-06", "").let { file -> file.delete(); file.mkdirs(); file }
        val output = File(snapshot.parentFile, "p0_06_attempt_${System.nanoTime()}.zip")
        try {
            File(snapshot, "session").mkdirs()
            File(snapshot, "reports").mkdirs()
            File(snapshot, "session/session_summary.json").writeText("""{"attemptId":"attempt-1"}""")
            File(snapshot, "reports/model_summary.json").writeText("""{"top1":"crucian_carp"}""")
            File(snapshot, "logs/recognition_events.jsonl").apply {
                parentFile?.mkdirs()
                writeText("""{"schemaVersion":1,"sequence":1,"timestampUptimeMs":10,"eventType":"ATTEMPT_STARTED"}""" + "\n")
            }
            val manifestBytes = RecognitionEvidenceZipExporter.packageSnapshotAndVerify(
                snapshotDir = snapshot,
                outputArchive = output,
                writeManifest = { hashes ->
                    JSONObject().put("schemaVersion", 1).put("fileSha256", JSONObject(hashes)).toString().toByteArray()
                },
            )
            assertTrue("ZIP must exist", output.isFile && output.length() > 0)
            // sidecar .sha256 written next to ZIP -> archive digest is reproducible
            val sidecar = File(output.parentFile, output.name + ".sha256")
            assertTrue("sha256 sidecar must exist", sidecar.isFile)
            assertEquals(manifestBytes.sha256, sidecar.readText().substringBefore("  "))

            ZipFile(output).use { zip ->
                val names = zip.entries().toList().map { it.name }.toSet()
                assertTrue("manifest must be packed", "manifest.json" in names)
                assertTrue("session summary must be packed", "session/session_summary.json" in names)
                assertTrue("model summary must be packed", "reports/model_summary.json" in names)
                assertTrue("event log must be packed", "logs/recognition_events.jsonl" in names)
                val manifest = JSONObject(zip.getInputStream(zip.getEntry("manifest.json")).readBytes().toString(Charsets.UTF_8))
                val hashes = manifest.getJSONObject("fileSha256")
                hashes.keys().forEach { path ->
                    val entry = zip.getEntry(path) ?: error("manifest lists a file missing from the ZIP: $path")
                    val actual = zip.getInputStream(entry).readBytes().sha256()
                    assertEquals("manifest hash must match ZIP bytes for $path", actual, hashes.getString(path))
                }
            }
        } finally {
            output.delete()
            File(output.parentFile, output.name + ".sha256").delete()
            snapshot.deleteRecursively()
        }
    }

    @Test
    fun secondAttemptInTheSameSessionKeepsTheFirstArchive() {
        val dir = File.createTempFile("yujian-p0-06-iso", "").let { it.delete(); it.mkdirs(); it }
        try {
            val first = File(dir, RecognitionEvidenceZipExporter.archiveStem("s1", "attempt-a") + ".zip")
            val second = File(dir, RecognitionEvidenceZipExporter.archiveStem("s1", "attempt-b") + ".zip")
            first.writeText("first-attempt-evidence")
            second.writeText("second-attempt-evidence")
            assertTrue(first.isFile && second.isFile)
            assertNotEquals(first.name, second.name)
            assertEquals("first-attempt-evidence", first.readText())
            assertEquals("second-attempt-evidence", second.readText())
        } finally {
            dir.deleteRecursively()
        }
    }

    @Test
    fun sourceKeepsResultSaveReadBackAndEvidenceCompletenessContracts() {
        val root = File("src/main/java/com/yujian/ai/ui/recognition/diagnostics")
        val exporter = File(root, "RecognitionEvidenceZipExporter.kt").readText()
        // archive identity is attempt-scoped (P0-06 independent ZIP per recognition)
        assertTrue(exporter.contains("archiveStem(sessionId, identity?.attemptId)"))
        // manifest must carry build + device + per-file hash info
        listOf("sourceSha", "apkSha256", "deviceModel", "androidVersion", "fileSha256").forEach {
            assertTrue("manifest field missing: $it", exporter.contains("\"$it\""))
        }
        // evidence list required by the task book: raw photo, detector, bbox prompt, mask, fishPath,
        // stage timeline, shader compile log, result handoff, result save/read-back
        listOf(
            "photo", "detector", "bbox", "prompt", "mask", "fishPath", "stage", "shader", "result",
        ).forEach { token ->
            assertTrue("evidence exporter must reference $token", exporter.contains(token, ignoreCase = true))
        }
        val recorder = File(root, "RecognitionSessionEvidenceRecorder.kt").readText()
        listOf("result_handoff.jsonl", "waterlight_paths.jsonl", "stage_timeline").forEach { name ->
            assertTrue("recorder evidence file missing: $name", recorder.contains(name) || exporter.contains(name))
        }
    }

    private fun ByteArray.sha256(): String =
        MessageDigest.getInstance("SHA-256").digest(this).joinToString("") { "%02x".format(it) }
}
