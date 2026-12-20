package com.yujian.ai.ui.recognition.v3

import android.content.Context
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.Rect
import android.graphics.RectF
import android.util.Log
import androidx.compose.ui.graphics.asAndroidBitmap
import com.yujian.ai.ui.recognition.realm.FishRealmPersistence
import com.yujian.ai.ui.recognition.realm.FishRealmRuntime
import java.io.File

/**
 * Builds the persisted B face (鱼境珍藏) for one saved catch.
 *
 * Bottom layer is the *locked* scene window, top layer is the real cutout the reveal used. No shutter,
 * no ink name, no confetti and no second species label: B is a still of the fish in its water, not a
 * poster of the animation. The composition is written once to app-private storage and the binding
 * (scene id + version + sha + crop) is stored next to it, so a later pool change cannot repaint it.
 */
object FishScanBFaceComposer {

    private const val TAG = "YujianV3Reveal"
    private const val TARGET_W = 1080
    private const val TARGET_H = 760
    private const val FISH_MARGIN = 0.05f

    fun composeAndBind(context: Context, catchId: String): String? {
        if (catchId.isBlank()) return null
        // §07: a clipped / unusable body keeps the original photo. Only a body the reveal trusted
        // may stand alone in the water, so the gate is read from the same integrity receipt.
        FishRealmRuntime.lastIntegrity?.let { integrity ->
            if (!integrity.allowsStandaloneBFace) {
                Log.i(
                    TAG,
                    "V32_SCENE_BFACE skip reason=BODY_${integrity.status} " +
                        "detail=${integrity.reason} catch=$catchId",
                )
                return null
            }
        }
        val locked = FishRealmRuntime.lastLocked ?: run {
            Log.i(TAG, "V32_SCENE_BFACE skip reason=NO_LOCKED_SCENE catch=$catchId")
            return null
        }
        val frame = FishScanResultHandoff.peek() ?: run {
            Log.i(TAG, "V32_SCENE_BFACE skip reason=NO_HANDOFF catch=$catchId")
            return null
        }
        return runCatching { compose(context, catchId, locked, frame) }.getOrElse { error ->
            Log.w(TAG, "V32_SCENE_BFACE failed catch=$catchId ${error.message}")
            FishRealmPersistence.markBFaceUnavailable(context, catchId, error.message.orEmpty())
            null
        }
    }

    private fun compose(
        context: Context,
        catchId: String,
        locked: FishRealmRuntime.LockedScene,
        frame: FishScanResultHandoff.Frame,
    ): String {
        val out = Bitmap.createBitmap(TARGET_W, TARGET_H, Bitmap.Config.ARGB_8888)
        val canvas = Canvas(out)
        val plateBitmap = locked.image.asAndroidBitmap()
        // Canvas wants an integer source rect, so the fractional crop is floored/ceiled to stay inside the asset.
        val crop = Rect(
            locked.crop.left.toInt().coerceAtLeast(0),
            locked.crop.top.toInt().coerceAtLeast(0),
            locked.crop.right.toInt().coerceAtMost(plateBitmap.width),
            locked.crop.bottom.toInt().coerceAtMost(plateBitmap.height),
        )
        canvas.drawBitmap(plateBitmap, crop, RectF(0f, 0f, TARGET_W.toFloat(), TARGET_H.toFloat()), Paint(Paint.FILTER_BITMAP_FLAG))
        // A calm water light so the plate reads as depth, never as a flat fill.
        val light = Paint().apply { color = 0x14FFFFFF }
        canvas.drawRect(0f, 0f, TARGET_W.toFloat(), TARGET_H * 0.22f, light)

        val cutW = frame.cutoutWidthPx.toFloat()
        val cutH = frame.cutoutHeightPx.toFloat()
        if (cutW > 0f && cutH > 0f) {
            val scale = minOf(TARGET_W / cutW, TARGET_H / cutH) * (1f - 2f * FISH_MARGIN)
            val dw = cutW * scale
            val dh = cutH * scale
            val dst = RectF(
                (TARGET_W - dw) / 2f,
                (TARGET_H - dh) / 2f - TARGET_H * 0.02f,
                (TARGET_W + dw) / 2f,
                (TARGET_H + dh) / 2f - TARGET_H * 0.02f,
            )
            canvas.drawBitmap(
                frame.cutout.asAndroidBitmap(),
                Rect(0, 0, cutW.toInt(), cutH.toInt()),
                dst,
                Paint(Paint.FILTER_BITMAP_FLAG),
            )
        }
        val file = FishRealmPersistence.bFaceFile(context, catchId)
        file.outputStream().use { stream -> out.compress(Bitmap.CompressFormat.PNG, 100, stream) }
        out.recycle()
        FishRealmPersistence.bind(
            context = context,
            catchId = catchId,
            binding = locked.binding,
            bFaceFile = file.absolutePath,
            attemptId = locked.attemptId,
        )
        Log.i(
            TAG,
            "V32_SCENE_BFACE catch=$catchId scene=${locked.scene.key} " +
                "file=${file.name} bytes=${file.length()} crop=${FishRealmRuntime.cropReceipt(locked)}",
        )
        return file.absolutePath
    }

    /** Local B face for the detail route, or null so the caller keeps the server/remote B face. */
    fun localBFaceUri(context: Context, catchId: String): String? =
        FishRealmPersistence.readBFacePath(context, catchId)?.let { path ->
            runCatching { "file://" + File(path).absolutePath }.getOrNull()
        }
}
