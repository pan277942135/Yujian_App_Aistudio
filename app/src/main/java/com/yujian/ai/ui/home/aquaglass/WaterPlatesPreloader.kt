package com.yujian.ai.ui.home.aquaglass

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import androidx.compose.ui.graphics.asImageBitmap
import com.yujian.ai.R
import com.yujian.ai.ui.recognition.v3.AquaWater
import com.yujian.ai.ui.recognition.v3.SharedAquaGlassPlate
import com.yujian.ai.ui.recognition.v3.WaterDiagnostics
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import java.util.concurrent.atomic.AtomicInteger

/**
 * Lightweight, atomic, idempotent singleflight preloader for the exact 3 frozen R20.5 water plates
 * (`r205_aqua` 841×1870, `r205_raised` 841×1870, `r205_calm` 841×430).
 *
 * Ensures cold empty-home -> camera / gallery -> reveal -> Result A always has the water trio ready
 * BEFORE the first membrane frame without decoding the full 37-map AGSL bundle or blocking CameraX.
 */
internal object WaterPlatesPreloader {
    private val loadMutex = Mutex()
    private val _attemptCount = AtomicInteger(0)

    /** Pure attempt counter for diagnostics and idempotency verification. */
    val decodeAttemptCount: Int get() = _attemptCount.get()

    /**
     * Atomically loads and registers the 3 frozen plates on `Dispatchers.IO`.
     * Multiple concurrent callers share the same in-flight load; once registered, returns immediately.
     */
    suspend fun preload(context: Context, source: String): Boolean {
        AquaWater.cachedPlates()?.let { existing ->
            ensureSharedCleanPlate(existing.base)
            return true
        }
        val app = context.applicationContext
        return loadMutex.withLock {
            AquaWater.cachedPlates()?.let { existing ->
                ensureSharedCleanPlate(existing.base)
                return@withLock true
            }
            withContext(Dispatchers.IO) {
                loadAndRegisterSync(app, source)
            }
        }
    }

    /**
     * Synchronous helper for [AquaGlassFrozenStore.getOrLoad] so the trio is never decoded twice.
     */
    @Synchronized
    fun getOrLoadSync(context: Context, source: String): AquaWater.Plates? {
        AquaWater.cachedPlates()?.let { existing ->
            ensureSharedCleanPlate(existing.base)
            return existing
        }
        return if (loadAndRegisterSync(context.applicationContext, source)) {
            AquaWater.cachedPlates()
        } else {
            null
        }
    }

    private fun loadAndRegisterSync(app: Context, source: String): Boolean {
        _attemptCount.incrementAndGet()
        return try {
            val opts = BitmapFactory.Options().apply {
                inPreferredConfig = Bitmap.Config.ARGB_8888
                inScaled = false
                inDensity = 0
                inTargetDensity = 0
            }
            val aqua = BitmapFactory.decodeResource(app.resources, R.drawable.r205_aqua, opts)
            val raised = BitmapFactory.decodeResource(app.resources, R.drawable.r205_raised, opts)
            val calm = BitmapFactory.decodeResource(app.resources, R.drawable.r205_calm, opts)
            if (aqua != null && raised != null && calm != null) {
                AquaWater.register(aqua, raised, calm, source = source)
                ensureSharedCleanPlate(aqua)
                true
            } else {
                WaterDiagnostics.logPlatesReady(
                    source = source,
                    ok = false,
                    aquaW = aqua?.width ?: 0,
                    raisedW = raised?.width ?: 0,
                    calmW = calm?.width ?: 0,
                    error = "NULL_PLATE_DECODE",
                )
                false
            }
        } catch (t: Throwable) {
            WaterDiagnostics.logPlatesReady(
                source = source,
                ok = false,
                error = t.javaClass.simpleName,
            )
            false
        }
    }

    private fun ensureSharedCleanPlate(aqua: Bitmap) {
        if (SharedAquaGlassPlate.current() == null) {
            runCatching { SharedAquaGlassPlate.register(aqua.asImageBitmap()) }
        }
    }
}
