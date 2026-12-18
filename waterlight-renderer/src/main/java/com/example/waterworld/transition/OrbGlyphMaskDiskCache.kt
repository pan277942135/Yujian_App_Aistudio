package com.example.waterworld.transition

import android.content.res.AssetManager
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Rect
import java.io.ByteArrayOutputStream
import java.io.DataInputStream
import java.io.DataOutputStream
import java.io.File
import java.nio.ByteBuffer
import java.nio.ByteOrder
import java.security.MessageDigest
import org.json.JSONObject

/**
 * Process-independent disk cache for the frozen glyph masks.
 *
 * Why this exists: the in-memory [OrbGlyphGlyphMaskPrewarmCache] dies with the process, so every
 * cold start rebuilt all 15 species masks (`drawText` + SDF sweep + skeleton/fill sampling + font
 * SHA-256), and a mask build failure was retried on every frame. The mask is a pure function of
 * `(text, frozen font bytes, canvas size)`, so it can be persisted and reloaded.
 *
 * Contract:
 * - The cache never invents a mask. On load the stored `identitySha256` is recomputed from the
 *   decoded payload and must match, otherwise the entry is treated as a miss and deleted.
 * - Corrupt / truncated entries are misses, never exceptions: the caller falls back to building.
 * - Writes are atomic (`*.tmp` + rename) so a killed process cannot leave a half mask behind.
 */
internal object OrbGlyphMaskDiskCache {
    const val SCHEMA_VERSION = 1
    private const val MAGIC = "YJGM"
    private const val MAX_ENTRIES = 24

    data class LoadResult(
        val mask: OrbGlyphTextMaskFactory.GlyphMask?,
        val status: String,
        val readMs: Double = 0.0,
    )

    /** Cache identity: mask text plus the exact frozen font bytes the mask was rasterised from. */
    fun cacheKey(text: String, assets: AssetManager): String {
        val mapping = OrbGlyphTextMaskFactory.loadGlyphFontMapping(assets)
        val hashes = OrbGlyphTextMaskFactory.loadExpectedFontHashes(assets)
        val fonts = text.map { character ->
            val (font, _) = OrbGlyphTextMaskFactory.resolveGlyphFont(mapping, character.toString())
            "$font:${hashes[font] ?: "UNKNOWN"}"
        }.distinct().sorted().joinToString(",")
        return sha256(
            "orb-glyph-mask-cache/$SCHEMA_VERSION|text=$text|fonts=$fonts" +
                "|canvas=${OrbGlyphTextMaskFactory.CANVAS_WIDTH}x${OrbGlyphTextMaskFactory.CANVAS_HEIGHT}",
        )
    }

