package com.yujian.ai.ui.home.dawn

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.Rect
import android.util.Log
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.platform.LocalContext
import com.yujian.ai.ui.recognition.v3.AquaWater
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

private const val R212_ASSET_DIR = "r212_dawn"

/**
 * Exact R21.2 V8 dawn lakeside layer set loaded directly from `assets/r212_dawn/`
 * with `inScaled = false` to prevent density rescaling or PNG re-compression.
 */
internal data class R212DawnAssets(
    val lakeBase: Bitmap,
    val lakePatched: Bitmap,
    val patch: Bitmap,
    val stem: Bitmap,
    val reflection: Bitmap,
    val mist0: Bitmap,
    val mist1: Bitmap,
    val mist2: Bitmap,
    val caustic: Bitmap,
    val title: Bitmap,
) {
    fun mist(index: Int): Bitmap = when (index) {
        0 -> mist0
        1 -> mist1
        else -> mist2
    }
}

/** Process-wide cache owning the R21.2 dawn bitmaps (never recycles while Compose may draw). */
internal object R212DawnAssetStore {
    @Volatile
    private var cached: R212DawnAssets? = null

    @Volatile
    var lastLoadError: String? = null
        private set

    fun current(): R212DawnAssets? = cached

    @Synchronized
    fun getOrLoad(context: Context): R212DawnAssets? {
        cached?.let { return it }
        val app = context.applicationContext
        return try {
            val opts = BitmapFactory.Options().apply {
                inScaled = false
                inPreferredConfig = Bitmap.Config.ARGB_8888
            }
            fun decode(name: String): Bitmap =
                app.assets.open("$R212_ASSET_DIR/$name").use { stream ->
                    BitmapFactory.decodeStream(stream, null, opts)
                        ?: error("Failed to decode $R212_ASSET_DIR/$name")
                }

            val lakeBase = decode("r212_lake.png")
            val patch = decode("r212_patch.png")
            val stem = decode("r212_stem.png")
            val reflection = decode("r212_reflection.png")
            val mist0 = decode("r212_mist_0.png")
            val mist1 = decode("r212_mist_1.png")
            val mist2 = decode("r212_mist_2.png")
            val caustic = decode("r212_lake_caustic.png")
            val title = decode("r212_title.png")

            // Composite patch once onto a dedicated texture so the submerged static
            // bobber is completely replaced with zero sampling seam at runtime.
            val lakePatched = Bitmap.createBitmap(lakeBase.width, lakeBase.height, Bitmap.Config.ARGB_8888)
            val canvas = Canvas(lakePatched)
            val paint = Paint(Paint.ANTI_ALIAS_FLAG or Paint.FILTER_BITMAP_FLAG)
            canvas.drawBitmap(lakeBase, 0f, 0f, paint)
            canvas.drawBitmap(
                patch,
                Rect(0, 0, patch.width, patch.height),
                Rect(
                    R212DawnMath.PATCH_ORIGIN_X,
                    R212DawnMath.PATCH_ORIGIN_Y,
                    R212DawnMath.PATCH_ORIGIN_X + patch.width,
                    R212DawnMath.PATCH_ORIGIN_Y + patch.height,
                ),
                paint,
            )

            val loaded = R212DawnAssets(
                lakeBase = lakeBase,
                lakePatched = lakePatched,
                patch = patch,
                stem = stem,
                reflection = reflection,
                mist0 = mist0,
                mist1 = mist1,
                mist2 = mist2,
                caustic = caustic,
                title = title,
            )
            AquaWater.registerLake(lakePatched)
            cached = loaded
            lastLoadError = null
            loaded
        } catch (t: Throwable) {
            lastLoadError = "${t.javaClass.simpleName}: ${t.message}"
            Log.e("R212Dawn", "asset_load_failed error=$lastLoadError", t)
            null
        }
    }
}

@Composable
internal fun rememberR212DawnAssets(enabled: Boolean): R212DawnAssets? {
    val context = LocalContext.current.applicationContext
    var assets by remember { mutableStateOf(R212DawnAssetStore.current()) }
    LaunchedEffect(context, enabled) {
        if (!enabled) return@LaunchedEffect
        if (assets == null) {
            assets = withContext(Dispatchers.IO) { R212DawnAssetStore.getOrLoad(context) }
        }
    }
    return assets
}
