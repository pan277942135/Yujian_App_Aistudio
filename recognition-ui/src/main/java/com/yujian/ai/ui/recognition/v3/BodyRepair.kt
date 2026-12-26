package com.yujian.ai.ui.recognition.v3

import kotlin.math.*

/** Classification uses the upright photograph at the same grid as the cutout.
 * No species, filenames, absolute image positions or attempt state are inputs. */
internal object BodyRepair {
    const val VERSION = 1
    enum class Action { PROTECT, SOURCE, OCCLUSION, UNCERTAIN }
    data class Region(val gap: BodyProfile.Gap, val pixels: Int, val action: Action,
                      val agreement: Int, val continuation: Int, val contrast: Int)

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

    fun inspect(p: BodyProfile, photo: IntArray, g: BodyProfile.Gap): Region {
        val s = g.side
        var count = 0
        var similar = 0
        var through = 0
        var contrast = 0
        var separated = 0
        var foreground = 0
        val inset = max(2,p.thickness/28)
        if (!g.safe) return Region(g,0,Action.PROTECT,0,0,0)
        val flank=max(1,min(inset,min(g.left,p.length-1-g.right)))
        val shoulderA = p.edge(s,g.left-flank)+s*inset
        val shoulderB = p.edge(s,g.right+flank)+s*inset
        if (shoulderA !in 0 until p.cross || shoulderB !in 0 until p.cross)
            return Region(g,0,Action.PROTECT,0,0,0)
        val bgA=photo[p.index(g.left-flank,shoulderA)]
        val bgB=photo[p.index(g.right+flank,shoulderB)]
        for (x in g.left+1 until g.right) {
            val y = p.edge(s,x)
            val target = p.target(g,x)
            val span = (target-y)*s
            if (span <= 0) continue
            val far = target+s*inset
            val near = y-s*inset
            if (far !in 0 until p.cross || near !in 0 until p.cross)
                return Region(g,0,Action.PROTECT,0,0,0)
            val inside = photo[p.index(x,near)]
            val outside = photo[p.index(x,far)]
            val centre = photo[p.index(x,y+s*((span+1)/2))]
            val diff = distance(inside,centre)
            if (distance(centre,bgA)>75 && distance(centre,bgB)>75) foreground += span
            if (diff < 62) similar += span
            if (continues(centre,outside) && continues(centre,photo[p.index(x,target)])) through += span
            if (distance(centre,outside) > 95) separated += span
            contrast += span*diff
            count += span
        }
        if (count == 0) return Region(g,0,Action.UNCERTAIN,0,0,0)
        val action = when {
            similar*5 >= 4*count && separated*4 >= 3*count -> Action.SOURCE
            foreground*2 >= count && through*5 >= 3*count && similar*3 <= count && contrast/count > 90 -> Action.OCCLUSION
            else -> Action.UNCERTAIN
        }
        return Region(g,count,action,similar*100/count,through*100/count,contrast/count)
    }

    fun withinBudget(visible: Int, unknown: Int, repaired: Int): Boolean {
        if (visible <= 0 || repaired <= 0 || unknown < repaired) return false
        val total = visible.toLong() + unknown
        return unknown*100L <= total*15 && repaired*100L <= total*8
    }

    data class Changes(val source: Int, val removed: Int, val unknown: Int, val texture: Int,
                       val regions: List<Region>, val donors: List<Pair<Int,Int>>)