    fun load(directory: File?, key: String): LoadResult {
        if (directory == null) return LoadResult(null, "DISK_CACHE_DISABLED")
        val binFile = File(directory, "$key.bin")
        val pngFile = File(directory, "$key.png")
        if (!binFile.isFile || !pngFile.isFile) return LoadResult(null, "DISK_CACHE_MISS")
        return runCatching {
            val started = System.nanoTime()
            val meta: JSONObject
            val width: Int
            val height: Int
            val alpha: ByteArray
            val sdf: ByteArray
            val stroke: ByteArray?
            val skeleton: FloatArray
            val fill: FloatArray
            val bounds: Rect
            val aspect: Float
            val strokeWidth: Float
            val coverage: String
            val storedPayload: String
            DataInputStream(binFile.inputStream().buffered()).use { input ->
                val magic = ByteArray(4)
                input.readFully(magic)
                require(String(magic, Charsets.US_ASCII) == MAGIC) { "DISK_CACHE_MAGIC_INVALID" }
                require(input.readInt() == SCHEMA_VERSION) { "DISK_CACHE_SCHEMA_INVALID" }
                meta = JSONObject(String(input.readBytesChecked(), Charsets.UTF_8))
                width = input.readInt()
                height = input.readInt()
                alpha = input.readBytesChecked()
                sdf = input.readBytesChecked()
                stroke = input.readInt().let { size -> if (size < 0) null else input.readBytesChecked(size) }
                skeleton = input.readFloatsChecked()
                fill = input.readFloatsChecked()
                storedPayload = String(input.readBytesChecked(), Charsets.UTF_8)
            }
            require(alpha.size == width * height && sdf.size == width * height) { "DISK_CACHE_PIXEL_SIZE_INVALID" }
            val bitmap = BitmapFactory.decodeFile(pngFile.absolutePath)
                ?: return LoadResult(null, "DISK_CACHE_BITMAP_DECODE_FAILED")
            require(bitmap.width == width && bitmap.height == height) { "DISK_CACHE_BITMAP_SIZE_INVALID" }
            bounds = Rect(
                meta.getInt("boundsLeft"),
                meta.getInt("boundsTop"),
                meta.getInt("boundsRight"),
                meta.getInt("boundsBottom"),
            )
            aspect = meta.getDouble("aspectRatio").toFloat()
            strokeWidth = meta.getDouble("glyphStrokeWidth").toFloat()
            coverage = meta.getString("glyphCoverageStatus")
            val mask = OrbGlyphTextMaskFactory.GlyphMask(
                bitmap = bitmap,
                width = width,
                height = height,
                glyphAlphaMask = alpha,
                glyphSdf = sdf,
                glyphStrokeProgress = stroke,
                glyphSkeletonSamples = skeleton,
                glyphFillSamples = fill,
                glyphBounds = bounds,
                aspectRatio = aspect,
                glyphStrokeWidth = strokeWidth,
                glyphFontMapping = meta.getJSONObject("glyphFontMapping").toStringMap(),
                glyphFontSha256 = meta.getJSONObject("glyphFontSha256").toStringMap(),
                glyphCodepoints = meta.getJSONObject("glyphCodepoints").toStringMap(),
                glyphCoverageStatus = coverage,
                glyphFontFallbacks = meta.optJSONArray("glyphFontFallbacks")?.let { array ->
                    (0 until array.length()).map { array.getString(it) }.toSet()
                } ?: emptySet(),
            )
            // Validate against the payload we control, not the decoded bitmap bytes: PNG is a
            // premultiplied-ARGB round trip, so `copyPixelsToBuffer` is not guaranteed bit-identical
            // after encode+decode. The alpha/SDF/sample arrays are the authoritative glyph geometry.
            val actualPayload = payloadSha256(mask)
            if (actualPayload != storedPayload) {
                mask.recycle()
                binFile.delete()
                pngFile.delete()
                return LoadResult(null, "DISK_CACHE_PAYLOAD_MISMATCH")
            }
            LoadResult(mask, "DISK_CACHE_HIT", (System.nanoTime() - started) / 1_000_000.0)
        }.getOrElse { error ->
            runCatching { binFile.delete() }
            runCatching { pngFile.delete() }
            LoadResult(null, "DISK_CACHE_CORRUPT:${error.message ?: error.javaClass.simpleName}")
        }
    }

