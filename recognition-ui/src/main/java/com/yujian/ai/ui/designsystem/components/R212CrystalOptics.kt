package com.yujian.ai.ui.designsystem.components

import android.os.SystemClock
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.State
import androidx.compose.runtime.produceState
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.PathFillType
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.clipPath
import androidx.compose.ui.graphics.drawscope.withTransform
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.IntSize
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.roundToInt
import kotlin.math.sin

/**
 * Single source of truth for the R21.2 V8 crystal capture button geometry,
 * continuous foreground highlight optics, and 540ms transition curves.
 *
 * Artwork contract (`r212_crystal.png`):
 * - 240x240 RGBA, SHA-256 cf3b45c06c49f6ded20fc26b1f715b869bcb66642017ec57a26d414dd65f7e45
 * - alpha > 128 visible bounds: x/y in [1, 238] (238px diameter)
 * - texture scale: 1.0 (legacy 1.19x compensation is removed)
 */
object R212CrystalSpec {
    const val ARTWORK_SIZE_PX = 240f
    const val VISIBLE_DIAMETER_PX = 238f
    const val VISIBLE_RATIO = VISIBLE_DIAMETER_PX / ARTWORK_SIZE_PX
    const val TEXTURE_SCALE = 1f

    // Standard 366x810 design window crystal anchor (center (183, 707), box 86)
    const val DESIGN_WINDOW_WIDTH = 366f
    const val DESIGN_WINDOW_HEIGHT = 810f
    const val DESIGN_CENTER_X = 183f
    const val DESIGN_CENTER_Y = 707f
    const val DESIGN_BOX_DIAMETER = 86f

    // Highlight optics coordinate frame (200x200 local glass coordinates)
    const val OPTICS_SIZE = 200f
    const val OPTICS_CENTER = 100f
    const val ANNULUS_INNER_R = 48f
    const val ANNULUS_OUTER_R = 97f
    const val SPARK_ORBIT_R = 90f
    const val SPARK_RADIUS = 8f
    const val SPARK_GAIN = 0.87f

    val SOFT_RADII = floatArrayOf(37f, 23f, 23f)
    val GLOW_COLOR_CORE = Color(255, 255, 244)
    val GLOW_COLOR_MID = Color(255, 247, 201)
    val GLOW_COLOR_EDGE = Color(255, 255, 234)
    val DAWN_SHADOW_COLOR = Color(0x80126A71)
    val TRANSITION_SHADOW_COLOR = Color(0x38147477)

    /** Shared design scale for standard portrait screens (366x810 basis). */
    fun standardDesignScale(width: Float, height: Float): Float =
        minOf(width / DESIGN_WINDOW_WIDTH, height / DESIGN_WINDOW_HEIGHT)

    /** Shared original-image box diameter D for a given window size. */
    fun standardBoxDiameter(width: Float, height: Float): Float =
        DESIGN_BOX_DIAMETER * standardDesignScale(width, height)

    /** Converts artwork box diameter D to visible sphere diameter (238/240). */
    fun visibleDiameter(boxDiameter: Float): Float = boxDiameter * VISIBLE_RATIO

    /** Converts visible sphere diameter back to artwork box diameter (240/238). */
    fun boxDiameterFromVisible(visibleDiameter: Float): Float = visibleDiameter / VISIBLE_RATIO

    /** Shared center C in window coordinates on the 366x810 design frame. */
    fun standardCenter(width: Float, height: Float): Offset {
        val s = standardDesignScale(width, height)
        val ox = (width - DESIGN_WINDOW_WIDTH * s) / 2f
        val oy = (height - DESIGN_WINDOW_HEIGHT * s) / 2f
        return Offset(ox + DESIGN_CENTER_X * s, oy + DESIGN_CENTER_Y * s)
    }

    /** Exact highlight sample at foreground monotonic time [timeSec] for group [index] in 0..2. */
    data class HighlightSample(
        val index: Int,
        val softX: Float,
        val softY: Float,
        val softRadius: Float,
        val softGain: Float,
        val sparkX: Float,
        val sparkY: Float,
        val sparkRadius: Float,
        val sparkGain: Float,
        val phaseRad: Float,
        val orbitRadius: Float,
    )

