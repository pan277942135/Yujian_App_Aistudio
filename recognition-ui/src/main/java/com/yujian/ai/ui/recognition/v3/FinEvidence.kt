package com.yujian.ai.ui.recognition.v3

import androidx.compose.ui.geometry.Offset
import kotlin.math.*

/**
 * Independent review for a long, nearly axial subject with protruding fins.
 * Measure the occupied trunk between the skull and the peduncle. The tallest
 * silhouette chord may span two fins and is not a minimum trunk diameter.
 * No pixel from a repaired surface is accepted by this review.
 */
internal object FinEvidence {
    private val rays=Array(16) { Offset(cos(it*PI/8).toFloat(),sin(it*PI/8).toFloat()) }

    private fun luma(c: Int) = ((c shr 16 and 255)+2*(c shr 8 and 255)+(c and 255))/4

    // A dark disk, two bright radial samples, and a distinct surrounding coat.
    // An isolated highlight, an open stripe or a silhouette edge is insufficient.
    private fun iris(p: BodyProfile, raw: IntArray, photo: IntArray, reverse: Boolean): Int {
        val scale=p.thickness
        val step=max(1,scale/90)
        val small=max(3,scale/30)
        val large=max(small+1,scale/17)
        for (d in p.length/24..p.length/6 step step) {
            val x=if (reverse) p.length-1-d else d
            for (y in p.low[x]+small*2..p.high[x]-small*2 step step) {
                val index=p.index(x,y)
                if (raw[index] ushr 24!=255) continue
                val c=photo[index]
                val level=luma(c)
                if (level>112) continue
                // Cheap cardinal probes before the full two-scale check.
                for (r in small..large step max(1,small/2)) {
                    if (x<r*3 || x+r*3>=p.length || y<r*3 || y+r*3>=p.cross) continue
                    if (luma(photo[p.index(x+r,y)])+luma(photo[p.index(x-r,y)])<2*level+60) continue
                    var disk=0
                    var closed=0
                    var peaks=0
                    var surround=0
                    for (ray in rays) {
                        fun sample(radius: Float): Int {
                            val i=p.index(x+(ray.x*radius).roundToInt(),y+(ray.y*radius).roundToInt())
                            return if (raw[i] ushr 24==255) photo[i] else 0
                        }
                        val inside=sample(r*.36f)
                        val near=sample(r*.86f)
                        val far=sample(r*1.28f)
                        val coat=sample(r*2.7f)
                        if (inside==0 || near==0 || far==0 || coat==0) break
                        if (abs(luma(inside)-level)<30) disk++
                        val a=luma(near)-level
                        val b=luma(far)-level
                        if (min(a,b)>=15 && max(a,b)>=42) closed++
                        if (max(a,b)>=75) peaks++
                        if (luma(coat)>level+20 && BodyRepair.distance(c,coat)>95) surround++
                        if (ray==rays.last() && disk>=14 && closed>=14 && peaks>=9 && surround>=12)
                            return index
                    }
                }
            }
        }
        return -1
    }

