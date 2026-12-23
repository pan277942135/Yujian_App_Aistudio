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
internal class BloomBatch(seed: Int, val twoBeats: Boolean = false) {
    val duration = if (twoBeats) 700f else CatchSpray.DURATION_MS
    var tier = 0
        private set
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

    private fun sampleBeat(i: Int, p: Bloom, gold: Boolean, g: Float, birth: Float, apex: Float, end: Float) {
        val span = when (tier) { 2 -> 376f; 1 -> 330f; else -> 242f } * if (gold) 1f else .86f
        val reach = when (tier) { 2 -> 112f; 1 -> 92f; else -> 65f }
        val scale = when (tier) { 2 -> 1.35f; 1 -> 1.17f; else -> 1f }
        val lane = p.lane - .5f
        val x = (lane*span + (p.a-.5f)*14).coerceIn(22-usable, usable-22)
        val y = -132 - p.depth*reach - (if (gold) 20 else 0) - 12*p.v
        val size = scale * if (gold) 12+7*p.a else 15+6*p.a
        val spin = (p.a-.5f)*1.15f
        if (g < apex) {
            val u = (g-birth)/(apex-birth)
            val rise = u*(2-u)
            emit(i*4, lane*span*.44f*(1-rise)+x*rise, (-90-12*p.b)*(1-rise)+y*rise,
                size, lane*.72f+spin*u, R13.ease(0f,.18f,u), i)
            return
        }
        val u = (g-apex)/(end-apex)
        val out = u*(2-u)
        emit(i*4,x,y,size*(1-.38f*R13.ease(0f,.27f,u)),lane*.72f+spin,1-R13.ease(0f,.30f,u),i)
        val radius = (if (gold) 31 else 27) + tier*7 + 13*p.a
        for (j in 0..2) {
            val angle = 2*PI.toFloat()*(p.v+j/3f)
            val dx = (cos(angle)*radius).coerceIn(9-usable-x,usable-9-x)
            val child = if (gold) 7+5*p.b else 6+4*p.b
            emit(i*4+j+1, x+dx*out, min(-93f,y+sin(angle)*radius*out+10*u*u),
                child*scale*(1-.32f*u),angle+spin*u,R13.ease(0f,.12f,u)*(1-R13.ease(.15f,1f,u)),i+j)
        }
    }

    fun sample(g: Float, count: Int, inkDrawn: Boolean, x: Float, y: Float, unit: Float,
               inkHeight: Float, left: Float, right: Float, top: Float) {
        visible = 0
        for (q in quads) q.alpha = 0f
        if (!inkDrawn || g < 0 || g < lastG || g >= duration || count <= 0) return
        lastG = g
        tier = when (count) { 64 -> 2; 52 -> 1; else -> 0 }
        val room = min(x-left,right-x)
        // Rotated half diagonal <= 12.73. Rise starts 88 above the anchor.
        factor = minOf(unit, room/145, (y-top-inkHeight/2)/301)
        if (factor <= 0) return
        centerX = x
        centerY = min(y,y-inkHeight/2+74*factor)
        usable = room/factor
        for (i in 0 until min(count,flowers.size)) {
            val p = flowers[i]
            val gold = i % 3 == 2
            val birth = if (!twoBeats) p.birth else if (gold) 350+25*p.v else 35*p.v
            val apex = if (!twoBeats) p.apex else if (gold) 490+40*p.b else 124+35*p.b
            val end = if (!twoBeats) p.end else if (gold) 675+25*p.a else 280+20*p.a
            if (g < birth) continue
            val id = 1L shl i
            if (issued and id == 0L) { issued = issued or id; launched++ }
            if (g >= apex && divided and id == 0L) { divided = divided or id; split += 3 }
            if (g >= end) continue
            if (twoBeats) {
                sampleBeat(i, p, gold, g, birth, apex, end)
                continue
            }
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
        private val marks by lazy { CelebrationMarks() }
        private val paint = Paint(Paint.ANTI_ALIAS_FLAG or Paint.FILTER_BITMAP_FLAG)
        private val dst = RectF()
        fun draw(scope: DrawScope, batch: BloomBatch) {
            val atlas = sheet
            scope.drawIntoCanvas { canvas ->
                val native = canvas.nativeCanvas
                for ((slot,q) in batch.quads.withIndex()) {
                    if (q.alpha <= 0) continue
                    val half = q.size/2
                    dst.set(-half,-half,half,half)
                    native.save()
                    native.translate(q.x,q.y)
                    native.rotate(q.angle*180f/PI.toFloat())
                    paint.color = if (q.cell%2 == 0) 0xffbfead9.toInt() else 0xffffdfa4.toInt()
                    paint.alpha = (255*q.alpha).roundToInt()
                    if (batch.twoBeats) marks.draw(native,slot,q,batch.tier)
                    else if (atlas != null) native.drawBitmap(atlas[q.cell],null,dst,paint)
                    else native.drawOval(-half,-half*.46f,half,half*.46f,paint)
                    native.restore()
                }
            }
        }
    }
}
