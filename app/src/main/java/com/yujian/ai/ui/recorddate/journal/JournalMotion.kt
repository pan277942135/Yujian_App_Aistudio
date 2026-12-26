package com.yujian.ai.ui.recorddate.journal

import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.lerp

internal enum class Curve(val x1: Double, val y1: Double, val x2: Double, val y2: Double) {
    Paper(.43, .05, .18, 1.0), Soft(.19, .77, .17, 1.0), Print(.32, .02, .26, 1.0),
    Land(.22, .37, .28, 1.0), Lift(.29, .28, .35, 1.0), Return(.26, .32, .35, 1.0);

    fun at(t: Double): Float {
        if (t <= 0) return 0f
        if (t >= 1) return 1f
        fun coord(u: Double, p: Double, q: Double) =
            3 * (1-u) * u * ((1-u)*p + u*q) + u*u*u
        var lo = 0.0
        var hi = 1.0
        repeat(24) {
            val mid = (lo + hi) / 2
            if (coord(mid, x1, x2) < t) lo = mid else hi = mid
        }
        return coord((lo + hi) / 2, y1, y2).toFloat()
    }
}

internal data class Track(val delay: Int, val duration: Int, val curve: Curve = Curve.Soft) {
    operator fun invoke(ms: Int) = curve.at((ms - delay).toDouble() / duration)
}

internal enum class Scene { Open, Close, Switch, Detail, Back, Idle }

internal class Timeline(val scene: Scene, val lead: Int = 0) {
    val reverse = scene == Scene.Close || scene == Scene.Back
    val detail = scene == Scene.Detail || scene == Scene.Back
    val flight = when (scene) {
        Scene.Back -> Track(0, 470, Curve.Return)
        Scene.Detail -> Track(0, 555, Curve.Lift)
        Scene.Close -> Track(0, 460, Curve.Print)
        else -> Track(0, 565, Curve.Print)
    }
    val page = when (scene) {
        Scene.Back -> Track(26, 385, Curve.Paper)
        Scene.Detail -> Track(90, 390, Curve.Paper)
        Scene.Close -> Track(5, 380, Curve.Paper)
        else -> Track(42, 440, Curve.Paper)
    }
    val calendar = if (reverse) Track(20, 355, Curve.Paper) else Track(0, 479, Curve.Paper)
    val hero = if (reverse) Track(0, 162) else Track(297, 250)
    val press = if (detail) Track(470, 248) else Track(460, 295)
    val title = Track(250, 350)
    val rail = Track(260, 415)
    val top = Track(326, 210)
    val info = Track(301, 368)
    val dot = Track(0, 345)
    val week = Track(0, 315)
    val date = Track(0, 290)
    val outgoing = Track(0, 357, Curve.Paper)
    val incoming = Track(129, 390)

    fun start(i: Int): Int {
        val rank = when {
            i == lead -> 0
            i < lead -> i + 1
            else -> i
        }
        return (if (scene == Scene.Switch) 155 else 332) + minOf(rank * 76, 286)
    }

    fun landing(i: Int, overlay: Boolean, shadow: Boolean = false) =
        Track(start(i) + if (overlay) 164 else 0, 486, if (shadow) Curve.Soft else Curve.Land)
    fun note(i: Int) = Track(start(i) + 220, 270)
    fun duration(count: Int) = when (scene) {
        Scene.Detail -> 669
        Scene.Back -> 718
        Scene.Close -> 755
        Scene.Idle -> 0
        else -> if (count == 1) start(0) + 650 else startOfLast(count) + 490
    }
    private fun startOfLast(count: Int) = start(if (lead == count - 1) count - 2 else count - 1)
}

// The clock drives the same scene on every surface. Instrumentation can step the
// production drawing tree at specific times without changing the easing or layout.
internal fun interface JournalClock {
    suspend fun play(duration: Int, enabled: Boolean, update: (Int) -> Unit)
}
internal val LocalJournalClock = androidx.compose.runtime.staticCompositionLocalOf {
    JournalClock(::playFrames)
}

private suspend fun playFrames(duration: Int, enabled: Boolean, update: (Int) -> Unit) {
    if (enabled && duration > 0) {
        val start = withFrameNanos { it }
        var ms = 0
        do {
            update(ms)
            ms = withFrameNanos { ((it - start) / 1_000_000L).toInt() }
        } while (ms < duration)
    }
    update(duration)
}

internal fun mix(a: Float, b: Float, u: Float) = a + (b - a) * u

internal fun pulse(u: Float, detail: Boolean): Float {
    val a = if (detail) .36f else .30f
    val b = if (detail) .72f else .61f
    val low = if (detail) .975f else .89f
    val high = if (detail) 1.014f else 1.09f
    return when {
        u < a -> mix(1f, low, u / a)
        u < b -> mix(low, high, (u - a) / (b - a))
        else -> mix(high, 1f, (u - b) / (1 - b))
    }
}

internal data class Pose(val box: Rect, val angle: Float, val alpha: Float = 1f) {
    fun toward(end: Pose, u: Float) = Pose(
        lerp(box, end.box, u), mix(angle, end.angle, u), mix(alpha, end.alpha, u),
    )
}

private fun Rect.zoom(k: Float) = run {
    Rect(center.x - width*k/2, center.y - height*k/2, center.x + width*k/2, center.y + height*k/2)
}

internal fun Timeline.pose(source: Pose, target: Pose, peak: Boolean, ms: Int, density: Float): Pose {
    val a = source.box
    val b = target.box
    val u = if (reverse) 1f - flight(ms) else flight(ms)
    if (detail) {
        val k = .83f * minOf(b.width / a.width, b.height / a.height)
        val fit = a.zoom(k).translate(b.center - a.center).translate(0f, 8f * density)
        val lifted = Pose(a.zoom(1.1f).translate(0f, .05f*a.height - 25f*density), source.angle - 5f)
        return when {
            u < .24f -> source.toward(lifted, u / .24f)
            u < .8f -> lifted.toward(Pose(fit, 0f), (u - .24f) / .56f)
            else -> Pose(fit, 0f).toward(Pose(fit.zoom(1.04f), 0f, 0f), ((u - .8f) / .2f).coerceIn(0f, 1f))
        }
    }
    val x = (a.left + b.left) / 2 - .17f*b.width
    val y = (a.top + b.top) / 2 - .37f*b.height
    val middle = Pose(Rect(x, y, x + .88f*b.width, y + .88f*b.height), if (peak) 5f else -5f)
    val bounce = Pose(b.zoom(1.04f), 1.6f)
    return when {
        u < .47f -> source.toward(middle, u / .47f)
        u < .72f -> middle.toward(bounce, (u - .47f) / .25f)
        else -> bounce.toward(target.copy(alpha = 0f), ((u - .72f) / .28f).coerceIn(0f, 1f))
    }
}
