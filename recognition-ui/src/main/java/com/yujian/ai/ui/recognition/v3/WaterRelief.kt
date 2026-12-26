package com.yujian.ai.ui.recognition.v3

import android.graphics.Bitmap
import android.graphics.BitmapShader
import android.graphics.Matrix
import android.graphics.Paint
import android.graphics.RuntimeShader
import android.graphics.Shader
import android.os.Build
import android.util.Log
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.drawIntoCanvas
import androidx.compose.ui.graphics.nativeCanvas
import kotlin.math.cos
import kotlin.math.sin

/**
 * V1.1 §3.1 — the one water model shared by the crystal shutter and the ink name.
 *
 * A flat ring drawn twice is not water: the V1.0 path stroked two equal-width ellipses over a
 * static picture, so the bright and dark side never swapped and the scene under it never moved.
 * Here the real local scene is refracted through a signed height-derivative field:
 *
 *  - q = (xy − center) / (U × (1, sy)) is the perspective water plane (sy 0.45 shutter / 0.165 ink)
 *  - d = |q| / max(0.5, 1 + 0.00094 qy) with a low-frequency angular jitter
 *  - two swells half a period apart, each carrying slope, crest and trailing caustic terms
 *  - slope drives a real sampling offset into the scene; the same slope lights the sun-facing side
 *    and drops the back side into the teal trough
 *
 * API 33+ runs the authored AGSL verbatim (dev/WaterRelief.agsl). Below that, or if the runtime
 * shader cannot be built or drawn, [drawWaterReliefVector] keeps the crest/trough pair, the trailing
 * caustics and the contact shadow without the pixel-level displacement.
 */
internal object WaterRelief {

    private const val TAG = "YujianV3Reveal"

    /** Verbatim port of dev/WaterRelief.agsl (Android 33+). */
    private const val AGSL = """
uniform shader scene;
uniform float2 center;
uniform float unit;
uniform float ageMs;
uniform float gain;
uniform float inkMode;
float3 swell(float d, float p, float limit, float r0) {
    float r=r0+(limit-r0)*(1.0-pow(max(0.0,1.0-p),1.32));
    float u=(d-r)/(4.7+5.0*p);
    float v=u+1.44, z=u+2.65;
    float a=smoothstep(0.0,0.13,p)*(1.0-smoothstep(0.41,1.0,p));
    return a*float3(2.1*u*exp(-u*u)-1.13*v*exp(-v*v)+0.6*z*exp(-1.6*z*z),
        exp(-2.0*u*u)+0.54*exp(-3.0*z*z),
        exp(-9.0*(u+0.82)*(u+0.82))+0.45*exp(-13.0*(z+0.76)*(z+0.76)));
}
half4 main(float2 xy) {
    float sy=mix(0.45,0.165,inkMode);
    float2 q=(xy-center)/(unit*float2(1.0,sy));
    float len=length(q);
    float2 n=q/max(len,0.001);
    float d=len/max(0.5,1.0+0.00094*q.y);
    float limit=mix(202.0,199.0,inkMode);
    if (d>limit+10.0 || len<0.01 || gain<=0.0) return half4(0.0);
    float a=atan(q.y,q.x);
    float jitter=sin(5.0*a+0.022*d)+0.48*cos(11.0*a-0.036*d)+0.19*sin(23.0*a+0.09*d);
    d+=jitter*(0.4+d*0.011);
    float p=fract(ageMs/mix(1200.0,1000.0,inkMode));
    float r0=mix(43.0,29.0,inkMode);
    float falloff=clamp((limit-d)/25.0,0.0,1.0);
    float3 w=(swell(d,p,limit,r0)+swell(d,fract(p+0.5),limit,r0))*gain*falloff;
    float waveEnergy=clamp(abs(w.x)*1.35+w.y*0.95+w.z*0.95,0.0,1.0);
    float maskAlpha=smoothstep(0.0,0.08,waveEnergy)*falloff;
    if (maskAlpha<=0.003) return half4(0.0);
    float fleck=clamp(0.52+0.24*cos(3.0*a+1.0)+0.16*sin(7.0*a)+0.08*jitter+0.19*sin(0.19*d-ageMs*0.004+7.0*n.y),0.07,1.0);
    float h=dot(n,float2(0.72,-0.69))*w.x;
    float micro=sin((q.x+210.0)*0.57+sin(d*0.21)+ageMs*0.004)*sin(d*0.79+3.0*n.x-ageMs*0.003);
    float bright=(max(h,0.0)*(0.57+0.6*fleck)+w.y*0.32+w.z*0.49*fleck)*(0.75+0.34*micro)+pow(max(micro,0.0),4.0)*w.y*1.7+w.z*0.15;
    float shade=(max(-h,0.0)*0.57+abs(w.x)*0.19)*(0.90+0.27*micro);
    half4 src=scene.eval(xy+n*float2(1.0,sy)*unit*6.0*w.x);
    float3 rgb=mix(float3(src.rgb),float3(4.0,103.0,124.0)/255.0,shade*0.62);
    rgb=mix(rgb,float3(1.0),clamp(bright,0.0,1.0))+float3(max(h-0.36,0.0)*0.216*fleck);
    float outAlpha=clamp(maskAlpha*0.92,0.0,1.0);
    return half4(half3(clamp(rgb,0.0,1.0)*outAlpha),half(outAlpha));
}
"""

