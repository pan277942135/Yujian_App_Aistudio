package com.yujian.ai.ui.recognition.v3

import androidx.compose.ui.geometry.Offset
import kotlin.math.*

/** All measurements are made on M0. PCA supplies an unsigned frame, never a heading. */
internal object SwimEvidence {
    data class Decision(val axis: Offset?, val reason: String, val detail: String, val iris: Offset? = null) {
        // These exits happen only after the native axial dimensions, trunk and
        // peduncle tests. They convey no permission to choose a direction.
        val bodySupported get()=axis!=null || reason=="TAIL_AMBIGUOUS" ||
            reason=="EYE_CONFLICT_OR_MISSING" || conflict
        val conflict get()=reason=="TAIL_CONFLICT" || reason=="EYE_CONFLICT"
        val broken get()=reason=="BODY_DISCONTINUOUS" || reason=="BODY_NARROW_OR_BROKEN"
    }
    private data class End(val head: Int, val neck: Int, val fan: Int, val eye: Boolean, val shape: Boolean)

    fun direction(p: BodyProfile, pixels: IntArray): Int {
        val v = inspect(p, pixels).axis ?: return 0
        return (if (p.vertical) v.y else v.x).sign.toInt()
    }

    fun inspect(p: BodyProfile, pixels: IntArray, review: Boolean = false) =
        evaluate(p,pixels,review,motion=false)

    // Only an independently isolated M0 may use this second look. Repair and
    // archive decisions must retain their original conflict.
    fun motion(p: BodyProfile, pixels: IntArray) = evaluate(p,pixels,review=true,motion=true)

