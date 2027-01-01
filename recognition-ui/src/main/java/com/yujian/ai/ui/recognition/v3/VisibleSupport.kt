package com.yujian.ai.ui.recognition.v3

import android.graphics.Bitmap
import com.yujian.ai.recognition.ui.BuildConfig
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.graphics.asAndroidBitmap
import com.yujian.ai.ai.FishDetection
import java.util.BitSet
import kotlin.math.*

/** Geometry of real visible pixels only. Neither repair reports nor an inferred
 * head can enter this decision. The axis is an unoriented line, never a heading. */
internal data class VisibleSupport(
    val independent:Boolean, val reason:String, val axis:Offset, val interior:Rect?,
    val first:Offset?=null, val last:Offset?=null, val breadth:Float=0f,
) {
    companion object {
        fun inspect(raw:IntArray,w:Int,h:Int,excluded:BooleanArray,
                    localOnly:BooleanArray?=null,nativeComponents:Int?=null):VisibleSupport {
            require(w>0 && h>0 && w.toLong()*h==raw.size.toLong() && excluded.size==raw.size)
            require(localOnly==null || localOnly.size==raw.size)
            var count=0
            var blocked=0
            var seed=-1
            var sx=0.0
            var sy=0.0
            var xx=0.0
            var xy=0.0
            var yy=0.0
            for (i in raw.indices) if (raw[i]<0) {
                if (excluded[i]) { blocked++; continue }
                val x=(i%w).toDouble()
                val y=(i/w).toDouble()
                sx+=x; sy+=y; xx+=x*x; xy+=x*y; yy+=y*y
                seed=i
                count++
            }
            if (count==0) return VisibleSupport(false,"NO_SUPPORT",Offset.Zero,null)
            val angle=.5*atan2(2*(xy-sx*sy/count),xx-yy-(sx*sx-sy*sy)/count)
            val axis=Offset(cos(angle).toFloat(),sin(angle).toFloat())
            var low=Float.POSITIVE_INFINITY
            var high=Float.NEGATIVE_INFINITY
            var first:Offset?=null
            var last:Offset?=null
            for (i in raw.indices) if (raw[i]<0 && !excluded[i]) {
                val x=i%w+.5f
                val y=i/w+.5f
                val t=x*axis.x+y*axis.y
                if (t<low) { low=t; first=Offset(x/w,y/h) }
                if (t>high) { high=t; last=Offset(x/w,y/h) }
            }
            val connected=if (nativeComponents!=null) nativeComponents==1 else {
                // Traverse native foreground, including diagonal fins. A failed
                // projected station is not evidence of an internal separation.
                val seen=java.util.BitSet(raw.size)
                val queue=IntArray(count+blocked)
                var head=0
                var tail=1
                queue[0]=seed
                seen.set(seed)
                while (head<tail) {
                    val i=queue[head++]
                    val x=i%w
                    val y=i/w
                    for (v in max(0,y-1)..min(h-1,y+1)) for (u in max(0,x-1)..min(w-1,x+1)) {
                        val j=v*w+u
                        if (raw[j]<0 && !seen[j]) { seen.set(j); queue[tail++]=j }
                    }
                }
                tail==count+blocked
            }
            // Largest all-real, opaque, unambiguous interior rectangle. A
            // forbidden row or column is a hard barrier for the local mesh.
            val heights=IntArray(w+1)
            val stack=IntArray(w+1)
            var best=0L
            var rect:Rect?=null
            for (y in 0 until h) {
                var last=-1
                for (x in 0..w) {
                    if (x<w) {
                        val i=y*w+x
                        heights[x]=if (raw[i] ushr 24==255 && !excluded[i] && localOnly?.get(i)!=true)
                            heights[x]+1 else 0
                    }
                    while (last>=0 && heights[stack[last]]>heights[x]) {
                        val height=heights[stack[last--]]
                        val left=if (last<0) 0 else stack[last]+1
                        val short=min(x-left,height)
                        val score=height.toLong()*(x-left)*short
                        if (score>best) {
                            best=score
                            rect=Rect(left.toFloat()/w,(y+1-height).toFloat()/h,x.toFloat()/w,(y+1f)/h)
                        }
                    }
                    stack[++last]=x
                }
            }
            val reason=when {
                !connected -> "INTERNAL_BREAK"
                blocked>0 -> "EXCLUDED_PIXELS"
                else -> "CLEAN_VISIBLE"
            }
            // Mean occupied thickness along the actual spine, independent of transparent padding.
            return VisibleSupport(connected && blocked==0,reason,axis,rect,first,last,
                count / ((high-low+1f)*(high-low+1f)))
        }
    }
}

