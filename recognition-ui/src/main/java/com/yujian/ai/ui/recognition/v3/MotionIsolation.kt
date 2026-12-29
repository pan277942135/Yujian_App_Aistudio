package com.yujian.ai.ui.recognition.v3

import kotlin.math.max
import kotlin.math.min

/**
 * Pure working-grid extraction. Nothing writes to M0. Every removed location
 * stays fenced against candidate replacement, even after a repair rolls back.
 */
internal object MotionIsolation {
    const val LEFT=1
    const val RIGHT=2
    const val TOP=4
    const val BOTTOM=8

    fun select(raw:IntArray,photo:IntArray,w:Int,h:Int,excluded:BooleanArray,
               nativeComponents:Int?,frameSides:Int=0):IntArray {
        require(w>0 && h>0 && w.toLong()*h==raw.size.toLong() &&
            raw.size==photo.size && excluded.size==raw.size)
        val queue=IntArray(raw.size)
        if(frameSides!=0) borderContact(raw,photo,w,h,frameSides,excluded,queue)
        filaments(raw,photo,w,h,excluded,queue)
        // A scaled sample may miss a real thin bridge. In the absence of
        // removed pixels, the native connectivity proof wins.
        if(nativeComponents==1 && excluded.none { it }) return raw
        val clean=raw.copyOf()
        val pending=BooleanArray(raw.size)
        for(i in raw.indices) {
            if(excluded[i]) clean[i]=0
            pending[i]=clean[i]<0
        }
        // Keep one actual connected region. Do not animate both sides of
        // a severed trunk together or allow tiny fragments to float with it.
        var best=0
        var kept=0
        for(seed in pending.indices) if(pending[seed]) {
            val size=flood(seed,w,h,pending,queue,1)
            if(size>kept) { best=seed; kept=size }
        }
        if(kept==0) return clean
        for(i in clean.indices) pending[i]=clean[i]<0
        flood(best,w,h,pending,queue,1)
        for(i in pending.indices) if(pending[i]) {
            excluded[i]=true
            clean[i]=0
        }
        return clean
    }

    private fun flood(seed:Int,w:Int,h:Int,pending:BooleanArray,queue:IntArray,radius:Int):Int {
        var end=1
        var head=0
        queue[0]=seed
        pending[seed]=false
        while(head<end) {
            val i=queue[head++]
            val x=i%w
            val y=i/w
            for(v in max(y-radius,0)..min(y+radius,h-1))
                for(u in max(x-radius,0)..min(x+radius,w-1)) {
                    val j=v*w+u
                    if(pending[j]) { pending[j]=false; queue[end++]=j }
                }
        }
        return end
    }

    // A curved line can cross the silhouette without following any single
    // 8-neighbour ray. Require the same narrow ridge in the background and
    // well inside M0, with actual contrast on both sides.
    private fun filaments(raw:IntArray,photo:IntArray,w:Int,h:Int,out:BooleanArray,queue:IntArray) {
        if(min(w,h)<15) return
        fun sum(i:Int):Int {
            val p=photo[i]
            return (p ushr 16 and 255)+(p ushr 8 and 255)+(p and 255)
        }
        val ridge=BooleanArray(raw.size)
        for(i in photo.indices) {
            val p=photo[i]
            if((p and 255)<118 || (p ushr 8 and 255)<118 || (p ushr 16 and 255)<118) continue
            val cutoff=sum(i)-120
            if(cutoff<=405) continue
            val x=i%w
            val y=i/w
            ridge[i]=x in 4 until w-4 && sum(i-4)<cutoff && sum(i+4)<cutoff ||
                y in 4 until h-4 && sum(i-4*w)<cutoff && sum(i+4*w)<cutoff
        }
        val length=max(15,max(w,h)/12)
        for(seed in ridge.indices) if(ridge[seed]) {
            val n=flood(seed,w,h,ridge,queue,3)
            if(n<length/2) continue
            var outside=0
            var inside=0
            var left=w
            var top=h
            var right=0
            var bottom=0
            for(k in 0 until n) {
                val i=queue[k]
                val x=i%w
                val y=i/w
                left=min(left,x); right=max(right,x)
                top=min(top,y); bottom=max(bottom,y)
                if(raw[i]>=0) outside++
                else if(x in 6 until w-6 && y in 6 until h-6 && raw[i-6]<0 &&
                    raw[i+6]<0 && raw[i-6*w]<0 && raw[i+6*w]<0) inside++
            }
            val span=max(right-left,bottom-top)
            if(outside<2 || inside<10 || span<length || n>span*7) continue
            for(k in 0 until n) {
                val x=queue[k]%w
                val y=queue[k]/w
                for(v in max(0,y-4)..min(h-1,y+4))
                    for(u in max(0,x-4)..min(w-1,x+4)) out[v*w+u]=true
            }
        }
    }