    /** Shutter: 43U→202U, period 1200ms, sy 0.45. Ink: 29U→199U, period 1000ms, sy 0.165. */
    data class Spec(
        val center: Offset,
        val unit: Float,
        val ageMs: Float,
        val gain: Float,
        val ink: Boolean,
    ) {
        val sy: Float get() = if (ink) 0.165f else 0.45f
        val limit: Float get() = if (ink) 199f else 202f

        /** Local window that must be re-rendered: the swell family plus the sampling margin. */
        fun window(extraShadow: Float, outOfBand: Float = 0f): Rect {
            val reach = (limit + 11f) * unit
            val halfH = reach * sy + extraShadow + unit * 7f
            return Rect(
                left = center.x - reach,
                top = center.y - halfH,
                right = center.x + reach,
                bottom = center.y + halfH * 1.25f + outOfBand,
            )
        }
    }

    @Volatile
    private var shader: RuntimeShader? = null

    @Volatile
    private var shaderBroken = false

    private val paint = Paint(Paint.ANTI_ALIAS_FLAG or Paint.FILTER_BITMAP_FLAG)

    val mode: String get() = if (shader() != null) "SHADER" else "VECTOR"

    fun warm() { shader() }

    private fun shader(): RuntimeShader? {
        if (shaderBroken || Build.VERSION.SDK_INT < 33) return null
        shader?.let { return it }
        return runCatching {
            RuntimeShader(AGSL).also {
                shader = it
                Log.i(TAG, "V32_WATER_RELIEF mode=SHADER runtimeShader=ready")
            }
        }.getOrElse { error ->
            shaderBroken = true
            Log.i(TAG, "V32_WATER_RELIEF mode=VECTOR reason=${error.javaClass.simpleName}")
            null
        }
    }

    /**
     * Draw the relief over [window], refracting [scene].
     *
     * The scale/offset map source-bitmap pixels onto canvas pixels exactly the way the caller drew
     * its own scene, so the displaced sample lands on the right texture instead of an arbitrary tile.
     */
    fun draw(
        scope: DrawScope,
        spec: Spec,
        scene: Bitmap?,
        window: Rect,
        sceneScaleX: Float,
        sceneScaleY: Float,
        sceneOffsetX: Float,
        sceneOffsetY: Float,
    ): Boolean {
        if (Build.VERSION.SDK_INT < 33 || shaderBroken) return false
        val rs = shader ?: return false
        if (scene == null || spec.gain <= 0f) return false
        val ok = runCatching {
            val bitmapShader = BitmapShader(scene, Shader.TileMode.CLAMP, Shader.TileMode.CLAMP).apply {
                setLocalMatrix(
                    Matrix().apply {
                        setScale(sceneScaleX, sceneScaleY)
                        postTranslate(sceneOffsetX, sceneOffsetY)
                    },
                )
            }
            rs.setInputShader("scene", bitmapShader)
            rs.setFloatUniform("center", spec.center.x, spec.center.y)
            rs.setFloatUniform("unit", spec.unit)
            rs.setFloatUniform("ageMs", spec.ageMs)
            rs.setFloatUniform("gain", spec.gain)
            rs.setFloatUniform("inkMode", if (spec.ink) 1f else 0f)
            paint.shader = rs
            scope.drawIntoCanvas { canvas ->
                canvas.nativeCanvas.drawRect(
                    window.left,
                    window.top,
                    window.right,
                    window.bottom,
                    paint,
                )
            }
        }.isSuccess
        if (!ok) {
            shaderBroken = true
            Log.i(TAG, "V32_WATER_RELIEF mode=VECTOR reason=DRAW_FAILED")
        }
        return ok
    }

    /** Test seam: forget the cached shader so a test can re-check the failure path. */
    fun resetForTest() {
        shader = null
        shaderBroken = false
    }
}

internal fun v32Smooth(a: Float, b: Float, x: Float): Float {
    if (b <= a) return if (x >= b) 1f else 0f
    val t = ((x - a) / (b - a)).coerceIn(0f, 1f)
    return t * t * (3f - 2f * t)
}

