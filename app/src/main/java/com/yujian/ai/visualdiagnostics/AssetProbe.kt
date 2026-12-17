package com.yujian.ai.visualdiagnostics

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import org.json.JSONArray
import org.json.JSONObject
import java.io.File

data class BackgroundAssetSpec(
    val key: String,
    val role: String,
    val resId: Int,
)

/**
 * Decodes each frozen background asset independently of the production path and records
 * on-disk hash, raw dimensions, decoded config / color space and a coarse ARGB sample grid.
 * This proves decode-time facts only; GPU binding/sampling is recorded separately by the
 * production bridge because a successful decode does not prove a Shader sampled the texture.
 */
object AssetProbe {

    fun probeAll(
        context: Context,
        specs: List<BackgroundAssetSpec>,
        outDir: File,
        recorder: EventRecorder,
    ): JSONArray {
        outDir.mkdirs()
        val summary = JSONArray()
        specs.forEach { spec ->
            val json = probeOne(context, spec, recorder)
            File(outDir, "${spec.key}_info.json").writeText(json.toString(2), Charsets.UTF_8)
            summary.put(json)
        }
        File(outDir, "asset_integrity.json").writeText(
            JSONObject().put("assets", summary).toString(2),
            Charsets.UTF_8,
        )
        return summary
    }

    private fun probeOne(
        context: Context,
        spec: BackgroundAssetSpec,
        recorder: EventRecorder,
    ): JSONObject {
        val result = JSONObject().apply {
            put("key", spec.key)
            put("role", spec.role)
            put("resource_id", spec.resId)
        }
        val resources = context.resources
        runCatching {
            result.put("resource_entry", resources.getResourceEntryName(spec.resId))
            result.put("resource_type", resources.getResourceTypeName(spec.resId))
        }

        var rawSha: String? = null
        var rawBytes = 0L
        runCatching {
            context.resources.openRawResource(spec.resId).use { input ->
                val bytes = input.readBytes()
                rawBytes = bytes.size.toLong()
                rawSha = HashUtils.sha256(bytes)
            }
        }.onFailure {
            result.put("raw_read_status", DiagnosticStatus.FAIL.wire)
            result.put("raw_read_error", it.message)
            recorder.event(
                DiagnosticChannels.TEXTURE_BINDING, "ASSET_RAW_READ_FAILED",
                DiagnosticStatus.FAIL, "${spec.key}: ${it.message}",
            )
        }
        result.put("raw_bytes", rawBytes)
        result.put("file_sha256", rawSha ?: JSONObject.NULL)

        val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        runCatching {
            BitmapFactory.decodeResource(resources, spec.resId, bounds)
        }
        result.put("declared_width_px", if (bounds.outWidth > 0) bounds.outWidth else JSONObject.NULL)
        result.put("declared_height_px", if (bounds.outHeight > 0) bounds.outHeight else JSONObject.NULL)
        result.put("mime_type", bounds.outMimeType ?: JSONObject.NULL)

        var bitmap: Bitmap? = null
        runCatching {
            val opts = BitmapFactory.Options().apply {
                inScaled = false
                inPreferredConfig = Bitmap.Config.ARGB_8888
            }
            bitmap = BitmapFactory.decodeResource(resources, spec.resId, opts)
                ?: error("decodeResource returned null")
            val bmp = bitmap!!
            result.put("decode_status", DiagnosticStatus.PASS.wire)
            result.put("decoded_width_px", bmp.width)
            result.put("decoded_height_px", bmp.height)
            result.put("bitmap_config", bmp.config?.name ?: JSONObject.NULL)
            result.put("is_premultiplied", bmp.isPremultiplied)
            result.put("color_space", bitmapColorSpaceName(bmp) ?: JSONObject.NULL)
            result.put("has_alpha", bmp.hasAlpha())
            result.put("sample_grid", sampleGrid(bmp, GRID_COLS, GRID_ROWS))
            recorder.event(
                DiagnosticChannels.TEXTURE_BINDING, "ASSET_DECODED",
                DiagnosticStatus.PASS,
                "${spec.key} ${bmp.width}x${bmp.height} ${bmp.config} cs=${bitmapColorSpaceName(bmp)}",
                mapOf(
                    "key" to spec.key,
                    "width" to bmp.width,
                    "height" to bmp.height,
                    "config" to (bmp.config?.name ?: "null"),
                    "color_space" to (bitmapColorSpaceName(bmp) ?: "null"),
                ),
            )
        }.onFailure {
            result.put("decode_status", DiagnosticStatus.FAIL.wire)
            result.put("decode_error", it.javaClass.simpleName + ": " + it.message)
            recorder.event(
                DiagnosticChannels.TEXTURE_BINDING, "ASSET_DECODE_FAILED",
                DiagnosticStatus.FAIL, "${spec.key}: ${it.message}",
            )
        }
        bitmap?.recycle()
        return result
    }

    private fun sampleGrid(bitmap: Bitmap, cols: Int, rows: Int): JSONArray {
        val grid = JSONArray()
        for (row in 0 until rows) {
            val rowArr = JSONArray()
            val y = ((row + 0.5) / rows * bitmap.height).toInt()
                .coerceIn(0, bitmap.height - 1)
            for (col in 0 until cols) {
                val x = ((col + 0.5) / cols * bitmap.width).toInt()
                    .coerceIn(0, bitmap.width - 1)
                val pixel = bitmap.getPixel(x, y)
                rowArr.put(String.format("#%08X", pixel))
            }
            grid.put(rowArr)
        }
        return grid
    }

    private const val GRID_COLS = 6
    private const val GRID_ROWS = 12
}
