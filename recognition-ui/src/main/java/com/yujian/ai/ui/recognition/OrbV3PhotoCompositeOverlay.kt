package com.yujian.ai.ui.recognition

import android.graphics.Bitmap
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalLifecycleOwner
import androidx.compose.ui.viewinterop.AndroidView
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import com.yujian.ai.waterlight.orbv3.config.AIOrbConfig
import com.yujian.ai.waterlight.orbv3.config.OrbSceneMode
import com.yujian.ai.waterlight.orbv3.config.QualityTier
import com.yujian.ai.waterlight.orbv3.host.OrbV3TextureView

/**
 * G06 production composite layer: the migrated Tab3 Orb V3 kernel rendered by its own OpenGL ES 3.0
 * context onto a transparent `TextureView`, stacked above the existing ES2 photo/perimeter overlay.
 *
 * Deliberately non-invasive:
 * - the production ES2 host (`WaterLightGlSupport`) is untouched;
 * - `RecognitionPerimeterShaderOverlay` keeps its shaders and texture bindings;
 * - nothing is shared across contexts, so the existing recognition rendering cannot regress.
 *
 * The photo is handed to the ES3 context as the glass shell's refraction source, so the Orb bends
 * the real fish photo instead of an empty transparent framebuffer.
 */
@Composable
internal fun OrbV3PhotoCompositeOverlay(
    bitmap: Bitmap?,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
    /**
     * False freezes the Orb on its last frame without releasing the ES3 context. Used while MagicTouch
     * inference is running so the recognition pipeline always gets the CPU first.
     */
    renderingActive: Boolean = true,
    /** Frame pacing in ms; raise it while inference runs to hand CPU back to MagicTouch. */
    frameIntervalMs: Long = 33L,
) {
    if (!enabled) return
    val lifecycle = LocalLifecycleOwner.current.lifecycle
    val holder = remember { arrayOfNulls<OrbV3TextureView>(1) }
    // LOW tier on purpose: the recognition device also has to run MagicTouch inference. A full-resolution
    // HIGH-tier volume raymarch starved the CPU and pushed the encoder past its 5s guard.
    val config = remember {
        AIOrbConfig.Default.copy(
            compositeOverExternalPhoto = true,
            quality = QualityTier.LOW,
        )
    }

    AndroidView(
        factory = { context ->
            OrbV3TextureView(context, OrbSceneMode.ORB_ONLY, config).also { view ->
                holder[0] = view
                view.frameIntervalMs = frameIntervalMs
            }
        },
        update = { view ->
            bitmap?.let(view::submitPhoto)
            view.frameIntervalMs = frameIntervalMs
            if (renderingActive) view.start() else view.stop()
        },
        onRelease = { view ->
            view.release()
            if (holder[0] === view) holder[0] = null
        },
        modifier = modifier,
    )

    DisposableEffect(lifecycle) {
        val observer = LifecycleEventObserver { _, event ->
            when (event) {
                Lifecycle.Event.ON_RESUME -> holder[0]?.start()
                Lifecycle.Event.ON_PAUSE -> holder[0]?.stop()
                else -> Unit
            }
        }
        lifecycle.addObserver(observer)
        onDispose { lifecycle.removeObserver(observer) }
    }
}