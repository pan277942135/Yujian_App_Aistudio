package com.yujian.ai.ui.recognition.v3

import android.graphics.*
import android.util.Log
import com.yujian.ai.recognition.ui.BuildConfig
import kotlin.math.*

/** A single immutable wet endpoint. The scan, the photo and the stored R14 cutout stay raw. */
internal class UnderwaterFinish(val image: Bitmap, val shadow: Bitmap, val glint: Bitmap?, val complete: Boolean,
    val review: RepairReview.Report? = null, val direction: SwimEvidence.Decision? = null, val turn:Float? = null,
    val workImage:Bitmap = image, val support:VisibleSupport?=null, val originalSafe:Boolean=true, val repaired:Boolean=false) {
    // complete retains the old persistence contract. A motion-only endpoint
    // cannot acquire archive rights by being selected for the scan.
    val animationReady get()=support?.independent ?: complete
    companion object {
        val variant: Int get() = BodyRepair.VERSION*4 +
            (if (BuildConfig.R22_TEXTURE) 2 else 0) + (if (BuildConfig.R22_RIM) 1 else 0)

        fun from(image: Bitmap, spec: RealmSpec, light: Bitmap? = null, complete: Boolean = true): UnderwaterFinish {
            require(image.width == spec.cut.width.toInt() && image.height == spec.cut.height.toInt())
            val grid = if (V131Options.parse(spec.material)!=null) FishWorkGrid.forSpec(spec) else null
            val work = grid?.sampleBitmap(image) ?: image
            val blur = Paint().apply {
                maskFilter = BlurMaskFilter(11*spec.unit/spec.rawScale/(grid?.pitch ?: 1f), BlurMaskFilter.Blur.NORMAL)
            }
            return UnderwaterFinish(image, work.extractAlpha(blur,IntArray(2)), light, complete,workImage=work)
        }

        fun build(sourceCutout: Bitmap, wet: Bitmap, photo: Bitmap, background: Bitmap,
                  spec: RealmSpec, expired: () -> Boolean, motion:MotionInput?=null, reject: (String) -> Unit = {}): UnderwaterFinish? {
            val raw=motion?.isolated ?: sourceCutout
            val key=spec.owner.attempt
            val config=V131.options(key)?.takeIf { it.enabled }
            val grid=if (config!=null) FishWorkGrid.forSpec(spec) else null
            val w=grid?.width ?: raw.width
            val h=grid?.height ?: raw.height
            if (config!=null && (grid==null || config.token!=spec.material)) {
                reject(if(grid==null) "GRID_PRECISION" else "INPUT_CHANGED")
                return null
            }
            if (grid!=null) V131.note(key,"workGrid" to "${w}x$h","blur" to grid.blur,
                "sourceGrid" to "${raw.width}x${raw.height}", "peakBytes" to grid.peakBytes)
            fun rejected(reason: String): UnderwaterFinish? {
                reject(reason)
                if (BuildConfig.DEBUG) Log.i("FishV9","size=${w}x$h reason=$reason")
                return null
            }
            // Bound JVM buffers, native bitmap payloads, shadow and upload staging.
            if (w.toLong()*h > 380000) {
                // A small M0-only probe explains direction independently. Its
                // output may never supply pixels, trim, a heading or a route.
                if (BuildConfig.V101_QA && !expired()) {
                    val f=min(1f,384f/max(w,h))
                    val sw=(w*f).toInt()
                    val sh=(h*f).toInt()
                    if (min(sw,sh)>=32) {
                        val time=android.os.SystemClock.elapsedRealtimeNanos()
                        val probe=Bitmap.createScaledBitmap(raw,sw,sh,false)
                        val mask=IntArray(sw*sh)
                        probe.getPixels(mask,0,sw,0,0,sw,sh)
                        if (probe!==raw) probe.recycle()
                        val direction=SwimEvidence.inspect(BodyProfile(sw,sh,mask),mask)
                        V101Receipt.note(spec.owner.attempt,"降采样" to "${sw}x$sh",
                            "方向预查" to direction.detail,"预查原因" to direction.reason,
                            "预查us" to (android.os.SystemClock.elapsedRealtimeNanos()-time)/1000,
                            "运动资格" to false)
                    }
                }
                return rejected("RESOURCE_PIXEL_CAP")
            }
            if (config!=null && motion?.matches(spec.owner,sourceCutout,spec.maskSha)!=true)
                return rejected("UNBOUND_SOURCE")
            if (photo.width!=spec.uprightWidth ||
                photo.height!=spec.uprightHeight ||
                (android.os.Build.VERSION.SDK_INT >= 26 && photo.config == Bitmap.Config.HARDWARE)) return rejected("PHOTO_INACCESSIBLE")
            val blur=grid?.blur ?: ceil(24*spec.unit/spec.rawScale).toInt()
            if ((w+blur.toLong())*(h+blur.toLong()) > 600000) return rejected("RESOURCE_BLUR_CAP")
            val begin=android.os.SystemClock.elapsedRealtimeNanos()
            val pixels=grid?.sample(raw) ?: IntArray(w*h).also { raw.getPixels(it,0,w,0,0,w,h) }
            val shape=BodyProfile(w,h,pixels,robust=config!=null)
            fun original(cause:String, heading:SwimEvidence.Decision?=null, angle:Float?=null,
                         report:RepairReview.Report?=null, contaminated:Boolean=false):UnderwaterFinish? {
                if (config==null || motion==null) return rejected(cause)
                val body=motion.support
                V131.note(key,"firstReject" to "EDIT/$cause","editReject" to cause,"rawReview" to body.reason,
                    "rawContact" to contaminated,"editAdopted" to false)
                if (expired()) return null
                if (contaminated || !body.independent)
                    return rejected(if (contaminated) "RAW_CONTACT" else body.reason)
                val layer=from(raw,spec,complete=false)
                val decision=heading ?: motion.rawDirection
                V131.note(key,"endpoint" to "CLEAN_ORIGINAL","adoptedHeading" to (decision?.reason ?: "UNKNOWN"))
                return UnderwaterFinish(raw,layer.shadow,null,false,report?.copy(overlay=null,profile=null),
                    decision,if (heading==null) motion.rawTurn else angle,layer.workImage,body)
            }
            if (min(w,h)<24 || shape.thickness<16)
                return original(if (min(w,h)<24) "POSE_TOO_SMALL" else "POSE_ASPECT")
            val compact=shape.length<shape.thickness*1.6
            val axial=if (compact && config!=null) SwimEvidence.inspect(shape,pixels,review=true) else null
            if (compact && axial?.bodySupported!=true) return original("POSE_ASPECT")
            if (expired()) return null
            val left=spec.cut.left.toInt()
            val top=spec.cut.top.toInt()
            val source=grid?.sample(photo,left,top) ?: IntArray(w*h).also { photo.getPixels(it,0,w,left,top,w,h) }
            val before = pixels.clone()
            val contact=if(config==null) null else {
                checkNotNull(grid)
                val box=V131.primary(key)?.box ?: return rejected("MISSING_DETECTION")
                val prompts=V131.prompts(key,photo.width,photo.height).mapNotNull {
                    val x=grid.workX((it.x*photo.width).toInt()-left)
                    val y=grid.workY((it.y*photo.height).toInt()-top)
                    if (x in 0 until w && y in 0 until h) y*w+x else null
                }
                Contact.inspect(shape,source,prompts) { x,y ->
                    val dx=when(x) { 0 -> -1; w-1 -> 1; else -> 0 }
                    val dy=when(y) { 0 -> -1; h-1 -> 1; else -> 0 }
                    var connected=false
                    for (i in 0..max(4,shape.thickness/2)) {
                        val px=left+grid.sourceX(x+i*dx); val py=top+grid.sourceY(y+i*dy)
                        if (px !in 0 until photo.width || py !in 0 until photo.height ||
                            !Contact.skin(photo.getPixel(px,py))) break
                        if ((px+.5f)/photo.width !in box.x1..box.x2 || (py+.5f)/photo.height !in box.y1..box.y2) {
                            connected=true; break
                        }
                    }
                    connected
                }.also { V131.note(key,"promptContact" to it.promptHit, "H" to it.mask.count { b -> b }) }
            }
            val scanned=android.os.SystemClock.elapsedRealtimeNanos()
            V101Receipt.note(key,"提取us" to (scanned-begin)/1000)
            val decontaminated=contact?.clean(shape,source,pixels) ?: 0
            val cleaned=if(decontaminated>0) pixels.clone() else before
            val repairShape=if(decontaminated>0) BodyProfile(w,h,cleaned,robust=true) else shape
            val contaminated=decontaminated>0 || contact?.let {
                MotionInput.intrusions(it.mask,before,w).any { b -> b }
            }==true
            fun edit()=BodyRepair.correct(repairShape,source,pixels,BuildConfig.R22_TEXTURE || config!=null,contact,expired,cleaned) { x,y ->
                val px = left+(grid?.sourceX(x) ?: x)
                val py = top+(grid?.sourceY(y) ?: y)
                if (px in 0 until photo.width && py in 0 until photo.height) photo.getPixel(px,py) else null
            }
            val changes=if (config==null) edit() else optionalVisual(key,"correction") { edit() }
                ?: return original("EDIT_ERROR",contaminated=contaminated)
            val corrected=android.os.SystemClock.elapsedRealtimeNanos()
            V101Receipt.note(key,"纠正us" to (corrected-scanned)/1000,"生成px" to changes.texture,
                "供体尝试" to changes.regions.sumOf { it.searched },"供体数" to changes.donors.size)
            Log.i("FishV9","v=${BodyRepair.VERSION} source=${changes.source} removed=${changes.removed} " +
                "cleaned=${changes.cleaned} unknown=${changes.unknown} texture=${changes.texture} donors=${changes.donors} " +
                "decisions=${changes.regions.map { listOf(it.action,it.crossing,it.donorShift,it.donorInset) }}")
            if (expired()) return null
            fun audit()=RepairReview.check(repairShape,cleaned,source,pixels,changes,V101Receipt.overlay,review=config!=null)
            val initial=if (config==null) audit() else optionalVisual(key,"audit") { audit() }
                ?: return original("EDIT_AUDIT_ERROR",contaminated=contaminated)
            val checkedAt=android.os.SystemClock.elapsedRealtimeNanos()
            if (expired()) return if (config!=null) null else rejected("REVIEW_BUDGET")
            val gaps=changes.regions.map { it.gap }
            // No repaired, uncertain or rolled-back block can use the fin path.
            // The ordinary review still owns every other risk, including connectivity.
            val fins=if (initial.profile===shape && initial.unknown==0 && gaps.isNotEmpty() &&
                initial.remaining==gaps.size && initial.blocks.all {
                    (it.reason=="PROTECTED" || it.reason=="STRUCTURE") && it.reverted==0 && it.kept==0
                } && changes.regions.all { it.action==BodyRepair.Action.PROTECT })
                FinEvidence.inspect(shape,before,source,gaps) else null
            val originalDirection=fins?.takeIf { it.axis!=null } ?: axial
                ?: SwimEvidence.inspect(shape,before,review=config!=null)
            val trunk=if (config!=null && initial.unknown==0 && decontaminated==0 &&
                initial.blocks.all { it.kept==0 && it.reverted==0 } && before.contentEquals(pixels))
                TrunkEvidence.inspect(shape,before,originalDirection) else null
            var exteriorFailure: String? = null
            val recess=trunk!=null && changes.regions.all {
                it.action==BodyRepair.Action.PROTECT || it.action==BodyRepair.Action.UNCERTAIN
            } && TrunkEvidence.natural(shape,before,source,gaps) { exteriorFailure=it }
            val editedVote=trunk?.decision ?: originalDirection
            val rawVote=motion?.rawDirection
            val a=rawVote?.axis
            val b=editedVote.axis
            val direction=when {
                rawVote?.conflict==true -> rawVote
                editedVote.conflict -> editedVote
                a!=null && b!=null && a.x*b.x+a.y*b.y<=0f ->
                    SwimEvidence.Decision(null,"TAIL_CONFLICT","M0 and secondary votes disagree")
                a!=null && b==null -> requireNotNull(rawVote)
                else -> editedVote
            }
            val residual=contact?.residual(before,pixels) ?: 0
            // Keep the complete repair report, including rejected edits. No natural
            // evidence may erase a structural failure or authorize writing M0.
            val natural=initial.structuralFailures==0 && (fins?.axis!=null || recess)
            val ordinary=safeToInspect(initial.safe,gaps)
            val originalCheck=if (config!=null && !natural && !ordinary && decontaminated==0 &&
                contact?.promptHit==false && !originalDirection.broken)
                OriginalBodyReview.reject(shape,before,source,pixels,changes,initial,residual)
            else "NOT_RUN"
            val reviewed=initial
            // Never fill an actual transverse break. A positive edit verdict
            // only addresses its own blocks, not a separate missing trunk.
            val intact=config==null || !originalDirection.broken
            val complete=intact && (ordinary || natural || originalCheck=="NONE")
            val vote=if (config!=null) direction.axis?.let { DorsalVote.check(shape,before,it) } else null
            val turn=when {
                vote?.conflict==true -> null
                vote?.turn!=null && trunk!=null && cos(trunk.turn-requireNotNull(vote.turn))<0f -> null
                else -> vote?.turn ?: trunk?.turn ?: motion?.rawTurn?.takeIf { direction===rawVote }
            }
            if (config!=null) {
                V131.note(key,"originalCheck" to originalCheck,"structuralFailures" to initial.structuralFailures,
                    "axisEvidence" to originalDirection.detail,"natural" to natural,"exteriorFailure" to exteriorFailure)
                if (BuildConfig.DEBUG) Log.d("FlowR27","original=$originalCheck exteriorFailure=$exteriorFailure topology=${initial.structuralFailures} axis=${originalDirection.reason}/${originalDirection.detail}")
                if(BuildConfig.DEBUG && gaps.isNotEmpty()) {
                    val narrow=(shape.length/6 until shape.length*5/6).minByOrNull { shape.high[it]-shape.low[it] }
                    Log.d("FlowR27","grid=${shape.width}x${shape.height} vertical=${shape.vertical} "+
                        "narrow=$narrow span=${narrow?.let { shape.high[it]-shape.low[it]+1 }} "+
                        "thickness=${shape.thickness} unknown=${initial.unknown} remaining=${initial.remaining} "+
                        "regions="+changes.regions.take(12).joinToString { "${it.gap.left}-${it.gap.right}:${it.gap.depth}:${it.action}" })
                }
                if(BuildConfig.DEBUG) Log.d("FlowDev","pose="+direction.reason+" gaps="+gaps.size+
                    " natural="+natural+" trunk="+(trunk!=null)+" exterior="+recess+" turn="+turn+" dorsal="+vote?.trace+" residual="+residual)
                val replaced=before.indices.count { before[it]<0 && pixels[it]<0 && before[it]!=pixels[it] }
                // The repair review already counted M1 removals as unknown. Avoid
                // charging the same occupied contact a second time as new texture.
                val restored=before.indices.count { before[it]<0 && cleaned[it]>=0 && pixels[it]<0 }
                val added=reviewed.texture-restored
                val overlap=changes.support?.let { d -> d.indices.any { d[it] && pixels[it]!=before[it] } } == true
                V131.note(key,"decontaminated" to decontaminated,"residual" to residual,"repair" to when {
                    !complete || residual>0 -> "REJECTED"
                    reviewed.texture>0 || replaced>0 -> "REPAIRED"
                    reviewed.source>0 -> "SOURCE"
                    else -> "NOT_NEEDED"
                },"M1" to reviewed.m1,"unknown" to reviewed.unknown,
                    "replaced" to replaced,"removed" to changes.removed,"source" to reviewed.source,
                    "texture" to added,"support" to changes.support?.count { it },
                    "webArea" to added.toDouble()/max(1,reviewed.m1+added),
                    "androidArea" to (added+replaced).toDouble()/max(1,reviewed.m1+reviewed.unknown),
                    "reverted" to reviewed.blocks.sumOf { it.reverted }, "blocks" to reviewed.blocks,
                    "heading" to direction.reason,"dorsal" to vote?.trace,"turn" to turn)
                fun discard(reason:String)=original(reason,direction,turn,reviewed,contaminated)
                if (overlap) return discard("DONOR_OVERLAP")
                if (config.inspect) optionalVisual(key,"review") { V131.review(key,shape,before,pixels,changes,vote) }
                if (restored!=decontaminated || added<0) return discard("CONTACT_INCOMPLETE")
                val strong=reviewed.safe && !overlap && residual==0 && changes.support!=null &&
                    changes.regions.filter { it.donorShift!=0 }.all { it.supported>=2 }
                val total=reviewed.m1.toLong()+reviewed.unknown
                if (decontaminated*100L>total*(if(strong) 15 else 12)) return discard("CONTACT_BUDGET")
                if (added+replaced>0 && !BodyRepair.displayBudget(reviewed.m1,reviewed.unknown,added+replaced,strong))
                    return discard("GLOBAL_CAP")
                if (contact?.promptHit==true && restored==0 && reviewed.texture==0) return discard("PROMPT_CONTACT")
                if (residual>0) return discard("CONTACT_REMAINS")
                val input=checkNotNull(motion)
                if (input.support.reason=="INTERNAL_BREAK" || input.support.reason=="NO_SUPPORT")
                    return discard(input.support.reason)
                if (!complete) return discard(when {
                    !intact -> "AXIAL_REVIEW"
                    initial.structuralFailures>0 -> "EDIT_STRUCTURE"
                    else -> "EDIT_NOT_APPROVED"
                })
                if (!input.support.independent && decontaminated==0) return discard("UNRESOLVED_CONTACT")
                if (expired()) return null
                checkNotNull(grid)
                val image=optionalVisual(key,"endpointCopy") { grid.endpoint(raw,before,pixels,config,expired) }
                    ?: return discard("EDIT_RENDER_FAILED")
                if (!grid.acceptsEndpoint(image,before,pixels,contact,expired) || !input.permits(image,expired)) {
                    if (image!==raw) image.recycle()
                    if (expired()) return null
                    return discard("ENDPOINT_MISMATCH")
                }
                val actual=if (image===raw) input.support else
                    VisibleSupport.inspect(grid.sample(image),w,h,BooleanArray(w*h),
                        nativeComponents=if (grid.scaled) SupportRows.inspect(image,grid,expired=expired) else null)
                if (!actual.independent) {
                    if (image!==raw) image.recycle()
                    return discard("ENDPOINT_${actual.reason}")
                }
                V131.note(key,"endpoint" to "NATIVE_ALPHA_AND_CONTACT","editAdopted" to (image!==raw),
                    "finalReview" to actual.reason)
                val layer=from(image,spec)
                image.prepareToDraw()
                return UnderwaterFinish(image,layer.shadow,null,input.archiveAllowed && raw===sourceCutout,reviewed.copy(overlay=null,profile=null),
                    direction,turn,layer.workImage,actual,!contaminated && input.support.independent,added>0 || replaced>0)
            }
            V101Receipt.note(key,"判向us" to (android.os.SystemClock.elapsedRealtimeNanos()-checkedAt)/1000,
                "判向" to when {
                    direction.axis==null -> "REJECTED"
                    !complete -> "OBSERVED_BODY_UNSAFE"
                    else -> "ADOPTED"
                }, "朝向" to direction.axis,"方向证据" to direction.detail,"判向原因" to direction.reason,
                "原始分区" to initial.blocks,"运动资格" to complete)
            V101Receipt.note(key,"质检us" to (checkedAt-corrected)/1000,
                "供体拒绝" to changes.regions.sumOf { it.searched - it.supported },
                "候选" to changes.regions.size,"分区" to reviewed.blocks,
                "M1" to reviewed.m1, "U" to reviewed.unknown, "R" to reviewed.texture,
                "原像素" to reviewed.source,"移除" to changes.removed,"去污染候选px" to changes.cleaned,
                "候选证据" to changes.regions,
                "撤回px" to reviewed.blocks.sumOf { it.reverted },"剩余风险" to reviewed.remaining,
                "修补" to when {
                    reviewed.texture>0 -> "GENERATED_NOT_ADOPTED"
                    reviewed.source>0 -> "SOURCE_REVIEWED"
                    reviewed.remaining>0 || reviewed.unknown>0 -> "REJECTED"
                    else -> "NOT_NEEDED"
                })
            val finishStart=android.os.SystemClock.elapsedRealtimeNanos()
            val out=IntArray(w*h)
            wet.getPixels(out,0,w,0,0,w,h)
            val profile = reviewed.profile ?: shape
            val fish = spec.fish
            val highlights = if (BuildConfig.R22_GLINT && BuildConfig.R22_RIM) IntArray(w*h) else null
            val footprint = (1f/spec.rawScale).coerceIn(.6f,3f)
            val rim = (spec.unit/spec.rawScale).coerceIn(.6f,profile.thickness*.15f)
            val band = ceil(max(footprint,rim)+2f).toInt()
            val blocked = Array(2) { BooleanArray(profile.length) }
            for ((index,region) in changes.regions.withIndex()) {
                val gap = region.gap
                if (reviewed.blocks[index].reason!="OK" || !gap.safe || region.action == BodyRepair.Action.UNCERTAIN ||
                    (region.action == BodyRepair.Action.OCCLUSION && region.donorShift==0))
                    blocked[if (gap.side < 0) 0 else 1].fill(true,
                        max(0,gap.left-band), min(profile.length,gap.right+band+1))
            }
            // Read one bounded row or column for a changed cross-section.
            // Coordinates are still sampled on the original background grid.
            val strip=IntArray(max(background.width,background.height))
            var edges = 0
            var hasLight=false
            for (side in intArrayOf(-1,1)) for (x in 2 until profile.length-2) {
                if (x%64==0 && expired()) return null
                val y=profile.edge(side,x)
                val old=shape.edge(side,x)
                // Reuse the original wet colours for all unmodified pixels. New pixels pass
                // through the same environment sampler exactly once.
                if (y!=old) {
                    // Include decontaminated samples just inside the former seam.
                    val innerEdge = if (changes.cleaned > 0) (old-side*BodyRepair.MAX_FRINGE).coerceIn(0,profile.cross-1) else old
                    val lo=minOf(y,old,innerEdge).coerceAtLeast(0)
                    val hi=maxOf(y,old,innerEdge).coerceAtMost(profile.cross-1)
                    if (lo>hi) continue
                    fun bgX(x:Int):Int {
                        val u=(fish.left+(x+.5f)*spec.rawScale)*420/spec.width
                        return ((u+12*spec.side)*background.width/420).toInt().coerceIn(0,background.width-1)
                    }
                    fun bgY(y:Int):Int {
                        val v=(fish.top+(y+.5f)*spec.rawScale)*935/spec.height
                        return ((v-8)*background.height/935).toInt().coerceIn(0,background.height-1)
                    }
                    val ex0=bgX(if (profile.vertical) lo else x)
                    val ey0=bgY(if (profile.vertical) x else lo)
                    val dx=if (profile.vertical) bgX(hi)-ex0+1 else 1
                    val dy=if (profile.vertical) 1 else bgY(hi)-ey0+1
                    background.getPixels(strip,0,dx,ex0,ey0,dx,dy)
                    for (k in lo..hi) {
                        val i=profile.index(x,k)
                        if (pixels[i] ushr 24==0) { out[i]=0; continue }
                        val u=(fish.left+(i%w+.5f)*spec.rawScale)*420/spec.width
                        val v=(fish.top+(i/w+.5f)*spec.rawScale)*935/spec.height
                        val ex=((u+12*spec.side)*background.width/420).toInt().coerceIn(0,background.width-1)
                        val ey=((v-8)*background.height/935).toInt().coerceIn(0,background.height-1)
                        out[i]=RealmColor.wet(pixels,w,i,u,v,strip[ex-ex0+ey-ey0])
                    }
                }
                if (blocked[if (side < 0) 0 else 1][x] || profile.protected(x) || y !in band until profile.cross-band) continue
                val prev=profile.edge(side,x-1)
                val next=profile.edge(side,x+1)
                if (abs(prev-next)>4 || abs(prev+next-2*y)>2) continue
                val slope=(next-prev)*.5f
                val norm=sqrt(1+slope*slope)
                val light=if (profile.vertical) side*(slope-spec.side*.4f)/norm else side*(slope*spec.side*.4f-1)/norm
                val inner=out[profile.index(x,y-side*band)]
                if (inner ushr 24 != 255) continue
                // Local linear iso-contour, signed distance negative inside. Retain
                // subpixel edge position from the original alpha and limit curvature.
                val phase=((pixels[profile.index(x,y)] ushr 24)/255f-.5f +
                    side*(prev+next-2*y)*.15f).coerceIn(.05f,.5f)
                for (j in 0..band) {
                    val i=profile.index(x,y-side*j)
                    val rgb=out[i]
                    if (rgb ushr 24 == 0) break
                    val sdf=-(j+phase)/norm
                    if (-sdf > max(rim,footprint)) break
                    val coverage=(.5f-sdf/(1.5f*footprint)).coerceIn(0f,1f)
                    val alpha=min(pixels[i] ushr 24,(255*coverage).roundToInt())
                    var color=rgb
                    if (j==0 && BodyRepair.distance(rgb,inner)>70)
                        color=BodyRepair.mix(rgb,inner,.34f)
                    if (BuildConfig.R22_RIM && -sdf < rim) {
                        val weight=(1+sdf/rim)*abs(light).coerceAtMost(1f)
                        color=BodyRepair.mix(color,if(light>0) 0xffffedc8.toInt() else 0xff093747.toInt(),
                            weight*(if(light>0) .05f else .03f))
                        if (highlights!=null && light>.45f && (color shr 8 and 255)<210) {
                            val peak=max(0f,1f-abs(x.toFloat()/profile.length-.46f)/.14f)
                            val opacity=(alpha*.03f*weight*peak).roundToInt()
                            if (opacity>0) hasLight=true
                            highlights[i]=(opacity shl 24) or 0x00fff4cf
                        }
                    }
                    out[i]=(alpha shl 24) or (color and 0xffffff)
                    edges++
                }
            }
            if (expired()) return rejected("PREP_BUDGET")
            val uploadStart=android.os.SystemClock.elapsedRealtimeNanos()
            V101Receipt.note(key,"光边us" to (uploadStart-finishStart)/1000)
            val fast = edges+reviewed.source+reviewed.texture+changes.removed==0
            V101Receipt.note(key,"边缘px" to edges,"RIM" to (edges>0 && BuildConfig.R22_RIM),
                "GLINT" to hasLight,"快路" to fast)
            val image=if (fast) wet else Bitmap.createBitmap(out,w,h,Bitmap.Config.ARGB_8888)
            val glint=highlights?.takeIf { hasLight }?.let { Bitmap.createBitmap(it,w,h,Bitmap.Config.ARGB_8888) }
            image.prepareToDraw()
            glint?.prepareToDraw()
            reviewed.overlay?.let { marking ->
                val overlay = pixels.clone()
                for (i in marking.indices) if (marking[i]!=0) overlay[i]=marking[i]
                V101Receipt.pictures(key,listOf(Bitmap.createBitmap(source,w,h,Bitmap.Config.ARGB_8888),
                    raw,Bitmap.createBitmap(overlay,w,h,Bitmap.Config.ARGB_8888),image))
            }
            val shadow = from(image,spec,glint,complete).shadow
            V101Receipt.note(key,"贴图阴影us" to (android.os.SystemClock.elapsedRealtimeNanos()-uploadStart)/1000)
            return UnderwaterFinish(image,shadow,glint,complete,reviewed.copy(overlay=null,profile=null),direction,vote?.turn)
        }
    }
}