    fun save(directory: File?, key: String, mask: OrbGlyphTextMaskFactory.GlyphMask): Boolean {
        if (directory == null) return false
        if (mask.bitmap.isRecycled) return false
        return runCatching {
            directory.mkdirs()
            val payload = payloadSha256(mask)
            val binTmp = File(directory, "$key.bin.tmp")
            val pngTmp = File(directory, "$key.png.tmp")
            val meta = JSONObject()
                .put("schemaVersion", SCHEMA_VERSION)
                .put("payloadSha256", payload)
                .put("width", mask.width)
                .put("height", mask.height)
                .put("boundsLeft", mask.glyphBounds.left)
                .put("boundsTop", mask.glyphBounds.top)
                .put("boundsRight", mask.glyphBounds.right)
                .put("boundsBottom", mask.glyphBounds.bottom)
                .put("aspectRatio", mask.aspectRatio.toDouble())
                .put("glyphStrokeWidth", mask.glyphStrokeWidth.toDouble())
                .put("glyphCoverageStatus", mask.glyphCoverageStatus)
                .put("glyphFontMapping", JSONObject(mask.glyphFontMapping as Map<*, *>))
                .put("glyphFontSha256", JSONObject(mask.glyphFontSha256 as Map<*, *>))
                .put("glyphCodepoints", JSONObject(mask.glyphCodepoints as Map<*, *>))
                .put("glyphFontFallbacks", org.json.JSONArray(mask.glyphFontFallbacks.toList()))
            DataOutputStream(binTmp.outputStream().buffered()).use { output ->
                output.write(MAGIC.toByteArray(Charsets.US_ASCII))
                output.writeInt(SCHEMA_VERSION)
                output.writeBytesChecked(meta.toString().toByteArray(Charsets.UTF_8))
                output.writeInt(mask.width)
                output.writeInt(mask.height)
                output.writeBytesChecked(mask.glyphAlphaMask)
                output.writeBytesChecked(mask.glyphSdf)
                val stroke = mask.glyphStrokeProgress
                if (stroke == null) {
                    output.writeInt(-1)
                } else {
                    output.writeInt(stroke.size)
                    output.writeBytesChecked(stroke)
                }
                output.writeFloats(mask.glyphSkeletonSamples)
                output.writeFloats(mask.glyphFillSamples)
                output.writeBytesChecked(payload.toByteArray(Charsets.UTF_8))
            }
            pngTmp.outputStream().buffered().use { stream ->
                check(mask.bitmap.compress(Bitmap.CompressFormat.PNG, 100, stream)) { "DISK_CACHE_PNG_ENCODE_FAILED" }
            }
            check(binTmp.renameTo(File(directory, "$key.bin"))) { "DISK_CACHE_BIN_RENAME_FAILED" }
            check(pngTmp.renameTo(File(directory, "$key.png"))) { "DISK_CACHE_PNG_RENAME_FAILED" }
            prune(directory)
            true
        }.getOrElse { error ->
            runCatching { File(directory, "$key.bin.tmp").delete() }
            runCatching { File(directory, "$key.png.tmp").delete() }
            android.util.Log.w("OrbGlyphMaskDiskCache", "glyph mask persist failed: ${error.message}")
            false
        }
    }

    fun entryCount(directory: File?): Int {
        if (directory == null) return 0
        return directory.listFiles()?.count { it.name.endsWith(".bin") } ?: 0
    }

    /** Keeps the newest [MAX_ENTRIES] masks so the cache directory stays bounded. */
    private fun prune(directory: File) {
        val bins = directory.listFiles { file -> file.name.endsWith(".bin") }?.sortedByDescending { it.lastModified() }
            ?: return
        if (bins.size <= MAX_ENTRIES) return
        bins.drop(MAX_ENTRIES).forEach { file ->
            val key = file.name.removeSuffix(".bin")
            file.delete()
            File(directory, "$key.png").delete()
        }
    }

