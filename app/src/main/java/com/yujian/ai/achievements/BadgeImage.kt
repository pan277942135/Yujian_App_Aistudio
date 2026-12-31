package com.yujian.ai.achievements

import android.content.res.AssetManager
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.util.LruCache
import androidx.compose.foundation.Image
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.produceState
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.Deferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.async
import kotlinx.coroutines.cancel
import kotlinx.coroutines.sync.Semaphore
import kotlinx.coroutines.sync.withPermit
import java.io.Closeable
import java.util.concurrent.atomic.AtomicLong

data class LoadedBadge(val bitmap: Bitmap?, val tier: Int?, val reason: String?)

/** One screen-scoped loader. Public art only. No owner, entitlement, event or URL is cached. */
class BadgeImages(
    private val assets: AssetManager,
    budget: Int = 6 * 1024 * 1024,
) : Closeable {
    private data class Key(val version: String, val art: String, val sample: Int, val contentSha256: String)

    private val memory = object : LruCache<Key, Bitmap>(budget) {
        override fun sizeOf(key: Key, value: Bitmap) = value.allocationByteCount
    }
    private val worker = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private val permits = Semaphore(2)
    private val pending = mutableMapOf<Key, Deferred<Bitmap?>>()
    private var generation = 0L
    private val bytes = AtomicLong()
    private val catalog by lazy {
        val raw = assets.open("${BadgeCatalog.ROOT}/catalog.json").use { it.readBytes() }
        bytes.addAndGet(raw.size.toLong())
        BadgeResolver(BadgeStore.packaged(raw))
    }

    fun stats() = listOf(memory.size().toLong(), memory.hitCount().toLong(), memory.evictionCount().toLong(), bytes.get())

    @Synchronized fun trim() {
        generation++
        memory.evictAll()
    }

    override fun close() {
        worker.cancel()
        trim()
    }

    private fun decode(file: BadgeFile, sample: Int): Bitmap? = try {
        val data = assets.open("${BadgeCatalog.ROOT}/${file.path}").use { it.readBytes() }
        bytes.addAndGet(data.size.toLong())
        if (!file.verify(data)) null else BitmapFactory.decodeByteArray(data, 0, data.size,
            BitmapFactory.Options().apply {
                inSampleSize = sample
                inPreferredConfig = Bitmap.Config.ARGB_8888
                inPremultiplied = true
                inScaled = false
            })?.takeIf { it.width == file.size / sample && it.height == it.width && it.hasAlpha() }
    } catch (_: java.io.IOException) {
        null
    } catch (_: OutOfMemoryError) {
        trim()
        null
    }

    private suspend fun fetch(q: BadgeRequest, file: BadgeFile): Bitmap? {
        var sample = 1
        while (file.size > 96 && file.size / (sample * 2) >= q.pixels.coerceAtLeast(24)) sample *= 2
        val key = Key(q.version, q.key, sample, file.sha)
        val job = synchronized(this) {
            memory.get(key)?.let { return it }
            pending.getOrPut(key) {
                val started = generation
                worker.async(start = CoroutineStart.LAZY) {
                    permits.withPermit {
                        decode(file, sample)?.also { bitmap ->
                            synchronized(this@BadgeImages) {
                                if (generation == started) memory.put(key, bitmap)
                            }
                        }
                    }
                }
            }
        }
        job.invokeOnCompletion { synchronized(this) { if (pending[key] === job) pending.remove(key) } }
        return job.await()
    }

    suspend fun load(request: BadgeRequest): LoadedBadge {
        val resolution = try {
            kotlinx.coroutines.withContext(Dispatchers.IO) { catalog.resolve(request) }
        } catch (e: kotlinx.coroutines.CancellationException) {
            throw e
        } catch (_: Exception) {
            return LoadedBadge(null, null, "catalog")
        }
        if (resolution is Resolution.Missing) return LoadedBadge(null, null, resolution.reason)
        resolution as Resolution.Ready
        for ((i, file) in resolution.choices.withIndex()) {
            val bitmap = fetch(request, file) ?: continue
            val degraded = i != 0 || resolution.fallback
            return LoadedBadge(bitmap, file.size, if (degraded) "fallback" else null)
        }
        return LoadedBadge(null, null, "unavailable")
    }
}

@Composable
fun BadgeImage(
    images: BadgeImages, owner: BadgeOwner, request: BadgeRequest, description: String,
    modifier: Modifier = Modifier,
) {
    BoxWithConstraints(modifier) {
        val px = minOf(constraints.maxWidth, constraints.maxHeight)
        if (px in 1..4096) key(images, owner, request, px) {
            val bitmap by produceState<Bitmap?>(null) {
                value = images.load(request.copy(pixels = px)).bitmap
            }
            val image = bitmap
            if (image == null) Box(Modifier.fillMaxSize())
            else Image(image.asImageBitmap(), description, Modifier.fillMaxSize(), contentScale = ContentScale.Fit)
        }
    }
}

/** Opt-in lifetime. No registration or work until a badge surface is actually composed. */
@Composable
fun rememberBadgeImages(): BadgeImages {
    val app = androidx.compose.ui.platform.LocalContext.current.applicationContext
    val images = androidx.compose.runtime.remember(app) { BadgeImages(app.assets) }
    androidx.compose.runtime.DisposableEffect(app, images) {
        val listener = object : android.content.ComponentCallbacks2 {
            override fun onTrimMemory(level: Int) = images.trim()
            override fun onConfigurationChanged(newConfig: android.content.res.Configuration) = Unit
            @Deprecated("Use onTrimMemory")
            override fun onLowMemory() = images.trim()
        }
        app.registerComponentCallbacks(listener)
        onDispose {
            app.unregisterComponentCallbacks(listener)
            images.close()
        }
    }
    return images
}
