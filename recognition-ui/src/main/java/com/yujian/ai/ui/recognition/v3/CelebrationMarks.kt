package com.yujian.ai.ui.recognition.v3

import android.graphics.*
import kotlin.math.*

/** Unit-radius geometry and gradients are shared across all frames of an attempt. */
internal class CelebrationMarks {
    private val drop = Path().apply {
        moveTo(0f,-1f)
        cubicTo(.27f,-.41f,.69f,-.06f,.66f,.29f)
        cubicTo(.64f,.93f,-.64f,.93f,-.66f,.29f)
        cubicTo(-.69f,-.06f,-.27f,-.41f,0f,-1f)
        close()
    }
    private val diamond = Path().apply {
        moveTo(0f,-1f); lineTo(.63f,0f); lineTo(0f,1f); lineTo(-.63f,0f); close()
    }
    private val star = Path().apply {
        for (i in 0..7) {
            val a = (i-2)*PI/4
            val r = if (i%2 == 0) 1f else .26f
            if (i == 0) moveTo(0f,-1f) else lineTo(cos(a).toFloat()*r,sin(a).toFloat()*r)
        }
        close()
    }
    private val reflection = Path().apply {
        moveTo(-.29f,-.20f); quadTo(-.47f,.29f,-.12f,.45f)
    }
    private val facet = Path().apply {
        moveTo(0f,-.65f); lineTo(0f,.25f); lineTo(-.30f,0f)
    }
    private val edges = intArrayOf(0xff1785a5.toInt(),0xffb98537.toInt(),0xffad701b.toInt(),0xff8b4e0b.toInt())
    private fun gradient(mid: Long, end: Long) = LinearGradient(-1f,-1f,1f,1f,
        intArrayOf(Color.WHITE,mid.toInt(),end.toInt()),floatArrayOf(0f,.46f,1f),Shader.TileMode.CLAMP)
    private val fills = arrayOf(gradient(0xe8d9fff7,0xb849c6d7),gradient(0xffffe3ab,0xffefbb65),
        gradient(0xffffdf94,0xffefbb65),gradient(0xffffd36a,0xffdf9028))
    private val pen = Paint(Paint.ANTI_ALIAS_FLAG)
    fun draw(canvas: Canvas, slot: Int, q: BloomBatch.Pose, tier: Int) {
        val gold = slot/4%3 == 2
        val child = slot%4 != 0
        val index = if (gold) tier+1 else 0
        val shape = when {
            !gold -> drop
            tier == 2 && !child || tier == 1 && q.cell%3 == 0 -> star
            else -> diamond
        }
        val radius = q.size/2
        canvas.scale(radius,radius)
        pen.shader = fills[index]
        pen.style = Paint.Style.FILL
        pen.alpha = (255*q.alpha).roundToInt()
        canvas.drawPath(shape,pen)
        pen.shader = null
        pen.style = Paint.Style.STROKE
        pen.strokeWidth = (if (child) .16f else .11f)
        pen.color = edges[index]
        pen.alpha = (255*q.alpha).roundToInt()
        canvas.drawPath(shape,pen)
        pen.color = Color.argb(pen.alpha,255,255,255)
        canvas.drawPath(if (gold) facet else reflection,pen)
    }
}