    fun inspect(p: BodyProfile, raw: IntArray, photo: IntArray, gaps: List<BodyProfile.Gap>): SwimEvidence.Decision {
        val n=p.length
        val thick=p.thickness
        fun reject(reason:String, detail:String="")=SwimEvidence.Decision(null,reason,detail)
        if (thick<64 || n !in 3*thick..6*thick || n<2*p.cross || gaps.isEmpty() ||
            gaps.any { it.safe || it.right-it.left>thick || it.depth*2>thick })
            return reject("FIN_PROFILE_INELIGIBLE")
        // PixelBox includes the support of the bilinear sampling kernel.
        // Only discard its transparent end padding. Interior rows are mandatory.
        val first=p.high.indexOfFirst { it>=0 }
        val last=p.high.indexOfLast { it>=0 }
        if (first !in 0..2 || last<n-3) return reject("UNSUPPORTED_ENDS")
        for (x in first..last) {
            if (p.low[x]>p.high[x] || x>first && max(p.low[x],p.low[x-1])>min(p.high[x],p.high[x-1]))
                return reject("BROKEN_SECTION","station=$x")
        }
        val left=iris(p,raw,photo,false)
        val right=iris(p,raw,photo,true)
        val eyes="iris=$left/$right"
        if ((left<0)==(right<0)) return reject("EYE_CONFLICT_OR_MISSING",eyes)
        val reverse=right>=0
        fun at(d:Int)=if (reverse) n-1-d else d
        fun width(d:Int)=p.high[at(d)]-p.low[at(d)]+1
        fun center(d:Int)=(p.high[at(d)]+p.low[at(d)])/2
        val skull=n/12
        val neck=(n*68/100..n*81/100).minBy { width(it) }
        val fan=(neck+thick/10..n*9/10).maxBy { width(it) }
        val detail="$eyes skull=${width(skull)} neck=$neck/${width(neck)} fan=$fan/${width(fan)}"
        if (width(neck) !in thick/4..thick/2 || width(skull)<width(neck)*1.35f ||
            width(fan)<width(neck)*1.35f || width(n*96/100)>=width(neck) ||
            width(neck-thick/3)<1.35f*width(neck) || width(n/2)<width(neck)*1.35f)
            return reject("TAIL_AMBIGUOUS",detail)
        val slope=(center(neck)-center(skull)).toFloat()/(neck-skull)
        if (abs(slope)>.35f) return reject("POSE_CURVED",detail)
        fun spine(d:Int)=center(skull)+(slope*(d-skull)).roundToInt()
        // Reject holes, sharp intrusions and colour breaks across the core.
        val ref=photo[p.index(at(n/2),spine(n/2))]
        for (d in skull..neck+thick/18) {
            val x=at(d)
            val y=spine(d)
            val radius=if (d>=neck-thick/6) width(neck)*2/5 else thick/5
            if (y-radius<p.low[x] || y+radius>p.high[x]) return reject("CORE_CUT","$detail at=$d")
            for (v in y-radius..y+radius) if (raw[p.index(x,v)] ushr 24!=255)
                return reject("CORE_HOLE","$detail at=$d")
            if (d in n/5..neck) {
                var inconsistent=0
                for (v in y-radius/2..y+radius/2 step (radius/2)) {
                    val c=photo[p.index(x,v)]
                    if (BodyRepair.distance(ref,c)>250) inconsistent++
                    if (inconsistent>=2 || BodyRepair.distance(c,photo[p.index(at(d-1),v)])>144)
                        return reject("CORE_CONFLICT","$detail at=$d")
                }
            }
        }
        for (g in gaps) {
            if (min(at(g.left),at(g.right))<n/7 || max(at(g.left),at(g.right))>=neck-thick/8)
                return reject("CRITICAL_STRUCTURE",detail)
            var projection=0
            for (x in max(0,g.left-thick/3)..min(n-1,g.right+thick/3)) {
                val flank=(p.edge(g.side,x)-spine(at(x)))*g.side
                if (flank>thick/2) projection++
            }
            if (projection<thick/20) return reject("NO_FIN_SUPPORT",detail)
            var adverse=0
            for (x in g.left..g.right) {
                val edge=p.edge(g.side,x)
                val core=spine(at(x))
                val near=edge+g.side*(thick/18)
                val far=edge+g.side*(thick/8)
                if ((edge-core)*g.side<thick/4 || far !in 0 until p.cross)
                    return reject("FLANK_CUT","$detail at=$x")
                val a=photo[p.index(x,near)]
                val b=photo[p.index(x,far)]
                if (BodyRepair.distance(a,b)>60 || BodyRepair.distance(b,photo[p.index(x,core)])<120 ||
                    raw[p.index(x,near)]<0 || raw[p.index(x,far)]<0) adverse++
            }
            if (adverse*10>g.right-g.left+1) return reject("EXTERIOR_CONFLICT","$detail mismatch=$adverse")
        }
        val sign=if (reverse) 1f else -1f
        val forward=if (p.vertical) Offset(-slope,sign) else Offset(sign,-slope)
        return SwimEvidence.Decision(forward/forward.getDistance(),"IRIS_AND_PEDUNCLE",
            "$detail axisSlope=$slope natural=${gaps.size} votes=${if(reverse) "0/2" else "2/0"}")
    }
}
