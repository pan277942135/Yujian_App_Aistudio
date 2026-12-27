package com.yujian.ai.ui.home.aquaglass

import android.graphics.Bitmap
import android.graphics.Paint
import android.graphics.RuntimeShader
import androidx.annotation.RequiresApi

/**
 * Isolated API 33+ material shader wrapper so API 24-32 class verification of
 * [AquaGlassUnifiedMaterial] never encounters `android.graphics.RuntimeShader`.
 */
@RequiresApi(33)
internal object AquaGlassMaterialShaderFactory33 {
    fun createOrNull(sourceCode: String): AquaGlassMaterialProgram? = runCatching {
        AquaGlassMaterialProgram33(RuntimeShader(sourceCode))
    }.onFailure {
        android.util.Log.w("HomeR3", "Using Canvas glass", it)
    }.getOrNull()
}

@RequiresApi(33)
private class AquaGlassMaterialProgram33(
    private val shader: RuntimeShader,
) : AquaGlassMaterialProgram {
    override val paint: Paint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        this.shader = this@AquaGlassMaterialProgram33.shader
    }

    override fun prepare(
        fullResolution: Bitmap,
        lowFrequency: Bitmap?,
        geometry: AquaGlassCardGeometryPx,
        homeTint: FloatArray?,
    ): Boolean = runCatching {
        val photoHeight = if (homeTint == null) {
            geometry.height.toFloat()
        } else {
            geometry.panelTop.coerceAtLeast(1f)
        }
        shader.setInputShader("uUnder", AquaGlassRawBinding.linearBitmapShader(fullResolution))
        val blur = lowFrequency ?: fullResolution
        shader.setInputShader("uBlur", AquaGlassRawBinding.linearBitmapShader(blur))
        shader.setFloatUniform(
            "uUnderScale",
            fullResolution.width / geometry.width.toFloat(),
            fullResolution.height / photoHeight,
        )
        shader.setFloatUniform(
            "uBlurScale",
            blur.width / geometry.width.toFloat(),
            blur.height / photoHeight,
        )
        shader.setFloatUniform("uBlurMix", if (lowFrequency != null) 0.14f else 0f)
        shader.setFloatUniform("uSize", geometry.width.toFloat(), geometry.height.toFloat())
        shader.setFloatUniform("uRadius", geometry.radius)
        shader.setFloatUniform("uEdge", geometry.edge)
        shader.setFloatUniform("uPanelTop", geometry.panelTop)
        if (homeTint == null) {
            shader.setFloatUniform("uWaveAmp", geometry.waveAmplitude)
        } else {
            shader.setFloatUniform("uR3Water", homeTint[0], homeTint[1], homeTint[2])
        }
        shader.setFloatUniform("uPanelVisible", if (geometry.panelVisible) 1f else 0f)
        true
    }.getOrDefault(false)

    override fun setR3Light(light: HomeR3Motion.Light) {
        shader.setFloatUniform("uR3Light", light.x, light.y, light.power, light.lean)
    }
}