/** Scoped to one verified canonical component and one photo. No source arrays
 * survive preparation. Copies and donor output share the same hard fence. */
internal class MotionInput private constructor(
    val owner:ScanOwner, val raw:Bitmap, val maskSha:String, val support:VisibleSupport,
    val foreign:Boolean, val archiveAllowed:Boolean, private val cleanContour:FloatArray?,
    val rawDirection:SwimEvidence.Decision?, val rawTurn:Float?,
    val isolated:Bitmap, private val forbidden:BitSet, val travel:MotionHeading.Travel?,
    val pose:PhotoPose,
) {
    /** A repair may fill a real gap but never a location removed for isolation. */
    fun permits(image:Bitmap,expired:()->Boolean={false}):Boolean {
        if(image.isRecycled || image.width!=raw.width || image.height!=raw.height || expired()) return false
        if(forbidden.isEmpty) return true
        val row=IntArray(image.width)
        var i=forbidden.nextSetBit(0)
        while(i>=0) {
            if(expired()) return false
            val y=i/image.width
            image.getPixels(row,0,row.size,0,y,row.size,1)
            while(i>=0 && i/image.width==y) {
                if(row[i%image.width] ushr 24!=0) return false
                i=forbidden.nextSetBit(i+1)
            }
        }
        return true
    }

    fun localLight()=FlowR2MainLight(cleanContour ?: FloatArray(0),null,null)
    internal fun waveExclusions(width:Int,height:Int,bounds:android.graphics.RectF):BooleanArray? =
        WaveIsolation.project(forbidden,raw.width,raw.height,width,height,
            bounds.left,bounds.top,bounds.right,bounds.bottom)

    fun fence() = forbidden.clone() as BitSet
    private val isolatedGeneration = isolated.generationId
    private val generation=raw.generationId
    fun matches(key:ScanOwner,bitmap:Bitmap,sha:String)=owner==key && (bitmap===raw || bitmap===isolated) &&
        !isolated.isRecycled && isolated.generationId==isolatedGeneration &&
        !raw.isRecycled && raw.generationId==generation && sha==maskSha

    companion object {
        // A tangent warm foreground pixel alone is not evidence of a hand.
        // The stricter donor exclusion mask remains unchanged.
        fun intrusions(mask:BooleanArray,raw:IntArray,w:Int):BooleanArray {
            val marked=BooleanArray(raw.size)
            for (i in raw.indices) if (mask[i] && raw[i]<0) {
                val x=i%w
                for (y in max(0,i/w-1)..min(raw.size/w-1,i/w+1))
                    for (u in max(0,x-1)..min(w-1,x+1)) {
                        val j=y*w+u
                        if (j!=i && mask[j] && raw[j]<0) { marked[i]=true; marked[j]=true }
                    }
            }
            return marked
        }

        fun prepare(owner:ScanOwner,photo:Bitmap,asset:FishScanRenderAssets,sha:String,
                    primary:FishDetection,boxes:List<FishDetection>,decision:NaturalCapture.Decision,
                    expired:()->Boolean={false}):MotionInput? {
            if (!decision.owner.bound || !sha.matches(Regex("[0-9a-fA-F]{64}")) ||
                asset.roi!=Rect(0f,0f,1f,1f) || photo.width!=asset.photoWidth ||
                photo.height!=asset.photoHeight || photo.isRecycled ||
                android.os.Build.VERSION.SDK_INT>=26 && photo.config==Bitmap.Config.HARDWARE) return null
            val raw=asset.fishCutout.asAndroidBitmap()
            if (raw.isRecycled || asset.cutoutSrcPx.width!=raw.width.toFloat() ||
                asset.cutoutSrcPx.height!=raw.height.toFloat()) return null
            val grid=FishWorkGrid.choose(raw.width,raw.height,0f,forMotion=true) ?: return null
            val left=asset.cutoutSrcPx.left.toInt()
            val top=asset.cutoutSrcPx.top.toInt()
            val started=System.nanoTime()
            val pixels=grid.sample(raw)
            val source=grid.sample(photo,left,top)
            val w=grid.width
            val h=grid.height
            val profile=BodyProfile(w,h,pixels,robust=true)
            val a=primary.box.normalized()
            val contact=Contact.inspect(profile,source,emptyList()) { x,y ->
                val dx=when(x) { 0 -> -1; w-1 -> 1; else -> 0 }
                val dy=when(y) { 0 -> -1; h-1 -> 1; else -> 0 }
                var outside=false
                for (step in 0..max(4,profile.thickness/2)) {
                    val u=left+grid.sourceX(x+dx*step)
                    val v=top+grid.sourceY(y+dy*step)
                    if (u !in 0 until photo.width || v !in 0 until photo.height ||
                        !Contact.skin(photo.getPixel(u,v))) break
                    if ((u+.5f)/photo.width !in a.x1..a.x2 || (v+.5f)/photo.height !in a.y1..a.y2) {
                        outside=true
                        break
                    }
                }
                outside
            }
            if (expired()) return null
            val contacted=System.nanoTime()
            val unsafe=intrusions(contact.mask,pixels,w)
            val mismatch=BooleanArray(pixels.size)
            val localFence=BooleanArray(pixels.size)
            val competitors=if (!decision.owner.blocked) emptyList() else boxes.filter {
                it.confidence>=.35f && it.box.normalized()!=a
            }.map { it.box.normalized() }
            val competition=InstanceOwnership.inspect(photo,a,competitors,expired)
            if(expired()) return null
            var disputed=0
            var disallowed=0
            var foreign=false
            val padX=grid.xPitch/photo.width
            val padY=grid.yPitch/photo.height
            val cols=FloatArray(w) { (left+grid.sourceX(it)+.5f)/photo.width }
            val rows=FloatArray(h) { (top+grid.sourceY(it)+.5f)/photo.height }
            for (i in pixels.indices) {
                val u=cols[i%w]
                val v=rows[i/w]
                localFence[i]=u-padX<a.x1 || u+padX>a.x2 || v-padY<a.y1 || v+padY>a.y2
                if (pixels[i]>=0) continue
                mismatch[i]=pixels[i] ushr 24==255 && BodyRepair.distance(pixels[i],source[i])>3
                if (mismatch[i]) localFence[i]=true
                if (competitors.isNotEmpty() && competitors.any { u+padX>=it.x1 && u-padX<=it.x2 && v+padY>=it.y1 && v-padY<=it.y2 }) {
                    disputed++
                    // Only consider pixels supplied by the selected native mask. Existing
                    // contact, filament and photo-mismatch exclusions always win.
                    if (competition?.owner(u,v)!=1 || u !in a.x1..a.x2 || v !in a.y1..a.y2) {
                        unsafe[i]=true
                        foreign=true
                        disallowed++
                    }
                }
            }
            if (mismatch.any { it }) {
                val mismatched=intrusions(mismatch,pixels,w)
                for (i in mismatched.indices) if (mismatched[i]) { foreign=true; unsafe[i]=true }
            }
            if (exteriorBands(pixels,source,w,h,unsafe,expired)) foreign=true
            if (expired()) return null
            val components=if (grid.scaled) SupportRows.inspect(raw,grid,localFence,expired) else null
            if (expired() || components==-1) return null
            var sides=0
            if(left==0) sides=sides or MotionIsolation.LEFT
            if(top==0) sides=sides or MotionIsolation.TOP
            if(left+raw.width==photo.width) sides=sides or MotionIsolation.RIGHT
            if(top+raw.height==photo.height) sides=sides or MotionIsolation.BOTTOM
            val inspected=System.nanoTime()
            val clean=MotionIsolation.select(pixels,source,w,h,unsafe,components,sides)
            if(expired()) return null
            val forbidden=BitSet()
            if(unsafe.any { it }) {
                val column=IntArray(raw.width) { grid.workX(it) }
                for(y in 0 until raw.height) {
                    val offset=grid.workY(y)*w
                    for(x in column.indices) if(unsafe[offset+column[x]]) forbidden.set(y*raw.width+x)
                }
            }
            // The original remains available to the result/archive owner.
            val isolated=when {
                forbidden.isEmpty -> {
                    var dirty=false
                    val row=IntArray(raw.width)
                    for(y in 0 until raw.height) {
                        if(y%32==0 && expired()) return null
                        raw.getPixels(row,0,row.size,0,y,row.size,1)
                        for(color in row) if(color!=0 && color ushr 24==0) { dirty=true; break }
                        if(dirty) break
                    }
                    if(!dirty) raw else {
                        val out=Bitmap.createBitmap(raw.width,raw.height,Bitmap.Config.ARGB_8888)
                        for(y in 0 until raw.height) {
                            if(y%32==0 && expired()) { out.recycle(); return null }
                            raw.getPixels(row,0,row.size,0,y,row.size,1)
                            for(x in row.indices) if(row[x] ushr 24==0) row[x]=0
                            out.setPixels(row,0,row.size,0,y,row.size,1)
                        }
                        out
                    }
                }
                !grid.scaled -> {
                    for(i in clean.indices) if(clean[i] ushr 24==0) clean[i]=0
                    Bitmap.createBitmap(clean,w,h,Bitmap.Config.ARGB_8888)
                }
                else -> {
                    val out=Bitmap.createBitmap(raw.width,raw.height,Bitmap.Config.ARGB_8888)
                    val row=IntArray(raw.width)
                    for(y in 0 until raw.height) {
                        if(y%32==0 && expired()) { out.recycle(); return null }
                        raw.getPixels(row,0,row.size,0,y,row.size,1)
                        for(x in row.indices) if(forbidden[y*row.size+x] || row[x] ushr 24==0) row[x]=0
                        out.setPixels(row,0,row.size,0,y,row.size,1)
                    }
                    out
                }
            }
            val isolatedAt=System.nanoTime()
            val p=if(isolated===raw) profile else BodyProfile(w,h,clean,robust=true)
            val support=VisibleSupport.inspect(clean,w,h,unsafe,localFence,if(isolated===raw) components else null)
            V131.note(owner.attempt,"isolatedPixels" to forbidden.cardinality(),"motionForeground" to p.area)
            V131.note(owner.attempt,"rawSeparation" to support.reason,"localRegion" to (support.interior ?: "NONE"),
                "nativeComponents" to components,"bodyAxis" to support.axis,"foreignBand" to foreign,"archiveInput" to decision.archiveAllowed)
            // Direction evidence is frozen before any donor or notch operation.
            val heading=if (support.independent) optionalVisual(owner.attempt,"rawDirection") {
                MotionHeading.review(p,clean,support.axis,SwimEvidence.motion(p,clean))
            } else null
            val trunk=if (heading!=null && !heading.conflict) optionalVisual(owner.attempt,"rawTrunk") {
                TrunkEvidence.inspect(p,clean,heading)
            } else null
            val direction=trunk?.decision ?: heading
            val dorsal=direction?.axis?.let { axis ->
                optionalVisual(owner.attempt,"rawDorsal") { DorsalVote.check(p,clean,axis,direction.iris) }
            }
            val turn=when {
                dorsal?.conflict==true -> null
                dorsal?.turn!=null && trunk!=null && cos(trunk.turn-requireNotNull(dorsal.turn))<0 -> null
                else -> dorsal?.turn ?: trunk?.turn
            }
            V131.note(owner.attempt,"rawHeading" to direction?.reason,"rawDorsal" to dorsal?.trace,
                "rawTurn" to turn)
            if (BuildConfig.DEBUG) android.util.Log.d("Swim02",
                "support=${support.reason} breadth=${support.breadth} axis=${support.axis} heading=${direction?.axis} " +
                    "vote=${direction?.reason} detail=${direction?.detail} dorsal=${dorsal?.trace} turn=$turn removed=${forbidden.cardinality()}")
            val travel=if (support.independent && direction!=null && direction.axis==null)
                optionalVisual(owner.attempt,"motionOnly") { MotionHeading.travel(p,clean,support.axis,direction) }
                else null
            if (BuildConfig.DEBUG && travel!=null) android.util.Log.d("Swim02","motionOnly=$travel")
            val outline=if (support.independent || support.interior==null) null else optionalVisual(owner.attempt,"localLight") {
                for (i in clean.indices) if (unsafe[i] || localFence[i]) clean[i]=0
                FlowR2MainLight.boundaryOf(clean,w,h)
            }
            if (BuildConfig.DEBUG) android.util.Log.d("Natural27",
                "contactNs=${contacted-started} fenceNs=${inspected-contacted} " +
                "isolationNs=${isolatedAt-inspected} supportNs=${System.nanoTime()-isolatedAt}")
            val vote=if(support.independent && !expired())
                PhotoPose.sample(clean,w,h,expired) else InstancePose.Vote("NO_SUPPORT")
            val pose=PhotoPose.fuse(direction,turn,travel,vote,dorsal?.conflict==true ||
                (trunk!=null && dorsal?.turn!=null && turn==null))
            if(BuildConfig.DEBUG) android.util.Log.d("Realm08",
                "review=$disputed reject=$disallowed maskRemoved=${forbidden.cardinality()} raw=${direction?.axis} " +
                    "retry=$travel r1=$vote final=$pose")
            if(expired()) {
                if(isolated!==raw) isolated.recycle()
                return null
            }
            return MotionInput(owner,raw,sha,support,foreign,decision.archiveAllowed,outline,direction,turn,isolated,forbidden,travel,pose)
        }

        // A coherent strip entering M0 from matching exterior pixels, with a
        // discontinuity on both sides, is not safe fish texture. Include oblique
        // lines. Isolated colours and an ordinary fin boundary cannot seed it.
        internal fun exteriorBands(mask:IntArray,photo:IntArray,w:Int,h:Int,unsafe:BooleanArray,
                                   expired:()->Boolean={false}):Boolean {
            var found=false
            for (i in mask.indices) {
                if (i%4096==0 && expired()) return found
                if (mask[i]>=0) continue
                val x=i%w
                val y=i/w
                if (x==0 || y==0 || x==w-1 || y==h-1) continue
                if (mask[i-1]<0 && mask[i+1]<0 && mask[i-w]<0 && mask[i+w]<0) continue
                for (dy in -1..1) for (dx in -1..1) {
                    if (dx==0 && dy==0) continue
                    val step=dy*w+dx
                    if (mask[i-step]<0 || BodyRepair.distance(photo[i],photo[i-step])>48) continue
                    // Look through the matching strip to both real fish
                    // shoulders. Width one covers a line. Wider, uniform runs
                    // cover a rod or a piece of sleeve crossing the contour.
                    val extent=min(24,max(1,min(w,h)/7))
                    fun shoulder(index:Int,sign:Int):Boolean {
                        val u=index%w
                        val v=index/w
                        for (k in 1..extent) {
                            val bx=u-sign*dy*k
                            val by=v+sign*dx*k
                            if (bx !in 0 until w || by !in 0 until h) return false
                            val b=by*w+bx
                            if (mask[b]>=0) return false
                            val distance=BodyRepair.distance(photo[index],photo[b])
                            if (distance>105) return true
                            if (distance>64) return false
                        }
                        return false
                    }
                    var span=0
                    var contrasts=0
                    var j=i
                    while (j%w in 1 until w-1 && j/w in 1 until h-1 &&
                        mask[j]<0 && BodyRepair.distance(photo[j],photo[i-step])<=64) {
                        if (shoulder(j,-1) && shoulder(j,1)) contrasts++
                        span++
                        j+=step
                    }
                    if (contrasts>=3 && contrasts*2>=span) {
                        found=true
                        for (s in 0 until span) unsafe[i+s*step]=true
                    }
                }
            }
            return found
        }
    }
}

