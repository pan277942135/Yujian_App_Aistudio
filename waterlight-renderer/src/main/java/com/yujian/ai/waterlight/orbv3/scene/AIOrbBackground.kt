package com.yujian.ai.waterlight.orbv3.scene

import android.opengl.GLES30
import com.yujian.ai.waterlight.orbv3.config.AIOrbConfig
import com.yujian.ai.waterlight.orbv3.geometry.OrbGeometryBuilder
import com.yujian.ai.waterlight.orbv3.gl.CoreFluidShaders
import com.yujian.ai.waterlight.orbv3.gl.GlMesh
import com.yujian.ai.waterlight.orbv3.gl.GlShaderProgram

/**
 * Renders the independent deep emerald-teal space backdrop with atmospheric
 * depth gradients and sparse, soft warm olive-gold & emerald-teal background bokeh.
 */
class AIOrbBackground {
  private var program: GlShaderProgram? = null
  private var quad: GlMesh? = null

  fun init() {
    release()
    program = GlShaderProgram(
      CoreFluidShaders.BACKGROUND_VERT,
      CoreFluidShaders.BACKGROUND_FRAG,
      "AIOrbBackground",
    )
    quad = OrbGeometryBuilder.createFullscreenQuad()
  }

  fun draw(
    time: Float,
    width: Int,
    height: Int,
    parallaxX: Float,
    parallaxY: Float,
    hdrScale: Float,
    config: AIOrbConfig,
  ) {
    val prog = program ?: return
    val mesh = quad ?: return

    GLES30.glDisable(GLES30.GL_DEPTH_TEST)
    GLES30.glDepthMask(false)
    GLES30.glDisable(GLES30.GL_BLEND)

    prog.use()
    prog.setFloat("uTime", time)
    prog.setVec2("uResolution", width.toFloat(), height.toFloat())
    prog.setVec2("uParallax", parallaxX, parallaxY)
    prog.setFloat("uOverallIntensity", config.overallIntensity)
    prog.setFloat("uHdrScale", hdrScale)

    mesh.draw()
    GLES30.glDepthMask(true)
  }

  fun release() {
    program?.release()
    program = null
    quad?.release()
    quad = null
  }
}
