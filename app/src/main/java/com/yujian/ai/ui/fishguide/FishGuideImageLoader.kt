package com.yujian.ai.ui.fishguide

import android.content.ComponentCallbacks2
import android.content.Context
import android.content.res.Configuration
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Matrix
import android.net.Uri
import android.util.Log
import androidx.compose.runtime.Composable
import kotlinx.coroutines.isActive
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.platform.LocalContext
import androidx.exifinterface.media.ExifInterface
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.async
import kotlinx.coroutines.sync.Semaphore
import kotlinx.coroutines.sync.withPermit
import kotlinx.coroutines.withContext
import java.io.ByteArrayInputStream
import java.io.File
import java.io.FileOutputStream
import java.net.HttpURLConnection
import java.net.URL
import java.security.MessageDigest
import java.util.LinkedHashMap
import java.util.concurrent.atomic.AtomicInteger
import java.util.concurrent.atomic.AtomicLong

/**
 * Pure-Kotlin cache/sampling helpers shared with JVM unit tests.
 */
object FishGuideImageKeyPolicy {
    const val BUCKET_PX = 64
    const val MIN_BUCKET_PX = 64
    const val MAX_BUCKET_PX = 2048

    fun quantizeTargetPx(rawPx: Int): Int {
        if (rawPx <= MIN_BUCKET_PX) return MIN_BUCKET_PX
        val bucketed = ((rawPx + BUCKET_PX - 1) / BUCKET_PX) * BUCKET_PX
        return bucketed.coerceIn(MIN_BUCKET_PX, MAX_BUCKET_PX)
    }

    /**
     * Power-of-two `inSampleSize` so decoded pixels fit target without decoding 4K posters
     * into tiny 77dp ring thumbnails.
     */
    fun computeInSampleSize(srcW: Int, srcH: Int, reqW: Int, reqH: Int): Int {
        if (srcW <= 0 || srcH <= 0 || reqW <= 0 || reqH <= 0) return 1
        var sample = 1
        while (srcW / (sample * 2) >= reqW && srcH / (sample * 2) >= reqH) {
            sample *= 2
        }
        return sample.coerceAtLeast(1)
    }

    fun normalizeUrl(raw: String): String {
        val trimmed = raw.trim()
        val hashIdx = trimmed.indexOf('#')
        return if (hashIdx >= 0) trimmed.substring(0, hashIdx) else trimmed
    }

    fun sha256Hex(value: String): String {
        val digest = MessageDigest.getInstance("SHA-256").digest(value.toByteArray(Charsets.UTF_8))
        return digest.joinToString("") { "%02x".format(it) }
    }

    fun buildDiskKey(
        url: String,
        cacheIdentity: String?,
        authScope: String?,
    ): String {
        val normUrl = normalizeUrl(url)
        val authDigest = authScope?.takeIf(String::isNotBlank)?.let(::sha256Hex).orEmpty()
        return sha256Hex("$normUrl|${cacheIdentity.orEmpty()}|$authDigest")
    }

    fun buildMemoryKey(
        url: String,
        cacheIdentity: String?,
        variant: String,
        bucketW: Int,
        bucketH: Int,
        authScope: String?,
    ): String {
        val normUrl = normalizeUrl(url)
        val authDigest = authScope?.takeIf(String::isNotBlank)?.let(::sha256Hex).orEmpty()
        return "$variant|$bucketW×$bucketH|$normUrl|${cacheIdentity.orEmpty()}|$authDigest"
    }

    fun parseMaxAgeSeconds(cacheControl: String?): Long? {
        if (cacheControl.isNullOrBlank()) return null
        val lower = cacheControl.lowercase()
        if ("no-store" in lower || "no-cache" in lower) return 0L
        val match = Regex("max-age=(\\d+)").find(lower) ?: return null
        return match.groupValues[1].toLongOrNull()
    }
}

