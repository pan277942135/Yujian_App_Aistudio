package com.yujian.ai.ui.recognition.result

import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.net.Uri
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.Deferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.withContext
import java.io.File
import java.net.HttpURLConnection
import java.net.URL
import java.util.LinkedHashMap

enum class SpeciesThumbnailStatus {
    LOADING,
    READY,
    MISSING,
    FAILED,
}

data class SpeciesThumbnailRequest(
    val speciesId: String,
    val imageUrl: String?,
    val mediaVersionKey: String?,
    val targetWidthPx: Int = 168,
    val targetHeightPx: Int = 120,
) {
    val cacheKey: String?
        get() {
            val url = imageUrl?.trim()?.takeIf(String::isNotEmpty) ?: return null
            val version = mediaVersionKey?.trim().orEmpty()
            return "$speciesId|$version|$url|${targetWidthPx}x${targetHeightPx}"
        }
}

/**
 * Pure singleflight + LRU coordinator for species selector thumbnails so unit tests can
 * verify deduplication, cache hits, missing/failed states, and non-blocking cancellation
 * without Android Bitmap allocation.
 */
internal class SingleflightThumbnailCoordinator<V : Any>(
    private val maxEntries: Int = 128,
) {
    private val cache = object : LinkedHashMap<String, V>(16, 0.75f, true) {
        override fun removeEldestEntry(eldest: MutableMap.MutableEntry<String, V>?): Boolean =
            size > maxEntries
    }
    private val inFlight = HashMap<String, CompletableDeferred<V?>>()
    private val lock = Any()

    fun peek(key: String): V? = synchronized(lock) { cache[key] }

    suspend fun load(key: String, fetcher: suspend () -> V?): V? {
        val existingValue = synchronized(lock) { cache[key] }
        if (existingValue != null) return existingValue

        var owner = false
        val deferred: CompletableDeferred<V?> = synchronized(lock) {
            inFlight[key] ?: CompletableDeferred<V?>().also {
                inFlight[key] = it
                owner = true
            }
        }

        if (!owner) {
            return deferred.await()
        }

        return try {
            val loaded = fetcher()
            synchronized(lock) {
                if (loaded != null) {
                    cache[key] = loaded
                }
                inFlight.remove(key)
            }
            deferred.complete(loaded)
            loaded
        } catch (cancelled: CancellationException) {
            synchronized(lock) { inFlight.remove(key) }
            deferred.cancel(cancelled)
            throw cancelled
        } catch (error: Throwable) {
            synchronized(lock) { inFlight.remove(key) }
            deferred.complete(null)
            null
        }
    }

    fun clear() = synchronized(lock) {
        cache.clear()
        inFlight.clear()
    }
}

data class SpeciesThumbnailLoadResult(
    val status: SpeciesThumbnailStatus,
    val bitmap: Bitmap? = null,
)

/**
 * Dedicated local-first, downsampled, singleflight thumbnail cache for the species selector.
 * Never alters or refactors `RemoteImage` and never blocks user species selection.
 */
object SpeciesThumbnailLoader {
    private const val MAX_MEMORY_BYTES = 12 * 1024 * 1024
    private val bytesCache = object : LinkedHashMap<String, Bitmap>(16, 0.75f, true) {}
    private var totalBytes = 0
    private val inFlight = HashMap<String, Deferred<Bitmap?>>()
    private val lock = Any()

    fun peek(request: SpeciesThumbnailRequest): Bitmap? {
        val key = request.cacheKey ?: return null
        return synchronized(lock) { bytesCache[key]?.takeUnless(Bitmap::isRecycled) }
    }

    suspend fun load(request: SpeciesThumbnailRequest): SpeciesThumbnailLoadResult {
        val url = request.imageUrl?.trim()?.takeIf(String::isNotEmpty)
            ?: return SpeciesThumbnailLoadResult(SpeciesThumbnailStatus.MISSING)
        val key = request.cacheKey ?: return SpeciesThumbnailLoadResult(SpeciesThumbnailStatus.MISSING)

        peek(request)?.let {
            return SpeciesThumbnailLoadResult(SpeciesThumbnailStatus.READY, it)
        }

        val shared: Deferred<Bitmap?> = coroutineScope {
            synchronized(lock) {
                inFlight[key] ?: async(Dispatchers.IO) {
                    try {
                        decodeDownsampledLocalFirst(
                            url = url,
                            targetWidth = request.targetWidthPx.coerceAtLeast(32),
                            targetHeight = request.targetHeightPx.coerceAtLeast(32),
                        )?.also { put(key, it) }
                    } finally {
                        synchronized(lock) { inFlight.remove(key) }
                    }
                }.also { inFlight[key] = it }
            }
        }

        return try {
            val bitmap = shared.await()
            if (bitmap != null && !bitmap.isRecycled) {
                SpeciesThumbnailLoadResult(SpeciesThumbnailStatus.READY, bitmap)
            } else {
                SpeciesThumbnailLoadResult(SpeciesThumbnailStatus.FAILED)
            }
        } catch (cancelled: CancellationException) {
            throw cancelled
        } catch (_: Throwable) {
            SpeciesThumbnailLoadResult(SpeciesThumbnailStatus.FAILED)
        }
    }

    private fun put(key: String, bitmap: Bitmap) {
        synchronized(lock) {
            val prev = bytesCache.put(key, bitmap)
            if (prev != null) totalBytes -= prev.byteCount
            totalBytes += bitmap.byteCount
            val it = bytesCache.entries.iterator()
            while (totalBytes > MAX_MEMORY_BYTES && it.hasNext()) {
                val evicted = it.next().value
                totalBytes -= evicted.byteCount
                it.remove()
                // Do not recycle: an active Image node may still reference it.
            }
        }
    }

    private fun decodeDownsampledLocalFirst(
        url: String,
        targetWidth: Int,
        targetHeight: Int,
    ): Bitmap? = runCatching {
        val bytes = when {
            url.startsWith("file://") -> {
                val path = Uri.parse(url).path ?: return null
                File(path).takeIf(File::exists)?.readBytes() ?: return null
            }
            url.startsWith("/") -> {
                File(url).takeIf(File::exists)?.readBytes() ?: return null
            }
            else -> {
                val connection = (URL(url).openConnection() as HttpURLConnection).apply {
                    connectTimeout = 6_000
                    readTimeout = 8_000
                    instanceFollowRedirects = true
                }
                try {
                    if (connection.responseCode !in 200..299) return null
                    connection.inputStream.use { it.readBytes() }
                } finally {
                    connection.disconnect()
                }
            }
        }
        val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        BitmapFactory.decodeByteArray(bytes, 0, bytes.size, bounds)
        if (bounds.outWidth <= 0 || bounds.outHeight <= 0) return null
        val sampleSize = computeInSampleSize(bounds.outWidth, bounds.outHeight, targetWidth, targetHeight)
        val options = BitmapFactory.Options().apply {
            inSampleSize = sampleSize
            inPreferredConfig = Bitmap.Config.RGB_565
        }
        BitmapFactory.decodeByteArray(bytes, 0, bytes.size, options)
    }.getOrNull()

    internal fun computeInSampleSize(rawWidth: Int, rawHeight: Int, reqWidth: Int, reqHeight: Int): Int {
        var inSampleSize = 1
        if (rawHeight > reqHeight || rawWidth > reqWidth) {
            val halfHeight = rawHeight / 2
            val halfWidth = rawWidth / 2
            while (halfHeight / inSampleSize >= reqHeight && halfWidth / inSampleSize >= reqWidth) {
                inSampleSize *= 2
            }
        }
        return inSampleSize.coerceAtLeast(1)
    }
}
