package com.yujian.ai.media

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Canvas
import android.graphics.ColorSpace
import android.graphics.Paint
import android.os.Build
import android.net.Uri
import androidx.core.content.FileProvider
import androidx.exifinterface.media.ExifInterface
import com.yujian.ai.recognition.domain.CanonicalPhotoPixelsV1
import com.yujian.ai.recognition.domain.PhotoIdentity
import com.yujian.ai.model.SelectedImage
import com.yujian.ai.ui.components.applyExifOrientation
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File
import java.text.SimpleDateFormat
import java.security.DigestInputStream
import java.security.MessageDigest
import java.util.Locale
import java.util.TimeZone
import java.util.UUID

object RecognitionImageStore {
    // One pair of clocks per import step. Exclude URIs, hashes, EXIF contents and file names.
    private inline fun <T> measureImport(step: String, block: () -> T): T {
        if (!com.yujian.ai.BuildConfig.DEBUG) return block()
        val elapsed = android.os.SystemClock.uptimeMillis()
        val cpu = android.os.SystemClock.currentThreadTimeMillis()
        android.os.Trace.beginSection("YJ.$step")
        return try {
            block()
        } finally {
            android.os.Trace.endSection()
            val end = android.os.SystemClock.uptimeMillis()
            android.util.Log.d("YJImport", "stage=$step start=$elapsed end=$end " +
                "duration=${end - elapsed} cpu=${android.os.SystemClock.currentThreadTimeMillis() - cpu}")
        }
    }

    data class CameraTarget(val file: File, val uri: Uri)

    data class CameraNormalizationResult(
        val selectedImage: SelectedImage,
        val rotationDegrees: Int,
        val decodedWidth: Int,
        val decodedHeight: Int,
        val uprightFileWidth: Int,
        val uprightFileHeight: Int,
    )

    fun createCameraTarget(context: Context): CameraTarget {
        val dir = File(context.cacheDir, "camera").apply { mkdirs() }
        require(dir.isDirectory && dir.canWrite()) { "相机临时目录不可写" }
        val file = File(dir, "capture_${UUID.randomUUID()}.jpg")
        val uri = FileProvider.getUriForFile(context, "${context.packageName}.fileprovider", file)
        return CameraTarget(file, uri)
    }

    suspend fun normalize(
        context: Context, uri: Uri, source: String,
        onUpright: ((Bitmap) -> Unit)? = null,
    ): SelectedImage = withContext(Dispatchers.IO) {
        // Copy the provider URI into app-private cache once. This avoids relying on
        // the photo provider granting multiple readable streams and also makes
        // Google Photos / cloud-backed content URIs behave like local files.
        val tempDir = File(context.cacheDir, "gallery_imports").apply { mkdirs() }
        val tempFile = File(tempDir, "import_${UUID.randomUUID()}.img")
        try {
            val digest = MessageDigest.getInstance("SHA-256")
            val count = measureImport("gallery.copyAndHash") {
                val stream = context.contentResolver.openInputStream(uri) ?: error("无法读取照片")
                DigestInputStream(stream, digest).use { input ->
                    tempFile.outputStream().use { output -> input.copyTo(output, 64 * 1024) }
                }
            }
            require(count > 0L && tempFile.length() == count) { "照片内容为空，请重新选择" }
            val sha = digest.digest().joinToString("") { "%02x".format(it) }
            normalizeLocalFile(context, tempFile, source, "照片格式不受支持", sha, onUpright)
        } finally {
            tempFile.delete()
        }
    }

    suspend fun normalizeAsset(context: Context, assetPath: String, source: String = "test_sample"): SelectedImage =
        normalizeAsset(context, context, assetPath, source)

