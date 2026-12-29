package com.yujian.ai.ui.recognition.v3

import kotlin.math.*

/** Classification uses the upright photograph at the same grid as the cutout.
 * No species, filenames, absolute image positions or attempt state are inputs. */
internal object BodyRepair {
    const val VERSION = 9
    const val MAX_FRINGE = 10
    enum class Action { PROTECT, SOURCE, OCCLUSION, UNCERTAIN }
    data class Region(val gap: BodyProfile.Gap, val pixels: Int, val action: Action,
                      val agreement: Int, val continuation: Int, val contrast: Int, val crossing: Int = 0, val donorShift: Int = 0, val donorInset: Int = 0,
                      val searched: Int = 0, val supported: Int = 0)

    fun distance(a: Int, b: Int): Int =
        abs((a shr 16 and 255)-(b shr 16 and 255)) +
        abs((a shr 8 and 255)-(b shr 8 and 255)) + abs((a and 255)-(b and 255))

    // Opponent channels reject hue discontinuities while tolerating an illumination
    // gradient on a curved foreground object. Neutral shadows alone are insufficient.
    private fun continues(a:Int,b:Int):Boolean {
        fun rg(c:Int)=(c shr 16 and 255)-(c shr 8 and 255)
        fun gb(c:Int)=(c shr 8 and 255)-(c and 255)
        return distance(a,b)<68 || (abs(rg(a))+abs(gb(a))>32 &&
            abs(rg(a)-rg(b))+abs(gb(a)-gb(b))<33 && distance(a,b)<195)
    }

    fun inspect(p: BodyProfile, photo: IntArray, g: BodyProfile.Gap, exterior: ((Int,Int)->Int?)? = null): Region {
        val s = g.side
        var count = 0
        var similar = 0
        var through = 0
        var contrast = 0
        var separated = 0
        var foreground = 0
        var crossing = 0
        // Estimate the local tangent from both sides, independent of the notch.
        fun mid(x:Int) = (p.edge(1,x)+p.edge(-1,x))*.5f
        val slope = (mid(g.right)-mid(g.left))/(g.right-g.left)
        fun probe(x:Int,y:Int,delta:Int):Int? {
            val u = x-(slope*delta).roundToInt()
            val v = y+delta
            if (u in 0 until p.length && v in 0 until p.cross) return photo[p.index(u,v)]
            return if (p.vertical) exterior?.invoke(v,u) else exterior?.invoke(u,v)
        }
        val inset = max(2,p.thickness/28)
        if (!g.safe) return Region(g,0,Action.PROTECT,0,0,0)
        val flank=max(1,min(inset,min(g.left,p.length-1-g.right)))
        fun shoulder(x:Int) = probe(x,p.edge(s,x),s*inset)
        val bgA = shoulder(g.left-flank) ?: return Region(g,0,Action.PROTECT,0,0,0)
        val bgB = shoulder(g.right+flank) ?: return Region(g,0,Action.PROTECT,0,0,0)
        for (x in g.left+1 until g.right) {
            val y = p.edge(s,x)
            val target = p.target(g,x)
            val span = (target-y)*s
            if (span <= 0) continue
            val far = target+s*inset
            val near = y-s*inset
            if (target !in 0 until p.cross || near !in 0 until p.cross)
                return Region(g,0,Action.PROTECT,0,0,0)
            val inside = photo[p.index(x,near)]
            val outside = probe(x,target,far-target) ?: return Region(g,0,Action.PROTECT,0,0,0)
            val beyond = probe(x,target,s*inset*3)
            val centre = photo[p.index(x,y+s*((span+1)/2))]
            val diff = distance(inside,centre)
            if (distance(centre,bgA)>75 && distance(centre,bgB)>75) foreground += span
            // Require a continuous foreign surface across the predicted boundary,
            // separated from fish material at two inward depths.
            val inner = probe(x,y,-s*inset*2)
            if (beyond!=null && inner!=null) {
                // Opponent curvature cancels additive shading. The change must have
                // the same direction throughout the notch and beyond its rim.
                fun chroma(c:Int) = (c shr 16 and 255)+(c and 255)-2*(c shr 8 and 255)
                val base = (chroma(inner)+chroma(inside))/2
                val direction = (chroma(centre)-base).sign
                fun foreign(c:Int) = direction*(chroma(c)-base)>24
                if (foreign(centre) && foreign(photo[p.index(x,target)]) &&
                    foreign(outside) && foreign(beyond) &&
                    abs(chroma(inner)-chroma(inside))<36) crossing += span
            }
            if (diff < 62) similar += span
            if (continues(centre,outside) && continues(centre,photo[p.index(x,target)])) through += span
            if (distance(centre,outside) > 95) separated += span
            contrast += span*diff
            count += span
        }
        if (count == 0) return Region(g,0,Action.UNCERTAIN,0,0,0)
        val strong = g.depth*10 >= p.thickness && abs(slope)<.5f &&
            crossing*2>=count && through*5>=3*count && similar*3<=count &&
            contrast/count>90 && foreground*3>=count
        val action = when {
            // Shallow valleys between fins expose the scene too. Colour alone
            // cannot distinguish these valleys from an overlapping foreground.
            g.depth*10 < p.thickness && crossing*2 < count && similar*5 < 4*count -> Action.UNCERTAIN
            strong -> Action.OCCLUSION
            similar*5 >= 4*count && separated*4 >= 3*count -> Action.SOURCE
            foreground*2 >= count && through*5 >= 3*count && similar*3 <= count && contrast/count > 90 -> Action.OCCLUSION
            else -> Action.UNCERTAIN
        }
        return Region(g,count,action,similar*100/count,through*100/count,contrast/count,crossing*100/count)
    }

