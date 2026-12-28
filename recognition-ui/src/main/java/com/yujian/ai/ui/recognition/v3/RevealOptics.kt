package com.yujian.ai.ui.recognition.v3

import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.Path
import android.graphics.RectF
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.BlendMode
import androidx.compose.ui.graphics.drawscope.DrawScope
import kotlin.math.*

/** All times here are the unscaled final segment of the scan clock (no independent ticker). */
internal object RevealOptics {
    class RandomSequence(private var seed: Long) {
        fun next(): Double {
            seed = seed * 16807L % 2147483647L
            return seed / 2147483647.0
        }
    }

    fun lettering(pixels: IntArray, w: Int, h: Int, count: Int, ranks: IntArray): List<Triple<Float, Float, Float>> {
        if (count <= 0) return emptyList()
        val random = RandomSequence(257)
        val targets = ArrayList<Triple<Float, Float, Float>>()
        for (index in pixels.indices) {
            val alpha = pixels[index] ushr 24
            if (alpha == 0) continue
            val x = index % w
            val y = index / w
            val u = x.toFloat() / w * count
            val v = y.toFloat() / h
            val order = u.toInt()
            val delay = 4850f + (if (count > 1) 236f * order / (count - 1) else 0f) +
                (if (count > 1) 199f else 404f) * (.54f * v + .46f * (u - order)) +
                9f * sin(x*.22f + y*.07f) + 7f * sin(y*.32f - x*.05f)
            val rank = ((delay - 4850f) / 510f * 255f).roundToInt().coerceIn(0,255)
            ranks[index] = (255 shl 24) or (rank * 0x010101)
            if (alpha > 94 && random.next() < .12)
                targets.add(Triple(x.toFloat()/w - .5f, v - .5f, delay))
        }
        return targets
    }

    data class Cell(val center: Offset, val poly: List<Offset>, val r: Float, val l: Float, val z: Float)
    // Seeded Voronoi cells in the measured shutter's 162-unit local frame.
    val cells by lazy {
        val random = RandomSequence(71734)
        val centers = mutableListOf(Offset.Zero)
        for ((radius, n) in listOf(20 to 7, 44 to 14, 65 to 20, 79 to 22)) {
            val phase = 2 * PI * random.next()
            repeat(n) { i ->
                val angle = (i + .6 * random.next()) * 2 * PI / n + phase
                val d = radius + 6 * random.next() - 3
                centers += Offset((d*cos(angle)).toFloat(), (d*sin(angle)).toFloat())
            }
        }
        centers.map { p ->
            var poly = listOf(Offset(-83f,-83f), Offset(83f,-83f), Offset(83f,83f), Offset(-83f,83f))
            for (q in centers) if (p != q) {
                val normal = q - p
                val mid = (p + q) * .5f
                fun side(x: Offset) = (x.x - mid.x)*normal.x + (x.y - mid.y)*normal.y
                var last = poly.last()
                val clipped = ArrayList<Offset>()
                for (point in poly) {
                    val a = side(last)
                    val b = side(point)
                    if (a*b < 0) clipped += last + (point - last) * (a/(a-b))
                    if (b <= 0) clipped += point
                    last = point
                }
                poly = clipped
            }
            Cell(p, poly, random.next().toFloat(), random.next().toFloat(), random.next().toFloat())
        }
    }

    fun tip(start: Offset, end: Offset, p: Float, k: Float): Offset {
        val d = end - start
        val x = start.x/k
        val bend = when { x > 530 -> -57; x > 392 -> 79; x < 168 -> 58; else -> -104 } *
            k * min(1f, d.getDistance()/(355*k))
        val u = p*p*(1.18f-.18f*p)
        return start + Offset(d.x*u + bend*sin(PI.toFloat()*u), d.y*u*(.74f+.26f*u))
    }
    fun opacity(t: Float) = FishLeapR1.smooth(3375f,3477f,t)*(1-FishLeapR1.smooth(3990f,4090f,t))
}

internal class ShutterCells {
    private val paths = RevealOptics.cells.map { cell ->
        Path().apply {
            moveTo(cell.poly[0].x,cell.poly[0].y)
            for (p in cell.poly.drop(1)) lineTo(p.x,p.y)
            close()
        }
    }
    private val rim = Path().apply { addCircle(0f,0f,80.5f,Path.Direction.CW) }
    private val image = RectF(-81f,-81f,81f,81f)
    private val paint = Paint(Paint.ANTI_ALIAS_FLAG or Paint.FILTER_BITMAP_FLAG)
    fun draw(canvas: Canvas, texture: Bitmap, t: Float, center: Offset, radius: Float,
             glyph: Offset, width: Float, height: Float, targets: List<Triple<Float,Float,Float>>) {
        if (t !in 4330f..5400f || targets.isEmpty() || texture.isRecycled) return
        val scale = radius/81f
        RevealOptics.cells.forEachIndexed { i, cell ->
            val local = cell.center
            val target = targets[((i*.6180339%1)*targets.size).toInt()]
            val end = glyph + Offset(target.first*width,target.second*height)
            val launch = 4410f + cell.r*20 + local.getDistance()*.51f
            val u = ((t-launch)/(target.third+19-launch)).coerceIn(0f,1f)
            if (u >= 1f) return@forEachIndexed
            val lift = sin(PI.toFloat()*u)
            val press = FishLeapR1.shutterChargeScale(t)
            val ray = if (local == Offset.Zero) Offset(1f,0f) else local/local.getDistance()
            val span = (55+cell.z*138)*sin(PI.toFloat()*(1-(1-u).pow(1.58f)))
            val start = center + local * (scale * if (u == 0f) press else 1.11f)
            val at = start + (end-start)*FishLeapR1.smooth(0f,1f,u) + Offset(
                ray.x*span + (cell.l-.5f)*106*lift*lift,
                ray.y*span*(if(ray.y>0) .47f else .69f)-lift*(24+cell.l*96))*scale
            val gain = (1-.34f*FishLeapR1.smooth(0f,.23f,u))*(1-FishLeapR1.smooth(.24f,.99f,u))
            if (gain < .005f) return@forEachIndexed
            val size = scale * gain * (if (u == 0f) press else 1.11f)
            val token = canvas.save()
            try {
                canvas.translate(at.x,at.y)
                canvas.rotate((cell.l*14+4)*u*57.29578f)
                canvas.scale(size*(.12f+.88f*abs(cos(u*(3+cell.l*7)))), size)
                canvas.translate(-local.x,-local.y)
                canvas.clipPath(rim)
                val path = paths[i]
                if (t >= 4410f) {
                    canvas.clipPath(path)
                    paint.style = Paint.Style.FILL
                    paint.alpha = 255
                    canvas.drawBitmap(texture,null,image,paint)
                }
                paint.style = Paint.Style.STROKE
                paint.strokeWidth = 1.4f
                paint.color = if (i%4==1 || i%7==0) 0xFFFFCD68.toInt() else 0xFFFFFBE6.toInt()
                paint.alpha = (194*FishLeapR1.smooth(4330f,4430f,t)).toInt()
                canvas.drawPath(path,paint)
            } finally { canvas.restoreToCount(token) }
        }
    }
}

