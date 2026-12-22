package com.yujian.ai.ui.recognition.v3

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Paint
import android.graphics.RectF
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.drawIntoCanvas
import androidx.compose.ui.graphics.nativeCanvas
import kotlin.math.*
import kotlin.random.Random

/** One deterministic batch per attempt. Slots 4*i .. 4*i+3 belong to a single bloom. */
internal class BloomBatch(seed: Int) {
    class Bloom(i: Int, val a: Float, val b: Float, val v: Float) {
        val lane = ((5*i % 13) + .5f) / 13f
        val depth = ((3*(i/13) + i%13)%5 + .5f) / 5f
        val birth = 105*v
        val apex = 365+105*b
        val end = 900+50*a
    }
    class Pose {
        var x = 0f
        var y = 0f
        var size = 0f
        var angle = 0f
        var alpha = 0f
        var cell = 0
    }
    private val random = Random(seed)
    val flowers = Array(CatchSpray.MAX_PIECES) { Bloom(it,random.nextFloat(),random.nextFloat(),random.nextFloat()) }
    val quads = Array(4 * flowers.size) { Pose() }
    var complete = false
    var peak = 0
        private set
    var lastVisible = -1f
        private set
    var visible = 0
        private set
    var launched = 0
        private set
    var split = 0
        private set
    private var lastG = -1f
    private var issued = 0L
    private var divided = 0L
    val duplicates get() = launched - java.lang.Long.bitCount(issued)
    private var factor = 1f
    private var centerX = 0f
    private var centerY = 0f
    private var usable = 0f

    private fun emit(slot: Int, x: Float, y: Float, s: Float, angle: Float, alpha: Float, cell: Int) {
        if (alpha <= 0) return
        val q = quads[slot]
        q.x = centerX + x*factor
        q.y = centerY + y*factor
        q.size = s*factor
        q.angle = angle
        q.alpha = alpha
        q.cell = cell%8
        visible++
    }

    fun sample(g: Float, count: Int, inkDrawn: Boolean, x: Float, y: Float, unit: Float,
               inkHeight: Float, left: Float, right: Float, top: Float) {
        visible = 0
        for (q in quads) q.alpha = 0f
        if (!inkDrawn || g < 0 || g < lastG || g >= CatchSpray.DURATION_MS || count <= 0) return
        lastG = g
        val room = min(x-left,right-x)
        // Rotated half diagonal <= 12.73. Rise starts 88 above the anchor.
        factor = minOf(unit, room/145, (y-top-inkHeight/2)/301)
        if (factor <= 0) return
        centerX = x
        centerY = min(y,y-inkHeight/2+74*factor)
        usable = room/factor
        for (i in 0 until min(count,flowers.size)) {
            val p = flowers[i]
            if (g < p.birth) continue
            val id = 1L shl i
            if (issued and id == 0L) { issued = issued or id; launched++ }
            if (g >= p.apex && divided and id == 0L) { divided = divided or id; split += 3 }
            if (g >= p.end) continue
            val lane = p.lane-.5f
            val px = (lane*350+(p.a-.5f)*11).coerceIn(23-usable,usable-23)
            val py = -143-83*p.depth-12*p.v
            val spin = (p.a-.5f)*2.2f
            val size = 12+6*p.a
            val turn = 2*PI.toFloat()
            if (g < p.apex) {
                val u = (g-p.birth)/(p.apex-p.birth)
                val rise = u*(2-u)
                emit(i*4, lane*228*(1-rise)+px*rise,(-88-13*p.b)*(1-rise)+py*rise,
                    size,turn*p.a+spin*u,R13.ease(0f,.12f,u),i)
            } else {
                val u = (g-p.apex)/(p.end-p.apex)
                val fade = R13.ease(0f,.24f,u)
                emit(i*4,px,py,size*(1-.42f*fade),turn*p.a+spin,1-fade,i)
                for (j in 0..2) {
                    val theta = turn*(p.v+j/3f)
                    val radius = 28+18*p.a
                    val out = u*(2-u)
                    val dx = (cos(theta)*radius).coerceIn(9-usable-px,usable-9-px)
                    emit(i*4+j+1,px+dx*out,py+sin(theta)*radius*out+12*u*u,
                        (6+4*p.b)*(1-.32f*u),theta+spin*u,
                        .94f*R13.ease(0f,.13f,u)*(1-R13.ease(.18f,1f,u)),i+j)
                }
            }
        }
        peak = max(peak,visible)
        if (visible > 0) lastVisible = g
    }
}

internal object CatchSpray {
    const val DURATION_MS = 950f
    const val MAX_PIECES = 64
    @Volatile private var sheet: Array<Bitmap>? = null
    fun load(context: Context): Boolean {
        if (sheet != null) return true
        return runCatching {
            val atlas = context.assets.open("shutter_ink/atlas.png").use { BitmapFactory.decodeStream(it) }
                ?: return false
            sheet = Array(8) { Bitmap.createBitmap(atlas,it*64,0,64,64) }
            true
        }.getOrDefault(false)
    }
    class Renderer {
        private val paint = Paint(Paint.ANTI_ALIAS_FLAG or Paint.FILTER_BITMAP_FLAG)
        private val dst = RectF()
        fun draw(scope: DrawScope, batch: BloomBatch) {
            val atlas = sheet
            scope.drawIntoCanvas { canvas ->
                val native = canvas.nativeCanvas
                for (q in batch.quads) {
                    if (q.alpha <= 0) continue
                    val half = q.size/2
                    dst.set(-half,-half,half,half)
                    native.save()
                    native.translate(q.x,q.y)
                    native.rotate(q.angle*180f/PI.toFloat())
                    paint.color = if (q.cell%2 == 0) 0xffbfead9.toInt() else 0xffffdfa4.toInt()
                    paint.alpha = (255*q.alpha).roundToInt()
                    if (atlas != null) native.drawBitmap(atlas[q.cell],null,dst,paint)
                    else native.drawOval(-half,-half*.46f,half,half*.46f,paint)
                    native.restore()
                }
            }
        }
    }
}
