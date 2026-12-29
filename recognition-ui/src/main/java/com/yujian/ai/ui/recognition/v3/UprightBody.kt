package com.yujian.ai.ui.recognition.v3

import kotlin.math.*

/** Secondary display evidence on the verified full-photo component. Never edits M0.
 * Work in the native grid (with the upright pixel aspect), not a stretched crop. */
internal data class UprightBody(val supported: Boolean, val detail: String) {
    companion object {
        fun inspect(f: MaskForeground, mask: IntArray, width: Int, height: Int,
                    pixel: (Int, Int) -> Int?, nativeSides:Int=0): UprightBody {
            val w = f.gridWidth
            val h = f.gridHeight
            val sx = width.toDouble()/w
            val sy = height.toDouble()/h
            val pitch = max(1.0, max(sx, sy))
            val dx = sx/pitch
            val dy = sy/pitch
            val cx = f.centroid.x*w-.5
            val cy = f.centroid.y*h-.5
            val note = "photoFraction=${f.count.toDouble()/(w.toLong()*h)} bboxFraction=${f.coverage} uprightPxPerCell=$sx,$sy"
            fun fail(reason: String) = UprightBody(false,"$note axis=$reason")
            if (w.toLong()*h != mask.size.toLong() || min(w,h)<64 || max(w,h)>16384 ||
                min(dx,dy)<.5 || f.count<960) return fail("GRID")
            var xx=0.0
            var yy=0.0
            var xy=0.0
            val box=f.box
            for (y in box.y1 until box.y2) for (x in box.x1 until box.x2) {
                if (mask[y*w+x]==0) continue
                val u=(x-cx)*dx
                val v=(y-cy)*dy
                xx+=u*u
                yy+=v*v
                xy+=u*v
            }
            if (hypot(xx-yy,2*xy)<.40*(xx+yy)) return fail("ISOTROPIC")
            val theta=.5*atan2(2*xy,xx-yy)
            val c=cos(theta)
            val s=sin(theta)
            val r=ceil(hypot(box.width.toDouble(),box.height.toDouble())).toInt()+2
            val low=IntArray(2*r+1) { r }
            val high=IntArray(low.size) { -r }
            var first=2*r
            var last=0
            var a=r
            var b=-r
            for (y in box.y1 until box.y2) for (x in box.x1 until box.x2) {
                if (mask[y*w+x]==0) continue
                val u=(x-cx)*dx
                val v=(y-cy)*dy
                val i=r+(u*c+v*s).roundToInt()
                val j=(v*c-u*s).roundToInt()
                first=min(first,i)
                last=max(last,i)
                a=min(a,j)
                b=max(b,j)
                low[i]=min(low[i],j)
                high[i]=max(high[i],j)
            }
            val length=last-first+1
            val thickness=b-a+1
            val fraction=f.count*dx*dy/(length.toDouble()*thickness)
            val axis="length=$length height=$thickness axisFraction=$fraction"
            if (length<96 || thickness<20 || fraction<.26) return fail(axis)
            fun index(i:Int,j:Int):Int {
                val x=(cx+((i-r)*c-j*s)/dx).roundToInt()
                val y=(cy+((i-r)*s+j*c)/dy).roundToInt()
                return if (x in 0 until w && y in 0 until h) y*w+x else -1
            }
            fun color(i:Int):Int? = if (i<0) null else pixel(
                ((i%w+.5)*sx).toInt().coerceAtMost(width-1),
                ((i/w+.5)*sy).toInt().coerceAtMost(height-1))
            var previous=0
            var good=0
            var probes=0
            val radius=max(1,thickness/24)
            val start=first+length/8
            val end=last-length/8
            for (i in start..end) {
                val mid=(high[i]+low[i])/2
                if (high[i]-low[i]<radius*2 || i>start && abs(previous-mid)>max(3,thickness/8))
                    return fail("$axis CENTER@$i")
                for (j in mid-radius..mid+radius) {
                    val at=index(i,j)
                    if (at<0 || mask[at]==0) return fail("$axis BREAK@$i")
                }
                previous=mid
                if ((i-start)%max(1,length/24)!=0) continue
                for (side in intArrayOf(-1,1)) {
                    val edge=if (side>0) high[i] else low[i]
                    val inside=index(i,edge-side*radius)
                    val outside=index(i,edge+side*max(2,radius))
                    if (inside<0 || outside<0 || mask[inside]==0 || mask[outside]!=0) continue
                    val fg=color(inside) ?: return fail("NO_SOURCE")
                    val bg=color(outside) ?: return fail("NO_SOURCE")
                    probes++
                    if (BodyRepair.distance(fg,bg)>=62) good++
                }
            }
            // A local centreline alone also exists in a truncated trunk. Both endpoints
            // must narrow, retain real support and terminate inside the original photo.
            for (sign in intArrayOf(1,-1)) {
                val edge=if (sign>0) last else first
                val inner=edge-sign*max(2,length/32)
                val tip=(high[edge]+low[edge])/2
                val at=index(edge,tip)
                val side=when {
                    at<0 -> -1
                    at%w==0 && c*sign<-.7 -> 0
                    at/w==0 && s*sign<-.7 -> 1
                    at%w==w-1 && c*sign>.7 -> 2
                    at/w==h-1 && s*sign>.7 -> 3
                    else -> -1
                }
                val exterior=side>=0 && (nativeSides and (1 shl side))!=0
                if (high[inner]<=low[inner] || high[edge]-low[edge]+1>=thickness*(if (exterior) .35 else .25))
                    return fail("$axis FLAT_END")
                val beyond=index(edge+sign*2,tip)
                val root=index(inner,(high[inner]+low[inner])/2)
                if (root<0 || mask[root]==0) return fail("$axis END")
                // A native strip can be narrower than one M0 cell. The separately
                // sampled border must belong to this very end, never the opposite side.
                if (beyond<0 && exterior && mask[at]!=0) continue
                if (beyond<0 || mask[beyond]!=0) return fail("$axis END")
                val fg=color(root) ?: return fail("NO_SOURCE")
                val bg=color(beyond) ?: return fail("NO_SOURCE")
                if (BodyRepair.distance(fg,bg)<62) return fail("$axis WEAK_END")
            }
            return UprightBody(probes>=20 && good*5>=probes*4,"$note $axis flanks=$good/$probes")
        }
    }
}
