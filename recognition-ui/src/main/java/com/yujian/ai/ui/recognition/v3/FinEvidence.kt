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
    internal fun iris(p: BodyProfile, raw: IntArray, photo: IntArray, reverse: Boolean, dense: Boolean = false): Int {
        val scale=p.thickness
        val step=if (dense) 1 else max(1,scale/90)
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

/** Independent evidence on M0. No repairs or pixels from another exposure are accepted here.
 * A flared fin can skew both the fitted axis and the width at fixed stations. Locate the
 * actual peduncle and pupil, and take the dorsal vote only from solid trunk sections. */
internal object TrunkEvidence {
    data class Pose(val decision: SwimEvidence.Decision, val turn: Float)

    fun inspect(p: BodyProfile, raw: IntArray, previous: SwimEvidence.Decision?): Pose? {
        val n = p.length
        val thick = p.thickness
        if (previous?.reason in setOf("TAIL_CONFLICT","EYE_CONFLICT","BODY_DISCONTINUOUS","BODY_NARROW_OR_BROKEN","POSE_CURVED")) return null
        if (thick < 64 || n !in 2*thick..6*thick || raw.size != p.width*p.height) return null
        val a = FinEvidence.iris(p, raw, raw, false)
        val b = FinEvidence.iris(p, raw, raw, true)
        if ((a < 0) == (b < 0)) return null
        val eye = max(a,b)
        val reverse = b >= 0
        fun at(i:Int) = if (reverse) n-1-i else i
        fun width(i:Int) = p.high[at(i)] - p.low[at(i)] + 1
        fun center(i:Int) = (p.high[at(i)] + p.low[at(i)])*.5f
        val eyeStation = at(if (p.vertical) eye / p.width else eye % p.width)
        val eyeSide = (if (p.vertical) eye % p.width else eye / p.width) - center(eyeStation)
        val longFin = previous?.reason == "IRIS_AND_PEDUNCLE"
        val neck = (n*68/100..n*(if (longFin) 81 else 86)/100).minBy(::width)
        val fan = (neck+thick/12..n*95/100).maxOfOrNull(::width) ?: return null
        if (width(neck) !in thick/4..thick*3/5 || fan < width(neck)*1.12f ||
            width(n/2) < width(neck)*1.55f || width(n/4)<width(neck)*1.25f) return null
        val first = n/10
        val slope = (center(neck)-center(first))/(neck-first)
        if (abs(slope)>.45f) return null
        val sign = if (reverse) 1f else -1f
        val v = if (p.vertical) Offset(-slope,sign) else Offset(sign,-slope)
        val head = v/v.getDistance()
        previous?.axis?.let { if (it.x*head.x + it.y*head.y < .96f) return null }
        // Avoid sampling the lateral stripe as ventral/dorsal evidence. The
        // exposed flank is measured on both sides, inside the antialiased rim.
        val gradients = ArrayList<Int>()
        for (i in first..neck) {
            val x=at(i)
            if (width(i)<width(neck)*.78f || i>first &&
                max(p.low[x],p.low[at(i-1)])>min(p.high[x],p.high[at(i-1)])) return null
            if (i !in n/6..n*65/100 || !p.solid(x) || width(i).toFloat() !in thick*.56f..thick*1.20f) continue
            fun band(side:Int):Int {
                val samples=IntArray(9) { j ->
                    val y = p.edge(side,x)-side*(width(i)*(.06f+j*.015f)).roundToInt()
                    val c = raw[p.index(x,y)]
                    ((c shr 16 and 255)+2*(c shr 8 and 255)+(c and 255))/4
                }
                samples.sort()
                return samples[4]
            }
            gradients.add(band(-1)-band(1))
        }
        if (gradients.size<n/6) return null
        gradients.sort()
        val median=gradients[gradients.size/2]
        val side=median.compareTo(0)
        if (abs(median)<18 || gradients.count { it*side>8 }*3<gradients.size*2 ||
            side*eyeSide < -.10f*width(eyeStation)) return null
        val dorsal=side*(if (p.vertical) -sign else sign).toInt()
        val dir=previous?.takeIf { it.axis!=null } ?: SwimEvidence.Decision(head,
            "IRIS_TRUNK_PEDUNCLE","neck=$neck fan=$fan gradient=$median")
        return Pose(dir,DorsalVote.turn(requireNotNull(dir.axis),dorsal))
    }

    /** Certify a natural recess only when the original scene continues right through it.
     * Check the full exterior to the crop boundary, not just two similar colours at the rim. */
    fun natural(p:BodyProfile, raw:IntArray, source:IntArray, gaps:List<BodyProfile.Gap>,
                reject: (String) -> Unit = {}):Boolean {
        fun fail(reason:String):Boolean {
            reject(reason)
            return false
        }
        if (gaps.isEmpty() || gaps.size>8) return fail("COUNT=${gaps.size}")
        for (g in gaps) {
            if (g.depth>p.thickness/3 || g.right-g.left>p.thickness) return fail("SHAPE=${g.side}/${g.left}/${g.right}/${g.depth}")
            var tested=0
            var run=0
            var anomalies=0
            var exterior=0
            var lastBackground:Int?=null
            for (x in g.left+1 until g.right) {
                val edge=p.edge(g.side,x)
                val target=p.target(g,x)
                if ((target-edge)*g.side<=0) continue
                val outer=if(g.side>0) p.cross-1 else 0
                if (abs(outer-edge)<4) return fail("MARGIN@$x/${abs(outer-edge)}")
                // Anchor the background outside the silhouette. A thin ray may
                // extend past the segmentation boundary, so the first exterior
                // pixel is not a reliable colour reference. Inspect every pixel.
                val background=source[p.index(x,outer)]
                val jump=lastBackground?.let { BodyRepair.distance(it,background) } ?: 0
                if (jump>40) return fail("OUTER_RGB@$x/${abs(outer-edge)}/$jump>40")
                lastBackground=background
                var width=0
                for (offset in 1..abs(outer-edge)) {
                    val i=p.index(x,edge+offset*g.side)
                    if (raw[i]<0) return fail("FOREGROUND@$x/$offset")
                    if (Contact.skin(source[i])) return fail("SKIN@$x/$offset")
                    exterior++
                    val delta=BodyRepair.distance(background,source[i])
                    if (delta<=100) continue
                    if (offset>p.thickness/8 || ++width>p.thickness/20) return fail("RAY_RGB@$x/$offset/$delta>100")
                    anomalies++
                }
                run=if (width>2) run+1 else 0
                if (run>p.thickness/20) return fail("RUN@$x/$run")
                tested++
            }
            if(tested<3 || anomalies*20>exterior) return fail("EXTERIOR=$tested/$anomalies/$exterior")
        }
        return true
    }
}
