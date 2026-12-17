package com.yujian.ai.visualdiagnostics

import java.io.File
import java.io.InputStream
import java.security.MessageDigest
import java.util.zip.ZipEntry
import java.util.zip.ZipFile
import java.util.zip.ZipOutputStream

object HashUtils {
    fun sha256(bytes: ByteArray): String = digest(MessageDigest.getInstance("SHA-256").digest(bytes))

    fun sha256(file: File): String {
        val md = MessageDigest.getInstance("SHA-256")
        file.inputStream().use { input ->
            val buffer = ByteArray(64 * 1024)
            while (true) {
                val read = input.read(buffer)
                if (read <= 0) break
                md.update(buffer, 0, read)
            }
        }
        return digest(md.digest())
    }

    fun sha256Text(text: String): String = sha256(text.toByteArray(Charsets.UTF_8))

    private fun digest(bytes: ByteArray): String =
        bytes.joinToString("") { "%02x".format(it) }
}

data class ZippedEntry(
    val path: String,
    val size: Long,
    val sha256: String,
)

data class ZipVerification(
    val valid: Boolean,
    val entryCount: Int,
    val errors: List<String>,
)

/**
 * Deterministic-ish ZIP writer. Entry paths use `/` and are relative to [root].
 * SHA256SUMS.txt is generated for every other file and is itself excluded from its own listing.
 */
object EvidenceZipper {
    fun writeShaSums(root: File, extraExcludes: Set<String> = emptySet()): List<ZippedEntry> {
        val files = root.walkTopDown().filter { it.isFile }.toList()
        val entries = ArrayList<ZippedEntry>(files.size)
        val lines = ArrayList<String>(files.size)
        for (file in files) {
            val rel = root.toURI().relativize(file.toURI()).path
            if (rel == "00_MANIFEST/SHA256SUMS.txt" || rel in extraExcludes) continue
            val hash = HashUtils.sha256(file)
            entries += ZippedEntry(rel, file.length(), hash)
            lines += "$hash  $rel"
        }
        File(root, "00_MANIFEST/SHA256SUMS.txt").apply {
            parentFile?.mkdirs()
            writeText(lines.sorted().joinToString("\n") + "\n", Charsets.UTF_8)
        }
        // Re-hash so the returned index includes SHA256SUMS itself.
        return entries + ZippedEntry(
            path = "00_MANIFEST/SHA256SUMS.txt",
            size = File(root, "00_MANIFEST/SHA256SUMS.txt").length(),
            sha256 = HashUtils.sha256(File(root, "00_MANIFEST/SHA256SUMS.txt")),
        )
    }

    fun zip(root: File, zipFile: File): Int {
        zipFile.parentFile?.mkdirs()
        var count = 0
        ZipOutputStream(zipFile.outputStream().buffered()).use { zos ->
            root.walkTopDown().filter { it.isFile }.sortedBy { it.absolutePath }.forEach { file ->
                val rel = root.toURI().relativize(file.toURI()).path
                zos.putNextEntry(ZipEntry(rel).apply {
                    time = file.lastModified()
                    size = file.length()
                })
                file.inputStream().use { it.copyTo(zos) }
                zos.closeEntry()
                count++
            }
        }
        return count
    }

    fun verify(zipFile: File, expectedEntries: Int): ZipVerification {
        val errors = ArrayList<String>()
        var count = 0
        runCatching {
            ZipFile(zipFile).use { zf ->
                val entries = zf.entries()
                while (entries.hasMoreElements()) {
                    val entry = entries.nextElement()
                    count++
                    if (entry.isDirectory) continue
                    zf.getInputStream(entry).use { input: InputStream ->
                        val buffer = ByteArray(64 * 1024)
                        while (input.read(buffer) > 0) Unit
                    }
                }
            }
        }.onFailure { errors += "zip_read_failed: ${it.message}" }
        if (count != expectedEntries) {
            errors += "entry_count_mismatch expected=$expectedEntries actual=$count"
        }
        if (zipFile.length() <= 0) errors += "empty_zip"
        return ZipVerification(errors.isEmpty(), count, errors)
    }
}
