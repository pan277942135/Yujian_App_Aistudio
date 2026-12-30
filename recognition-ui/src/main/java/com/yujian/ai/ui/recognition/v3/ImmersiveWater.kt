package com.yujian.ai.ui.recognition.v3

import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.*
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.clipPath
import kotlin.math.*

/** Static optical layers in the unscrolled photo coordinate system. No displacement of source pixels. */
fun Modifier.immersiveWater(window: ImmersiveWindow, pond: PondSession? = null) = drawWithCache {
    val paint = WaterGeometry(window,size)
    // Once the pond owns the fish, its moving pixels no longer occupy the original
    // photo's exclusion rectangle. Keep the crest geometry anchored during the handoff.
    onDrawBehind {
        val subject = pond?.master
        val still = pond?.stillPlan
        when {
            pond?.presenting == true -> paint.draw(this, false)
            still == null || subject == null || subject.raw.isRecycled -> paint.draw(this)
            else -> {
                // Protect the static fish, not empty water in the corners of its old bounding box.
                // DST_OUT must never erase the photograph or the background below this overlay.
                val c = drawContext.canvas.nativeCanvas
                val saved = c.saveLayer(0f,0f,size.width,size.height,null)
                try {
                    paint.draw(this, false)
                    AquaWater.protectMasterSubject(c,subject,still,size.width)
                } finally { c.restoreToCount(saved) }
            }
        }
    }
}

// The page underneath the moving water boundary has a single, unbroken colour.
fun Modifier.immersiveBasin() = drawWithCache {
    val base = Color(0xffc9f9f6)
    onDrawBehind { drawRect(base) }
}

internal class WaterGeometry(private val window: ImmersiveWindow, size: androidx.compose.ui.geometry.Size) {
    private val k = size.width/393f
    private val a = window.anchors
    fun surface(x: Double): Float {
        val u = x/393
        var guard = 0.0
        for (box in window.protection) {
            val t = (max(box.left-x,x-box.right)/66).coerceIn(0.0,1.0)
            guard = max(guard,min(window.p,box.bottom)+2-130*t*t*(3-2*t))
        }
        val wave = a.line-a.rise*(.29*u+.71*u*u)-4.8*sin(7.1*u)-2.7*sin(14*u+.2)+1.2*sin(19*u+1)
        return ((wave+ln1p(exp((guard+11-wave)/7))*7)*k).toFloat()
    }
    val crest = Path()
    val basin = Path()
    val glimmer = Path()
    val safe = Path().apply {
        fillType = PathFillType.EvenOdd
        addRect(androidx.compose.ui.geometry.Rect(0f,0f,size.width,size.height))
        window.protection.reduceOrNull(FishBox::union)?.let { addRect(it.toRect().let { b ->
            androidx.compose.ui.geometry.Rect(b.left*k,b.top*k,b.right*k,b.bottom*k)
        }) }
    }
    init { for (i in 0..142) {
        val x = i*393.0/142
        val y = surface(x)
        val px = x.toFloat()*k
        if (i == 0) {
            crest.moveTo(px,y)
            basin.moveTo(px,y)
            glimmer.moveTo(px,y+6*k)
        } else {
            crest.lineTo(px,y)
            basin.lineTo(px,y)
            glimmer.lineTo(px,y+(5f+4f*sin(i*.18f))*k)
        }
    }
    basin.lineTo(size.width,size.height)
    basin.lineTo(0f,size.height)
    basin.close() }
    val shine = Offset(size.width*.82f,surface(322.0))
    val front = Brush.verticalGradient(0f to Color.Transparent,.35f to Color(0x83054150),
        .62f to Color(0xff165c65),1f to Color(0xff40bcb9),
        startY = (window.p-109).toFloat()*k,endY = (a.line+8).toFloat()*k)
    val glow = Brush.radialGradient(listOf(Color(0xfffff4bf),Color(0x60fff4c7),Color.Transparent),shine,25*k)
    val deep = Brush.verticalGradient(listOf(Color(0xff50c6c6),Color(0xffa9f0ed),Color(0xffc9f9f6)),
        (a.line-a.rise).toFloat()*k,size.height)
    val settle = Brush.verticalGradient(listOf(Color.Transparent,Color(0xffc9f9f6)),
        size.height-10*k,size.height)
    fun draw(scope: androidx.compose.ui.graphics.drawscope.DrawScope, protectPhoto: Boolean = true) = with(scope) {
        if (protectPhoto) clipPath(safe) { drawWater(this) } else drawWater(this)
    }
    private fun drawWater(scope: androidx.compose.ui.graphics.drawscope.DrawScope) {
        with(scope) {
            drawRect(front)
            drawPath(basin,deep)
            drawPath(crest,Color(0x2541e9ff),style = Stroke(34*k))
            drawPath(crest,Color(0x46dffff5),style = Stroke(13*k))
            drawPath(crest,Color(0x73efffff),style = Stroke(5*k))
            drawPath(glimmer,Color(0x88ffffff),style = Stroke(1.2f*k))
            drawPath(crest,Color(0xedffffff),style = Stroke(2*k))
            drawCircle(glow,25*k,shine)
            drawLine(Color(0xaffffff0),shine-Offset(17*k,-4*k),shine+Offset(17*k,-4*k),1.4f*k)
            drawRect(settle)
            for (i in 0..12) {
                val center = Offset((31+i*47%361)*k,surface((31+i*47%361).toDouble())+((i*23%61)-35)*k)
                drawCircle(Color(0x8beaffff),(i%3+.6f)*k,center,style = Stroke(.7f*k))
            }
        }
    }
}