    suspend fun normalizeAsset(
        assetContext: Context,
        storageContext: Context,
        assetPath: String,
        source: String = "test_sample",
    ): SelectedImage = withContext(Dispatchers.IO) {
        val tempDir = File(storageContext.cacheDir, "asset_imports")
        require(tempDir.isDirectory || tempDir.mkdirs()) { "无法创建测试照片临时目录" }
        require(tempDir.isDirectory && tempDir.canWrite()) { "测试照片临时目录不可写" }
        val tempFile = File(tempDir, "asset_${UUID.randomUUID()}.jpg")
        try {
            val sourceDigest = MessageDigest.getInstance("SHA-256")
            assetContext.assets.open(assetPath).use { input ->
                tempFile.outputStream().use { output -> input.copyTo(output) }
            }
            require(tempFile.isFile && tempFile.length() > 0L) { "测试照片内容为空" }
            assetContext.assets.open(assetPath).use { input ->
                val bytes = ByteArray(64 * 1024)
                while (true) {
                    val count = input.read(bytes)
                    if (count < 0) break
                    sourceDigest.update(bytes, 0, count)
                }
            }
            val expectedSha256 = sourceDigest.digest().joinToString("") { "%02x".format(it) }
            require(sha256(tempFile) == expectedSha256) { "测试照片源文件校验失败" }
            normalizeLocalFile(storageContext, tempFile, source, "测试照片格式不受支持", expectedSha256).also { selected ->
                require(selected.photoIdentity?.sourceBytesSha256 == expectedSha256) { "测试照片身份校验失败" }
            }
        } finally {
            tempFile.delete()
        }
    }

    suspend fun normalizeCameraFile(context: Context, file: File): SelectedImage = withContext(Dispatchers.IO) {
        normalizeCameraFileWithDetails(context, file).selectedImage
    }

    suspend fun normalizeCameraFileWithDetails(
        context: Context,
        file: File,
        captureTimestampEpochMs: Long? = null,
        onUpright: ((Bitmap) -> Unit)? = null,
    ): CameraNormalizationResult = withContext(Dispatchers.IO) {
        require(file.exists() && file.length() > 0L) { "没有读取到拍照内容，请重新拍摄" }
        val sourceBytesSha256 = measureImport("source.hash") { sha256(file) }

        val exif = measureImport("source.exif") { runCatching { ExifInterface(file) }.getOrNull() }
        val rawOrientation = exif?.getAttribute(ExifInterface.TAG_ORIENTATION)
        val rotation = exif?.rotationDegrees ?: 0
        val orientation = exif?.getAttributeInt(ExifInterface.TAG_ORIENTATION, ExifInterface.ORIENTATION_NORMAL)
            ?.takeIf { it in ExifInterface.ORIENTATION_NORMAL..ExifInterface.ORIENTATION_ROTATE_270 }
            ?: ExifInterface.ORIENTATION_NORMAL
        val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        measureImport("source.bounds") { BitmapFactory.decodeFile(file.absolutePath, bounds) }
        require(bounds.outWidth > 0 && bounds.outHeight > 0) { "拍照文件无法解析，请重新拍摄" }

        var sample = 1
        val maxDimension = maxOf(bounds.outWidth, bounds.outHeight)
        while (maxDimension / sample > 2048) sample *= 2
        val options = BitmapFactory.Options().apply { inSampleSize = sample }
        val decoded = measureImport("source.decode") { BitmapFactory.decodeFile(file.absolutePath, options) }
            ?: error("拍照文件无法解析，请重新拍摄")
        val importedAt = System.currentTimeMillis()
        val exifCaptureTime = captureTimeFromExif(exif, importedAt)
        val selected = persistNormalized(
            context, decoded, orientation, rotation, "camera",
            sourceBytesSha256 = sourceBytesSha256,
            captureTimestampEpochMs = captureTimestampEpochMs ?: exifCaptureTime.first,
            captureTimestampSource = if (captureTimestampEpochMs != null) "CAMERA_CAPTURE_CALLBACK" else exifCaptureTime.second,
            rawExifOrientation = rawOrientation,
            onUpright = onUpright,
        )
        CameraNormalizationResult(
            selectedImage = selected,
            rotationDegrees = rotation,
            decodedWidth = selected.bitmap.width,
            decodedHeight = selected.bitmap.height,
            uprightFileWidth = if (orientation in 5..8) bounds.outHeight else bounds.outWidth,
            uprightFileHeight = if (orientation in 5..8) bounds.outWidth else bounds.outHeight,
        )
    }