    fun withinBudget(visible: Int, unknown: Int, repaired: Int): Boolean {
        if (visible <= 0 || repaired <= 0 || unknown < repaired) return false
        val total = visible.toLong() + unknown
        return unknown*100L <= total*15 && repaired*100L <= total*8
    }

    // T counts original and unknown pixels once. The expanded tier is only a search
    // ceiling. A real donor, both anchors and independent seam review must still pass.
    internal fun displayBudget(visible:Int, unknown:Int, texture:Int, strong:Boolean):Boolean {
        if (visible<=0 || texture<=0 || texture>unknown) return false
        val t=visible.toLong()+unknown
        return unknown*100L<=t*(if(strong) 25 else 20) &&
            texture*100L<=t*(if(strong) 15 else 12)
    }

    data class Changes(val source: Int, val removed: Int, val unknown: Int, val texture: Int,
                       val regions: List<Region>, val donors: List<Pair<Int,Int>>, val cleaned: Int = 0, val support:BooleanArray? = null)

    // Only within a verified, donor-backed occlusion. The outer strip must belong to
    // the same material as the occluder and separate sharply from two inner samples.
    internal fun contaminatedDepth(edge: (Int) -> Int, limit: Int): Int {
        val outer = edge(-1)
        val inner = edge(limit + 2)
        val deeper = edge(limit + 4)
        // Highlights can invert luminance across a finger. Require a continuous
        // opponent-channel step at two exterior and two stable interior depths.
        fun opponent(c: Int) = (c shr 16 and 255) + (c and 255) - 2*(c shr 8 and 255)
        val baseline = (opponent(inner) + opponent(deeper))/2
        val sign = (opponent(outer) - baseline).sign
        fun response(k: Int) = sign*(opponent(edge(k))-baseline)
        // JPEG and subpixel coverage often spread the transition across several
        // depths. Measure a ramp against both flanks, then require spatial support.
        if (limit >= 5 && abs(opponent(inner)-opponent(deeper)) <= 22 &&
            min(response(-1),response(-4)) >= 28 && response(0) >= 22 &&
            max(response(-1),response(-4)) <= 3 * response(0)) {
            val cutoff = max(12, min(response(-1),response(-4)) / 4)
            var k = 0
            while (k <= limit && response(k) > cutoff) {
                if (k > 0 && response(k) > response(k-1) + 12) return 0
                k++
            }
            if (k in 1..limit && abs(response(k)) <= cutoff && abs(response(k+1)) <= cutoff &&
                response(0) - response(k) >= 17) return k
        }
        if (limit >= 4 && abs(opponent(inner)-opponent(deeper)) <= 16 &&
            min(response(-1),response(-4)) >= 22 && distance(inner,outer) > 50) {
            var count = 0
            while (count <= limit && response(count) > 15) count++
            if (count in 1..limit && abs(response(count)) < 14 && abs(response(count+1)) < 14)
                return count
        }
        if (distance(inner, deeper) > 50 || distance(inner, outer) < 85) return 0
        var n = 0
        while (n < limit && distance(edge(n), outer) < 48 && distance(edge(n), inner) > 65) n++
        if (n == 0 || distance(edge(n), inner) > 48 || distance(edge(n), edge(n - 1)) < 55) return 0
        return n
    }