/** Eight-connected component count using two scan lines. Recycle component
 * labels at every line, including on large native cutouts. A work-grid gap
 * alone can never establish a break. Also fence sub-cell holes for photo UVs. */
internal class SupportRows(private val width:Int) {
    private var previous=IntArray(width+2)
    private var current=IntArray(width+2)
    private val parent=IntArray(width*2+2)
    private val active=IntArray(parent.size)
    private var labels=0
    private var finished=0
    private fun root(i:Int):Int {
        var p=i
        while (parent[p]!=p) {
            parent[p]=parent[parent[p]]
            p=parent[p]
        }
        return p
    }
    fun add(row:IntArray) {
        val old=labels
        for (x in 1..width) {
            if (row[x-1]>=0) { current[x]=0; continue }
            var label=current[x-1]
            for (u in x-1..x+1) {
                val other=previous[u]
                if (other==0) continue
                if (label==0) label=other
                else if (label!=other) parent[root(other)]=root(label)
            }
            if (label==0) {
                label=++labels
                parent[label]=label
            }
            current[x]=label
        }
        active.fill(0,0,labels+1)
        var n=0
        for (x in 1..width) {
            if (current[x]==0) continue
            val r=root(current[x])
            if (active[r]==0) active[r]=++n
            current[x]=active[r]
        }
        for (i in 1..old) {
            val r=root(i)
            if (active[r]==0) { finished++; active[r]=-1 }
        }
        val swap=previous
        previous=current
        current=swap
        labels=n
        for (i in 1..n) parent[i]=i
    }
    val components get()=finished+labels

    companion object {
        fun inspect(image:Bitmap,grid:FishWorkGrid,fence:BooleanArray?=null,expired:()->Boolean={false}):Int {
            val rows=SupportRows(image.width)
            val row=IntArray(image.width)
            val column=IntArray(image.width) { grid.workX(it) }
            for (y in 0 until image.height) {
                if (y%32==0 && expired()) return -1
                image.getPixels(row,0,image.width,0,y,image.width,1)
                if (fence!=null) {
                    val start=grid.workY(y)*grid.width
                    for (x in row.indices) if (row[x] ushr 24!=255) fence[start+column[x]]=true
                }
                rows.add(row)
            }
            return rows.components
        }
    }
}
