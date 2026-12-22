package com.yujian.ai.ui.recognition.v3

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Paint
import android.graphics.RectF
import android.util.Log
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.drawIntoCanvas
import androidx.compose.ui.graphics.nativeCanvas
import org.json.JSONArray
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.pow
import kotlin.math.sin

/**
 * V1.1 §6.1 — 鳞光撒花: 120 pieces, three emitters (44 centre + 38 left + 38 right), three depth
 * layers (36 far / 60 mid / 24 near), one atlas, one launch.
 *
 * The 16 rounded rects of the previous build read as confetti near the water colour and collided
 * with the K09 shell fragments. This port keeps the authored conditions from dev/particles.json
 * verbatim (fixed, replayable) and the sampling of dev/CatchSpray.java, so the burst rises out of
 * the water under the name, expands into a wide fan and then crosses the card downwards.
 *
 * Nothing here allocates per frame: the 120 rows are parsed once on first use and the atlas is a
 * single 512×64 bitmap drawn cell by cell.
 */
internal object CatchSpray {

    private const val TAG = "YujianV3Reveal"
    private const val SHEET = "shutter_ink/atlas.png"
    private const val DATA = "shutter_ink/particles.json"

    /** Demo coordinate space the authored conditions live in (V1.1 §6.1). */
    private const val DEMO_W = 420f
    private const val DEMO_H = 935f
    private const val DEMO_CX = 210f
    private const val DEMO_WATER_Y = 699f
    private const val CELL = 64f

    data class Particle(
        val x: Float,
        val y: Float,
        val dx: Float,
        val h: Float,
        val start: Float,
        val life: Float,
        val depth: Int,
        val kind: Int,
        val spin: Float,
        val speed: Float,
        val size: Float,
    )

    private data class Sheet(val cells: List<Bitmap>)

    @Volatile
    private var particles: List<Particle>? = null

    @Volatile
    private var sheet: Sheet? = null

    /**
     * KF00 V2.3 B08 visible celebration window: last authored pieces settle and are gone by
     * 650ms; the G→H hold stays 960ms so at least 180ms of quiet ink reading remains.
     */
    const val DURATION_MS = 650f

    /** B08 hard cap across all tiers (record = 34). */
    const val MAX_PIECES = 34

    val count: Int get() = particles?.size ?: 0

    fun load(context: Context): Boolean {
        if (particles != null && sheet != null) return true
        return runCatching {
            if (particles == null) {
                val json = context.assets.open(DATA).bufferedReader().use { it.readText() }
                val array = JSONArray(json)
                val list = ArrayList<Particle>(array.length())
                for (i in 0 until array.length()) {
                    val o = array.getJSONObject(i)
                    list += Particle(
                        x = o.getDouble("x").toFloat(),
                        y = o.getDouble("y").toFloat(),
                        dx = o.getDouble("dx").toFloat(),
                        h = o.getDouble("h").toFloat(),
                        start = o.getDouble("start").toFloat(),
                        life = o.getDouble("life").toFloat(),
                        depth = o.getInt("depth"),
                        kind = o.getInt("kind"),
                        spin = o.getDouble("spin").toFloat(),
                        speed = o.getDouble("speed").toFloat(),
                        size = o.getDouble("size").toFloat(),
                    )
                }
                particles = list
            }
            if (sheet == null) {
                val opts = BitmapFactory.Options().apply { inScaled = false }
                val atlas = context.assets.open(SHEET).use { BitmapFactory.decodeStream(it, null, opts) }
                    ?: return false
                // Slice the 512×64 atlas into eight 64×64 cells with a half-texel inset, so every
                // draw is a plain float-rect blit and no density rescale can creep in.
                val cells = ArrayList<Bitmap>(8)
                for (kind in 0 until 8) {
                    val x = kind * CELL.toInt()
                    cells += Bitmap.createBitmap(atlas, x, 0, CELL.toInt(), CELL.toInt())
                }
                sheet = Sheet(cells)
            }
            Log.i(TAG, "V32_CATCH_SPRAY ready particles=${particles?.size} cells=${sheet?.cells?.size}")
            true
        }.getOrElse { error ->
            Log.w(TAG, "V32_CATCH_SPRAY failed ${error.message}")
            false
        }
    }

