package com.yujian.ai.recognition.domain

import java.nio.ByteBuffer
import java.nio.ByteOrder
import java.security.MessageDigest

data class PhotoIdentity(
    val photoId: String,
    val sourceBytesSha256: String,
    val canonicalPixelSha256: String,
    val width: Int,
    val height: Int,
    val sourceOrientation: Int = 1,
    val normalizationVersion: String = NORMALIZATION_VERSION_V1,
    val photoContentVersion: Long = 1L,
) {
    fun isValid(): Boolean =
        photoId.isNotBlank() &&
            sourceBytesSha256.matches(SHA256_REGEX) &&
            canonicalPixelSha256.matches(SHA256_REGEX) &&
            width > 0 && height > 0 &&
            normalizationVersion.isNotBlank() &&
            photoContentVersion > 0L

    companion object {
        const val NORMALIZATION_VERSION_V1 = "CANONICAL_EXIF_SRGB_ARGB8888_V1"
        private val SHA256_REGEX = Regex("(?i)^[a-f0-9]{64}$")
    }
}

object CanonicalPhotoPixelsV1 {
    fun sha256(
        width: Int,
        height: Int,
        readRowArgb: (rowIndex: Int, outRow: IntArray) -> Unit,
    ): String {
        val digest = MessageDigest.getInstance("SHA-256")
        val header = ByteBuffer.allocate(8).order(ByteOrder.BIG_ENDIAN).putInt(width).putInt(height).array()
        digest.update(header)
        val row = IntArray(width)
        val rowBytes = ByteBuffer.allocate(width * 4).order(ByteOrder.BIG_ENDIAN)
        for (y in 0 until height) {
            readRowArgb(y, row)
            rowBytes.clear()
            for (x in 0 until width) {
                rowBytes.putInt(row[x])
            }
            digest.update(rowBytes.array())
        }
        return digest.digest().joinToString("") { "%02x".format(it) }
    }
}
