package com.yujian.ai.ui.recognition.v3

import kotlin.math.*

/** Upright source fractions at input, width-based design units after projection. */
data class FishBox(val left: Double, val top: Double, val right: Double, val bottom: Double) {
    val width get() = right - left
    val height get() = bottom - top
    fun valid() = left >= 0 && top >= 0 && right <= 1 && bottom <= 1 && width > 0 && height > 0
    fun transform(w: Double, h: Double, x: Double = 0.0, y: Double = 0.0) =
        FishBox(left*w+x, top*h+y, right*w+x, bottom*h+y)
    fun union(other: FishBox) = FishBox(min(left,other.left),min(top,other.top),
        max(right,other.right),max(bottom,other.bottom))
    fun values() = listOf(left, top, right, bottom)
}

data class WaterAnchors(val line: Double, val title: Double, val size: Double,
                        val metrics: Double, val place: Double, val rise: Double)

/** BBox V1.0. A crop does not specify the outside margins of L3/L4. */
data class ImmersiveWindow(
    val width: Int, val height: Int, val primary: FishBox?, val extra: FishBox?,
    val level: String, val p: Double, val s: Double, val x: Double, val y: Double,
) {
    val base = baseHeight(width.toDouble() / height)
    val rect = primary?.transform(width*s,height*s,x,y)
    val protection = listOfNotNull(rect,extra?.transform(width*s,height*s,x,y))
    val crop = FishBox(unit(-x/(width*s)), unit(-y/(height*s)),
        unit((W-x)/(width*s)), unit((p-y)/(height*s)))
    val cover = crop.width*width*s*crop.height*height*s/(W*p)
    val keep = primary?.let {
        unit(max(0.0,min(it.right,crop.right)-max(it.left,crop.left)) *
            max(0.0,min(it.bottom,crop.bottom)-max(it.top,crop.top))/(it.width*it.height))
    }
    val anchors: WaterAnchors = run {
        val floor = protection.filter { it.left < 195 && it.right > 12 }.maxOfOrNull { min(p,it.bottom) } ?: 0.0
        val size = if (floor > 435) 58.0 else 72.0
        val seed = 473+(p-LO)*.51
        val title = max(seed-(if (floor > 435) 65 else 73),floor+size*.49+9)
        val line = max(seed,title+size*.57+27)
        val metrics = min(603.0,line+43)
        val far = protection.filter { it.right > 216 }.maxOfOrNull { min(p,it.bottom)+15 } ?: 0.0
        WaterAnchors(line,title,size,metrics,min(671.0,metrics+80),(line-far).coerceIn(29.0,96.0))
    }
    fun valid(): Boolean = width > 0 && height > 0 && p in LO..HI && s > 0 && s.isFinite() &&
        level in levels && primary?.valid() != false && extra?.valid() != false && crop.valid() &&
        (keep ?: 1.0) >= .99999 && cover.isFinite() && cover > 0 && cover <= 1.00001 &&
        (if (level == "L4") crop.width*crop.height >= .99999 else primary != null && cover >= .63999) &&
        protection.all { it.left >= 15.999 && it.right <= 377.001 && it.top >= 31.999 && it.bottom <= p-35.999 }

    companion object {
        const val W = 393.0
        const val LO = 872*.43
        const val HI = 872*.60
        private val levels = setOf("L1","L2","L3","L4")
        private val ratios = doubleArrayOf(9.0/16,.75,1.0,4.0/3,16.0/9)
        private val fractions = doubleArrayOf(.60,.56,.52,.48,.43)
        private fun unit(x: Double) = x.coerceIn(0.0,1.0)
        private fun limit(x: Double, a: Double, b: Double) = max(a,min(b,x))
        private fun baseHeight(r: Double): Double {
            for (i in 1..ratios.lastIndex) if (r <= ratios[i]) {
                val t = unit((r-ratios[i-1])/(ratios[i]-ratios[i-1]))
                return 872*(fractions[i-1]+(fractions[i]-fractions[i-1])*t)
            }
            return LO
        }

        fun auto(width: Int, height: Int, box: FishBox?, protection: FishBox? = null): ImmersiveWindow {
            require(width > 0 && height > 0)
            val w = width.toDouble()
            val h = height.toDouble()
            val base = baseHeight(w/h)
            val b = box?.takeIf { it.valid() }
            val extra = protection?.takeIf { it.valid() }
            fun whole(): ImmersiveWindow {
                val s = min(361/w,(base-121)/h)
                return ImmersiveWindow(width,height,b,extra,"L4",base,s,(W-w*s)/2,82+(base-121-h*s)/2)
            }
            if (b == null) return whole()
            val main = b.transform(w,h)
            val guard = (extra?.let(b::union) ?: b).transform(w,h)
            val bw = guard.width
            val bh = guard.height
            val fx = (main.left+main.right)/2
            val fy = (main.top+main.bottom)/2
            val low = main.width/main.height > 1.6 && fy/h > .52
            val small = max(b.width,b.height) < .5
            val target = if (small) .61 else .84
            val heights = linkedSetOf(base)
            var delta = 4.0
            while (delta < HI-LO+4) {
                heights.add(min(HI,base+delta))
                heights.add(max(LO,base-delta))
                delta += 4
            }
            val tops = doubleArrayOf(32.0,88.0)
            for (t in tops) for (p in doubleArrayOf(h*361/bw,t+36+W*bh/w,(t+36)*h/max(1.0,h-bh),
                W*h/w,361*h/max(1.0,guard.bottom))) heights.add(p.coerceIn(LO,HI))
            var best = Double.NEGATIVE_INFINITY
            var soft = Double.NEGATIVE_INFINITY
            var winner: ImmersiveWindow? = null
            var partial: ImmersiveWindow? = null
            var partialCover = 0.0
            for (p in heights) for (top in tops) {
                val fill = max(W/w,p/h)
                val safe = min(361/bw,(p-top-36)/bh)
                val desired = min(target*W/main.width,.77*(p-36-top)/main.height)
                val zoom = min(safe,max(fill,min(desired,fill*(if (small) 1.48 else 1.08))))
                for (s in linkedSetOf(fill,zoom,min(fill,safe),min(W/w,safe),min(p/h,safe))) {
                    if (s > safe+.000001) continue
                    val left = 16-guard.left*s
                    val right = 377-guard.right*s
                    val up = top-guard.top*s
                    val down = p-36-guard.bottom*s
                    val full = max(left,W-w*s) <= min(right,0.0)+1e-5 &&
                        max(up,p-h*s) <= min(down,0.0)+1e-5
                    val tx = W*(if (small) .5+(fx/w-.5)*.3 else .5)-fx*s
                    val ty = p*(if (low) .60 else .51)-fy*s
                    fun offset(v: Double, a: Double, z: Double, gap: Double, weight: Double): Double {
                        if (full) return limit(v,max(a,gap),min(z,0.0))
                        val start = if (gap > 0) gap*weight else limit(v,a,z)
                        return limit(limit(start,min(gap,0.0),max(gap,0.0)),a,z)
                    }
                    val x = offset(tx,left,right,W-s*w,.5)
                    val y = offset(ty,up,down,p-s*h,.38)
                    if (guard.top*s+y < 88-.0001 && (guard.left*s+x < 63 || guard.right*s+x > 234)) continue
                    val cover = unit((min(W,x+w*s)-max(0.0,x))*(min(p,y+h*s)-max(0.0,y))/W/p)
                    val retained = unit(cover*W*p/(w*h*s*s))
                    val subject = max(main.width*s/W,main.height*s/p)
                    var score = 25*(1-abs(subject-target))+20*cover+15*(1-abs(tx-x)/W-abs(ty-y)/p)+
                        10*retained+5*(1-abs(p-base)/(HI-LO))+5*min(1.0,1/s)
                    if (extra != null) score += 20
                    if (!full) score -= 40*(1-cover)
                    if (y+main.bottom*s > p-82 && x+main.left*s < 179 && x+main.right*s > 217) score -= 2
                    if (full && score > best) {
                        winner = ImmersiveWindow(width,height,b,extra,if (abs(p-base)<.01) "L1" else "L2",p,s,x,y)
                        best = score
                    } else if (!full && score > soft) {
                        partial = ImmersiveWindow(width,height,b,extra,"L3",p,s,x,y)
                        soft = score
                        partialCover = cover
                    }
                }
            }
            return winner ?: partial?.takeIf { partialCover >= .64 } ?: whole()
        }
    }
}