    private fun evaluate(p: BodyProfile, pixels: IntArray, review: Boolean, motion: Boolean): Decision {
        val strict = if (review) evaluate(p,pixels,false,motion) else null
        if (strict?.axis!=null || strict?.reason in setOf("TAIL_CONFLICT","EYE_CONFLICT","POSE_CURVED")) return requireNotNull(strict)
        fun reject(reason: String, detail: String = "") = Decision(null, reason, detail)
        if (if(review) p.area<96*10 || p.length<68 else p.area < 140 * 16 || p.length < 100) return reject("POSE_TOO_SMALL")
        var xx = 0.0
        var yy = 0.0
        var xy = 0.0
        var sx = 0.0
        var sy = 0.0
        // Exact moments of M0. Sum dense cross-sections analytically, but
        // enumerate every occupied pixel when a fin or occlusion splits one.
        val vertical = p.vertical
        fun squares(n: Double) = n*(n+1)*(2*n+1)/6
        for (station in 0 until p.length) {
            val l = p.low[station]
            val r = p.high[station]
            if (r<l) continue
            val count: Int
            val sum: Double
            val sum2: Double
            if (p.solid(station)) {
                count = r-l+1
                sum = (l.toDouble()+r)*count*.5
                sum2 = squares(r.toDouble())-squares(l-1.0)
            } else {
                var n=0
                var a=0.0
                var b=0.0
                for (v in l..r) if (pixels[p.index(station,v)]<0) {
                    n++
                    a+=v
                    b+=v.toDouble()*v
                }
                count=n
                sum=a
                sum2=b
            }
            val fixed=station.toDouble()*count
            sx+=if (vertical) sum else fixed
            sy+=if (vertical) fixed else sum
            xx+=if (vertical) sum2 else fixed*station
            yy+=if (vertical) fixed*station else sum2
            xy+=station*sum
        }
        xx -= sx*sx/p.area
        yy -= sy*sy/p.area
        xy -= sx*sy/p.area
        if (hypot(xx-yy, 2*xy) < (if(review) .40 else .55)*(xx+yy)) return reject("POSE_ISOTROPIC")
        val a = .5*atan2(2*xy,xx-yy)
        val c = cos(a).toFloat()
        val s = sin(a).toFloat()
        val reach = ceil(hypot(p.width.toFloat(),p.height.toFloat())).toInt()+1
        val lo = IntArray(2*reach+1) { reach }
        val hi = IntArray(lo.size) { -reach }
        val count = IntArray(lo.size)
        var first = lo.lastIndex
        var last = 0
        // Preserve the original float products and rounding at half-pixels.
        // Skip exterior runs and use the profile only when it proves full coverage.
        val along = FloatArray(p.cross) { if (vertical) c*it else s*it }
        val across = FloatArray(p.cross) { if (vertical) -s*it else c*it }
        val stride = if (vertical) 1 else p.width
        for (station in 0 until p.length) {
            val fixedU = if (vertical) s*station else c*station
            val fixedV = if (vertical) c*station else -s*station
            val solid = p.solid(station)
            var index=p.index(station,p.low[station])
            for (v in p.low[station]..p.high[station]) {
                if (solid || pixels[index]<0) {
                    val u = reach+Math.round(fixedU+along[v])
                    val h = Math.round(fixedV+across[v])
                    if (lo[u]>h) lo[u]=h
                    if (hi[u]<h) hi[u]=h
                    if (u<first) first=u
                    if (u>last) last=u
                }
                index+=stride
            }
        }
        val length = last-first+1
        fun width(i: Int) = max(0,hi[i]-lo[i]+1)
        val thick = IntArray(length) { width(it+first) }.sortedArray()[length*2/3]
        val report = "axis=$c,$s length=$length thickness=$thick"
        if (if(review) length<96 || thick<20 || length<1.5f*thick || length>9*thick
            else length < 140 || thick < 32 || length !in 2*thick..6*thick)
            return reject("POSE_ASPECT",report)
        // Back-project each pixel centre. Counting splats from a rotated
        // raster would confuse diagonal bin collisions with missing tissue.
        // Only the trunk and the two peduncle windows read occupancy.
        // Include both neighbours used by the five-station mass check.
        val margin = min(length/8, length/6-2)
        val widthPx = p.width
        val heightPx = p.height
        for (i in first+margin..last-margin) {
            val u = i-reach
            val uc = u*c
            val us = u*s
            var occupied = 0
            for (v in lo[i]..hi[i]) {
                val x = Math.round(uc-v*s)
                val y = Math.round(us+v*c)
                if (x in 0 until widthPx && y in 0 until heightPx && pixels[y*widthPx+x] < 0) occupied++
            }
            count[i]=occupied
        }
        val center = (first+last)/2
        // A caudal peduncle can be much narrower than the trunk. Test its
        // occupied cross-sections and both flanks instead of extrapolating
        // trunk width into the tail. Require an eye and a fan at opposite
        // ends below, even when the waist is continuous.
        var narrowEnd = 0
        fun continuousWaist(sign: Int): Boolean {
            val start = if (sign>0) first else last
            val jump = max(2, thick/24)
            fun at(depth: Int) = start+sign*depth
            val begin = length/8
            val stop = length/4
            val waist = (begin..length/5).minBy { width(at(it)) }
            val neck = at(waist)
            val base = at(stop)
            if (width(neck) !in thick/4..(thick*.52f).toInt()) return false
            if (width(base)<width(neck)*1.35f ||
                lo[base]>=lo[neck] || hi[base]<=hi[neck]) return false
            for (d in begin..stop) {
                val u = at(d)
                if (width(u)<thick/4 || count[u]*1.04f<width(u) ||
                    abs(hi[u]-hi[u-sign])>jump || abs(lo[u]-lo[u-sign])>jump) return false
            }
            return true
        }
        // Confirm apparent gaps in oblique bins against occupied native pixels.
        // Every sample must be real, with a shared, solid local centreline. A
        // one-pixel bridge through a damaged body is never sufficient evidence.
        fun solidCore(i:Int):Boolean {
            if (!review || count[i]==0 || width(i)<thick/2) return false
            var previous=Int.MIN_VALUE
            for (k in i-2..i+2) {
                val mid=(hi[k]+lo[k])/2
                if (width(k)<thick/2 || count[k]*10<width(k)*8 ||
                    previous!=Int.MIN_VALUE && abs(mid-previous)>max(2,thick/18)) return false
                for (v in mid-thick/5..mid+thick/5) {
                    val x=Math.round((k-reach)*c-v*s)
                    val y=Math.round((k-reach)*s+v*c)
                    if (x !in 0 until widthPx || y !in 0 until heightPx || pixels[y*widthPx+x]>=0) return false
                }
                previous=mid
            }
            return true
        }
        // Average adjacent oblique bins to avoid rasterisation holes. A disconnected
        // midsection or large lateral bend is not a reliable pose.
        for (i in first+length/6..last-length/6) {
            var mass = 0
            var extent = 0
            for (k in i-2..i+2) {
                mass += count[k]
                extent += width(k)
            }
            val station = i-first
            if (count[i]==0 || extent > mass*1.12f && !solidCore(i))
                return reject("BODY_DISCONTINUOUS","$report station=$station mass=$mass extent=$extent")
            if (mass < 2.4f*thick) {
                val side = when {
                    station < length/4 -> 1
                    last-i < length/4 -> -1
                    else -> 0
                }
                if (side==0 || (narrowEnd!=0 && narrowEnd!=side) ||
                    (narrowEnd==0 && !continuousWaist(side)))
                    return reject("BODY_NARROW_OR_BROKEN","$report station=$station mass=$mass extent=$extent")
                narrowEnd = side
            }
            if (abs(hi[i]+lo[i]-hi[center]-lo[center]) > thick*.8f)
                return reject("POSE_CURVED","$report at=$i")
        }
        fun lum(i: Int): Int {
            val rgb = pixels[i]
            return if (rgb ushr 24 != 255) -1 else
                ((rgb shr 16 and 255)+2*(rgb shr 8 and 255)+(rgb and 255))/4
        }
        var verifiedIris: Offset? = null
        fun eye(sign: Int, verify: Boolean = false): Boolean {
            val r = max(2,thick/16)
            val pupilRings = if (verify) PupilRings(p.width,thick) else null
            // Around a large pupil the first ring can still be black. Require
            // a dark interior plus a closed iris at two successive scales.
            // A stripe, bright edge or cutout boundary cannot supply the ring.
            fun closedIris(i: Int, x: Int, y: Int, pupil: Int): Boolean {
                val inner = max(1,r/2)
                if (lum(i+inner) !in 0..65 || lum(i-inner) !in 0..65 ||
                    lum(i+p.width*inner) !in 0..65 || lum(i-p.width*inner) !in 0..65) return false
                var previous = false
                for (d in r..2*r step max(1,r/4)) {
                    if (x !in d until p.width-d || y !in d until p.height-d) break
                    val k = (d*.7071f).roundToInt()
                    val bright = pupil+68
                    val ring = lum(i+d)>bright && lum(i-d)>bright &&
                        lum(i+p.width*d)>bright && lum(i-p.width*d)>bright &&
                        lum(i+k+p.width*k)>bright && lum(i-k+p.width*k)>bright &&
                        lum(i+k-p.width*k)>bright && lum(i-k-p.width*k)>bright
                    if (ring && previous) return true
                    previous = ring
                }
                return false
            }
            for (i in pixels.indices) {
                if (pixels[i] >= 0) continue
                val x = i % p.width
                val y = i / p.width
                if (x !in r until p.width-r || y !in r until p.height-r) continue
                val u = reach+(x*c+y*s).roundToInt()
                val depth = if (sign>0) last-u else u-first
                if (depth !in length*6/100..length*17/100) continue
                val pupil = lum(i)
                if (pupil !in 0..55 || lum(i+1) !in 0..65 || lum(i-1) !in 0..65 ||
                    lum(i+p.width) !in 0..65 || lum(i-p.width) !in 0..65) continue
                val lateral = abs(y*c-x*s-(hi[u]+lo[u])*.5f)>=r
                if (pupilRings!=null) {
                    if (closedIris(i,x,y,pupil) || pupilRings.matches(x,y,p.height,pupil,::lum)) {
                        verifiedIris = Offset(x+.5f,y+.5f)
                        return true
                    }
                    continue
                }
                if (lateral && minOf(lum(i+r),lum(i-r),lum(i+p.width*r),lum(i-p.width*r))>pupil+68) return true
                if (closedIris(i,x,y,pupil)) return true
            }
            return false
        }
        fun end(sign: Int): End {
            fun station(percent: Int): Int {
                val u = if (sign>0) last-length*percent/100 else first+length*percent/100
                return IntArray(5) { width(u+it-2) }.sortedArray()[2]
            }
            if (review) {
                fun median(range:IntRange)=range.map(::station).sorted()[range.count()/2]
                val head=median(8..22)
                val neck=median(79..87)
                val fan=median(91..96)
                val eye=eye(sign)
                // Independent forward mass and a distal rise after the waist. Do not count
                // a single spurious end pixel or two ratios of the same section as two votes.
                val headMass=head>=thick*.55f && head>=neck*1.25f && median(18..29)>median(68..79)
                val fin=neck>=3 && neck<=thick*(if(eye) .65f else .60f) &&
                    fan>=neck*(if(eye) 1.10f else 1.20f) && median(88..92)>neck
                return End(head,neck,fan,eye,headMass && fin)
            }
            val head = station(12)
            val neck = (79..87).minOf { station(it) }
            val fan = (91..96).maxOf { station(it) }
            val shape = head>=thick*.6f && neck in 1..(thick*.52f).toInt() &&
                fan>=neck*1.35f && head>=neck*1.5f
            return End(head,neck,fan,eye(sign),shape)
        }
        val plus = end(1)
        val minus = end(-1)
        fun score(e: End) = (if (e.eye) 1 else 0) + (if (e.shape) 1 else 0)
        val detail = "$report narrowEnd=$narrowEnd plus=$plus minus=$minus scores=${score(plus)}/${score(minus)} mouth=NOT_RUN gill=NOT_RUN"
        if (plus.shape==minus.shape) return reject("TAIL_AMBIGUOUS",detail)
        if (narrowEnd!=0 && (narrowEnd>0)!=plus.shape) return reject("TAIL_CONFLICT",detail)
        // A single four-ray hit in the fan can be pigmentation. Recheck both
        // ends only if the strict, continuous profile has one unambiguous fan
        // and the weak vote alone points against it. A second iris vetoes motion.
        if (motion && !review && thick>=96 && plus.eye!=minus.eye && plus.eye!=plus.shape) {
            val sign = if (plus.shape) 1 else -1
            if (eye(sign,verify=true) && !eye(-sign,verify=true))
                return Decision(Offset(c,s)*sign.toFloat(),"IRIS_AND_PEDUNCLE",detail,verifiedIris)
        }
        if (review && !plus.eye && !minus.eye && p.width.toLong()*p.height<=FishWorkGrid.PIXELS) {
            val v=Offset(c,s)*(if(plus.shape) 1f else -1f)
            val tip=FlowR2MainLight.from(pixels,p.width,p.height).tip
            if(tip!=null && (tip.x-.5f)*v.x+(tip.y-.5f)*v.y < -.25f)
                return Decision(v,"MASS_AND_M0_FAN",detail)
        }
        if (!plus.eye && !minus.eye) return reject("EYE_CONFLICT_OR_MISSING",detail)
        if (plus.eye==minus.eye || plus.eye!=plus.shape) return reject("EYE_CONFLICT",detail)
        return Decision(Offset(c,s)*(if (plus.eye) 1f else -1f),"NONE",detail)
    }

