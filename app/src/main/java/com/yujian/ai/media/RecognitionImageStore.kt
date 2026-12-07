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
import java.security.MessageDigest
import java.util.Locale
import java.util.TimeZone
import java.util.UUID

object RecognitionImageStore {
    data class CameraTarget(val file: File, val uri: Uri)

    data class CameraNormalizationResult(
        val selectedImage: SelectedImage,
        val rotationDegrees: Int,
        val decodedWidth: Int,
        val decodedHeight: Int,
    )

    fun createCameraTarget(context: Context): CameraTarget {
        val dir = File(context.cacheDir, "camera").apply { mkdirs() }
        require(dir.isDirectory && dir.canWrite()) { "相机临时目录不可写" }
        val file = File(dir, "capture_${UUID.randomUUID()}.jpg")
        val uri = FileProvider.getUriForFile(context, "${context.packageName}.fileprovider", file)
        return CameraTarget(file, uri)
    }

    suspend fun normalize(context: Context, uri: Uri, source: String): SelectedImage = withContext(Dispatchers.IO) {
        // Copy the provider URI into app-private cache once. This avoids relying on
        // the photo provider granting multiple readable streams and also makes
        // Google Photos / cloud-backed content URIs behave like local files.
        val tempDir = File(context.cacheDir, "gallery_imports").apply { mkdirs() }
        val tempFile = File(tempDir, "import_${UUID.randomUUID()}.img")
        try {
            context.contentResolver.openInputStream(uri)?.use { input ->
                tempFile.outputStream().use { output -> input.copyTo(output) }
            } ?: error("无法读取照片")
            require(tempFile.length() > 0L) { "照片内容为空，请重新选择" }
            normalizeLocalFile(context, tempFile, source, "照片格式不受支持")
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
            normalizeLocalFile(storageContext, tempFile, source, "测试照片格式不受支持").also { selected ->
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
        previewAspectRatio: Float? = null,
        captureTimestampEpochMs: Long? = null,
    ): CameraNormalizationResult = withContext(Dispatchers.IO) {
        require(file.exists() && file.length() > 0L) { "没有读取到拍照内容，请重新拍摄" }
        val sourceBytesSha256 = sha256(file)

        val exif = runCatching { ExifInterface(file) }.getOrNull()
        val rawOrientation = exif?.getAttribute(ExifInterface.TAG_ORIENTATION)
        val rotation = exif?.rotationDegrees ?: 0
        val orientation = exif?.getAttributeInt(ExifInterface.TAG_ORIENTATION, ExifInterface.ORIENTATION_NORMAL)
            ?.takeIf { it in ExifInterface.ORIENTATION_NORMAL..ExifInterface.ORIENTATION_ROTATE_270 }
            ?: ExifInterface.ORIENTATION_NORMAL
        val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        BitmapFactory.decodeFile(file.absolutePath, bounds)
        require(bounds.outWidth > 0 && bounds.outHeight > 0) { "拍照文件无法解析，请重新拍摄" }

        var sample = 1
        val maxDimension = maxOf(bounds.outWidth, bounds.outHeight)
        while (maxDimension / sample > 2048) sample *= 2
        val options = BitmapFactory.Options().apply { inSampleSize = sample }
        val decoded = BitmapFactory.decodeFile(file.absolutePath, options)
            ?: error("拍照文件无法解析，请重新拍摄")
        val importedAt = System.currentTimeMillis()
        val exifCaptureTime = captureTimeFromExif(exif, importedAt)
        val selected = persistNormalized(
            context, decoded, orientation, rotation, "camera", previewAspectRatio,
            sourceBytesSha256 = sourceBytesSha256,
            captureTimestampEpochMs = captureTimestampEpochMs ?: exifCaptureTime.first,
            captureTimestampSource = if (captureTimestampEpochMs != null) "CAMERA_CAPTURE_CALLBACK" else exifCaptureTime.second,
            rawExifOrientation = rawOrientation,
        )
        CameraNormalizationResult(
            selectedImage = selected,
            rotationDegrees = rotation,
            decodedWidth = selected.bitmap.width,
            decodedHeight = selected.bitmap.height,
        )
    }

    private fun normalizeLocalFile(
        context: Context,
        file: File,
        source: String,
        invalidMessage: String,
    ): SelectedImage {
        val sourceBytesSha256 = sha256(file)
        val exif = runCatching { ExifInterface(file) }.getOrNull()
        val rawOrientation = exif?.getAttribute(ExifInterface.TAG_ORIENTATION)
        val rotation = exif?.rotationDegrees ?: 0
        val orientation = exif?.getAttributeInt(ExifInterface.TAG_ORIENTATION, ExifInterface.ORIENTATION_NORMAL)
            ?.takeIf { it in ExifInterface.ORIENTATION_NORMAL..ExifInterface.ORIENTATION_ROTATE_270 }
            ?: ExifInterface.ORIENTATION_NORMAL

        // BitmapFactory intentionally returns null when inJustDecodeBounds=true;
        // valid decoding is determined from outWidth/outHeight instead.
        val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        BitmapFactory.decodeFile(file.absolutePath, bounds)
        require(bounds.outWidth > 0 && bounds.outHeight > 0) { invalidMessage }

        var sample = 1
        val maxDimension = maxOf(bounds.outWidth, bounds.outHeight)
        while (maxDimension / sample > 2048) sample *= 2
        val options = BitmapFactory.Options().apply { inSampleSize = sample }
        val decoded = BitmapFactory.decodeFile(file.absolutePath, options)
            ?: error(invalidMessage)
        val captureTime = captureTimeFromExif(exif, System.currentTimeMillis())
        return persistNormalized(
            context, decoded, orientation, rotation, source,
            sourceBytesSha256 = sourceBytesSha256,
            captureTimestampEpochMs = captureTime.first,
            captureTimestampSource = captureTime.second,
            rawExifOrientation = rawOrientation,
        )
    }

    private fun persistNormalized(
        context: Context,
        decoded: Bitmap,
        orientation: Int,
        rotation: Int,
        source: String,
        previewAspectRatio: Float? = null,
        sourceBytesSha256: String,
        captureTimestampEpochMs: Long,
        captureTimestampSource: String,
        rawExifOrientation: String? = null,
    ): SelectedImage {
        // Normalize all eight EXIF orientations, including mirrors, before any
        // detector, segmenter, crop or UI consumes this canonical bitmap.
        val oriented = applyExifOrientation(decoded, orientation)

        // CameraX's controller aligns Preview and ImageCapture using the attached
        // PreviewView ViewPort. The file output may still contain the full sensor
        // buffer: apply the visible FILL_CENTER rectangle after EXIF orientation.
        // Gallery input deliberately never receives this camera-only crop.
        var visible = if (previewAspectRatio != null && previewAspectRatio.isFinite() && previewAspectRatio > 0f) {
            val sourceRatio = oriented.width.toFloat() / oriented.height
            if (sourceRatio > previewAspectRatio) {
                val cropWidth = (oriented.height * previewAspectRatio).toInt().coerceIn(1, oriented.width)
                Bitmap.createBitmap(oriented, (oriented.width - cropWidth) / 2, 0, cropWidth, oriented.height)
            } else {
                val cropHeight = (oriented.width / previewAspectRatio).toInt().coerceIn(1, oriented.height)
                Bitmap.createBitmap(oriented, 0, (oriented.height - cropHeight) / 2, oriented.width, cropHeight)
            }
        } else oriented
        if (visible !== oriented) oriented.recycle()

        // Freeze model-input pixels as ARGB_8888 in sRGB before hashing or JPEG persistence.
        // The digest below is over these in-memory pixels, never the JPEG encoding.
        val canonicalBitmap = toCanonicalSrgbArgb8888(visible)
        if (canonicalBitmap !== visible && !visible.isRecycled) visible.recycle()
        visible = canonicalBitmap
        val canonicalPixelSha256 = CanonicalPhotoPixelsV1.sha256(visible.width, visible.height) { rowIndex, row ->
            visible.getPixels(row, 0, visible.width, 0, rowIndex, visible.width, 1)
        }

        val dir = File(context.filesDir, "recognition_inputs").apply { mkdirs() }
        val normalized = File(dir, "input_${UUID.randomUUID()}.jpg")
        normalized.outputStream().use { output ->
            check(visible.compress(Bitmap.CompressFormat.JPEG, 92, output)) { "无法保存识别照片" }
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