    fun sampleHighlight(timeSec: Float, index: Int, shine: Float = 1f): HighlightSample {
        val t = timeSec.toDouble()
        val speed = if (index == 0) 0.87 else -0.56
        val phase = t * speed + index * 2.58 + 0.44 * sin(0.95 * t)
        val rho = 84.0 + 6.0 * sin(1.45 * t + index)
        val softX = (OPTICS_CENTER + rho * cos(phase)).toFloat()
        val softY = (OPTICS_CENTER + rho * sin(phase)).toFloat()
        val softRadius = SOFT_RADII[index]
        val softGain = ((0.71 + 0.22 * cos(2.0 * t + index)) * shine).toFloat().coerceIn(0f, 1f)
        val sparkPhase = phase + 0.15
        val sparkX = (OPTICS_CENTER + SPARK_ORBIT_R * cos(sparkPhase)).toFloat()
        val sparkY = (OPTICS_CENTER + SPARK_ORBIT_R * sin(sparkPhase)).toFloat()
        val sparkGain = (SPARK_GAIN * shine).coerceIn(0f, 1f)
        return HighlightSample(
            index = index,
            softX = softX,
            softY = softY,
            softRadius = softRadius,
            softGain = softGain,
            sparkX = sparkX,
            sparkY = sparkY,
            sparkRadius = SPARK_RADIUS,
            sparkGain = sparkGain,
            phaseRad = phase.toFloat(),
            orbitRadius = rho.toFloat(),
        )
    }

    fun sampleAllHighlights(timeSec: Float, shine: Float = 1f): List<HighlightSample> =
        List(3) { sampleHighlight(timeSec, it, shine) }

    /** Exact smoothstep easing E(x) = clamp(x,0,1)^2 * (3 - 2*clamp(x,0,1)). */
    fun smoothstep(x: Float): Float {
        val c = x.coerceIn(0f, 1f)
        return c * c * (3f - 2f * c)
    }

    fun ease(ms: Float, from: Float, to: Float): Float =
        if (to <= from) (if (ms >= to) 1f else 0f) else smoothstep((ms - from) / (to - from))

    /** Home -> Camera 540ms hero scale curve (100% -> 120% at 120ms -> hold -> 100% at 540ms). */
    fun transitionScale(elapsedMs: Float): Float =
        1f + 0.20f * ease(elapsedMs, 0f, 120f) * (1f - ease(elapsedMs, 380f, 540f))

    /** Camera shutter press curve (100% -> 106% at 90ms -> 100% at 240ms). Never stacks with 120%. */
    fun cameraPressScale(elapsedMs: Float): Float =
        1f + 0.06f * ease(elapsedMs, 0f, 90f) * (1f - ease(elapsedMs, 90f, 240f))

    /** Home content alpha during 540ms Home -> Camera transition. */
    fun homeContentAlpha(elapsedMs: Float): Float = 1f - ease(elapsedMs, 120f, 300f)

    /** Camera screen alpha during 540ms Home -> Camera transition (105..299ms). */
    fun cameraContentAlpha(elapsedMs: Float): Float = ease(elapsedMs, 105f, 299f)

    /** Dawn lake plate alpha during 540ms Empty Home -> Camera transition (0.62..1.00 of 540ms). */
    fun lakePlateAlpha(elapsedMs: Float): Float =
        1f - smoothstep((elapsedMs / 540f - 0.62f) / 0.38f)

    /** Transition shadow offset Y (4 -> 12 scaled by D/86) and blur (6 -> 21). */
    fun transitionShadowOffsetY(scale: Float, boxDiameter: Float): Float {
        val k = ((scale - 1f) / 0.20f).coerceIn(0f, 1f)
        return (4f + 8f * k) * (boxDiameter / DESIGN_BOX_DIAMETER)
    }

    fun transitionShadowBlur(scale: Float, boxDiameter: Float): Float {
        val k = ((scale - 1f) / 0.20f).coerceIn(0f, 1f)
        return (6f + 15f * k) * (boxDiameter / DESIGN_BOX_DIAMETER)
    }

    /** Navigation wave opacity envelope on normalized progress p = m / 540. */
    fun waveAlpha(p: Float): Float = if (p <= 0f || p >= 1f) 0f else ((0.79f - p) / 0.22f).coerceIn(0f, 1f)
}

/**
 * Process-wide foreground monotonic clock for the crystal shutter highlights.
 * Switching screens never resets the highlight phase to zero, and backgrounded
 * duration is excluded from accumulation.
 */
