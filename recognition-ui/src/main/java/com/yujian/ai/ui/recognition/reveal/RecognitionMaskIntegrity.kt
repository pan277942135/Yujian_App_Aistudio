package com.yujian.ai.ui.recognition.reveal

import java.io.File
import java.security.MessageDigest

/** Verifies that the decoded Mask bytes, model result and Mask geometry share one SHA identity. */
object RecognitionMaskIntegrity {
    /** Stable version across independent BitmapFactory decodes of the same verified PNG. */
    fun versionFromSha256(sha256: String): Long =
        if (sha256.matches(Regex("(?i)^[a-f0-9]{64}$"))) sha256.take(15).toLong(16) else -1L

    fun sha256File(file: File): String? = runCatching {
        val digest = MessageDigest.getInstance("SHA-256")
        file.inputStream().buffered().use { input ->
            val buffer = ByteArray(16 * 1024)
            while (true) {
                val count = input.read(buffer)
                if (count < 0) break
                digest.update(buffer, 0, count)
            }
        }
        digest.digest().joinToString("") { "%02x".format(it) }
    }.getOrNull()

    /**
     * Hashes bytes the caller already holds for the same file.
     *
     * Produces the identical digest as [sha256File] because the digest is computed over the file
     * contents, not over a decode of them; callers use it to hash the PNG they are about to decode
     * without reading the file a second time.
     */
    fun sha256Bytes(bytes: ByteArray): String? = runCatching {
        MessageDigest.getInstance("SHA-256").digest(bytes).joinToString("") { "%02x".format(it) }
    }.getOrNull()

    fun matches(declaredSha256: String, geometrySha256: String?, fileSha256: String?): Boolean =
        declaredSha256.matches(Regex("(?i)^[a-f0-9]{64}$")) &&
            geometrySha256 == declaredSha256 && fileSha256 == declaredSha256
}