/**
 * Pure reference-counted single-flight registry so N callers for the same URL/key share
 * one in-flight job; cancelling one waiter leaves others running, and cancelling the last
 * waiter cancels the underlying job cleanly.
 */
class FishGuideSingleFlight<K : Any, V>(
    private val scope: CoroutineScope,
) {
    private class Entry<V>(
        val deferred: CompletableDeferred<V>,
        var job: Job? = null,
        var waiters: Int = 0,
    )

    private val lock = Any()
    private val entries = HashMap<K, Entry<V>>()
    val activeCount: Int get() = synchronized(lock) { entries.size }

    suspend fun getOrStart(
        key: K,
        onDedupHit: (() -> Unit)? = null,
        block: suspend () -> V,
    ): V {
        val entry: Entry<V>
        val isCreator: Boolean
        synchronized(lock) {
            val existing = entries[key]
            if (existing != null) {
                existing.waiters++
                entry = existing
                isCreator = false
            } else {
                val created = Entry<V>(CompletableDeferred(), waiters = 1)
                entries[key] = created
                entry = created
                isCreator = true
            }
        }
        if (isCreator) {
            val launched = scope.async {
                try {
                    val value = block()
                    entry.deferred.complete(value)
                    value
                } catch (t: Throwable) {
                    entry.deferred.completeExceptionally(t)
                    throw t
                } finally {
                    synchronized(lock) {
                        if (entries[key] === entry) entries.remove(key)
                    }
                }
            }
            synchronized(lock) {
                entry.job = launched
                if (entry.waiters <= 0) {
                    launched.cancel()
                    if (entries[key] === entry) entries.remove(key)
                }
            }
        } else {
            onDedupHit?.invoke()
        }

        return try {
            entry.deferred.await()
        } catch (ce: CancellationException) {
            synchronized(lock) {
                entry.waiters--
                if (entry.waiters <= 0) {
                    entry.job?.cancel()
                    if (entries[key] === entry) entries.remove(key)
                }
            }
            throw ce
        }
    }
}

data class FishGuideImageMetricsSnapshot(
    val requests: Int,
    val memoryHits: Int,
    val diskHits: Int,
    val networkFetches: Int,
    val transportDedupHits: Int,
    val decodeDedupHits: Int,
    val failures: Int,
    val totalNetworkBytes: Long,
    val totalNetworkMs: Long,
    val totalDecodeMs: Long,
)

object FishGuideImageMetrics {
    private val requests = AtomicInteger(0)
    private val memoryHits = AtomicInteger(0)
    private val diskHits = AtomicInteger(0)
    private val networkFetches = AtomicInteger(0)
    private val transportDedupHits = AtomicInteger(0)
    private val decodeDedupHits = AtomicInteger(0)
    private val failures = AtomicInteger(0)
    private val totalNetworkBytes = AtomicLong(0L)
    private val totalNetworkMs = AtomicLong(0L)
    private val totalDecodeMs = AtomicLong(0L)

    fun recordRequest() { requests.incrementAndGet() }
    fun recordMemoryHit() { memoryHits.incrementAndGet() }
    fun recordDiskHit() { diskHits.incrementAndGet() }
    fun recordNetworkFetch(bytes: Long, ms: Long) {
        networkFetches.incrementAndGet()
        totalNetworkBytes.addAndGet(bytes)
        totalNetworkMs.addAndGet(ms)
    }
    fun recordTransportDedup() { transportDedupHits.incrementAndGet() }
    fun recordDecodeDedup() { decodeDedupHits.incrementAndGet() }
    fun recordDecodeMs(ms: Long) { totalDecodeMs.addAndGet(ms) }
    fun recordFailure() { failures.incrementAndGet() }

    fun snapshot() = FishGuideImageMetricsSnapshot(
        requests = requests.get(),
        memoryHits = memoryHits.get(),
        diskHits = diskHits.get(),
        networkFetches = networkFetches.get(),
        transportDedupHits = transportDedupHits.get(),
        decodeDedupHits = decodeDedupHits.get(),
        failures = failures.get(),
        totalNetworkBytes = totalNetworkBytes.get(),
        totalNetworkMs = totalNetworkMs.get(),
        totalDecodeMs = totalDecodeMs.get(),
    )
}

