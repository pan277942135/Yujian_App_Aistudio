package com.yujian.ai.ui.recorddetail

import android.app.Activity
import android.content.ContextWrapper
import android.view.WindowManager
import androidx.compose.animation.core.CubicBezierEasing
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.positionInWindow
import androidx.compose.ui.platform.LocalView
import com.yujian.ai.ui.recognition.v3.PhotoDisplayPlan
import kotlin.math.roundToInt

internal val DetailCurve = CubicBezierEasing(.21f, .76f, .19f, 1f)
internal val LocalDetailLayout = compositionLocalOf { DetailLayout(393f, 872f, 0f) }

/** All inputs and outputs are dp. The panel includes the navigation bar. */
internal class DetailLayout(width: Float, val height: Float, val nav: Float) {
    val scale = if (width > height) (height / 500f).coerceIn(.7f, 1f) else (width / 393f).coerceIn(.5f, 1.38f)
    private val v = (height / scale).roundToInt()
    val browse = (v - 516).coerceIn(245, 402) * scale
    val edit = (v - 499).coerceIn(233, 395) * scale
    val keypad = minOf(height * .65f, ((v * .284f).roundToInt() +
        (nav / scale - 10).coerceAtLeast(0f)).coerceIn(210f, 263f) * scale)
    val numeric = (v - keypad / scale - 298).coerceIn(202f, 326f) * scale

    fun hero(editing: Float, keys: Float, ime: Float, note: Boolean): Float {
        val regular = browse + (edit - browse) * editing
        val field = regular + (numeric - regular) * keys
        if (!note || ime <= nav) return field
        return minOf(field, ((height - ime) / scale - 229).coerceIn(149f, 263f) * scale)
    }
}

/** Reproject the authoritative source rectangle. All flip layers consume this same transform. */
internal fun PhotoDisplayPlan.forDetail(height: Float, top: Float, density: Float, canonical: Boolean): PhotoDisplayPlan {
    val width = heroRect.width
    val crop = if (canonical) sourceCropRect else Rect(0f, 0f, uprightWidthPx.toFloat(), uprightHeightPx.toFloat())
    val subject = protectedSubjectGeometry.normalizedEnvelope?.takeIf { protectedSubjectGeometry.isTrusted }
    val safe = subject?.let { Rect(it.left * uprightWidthPx, it.top * uprightHeightPx,
        it.right * uprightWidthPx, it.bottom * uprightHeightPx) }?.intersect(crop)?.takeUnless { it.isEmpty }
    val head = minOf(height * .46f, maxOf(top, 57f * density))
    val margin = minOf(height * .12f, 30f * density)
    val bounds = safe ?: crop
    val available = (height - head - margin).coerceAtLeast(1f)
    val zoom = minOf((height - head) / crop.height, width / bounds.width, available / bounds.height)
    val x = (width / 2 - crop.center.x * zoom).coerceIn(-bounds.left * zoom,
        maxOf(-bounds.left * zoom, width - bounds.right * zoom))
    val y = (height - crop.bottom * zoom).coerceIn(head - bounds.top * zoom,
        maxOf(head - bounds.top * zoom, height - margin - bounds.bottom * zoom))
    val image = Rect(x, y, x + uprightWidthPx * zoom, y + uprightHeightPx * zoom)
    val frame = Rect(0f, 0f, width, height)
    return copy(heroRect = frame, viewportHeightPx = height, imageDrawRect = image, waterSeamY = height,
        sourceToDisplayScale = zoom, sourceToDisplayOffset = image.topLeft,
        protectedSubjectEnvelopePx = Rect(x + bounds.left * zoom, y + bounds.top * zoom,
            x + bounds.right * zoom, y + bounds.bottom * zoom),
        sourceCropRect = crop, planId = "$planId-detail-$height-$zoom-$x-$y")
}

@Composable
internal fun DetailWindow() {
    val view = LocalView.current
    DisposableEffect(view) {
        val window = generateSequence(view.context) { (it as? ContextWrapper)?.baseContext }
            .filterIsInstance<Activity>().firstOrNull()?.window
        val previous = window?.attributes?.softInputMode ?: 0
        val mode = (previous and WindowManager.LayoutParams.SOFT_INPUT_MASK_ADJUST.inv()) or
            WindowManager.LayoutParams.SOFT_INPUT_ADJUST_NOTHING
        window?.setSoftInputMode(mode)
        val controller = window?.let { androidx.core.view.WindowCompat.getInsetsController(it, view) }
        val light = controller?.isAppearanceLightStatusBars
        controller?.isAppearanceLightStatusBars = false
        onDispose {
            if (window?.attributes?.softInputMode == mode) window.setSoftInputMode(previous)
            if (light != null) controller.isAppearanceLightStatusBars = light
        }
    }
}

internal fun Modifier.detailBounds(part: String): Modifier =
    if (!com.yujian.ai.BuildConfig.DEBUG) this else onGloballyPositioned {
        val p = it.positionInWindow()
        android.util.Log.d("DetailLayout", "$part ${p.x} ${p.y} ${it.size.width} ${it.size.height}")
    }