    // The edge may be a compressed, nearly neutral highlight. Compare adjacent
    // *aligned* profiles at the same signed depth, never bridge a protected gap.
    internal fun fringeSupport(sample: (Int,Int) -> Int, limit: Int): Int {
        fun chroma(c: Int) = (c shr 16 and 255) + (c and 255) - 2*(c shr 8 and 255)
        fun field(d: Int): Int = (-2..2).sumOf { chroma(sample(it,d)) } / 5
        val core = (field(limit+2) + field(limit+4))/2
        val sign = (field(-3)-core).sign
        fun response(d:Int) = sign*(field(d)-core)
        if (abs(field(limit+2)-field(limit+4))>16 ||
            min(response(-3),response(-1)) < 24 || response(0) < 21) return 0
        val threshold = max(10, response(-1)/4)
        var k = 0
        while (k <= limit && response(k) > threshold) k++
        if (k !in 1..limit || abs(response(k+1))>threshold || response(0)-response(k)<15) return 0
        val local = (chroma(sample(0,limit+2)) + chroma(sample(0,limit+4)))/2
        if (abs(local-core)>24 || sign*(chroma(sample(0,0))-local)<12) return 0
        return k
    }

    // A warm reflection on the occluder may have nearly zero curvature in
    // R+B-2G. Test the full chroma vector instead, but only inside the
    // donor-backed arc and with independent support on both flanks.
    internal fun edgeRamp(sample: (Int,Int)->Int, limit: Int): Int {
        if (limit < 5) return 0
        fun rg(c: Int) = (c shr 16 and 255) - (c shr 8 and 255)
        fun bg(c: Int) = (c and 255) - (c shr 8 and 255)
        fun delta(a: Int,b: Int) = abs(rg(a)-rg(b))+abs(bg(a)-bg(b))
        val outside=sample(0,-3)
        val inside=sample(0,limit+2)
        val red=rg(outside)-rg(inside)
        val blue=bg(outside)-bg(inside)
        if (red*red+blue*blue < 40*40 || distance(inside,outside)<90) return 0
        var depth=0
        for (x in -1..1) {
            val a=sample(x,-3)
            val b=sample(x,limit+2)
            if (delta(a,outside)>16 || delta(b,inside)>16 ||
                delta(a,sample(x,-1))>15 || delta(b,sample(x,limit+4))>14) return 0
            val dr=rg(a)-rg(b)
            val db=bg(a)-bg(b)
            val norm=dr*dr+db*db
            if (norm<32*32) return 0
            var prev=120
            var k=0
            while (k<=limit) {
                val c=sample(x,k)
                val r=rg(c)-rg(b)
                val u=bg(c)-bg(b)
                val fraction=100*(r*dr+u*db)/norm
                if (abs(r*db-u*dr)>12*(abs(dr)+abs(db)) ||
                    fraction>prev+7 || fraction< -12 || (k==0 && fraction<65)) return 0
                if (fraction<=16) break
                prev=fraction
                k++
            }
            if (k !in 1..limit || delta(sample(x,k),b)>12 || delta(sample(x,k+1),b)>12) return 0
            if (x==-1) depth=k
            if (abs(k-depth)>1) return 0
            if (x==0) depth=k
        }
        return depth
    }