    private fun normalizeLocalFile(
        context: Context,
        file: File,
        source: String,
        invalidMessage: String,
        sourceBytesSha256: String,
        onUpright: ((Bitmap) -> Unit)? = null,
    ): SelectedImage {
        val exif = measureImport("source.exif") { runCatching { ExifInterface(file) }.getOrNull() }
        val rawOrientation = exif?.getAttribute(ExifInterface.TAG_ORIENTATION)
        val rotation = exif?.rotationDegrees ?: 0
        val orientation = exif?.getAttributeInt(ExifInterface.TAG_ORIENTATION, ExifInterface.ORIENTATION_NORMAL)
            ?.takeIf { it in ExifInterface.ORIENTATION_NORMAL..ExifInterface.ORIENTATION_ROTATE_270 }
            ?: ExifInterface.ORIENTATION_NORMAL

        // BitmapFactory intentionally returns null when inJustDecodeBounds=true;
        // valid decoding is determined from outWidth/outHeight instead.
        val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        measureImport("source.bounds") { BitmapFactory.decodeFile(file.absolutePath, bounds) }
        require(bounds.outWidth > 0 && bounds.outHeight > 0) { invalidMessage }

        var sample = 1
        val maxDimension = maxOf(bounds.outWidth, bounds.outHeight)
        while (maxDimension / sample > 2048) sample *= 2
        val options = BitmapFactory.Options().apply { inSampleSize = sample }
        val decoded = measureImport("source.decode") { BitmapFactory.decodeFile(file.absolutePath, options) }
            ?: error(invalidMessage)
        val captureTime = captureTimeFromExif(exif, System.currentTimeMillis())
        return persistNormalized(
            context, decoded, orientation, rotation, source,
            sourceBytesSha256 = sourceBytesSha256,
            captureTimestampEpochMs = captureTime.first,
            captureTimestampSource = captureTime.second,
            rawExifOrientation = rawOrientation,
            onUpright = onUpright,
        )
    }

    private fun persistNormalized(
        context: Context,
        decoded: Bitmap,
        orientation: Int,
        rotation: Int,
        source: String,
        sourceBytesSha256: String,
        captureTimestampEpochMs: Long,
        captureTimestampSource: String,
        rawExifOrientation: String? = null,
        onUpright: ((Bitmap) -> Unit)? = null,
    ): SelectedImage {
        // Normalize all eight EXIF orientations, including mirrors, before any
        // detector, segmenter, crop or UI consumes this canonical bitmap.
        val oriented = measureImport("image.orientation") { applyExifOrientation(decoded, orientation) }

        // CameraX already encodes its ViewPort crop in the saved JPEG. Preserve all
        // upright pixels for inference and the archive. Preview alignment is display-only.
        var visible = oriented
        val canonicalBitmap = measureImport("image.srgb") { toCanonicalSrgbArgb8888(visible) }
        if (canonicalBitmap !== visible && !visible.isRecycled) visible.recycle()
        visible = canonicalBitmap
        // Read-only from here. The observer may prepare display pixels, but the
        // SelectedImage is not available until the digest and write succeed.
        onUpright?.invoke(visible)
        val canonicalPixelSha256 = measureImport("image.pixels") {
            CanonicalPhotoPixelsV1.sha256(visible.width, visible.height) { rowIndex, row ->
                visible.getPixels(row, 0, visible.width, 0, rowIndex, visible.width, 1)
            }
        }

        val dir = File(context.filesDir, "recognition_inputs").apply { mkdirs() }
        val normalized = File(dir, "input_${UUID.randomUUID()}.jpg")
        measureImport("image.encode") {
            normalized.outputStream().use { output ->
                check(visible.compress(Bitmap.CompressFormat.JPEG, 92, output)) { "无法保存识别照片" }
            }
        }
        check(normalized.exists() && normalized.length() > 0L) { "无法保存识别照片" }
        val imageId = "yj_img_${UUID.randomUUID()}"
        val photoIdentity = PhotoIdentity(
            photoId = imageId,
            sourceBytesSha256 = sourceBytesSha256,
            canonicalPixelSha256 = canonicalPixelSha256,
            width = visible.width,
            height = visible.height,
            sourceOrientation = orientation,
            normalizationVersion = PhotoIdentity.NORMALIZATION_VERSION_V1,
            photoContentVersion = 1L,
        )
        return SelectedImage(
            filePath = normalized.absolutePath,
            bitmap = visible,
            source = source,
            imageId = imageId,
            sourceOrientationDegrees = rotation,
            sourceExifOrientation = orientation,
            photoSha256 = canonicalPixelSha256,
            captureTimestampEpochMs = captureTimestampEpochMs,
            captureTimestampSource = captureTimestampSource,
            photoIdentity = photoIdentity,
            sourceExifOrientationRaw = rawExifOrientation,
        )
    }