    // For a grip truncated by the photo itself there may be no exterior
    // pixels to seed Contact. Require a broad, smooth, warm connected
    // intrusion from the actual photo edge with a distinct remaining body.
    // A cropped fin or a warm patch isolated inside the fish cannot seed it.
    private fun borderContact(raw:IntArray,photo:IntArray,w:Int,h:Int,sides:Int,
                              out:BooleanArray,queue:IntArray) {
        val d=max(2,min(w,h)/64)
        val cols=w/d
        val rows=h/d
        if(min(cols,rows)<16) return
        val smooth=BooleanArray(rows*cols)
        val warm=BooleanArray(smooth.size)
        val mean=IntArray(smooth.size)
        val uniform=BooleanArray(smooth.size)
        val area=raw.count { it<0 }
        val count=d*d
        for(i in smooth.indices) {
            val x=i%cols*d
            val y=i/cols*d
            var r=0; var g=0; var b=0; var energy=0L; var covered=0
            for(v in y until y+d) for(u in x until x+d) {
                val j=v*w+u
                if(raw[j]<0) covered++
                val pixel=photo[j]
                val red=pixel ushr 16 and 255
                val green=pixel ushr 8 and 255
                val blue=pixel and 255
                r+=red; g+=green; b+=blue
                val l=red+green+blue
                energy+=l*l
            }
            val sum=(r+g+b).toLong()
            if(covered*2<count || energy*count-sum*sum>=57L*57*count*count) continue
            // Colour continuity is stricter than the broad contact seed.
            uniform[i]=energy*count-sum*sum<=30L*30*count*count
            r/=count; g/=count; b/=count
            mean[i]=(r shl 16) or (g shl 8) or b
            smooth[i]=r>=50 && r>=g && g-b>=-7 && r-b in 0..69 && (r-g)*2+4>=g-b
            warm[i]=r-g>=6 && r-b>=11
        }
        for(seed in smooth.indices) if(smooth[seed]) {
            val n=flood(seed,cols,rows,smooth,queue,1)
            if(n*count*100L !in area*6L..area*62L) continue
            var chroma=0
            val edges=IntArray(4)
            for(k in 0 until n) {
                val i=queue[k]
                if(warm[i]) chroma++
                if(i%cols==0 && sides and LEFT!=0) edges[0]++
                if(i%cols==cols-1 && sides and RIGHT!=0) edges[1]++
                if(i<cols && sides and TOP!=0) edges[2]++
                if(i>=smooth.size-cols && sides and BOTTOM!=0) edges[3]++
            }
            if(chroma*2<n || edges.max()<min(cols,rows)/4) continue
            // A warm gill or fin may touch the grip across a sharp colour or
            // texture boundary. Require edge-connected, smoothly varying skin
            // before growing the halo. Keep the broad mask on inconclusive
            // segmentation. Never clear an existing hard exclusion.
            val core=BooleanArray(smooth.size)
            val member=BooleanArray(smooth.size)
            val pending=IntArray(n)
            var tail=0
            for(k in 0 until n) {
                val i=queue[k]
                member[i]=true
                if(i%cols==0 && sides and LEFT!=0 || i%cols==cols-1 && sides and RIGHT!=0 ||
                    i<cols && sides and TOP!=0 || i>=smooth.size-cols && sides and BOTTOM!=0) {
                    core[i]=true
                    pending[tail++]=i
                }
            }
            var front=0
            while(front<tail) {
                val i=pending[front++]
                fun follow(j:Int) {
                    if(!member[j] || core[j] || !uniform[j] ||
                        BodyRepair.distance(mean[i],mean[j])>54) return
                    core[j]=true
                    pending[tail++]=j
                }
                if(i%cols>0) follow(i-1)
                if(i%cols<cols-1) follow(i+1)
                if(i>=cols) follow(i-cols)
                if(i+cols<smooth.size) follow(i+cols)
            }
            val resolved=tail*4>=n*3
            // Include creases, low-chroma nail edges and gaps in the grip.
            val veto=BooleanArray(smooth.size)
            for(k in 0 until n) {
                if(resolved && !core[queue[k]]) continue
                val x=queue[k]%cols
                val y=queue[k]/cols
                for(v in max(y-5,0)..min(rows-1,y+5))
                    for(u in max(x-5,0)..min(cols-1,x+5)) veto[v*cols+u]=true
            }
            for(y in 0 until h) for(x in 0 until w)
                if(veto[min(y/d,rows-1)*cols+min(x/d,cols-1)]) out[y*w+x]=true
        }
    }
}