object R212CrystalClock {
    private var pausedAtMs: Long? = null
    private var excludedMs: Long = 0L
    private var originMs: Long = -1L

    @Synchronized
    fun onVisibilityChanged(resumed: Boolean, nowMs: Long = SystemClock.uptimeMillis()) {
        if (originMs < 0L) originMs = nowMs
        if (!resumed && pausedAtMs == null) {
            pausedAtMs = nowMs
        } else if (resumed) {
            pausedAtMs?.let { paused ->
                excludedMs += (nowMs - paused).coerceAtLeast(0L)
                pausedAtMs = null
            }
        }
    }

    @Synchronized
    fun elapsedMillis(nowMs: Long = SystemClock.uptimeMillis()): Long {
        if (originMs < 0L) originMs = nowMs
        val effective = pausedAtMs ?: nowMs
        return (effective - originMs - excludedMs).coerceAtLeast(0L)
    }

    fun seconds(nowMs: Long = SystemClock.uptimeMillis()): Float =
        elapsedMillis(nowMs) / 1000f
}

/** Foreground-aware animation clock emitting monotonic seconds for DrawScope reads. */
@Composable
fun rememberR212CrystalTimeSec(motionEnabled: Boolean): State<Float> {
    val lifecycle = LocalLifecycleOwner.current.lifecycle
    DisposableEffect(lifecycle) {
        R212CrystalClock.onVisibilityChanged(lifecycle.currentState.isAtLeast(Lifecycle.State.RESUMED))
        val observer = LifecycleEventObserver { _, event ->
            when (event) {
                Lifecycle.Event.ON_RESUME -> R212CrystalClock.onVisibilityChanged(true)
                Lifecycle.Event.ON_PAUSE, Lifecycle.Event.ON_STOP -> R212CrystalClock.onVisibilityChanged(false)
                else -> Unit
            }
        }
        lifecycle.addObserver(observer)
        onDispose { lifecycle.removeObserver(observer) }
    }
    return produceState(initialValue = R212CrystalClock.seconds(), motionEnabled, lifecycle) {
        if (!motionEnabled) {
            value = R212CrystalClock.seconds()
            return@produceState
        }
        while (true) {
            withFrameNanos {
                if (lifecycle.currentState.isAtLeast(Lifecycle.State.RESUMED)) {
                    value = R212CrystalClock.seconds()
                }
            }
        }
    }
}

enum class R212CrystalShadowStyle {
    NONE,
    DAWN_LAKE,
    TRANSITION,
}

/**
 * Draws the 3 orbiting soft highlights and 3 pinpoint sparks inside the exact
 * even-odd annulus 48 <= r <= 97 (200x200 local glass coordinates).
 * The central warm-gold camera glyph (r < 48) is never veiled.
 */
fun DrawScope.drawR212CrystalHighlights(
    center: Offset,
    boxDiameter: Float,
    timeSec: Float,
    alpha: Float = 1f,
    shine: Float = 1f,
) {
    val effAlpha = alpha.coerceIn(0f, 1f)
    val effShine = shine.coerceIn(0f, 1f)
    if (effAlpha <= 0.004f || effShine <= 0.004f || boxDiameter <= 1f) return
    val scale = boxDiameter / R212CrystalSpec.OPTICS_SIZE
    val annulus = Path().apply {
        fillType = PathFillType.EvenOdd
        addOval(
            androidx.compose.ui.geometry.Rect(
                center = Offset(R212CrystalSpec.OPTICS_CENTER, R212CrystalSpec.OPTICS_CENTER),
                radius = R212CrystalSpec.ANNULUS_OUTER_R,
            ),
        )
        addOval(
            androidx.compose.ui.geometry.Rect(
                center = Offset(R212CrystalSpec.OPTICS_CENTER, R212CrystalSpec.OPTICS_CENTER),
                radius = R212CrystalSpec.ANNULUS_INNER_R,
            ),
        )
    }

    withTransform({
        translate(
            left = center.x - R212CrystalSpec.OPTICS_CENTER * scale,
            top = center.y - R212CrystalSpec.OPTICS_CENTER * scale,
        )
        scale(scaleX = scale, scaleY = scale, pivot = Offset.Zero)
    }) {
        clipPath(annulus) {
            for (i in 0 until 3) {
                val h = R212CrystalSpec.sampleHighlight(timeSec, i, effShine)
                drawGlint(Offset(h.softX, h.softY), h.softRadius, h.softGain * effAlpha)
                drawGlint(Offset(h.sparkX, h.sparkY), h.sparkRadius, h.sparkGain * effAlpha)
            }
        }
    }
}

