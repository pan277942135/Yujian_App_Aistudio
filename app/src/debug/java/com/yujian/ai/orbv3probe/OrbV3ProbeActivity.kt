package com.yujian.ai.orbv3probe

import android.app.Activity
import android.graphics.BitmapFactory
import android.graphics.Color
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.view.Gravity
import android.view.ViewGroup
import android.widget.FrameLayout
import android.widget.ImageView
import android.widget.TextView
import com.yujian.ai.waterlight.orbv3.config.AIOrbConfig
import com.yujian.ai.waterlight.orbv3.config.OrbSceneMode
import com.yujian.ai.waterlight.orbv3.host.OrbV3GlHost
import com.yujian.ai.waterlight.orbv3.host.OrbV3TextureView
import java.io.File

/**
 * Debug-only probe for the migrated AI-Orb-Demo Tab3 ES3 runtime.
 *
 * Not part of the production navigation: it exists so GL environment facts, volume upload telemetry
 * and the actual rendered surface can be captured as device evidence without touching the
 * recognition flow. Launch with:
 *   adb shell am start -a com.yujian.ai.DEBUG_ORB_V3_PROBE
 */
class OrbV3ProbeActivity : Activity() {

    private lateinit var host: OrbV3GlHost
    private var composite: OrbV3TextureView? = null
    private lateinit var status: TextView
    private val handler = Handler(Looper.getMainLooper())
    private var tickCount = 0

    private val photoComposite: Boolean
        get() = intent?.getBooleanExtra(EXTRA_PHOTO_COMPOSITE, false) == true

    private val tick = object : Runnable {
        override fun run() {
            renderStatus()
            tickCount += 1
            if (tickCount % 4 == 0 && !photoComposite) {
                host.writeReceipt(File(getExternalFilesDir(null), "orbv3/gl_receipt.json"))
            }
            handler.postDelayed(this, 500L)
        }
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        val root = FrameLayout(this)
        if (photoComposite) {
            buildPhotoCompositeLayout(root)
        } else {
            buildOrbOnlyLayout(root)
        }
        setContentView(root)
    }

