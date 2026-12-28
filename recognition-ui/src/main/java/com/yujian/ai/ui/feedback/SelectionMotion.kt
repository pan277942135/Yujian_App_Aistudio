package com.yujian.ai.ui.feedback

import android.os.Build
import androidx.compose.animation.core.CubicBezierEasing
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.BlurEffect
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.unit.dp

private val curve = CubicBezierEasing(.2f,.76f,.21f,1f)
fun Modifier.rfRow(clock: PickClock?, index: Int) = if (clock == null || clock.replace) this else graphicsLayer {
    alpha = curve.transform(clock.row(index))
    translationY = 11.dp.toPx() * (1f - alpha)
}
fun Modifier.rfOutgoing(clock: PickClock?, sheet: Boolean) = if (clock == null) this else graphicsLayer {
    val fraction = curve.transform(if (sheet) clock.progress(0,170) else clock.progress(clock.intro,192))
    alpha = 1f - fraction
    translationY = (if (sheet) 30 else 10).dp.toPx() * fraction
}
fun Modifier.rfName(clock: PickClock?, origin: Offset?, anchor: Offset?) =
    if (clock == null || clock.showSheet) this else graphicsLayer {
        val p = clock.progress(clock.nameStart,415)
        val first = curve.transform((p/.76f).coerceAtMost(1f))
        val end = curve.transform(((p-.76f)/.24f).coerceIn(0f,1f))
        alpha = if (anchor == null && origin != null) 0f else .22f + first * .78f
        if (origin != null && anchor != null) {
            val shift = (origin - anchor) * (.89f * (1f-first))
            translationX = shift.x
            translationY = shift.y - 1.dp.toPx() * (first-end)
            scaleX = .46f + .56f*first - .02f*end
            scaleY = scaleX
            val radius = 3.dp.toPx() * (1f-first)
            if (Build.VERSION.SDK_INT >= 31 && radius > .01f) renderEffect = BlurEffect(radius,radius)
        }
    }
