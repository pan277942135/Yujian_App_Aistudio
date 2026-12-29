package com.yujian.ai.ui.recognition.v3

import androidx.compose.ui.geometry.Rect
import kotlin.math.max
import kotlin.math.min

/** Coordinates are upright source pixels. Keep the inference bitmap and M0 untouched. */
internal object NaturalFraming {
    fun returnBox(start:Rect, end:Rect, elapsed:Float):Rect = when {
        elapsed<=0f -> start
        elapsed>=248f -> end
        else -> androidx.compose.ui.geometry.lerp(start,end,R13.ease(0f,248f,elapsed))
    }

    fun select(base: ScanProjection, normalized: Rect, protectMotion: Boolean = false): ScanProjection {
        val w = base.sourceWidth.toFloat()
        val h = base.sourceHeight.toFloat()
        val area = base.viewport.protection
        if (!normalized.isFinite || normalized.isEmpty || normalized.left < 0 || normalized.top < 0 ||
            normalized.right > 1 || normalized.bottom > 1 || area.isEmpty) return base
        val box = Rect(normalized.left*w,normalized.top*h,normalized.right*w,normalized.bottom*h)
        val fit = min(area.width/w,area.height/h)
        val cover = max(area.width/w,area.height/h)
        // Limit upsampling to the design-space pixel density of the existing plate.
        if (fit > base.viewport.unit * 1.1f) return base
        val ceiling = min(cover,max(fit,base.viewport.unit*1.02f))
        var best: ScanProjection? = null
        for (margin in listOf(.05f,.03f,.01f,0f)) {
            val safe = Rect(max(0f,box.left-w*margin),max(0f,box.top-h*margin),
                min(w,box.right+w*margin),min(h,box.bottom+h*margin))
            val top = if(protectMotion) max(area.top,base.viewport.width*.08f) else area.top
            val bottom = if(protectMotion) min(area.bottom,base.viewport.shutter.y-base.viewport.diameter-base.viewport.width*.04f) else area.bottom
            var scale = minOf(ceiling,area.width/safe.width,area.height/safe.height,(bottom-top)/box.height)
            if (protectMotion && h*scale<=area.height+.01f) {
                // Preserve room for the full body at the start of a turn, even on a short screen.
                scale=minOf(scale,(bottom-area.top)/box.bottom,(area.bottom-top)/(h-box.top))
            }
            if(scale < fit-.0001f) continue
            fun offset(src:Float, extent:Float, l:Float, r:Float):Float {
                val span=extent/scale
                if (span>=src) return (span-src)*.5f
                val low=max(0f,r-span)
                val high=min(src-span,l)
                return -((src-span)*.5f).coerceIn(low,max(low,high))
            }
            val x=area.left+offset(w,area.width,safe.left,safe.right)*scale
            val lo=maxOf(min(area.top,area.bottom-h*scale),top-box.top*scale,area.top-safe.top*scale)
            val hi=minOf(max(area.top,area.bottom-h*scale),bottom-box.bottom*scale,area.bottom-safe.bottom*scale)
            if(lo>hi+.001f) continue
            val y=(area.center.y-h*scale*.5f).coerceIn(lo,max(lo,hi))
            val dst=Rect(x,y,x+w*scale,y+h*scale)
            val fill=dst.left<=area.left+.001f && dst.top<=area.top+.001f &&
                dst.right>=area.right-.001f && dst.bottom>=area.bottom-.001f
            val radius=if(fill) 0f else minOf(43f*base.viewport.width/694f,dst.width*.109f,dst.height*.112f)
            val mapped=Rect(x+box.left*scale,y+box.top*scale,x+box.right*scale,y+box.bottom*scale)
            if (mapped.left<area.left-.001f || mapped.right>area.right+.001f ||
                mapped.top<area.top-.001f || mapped.bottom>area.bottom+.001f) continue
            // A corner of the protected rectangle may never lie behind a rounded edge.
            val rx=min(mapped.left-dst.left,dst.right-mapped.right)
            val ry=min(mapped.top-dst.top,dst.bottom-mapped.bottom)
            val dx=max(0f,radius-rx)
            val dy=max(0f,radius-ry)
            if(dx*dx+dy*dy>radius*radius) continue
            if (!fill && dst.height>area.height+.01f) continue
            val next=base.framed(dst, ScanProtection(base.owner,base.viewport,normalized,dst.top,protectMotion),radius)
            if (fill) return next
            if (!next.retains(normalized)) continue
            if (best==null || best.photo.width<dst.width) best=next
        }
        return best ?: base
    }
}