    /** All sample reads come from photo and the original profile. No repaired pixel can seed another. */
    fun correct(p: BodyProfile, photo: IntArray, display: IntArray, texture: Boolean): Changes {
        require(photo.size == p.width*p.height && photo.size == display.size && display !== photo)
        val regions = p.gaps().map { inspect(p,photo,it) }
        val unknown = regions.filter { it.action == Action.OCCLUSION }.sumOf { it.pixels }
        val donors = ArrayList<Pair<Int, Int>>()
        var restored = 0
        var removed = 0
        var filled = 0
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
                    if (distance(photo[p.index(x,y-i*s)],outside)>45) valid=false
                }
                if ((removed+depth)*100L <= p.area*3L && valid && distance(photo[p.index(x,y-depth*s)],inside)<52) {
                    for (i in 0 until depth) display[p.index(x,y-i*s)] = 0
                    removed += depth
                    avoid[x] = true
                }
            }
        }
        for ((g, pixels, action) in regions) {
            if (action != Action.SOURCE || (restored+pixels)*100L > p.area*3L) continue
            for (x in g.left+1 until g.right) {
                val start = p.edge(g.side,x)
                val reference = photo[p.index(x,start-g.side*3)]
                for (j in 1..(p.target(g,x)-start)*g.side) {
                    val i = p.index(x,start+j*g.side)
                    if (distance(photo[i],reference)>72) break
                    display[i] = photo[i]
                    restored++
                }
            }
        }
        if (texture && unknown*100L > p.area+unknown) for ((g,pixels,action) in regions) {
            if (action != Action.OCCLUSION ||
                !withinBudget(p.area+restored-removed,unknown,filled+pixels)) continue
            val s = g.side
            var best = Int.MAX_VALUE
            var dx = 0
            val span = g.right-g.left
            // Search a bounded set of translations. Donor depth follows the local contour.
            for (sign in intArrayOf(-1,1)) for (step in 0..7) {
                val shift = sign*(span+3+step*max(2,p.thickness/18))
                if (abs(shift)>p.thickness || g.left+shift<1 || g.right+shift>=p.length-1) continue
                var cost = 0
                var count = 0
                for (x in g.left+1 until g.right) {
                    val u = x+shift
                    if (p.protected(u) || avoid[u]) { cost=Int.MAX_VALUE; break }
                    val end = p.target(g,x)
                    val d = (end-p.edge(s,x))*s
                    val inside = p.edge(s,u)-s*(d+4)
                    if (d<1) continue
                    if (2*(d+5) >= abs(p.edge(-s,u)-p.edge(s,u))) { cost=Int.MAX_VALUE; break }
                    val ref = photo[p.index(x,p.edge(s,x)-3*s)]
                    val src = photo[p.index(u,inside)]
                    val diff = distance(ref,src)
                    if (diff>152) { cost=Int.MAX_VALUE; break }
                    val nextRef = photo[p.index(x,p.edge(s,x)-4*s)]
                    val nextSrc = photo[p.index(u,inside-s)]
                    val gradient = abs(distance(ref,nextRef)-distance(src,nextSrc))
                    cost += diff + distance(nextRef,nextSrc) + gradient/2
                    count++
                }
                if (cost==Int.MAX_VALUE || count<3) continue
                val score = cost/count + 12*abs(shift)/p.thickness
                if (score<best && score<118) { best=score; dx=shift }
            }
            if (dx==0) continue
            // Validate every pixel before committing this region, including the seam.
            fun visit(write: Boolean): Boolean {
                for (x in g.left+1 until g.right) {
                    val start = p.edge(s,x)
                    val depth = (p.target(g,x)-start)*s
                    for (j in 1..depth) {
                        val donor = p.index(x+dx,p.edge(s,x+dx)-s*(4+depth-j))
                        val rgb = photo[donor]
                        val lum = ((rgb shr 16 and 255)+2*(rgb shr 8 and 255)+(rgb and 255))/4
                        if (display[donor] ushr 24 != 255 || lum !in 22..235) return false
                        if (write) {
                            val dst = p.index(x,start+j*s)
                            // Transfer local detail, not the donor's low frequency shading.
                            val normal = if (p.vertical) s else s*p.width
                            val near = photo[p.index(x,start-s*2)]
                            val base = mix(near,photo[p.index(x,start-s*4)],.5f)
                            val smooth = mix(mix(photo[donor-normal],photo[donor+normal],.5f),
                                mix(photo[donor-normal*2],photo[donor+normal*2],.5f),.5f)
                            val tone = mix(base,smooth,.35f)
                            fun detail(shift:Int):Int {
                                val residual=linear[rgb shr shift and 255]-linear[smooth shr shift and 255]
                                val c=linear[tone shr shift and 255]+residual.coerceIn(-.16f,.16f)
                                return srgb[(c*4096).roundToInt().coerceIn(0,4096)] shl shift
                            }
                            val sampled=-0x1000000 or detail(16) or detail(8) or detail(0)
                            display[dst] = if (j<4) mix(near,sampled,j*.25f) else sampled
                        }
                    }
                }
                return true
            }
            if (visit(false)) {
                visit(true)
                filled += pixels
                avoid.fill(true,g.left+dx,g.right+dx+1)
                donors.add((g.left+dx) to (g.right+dx))
            }
        }
        return Changes(restored,removed,unknown,filled,regions,donors)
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