enum class FishGuideImageVariant(val id: String) {
    RING_THUMB("ring_thumb"),
    DETAIL_POSTER("detail_poster"),
    DETAIL_THUMB("detail_thumb"),
}

data class FishGuideImageRequest(
    val url: String?,
    val cacheIdentity: String?,
    val variant: FishGuideImageVariant,
    val targetWidthPx: Int,
    val targetHeightPx: Int,
    val authToken: String? = null,
    val reloadNonce: Int = 0,
    val allowStaleMemory: Boolean = true,
)

@Stable
data class FishGuideImageResult(
    val bitmap: Bitmap? = null,
    val sourceWidth: Int = 0,
    val sourceHeight: Int = 0,
    val loading: Boolean = false,
    val failed: Boolean = false,
)

/**
 * Fish Guide-scoped bounded image loader:
 * - Target-pixel 64px-bucketed sampling (bounds decode -> inSampleSize -> upright EXIF decode)
 * - Single-flight network download + single-flight decode deduplication
 * - Bounded concurrency: max 3 concurrent transports, max 2 concurrent decoders
 * - Versioned/auth-isolated disk cache with ETag/Last-Modified/Cache-Control revalidation
 * - Byte-bounded memory LRU that NEVER manually recycles composed Bitmaps
 */
class FishGuideImageLoader private constructor(
    private val appContext: Context,
) {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private val transportSemaphore = Semaphore(3)
    private val decodeSemaphore = Semaphore(2)
    private val transportFlights = FishGuideSingleFlight<String, ByteArray?>(scope)
    private val decodeFlights = FishGuideSingleFlight<String, DecodedEntry?>(scope)

    private data class DecodedEntry(
        val bitmap: Bitmap,
        val sourceWidth: Int,
        val sourceHeight: Int,
    )

    private val memoryLock = Any()
    private val memoryMaxBytes = 20 * 1024 * 1024
    private var memoryBytes = 0
    private val memoryCache = object : LinkedHashMap<String, DecodedEntry>(24, 0.75f, true) {}

    private val diskDir = File(appContext.cacheDir, "fish_guide_r2_img").apply { mkdirs() }
    private val diskMaxBytes = 48L * 1024L * 1024L
    private val diskLock = Any()

    init {
        appContext.registerComponentCallbacks(object : ComponentCallbacks2 {
            override fun onTrimMemory(level: Int) {
                when {
                    level >= ComponentCallbacks2.TRIM_MEMORY_RUNNING_CRITICAL ||
                        level >= ComponentCallbacks2.TRIM_MEMORY_COMPLETE -> trimMemory(0)
                    level >= ComponentCallbacks2.TRIM_MEMORY_UI_HIDDEN ||
                        level >= ComponentCallbacks2.TRIM_MEMORY_MODERATE -> trimMemory(memoryMaxBytes / 2)
                }
            }

            override fun onConfigurationChanged(newConfig: Configuration) = Unit

            @Deprecated("Deprecated in Android API")
            override fun onLowMemory() = trimMemory(0)
        })
    }

    private fun trimMemory(targetBytes: Int) {
        synchronized(memoryLock) {
            val it = memoryCache.entries.iterator()
            while (memoryBytes > targetBytes && it.hasNext()) {
                val entry = it.next().value
                memoryBytes -= entry.bitmap.byteCount
                it.remove()
                // Never recycle: active Compose nodes may still hold this reference until detached.
            }
        }
    }

    fun getCachedBitmap(request: FishGuideImageRequest): FishGuideImageResult? {
        val url = request.url?.trim()?.takeIf { it.isNotEmpty() } ?: return null
        val bw = FishGuideImageKeyPolicy.quantizeTargetPx(request.targetWidthPx)
        val bh = FishGuideImageKeyPolicy.quantizeTargetPx(request.targetHeightPx)
        val key = FishGuideImageKeyPolicy.buildMemoryKey(
            url = url,
            cacheIdentity = request.cacheIdentity,
            variant = request.variant.id,
            bucketW = bw,
            bucketH = bh,
            authScope = request.authToken,
        )
        val hit = synchronized(memoryLock) { memoryCache[key] } ?: return null
        if (hit.bitmap.isRecycled) return null
        return FishGuideImageResult(
            bitmap = hit.bitmap,
            sourceWidth = hit.sourceWidth,
            sourceHeight = hit.sourceHeight,
            loading = false,
            failed = false,
        )
    }

    /** Looks up any cached bitmap for the same `url`/`cacheIdentity` (e.g., ring thumb cross-fade to HERO). */
    fun getAnyCachedByIdentity(url: String?, cacheIdentity: String?, authToken: String?): Bitmap? {
        if (url.isNullOrBlank()) return null
        val normUrl = FishGuideImageKeyPolicy.normalizeUrl(url)
        val authDigest = authToken?.takeIf(String::isNotBlank)?.let(FishGuideImageKeyPolicy::sha256Hex).orEmpty()
        val suffix = "|$normUrl|${cacheIdentity.orEmpty()}|$authDigest"
        synchronized(memoryLock) {
            return memoryCache.entries
                .lastOrNull { (k, v) -> k.endsWith(suffix) && !v.bitmap.isRecycled }
                ?.value
                ?.bitmap
        }
    }

    suspend fun load(request: FishGuideImageRequest): FishGuideImageResult {
        val url = request.url?.trim()?.takeIf { it.isNotEmpty() }
            ?: return FishGuideImageResult(failed = true)
        FishGuideImageMetrics.recordRequest()
        val bw = FishGuideImageKeyPolicy.quantizeTargetPx(request.targetWidthPx)
        val bh = FishGuideImageKeyPolicy.quantizeTargetPx(request.targetHeightPx)
        val memKey = FishGuideImageKeyPolicy.buildMemoryKey(
            url = url,
            cacheIdentity = request.cacheIdentity,
            variant = request.variant.id,
            bucketW = bw,
            bucketH = bh,
            authScope = request.authToken,
        )
        if (request.reloadNonce == 0) {
            val cached = synchronized(memoryLock) { memoryCache[memKey] }
            if (cached != null && !cached.bitmap.isRecycled) {
                FishGuideImageMetrics.recordMemoryHit()
                return FishGuideImageResult(
                    bitmap = cached.bitmap,
                    sourceWidth = cached.sourceWidth,
                    sourceHeight = cached.sourceHeight,
                )
            }
        }

        val decoded = try {
            decodeFlights.getOrStart(
                key = "$memKey#${request.reloadNonce}",
                onDedupHit = { FishGuideImageMetrics.recordDecodeDedup() },
            ) {
                decodeSemaphore.withPermit {
                    val diskKey = FishGuideImageKeyPolicy.buildDiskKey(
                        url = url,
                        cacheIdentity = request.cacheIdentity,
                        authScope = request.authToken,
                    )
                    val bytes = loadBytes(
                        url = url,
                        diskKey = diskKey,
                        authToken = request.authToken,
                        forceRevalidate = request.reloadNonce > 0,
                    ) ?: return@withPermit null
                    val startMs = System.nanoTime() / 1_000_000L
                    val entry = decodeSampledBitmap(bytes, bw, bh) ?: return@withPermit null
                    FishGuideImageMetrics.recordDecodeMs((System.nanoTime() / 1_000_000L - startMs).coerceAtLeast(0L))
                    synchronized(memoryLock) {
                        val prev = memoryCache.put(memKey, entry)
                        if (prev != null) memoryBytes -= prev.bitmap.byteCount
                        memoryBytes += entry.bitmap.byteCount
                        val it = memoryCache.entries.iterator()
                        while (memoryBytes > memoryMaxBytes && it.hasNext()) {
                            val evicted = it.next().value
                            memoryBytes -= evicted.bitmap.byteCount
                            it.remove()
                        }
                    }
                    entry
                }
            }
        } catch (ce: CancellationException) {
            throw ce
        } catch (t: Throwable) {
            Log.w(TAG, "image load failed: ${t.javaClass.simpleName}", t)
            null
        }

        return if (decoded != null && !decoded.bitmap.isRecycled) {
            FishGuideImageResult(
                bitmap = decoded.bitmap,
                sourceWidth = decoded.sourceWidth,
                sourceHeight = decoded.sourceHeight,
            )
        } else {
            FishGuideImageMetrics.recordFailure()
            FishGuideImageResult(failed = true)
        }
    }

    /** Fire-and-forget low-priority prefetch for adjacent ring edge or detail thumbnails. */
    fun prefetch(request: FishGuideImageRequest): Job? {
        if (request.url.isNullOrBlank()) return null
        if (getCachedBitmap(request) != null) return null
        return scope.async {
            runCatching { load(request) }
        }
    }

    private suspend fun loadBytes(
        url: String,
        diskKey: String,
        authToken: String?,
        forceRevalidate: Boolean,
    ): ByteArray? = withContext(Dispatchers.IO) {
        if (url.startsWith("file://", ignoreCase = true)) {
            val file = File(Uri.parse(url).path.orEmpty())
            return@withContext if (file.isFile) file.readBytes() else null
        }
        val bodyFile = File(diskDir, "$diskKey.bin")
        val metaFile = File(diskDir, "$diskKey.meta")
        val meta = readMeta(metaFile)
        val now = System.currentTimeMillis()
        if (!forceRevalidate && bodyFile.isFile && bodyFile.length() > 0L && meta != null && meta.expiresAtMs > now) {
            FishGuideImageMetrics.recordDiskHit()
            bodyFile.setLastModified(now)
            return@withContext runCatching { bodyFile.readBytes() }.getOrNull()
        }

        transportFlights.getOrStart(
            key = "$diskKey#$forceRevalidate",
            onDedupHit = { FishGuideImageMetrics.recordTransportDedup() },
        ) {
            transportSemaphore.withPermit {
                val startMs = System.nanoTime() / 1_000_000L
                val existingBytes = if (bodyFile.isFile && bodyFile.length() > 0L) {
                    runCatching { bodyFile.readBytes() }.getOrNull()
                } else {
                    null
                }
                val connection = runCatching {
                    (URL(url).openConnection() as HttpURLConnection).apply {
                        requestMethod = "GET"
                        connectTimeout = 8_000
                        readTimeout = 15_000
                        instanceFollowRedirects = true
                        if (!authToken.isNullOrBlank()) {
                            setRequestProperty("Authorization", "Bearer $authToken")
                        }
                        if (existingBytes != null) {
                            meta?.etag?.takeIf(String::isNotBlank)?.let { setRequestProperty("If-None-Match", it) }
                            meta?.lastModified?.takeIf(String::isNotBlank)?.let { setRequestProperty("If-Modified-Since", it) }
                        }
                    }
                }.getOrNull() ?: return@withPermit existingBytes

                try {
                    val code = connection.responseCode
                    if (code == HttpURLConnection.HTTP_NOT_MODIFIED && existingBytes != null) {
                        val maxAgeSec = FishGuideImageKeyPolicy.parseMaxAgeSeconds(connection.getHeaderField("Cache-Control"))
                            ?: DEFAULT_TTL_SECONDS
                        writeMeta(
                            metaFile,
                            DiskMeta(
                                etag = connection.getHeaderField("ETag") ?: meta?.etag,
                                lastModified = connection.getHeaderField("Last-Modified") ?: meta?.lastModified,
                                expiresAtMs = System.currentTimeMillis() + maxAgeSec * 1000L,
                            ),
                        )
                        FishGuideImageMetrics.recordDiskHit()
                        return@withPermit existingBytes
                    }
                    if (code !in 200..299) {
                        return@withPermit null
                    }
                    val data = connection.inputStream.use { it.readBytes() }
                    val elapsedMs = (System.nanoTime() / 1_000_000L - startMs).coerceAtLeast(0L)
                    FishGuideImageMetrics.recordNetworkFetch(data.size.toLong(), elapsedMs)

                    val cc = connection.getHeaderField("Cache-Control")
                    val maxAgeSec = FishGuideImageKeyPolicy.parseMaxAgeSeconds(cc)
                    if (maxAgeSec != 0L && data.isNotEmpty() && data.size <= 12 * 1024 * 1024) {
                        val ttlMs = (maxAgeSec ?: DEFAULT_TTL_SECONDS).coerceIn(60L, 7L * 86_400L) * 1000L
                        writeDiskAtomically(bodyFile, data)
                        writeMeta(
                            metaFile,
                            DiskMeta(
                                etag = connection.getHeaderField("ETag"),
                                lastModified = connection.getHeaderField("Last-Modified"),
                                expiresAtMs = System.currentTimeMillis() + ttlMs,
                            ),
                        )
                        trimDiskCacheIfNeeded()
                    }
                    data
                } catch (ce: CancellationException) {
                    throw ce
                } catch (t: Throwable) {
                    existingBytes
                } finally {
                    connection.disconnect()
                }
            }
        }
    }

    private fun decodeSampledBitmap(bytes: ByteArray, reqW: Int, reqH: Int): DecodedEntry? {
        val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        BitmapFactory.decodeByteArray(bytes, 0, bytes.size, bounds)
        if (bounds.outWidth <= 0 || bounds.outHeight <= 0) return null
        val sample = FishGuideImageKeyPolicy.computeInSampleSize(
            bounds.outWidth,
            bounds.outHeight,
            reqW,
            reqH,
        )
        val opts = BitmapFactory.Options().apply {
            inSampleSize = sample
            inPreferredConfig = Bitmap.Config.ARGB_8888
        }
        val raw = BitmapFactory.decodeByteArray(bytes, 0, bytes.size, opts) ?: return null
        val oriented = applyExifOrientation(bytes, raw)
        return DecodedEntry(
            bitmap = oriented,
            sourceWidth = bounds.outWidth,
            sourceHeight = bounds.outHeight,
        )
    }

    private fun applyExifOrientation(bytes: ByteArray, source: Bitmap): Bitmap {
        val orientation = runCatching {
            ExifInterface(ByteArrayInputStream(bytes))
                .getAttributeInt(ExifInterface.TAG_ORIENTATION, ExifInterface.ORIENTATION_NORMAL)
        }.getOrDefault(ExifInterface.ORIENTATION_NORMAL)
        val matrix = Matrix()
        when (orientation) {
            ExifInterface.ORIENTATION_ROTATE_90 -> matrix.postRotate(90f)
            ExifInterface.ORIENTATION_ROTATE_180 -> matrix.postRotate(180f)
            ExifInterface.ORIENTATION_ROTATE_270 -> matrix.postRotate(270f)
            ExifInterface.ORIENTATION_FLIP_HORIZONTAL -> matrix.preScale(-1f, 1f)
            ExifInterface.ORIENTATION_FLIP_VERTICAL -> matrix.preScale(1f, -1f)
            ExifInterface.ORIENTATION_TRANSPOSE -> {
                matrix.postRotate(90f)
                matrix.preScale(-1f, 1f)
            }
            ExifInterface.ORIENTATION_TRANSVERSE -> {
                matrix.postRotate(270f)
                matrix.preScale(-1f, 1f)
            }
            else -> return source
        }
        return runCatching {
            Bitmap.createBitmap(source, 0, 0, source.width, source.height, matrix, true)
        }.getOrDefault(source)
    }

    private data class DiskMeta(
        val etag: String?,
        val lastModified: String?,
        val expiresAtMs: Long,
    )

    private fun readMeta(file: File): DiskMeta? = synchronized(diskLock) {
        if (!file.isFile) return null
        val lines = runCatching { file.readLines(Charsets.UTF_8) }.getOrNull() ?: return null
        val expires = lines.getOrNull(2)?.toLongOrNull() ?: 0L
        DiskMeta(
            etag = lines.getOrNull(0)?.takeIf(String::isNotBlank),
            lastModified = lines.getOrNull(1)?.takeIf(String::isNotBlank),
            expiresAtMs = expires,
        )
    }

    private fun writeMeta(file: File, meta: DiskMeta) = synchronized(diskLock) {
        val text = listOf(meta.etag.orEmpty(), meta.lastModified.orEmpty(), meta.expiresAtMs.toString()).joinToString("\n")
        writeDiskAtomically(file, text.toByteArray(Charsets.UTF_8))
    }

    private fun writeDiskAtomically(target: File, data: ByteArray) = synchronized(diskLock) {
        val tmp = File(target.parentFile, "${target.name}.tmp")
        runCatching {
            FileOutputStream(tmp).use { it.write(data) }
            if (!tmp.renameTo(target)) {
                tmp.copyTo(target, overwrite = true)
                tmp.delete()
            }
        }.onFailure {
            tmp.delete()
        }
    }

    private fun trimDiskCacheIfNeeded() = synchronized(diskLock) {
        val files = diskDir.listFiles()?.filter { it.isFile && it.name.endsWith(".bin") } ?: return
        var total = files.sumOf { it.length() }
        if (total <= diskMaxBytes) return
        val sorted = files.sortedBy { it.lastModified() }
        for (bin in sorted) {
            if (total <= diskMaxBytes * 3 / 4) break
            val size = bin.length()
            val meta = File(bin.parentFile, bin.name.removeSuffix(".bin") + ".meta")
            if (bin.delete()) {
                total -= size
                meta.delete()
            }
        }
    }

    companion object {
        private const val TAG = "FishGuideImageLoader"
        private const val DEFAULT_TTL_SECONDS = 3_600L

        @Volatile
        private var instance: FishGuideImageLoader? = null

        fun get(context: Context): FishGuideImageLoader {
            return instance ?: synchronized(this) {
                instance ?: FishGuideImageLoader(context.applicationContext).also { instance = it }
            }
        }
    }
}

