package com.yujian.ai.ui.home.aquaglass

import android.graphics.RuntimeShader
import android.os.Build
import androidx.annotation.RequiresApi

/**
 * Isolated API 33+ factory for the fish water-film AGSL shader so [FishFilmRenderer]
 * can be loaded safely on API 24-32 without exposing `android.graphics.RuntimeShader`
 * in its class method descriptors.
 */
@RequiresApi(Build.VERSION_CODES.TIRAMISU)
internal object FishFilmShader33 {
    fun buildShaderOrNull(source: String): RuntimeShader? = runCatching {
        RuntimeShader(source)
    }.getOrNull()
}
