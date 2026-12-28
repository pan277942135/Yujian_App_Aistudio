package com.yujian.ai.ui.recognition.v3

import android.graphics.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.graphics.nativeCanvas
import com.yujian.ai.recognition.ui.BuildConfig
import kotlin.math.roundToInt

object PageMatte {
    val enabled get() = V131.available || (BuildConfig.DEBUG && BuildConfig.R262)
    internal fun retention(progress: Float): Float {
        val f = progress.coerceIn(0f, 1f)
        val a = f * f * (3f - 2f * f)
        return 1f - a * (.66f + .34f * a)
    }
}

/** Composite children before applying the stationary page-space transfer. No box protection. */
fun Modifier.pageMatte(
    master: RealmMaster?, viewportWidth: Float, viewportHeight: Float,
    front: () -> PhotoDisplayPlan?, localTime: () -> Float, pond:PondSession?=null,
): Modifier = if (!PageMatte.enabled) this else drawWithCache {
    val transfer = PageTransfer(size.width,size.height,viewportWidth,viewportHeight)
    onDrawWithContent {
        transfer.draw(drawContext.canvas.nativeCanvas,master,front,localTime,pond?.active==true) { drawContent() }
    }
}

/** Single page-space compositor for both live pages and deterministic bitmap rendering. */
class PageTransfer(private val w:Float, private val h:Float, viewportWidth:Float, viewportHeight:Float) {
    private val band = HeroEdgeBlendBand.resolve(w, h, viewportWidth, viewportHeight, true)
    private val end = (h - 1f).coerceAtLeast(1f)
    private val start = (h * band.fadeStartNorm).coerceIn(0f, end - 1f)
    private val fade = Paint().apply {
        shader = LinearGradient(0f, start, 0f, end, IntArray(65) {
            (255 * PageMatte.retention(it / 64f)).roundToInt() shl 24
        }, null, Shader.TileMode.CLAMP)
    }
    private val keep = Paint().apply { xfermode = PorterDuffXfermode(PorterDuff.Mode.DST_IN) }
    private val subject = Paint(Paint.FILTER_BITMAP_FLAG)
    fun draw(c: Canvas, master: RealmMaster?, front: () -> PhotoDisplayPlan?,
             localTime: () -> Float, hold:Boolean=false, drawContent: () -> Unit) {
        if (w <= 1f || h <= 1f) return
        val saved = c.saveLayer(0f, 0f, w, h, null)
        try {
            c.clipRect(0f, 0f, w, h)
            drawContent()
            c.saveLayer(0f, 0f, w, h, keep)
            c.drawRect(0f, 0f, w, h, fade)
            if (master != null) {
                val s = master.spec
                val t = localTime()
                val origin = front()?.takeIf {
                    kotlin.math.abs(it.heroRect.width - w) < 1.5f &&
                        kotlin.math.abs(it.heroRect.height - h) < 1.5f
                }?.toRealmPlan(s) ?: s.immersed(w, h)
                val rect = s.flip(w, h, t, 0f, origin,hold).map(s.fish)
                c.clipRect(0f, 0f, w, end)
                c.drawBitmap(master.subjectMask(t), null, RectF(rect.left, rect.top, rect.right, rect.bottom), subject)
            }
        } finally {
            c.restoreToCount(saved)
        }
    }
}
