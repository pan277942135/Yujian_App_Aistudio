package com.yujian.ai.ui.recognition.v3

import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Paint
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import kotlin.math.*

/** Local, pinned-boundary mesh. UVs are from the existing raw cutout, never
 * from an inferred repair or from the backdrop. Only opaque interior cells
 * may move. The fixed perimeter meets the same pixels of the original plate. */
internal class PhotoFlex private constructor(
    private val cols:Int, private val rows:Int, private val x0:Int, private val x1:Int,
    private val y0:Int, private val y1:Int, private val vertical:Boolean,
) {
    private val vertices=FloatArray(2*(cols+1)*(rows+1))
    private val paint by lazy(LazyThreadSafetyMode.NONE) { Paint(Paint.FILTER_BITMAP_FLAG) }
    private var at=Float.NaN
    private var source=Rect.Zero
    private var clip=Rect.Zero
    private val stride=cols+1
    private val mid=((y0+y1)/2*stride+(x0+x1)/2)*2
    var relativePx=0f
        private set
    private val observations=DeformationTrace()

    fun update(box:Rect,s:Float) {
        if (box==source && s==at) return
        source=box
        at=s
        val dx=box.width/cols
        val dy=box.height/rows
        clip=Rect(box.left+x0*dx,box.top+y0*dy,box.left+x1*dx,box.top+y1*dy)
        val phase=(s-3860f)/174f
        val rise=TailWater.ease(3860f,4440f,s)*(1f-TailWater.ease(7170f,7280f,s))
        // A sine envelope with zero value and slope on the pinned perimeter.
        // The transverse derivative is bounded by .12*pi, so cells cannot fold.
        val gain=min(12f,min(clip.width,clip.height)*.12f)*rise
        val pi=PI.toFloat()
        var n=0
        for (j in 0..rows) for (i in 0..cols) {
            var shift=0f
            if (i>x0 && i<x1 && j>y0 && j<y1) {
                val u=(i-x0).toFloat()/(x1-x0)
                val v=(j-y0).toFloat()/(y1-y0)
                val taper=sin(pi*u)*sin(pi*v)
                shift=gain*taper*taper*sin(phase-(if (vertical) v else u)*3.4f)
            }
            if (n==mid) relativePx=shift
            vertices[n++]=box.left+i*dx+if (vertical) shift else 0f
            vertices[n++]=box.top+j*dy+if (vertical) 0f else shift
        }
    }

    fun project(uv:Offset)=TailWater.project(vertices,cols,rows,uv)

    fun draw(canvas:Canvas,raw:Bitmap,box:Rect,s:Float) {
        if (s<=3860f || s>=7280f || raw.isRecycled || box.isEmpty) return
        update(box,s)
        val saved=canvas.save()
        try {
            if (!canvas.clipRect(clip.left,clip.top,clip.right,clip.bottom)) return
            canvas.drawBitmapMesh(raw,cols,rows,vertices,0,null,0,paint)
            observations.record(s,relativePx)
        } finally { canvas.restoreToCount(saved) }
    }

    fun report()="PHOTO_FLEX ${observations.summary()} pinned=true forbiddenScreen=UNKNOWN"

    companion object {
        fun plan(body:VisibleSupport):PhotoFlex? {
            val region=body.interior ?: return null
            if (region.isEmpty || !region.isFinite) return null
            val cols=ceil(12f/region.width).toInt().coerceIn(24,128)
            val rows=ceil(12f/region.height).toInt().coerceIn(24,128)
            // Keep at least one stationary grid cell on all four sides.
            val x0=ceil(region.left*cols).toInt()+1
            val x1=floor(region.right*cols).toInt()-1
            val y0=ceil(region.top*rows).toInt()+1
            val y1=floor(region.bottom*rows).toInt()-1
            if (x1-x0<2 || y1-y0<2) return null
            return PhotoFlex(cols,rows,x0,x1,y0,y1,body.axis.let { abs(it.y)>abs(it.x) })
        }
    }
}

/** Signed non-rigid displacement measured on the issued mesh. */
internal class DeformationTrace {
    private var first=Float.NaN
    private var last=Float.NaN
    private var lastChange=Float.NaN
    private var previous=Float.NaN
    private var low=Float.POSITIVE_INFINITY
    private var high=Float.NEGATIVE_INFINITY
    private var longest=0f
    private var changes=0
    private var turns=0
    private var sign=0
    private var windows=0
    fun record(s:Float,value:Float) {
        if (s !in 4720f..<7280f || !value.isFinite() || s==last) return
        if (first.isNaN()) { first=s; lastChange=s }
        last=s
        windows=windows or (1 shl ((s-4720f)/512f).toInt().coerceIn(0,4))
        longest=max(longest,s-lastChange)
        if (value!=previous) { changes++; lastChange=s }
        val now=value.compareTo(0f)
        if (now!=0) {
            if (sign!=0 && sign!=now) turns++
            sign=now
        }
        previous=value
        low=min(low,value)
        high=max(high,value)
    }
    fun summary()="s=$first..$last windows=$windows changes=$changes turns=$turns "+
        "rangePx=${if(changes>0) high-low else null} frozenS=$longest screen=UNKNOWN"
}
