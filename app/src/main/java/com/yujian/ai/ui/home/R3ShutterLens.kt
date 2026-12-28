package com.yujian.ai.ui.home

import android.graphics.RuntimeShader
import android.os.Build
import android.util.Log
import androidx.annotation.RequiresApi
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.mutableStateMapOf
import com.yujian.ai.BuildConfig
import com.yujian.ai.ui.designsystem.motion.rememberYuJianReduceMotion
import com.yujian.ai.visualdiagnostics.findActivity
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.isSpecified
import androidx.compose.ui.graphics.RenderEffect
import androidx.compose.ui.graphics.asComposeRenderEffect
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.positionInWindow
import androidx.compose.ui.platform.LocalInspectionMode
import androidx.compose.ui.platform.LocalView
import com.yujian.ai.ui.home.R3ShutterPulse.Owner

// An outgoing water surface can be disposed before the incoming surface has measured.
// Only suppress R24 while a measured, attached layer in this window can render the lens.
// Opaque tokens retain neither the layer nor its Android View.
private val readyWindows = mutableStateMapOf<Any, Int>()
private val lensUnavailable = mutableStateOf(false)

private fun disableLens(cause: Throwable) {
    if (lensUnavailable.value) return
    lensUnavailable.value = true
    Log.w("R3ShutterLens", "Using original R24 water", cause)
}

private fun Offset.usableAnchor(): Boolean = isSpecified && x.isFinite() && y.isFinite()

/** Preflight before the tap. Home navigation and camera shutter share the 540ms refractive lens; gallery/model wait retain R24. */
@Composable
internal fun r3WaterOwner(allowCameraPress: Boolean = false): Owner {
    val view = LocalView.current
    val reduced = rememberYuJianReduceMotion()
    val disabled = remember(view) {
        BuildConfig.DEBUG && view.context.findActivity()?.intent?.let {
            it.getBooleanExtra("home_r3_no_shader", false) || it.getBooleanExtra("home_r3_no_lens", false)
        } == true
    }
    if (reduced || disabled || LocalInspectionMode.current || !view.isHardwareAccelerated ||
        Build.VERSION.SDK_INT < 33 || lensUnavailable.value
    ) return Owner.NONE
    val nav = CaptureNavigationTransition
    val cameraWaveOrigin = ShutterWaterWaveController.origin.value
    val cameraWaveState = ShutterWaterWaveController.state.value
    val cameraPressActive = allowCameraPress && !nav.active.value && !ShutterWaterWaveController.waitingMode.value &&
        cameraWaveOrigin == ShutterWaterWaveOrigin.CAMERA_SHUTTER &&
        cameraWaveState != ShutterWaterWaveState.IDLE
    val validAnchor = if (cameraPressActive) {
        com.yujian.ai.ui.recognition.v3.SharedShutterAnchor.active ||
            (nav.cameraCenter.value.usableAnchor() && nav.cameraDiameterDp.value.let { it.isFinite() && it > 1f })
    } else {
        nav.homeCenter.usableAnchor() && nav.homeDiameterDp.let { it.isFinite() && it > 1f }
    }
    return R3ShutterPulse.resolve(
        enabled = Lens33.supported && System.identityHashCode(view) in readyWindows.values,
        navigationActive = nav.active.value,
        fromEmpty = nav.fromEmptyHome.value,
        cameraPress = cameraPressActive,
        validAnchor = validAnchor,
    )
}

/** Apply only to the drawn water canvas, outside the preview, labels, cards and crystal. */
@Composable
internal fun Modifier.r3ShutterLens(owner: Owner, cameraPage: Boolean = false): Modifier {
    if (Build.VERSION.SDK_INT < 33) return this
    val view = LocalView.current
    val window = System.identityHashCode(view)
    val token = remember(view) { Any() }
    val origin = remember(view) { mutableStateOf(Offset.Unspecified) }
    DisposableEffect(token) {
        onDispose { readyWindows.remove(token) }
    }
    val measured = onGloballyPositioned { coords ->
        val local = coords.positionInWindow()
        origin.value = local
        if (local.usableAnchor() && coords.size.width > 1 && coords.size.height > 1) {
            readyWindows[token] = window
        } else {
            readyWindows.remove(token)
        }
    }
    if (owner == Owner.NONE) return measured
    val trace = remember(view) { BuildConfig.DEBUG && Log.isLoggable("YJShutterR3", Log.DEBUG) }
    val isCameraPress = owner == Owner.CAMERA
    return measured.graphicsLayer {
        val nav = CaptureNavigationTransition
        val elapsed = if (isCameraPress) {
            ShutterWaterWaveController.elapsedMs.longValue
        } else {
            nav.position.value
        }
        val local = origin.value
        val geo = if (isCameraPress) {
            val shared = com.yujian.ai.ui.recognition.v3.SharedShutterAnchor
            val anchor = nav.cameraCenter.value
            val diaDp = nav.cameraDiameterDp.value
            when {
                shared.active && shared.opticalDiameterPx > 1f && size.width > 1f && size.height > 1f ->
                    R3ShutterPulse.Geometry(
                        x = size.width * shared.centerNormX,
                        y = size.height * shared.centerNormY,
                        radius = shared.opticalDiameterPx * 0.5f,
                    )
                anchor.usableAnchor() && local.usableAnchor() ->
                    R3ShutterPulse.geometry(anchor.x, anchor.y, local.x, local.y, diaDp, density)
                else -> null
            }
        } else {
            val anchor = nav.homeCenter
            if (anchor.usableAnchor() && local.usableAnchor()) {
                R3ShutterPulse.geometry(anchor.x, anchor.y, local.x, local.y, nav.homeDiameterDp, density)
            } else null
        }
        renderEffect = if (elapsed !in 1L..539L || geo == null || size.width <= 1f || size.height <= 1f) {
            null
        } else {
            try {
                val pulse = R3ShutterPulse.sample(elapsed, camera = isCameraPress)
                Lens33.effect(
                    cameraPage, Offset(geo.x, geo.y), geo.radius, size.width, size.height, pulse,
                ).also {
                    if (trace) Log.d("YJShutterR3",
                        "session=${nav.sessionId} owner=$owner cameraLayer=$cameraPage t=$elapsed " +
                            "origin=${local.x},${local.y} " +
                            "lens=${geo.x},${geo.y},${geo.radius} " +
                            "fronts=${pulse.first},${pulse.firstGain},${pulse.echo},${pulse.echoGain}")
                }
            } catch (failure: RuntimeException) {
                view.post { disableLens(failure) }
                null
            }
        }
    }
}