private fun DrawScope.drawGlint(center: Offset, radius: Float, strength: Float) {
    if (strength <= 0.004f || radius <= 0.1f) return
    drawCircle(
        brush = Brush.radialGradient(
            colorStops = arrayOf(
                0f to R212CrystalSpec.GLOW_COLOR_CORE.copy(alpha = strength.coerceIn(0f, 1f)),
                0.3f to R212CrystalSpec.GLOW_COLOR_MID.copy(alpha = (strength * 0.42f).coerceIn(0f, 1f)),
                1f to R212CrystalSpec.GLOW_COLOR_EDGE.copy(alpha = 0f),
            ),
            center = center,
            radius = radius,
        ),
        radius = radius,
        center = center,
    )
}

/** Draws the frozen R21.2 crystal artwork (1.0 texture scale) plus optional shadow and inner highlights. */
fun DrawScope.drawR212CrystalShutter(
    image: ImageBitmap?,
    center: Offset,
    boxDiameter: Float,
    timeSec: Float,
    alpha: Float = 1f,
    shine: Float = 1f,
    shadowStyle: R212CrystalShadowStyle = R212CrystalShadowStyle.NONE,
    transitionScale: Float = 1f,
) {
    val effAlpha = alpha.coerceIn(0f, 1f)
    if (effAlpha <= 0.004f || boxDiameter <= 1f) return
    val half = boxDiameter * 0.5f

    when (shadowStyle) {
        R212CrystalShadowStyle.DAWN_LAKE -> {
            val unit = boxDiameter / R212CrystalSpec.DESIGN_BOX_DIAMETER
            val offsetY = 5f * unit
            val blur = 5f * unit
            val shadowR = half * R212CrystalSpec.VISIBLE_RATIO + blur
            drawCircle(
                brush = Brush.radialGradient(
                    colorStops = arrayOf(
                        0f to R212CrystalSpec.DAWN_SHADOW_COLOR.copy(alpha = 0.50f * effAlpha),
                        0.68f to R212CrystalSpec.DAWN_SHADOW_COLOR.copy(alpha = 0.24f * effAlpha),
                        1f to Color.Transparent,
                    ),
                    center = Offset(center.x, center.y + offsetY),
                    radius = shadowR,
                ),
                radius = shadowR,
                center = Offset(center.x, center.y + offsetY),
            )
        }
        R212CrystalShadowStyle.TRANSITION -> {
            val offsetY = R212CrystalSpec.transitionShadowOffsetY(transitionScale, boxDiameter)
            val blur = R212CrystalSpec.transitionShadowBlur(transitionScale, boxDiameter)
            val shadowR = half * R212CrystalSpec.VISIBLE_RATIO + blur
            drawCircle(
                brush = Brush.radialGradient(
                    colorStops = arrayOf(
                        0f to R212CrystalSpec.TRANSITION_SHADOW_COLOR.copy(alpha = 0.28f * effAlpha),
                        0.62f to R212CrystalSpec.TRANSITION_SHADOW_COLOR.copy(alpha = 0.14f * effAlpha),
                        1f to Color.Transparent,
                    ),
                    center = Offset(center.x, center.y + offsetY),
                    radius = shadowR,
                ),
                radius = shadowR,
                center = Offset(center.x, center.y + offsetY),
            )
        }
        R212CrystalShadowStyle.NONE -> Unit
    }

    if (image != null) {
        drawImage(
            image = image,
            srcOffset = IntOffset.Zero,
            srcSize = IntSize(image.width, image.height),
            dstOffset = IntOffset((center.x - half).roundToInt(), (center.y - half).roundToInt()),
            dstSize = IntSize(boxDiameter.roundToInt().coerceAtLeast(1), boxDiameter.roundToInt().coerceAtLeast(1)),
            alpha = effAlpha,
        )
    }
    drawR212CrystalHighlights(
        center = center,
        boxDiameter = boxDiameter,
        timeSec = timeSec,
        alpha = effAlpha,
        shine = shine,
    )
}