@Composable
fun rememberFishGuideImage(
    request: FishGuideImageRequest,
): FishGuideImageResult {
    val context = LocalContext.current
    val loader = remember(context) { FishGuideImageLoader.get(context) }
    val key = remember(request) {
        listOf(
            request.url.orEmpty(),
            request.cacheIdentity.orEmpty(),
            request.variant.id,
            request.authToken?.let(FishGuideImageKeyPolicy::sha256Hex),
            FishGuideImageKeyPolicy.quantizeTargetPx(request.targetWidthPx),
            FishGuideImageKeyPolicy.quantizeTargetPx(request.targetHeightPx),
            request.reloadNonce,
        ).joinToString("|")
    }
    val initial = remember(key) {
        if (request.url.isNullOrBlank()) {
            FishGuideImageResult(failed = true)
        } else {
            loader.getCachedBitmap(request) ?: FishGuideImageResult(loading = true)
        }
    }
    var state by remember(key) { mutableStateOf(initial) }

    LaunchedEffect(key) {
        if (request.url.isNullOrBlank()) {
            state = FishGuideImageResult(failed = true)
            return@LaunchedEffect
        }
        if (state.bitmap != null && request.reloadNonce == 0) return@LaunchedEffect
        state = FishGuideImageResult(loading = true)
        val result = loader.load(request)
        if (kotlinx.coroutines.currentCoroutineContext().isActive) state = result
    }

    return state
}