    // A reflective rim can sit just inside a confirmed foreign surface. It
    // must be continuous with that surface and end on stable fish colour.
    internal fun specularDepth(edge: (Int) -> Int, depth: Int, limit: Int): Int {
        if (depth !in 1 until limit) return depth
        fun luma(c: Int) = ((c shr 16 and 255)+2*(c shr 8 and 255)+(c and 255))/4
        val inner = edge(limit+2)
        if (distance(inner,edge(limit+4))>55) return depth
        val ref = luma(inner)
        val peak = edge(depth)
        val r = peak shr 16 and 255
        val g = peak shr 8 and 255
        val b = peak and 255
        if (luma(peak)<max(205,ref+40) || maxOf(r,g,b)-minOf(r,g,b)>54) return depth
        var end = depth+1
        while (end<limit && luma(edge(end))>ref+24) end++
        return if (distance(inner,edge(end))<=55 && distance(inner,edge(end+1))<=55) end else depth
    }

    /** All sample reads come from photo and the original profile. No repaired pixel can seed another. */
    fun correct(p: BodyProfile, photo: IntArray, display: IntArray, texture: Boolean, contact:Contact? = null, expired:()->Boolean = { false }, snapshot:IntArray?=null, exterior: ((Int,Int)->Int?)? = null): Changes {
        require(photo.size == p.width*p.height && photo.size == display.size && display !== photo)
        val regions = p.gaps().mapTo(ArrayList()) { g ->
            val region=inspect(p,photo,g,exterior)
            if (contact!=null && region.action==Action.OCCLUSION &&
                (g.left+1 until g.right).none { x ->
                    val t=p.target(g,x)
                    t in 0 until p.cross && contact.mask[p.index(x,t)]
                }) region.copy(action=Action.UNCERTAIN) else region
        }
        val original=if(contact!=null) snapshot?.also {
            require(it!==display && it.size==display.size)
        } ?: display.clone() else display
        fun searchable(visible:Int, unknown:Int, texture:Int) =
            if (contact==null) withinBudget(visible,unknown,texture) else displayBudget(visible,unknown,texture,true)
        val donorPixels=if(contact!=null) BooleanArray(display.size) else null
        val unknown = if (contact==null) regions.filter { it.action==Action.OCCLUSION }.sumOf { it.pixels }
        else {
            val union=java.util.BitSet(display.size)
            for (region in regions) if (region.action==Action.OCCLUSION) {
                val g=region.gap
                for (x in g.left+1 until g.right) {
                    val start=p.edge(g.side,x)
                    for (j in 1..(p.target(g,x)-start)*g.side) {
                        val i=p.index(x,start+j*g.side)
                        if (original[i]>=0) union.set(i)
                    }
                }
            }
            union.cardinality()
        }
        val donors = ArrayList<Pair<Int, Int>>()
        var restored = 0
        var removed = 0
        var filled = 0
        var cleaned = 0
        val avoid = BooleanArray(p.length)
        for ((gap) in regions) avoid.fill(true,gap.left,gap.right+1)
        // Reject a shallow attached fringe only with both an exterior match and an abrupt
        // inward colour transition, bracketed by continuous, mutually similar body samples.
        for (s in intArrayOf(-1,1)) {
            val reach = max(4,p.thickness/12)
            for (x in reach until p.length-reach) {
                if (avoid[x] || p.protected(x) || p.protected(x-reach) || p.protected(x+reach)) continue
                val a = p.edge(s,x-reach)
                val b = p.edge(s,x+reach)
                val y = p.edge(s,x)
                val depth = (y-(a+b)/2)*s
                if (depth !in 3..p.thickness/18 || abs(a-b) > reach/3 || y+4*s !in 0 until p.cross) continue
                val outside = photo[p.index(x,y+s*4)]
                val inside = photo[p.index(x,y-s*(depth+3))]
                val before = photo[p.index(x-reach,a-3*s)]
                val after = photo[p.index(x+reach,b-3*s)]
                if (distance(before,inside)>48 || distance(after,inside)>48 || distance(inside,outside)<115) continue
                var valid = true
                for (i in 0 until depth) {
                    val at=p.index(x,y-i*s)
                    if (distance(photo[at],outside)>45 || contact!=null && !contact.mask[at]) valid=false
                }
                if ((removed+depth)*100L <= p.area*3L && valid && distance(photo[p.index(x,y-depth*s)],inside)<52) {
                    for (i in 0 until depth) display[p.index(x,y-i*s)] = 0
                    removed += depth
                    avoid[x] = true
                }
            }
        }
        for ((g, pixels, action) in regions) {
            if (expired()) break
            if (action != Action.SOURCE || (restored+pixels)*100L > p.area*(if(contact!=null) 8L else 3L)) continue
            for (x in g.left+1 until g.right) {
                val start = p.edge(g.side,x)
                val reference = photo[p.index(x,start-g.side*3)]
                for (j in 1..(p.target(g,x)-start)*g.side) {
                    val i = p.index(x,start+j*g.side)
                    if (distance(photo[i],reference)>72 || contact?.mask?.get(i)==true) break
                    display[i] = photo[i]
                    restored++
                }
            }
        }
        if (texture) for ((regionIndex,region) in regions.withIndex()) {
            if (expired()) break
            val (g,pixels,action) = region
            if (unknown*100L <= p.area+unknown && (region.crossing<50 || g.depth*10<p.thickness)) continue
            if (action != Action.OCCLUSION ||
                !searchable(p.area+restored-removed,unknown+cleaned,filled+pixels+cleaned)) continue
            val s = g.side
            var best = Int.MAX_VALUE
            var dx = 0
            var offset = 0
            val span = g.right-g.left
            // Cache the target arc once. Reject coarse candidates using actual kernel taps.
            // Full-width refinement is compulsory even if every coarse probe succeeded.
            val depths = IntArray(span) { t ->
                val x=g.left+t
                ((p.target(g,x)-p.edge(s,x))*s).coerceAtLeast(0)
            }
            var searches = 0
            var validDonors = 0
            val slopeLimit=max(3,p.thickness/30)
            // Support for a fixed column and inset is a prefix. Grow it lazily
            // and remember the first forbidden tap. The cache is per candidate:
            // the next region has a new avoid mask and may not reuse a donor.
            // A single forbidden station invalidates all four donor depths.
            // Prefix counts avoid scanning the same forbidden interval again.
            val forbidden=IntArray(p.length+1)
            for (u in 1 until p.length-1) {
                val bad=p.protected(u) || avoid[u] || abs(p.edge(s,u+1)-p.edge(s,u-1))>slopeLimit
                forbidden[u+1]=forbidden[u]+if (bad) 1 else 0
            }
            val seenDepth=IntArray(p.length*4)
            val stepIn=max(2,p.thickness/32)
            val stride=if(p.vertical) s else s*p.width
            fun legal(x:Int, u:Int, extra:Int):Boolean {
                val d=depths[x-g.left]
                if (d==0) return true
                val edge=p.edge(s,u)
                if (2*(d+6+extra) >= abs(p.edge(-s,u)-edge)) return false
                val key=u*4+extra/stepIn
                val done=seenDepth[key]
                val needed=d+5
                if (done<0) return done.inv()>=needed
                if (done>=needed) return true
                var pos=p.index(u,edge-s*(2+extra+done))
                for (j in done until needed) {
                    val c=photo[pos]
                    if (contact?.donor(pos,original)==false || display[pos] ushr 24 != 255 ||
                        ((c shr 16 and 255)+2*(c shr 8 and 255)+(c and 255))/4 !in 22..235) {
                        seenDepth[key]=j.inv()
                        return false
                    }
                    pos-=stride
                }
                seenDepth[key]=needed
                return true
            }
            for (sign in intArrayOf(-1,1)) for (step in 0..(if(contact!=null) 59 else 31)) for (layer in 0..3) {
                val extra = layer*stepIn
                val shift = sign*(span+3+(step/2)*max(2,p.thickness/10)+(step%2)*max(1,p.thickness/20))
                if (abs(shift)>p.thickness*(if(contact!=null) 3 else 2) ||
                    abs(shift)>p.thickness*2 && (dx!=0 || g.left+shift<p.length/6 || g.right+shift>p.length*5/6) || g.left+shift<1 || g.right+shift>=p.length-1) continue
                searches++
                if (forbidden[g.right+shift]!=forbidden[g.left+1+shift]) continue
                val mid=g.left+span/2
                if (!legal(mid,mid+shift,extra) || !legal(g.right-1,g.right-1+shift,extra)) continue
                var cost = 0
                var count = 0
                var outliers = 0
                for (x in g.left+1 until g.right) {
                    val u = x+shift
                    if (!legal(x,u,extra)) { cost=Int.MAX_VALUE; break }
                    val d=depths[x-g.left]
                    if (d<1) continue
                    val inside = p.edge(s,u)-s*(d+4+extra)
                    val ref = photo[p.index(x,p.edge(s,x)-3*s)]
                    val src = photo[p.index(u,inside)]
                    // Compare chromatic residuals after removing the common lighting offset.
                    // Keep the original RGB distance as an independent outlier check.
                    fun mismatch(a:Int,b:Int):Int {
                        val r=(a shr 16 and 255)-(b shr 16 and 255)
                        val g=(a shr 8 and 255)-(b shr 8 and 255)
                        val blue=(a and 255)-(b and 255)
                        val bias=((r+g+blue)/3).coerceIn(-24,24)
                        return abs(r-bias)+abs(g-bias)+abs(blue-bias)+abs(bias)
                    }
                    val diff = distance(ref,src)
                    if (diff>152) outliers++
                    val nextRef = photo[p.index(x,p.edge(s,x)-4*s)]
                    val nextSrc = photo[p.index(u,inside-s)]
                    val gradient = abs(distance(ref,nextRef)-distance(src,nextSrc))
                    cost += (mismatch(ref,src) + mismatch(nextRef,nextSrc))/2 + gradient/2
                    count++
                }
                if (cost==Int.MAX_VALUE || count<3 || outliers*10>count) continue
                validDonors++
                val score = cost/count + 12*abs(shift)/p.thickness
                if (score<best && cost/count<92) { best=score; dx=shift; offset=extra }
            }
            regions[regionIndex] = region.copy(searched=searches, supported=validDonors)
            if (dx==0) continue
            // Validate every pixel before committing this region, including the seam.
            val strip = IntArray(span)
            if (region.crossing >= 60) for (x in g.left+1 until g.right) {
                val start = p.edge(s,x)
                val limit = (p.thickness / 20).coerceIn(1, MAX_FRINGE)
                if (depths[x-g.left] < 4 || (start - s*(limit+4)) !in 0 until p.cross) continue
                strip[x-g.left] = contaminatedDepth({ k -> photo[p.index(x,start-s*k)] },limit)
                if (x-2 > g.left && x+2 < g.right && (x-2..x+2).all { u ->
                        val y = p.edge(s,u)
                        !p.protected(u) && abs(y-start) <= 3 &&
                            depths[u-g.left] >= 4 && y in limit+4 until p.cross-limit-4
                    }) {
                    val aligned = { u:Int,k:Int -> photo[p.index(x+u,p.edge(s,x+u)-s*k)] }
                    val n = max(strip[x-g.left], fringeSupport(aligned,limit))
                    strip[x-g.left] = if (n==0) edgeRamp(aligned,limit) else n
                }
            }
            // A slow JPEG ramp can fall between two independently certified
            // strips. Only bridge short runs where the foreign opponent signal
            // persists across the original seam and decays toward the interior.
            val support = strip.clone()
            val radius = min(6,p.thickness/24)
            if (region.crossing>=60) for (x in g.left+2 until g.right-1) {
                val t = x-g.left
                val y = p.edge(s,x)
                val limit = (p.thickness / 20).coerceIn(1, MAX_FRINGE)
                if (support[t]!=0 || y !in limit+4 until p.cross-limit-4 ||
                    depths[t]<4) continue
                val l = (1..min(radius,t)).firstOrNull { support[t-it]>0 } ?: continue
                val r = (1..min(radius,span-t-1)).firstOrNull { support[t+it]>0 } ?: continue
                if (l+r>radius || abs(p.edge(s,x-l)-y)>3 || abs(p.edge(s,x+r)-y)>3) continue
                fun chroma(k: Int): Int {
                    val c = photo[p.index(x,y-s*k)]
                    return (c shr 16 and 255)+(c and 255)-2*(c shr 8 and 255)
                }
                val body = (chroma(limit+2)+chroma(limit+4))/2
                val sign = (chroma(-2)-body).sign
                fun strength(k: Int) = sign*(chroma(k)-body)
                if (minOf(strength(-2),strength(0),strength(1))<24 ||
                    abs(chroma(limit+2)-chroma(limit+4))>20) continue
                var k = 0
                while (k<limit && strength(k)>12) k++
                if (k in 2..limit && abs(strength(k))<=12 && abs(strength(k+1))<=12)
                    strip[t]=min(k,max(support[t-l],support[t+r])+1)
            }
            for (x in g.left+2 until g.right-1) {
                val t = x-g.left
                if (strip[t-1]==0 || strip[t+1]==0 || strip[t]==0) continue
                val start = p.edge(s,x)
                val limit = (p.thickness / 20).coerceIn(1, MAX_FRINGE)
                strip[t] = specularDepth({ k -> photo[p.index(x,start-s*k)] },strip[t],limit)
            }
            // Require support on BOTH sides for achromatic specular pixels.
            // These may have no useful chroma at the crest of the reflection.
            val certified = strip.clone()
            for (x in g.left+2 until g.right-1) {
                val t = x-g.left
                val n = certified[t]
                val adj = min(certified[t-1],certified[t+1])
                if (n==0 || adj<=n || adj>MAX_FRINGE) continue
                val y = p.edge(s,x)
                if (y !in adj+2 until p.cross-adj-2) continue
                fun light(k:Int):Int {
                    val c = photo[p.index(x,y-s*k)]
                    return ((c shr 16 and 255)+2*(c shr 8 and 255)+(c and 255))/4
                }
                if (light(n)>210 && light(n)-max(light(adj),light(adj+1))>40 &&
                    light(n-1)>200 && abs(light(adj)-light(adj+1))<20) strip[t] = adj
            }
            // Refine rib phase with a bounded affine shift, then one local
            // pixel either side. Validate the complete footprint, not its box.
            val rowShift=IntArray(span) { dx }
            if (contact!=null) {
                var prev=dx
                for (x in g.left+1 until g.right) {
                    val d=depths[x-g.left]
                    if (d<=0) continue
                    val center=x-(g.left+g.right)/2
                    val ref=photo[p.index(x,p.edge(s,x)-s*3)]
                    var score=Int.MAX_VALUE
                    for (scale in -1..1) for (fine in -1..1) {
                        val shift=dx+(center*scale*.06f).roundToInt()+fine
                        val u=x+shift
                        if (u !in 1 until p.length-1 || avoid[u] || p.protected(u) ||
                            abs(shift-prev)>1 || !legal(x,u,offset)) continue
                        val at=p.index(u,p.edge(s,u)-s*(d+4+offset))
                        val cost=distance(ref,photo[at])+9*abs(shift-prev)+3*abs(shift-dx)
                        if (cost<score) { score=cost;rowShift[x-g.left]=shift }
                    }
                    if (score==Int.MAX_VALUE) { rowShift[x-g.left]=0; break }
                    prev=rowShift[x-g.left]
                }
                if (rowShift.any { it==0 }) continue
            }
            fun visit(write: Boolean): Boolean {
                for (x in g.left+1 until g.right) {
                    val start = p.edge(s,x)
                    val depth = depths[x-g.left]
                    if (depth==0) continue
                    val normal = if (p.vertical) s else s*p.width
                    val inset = maxOf(3,p.thickness/24,strip[x-g.left]+2)
                    val near = photo[p.index(x,start-s*inset)]
                    val reference = mix(near,photo[p.index(x,start-s*(inset+2))],.5f)
                    // Keep the lighting field continuous along the notch, even
                    // when two neighbours have different decontamination depths.
                    fun flank(u: Int): Int {
                        val depthIn = maxOf(inset,strip[u-g.left]+2)
                        return photo[p.index(u,p.edge(s,u)-s*depthIn)]
                    }
                    val base = if (!write) 0 else if (x>g.left+1 && x<g.right-1)
                        mix(reference,mix(flank(x-1),flank(x+1),.5f),.48f) else reference
                    for (j in 1..depth) {
                        val u=x+rowShift[x-g.left]
                        val donor = p.index(u,p.edge(s,u)-s*(4+offset+depth-j))
                        if (contact!=null && !write) for (tap in -2..2) {
                            val at=donor+normal*tap
                            if (!contact.donor(at,original) || display[at]!=original[at]) return false
                        }
                        if(write && donorPixels!=null) for (tap in -2..2) donorPixels[donor+normal*tap]=true
                        val rgb = photo[donor]
                        val lum = ((rgb shr 16 and 255)+2*(rgb shr 8 and 255)+(rgb and 255))/4
                        if (display[donor] ushr 24 != 255 || lum !in 22..235) return false
                        if (write) {
                            val dst = p.index(x,start+j*s)
                            // Transfer local detail, not the donor's low frequency shading.
                            val smooth = mix(mix(photo[donor-normal],photo[donor+normal],.5f),
                                mix(photo[donor-normal*2],photo[donor+normal*2],.5f),.5f)
                            val tone = mix(base,smooth,.20f+.35f*min(1f,j/8f))
                            fun detail(shift:Int):Int {
                                val residual=linear[rgb shr shift and 255]-linear[smooth shr shift and 255]
                                val c=linear[tone shr shift and 255]+residual.coerceIn(-.16f,.16f)
                                return srgb[(c*4096).roundToInt().coerceIn(0,4096)] shl shift
                            }
                            val sampled=-0x1000000 or detail(16) or detail(8) or detail(0)
                            if (j==1) {
                                // A former antialiased boundary now lies inside the fish.
                                val seam = p.index(x,start)
                                val t = x - g.left
                                val n = if (t+1 < span && strip[t-1] > 0 && strip[t+1] > 0)
                                    minOf(strip[t], max(strip[t-1],strip[t+1])+1) else 0
                                if (n > 0 && searchable(p.area+restored-removed, unknown+cleaned+n, filled+pixels+cleaned+n)) {
                                    for (k in 0 until n) display[p.index(x,start-s*k)] =
                                        mix(base, sampled, (n-k)*.78f/n)
                                    cleaned += n
                                } else if (display[seam] ushr 24 < 255) display[seam] = near
                            }
                            display[dst] = if (j<4) mix(base,sampled,.40f+j*.15f) else sampled
                        }
                    }
                }
                return true
            }
            if (visit(false) && !expired()) {
                visit(true)
                regions[regionIndex] = regions[regionIndex].copy(donorShift=dx, donorInset=4+offset)
                filled += pixels
                avoid.fill(true,g.left+dx,g.right+dx+1)
                for(t in rowShift.indices) avoid[g.left+t+rowShift[t]]=true
                donors.add((g.left+dx) to (g.right+dx))
            }
        }
        return Changes(restored,removed,unknown,filled,regions,donors,cleaned,donorPixels)
    }

    private val linear = FloatArray(256) {
        val n=it/255f
        if (n<=.04045f) n/12.92f else ((n+.055f)/1.055f).pow(2.4f)
    }
    private val srgb = IntArray(4097) {
        val n=it/4096f
        (255*(if(n<=.0031308f) n*12.92f else 1.055f*n.pow(1f/2.4f)-.055f)).roundToInt()
    }

    fun mix(a: Int, b: Int, f: Float): Int {
        fun component(shift: Int): Int {
            val c=linear[a shr shift and 255]
            val d=linear[b shr shift and 255]
            return srgb[((c+(d-c)*f)*4096).roundToInt().coerceIn(0,4096)] shl shift
        }
        return (a and -0x1000000) or component(16) or component(8) or component(0)
    }
}