    private fun buildOrbOnlyLayout(root: FrameLayout) {
        host = OrbV3GlHost(
            this,
            if (intent?.getBooleanExtra(EXTRA_ORB_ONLY, false) == true) {
                OrbSceneMode.ORB_ONLY
            } else {
                OrbSceneMode.TASK_PERIMETER_DEMO
            },
        )
        root.addView(
            host,
            FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.MATCH_PARENT,
            ),
        )
        status = TextView(this).apply {
            setTextColor(Color.WHITE)
            textSize = 11f
            setBackgroundColor(Color.argb(140, 0, 0, 0))
            setPadding(16, 24, 16, 16)
        }
        root.addView(
            status,
            FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.WRAP_CONTENT,
                Gravity.TOP,
            ),
        )
    }

    /**
     * G06 evidence rig: a real fish photo occupies the full screen (exactly like the recognition
     * page's photo layer) and the ES3 Orb renders on top with premultiplied alpha. If alpha is wrong
     * the photo is replaced by a black/opaque rectangle and the screenshot proves it immediately.
     */
    private fun buildPhotoCompositeLayout(root: FrameLayout) {
        val photoPath = intent?.getStringExtra(EXTRA_PHOTO_PATH)
            ?: File(getExternalFilesDir(null), "orb_photo.jpg").absolutePath
        val decoded = BitmapFactory.decodeFile(photoPath)
        val photo = ImageView(this).apply {
            scaleType = ImageView.ScaleType.CENTER_CROP
            setBackgroundColor(Color.rgb(12, 20, 26))
            decoded?.let { setImageBitmap(it) }
        }
        root.addView(
            photo,
            FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.MATCH_PARENT,
            ),
        )
        composite = OrbV3TextureView(
            this,
            OrbSceneMode.ORB_ONLY,
            AIOrbConfig.Default.copy(compositeOverExternalPhoto = true),
        ).also { view ->
            root.addView(
                view,
                FrameLayout.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT,
                    ViewGroup.LayoutParams.MATCH_PARENT,
                ),
            )
            decoded?.let(view::submitPhoto)
        }
        status = TextView(this).apply {
            setTextColor(Color.WHITE)
            textSize = 11f
            setBackgroundColor(Color.argb(140, 0, 0, 0))
            setPadding(16, 24, 16, 16)
        }
        root.addView(
            status,
            FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.WRAP_CONTENT,
                Gravity.TOP,
            ),
        )
    }

    private fun renderStatus() {
        composite?.let { view -> renderCompositeStatus(view); return }
        val env = host.glEnvironment
        val t = host.latestTelemetry
        status.text = buildString {
            appendLine("ORB V3 PROBE  frames=${host.frameCount}  fps=${t.fps}")
            appendLine("GL_VENDOR     ${env.glVendor}")
            appendLine("GL_RENDERER   ${env.glRenderer}")
            appendLine("GL_VERSION    ${env.glVersion}")
            appendLine("GLSL          ${env.glslVersion}")
            appendLine("EGL           ${env.eglVersion}")
            appendLine("MAX_3D_TEX    ${env.max3dTextureSize}   MAX_2D ${env.maxTextureSize}")
            appendLine("SOFTWARE      ${env.isSoftwareRenderer}")
            appendLine("VOLUME        ${t.volumeLoadState} loaded=${t.volumeLoaded} ${t.volumeDimensions}")
            appendLine("DECODE/UPLOAD ${t.webpDecodeMs}ms / ${t.texture3dUploadMs}ms  gpu=${t.gpuVolumeMemoryMiB}MiB")
            val v = host.volume3dEvidence
            appendLine(
                "TEX3D id=${v.textureId} slices=${v.slicesFromUpload} " +
                    "bound=${v.bindingConfirmed} isTex=${v.isTexture} err=0x${v.glError.toString(16)}",
            )
            appendLine("VOLUME_STATUS ${t.volumeStatus}")
            appendLine("FRAME         p50=${t.frameMsP50}ms p95=${t.frameMsP95}ms core=${t.coreAngleDeg}deg")
        }
    }

    override fun onResume() {
        super.onResume()
        if (composite == null) host.onResume() else composite?.start()
        handler.post(tick)
    }

    override fun onPause() {
        handler.removeCallbacks(tick)
        if (composite == null) host.onPause() else composite?.stop()
        super.onPause()
    }

    override fun onDestroy() {
        composite?.release()
        super.onDestroy()
    }

    private fun renderCompositeStatus(view: OrbV3TextureView) {
        val t = view.latestTelemetry
        status.text = buildString {
            appendLine("ORB V3 PHOTO-COMPOSITE  drawn=${view.drawnFrames} frames=${view.frameCount}")
            appendLine("GL_VENDOR     ${view.glVendor}")
            appendLine("GL_RENDERER   ${view.glRenderer}")
            appendLine("GL_VERSION    ${view.glVersion}")
            appendLine("MAX_3D_TEX    ${view.max3dTextureSize}")
            appendLine("TEX3D id=${view.volumeTextureId}  eglErr=0x${view.lastEglError.toString(16)}")
            appendLine("VOLUME        ${t.volumeLoadState} ${t.volumeDimensions} gpu=${t.gpuVolumeMemoryMiB}MiB")
            appendLine("DECODE/UPLOAD ${t.webpDecodeMs}ms / ${t.texture3dUploadMs}ms")
            appendLine("FRAME         p50=${t.frameMsP50}ms p95=${t.frameMsP95}ms")
            appendLine("ALPHA_MODE    compositeOverExternalPhoto=true opaque=${view.isOpaque}")
        }
    }

    companion object {
        const val EXTRA_ORB_ONLY = "orb_only"
        const val EXTRA_PHOTO_COMPOSITE = "photo_composite"
        const val EXTRA_PHOTO_PATH = "photo_path"
        const val DEFAULT_PHOTO_PATH = "/sdcard/Download/orb_photo.jpg"
    }
}