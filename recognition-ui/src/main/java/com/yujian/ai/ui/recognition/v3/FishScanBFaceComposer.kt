package com.yujian.ai.ui.recognition.v3

import android.content.Context
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.Rect
import android.graphics.RectF
import android.util.Log
import androidx.compose.ui.graphics.asAndroidBitmap
import com.yujian.ai.ui.recognition.realm.FishRealmCropRect
import com.yujian.ai.ui.recognition.realm.FishRealmPersistence
import com.yujian.ai.ui.recognition.realm.FishRealmRuntime
import java.io.File
import java.io.FileOutputStream

/**
 * Builds the persisted B face (鱼境珍藏) and matching tight transparent cutout for one saved catch.
 *
 * V2.2 P0 fixes:
 * - Explicit integrity rejection: `null` integrity is now REJECTED (`BODY_INTEGRITY_MISSING`), never skipped.
 * - Per-attempt lookup (`lockedFor(attemptId)`, `integrityFor(attemptId)`, `peekForAttempt(attemptId)`)
 *   prevents concurrent/interleaved attempts from borrowing another fish's scene or cutout.
 * - Atomic temp-write + rename + SHA256 digest persisted with exact cutout destination pose.
 */
object FishScanBFaceComposer {

    private const val TAG = "YujianV3Reveal"
    const val TARGET_W = 1080
    const val TARGET_H = 760
    private const val FISH_MARGIN = 0.05f

    data class CompositionReceipt(
        val bFaceFilePath: String,
        val cutoutFilePath: String?,
        val bFaceSha256: String,
        val standaloneOk: Boolean,
        val sceneId: String,
        val sceneVersion: Int,
        val sceneSha256: String,
        val sceneCrop: FishRealmCropRect,
        val targetW: Int,
        val targetH: Int,
        val cutoutWidthPx: Int,
        val cutoutHeightPx: Int,
        val cutoutDstLeft: Float,
        val cutoutDstTop: Float,
        val cutoutDstRight: Float,
        val cutoutDstBottom: Float,
        val attemptId: String,
    )

    /** Backward-compatible entry point; prefer [composeAndBindForAttempt]. */
    fun composeAndBind(context: Context, catchId: String): String? {
        val lastAttempt = FishRealmRuntime.lastLocked?.attemptId
        return composeAndBindForAttempt(context, catchId, lastAttempt, FishScanResultHandoff.peekForAttempt(lastAttempt))
            ?.bFaceFilePath
    }

