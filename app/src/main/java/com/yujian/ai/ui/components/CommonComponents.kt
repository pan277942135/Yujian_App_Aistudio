package com.yujian.ai.ui.components

import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Matrix
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ColorFilter
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.exifinterface.media.ExifInterface
import com.yujian.ai.ui.designsystem.color.YuJianColors
import com.yujian.ai.ui.designsystem.typography.YuJianTypography
import com.yujian.ai.ui.imagery.FishPhotoBoundingBox
import java.io.File
import java.io.InputStream
import java.net.HttpURLConnection
import java.net.URL
import java.util.concurrent.ConcurrentHashMap
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

@Composable
fun YujianTopBar(
    title: String,
    subtitle: String? = null,
    onBack: () -> Unit,
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .statusBarsPadding()
            .defaultMinSize(minHeight = 56.dp)
            .padding(horizontal = 8.dp, vertical = 6.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        IconButton(onClick = onBack, modifier = Modifier.size(48.dp)) {
            Icon(
                imageVector = Icons.AutoMirrored.Filled.ArrowBack,
                contentDescription = "返回",
                tint = YuJianColors.DeepInk,
            )
        }
        Spacer(Modifier.width(4.dp))
        Column(modifier = Modifier.weight(1f)) {
            Text(
                text = title,
                style = YuJianTypography.pageTitle,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            if (!subtitle.isNullOrBlank()) {
                Text(
                    text = subtitle,
                    style = YuJianTypography.caption,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
        }
    }
}

@Composable
fun AssetImage(
    assetPath: String,
    modifier: Modifier = Modifier,
    contentDescription: String? = null,
    contentScale: ContentScale = ContentScale.Fit,
) {
    val context = LocalContext.current
    var bitmap by remember(assetPath) { mutableStateOf<Bitmap?>(null) }
    LaunchedEffect(assetPath) {
        bitmap = withContext(Dispatchers.IO) {
            runCatching {
                context.assets.open(assetPath).use { stream ->
                    BitmapFactory.decodeStream(stream)
                }
            }.getOrNull()
        }
    }
    val decoded = bitmap
    if (decoded != null) {
        Image(
            bitmap = decoded.asImageBitmap(),
            contentDescription = contentDescription,
            contentScale = contentScale,
            modifier = modifier,
        )
    } else {
        Box(modifier = modifier)
    }
}

object RemoteImageRuntimeProbe {
    private val statuses = ConcurrentHashMap<String, String>()

    fun recordLoadStatus(id: String, status: String) {
        statuses[id] = status
    }

    fun getLoadStatus(id: String): String? = statuses[id]
}

@Composable
fun RemoteImage(
    url: String?,
    modifier: Modifier = Modifier,
    contentDescription: String? = null,
    contentScale: ContentScale = ContentScale.Crop,
    authToken: String = "",
    cacheIdentity: Any? = null,
    reloadToken: Int = 0,
    colorFilter: ColorFilter? = null,
    preserveEvidenceWithFitBackdrop: Boolean = false,
    preservePortraitWithFitBackdrop: Boolean = false,
    trimVerifiedLetterbox: Boolean = false,
    smartFishPhoto: Boolean = false,
    fishBoundingBox: FishPhotoBoundingBox? = null,
    fishSubjectAmbiguous: Boolean = false,
    fishPhotoSourceVersion: String? = null,
    onLoadResult: ((Boolean) -> Unit)? = null,
    onIntrinsicSize: ((Int, Int) -> Unit)? = null,
    placeholder: (@Composable () -> Unit)? = null,
) {
    var loadedBitmap by remember(url, cacheIdentity, reloadToken) { mutableStateOf<Bitmap?>(null) }
    var attempted by remember(url, cacheIdentity, reloadToken) { mutableStateOf(false) }

    LaunchedEffect(url, authToken, cacheIdentity, reloadToken) {
        if (url.isNullOrBlank()) {
            loadedBitmap = null
            attempted = true
            onLoadResult?.invoke(false)
            return@LaunchedEffect
        }
        val decoded = withContext(Dispatchers.IO) {
            loadAquaGlassPlanSourceBitmap(
                url = url,
                accessToken = authToken,
                targetWidthPx = 1080,
                targetHeightPx = 1440,
            )
        }
        loadedBitmap = decoded
        attempted = true
        if (decoded != null) {
            onIntrinsicSize?.invoke(decoded.width, decoded.height)
            onLoadResult?.invoke(true)
        } else {
            onLoadResult?.invoke(false)
        }
    }

    val bmp = loadedBitmap
    if (bmp != null) {
        Image(
            bitmap = bmp.asImageBitmap(),
            contentDescription = contentDescription,
            contentScale = contentScale,
            colorFilter = colorFilter,
            modifier = modifier,
        )
    } else if (placeholder != null) {
        Box(modifier = modifier) {
            placeholder()
        }
    } else {
        Box(
            modifier = modifier.background(YuJianColors.MistBlueGray.copy(alpha = 0.22f)),
            contentAlignment = Alignment.Center,
        ) {
            if (attempted && url != null) {
                FishIllustration(size = 36.dp)
            }
        }
    }
}

fun loadAquaGlassPlanSourceBitmap(
    url: String?,
    accessToken: String,
    targetWidthPx: Int,
    targetHeightPx: Int,
): Bitmap? {
    if (url.isNullOrBlank()) return null
    return runCatching {
        val bytes = when {
            url.startsWith("file://") -> File(url.removePrefix("file://")).takeIf { it.isFile }?.readBytes()
            File(url).isFile -> File(url).readBytes()
            url.startsWith("http://") || url.startsWith("https://") -> {
                val conn = (URL(url).openConnection() as HttpURLConnection).apply {
                    connectTimeout = 8_000
                    readTimeout = 10_000
                    if (accessToken.isNotBlank()) {
                        setRequestProperty("Authorization", "Bearer $accessToken")
                    }
                }
                try {
                    if (conn.responseCode in 200..299) {
                        conn.inputStream.use(InputStream::readBytes)
                    } else null
                } finally {
                    conn.disconnect()
                }
            }
            else -> null
        } ?: return null

        val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        BitmapFactory.decodeByteArray(bytes, 0, bytes.size, bounds)
        val reqW = targetWidthPx.coerceAtLeast(128)
        val reqH = targetHeightPx.coerceAtLeast(128)
        var inSample = 1
        while (bounds.outWidth / inSample > reqW * 2 && bounds.outHeight / inSample > reqH * 2) {
            inSample *= 2
        }
        val decodeOpts = BitmapFactory.Options().apply { inSampleSize = inSample }
        val decoded = BitmapFactory.decodeByteArray(bytes, 0, bytes.size, decodeOpts) ?: return null
        val exifOrientation = runCatching {
            ExifInterface(bytes.inputStream()).getAttributeInt(
                ExifInterface.TAG_ORIENTATION,
                ExifInterface.ORIENTATION_NORMAL,
            )
        }.getOrDefault(ExifInterface.ORIENTATION_NORMAL)
        applyExifOrientation(decoded, exifOrientation)
    }.getOrNull()
}

fun applyExifOrientation(bitmap: Bitmap, orientation: Int): Bitmap {
    val matrix = Matrix()
    when (orientation) {
        ExifInterface.ORIENTATION_FLIP_HORIZONTAL -> matrix.setScale(-1f, 1f)
        ExifInterface.ORIENTATION_ROTATE_180 -> matrix.setRotate(180f)
        ExifInterface.ORIENTATION_FLIP_VERTICAL -> {
            matrix.setRotate(180f)
            matrix.postScale(-1f, 1f)
        }
        ExifInterface.ORIENTATION_TRANSPOSE -> {
            matrix.setRotate(90f)
            matrix.postScale(-1f, 1f)
        }
        ExifInterface.ORIENTATION_ROTATE_90 -> matrix.setRotate(90f)
        ExifInterface.ORIENTATION_TRANSVERSE -> {
            matrix.setRotate(-90f)
            matrix.postScale(-1f, 1f)
        }
        ExifInterface.ORIENTATION_ROTATE_270 -> matrix.setRotate(-90f)
        else -> return bitmap
    }
    return runCatching {
        val transformed = Bitmap.createBitmap(bitmap, 0, 0, bitmap.width, bitmap.height, matrix, true)
        if (transformed !== bitmap) bitmap.recycle()
        transformed
    }.getOrDefault(bitmap)
}

@Composable
fun FishIllustration(
    modifier: Modifier = Modifier,
    size: Dp = 64.dp,
    bodyColor: Color = YuJianColors.WaterTeal,
) {
    Canvas(modifier = modifier.size(size)) {
        val w = this.size.width
        val h = this.size.height
        val body = Path().apply {
            moveTo(w * 0.18f, h * 0.50f)
            cubicTo(w * 0.34f, h * 0.20f, w * 0.72f, h * 0.26f, w * 0.88f, h * 0.50f)
            cubicTo(w * 0.72f, h * 0.74f, w * 0.34f, h * 0.80f, w * 0.18f, h * 0.50f)
            close()
        }
        val tail = Path().apply {
            moveTo(w * 0.20f, h * 0.50f)
            lineTo(w * 0.06f, h * 0.32f)
            lineTo(w * 0.06f, h * 0.68f)
            close()
        }
        drawPath(body, color = bodyColor.copy(alpha = 0.82f))
        drawPath(tail, color = bodyColor.copy(alpha = 0.64f))
    }
}

@Composable
fun FishPhotoErrorPlaceholder(modifier: Modifier = Modifier) {
    Box(
        modifier = modifier
            .fillMaxSize()
            .background(YuJianColors.MistBlueGray.copy(alpha = 0.24f)),
        contentAlignment = Alignment.Center,
    ) {
        FishIllustration(size = 44.dp, bodyColor = YuJianColors.LakeBlue)
    }
}