@RequiresApi(33)
private object Lens33 {
    private const val SOURCE = """
uniform shader water;
uniform float2 centerPx;
uniform float2 extentPx;
uniform float radiusPx;
uniform float4 crests;

float fall(float x) { return exp2(-1.442695 * x * x); }

// x = radial ray shift, y = diffuse loss, z = transmitted light, w = specular.
float4 band(float d, float edge, float gain, float lit, float glint) {
    float s = d - edge;
    if (s < -1.83 || s > 0.62 || gain <= 0.0) return float4(0.0);
    float lens = fall((s + 0.38) * 1.82);
    float lip = fall((s - 0.057) * 6.8);
    float outer = fall((s - 0.138) * 4.9);
    float rim = fall((s + 0.012) * 54.0);
    float thin = fall((s - 0.009) * 45.0);
    float focus = fall((s + 0.143) * 6.6);
    float shift = (0.168 * lens - 0.026 * outer - 0.068 * lip);
    float shade = (0.074 + 0.083 * lit) * lens + (0.075 - 0.034 * lit) * lip
        + (0.060 + 0.198 * (1.0 - lit)) * thin;
    float face = 0.024 * outer + (0.036 + 0.095 * lit) * focus;
    float shine = rim * (0.065 + 0.26 * lit * lit + 0.38 * glint) + 0.116 * glint * focus;
    return gain * float4(shift, shade, face, shine);
}

half4 main(float2 xy) {
    float2 v = (xy - centerPx) / radiusPx;
    float r = length(v);
    if (r < 1.0 || r > 5.88 || v.y < -2.84) return water.eval(xy);
    float2 n = v / r;
    float inc = dot(n, float2(0.62, -0.7846));
    float lit = 0.5 + 0.5 * inc;
    float glint = fall((inc - 1.0) * 19.0) + 0.25 * fall((inc + 1.0) * 13.0);
    float k = 0.5 * (crests.x + crests.z);
    float twist = 0.010 * sin(4.2*n.x + 2.3*n.y + k)
        + 0.005 * sin(6.0*n.y - 8.1*n.x - 1.45*k);
    float d = r + (r - 1.0) * (0.038 * n.y * n.y + twist);
    float4 m = band(d, crests.x, crests.y, lit, glint)
        + band(d, crests.z, crests.w, lit, glint);
    float mask = smoothstep(1.006, 1.17, r) * smoothstep(-2.84, -2.14, v.y);
    m *= mask;
    if (m.y <= 0.00001) return water.eval(xy);
    float srcR = max(1.0, r + m.x);
    float2 uv = clamp(centerPx + radiusPx * n * srcR, float2(0.5), extentPx - 0.5);
    float4 pix = float4(water.eval(uv));
    float3 sky = mix(float3(0.86,0.997,1.0), float3(1.0,0.972,0.78), lit*lit);
    float3 rgb = pix.rgb * (1.0 - m.y * float3(1.36,0.81,0.64))
        + pix.a * (m.z * float3(0.92,0.97,0.96) + m.w * sky);
    return half4(clamp(rgb, float3(0.0), float3(pix.a)), pix.a);
}
"""
    private val shaders = try {
        List(2) {
            RuntimeShader(SOURCE).also { shader ->
                shader.setFloatUniform("centerPx", 1f, 1f)
                shader.setFloatUniform("extentPx", 2f, 2f)
                shader.setFloatUniform("radiusPx", 1f)
                shader.setFloatUniform("crests", 1f, 0f, 1f, 0f)
                android.graphics.RenderEffect.createRuntimeShaderEffect(shader, "water")
            }
        }
    } catch (failure: RuntimeException) {
        Log.w("R3ShutterLens", "Shader preflight failed. Keeping R24", failure)
        emptyList()
    }
    val supported: Boolean get() = shaders.size == 2

    fun effect(
        cameraPage: Boolean,
        center: Offset,
        radius: Float,
        width: Float,
        height: Float,
        pulse: R3ShutterPulse.Fronts,
    ): RenderEffect {
        val shader = shaders[if (cameraPage) 1 else 0]
        shader.setFloatUniform("centerPx", center.x, center.y)
        shader.setFloatUniform("extentPx", width, height)
        shader.setFloatUniform("radiusPx", radius)
        shader.setFloatUniform("crests", pulse.first, pulse.firstGain, pulse.echo, pulse.echoGain)
        // RuntimeShader uniforms are copied when Android records this native effect.
        return android.graphics.RenderEffect.createRuntimeShaderEffect(shader, "water").asComposeRenderEffect()
    }
}