/** One instance per attempt. Use only the already accepted orientation and common
 * opaque samples of the original and displayed masks, never trim or estimated pixels. */
internal class TailLight {
    private var uv: Offset? = null
    private var locked: Offset? = null
    private var rejected = false
    private fun tip(master: RealmMaster): Offset? {
        val axis = master.visibleHeading ?: return null
        val shown = master.endpoint ?: return null
        val raw = master.raw
        val w = raw.width
        val h = raw.height
        if (shown.width != w || shown.height != h || !master.approved || w*h > 380000) return null
        val pixels = IntArray(w*h)
        raw.getPixels(pixels,0,w,0,0,w,h)
        var best = Float.POSITIVE_INFINITY
        var index = -1
        for (i in pixels.indices) {
            if (pixels[i] ushr 24 < 200) continue
            val d = (i%w - w*.5f)*axis.x + (i/w - h*.5f)*axis.y
            if (d < best) { best = d; index = i }
        }
        if (index < 0 || best > -.28f*max(w,h)) return null
        val x = index%w
        val y = index/w
        if (shown.getPixel(x,y) ushr 24 < 200) return null
        return Offset((x+.5f)/w,(y+.5f)/h)
    }

    private fun project(master: RealmMaster, plan: RealmPlan, time: Float): Offset? {
        val point = uv ?: tip(master)?.also { uv = it } ?: return null
        val base = plan.map(master.spec.fish)
        val swim = master.motion
        if (time <= 3860f || swim == null) return base.topLeft + Offset(point.x*base.width,point.y*base.height)
        val vertices = FloatArray(2*(swim.columns+1)*(swim.rows+1))
        swim.Grid(0f,0f).write(swim.frame(base,time,0f),vertices)
        val x = point.x*swim.columns
        val y = point.y*swim.rows
        val i = x.toInt()
        val j = y.toInt()
        fun row(r: Int): Offset {
            val k = 2*(r*(swim.columns+1)+i)
            val a = Offset(vertices[k],vertices[k+1])
            return a + (Offset(vertices[k+2],vertices[k+3])-a)*(x-i)
        }
        return row(j) + (row(j+1)-row(j))*(y-j)
    }

    fun draw(scope: DrawScope, master: RealmMaster?, plan: RealmPlan?, t: Float, elapsed: Float,
             center: Offset, radius: Float, key: String?) = with(scope) {
        if (rejected || t <= 3375f || t >= 4090f) return@with
        val origin = locked ?: if (master != null && plan != null && t <= 3500f)
            project(master, plan, elapsed - max(0f, t-3448f)) else null
        if (origin == null || origin.x !in 0f..size.width || origin.y !in 0f..size.height) {
            rejected = true
            key?.let { V131.note(it, "lead" to "NO_TRUSTED_VISIBLE_TAIL") }
            return@with
        }
        if (t >= 3448 && locked == null) {
            locked = origin
            key?.let { V131.note(it, "lead" to "LOCKED") }
        }
        val goal = center - Offset(0f,.978f*radius)
        val k = size.width/694
        val p = ((t-3448)/565).coerceIn(0f,1f)
        val gain = RevealOptics.opacity(t)
        var a = RevealOptics.tip(origin,goal,max(0f,p-.45f),k)
        for (i in 1..18) {
            val b = RevealOptics.tip(origin,goal,max(0f,p-.45f+i*.025f),k)
            val alpha = i/18f * gain
            drawLine(Color(0x66073341),a,b,4*k,alpha=alpha)
            drawLine(if(i<12) Color(0xFF99FFFF) else Color(0xFFFFDC85),a,b,2*k,alpha=alpha,blendMode=BlendMode.Screen)
            if (i%2==0) drawCircle(Color.White,1.3f*k,b+Offset(0f,5*k*sin(i+t*.02f)),alpha)
            a=b
        }
        drawCircle(Color.White,5*k,origin,gain*(1-FishLeapR1.smooth(3475f,3635f,t)))
        if(p>.86f) drawCircle(Color(0xFFFFDC85),9*k,goal,gain*(p-.86f)/.14f)
        for (r in listOf(49,25,10)) drawCircle(Color(0xFFBDFFFF),r*k,a,gain*4/r,blendMode=BlendMode.Screen)
        drawCircle(Color(0xFFFFFEE1),4*k,a,gain)
    }
}