    /** One sector may be lost to glare. No transparent sample counts as dark.
     * Use the same physical radii for both ends, independent of image rotation. */
    internal class PupilRings(private val width: Int, thickness: Int) {
        private val radii = (thickness/24..thickness/16).map { radius ->
            fun ring(scale: Float) = IntArray(16) { k ->
                val angle = k*Math.PI/8
                (cos(angle)*radius*scale).roundToInt() + width*(sin(angle)*radius*scale).roundToInt()
            }
            arrayOf(ring(.68f),ring(1.22f),ring(1.72f),ring(2.3f))
        }
        private val margin = ceil(thickness/16*2.3).toInt()

        inline fun matches(x: Int, y: Int, height: Int, pupil: Int, lum: (Int)->Int): Boolean {
            if (x !in margin until width-margin || y !in margin until height-margin) return false
            val i = y*width+x
            for ((core,near,far,outer) in radii) {
                var dark = 0
                var iris = 0
                var surround = 0
                for (k in core.indices) {
                    if (lum(i+core[k]) in 0..51) dark++
                    if (lum(i+near[k])>pupil+45 || lum(i+far[k])>pupil+45) iris++
                    if (lum(i+outer[k])>pupil+32) surround++
                    if (minOf(dark,iris,surround)<k) break
                }
                if (minOf(dark,iris,surround)>=15) return true
            }
            return false
        }
    }
}
