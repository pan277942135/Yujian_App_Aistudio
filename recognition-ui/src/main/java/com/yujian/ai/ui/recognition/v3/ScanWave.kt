package com.yujian.ai.ui.recognition.v3

import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.RectF
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.graphics.*
import androidx.compose.ui.graphics.drawscope.*
import com.yujian.ai.ui.recognition.realm.FishRealmCropRect
import kotlin.math.*
import kotlin.random.Random

/** Prepared once per selected image on Default. No decoding or full-frame allocation in draw. */
class ScanWave internal constructor(
    edges: FishContourDistanceField,
    stage: ScanProjection,
    frozen: Bitmap,
    realm: Bitmap,
    crop: FishRealmCropRect,
    private val viewportW: Float,
    private val viewportH: Float,
    pivot: Offset,
    val master: RealmMaster? = null,
) {
    val w = edges.width
    val h = edges.height
    private val n = w * h
    private val unit = stage.unit
    private val dx = viewportW / unit / w
    private val dy = viewportH / unit / h
    private val ox = pivot.x / unit
    private val oy = pivot.y / unit
    private val old = IntArray(n)
    private val next = IntArray(n)
    // Gate synthetic pixels by the exact same per-cell retirement as the
    // original photo. This surface is allocated once, never read back.
    private val retired = if(master?.derivedOnly==true) IntArray(n) else null
    private val alphaMap = retired?.let { Bitmap.createBitmap(w,h,Bitmap.Config.ARGB_8888) }
    private val keep = Paint(Paint.FILTER_BITMAP_FLAG).apply {
        xfermode=android.graphics.PorterDuffXfermode(android.graphics.PorterDuff.Mode.DST_IN)
    }
    internal fun composite(c:Canvas, draw:()->Unit) {
        val mask=alphaMap
        if(mask==null || !requireNotNull(master).approved) { draw();return }
        val save=c.saveLayer(0f,0f,viewportW,viewportH,null)
        try {
            draw()
            c.drawBitmap(mask,null,RectF(0f,0f,viewportW,viewportH),keep)
        } finally { c.restoreToCount(save) }
    }
    private val out = IntArray(n)
    val surface = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888)
    val image = surface.asImageBitmap()
    private val field = FloatArray(n)
    private val coverage = FloatArray(n)
    private val nx = FloatArray(n)
    private val ny = FloatArray(n)
    private val light = FloatArray(n)
    private val diagonal = hypot(w * dx, h * dy)
    private val distance = FloatArray(n) { edges.distanceNorm[it] * diagonal }
    private val flecks = ArrayList<WaveFleck>()
    val fleckCount get() = flecks.size
    private var extent = 0f

    init {
        val canvas = Canvas(surface)
        val paint = Paint(Paint.FILTER_BITMAP_FLAG)
        canvas.drawBitmap(frozen,null,RectF(0f,0f,w.toFloat(),h.toFloat()),paint)
        surface.getPixels(old, 0, w, 0, 0, w, h)
        if (master != null) {
            val p = master.world(w.toFloat())
            master.backdrop(canvas,p,w.toFloat(),h.toFloat())
            master.shadow(canvas,p)
        } else canvas.drawBitmap(realm, android.graphics.Rect(crop.left.roundToInt(), crop.top.roundToInt(),
            (crop.left + crop.width).roundToInt(), (crop.top + crop.height).roundToInt()), RectF(0f,0f,w.toFloat(),h.toFloat()), paint)
        surface.getPixels(next, 0, w, 0, 0, w, h)
        val rng = Random(172923)
        val noise = FloatArray(n) { 2 * rng.nextFloat() - 1 }
        for (i in field.indices) {
            val x = (i % w) * dx
            val y = (i / w) * dy
            val u = x - ox
            val v = y - oy
            val d = hypot(u, v * 1.85f)
            val a = atan2(v * 1.85f, u)
            field[i] = d * (1f + .015f*sin(a*5+d*.018f) + .006f*sin(a*11-d*.027f) + .012f*sin(.036f*x+.024f*y))
            extent = max(extent, field[i])
            val normal = hypot(u, v * 3.42f).coerceAtLeast(.001f)
            nx[i] = u / normal
            ny[i] = v * 3.42f / normal
            light[i] = .62f + .21f*sin(9*a+x*.024f) + .15f*sin(.156f*x+.078f*y)
            val block = (i / w / 2 * 2) * w + (i % w / 2 * 2)
            coverage[i] = field[i] + (noise[i]*.45f + noise[block]*.55f)*(10+.020f*field[i])
            if (distance[i] >= 3 && rng.nextFloat() < .0058f * dx * dy) {
                val r = rng.nextFloat()
                flecks.add(WaveFleck(x,y,coverage[i],nx[i],ny[i],.7f+2*r*r,13+34*rng.nextFloat(),rng.nextFloat()-.5f,old[i]))
            }
        }
    }

    private fun channel(a: Int, b: Int, shift: Int, mix: Float, light: Float): Int {
        val x = (a ushr shift) and 255
        val y = (b ushr shift) and 255
        val v = x + (y - x) * mix
        return (v + light * if (light > 0) 255 - v else v).toInt().coerceIn(0,255) shl shift
    }
    private fun ease(a: Float,b: Float,x: Float) = FishScanHandoffTrack.ease(a,b,x)
    private fun sq(x: Float) = x*x

    fun draw(scope: DrawScope, s: Float) = with(scope) {
        val p = ((s - 2300) / 1120f).coerceIn(0f, 1f)
        val front = (extent + 142) * FishContourDistanceField.waveCurveQ(p)
        val gain = FishScanWaveProfile.r4Gain(p)
        val width = 4 + min(9f, front * .017f)
        for (i in out.indices) {
            val diff = front - field[i]
            if (diff < -40) { retired?.set(i,0); out[i] = old[i]; continue }
            if (diff > 150) { retired?.set(i,-1); out[i] = next[i]; continue }
            val mix = ease(10f, 53 + min(40f, front*.044f), front - coverage[i]) * ease(34f,96f,front)
            retired?.set(i,(255*mix).roundToInt().coerceIn(0,255) shl 24)
            val amp = gain * ease(0f,26f,front) * ease(0f,7f,distance[i])
            val u = diff/width
            val v = u-3.35f
            val z = u-6.7f
            val f = 1/(1+u*u)
            val b = 1/(1+v*v)
            val e = 1/(1+z*z)
            val d = amp*(9*u*f*f-5*v*b*b+2*z*e*e)
            val x = i % w + (nx[i]*d/dx).roundToInt()
            val y = i / w + (ny[i]*d/dy).roundToInt()
            val dest = if (x in 0 until w && y in 0 until h && distance[y*w+x] >= 2 && abs(d) < distance[i]) y*w+x else i
            val l = amp*((.76f*f*f+.44f*b*b+.25f*e*e)*light[i]-.23f/(1+3*sq(u-1.16f))-.10f/(1+4*sq(v-1)))
            val a = old[dest]
            val c = next[dest]
            out[i] = -0x1000000 or channel(a,c,16,mix,l) or channel(a,c,8,mix,l) or channel(a,c,0,mix,l)
        }
        if(retired!=null) alphaMap?.setPixels(retired,0,w,0,0,w,h)
        surface.setPixels(out,0,w,0,0,w,h)
        drawImage(image, dstSize = androidx.compose.ui.unit.IntSize(size.width.roundToInt(),size.height.roundToInt()))
        scale(unit, unit, Offset.Zero) {
            for (j in 0..2) {
                val a = ((s-2340-66*j)/(570f-2*j)).coerceIn(0f,1f)
                if (a <= 0 || a >= 1) continue
                val radius = 8 + 215*a.pow(1.58f)
                val alpha = ease(0f,.14f,a)*(1-ease(.48f,1f,a))*(1-.16f*j)
                scale(1f,.36f+.093f*a,Offset(ox,oy)) {
                    for ((off,col,stroke) in arcs) {
                        val brush = Brush.horizontalGradient(0f to Color.Transparent,.16f to col,.4f to Color.Transparent,
                            .68f to col,.88f to Color.Transparent,1f to col, startX=ox-radius,endX=ox+radius)
                        drawCircle(brush,radius+off,Offset(ox,oy),alpha*R13.auxiliary,Stroke(stroke))
                    }
                }
            }
            for (flake in flecks) {
                val u = (front-flake.arrival-15)/(100+front*.1f)
                if (u <= 0 || u >= 1) continue
                val x = flake.nx+u*(flake.dirX*flake.travelDp*.52f+flake.bias*12)
                val y = flake.ny+u*(flake.dirY*flake.travelDp*.52f-6)
                val radius = flake.radiusDp*(1-u*.74f)
                drawCircle(Color(flake.colorArgb),radius,Offset(x,y),R13.auxiliary*.95f*ease(0f,.19f,u)*(1-ease(.32f,.95f,u))*gain)
            }
        }
    }
    private val arcs = listOf(Triple(4f,Color(0x40003D58),3.6f),Triple(1f,Color(0xB8E2FFFE),2.4f),Triple(-3f,Color(0x76D7FFFF),1.4f))
}