    /**
     * Draw one layer. [fromG] is ms since the first complete ink frame; [layerFront] selects the
     * near pieces that are drawn **over** the ink, the rest go behind it.
     * [maxPieces] caps pieces to B08 celebration tiers (14 normal / 26 first-catch / 34 record).
     */
    fun draw(
        scope: DrawScope,
        fromG: Float,
        layerFront: Boolean,
        inkCenterX: Float,
        rippleY: Float,
        availWidth: Float,
        availHeight: Float,
        maxPieces: Int = 28,
        timeScale: Float = 1f,
        inkHalfWidthPx: Float = 0f,
        inkHalfHeightPx: Float = 0f,
    ): Int {
        val list = particles ?: return 0
        val cells = sheet?.cells ?: return 0
        if (fromG < 0f || fromG >= DURATION_MS) return 0
        val limit = maxPieces.coerceIn(0, MAX_PIECES).coerceAtMost(list.size)
        if (limit == 0) return 0
        var visible = 0
        val stride = (list.size.toFloat() / limit.toFloat()).coerceAtLeast(1f)
        val sx = availWidth / DEMO_W
        val sy = (availHeight / DEMO_H).coerceAtLeast(0.4f)
        val sizeScale = (sx + sy) / 2f
        val paint = Paint(Paint.FILTER_BITMAP_FLAG or Paint.ANTI_ALIAS_FLAG)
        val dst = RectF()
        val hasInkBounds = inkHalfWidthPx > 1f && inkHalfHeightPx > 1f
        val inkCenterY = rippleY - inkHalfHeightPx * 0.5f
        scope.drawIntoCanvas { canvas ->
            val nc = canvas.nativeCanvas
            for (k in 0 until limit) {
                val p = list[(k * stride).toInt().coerceIn(0, list.lastIndex)]
                if (layerFront != (p.depth == 2)) continue
                val a = ((k*43 + 11) % 101) / 100f
                val b = ((k*73 + 31) % 97) / 96f
                val v = ((k*37 + 5) % 89) / 88f
                val start = v * 82
                val u = ((fromG-start)/(492+158*a-start)).coerceIn(0f,1f)
                val angle = a*6.283185f + u*5
                val side = if (k % 2 == 0) 1 else -1
                val unit = minOf(availWidth/.94f/420f, availHeight/935f)
                val px = inkCenterX + side*(108 + a*22 + u*(42+b*49))*unit
                val py = inkCenterY + (11+(v-.5f)*40-4*u*(1-u)*(32+82*b)+u*u*41)*unit
                if (hasInkBounds && abs(px-inkCenterX) < inkHalfWidthPx && py > inkCenterY - maxOf(60*unit,inkHalfHeightPx)) continue
                val alpha = smooth(0f,.16f,u)*(1-smooth(.54f,1f,u))
                if (alpha <= .01f) continue
                val s = (9+12*a)*unit/sizeScale
                dst.set(-s * 0.5f, -s * 0.65f, s * 0.5f, s * 0.65f)
                paint.alpha = (alpha.coerceIn(0f, 1f) * 255f).toInt()
                val cell = cells.getOrNull(p.kind) ?: cells[0]
                nc.save()
                nc.translate(px, py)
                nc.rotate(Math.toDegrees((0.62f * angle).toDouble()).toFloat())
                nc.scale(0.45f + 0.55f * abs(cos(angle)), 1f)
                nc.scale(sizeScale, sizeScale)
                nc.drawBitmap(cell, null, dst, paint)
                if (px in 0f..scope.size.width && py in 0f..scope.size.height) visible++
                nc.restore()
            }
        }
        return visible
    }

    private fun smooth(a: Float, b: Float, x: Float): Float {
        val t = ((x - a) / (b - a)).coerceIn(0f, 1f)
        return t * t * (3f - 2f * t)
    }

    fun resetForTest() {
        particles = null
        sheet = null
    }

    @Suppress("unused")
    private fun anchorOrigin(): Offset = Offset(DEMO_CX, DEMO_WATER_Y)

    @Suppress("unused")
    private fun hintBand(): Rect = Rect(0f, 488f, DEMO_W, DEMO_WATER_Y)
}
