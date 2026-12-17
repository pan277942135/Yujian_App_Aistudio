package com.yujian.ai.visualdiagnostics

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.io.File
import java.util.zip.ZipFile

class EvidenceZipperTest {

    @get:Rule
    val tmp = TemporaryFolder()

    @Test
    fun `sha sums cover every file except the sums file and zip verifies`() {
        val root = tmp.newFolder("YUJIAN_AGSL_EVIDENCE")
        File(root, "00_MANIFEST").mkdirs()
        File(root, "04_RENDER_LAYERS").mkdirs()
        File(root, "00_MANIFEST/manifest.json").writeText("{}")
        File(root, "04_RENDER_LAYERS/L0_FIELD.png").writeBytes(ByteArray(128) { 7 })

        val entries = EvidenceZipper.writeShaSums(root)
        val sums = File(root, "00_MANIFEST/SHA256SUMS.txt")
        assertTrue(sums.exists())
        val text = sums.readText()
        assertTrue(text.contains("manifest.json"))
        assertTrue(text.contains("L0_FIELD.png"))
        assertFalse(text.contains("SHA256SUMS.txt"))
        // Every listed hash is 64 hex chars.
        text.lineSequence().filter { it.isNotBlank() }.forEach { line ->
            assertEquals(64, line.substringBefore(" ").length)
        }
        // Returned index includes SHA256SUMS itself.
        assertTrue(entries.any { it.path.endsWith("SHA256SUMS.txt") })

        val zip = File(tmp.root, "evidence.zip")
        val count = EvidenceZipper.zip(root, zip)
        assertTrue(zip.length() > 0)
        val verification = EvidenceZipper.verify(zip, count)
        assertTrue(verification.errors.joinToString(), verification.valid)
        assertEquals(3, verification.entryCount)

        ZipFile(zip).use { zf ->
            val names = zf.entries().toList().map { it.name }
            assertTrue(names.any { it.endsWith("manifest.json") })
            assertTrue(names.any { it.endsWith("L0_FIELD.png") })
            assertTrue(names.any { it.endsWith("SHA256SUMS.txt") })
        }
    }

    @Test
    fun `sha256 is stable`() {
        val f = tmp.newFile("a.txt").apply { writeText("yujian") }
        assertEquals(HashUtils.sha256(f), HashUtils.sha256(f))
        assertEquals(64, HashUtils.sha256Text("yujian").length)
    }
}
