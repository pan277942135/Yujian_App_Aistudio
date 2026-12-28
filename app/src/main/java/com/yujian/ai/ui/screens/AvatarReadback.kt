package com.yujian.ai.ui.screens

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.net.Uri
import com.yujian.ai.auth.ApiException
import com.yujian.ai.catches.CatchRepository
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.net.HttpURLConnection
import java.net.URL

/** Compare a small RGB grid to allow for service resizing/re-encoding. Never send a token off-origin. */
internal suspend fun avatarReadback(context: Context, token: String, local: Uri, remote: String) =
    withContext(Dispatchers.IO) {
        val repository = CatchRepository()
        val service = URL(requireNotNull(repository.resolveUrl("/")))
        val target = URL(requireNotNull(repository.resolveUrl(remote)))
        val conn = target.openConnection() as HttpURLConnection
        conn.instanceFollowRedirects = false
        conn.useCaches = false
        conn.readTimeout = 15_000
        conn.connectTimeout = 12_000
        if (service.protocol == target.protocol && service.host == target.host && service.port == target.port) {
            conn.setRequestProperty("Authorization", "Bearer $token")
        } else require(target.protocol == "https")
        try {
            if (conn.responseCode != 200) throw ApiException(conn.responseCode, "暂时无法读取头像")
            fun sample(bitmap: Bitmap): IntArray {
                val small = Bitmap.createScaledBitmap(bitmap, 24, 24, true)
                val rgb = IntArray(24 * 24)
                small.getPixels(rgb, 0, 24, 0, 0, 24, 24)
                if (small !== bitmap) small.recycle()
                bitmap.recycle()
                return rgb
            }
            val server = sample(checkNotNull(conn.inputStream.use {
                BitmapFactory.decodeStream(it, null, BitmapFactory.Options().apply { inSampleSize = 4 })
            }))
            val pending = sample(checkNotNull(context.contentResolver.openInputStream(local)?.use {
                BitmapFactory.decodeStream(it, null, BitmapFactory.Options().apply { inSampleSize = 4 })
            }))
            server.indices.sumOf { i ->
                (0..2).sumOf { c ->
                    kotlin.math.abs(((server[i] ushr (8*c)) and 255) - ((pending[i] ushr (8*c)) and 255))
                }
            } <= server.size * 3 * 12
        } finally {
            conn.disconnect()
        }
    }