    /**
     * Composes and binds B face + transparent cutout strictly from the specified [attemptId].
     * Explicitly refuses null or non-standalone body integrity receipts.
     */
    fun composeAndBindForAttempt(
        context: Context,
        catchId: String,
        attemptId: String?,
        frameOverride: FishScanResultHandoff.Frame? = null,
    ): CompositionReceipt? {
        if (catchId.isBlank()) return null
        if (attemptId.isNullOrBlank()) {
            Log.i(TAG, "V32_SCENE_BFACE skip reason=ATTEMPT_MISSING catch=$catchId")
            return null
        }
        val integrity = FishRealmRuntime.integrityFor(attemptId)
        if (integrity == null) {
            Log.i(TAG, "V32_SCENE_BFACE skip reason=BODY_INTEGRITY_MISSING attempt=$attemptId catch=$catchId")
            return null
        }
        if (!integrity.allowsStandaloneBFace) {
            Log.i(
                TAG,
                "V32_SCENE_BFACE skip reason=BODY_${integrity.status} detail=${integrity.reason} catch=$catchId",
            )
            return null
        }
        val locked = FishRealmRuntime.lockedFor(attemptId) ?: run {
            Log.i(TAG, "V32_SCENE_BFACE skip reason=NO_LOCKED_SCENE attempt=$attemptId catch=$catchId")
            return null
        }
        val frame = frameOverride?.takeIf { it.attemptId == attemptId }
            ?: FishScanResultHandoff.peekForAttempt(attemptId)
            ?: run {
                Log.i(TAG, "V32_SCENE_BFACE skip reason=NO_HANDOFF attempt=$attemptId catch=$catchId")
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
    ): CompositionReceipt {
        val out = Bitmap.createBitmap(TARGET_W, TARGET_H, Bitmap.Config.ARGB_8888)
        val canvas = Canvas(out)
        val plateBitmap = locked.image.asAndroidBitmap()
        val crop = Rect(
            locked.crop.left.toInt().coerceAtLeast(0),
            locked.crop.top.toInt().coerceAtLeast(0),
            locked.crop.right.toInt().coerceAtMost(plateBitmap.width),
            locked.crop.bottom.toInt().coerceAtMost(plateBitmap.height),
        )
        canvas.drawBitmap(plateBitmap, crop, RectF(0f, 0f, TARGET_W.toFloat(), TARGET_H.toFloat()), Paint(Paint.FILTER_BITMAP_FLAG))

        val cutBitmap = frame.cutout.asAndroidBitmap()
        val cutW = frame.cutoutWidthPx.toFloat().coerceAtLeast(0f)
        val cutH = frame.cutoutHeightPx.toFloat().coerceAtLeast(0f)
        var dstRect = RectF(0f, 0f, 0f, 0f)
        if (cutW > 0f && cutH > 0f) {
            val scale = minOf(TARGET_W / cutW, TARGET_H / cutH) * (1f - 2f * FISH_MARGIN)
            val dw = cutW * scale
            val dh = cutH * scale
            dstRect = RectF(
                (TARGET_W - dw) / 2f,
                (TARGET_H - dh) / 2f - TARGET_H * 0.02f,
                (TARGET_W + dw) / 2f,
                (TARGET_H + dh) / 2f - TARGET_H * 0.02f,
            )
            val cx = dstRect.centerX()
            val cy = dstRect.centerY()
            val sunRadius = maxOf(dw, dh) * 0.90f
            val sunPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                shader = android.graphics.RadialGradient(
                    cx,
                    cy,
                    sunRadius.coerceAtLeast(1f),
                    intArrayOf(0x68FFF7D1, 0x289DF0EE, 0x00000000),
                    floatArrayOf(0f, 0.54f, 1f),
                    android.graphics.Shader.TileMode.CLAMP,
                )
            }
            canvas.drawCircle(cx, cy, sunRadius, sunPaint)

            val shadowW = dw * 0.70f
            val shadowH = (dh * 0.14f).coerceAtLeast(18f)
            val shadowCenterY = dstRect.bottom - dh * 0.04f
            val shadowPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                shader = android.graphics.RadialGradient(
                    cx,
                    shadowCenterY,
                    (shadowW * 0.5f).coerceAtLeast(1f),
                    intArrayOf(0x3E06232D, 0x1606232D, 0x00000000),
                    floatArrayOf(0f, 0.55f, 1f),
                    android.graphics.Shader.TileMode.CLAMP,
                )
            }
            canvas.save()
            canvas.scale(1f, shadowH / shadowW.coerceAtLeast(1f), cx, shadowCenterY)
            canvas.drawCircle(cx, shadowCenterY, shadowW * 0.5f, shadowPaint)
            canvas.restore()

            canvas.drawBitmap(
                cutBitmap,
                Rect(0, 0, cutW.toInt(), cutH.toInt()),
                dstRect,
                Paint(Paint.FILTER_BITMAP_FLAG or Paint.ANTI_ALIAS_FLAG),
            )
        }
        val surfaceVeil = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            shader = android.graphics.LinearGradient(
                0f,
                0f,
                0f,
                TARGET_H * 0.30f,
                intArrayOf(0x1CFFFFFF, 0x06DFFBF8, 0x00000000),
                floatArrayOf(0f, 0.55f, 1f),
                android.graphics.Shader.TileMode.CLAMP,
            )
        }
        canvas.drawRect(0f, 0f, TARGET_W.toFloat(), TARGET_H * 0.30f, surfaceVeil)

        val targetFile = FishRealmPersistence.bFaceFile(context, catchId)
        val bBytes = writeBitmapAtomically(out, targetFile)
        out.recycle()
        val bSha = FishVisualGeometrySnapshot.sha256Hex(bBytes)

        var cutoutPath: String? = null
        if (cutW > 0f && cutH > 0f && !cutBitmap.isRecycled) {
            val cutoutFile = FishRealmPersistence.cutoutFile(context, catchId)
            val savedCutout = runCatching {
                writeBitmapAtomically(cutBitmap, cutoutFile)
                cutoutFile.absolutePath
            }.getOrNull()
            cutoutPath = savedCutout
        }

        FishRealmPersistence.bind(
            context = context,
            catchId = catchId,
            binding = locked.binding,
            bFaceFile = targetFile.absolutePath,
            attemptId = locked.attemptId,
            cutoutFile = cutoutPath,
            standaloneOk = cutoutPath != null && dstRect.width() > 1f && dstRect.height() > 1f,
            bFaceSha256 = bSha,
            targetW = TARGET_W,
            targetH = TARGET_H,
            cutoutDstLeft = dstRect.left,
            cutoutDstTop = dstRect.top,
            cutoutDstRight = dstRect.right,
            cutoutDstBottom = dstRect.bottom,
        )
        Log.i(
            TAG,
            "V32_SCENE_BFACE catch=$catchId scene=${locked.scene.key} " +
                "file=${targetFile.name} bytes=${bBytes.size} cutout=${cutoutPath != null} " +
                "crop=${FishRealmRuntime.cropReceipt(locked)}",
        )
        return CompositionReceipt(
            bFaceFilePath = targetFile.absolutePath,
            cutoutFilePath = cutoutPath,
            bFaceSha256 = bSha,
            standaloneOk = cutoutPath != null && dstRect.width() > 1f && dstRect.height() > 1f,
            sceneId = locked.scene.id,
            sceneVersion = locked.scene.version,
            sceneSha256 = locked.scene.sha256,
            sceneCrop = locked.crop,
            targetW = TARGET_W,
            targetH = TARGET_H,
            cutoutWidthPx = frame.cutoutWidthPx,
            cutoutHeightPx = frame.cutoutHeightPx,
            cutoutDstLeft = dstRect.left,
            cutoutDstTop = dstRect.top,
            cutoutDstRight = dstRect.right,
            cutoutDstBottom = dstRect.bottom,
            attemptId = locked.attemptId,
        )
    }

    private fun writeBitmapAtomically(bitmap: Bitmap, dest: File): ByteArray {
        val baos = java.io.ByteArrayOutputStream()
        check(bitmap.compress(Bitmap.CompressFormat.PNG, 100, baos)) { "PNG compress failed" }
        val bytes = baos.toByteArray()
        val tmp = File(dest.parentFile, "${dest.name}.tmp")
        FileOutputStream(tmp).use { stream ->
            stream.write(bytes)
            stream.flush()
            stream.fd.sync()
        }
        if (dest.exists()) dest.delete()
        check(tmp.renameTo(dest)) { "Atomic rename failed for ${dest.name}" }
        return bytes
    }

    /** Local B face for the detail route, or null so the caller keeps the server/remote B face. */
    fun localBFaceUri(context: Context, catchId: String): String? =
        FishRealmPersistence.readBFacePath(context, catchId)?.let { path ->
            runCatching { "file://" + File(path).absolutePath }.getOrNull()
        }
}