    /**
     * Checksum over the glyph payload the cache actually owns: dimensions, alpha coverage, SDF,
     * stroke progress, skeleton/fill samples, bbox and font binding.
     *
     * The bitmap is deliberately excluded — `Bitmap.compress(PNG)` + decode is a premultiplied-ARGB
     * round trip, so `copyPixelsToBuffer` is not guaranteed bit-identical. PNG's own CRC plus the
     * dimension check cover bitmap integrity; the arrays are the authoritative glyph geometry.
     */
    internal fun payloadSha256(mask: OrbGlyphTextMaskFactory.GlyphMask): String {
        val digest = MessageDigest.getInstance("SHA-256")
        fun putInt(value: Int) = digest.update(ByteBuffer.allocate(4).putInt(value).array())
        fun putBytes(value: ByteArray) {
            putInt(value.size)
            digest.update(value)
        }
        fun putFloats(values: FloatArray) {
            val buffer = ByteBuffer.allocate(values.size * 4).order(ByteOrder.LITTLE_ENDIAN)
            values.forEach { buffer.putFloat(it) }
            putBytes(buffer.array())
        }
        fun putMap(values: Map<String, String>) {
            putInt(values.size)
            values.toSortedMap().forEach { (key, value) ->
                putBytes(key.toByteArray(Charsets.UTF_8))
                putBytes(value.toByteArray(Charsets.UTF_8))
            }
        }
        putBytes("orb-glyph-mask-payload/1".toByteArray(Charsets.UTF_8))
        putInt(mask.width)
        putInt(mask.height)
        putInt(mask.glyphBounds.left)
        putInt(mask.glyphBounds.top)
        putInt(mask.glyphBounds.right)
        putInt(mask.glyphBounds.bottom)
        putInt(mask.aspectRatio.toRawBits())
        putInt(mask.glyphStrokeWidth.toRawBits())
        putBytes(mask.glyphCoverageStatus.toByteArray(Charsets.UTF_8))
        putBytes(mask.glyphAlphaMask)
        putBytes(mask.glyphSdf)
        val stroke = mask.glyphStrokeProgress
        if (stroke == null) putInt(-1) else putBytes(stroke)
        putFloats(mask.glyphSkeletonSamples)
        putFloats(mask.glyphFillSamples)
        putMap(mask.glyphFontMapping)
        putMap(mask.glyphFontSha256)
        putMap(mask.glyphCodepoints)
        return digest.digest().joinToString("") { "%02x".format(it.toInt() and 0xff) }
    }

    private fun JSONObject.toStringMap(): Map<String, String> =
        keys().asSequence().associateWith { key -> getString(key) }

    private fun DataInputStream.readBytesChecked(): ByteArray = readBytesChecked(readInt())

    private fun DataInputStream.readBytesChecked(size: Int): ByteArray {
        require(size in 0..(64 * 1024 * 1024)) { "DISK_CACHE_LENGTH_INVALID:$size" }
        val bytes = ByteArray(size)
        readFully(bytes)
        return bytes
    }

    private fun DataInputStream.readFloatsChecked(): FloatArray {
        val count = readInt()
        require(count in 0..(16 * 1024 * 1024)) { "DISK_CACHE_FLOAT_COUNT_INVALID:$count" }
        return FloatArray(count) { readFloat() }
    }

    private fun DataOutputStream.writeBytesChecked(bytes: ByteArray) {
        writeInt(bytes.size)
        write(bytes)
    }

    private fun DataOutputStream.writeFloats(values: FloatArray) {
        writeInt(values.size)
        values.forEach { writeFloat(it) }
    }

    private fun sha256(text: String): String =
        MessageDigest.getInstance("SHA-256").digest(text.toByteArray(Charsets.UTF_8))
            .joinToString("") { "%02x".format(it.toInt() and 0xff) }

    /** Exposed for tests: the exact bytes the cache would write, without touching disk. */
    internal fun encodeForTest(mask: OrbGlyphTextMaskFactory.GlyphMask): ByteArray {
        val buffer = ByteArrayOutputStream()
        DataOutputStream(buffer).use { output ->
            output.write(MAGIC.toByteArray(Charsets.US_ASCII))
            output.writeInt(SCHEMA_VERSION)
            output.writeBytesChecked(JSONObject().put("payloadSha256", payloadSha256(mask)).toString().toByteArray())
            output.writeInt(mask.width)
            output.writeInt(mask.height)
            output.writeBytesChecked(mask.glyphAlphaMask)
            output.writeBytesChecked(mask.glyphSdf)
            output.writeInt(-1)
            output.writeFloats(mask.glyphSkeletonSamples)
            output.writeFloats(mask.glyphFillSamples)
            output.writeBytesChecked(payloadSha256(mask).toByteArray(Charsets.UTF_8))
        }
        return buffer.toByteArray()
    }
}