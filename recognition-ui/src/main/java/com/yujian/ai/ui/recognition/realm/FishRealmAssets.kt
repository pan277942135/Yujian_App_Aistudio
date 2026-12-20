package com.yujian.ai.ui.recognition.realm

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.util.Log
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.security.MessageDigest

/** Outcome of one scene decode. Every non-ready state has its own reason for the receipt. */
sealed class FishRealmAssetResult {
    data class Ready(
        val scene: FishRealmScene,
        val image: ImageBitmap,
        val sourceWidth: Int,
        val sourceHeight: Int,
        val decodeMs: Long,
        val shaVerified: Boolean,
    ) : FishRealmAssetResult()

    data class Unavailable(val scene: FishRealmScene, val reason: String) : FishRealmAssetResult()
}

/**
 * Decodes exactly one selected background, once, bounded in width (§09: only the chosen asset,
 * no per-frame Bitmap, no new synchronous work on the reveal clock).
 *
 * The package manifest carries a SHA-256 for each file; verifying it here means a swapped or
 * truncated asset fails loudly into the conservative photo path instead of showing wrong water.
 */
class FishRealmAssetLoader(private val context: Context, private val targetWidth: Int = 1080) {

    private val cache = HashMap<String, FishRealmAssetResult>()
    private val lock = Any()

    suspend fun load(scene: FishRealmScene): FishRealmAssetResult {
        synchronized(lock) { cache[scene.key]?.let { return it } }
        val result = withContext(Dispatchers.IO) { decode(scene) }
        synchronized(lock) {
            val existing = cache[scene.key]
            if (existing != null) return existing
            cache[scene.key] = result
            return result
        }
    }

    fun cached(scene: FishRealmScene): FishRealmAssetResult? = synchronized(lock) { cache[scene.key] }

    private fun decode(scene: FishRealmScene): FishRealmAssetResult {
        val startedNs = System.nanoTime()
        val bytes = runCatching {
            context.assets.open(ROOT + scene.file).use { it.readBytes() }
        }.getOrElse { return FishRealmAssetResult.Unavailable(scene, "ASSET_MISSING") }
        val actualSha = sha256(bytes)
        val verified = actualSha.equals(scene.sha256, ignoreCase = true)
        if (!verified) {
            Log.w(TAG, "V32_SCENE_SHA_MISMATCH id=${scene.key} expected=${scene.sha256.take(12)} actual=${actualSha.take(12)}")
            return FishRealmAssetResult.Unavailable(scene, "SHA_MISMATCH")
        }
        var sample = 1
        while (scene.width / (sample * 2) >= targetWidth) sample *= 2
        val options = BitmapFactory.Options().apply {
            inSampleSize = sample
            inPreferredConfig = Bitmap.Config.ARGB_8888
            inScaled = false
        }
        val bitmap = runCatching { BitmapFactory.decodeByteArray(bytes, 0, bytes.size, options) }
            .getOrNull()
            ?: return FishRealmAssetResult.Unavailable(scene, "DECODE_FAILED")
        val decodeMs = (System.nanoTime() - startedNs) / 1_000_000L
        Log.i(
            TAG,
            "V32_SCENE_ASSET id=${scene.key} file=${scene.file} ${bitmap.width}x${bitmap.height} " +
                "sample=$sample decodeMs=$decodeMs sha=${actualSha.take(12)} orchestra=${scene.tone}",
        )
        return FishRealmAssetResult.Ready(
            scene = scene,
            image = bitmap.toImmutable().asImageBitmap(),
            sourceWidth = bitmap.width,
            sourceHeight = bitmap.height,
            decodeMs = decodeMs,
            shaVerified = true,
        )
    }

    private fun Bitmap.toImmutable(): Bitmap =
        if (isMutable) copy(Bitmap.Config.ARGB_8888, false) ?: this else this

    private fun sha256(bytes: ByteArray): String {
        val digest = MessageDigest.getInstance("SHA-256")
        digest.update(bytes)
        return digest.digest().joinToString("") { "%02x".format(it) }
    }

    private companion object {
        const val TAG = "YujianV3Reveal"
        /** Assets are packaged under `assets/fish_realm/`; the manifest paths are relative to it. */
        const val ROOT = "fish_realm/"
    }
}
