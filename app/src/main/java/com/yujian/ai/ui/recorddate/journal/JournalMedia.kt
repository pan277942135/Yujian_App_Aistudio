package com.yujian.ai.ui.recorddate.journal

import android.content.Context
import android.graphics.*
import android.util.Log
import android.util.LruCache
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import com.yujian.ai.catches.RemoteCatch
import com.yujian.ai.ui.components.loadAquaGlassPlanSourceBitmap
import com.yujian.ai.ui.home.aquaglass.CatchVisualGeometryStore
import com.yujian.ai.ui.home.aquaglass.FishFilmDecision
import com.yujian.ai.ui.recognition.realm.FishRealmPersistence
import com.yujian.ai.ui.recognition.v3.RealmMaster
import kotlinx.coroutines.*
import kotlinx.coroutines.sync.Semaphore
import kotlinx.coroutines.sync.withPermit
import java.io.File
import java.security.MessageDigest
import kotlin.math.*

internal data class MediaKey(
    val scope: String, val id: String, val client: String?, val version: String,
    val pixels: Int, val sticker: Boolean, val reduced: Boolean,
)

internal fun interface CutoutReader {
    fun read(context: Context, owner: String, record: RemoteCatch, key: MediaKey, density: Float): Bitmap?
}

internal val LocalCutoutReader = staticCompositionLocalOf<CutoutReader> { ArchiveReader }

internal object ArchiveReader : CutoutReader {
    override fun read(context: Context, owner: String, record: RemoteCatch, key: MediaKey, density: Float): Bitmap? {
        val raw = verifiedCutout(context, owner, record, key) ?: return null
        return stickerBitmap(raw, density, key.pixels)
    }

    private fun verifiedCutout(context: Context, owner: String, record: RemoteCatch, key: MediaKey): Bitmap? {
        if (record.imageUrl.isBlank() || owner.isBlank() || record.compositionHint?.ambiguous == true) return null
        val client = record.clientRecordId?.takeIf(String::isNotBlank)
        if (RealmMaster.enabled) {
            // A non-null client would promote a pending save. Browsing is strictly read-only.
            val saved = RealmMaster.archive(context).resolve(owner, record.id, null, record.imageUrl) ?: return null
            if (saved.owner != owner || saved.id != record.id || client != null && saved.client != client) return null
            val cut = saved.spec.cut
            return decode(cut.width.toInt(), cut.height.toInt(), key.pixels) {
                BitmapFactory.decodeByteArray(saved.png, 0, saved.png.size, it)
            }
        }
        val local = File(record.imageUrl.removePrefix("file://"))
        if (!local.isAbsolute || !local.isFile || local.length() !in 1..32L*1024*1024) return null
        val verified = CatchVisualGeometryStore.verifyAndLoad(context, owner, record.id, client, local, key.reduced)
        if (verified.decision != FishFilmDecision.HOME_AND_FLIP) return null
        val data = verified.record ?: return null
        if (!data.standaloneOk || data.ownerScope != owner || data.recordId != record.id ||
            client != null && data.clientRecordId != client || data.sourceSha256 != digest(local)) return null
        val cutout = File(data.cutoutFilePath ?: return null)
        // Android can resolve /data/user/0 to /data/data. Normalize only the
        // trusted root, so a symlink inside the archive cannot redirect a read.
        val root = context.applicationContext.filesDir
        val expected = FishRealmPersistence.cutoutFile(context, record.id)
        val allowed = File(root.canonicalFile, expected.relativeTo(root).path)
        if (cutout.canonicalFile != allowed) return null
        return decode(data.cutoutWidthPx, data.cutoutHeightPx, key.pixels) {
            BitmapFactory.decodeFile(cutout.path, it)
        }
    }

    private fun decode(w: Int, h: Int, px: Int, load: (BitmapFactory.Options) -> Bitmap?): Bitmap? {
        val opts = BitmapFactory.Options().apply { inJustDecodeBounds = true; inSampleSize = 1 }
        load(opts)
        if (w !in 2..16384 || h !in 2..16384 || opts.outWidth != w || opts.outHeight != h ||
            opts.outMimeType != "image/png") return null
        opts.inJustDecodeBounds = false
        while (max(w,h) / opts.inSampleSize > 2 * px) opts.inSampleSize *= 2
        return load(opts)?.takeIf { it.hasAlpha() }
    }
}

private fun digest(file: File): String {
    val sha = MessageDigest.getInstance("SHA-256")
    file.inputStream().buffered().use {
        val bytes = ByteArray(32768)
        while (true) {
            val n = it.read(bytes)
            if (n < 0) break
            sha.update(bytes, 0, n)
        }
    }
    return sha.digest().joinToString("") { "%02x".format(it) }
}