    private fun toCanonicalSrgbArgb8888(source: Bitmap): Bitmap {
        val target = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            Bitmap.createBitmap(
                source.width,
                source.height,
                Bitmap.Config.ARGB_8888,
                true,
                ColorSpace.get(ColorSpace.Named.SRGB),
            )
        } else {
            Bitmap.createBitmap(source.width, source.height, Bitmap.Config.ARGB_8888)
        }
        Canvas(target).drawBitmap(source, 0f, 0f, Paint())
        return target
    }

    private fun sha256(file: File): String {
        val digest = MessageDigest.getInstance("SHA-256")
        file.inputStream().buffered().use { input ->
            val buffer = ByteArray(DEFAULT_BUFFER_SIZE)
            while (true) {
                val count = input.read(buffer)
                if (count < 0) break
                digest.update(buffer, 0, count)
            }
        }
        return digest.digest().joinToString("") { "%02x".format(it) }
    }

    private fun captureTimeFromExif(exif: ExifInterface?, fallbackEpochMs: Long): Pair<Long, String> {
        val raw = exif?.getAttribute(ExifInterface.TAG_DATETIME_ORIGINAL)
            ?.takeIf(String::isNotBlank) ?: return fallbackEpochMs to "SYSTEM_INGESTION"
        val parser = SimpleDateFormat("yyyy:MM:dd HH:mm:ss", Locale.US).apply { isLenient = false }
        val offset = exif?.getAttribute("OffsetTimeOriginal")
            ?.takeIf { it.matches(Regex("^[+-]\\d{2}:\\d{2}$")) }
        if (offset != null) {
            val sign = if (offset[0] == '-') -1 else 1
            val hours = offset.substring(1, 3).toIntOrNull() ?: return fallbackEpochMs to "SYSTEM_INGESTION"
            val minutes = offset.substring(4, 6).toIntOrNull() ?: return fallbackEpochMs to "SYSTEM_INGESTION"
            if (hours > 23 || minutes > 59) return fallbackEpochMs to "SYSTEM_INGESTION"
            val offsetMinutes = sign * (hours * 60 + minutes)
            val zoneId = "GMT${if (offsetMinutes >= 0) "+" else "-"}${String.format(Locale.US, "%02d:%02d", kotlin.math.abs(offsetMinutes) / 60, kotlin.math.abs(offsetMinutes) % 60)}"
            parser.timeZone = TimeZone.getTimeZone(zoneId)
        } else {
            // EXIF stores local wall time when OffsetTimeOriginal is absent. Bind it to
            // the device's configured zone at import and retain its source explicitly.
            parser.timeZone = TimeZone.getDefault()
        }
        val epochMs = runCatching { parser.parse(raw)?.time }.getOrNull()
            ?.takeIf { it > 0L } ?: return fallbackEpochMs to "SYSTEM_INGESTION"
        return epochMs to if (offset == null) "EXIF_DATETIME_ORIGINAL_DEVICE_ZONE" else "EXIF_DATETIME_ORIGINAL_OFFSET"
    }

    fun pruneStaleInputs(
        context: Context,
        keepFilePath: String? = null,
        maxRetainedFiles: Int = 2,
    ): Int {
        val dir = File(context.filesDir, "recognition_inputs")
        if (!dir.isDirectory) return 0
        val keepCanonical = keepFilePath?.let { runCatching { File(it).canonicalPath }.getOrNull() }
        val candidates = dir.listFiles { file ->
            file.isFile && file.name.startsWith("input_") && file.name.endsWith(".jpg")
        }?.sortedByDescending { it.lastModified() }.orEmpty()
        var retained = 0
        var deleted = 0
        for (file in candidates) {
            val canonical = runCatching { file.canonicalPath }.getOrNull()
            if (keepCanonical != null && canonical == keepCanonical) {
                continue
            }
            if (retained < maxRetainedFiles.coerceAtLeast(0)) {
                retained++
                continue
            }
            if (file.delete()) deleted++
        }
        return deleted
    }
}