/**
 * Contract shadow under the glass: the button really sits in the water, so the near side is darker
 * before the ripple and the shadow must read at every phase (V1.1 §3.1).
 */
internal fun DrawScope.drawWaterContactShadow(center: Offset, radius: Float, alpha: Float) {
    if (alpha <= 0.01f) return
    drawOval(
        brush = Brush.radialGradient(
            listOf(
                Color(0xFF062E36).copy(alpha = 0.30f * alpha),
                Color(0xFF062E36).copy(alpha = 0.13f * alpha),
                Color.Transparent,
            ),
            center = Offset(center.x, center.y + radius * 1.06f),
            radius = radius * 1.55f,
        ),
        topLeft = Offset(center.x - radius * 1.5f, center.y + radius * 0.55f),
        size = Size(radius * 3f, radius * 1.05f),
    )
}

/**
 * Sun fleck inside the cut ring only: one warm white patch plus a weaker champagne streak, no
 * full-screen flash and no constant rotation (V1.1 §3.1 阳光).
 */
internal fun DrawScope.drawWaterSunFleck(center: Offset, radius: Float, activeMs: Float, alpha: Float) {
    if (alpha <= 0.01f) return
    val theta = -0.88f + 0.34f * sin(2f * Math.PI.toFloat() * activeMs / 1600f)
    val spot = Offset(center.x + radius * 0.9f * cos(theta), center.y + radius * 0.9f * sin(theta))
    drawOval(
        brush = Brush.radialGradient(
            listOf(Color.White.copy(alpha = 0.24f * alpha), Color.Transparent),
            center = spot,
            radius = radius * 0.95f,
        ),
        topLeft = Offset(spot.x - radius * 0.55f, spot.y - radius * 0.20f),
        size = Size(radius * 1.1f, radius * 0.42f),
    )
    drawOval(
        brush = Brush.radialGradient(
            listOf(V32Palette.goldBright.copy(alpha = 0.10f * alpha), Color.Transparent),
            center = spot,
            radius = radius * 0.6f,
        ),
        topLeft = Offset(spot.x - radius * 0.32f, spot.y + radius * 0.12f),
        size = Size(radius * 0.64f, radius * 0.22f),
    )
}

/**
 * Fallback relief (API < 33 or shader failure): the signed slope lights the sun side, the opposite
 * side drops to the trough colour, and two broken caustic arcs ride behind the crest. No pixel
 * displacement is claimed here — the receipt reports VECTOR.
 */
internal fun DrawScope.drawWaterReliefVector(spec: WaterRelief.Spec, window: Rect) {
    if (spec.gain <= 0f) return
    val sy = spec.sy
    val period = if (spec.ink) 1000f else 1200f
    val limit = spec.limit
    val u = spec.unit
    val r0 = if (spec.ink) 29f else 43f
    val samples = if (spec.ink) 72 else 96
    for (k in 0 until 2) {
        val p = ((spec.ageMs / period) + k * 0.5f) % 1f
        val env = spec.gain * v32Smooth(0f, 0.13f, p) * (1f - v32Smooth(0.41f, 1f, p))
        if (env <= 0.01f) continue
        val radius = (r0 + (limit - r0) * (1f - Math.pow(1.0 - p, 1.32).toFloat())) * u
        val width = (4.7f + 5f * p) * u
        val rectLeft = window.left
        val rectTop = window.top
        for (i in 0 until samples) {
            val angle = (i.toFloat() / samples.toFloat()) * 2f * Math.PI.toFloat()
            val px = spec.center.x + cos(angle) * radius
            val py = spec.center.y + sin(angle) * radius * sy
            if (px < rectLeft || px > window.right || py < rectTop || py > window.bottom) continue
            val sunSide = (0.72f * cos(angle) - 0.69f * sin(angle)) > 0f
            if (sunSide) {
                drawCircle(
                    color = Color.White.copy(alpha = env * 0.15f),
                    radius = width * 0.55f,
                    center = Offset(px, py),
                )
            } else {
                drawCircle(
                    color = Color(0xFF04677C).copy(alpha = env * 0.14f),
                    radius = width * 0.65f,
                    center = Offset(px, py + width * 0.22f),
                )
            }
        }
        for (i in 0 until samples / 2) {
            if (i % 3 != 0) continue
            val angle = (i.toFloat() / (samples / 2f)) * 2f * Math.PI.toFloat()
            val rr = radius + width * 2.1f
            val px = spec.center.x + cos(angle) * rr
            val py = spec.center.y + sin(angle) * rr * sy
            if (px < rectLeft || px > window.right || py < rectTop || py > window.bottom) continue
            drawCircle(
                color = V32Palette.waterLight.copy(alpha = env * 0.28f),
                radius = width * 0.22f,
                center = Offset(px, py),
            )
        }
    }
}