// Scope lifetime is the calendar entry. Never recycle pixels owned by a layer or cache.
internal class JournalCache : LruCache<MediaKey, Bitmap>(20*1024*1024) {
    override fun sizeOf(key: MediaKey, value: Bitmap) = value.allocationByteCount
}

internal class JournalMedia(
    private val context: Context, private val owner: String, private val scope: String,
    private val token: String, private val resolve: (String?) -> String?, private val reader: CutoutReader,
    private val images: JournalCache,
) {
    private val slots = Semaphore(3)

    suspend fun load(row: RemoteCatch, pixels: Int, sticker: Boolean, reduced: Boolean, density: Float): ImageBitmap? =
        withContext(Dispatchers.IO) {
            if (row.imageUrl.isBlank()) return@withContext null
            slots.withPermit {
                val local = File(row.imageUrl.removePrefix("file://"))
                val version = try {
                    if (local.isAbsolute && local.isFile) row.imageUrl + "#" + digest(local) else row.imageUrl
                } catch (e: java.io.IOException) {
                    Log.w("JournalMedia", "local source unavailable")
                    return@withPermit null
                }
                val key = MediaKey(scope, row.id, row.clientRecordId, version, pixels, sticker, reduced)
                images.get(key)?.let { return@withPermit it.asImageBitmap() }
                val result = try {
                    if (sticker) reader.read(context, owner, row, key, density)
                    else loadAquaGlassPlanSourceBitmap(resolve(row.imageUrl), token, pixels, pixels)
                } catch (e: CancellationException) {
                    throw e
                } catch (e: Exception) {
                    Log.w("JournalMedia", e.javaClass.simpleName)
                    null
                }
                ensureActive()
                val tag = scopeDigest(listOf(scope, row.id, version)).take(10)
                Log.d("JournalMedia", "$tag sticker=$sticker ready=${result != null}")
                result?.also { images.put(key, it) }?.asImageBitmap()
            }
        }
}

// Dilate the alpha silhouette underneath the intact source. A transparent margin
// keeps the contact shadow and fine rays inside the final fit rectangle.
internal fun stickerBitmap(src: Bitmap, density: Float, pixels: Int): Bitmap? {
    if (!src.hasAlpha()) return null
    val line = IntArray(src.width)
    var left = src.width
    var right = -1
    var top = src.height
    var bottom = -1
    var solid = 0
    var edgeRun = 0
    for (y in 0 until src.height) {
        src.getPixels(line,0,src.width,0,y,src.width,1)
        var run = 0
        for (x in line.indices) {
            val a = line[x] ushr 24
            if (a > 4) {
                left = min(left,x)
                right = max(right,x)
                top = min(top,y)
                bottom = max(bottom,y)
            }
            if (a > 150) solid++
            if (a > 210 && (y == 0 || y == src.height-1)) edgeRun = max(edgeRun, ++run) else run = 0
        }
    }
    if (right <= left || bottom <= top || solid < 32 || edgeRun > src.width * .45f ||
        solid > (right-left+1)*(bottom-top+1)*.91f) return null
    val scale = min(1f, pixels.toFloat()/max(right-left+1,bottom-top+1))
    val w = ((right-left+1)*scale).roundToInt().coerceAtLeast(1)
    val h = ((bottom-top+1)*scale).roundToInt().coerceAtLeast(1)
    val dp = density * max(w,h) / pixels
    val pad = ceil(10*dp).toInt()
    val out = Bitmap.createBitmap(w+2*pad,h+2*pad,Bitmap.Config.ARGB_8888)
    val canvas = Canvas(out)
    val fish = Bitmap.createBitmap(w,h,Bitmap.Config.ARGB_8888)
    val paint = Paint(Paint.ANTI_ALIAS_FLAG or Paint.FILTER_BITMAP_FLAG)
    Canvas(fish).drawBitmap(src, Rect(left,top,right+1,bottom+1), Rect(0,0,w,h),paint)
    val alpha = fish.extractAlpha()
    paint.color = 0x50113A36
    paint.maskFilter = BlurMaskFilter(3f*dp, BlurMaskFilter.Blur.NORMAL)
    canvas.drawBitmap(alpha,pad.toFloat(),pad+3*dp,paint)
    paint.maskFilter = null
    paint.color = Color.WHITE
    for (i in 0 until 20) {
        val angle = i * Math.PI / 10
        canvas.drawBitmap(alpha,pad+2*dp*cos(angle).toFloat(),pad+2*dp*sin(angle).toFloat(),paint)
    }
    canvas.drawBitmap(fish,pad.toFloat(),pad.toFloat(),paint)
    return out
}
