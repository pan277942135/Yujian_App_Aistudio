package com.yujian.ai.ui.recognition.v3

import androidx.compose.ui.geometry.Rect
import kotlin.math.ceil
import kotlin.math.min

internal enum class ScanMode { FRAME, FILL }

internal enum class ScanFit(val mode: ScanMode) {
    EXACT(ScanMode.FILL), PIXEL_EQUIVALENT(ScanMode.FILL), PROTECTED(ScanMode.FILL),
    ASPECT(ScanMode.FRAME), RESOLUTION(ScanMode.FRAME), UNPROVEN(ScanMode.FRAME),
    REJECTED(ScanMode.FRAME)
}

/** Called only before T0 or when the physical viewport changes. No inference or subject lookup. */
internal object ScanFraming {
    private fun pixel(edge: Float) = ceil(edge.toDouble() - .5)

    fun select(owner: ScanOwner, view: ScanViewport, w: Int, h: Int, proof: ScanProtection?): ScanProjection {
        val v = view.protection
        require(w > 0 && h > 0 && v.isFinite && !v.isEmpty && view.unit.isFinite() && view.unit > 0)
        val width = v.width.toDouble()
        val height = v.height.toDouble()
        val r = w.toDouble()/h
        val aspect = width/height
        fun centered(scale: Double): Rect {
            val dx = w*scale/2
            val dy = h*scale/2
            return Rect((v.center.x-dx).toFloat(),(v.center.y-dy).toFloat(),
                (v.center.x+dx).toFloat(),(v.center.y+dy).toFloat())
        }
        val reason = when {
            aspect >= 1 || r >= .75 || min(aspect/r,r/aspect) < .925 -> ScanFit.ASPECT
            w < 420 || h < 704 -> ScanFit.RESOLUTION
            else -> {
                val scale = min(width/w,height/h)
                val rect = centered(scale)
                if (w*height == h*width) return ScanProjection.lock(owner,view,w,h,v,ScanFit.EXACT)
                if (width-w*scale <= .5 && height-h*scale <= .5 &&
                    pixel(rect.left)==pixel(v.left) && pixel(rect.right)==pixel(v.right) &&
                    pixel(rect.top)==pixel(v.top) && pixel(rect.bottom)==pixel(v.bottom))
                    return ScanProjection.lock(owner,view,w,h,rect,ScanFit.PIXEL_EQUIVALENT)
                if (proof == null) ScanFit.UNPROVEN else ScanFit.REJECTED
            }
        }
        val cap = when {
            r <= .75 -> .89
            r < 1 -> .89 + .04*(r-.75)
            r < 4.0/3 -> .90 + .06*(r-1)
            else -> .92
        }
        val gap = .04*min(width,height)
        val rect = centered(min(cap*width/w,(height-2*gap)/h))
        val initial = ScanProjection.lock(owner,view,w,h,rect,reason)
        val frame=if (proof!=null && initial.accepts(proof.owner,view) && proof.viewport==view &&
            owner.attempt.isNotBlank() && proof.union.isFinite && !proof.union.isEmpty &&
            proof.union.intersect(Rect(0f,0f,1f,1f))==proof.union) {
            val b=proof.union
            initial.shrink(initial.safeRadius(b.left*w,b.top*h,b.right*w,b.bottom*h))
        } else initial
        if (reason != ScanFit.REJECTED || proof == null || !frame.accepts(proof.owner, proof.viewport) ||
            owner.session.isBlank() || owner.attempt.isBlank() || owner.image.isBlank() || owner.sha.isBlank() ||
            !proof.fullWidthTop.isFinite()) return frame
        // Keep the existing motion and upsampling limits. A partial zoom is never a third mode.
        val next = NaturalFraming.select(frame,proof.union,proof.protectMotion)
        return if (next.fillsWindow && next.retains(proof.union)) next else frame
    }
}
