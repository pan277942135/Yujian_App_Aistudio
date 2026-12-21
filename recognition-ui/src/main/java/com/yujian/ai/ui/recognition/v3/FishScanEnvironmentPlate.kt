package com.yujian.ai.ui.recognition.v3

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.util.Log
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/**
 * The real environment plate behind the reveal (K02–K11).
 *
 * It is the same lake-glass still the rest of the app uses, decoded once per process at a bounded
 * width so a reveal never allocates a second full-size plate. No gradient is invented here: if the
 * asset cannot be read the reveal runs on the fallback colour rather than pretending to have water.
 */
object FishScanEnvironmentPlate {
    private const val TAG = "YujianV3Reveal"
    private const val ASSET = "lake_glass_v2/assets/android_runtime/api24_static/lake_glass_static_layered_v3.png"
    private const val TARGET_WIDTH = 1080

    @Volatile
    private var cached: ImageBitmap? = null

    suspend fun load(context: Context): ImageBitmap? {
        cached?.let { return it }
        return withContext(Dispatchers.IO) {
            cached ?: runCatching {
                val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
                context.assets.open(ASSET).use { BitmapFactory.decodeStream(it, null, bounds) }
                if (bounds.outWidth <= 0) return@runCatching null
                var sample = 1
                while (bounds.outWidth / (sample * 2) >= TARGET_WIDTH) sample *= 2
                val options = BitmapFactory.Options().apply {
                    inSampleSize = sample
                    inPreferredConfig = Bitmap.Config.ARGB_8888
                }
                val bitmap = context.assets.open(ASSET).use { BitmapFactory.decodeStream(it, null, options) }
                bitmap?.asImageBitmap()
            }.getOrNull()?.also { plate ->
                cached = plate
                Log.i(TAG, "V32_ENVIRONMENT_PLATE ${plate.width}x${plate.height} asset=$ASSET")
            }
        }
    }
}
