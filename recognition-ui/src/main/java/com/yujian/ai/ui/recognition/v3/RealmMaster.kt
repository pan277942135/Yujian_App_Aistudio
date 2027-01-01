package com.yujian.ai.ui.recognition.v3

import android.content.Context
import com.yujian.ai.ui.recognition.realm.RealmPairs
import com.yujian.ai.ui.recognition.realm.FishRealmAssetResult
import android.graphics.*
import android.util.Log
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.graphics.asAndroidBitmap
import com.yujian.ai.recognition.ui.BuildConfig
import com.yujian.ai.ui.recognition.realm.FishRealmRuntime
import java.io.*
import kotlin.math.*

// Legacy comparison builds only. V13.1 awaits the complete candidate before S.
internal fun withinEnhancementBudget(elapsedNs: Long): Boolean =
    elapsedNs in 0L..1_200_000_000L

/** All bitmaps are immutable after preparation. No per-frame segmentation, readback or CPU recoloring. */
class RealmMaster private constructor(
    val spec: RealmSpec,
    val raw: Bitmap,
    val background: Bitmap,
    private val wet: Bitmap,
    private val shade: Bitmap,
    private val shadowBox: Rect,
    private val back: FishRealmAssetResult.Ready?,
    internal val workRaw: Bitmap,
) {
    private val options=V131Options.parse(spec.material)
    private val workScale=max(spec.fish.width/workRaw.width,spec.fish.height/workRaw.height)
    internal val turnDurationMs get() = motion?.turnDurationMs ?: 640
    private val window=LayerWindow()
    private data class Prepared(
        val layer:UnderwaterFinish, val material:RealmTrim?, val plan:Swim?, val reason:String,
        val optics:ScaleLight?, val tip:Offset?,
    )
    @Volatile private var candidate:Prepared?=null

    @Volatile private var foundation:Prepared?=null

    // The only motion plan. Optional pixels share the same native coordinates and mesh.
    internal fun prepareBase() {
        val input=motionInput ?: return
        if (options==null || !input.support.independent || !input.matches(spec.owner,raw,spec.maskSha)) return
        val axis=input.pose.direction
        val base=UnderwaterFinish(input.isolated,shade,null,false,null,axis,input.pose.turn,
            workRaw,input.support,input.isolated===raw)
        foundation = Prepared(base,null,null,"STATIC",null,null)
        val (path,why)=prepareSwim(base,0)
        if (path==null) {
            V131.note(spec.owner.attempt,"baseReject" to why)
            return
        }
        val ready=Prepared(base,null,path,why,null,retainedTip(input.isolated))
        if (stageCandidate(ready,0L)) {
            foundation=ready
            V131.mark(spec.owner.attempt,"baseReady")
            if(BuildConfig.DEBUG) Log.d("Natural27","width=${spec.width} area=$visibleArea source=${spec.fish} turn=${base.turn} motionBase=${path.route} direction=${axis?.reason} isolated=${input.isolated!==raw}")
        }
    }

    private fun stageCandidate(ready:Prepared,elapsed:Long,priority:Int=4):Boolean {
        val key=spec.owner.attempt
        val scratch=ready.plan?.let { FloatArray(2*(it.columns+1)*(it.rows+1)) }
        val finalOutline=if (ready.layer.image===raw || ready.plan==null) null else {
            optionalVisual(key,"finalContour") {
                val work=ready.layer.workImage
                val data=IntArray(work.width*work.height)
                work.getPixels(data,0,work.width,0,0,work.width,work.height)
                FlowR2MainLight.boundaryOf(data,work.width,work.height)
            } ?: FloatArray(0)
        }
        return synchronized(this) {
            val accepted=window.stage(elapsed,!locked && !consumed && V131.enabled(key),priority) {
                V131.note(key,"assetPriority" to priority)
                if (BuildConfig.DEBUG) Log.d("Natural27","motionAsset=$priority repaired=${ready.layer.repaired} trim=${ready.material!=null} optics=${ready.optics!=null}")
                trim=ready.material
                swim=ready.plan
                refusal=ready.reason
                scales=ready.optics
                verifiedTail=ready.tip
                if (ready.plan!=null) lightSource?.adoptContour(finalOutline,ready.tip!=null && ready.layer.direction?.axis!=null)
                anchorVertices=scratch
                finish=ready.layer
                V131.note(key,"state" to "ADOPTED","adopted" to true,"route" to (swim?.route ?: "STATIC"))
            }
            if (accepted) {
                candidate=ready
                V131.note(key,"state" to "STAGED","stagedAction" to (ready.plan?.route ?: ready.reason))
            }
            accepted
        }
    }
    internal val water = RealmPairs.lighting(spec.scene,spec.revision,spec.sceneSha)
    @Volatile private var scales: ScaleLight? = null
    private var anchorVertices: FloatArray? = null
    private var observedTail:Offset?=null
    private var lightSource:FlowR2MainLight?=null
    internal fun observeLight(light:FlowR2MainLight) {
        observedTail=light.tip
        lightSource=light
    }
    private var verifiedTail:Offset?=null

    // Worker only. Verify the exact real tip against both native bitmaps. A
    // reconstructed fringe may look like a tail but cannot establish one.
    private fun retainedTip(image:Bitmap):Offset? {
        val tip=observedTail ?: return null
        if (image.width!=raw.width || image.height!=raw.height) return null
        val x=(tip.x*raw.width).toInt()
        val y=(tip.y*raw.height).toInt()
        fun supported(u:Int,v:Int):Boolean {
            if (u !in 0 until raw.width || v !in 0 until raw.height) return false
            val pixel=raw.getPixel(u,v)
            return pixel ushr 24>=200 && image.getPixel(u,v)==pixel
        }
        if (!supported(x,y)) return null
        for (v in y-1..y+1) for (u in x-1..x+1)
            if ((x!=u || y!=v) && supported(u,v)) return tip
        return null
    }
    internal var headAtLock: Offset? = null
        private set

    /** During revealSubject, after writing the unpadded mesh and before drawing the body. */
    internal fun surfacePoint(base: Rect, uv: Offset, s: Float): Offset {
        val path=motion
        return if (s<=3860f || path==null) base.topLeft+Offset(uv.x*base.width,uv.y*base.height)
        else TailWater.project(vertices,path.columns,path.rows,uv)
    }

    internal fun anchor(plan:RealmPlan, s:Float, light:FlowR2MainLight):Offset? {
        light.lockedPoint()?.let { return it }
        val base=plan.map(spec.fish)
        val lock=TailWater.lockAt(handoffMs)
        val path=motion
        val fixed=if(s>=lock && path!=null) {
            val grid=bodyGrid ?: path.Grid(0f,0f).also { bodyGrid=it }
            val v=anchorVertices ?: return null
            grid.write(lastSafePose?.takeIf { lastMesh==lock || recovery.static || recovery.inPlace || s==lock } ?: path.frame(base,lock,0f),v)
            if(!path.safeMesh(v,spec.width,ceiling)) return null
            v
        } else null
        fun project(uv:Offset) = if(fixed!=null && path!=null)
            TailWater.project(fixed,path.columns,path.rows,uv) else surfacePoint(base,uv,s)
        val uv=light.tip?.takeIf { tip ->
            // The M0 fan must agree with the accepted direction when one exists.
            val dir=visibleHeading
            val reviewed=verifiedTail
            val aligned=dir!=null && (tip.x-.5f)*dir.x*workRaw.width+
                (tip.y-.5f)*dir.y*workRaw.height<0f
            val edits=finish?.review
            val changed=edits!=null && (edits.texture>0 || edits.source>0 || edits.unknown>0)
            aligned && (if (options!=null) reviewed==tip else !changed || reviewed==tip)
        }
        if(s>=lock && uv!=null) headAtLock=project(Offset(1-uv.x,1-uv.y))
        val resolved = light.resolve(s,lock,spec.width,spec.height,uv?.let(::project),::project)
        if (BuildConfig.DEBUG && options!=null && s==lock && path!=null && resolved!=null) {
            val pose = lastSafePose
            if (pose!=null && lastMesh==lock) {
                fun direct(point:Offset) = path.point(point,pose)
                val expected = if (light.source==LightSource.TAIL) uv?.let(::direct) else light.center(::direct)
                Log.d("Natural27","lockS=$s source=${light.source} locks=${light.locks} " +
                    "anchorErrorPx=${expected?.let { (resolved-it).getDistance() }}")
            }
        }
        return resolved
    }
    private var shadowGrid:Swim.Grid?=null
    @Volatile private var motionRejected=false
    private var reduced=false
    private var lastSafePose:Swim.Frame?=null
    private val recovery=PoseRecovery(spec.width)
    internal var motionInput:MotionInput?=null
    internal val approved get() = options==null || !motionRejected && finish?.animationReady==true && swim!=null
    @Volatile internal var proof: RealmBase? = null
        private set
    @Volatile private var nextDisplay: UnderwaterFinish? = null
    @Volatile private var encoded: ByteArray? = null
    private val rawGeneration = raw.generationId
    private val eligibility get() = RealmEligibility(proof != null && !raw.isRecycled &&
        raw.generationId == rawGeneration,finish?.complete == true,motionInput?.archiveAllowed == true)
    internal val canArchive get() = options == null || eligibility.display

    // Freeze pixels before presentation. The optional editor cannot mutate this endpoint.
    internal fun seal(input: MotionInput) {
        if (options == null || !input.support.independent || raw !== input.isolated) return
        proof = optionalVisual(spec.owner.attempt,"baseSeal") {
            try { RealmBase.seal(input,spec) }
            catch (e: IllegalArgumentException) {
                V131.note(spec.owner.attempt,"sealReject" to (e.message ?: e.javaClass.simpleName))
                if (BuildConfig.DEBUG) Log.w("Realm29","seal rejected ${e.message}")
                null
            }
        }
        if (BuildConfig.DEBUG) Log.d("Realm29","verified=$canArchive legacy=${eligibility.legacy} isolated=${raw !== input.raw}")
    }

    internal fun encodeBase() {
        if (proof == null || !canArchive || encoded != null) return
        val bytes = ByteArrayOutputStream()
        if (raw.compress(Bitmap.CompressFormat.PNG,100,bytes) && canArchive) encoded = bytes.toByteArray()
    }

    internal fun enterResult() {
        if (proof != null && finish == null) finish = foundation?.layer
    }
    internal val motion get() = swim?.takeUnless { motionRejected }
    internal val actionRoute get()=when {
        recovery.static -> null
        recovery.inPlace -> "IN_PLACE"
        else -> motion?.route
    }
    internal val pondFinish get() = finish
    internal fun pondTexture(layer: UnderwaterFinish): Pair<Bitmap, Int> {
        val edge = trim ?: return layer.workImage to 0
        val image = Bitmap.createBitmap(edge.image.width, edge.image.height, Bitmap.Config.ARGB_8888)
        val canvas = Canvas(image)
        canvas.drawBitmap(edge.image, 0f, 0f, pen(options?.let { it.style.opacity(5000f,it.strength) } ?: 1f))
        canvas.drawBitmap(layer.workImage, edge.pad.toFloat(), edge.pad.toFloat(), pen())
        return image to edge.pad
    }
    internal val endpoint get() = finish?.image
    // Read-only evidence for the optical overlay. Never derive a new orientation.
    internal val visibleHeading get() = finish?.takeIf { it.animationReady }?.direction?.axis
    @Volatile private var finish: UnderwaterFinish? = null
    private var trim: RealmTrim? = null
    private var pendingTrim: RealmTrim? = null
    private var pendingSwim: Swim? = null
    private var swim: Swim? = null
    private var route = "center"
    private var ceiling = 0f
    private var visibleArea = Rect(0f,0f,spec.width,spec.height)
    private var reusedPoses = 0
    private var cruiseStart: Offset? = null
    private var lastCruise: Offset? = null
    private var cruiseForward = 0f
    private val movement=DeformationTrace()
    private var distinctCruisePoses = 0
    private var priorCruisePose: Swim.Frame? = null
    internal val presentationLocked get() = locked
    @Volatile private var refusal = "BODY_NOT_ELIGIBLE"
    @Volatile private var locked = false
    private var lockedNs = Long.MAX_VALUE
    @Volatile private var consumed = false
    private var painted = false
    private var firstMesh = Float.NaN
    private var lastMesh = Float.NaN
    private var samples = 0
    private var displacement = 0f
    private var tailLo = Float.POSITIVE_INFINITY
    private var tailHi = Float.NEGATIVE_INFINITY
    private val vertices = FloatArray(49*49*2)
    private var bodyGrid: Swim.Grid? = null
    private var trimGrid: Swim.Grid? = null
    private var maxDrawGap = 0f
    private var maxTurnStep = 0f
    private var lastAngle = 0f
    internal var handoffMs = 5680f
        private set

    @Synchronized internal fun lockPresentation(duration: Int) {
        if (handoffMs != duration - 520f) return
        if (locked) return
        lockedNs = android.os.SystemClock.elapsedRealtimeNanos()
        locked = true
        if (options!=null) {
            val valid=!consumed && options.token==V131.options(spec.owner.attempt)?.token &&
                V131.enabled(spec.owner.attempt) && motionInput?.matches(spec.owner,raw,spec.maskSha)==true
            window.start(valid)
            if (!valid) {
                candidate=null
                refusal="INVALID_AT_LOCK"
                V131.note(spec.owner.attempt,"firstReject" to refusal)
            }
            if (!approved) V131.note(spec.owner.attempt,"state" to "REJECTED","reason" to refusal)
            V131.note(spec.owner.attempt,"lock" to when {
                !approved -> "PHOTO_ONLY"
                motion==null -> "STATIC"
                else -> "DYNAMIC"
            },"turnDurationMs" to turnDurationMs,"logicalH" to handoffMs,
                "decoration" to motion?.decorationAllowed)
            V131.mark(spec.owner.attempt,"commit")
            return
        }
        if (refusal == "PREPARING") refusal = "RESOURCE_NOT_READY_AT_LOCK"
        if (refusal != "RESOURCE_NOT_READY_AT_LOCK" && refusal != "BODY_UNSAFE") {
            trim = pendingTrim
            swim = pendingSwim
        }
        V101Receipt.note(spec.owner.attempt,"首因" to refusal,
            "锁定ns" to lockedNs, "材质" to if (trim == null) "A" else spec.material,
            "贴纸" to when {
                spec.material=="A" -> "NOT_NEEDED"
                trim!=null -> "ADOPTED"
                pendingTrim!=null -> "GENERATED_NOT_ADOPTED"
                else -> "REJECTED"
            },
            "路线" to (swim?.route ?: "STATIC_REALM"), "运动" to if (swim == null) "REJECTED" else "ADOPTED")
        Log.i("FishV10","scene=${spec.scene} attempt=${spec.owner.attempt} duration=$duration requested=$route actual=${swim?.route ?: "STATIC_REALM"} reason=$refusal material=${if (trim == null) "A" else spec.material}")
    }

    @Synchronized internal fun retirePending() {
        if (!locked) {
            window.close()
            candidate=null
        }
    }

    internal fun reprojectFrom(previous: RealmMaster) {
        if (options==null || previous.spec.scene!=spec.scene || previous.spec.revision!=spec.revision ||
            previous.spec.sceneSha!=spec.sceneSha || previous.spec.cardHash!=spec.cardHash ||
            previous.spec.owner!=spec.owner || previous.spec.maskSha!=spec.maskSha ||
            previous.spec.material!=spec.material || previous.raw!==raw || previous.handoffMs!=handoffMs) return
        if (previous.locked && !previous.approved || previous.consumed && !previous.locked) return
        val ready=previous.candidate ?: run {
            refusal=previous.refusal
            return
        }
        val original=ready.layer.takeIf { it.animationReady } ?: return
        val layer=UnderwaterFinish.from(original.image,spec).let {
            UnderwaterFinish(original.image,it.shadow,null,original.complete,original.review,original.direction,original.turn,it.workImage,original.support,original.originalSafe,original.repaired)
        }
        val changed=previous.workRaw.width!=workRaw.width || previous.workRaw.height!=workRaw.height
        val material=if(changed) optionalVisual(spec.owner.attempt,"resizeTrim") {
            RealmTrim.create(layer.workImage,spec.material)
        } else ready.material
        reduced=previous.reduced
        val oldRoute=previous.motion?.route
        if (previous.locked && oldRoute!=null) route=oldRoute
        val pad=0
        val checked=when {
            !previous.locked -> prepareSwim(layer,pad)
            previous.motionRejected || oldRoute==null -> null to previous.refusal
            // Re-solve against the new viewport. FlowClock retains the current phase.
            options!=null -> prepareSwim(layer,pad)
            oldRoute=="DRIFT" -> prepareDrift(layer,pad)
            else -> prepareSwim(layer,pad)
        }
        val axis=layer.direction?.axis
        val optics=if(changed && axis!=null && water!=null && !reduced)
            optionalVisual(spec.owner.attempt,"resizeScales") { ScaleLight.prepare(workRaw,layer.workImage,axis,water){false} } else ready.optics
        val tip=if (changed || previous.observedTail!=observedTail) optionalVisual(spec.owner.attempt,"resizeTip") {
            retainedTip(layer.image)
        } else ready.tip
        stageCandidate(Prepared(layer,material,checked.first,checked.second,optics,tip),0L)
    }

    internal fun markEligibility(reason: String, reduced: Boolean = false) {
        this.reduced=reduced
        if(reason!="PREPARING") V131.note(spec.owner.attempt,"firstReject" to reason)
        refusal = reason
        V131.note(spec.owner.attempt,"eligibility" to reason,"scene" to spec.scene)
        V131.layer(spec.owner.attempt,3,raw)
    }

    private fun motionMargin(pad: Int) = max(pad*workScale, max(
        (shadowBox.width-spec.fish.width)/2+7*spec.unit,
        (shadowBox.height-spec.fish.height)/2+9*spec.unit))

    private fun prepareDrift(layer: UnderwaterFinish, pad: Int): Pair<Swim?,String> {
        val axis=layer.direction?.axis ?: return null to "NO_DIRECTION"
        return Swim.originalPose(spec.fish,spec.width,ceiling,handoffMs,axis,motionMargin(pad))
    }

    private fun current(layer:UnderwaterFinish,cause:String):Pair<Swim?,String> {
        val path=layer.support?.let { Swim.current(spec.fish,spec.width,ceiling,handoffMs,visibleArea,it) }
        V131.note(spec.owner.attempt,"currentCause" to cause,"currentPlanned" to (path!=null))
        return path to if (path!=null) "CURRENT" else "NO_SAFE_CURRENT"
    }

    private val travelHeading get() = visibleHeading ?: motionInput?.pose?.head

    private fun prepareSwim(layer: UnderwaterFinish, pad: Int): Pair<Swim?,String> {
        if (reduced) return null to "REDUCED_MOTION"
        val decision=layer.direction
        val heading=decision?.axis
        if (options!=null) {
            if (layer.support?.independent!=true) return null to "UNVERIFIED_PIXELS"
            if (heading==null) {
                V131.note(spec.owner.attempt,"poseHeading" to "NONE","poseReason" to (decision?.reason ?: "NO_DIRECTION"),
                    "poseTurn" to (layer.turn?.toString() ?: "NULL"))
                return current(layer,decision?.reason ?: "NO_DIRECTION")
            }
            val turn=layer.turn
            val first=if (turn!=null) Swim.orient(spec.fish,spec.width,ceiling,route,handoffMs,heading,
                0f,turn,visibleArea,layer.support) { factor,at,why ->
                V131.note(spec.owner.attempt,"candidate$factor" to "$why@$at")
            } else null to "NO_DORSAL_VOTE"
            if (first.first!=null) return first
            V131.note(spec.owner.attempt,"poseHeading" to "${heading.x},${heading.y}",
                "poseReason" to (decision.reason),"poseTurn" to (turn?.toString() ?: "NULL"),
                "turnReject" to first.second)
            Swim.straight(spec.fish,spec.width,ceiling,handoffMs,heading,visibleArea,layer.support)?.let {
                V131.note(spec.owner.attempt,"poseRoute" to "STRAIGHT")
                return it to "STRAIGHT"
            }
            V131.note(spec.owner.attempt,"forwardReject" to "NO_SAFE_TRAVEL","poseRoute" to "CURRENT")
            return current(layer,"NO_SAFE_TRAVEL")
        }
        if (!layer.complete) return null to "BODY_UNSAFE"
        if (heading==null) return null to (decision?.reason ?: "NO_DIRECTION")
        V101Receipt.note(spec.owner.attempt,"鱼框" to spec.fish,"路线顶界" to ceiling,
            "路线边距" to pad*workScale,"头向分量" to "${heading.x},${heading.y}")
        return Swim.evaluate(spec.fish,spec.width,ceiling,route,handoffMs,heading,pad*workScale)
    }

    internal fun drawBounds(plan:RealmPlan,time:Float,register:Float):Rect {
        val path=motion ?: return plan.map(spec.fish)
        if (time<=3860f || register>=220f) return plan.map(spec.fish)
        var l=Float.POSITIVE_INFINITY
        var r=-l
        var top=l
        var bottom=r
        for (i in 0 until (path.columns+1)*(path.rows+1)*2 step 2) {
            l=min(l,vertices[i])
            r=max(r,vertices[i])
            top=min(top,vertices[i+1])
            bottom=max(bottom,vertices[i+1])
        }
        return Rect(l,top,r,bottom)
    }

    internal fun reportDraw() {
        val layer = finish
        if (options!=null) {
            val tailRange=(tailHi-tailLo).takeIf { distinctCruisePoses>1 }
            val net=cruiseStart?.let { start -> lastCruise?.minus(start)?.getDistance() }
            V131.note(spec.owner.attempt,"poseReuse" to reusedPoses,"reuseLongestMs" to recovery.longestHold,
                "recovery" to recovery.mode,"bodyCenter" to lastCruise,"attenuatedFrames" to recovery.attenuated,"cruisePoses" to distinctCruisePoses,
                "deformation" to movement.summary(),"cruiseNetPx" to net,"cruiseForwardPx" to cruiseForward,"meshTailPx" to tailRange?.takeIf { visibleHeading!=null })
            if (BuildConfig.DEBUG) Log.d("Natural27", "layer=${layer?.complete} refusal=$refusal " +
                "orientation=${layer?.direction?.reason} turn=${layer?.turn} " +
                "m1=${layer?.review?.m1} unknown=${layer?.review?.unknown} restored=${layer?.review?.source} texture=${layer?.review?.texture}")
            if (BuildConfig.DEBUG) Log.d("FlowDev", "mesh=$samples displacement=$displacement tail="+
                tailRange+" follow="+follow.summary()+" gather="+gather.summary()+" lead="+lead.summary())
            V131.note(spec.owner.attempt,"meshFrames" to samples,"reason" to refusal,
                "motion" to when {
                    recovery.static || motionRejected || samples<2 -> "STATIC"
                    recovery.inPlace || swim?.route=="IN_PLACE" -> "IN_PLACE_DRAWN"
                    swim?.route=="DRIFT" -> "DRIFT_DRAWN"
                    distinctCruisePoses<2 || (net ?: 0f)<spec.width*.05f -> "INSUFFICIENT_MOTION"
                    else -> "MESH_SUBMITTED"
                },
                "firstMeshMs" to firstMesh.takeIf { it.isFinite() },"lastMeshMs" to lastMesh.takeIf { it.isFinite() },
                "maxGapMs" to maxDrawGap,"displacement" to displacement,
                "tailRange" to (tailHi-tailLo).takeIf { distinctCruisePoses>1 },
                "follow" to follow.summary(),"gather" to gather.summary(),"leadFrames" to lead.summary())
            V131.replay(this)
        }
        V101Receipt.note(spec.owner.attempt,"采用px" to (layer?.review?.texture ?: 0),
            "静态层" to when { painted -> "DRAWN"; layer!=null -> "ADOPTED"; else -> "NOT_RUN" },
            "网格" to if (samples>0) "DRAWN" else "NOT_RUN", "主体时刻数" to samples,
            "网格最大间隔ms" to maxDrawGap.takeIf { samples>1 },
            "网格最大转角rad" to maxTurnStep.takeIf { samples>1 },
            "原位保护" to if (swim!=null) "SOFT_UNTIL_REGISTERED" else "ALIGNED",
            "首帧ms" to firstMesh.takeIf { it.isFinite() }, "末帧ms" to lastMesh.takeIf { it.isFinite() },
            "中心位移px" to displacement.takeIf { samples>0 }, "网格相对尾幅px" to (tailHi-tailLo).takeIf { distinctCruisePoses>1 })
        if ((layer?.review?.texture ?: 0)>0)
            V101Receipt.note(spec.owner.attempt,"修补" to if (painted) "DRAWN" else "ADOPTED")
    }

    private val follow=TailFrameStats()
    private val gather=TailFrameStats()
    private val lead=TailFrameStats()
    internal fun recordStars(s:Float,tracked:Boolean,gathered:Boolean) {
        if(tracked && s>3860f) follow.record(s)
        if(gathered && s>4170f) gather.record(s)
    }
    internal fun recordLead(s:Float) = lead.record(s)

    private fun returnPose(path:Swim,base:Rect,time:Float,register:Float):Swim.Frame {
        val held=lastSafePose
        if (options==null || held==null) return path.frame(base,time,register)
        if (register<=0f) return held
        // Return from the last sent pose, including the phase
        // and amplitude actually used. Never jump back onto the scheduled path.
        val home=R13.ease(0f,220f,register)
        val target=base.width/spec.fish.width
        return Swim.Frame(held.center+(base.center-held.center)*home,
            held.scale+(target-held.scale)*home,held.angle*(1-home),held.wave*(1-home),held.phase)
    }

    private fun mesh(c: Canvas, bitmap: Bitmap, path: Swim, base: Rect, time: Float, register: Float, pad: Float, alpha:Float=1f,
                     stars: ScanWave?=null, plan: RealmPlan?=null) {
        val grid = if (pad == 0f) bodyGrid ?: path.Grid(0f,0f).also { bodyGrid=it }
            else trimGrid ?: path.Grid(pad/workRaw.width,pad/workRaw.height).also { trimGrid=it }
        val sentPose=returnPose(path,base,time,register)
        grid.write(sentPose,vertices)
        // Draw behind the real body, with the very same unpadded vertices.
        if (pad>0f && register==0f && !path.safeMesh(vertices,spec.width,ceiling,time)) return
        if (plan!=null) stars?.glints(c,plan,time)
        c.drawBitmapMesh(bitmap,path.columns,path.rows,vertices,0,null,0,pen(alpha))
        if (BuildConfig.DEBUG && options!=null && pad==0f && time!=lastMesh &&
            time>3860f && time<=handoffMs+220f) {
            val request=path.frame(base,time,register)
            val body=motionInput?.support
            val a=body?.first?.let { TailWater.project(vertices,path.columns,path.rows,it) }
            val b=body?.last?.let { TailWater.project(vertices,path.columns,path.rows,it) }
            fun error(uv: Offset, drawn: Offset) = (path.point(uv,sentPose)-drawn).getDistance()
            val deviation = if (body!=null && a!=null && b!=null)
                max(error(requireNotNull(body.first),a),error(requireNotNull(body.last),b)) else null
            fun fields(p:Swim.Frame)="${p.center.x},${p.center.y},${p.scale},${p.angle},${p.wave},${p.phase}"
            Log.d("Natural27","poseS=$time clock=${android.os.SystemClock.uptimeMillis()} route=${path.route} " +
                "request=${fields(request)} sent=${fields(sentPose)} recovery=${recovery.mode} " +
                "limited=${recovery.limited} firstReject=${recovery.firstReject} held=${recovery.longestHold} " +
                "chord=${if (a!=null && b!=null) (a-b).getDistance() else null} register=$register bend=${body?.let { path.measuredBend(sentPose,vertices,it) }} endpointPx=$deviation ${path.clearance(vertices,time)}")
        }
        if (BuildConfig.DEBUG && options!=null && pad==0f && register==0f &&
            time>=4720f && time<handoffMs && time!=lastMesh) {
            // Sample the submitted body mesh, never the bitmap or the decorative border.
            val columns=path.columns
            val rows=path.rows
            val stepX=if (columns==48) 4 else 1
            val stepY=if (rows==48) 4 else 1
            val receipt=buildString(2400) {
                append("meshS=").append(time).append(" grid=").append(columns/stepX)
                    .append('x').append(rows/stepY).append(" xy10=")
                for (y in 0..rows step stepY) for (x in 0..columns step stepX) {
                    val i=2*(y*(columns+1)+x)
                    append((vertices[i]*10).roundToInt()).append(',')
                    append((vertices[i+1]*10).roundToInt()).append(' ')
                }
            }
            Log.d("Natural27",receipt)
        }
    }

    internal fun revealSubject(c: Canvas, plan: RealmPlan, time: Float, register: Float, stars: ScanWave?=null) {
        if (options!=null && time>=2150f) window.close()
        if (time>=2150f) consumed=true
        val path = motion
        if (options!=null && motionRejected) return
        if (path == null || time <= 3860f || register >= 220f) {
            stars?.glints(c,plan,time)
            subject(c,plan,RealmSpec.wet(time,handoffMs),time)
            scales?.draw(c,plan.map(spec.fish),time,handoffMs,null,vertices)
            return
        }
        val base = plan.map(spec.fish)
        trim?.takeIf { path.decorationAllowed }?.let {
            val opacity=options?.let { o -> o.style.opacity(time,o.strength) } ?: 1f
            if(opacity>0) mesh(c,it.image,path,base,time,register,it.pad.toFloat(),opacity)
        }
        mesh(c,finish?.image ?: wet,path,base,time,register,0f,stars=stars,plan=plan)
        scales?.draw(c,base,time,handoffMs,path,vertices)
        painted = finish != null
        if (painted && options!=null && samples==0) V131.note(spec.owner.attempt,"state" to "DRAWN")
        if (register <= 0 && time != lastMesh) {
            val pose = lastSafePose ?: path.frame(base,time,register)
            if (samples++ == 0) firstMesh = time
            if (lastMesh.isFinite()) {
                maxDrawGap = max(maxDrawGap,time-lastMesh)
                maxTurnStep = max(maxTurnStep,abs(pose.angle-lastAngle))
            }
            lastAngle = pose.angle
            lastMesh = time
            displacement = max(displacement,(pose.center-spec.fish.center).getDistance())
            if (time>=4720f && time<handoffMs) {
                val prior=priorCruisePose
                if (prior==null || prior.center!=pose.center || prior.angle!=pose.angle ||
                    prior.scale!=pose.scale || prior.wave!=pose.wave ||
                    pose.wave!=0f && prior.phase!=pose.phase) distinctCruisePoses++
                priorCruisePose=pose
                if (cruiseStart==null) cruiseStart=pose.center
                val delta=pose.center-(lastCruise ?: pose.center)
                lastCruise=pose.center
                travelHeading?.let { axis ->
                    cruiseForward+=delta.x*(axis.x*pose.c-axis.y*pose.s)+delta.y*(axis.x*pose.s+axis.y*pose.c)
                }
                val tip=path.tailResidual(pose)*pose.scale
                finish?.support?.let { path.measuredBend(pose,vertices,it) }?.let { movement.record(time,it) }
                tailHi=max(tailHi,tip)
                tailLo=min(tailLo,tip)
            }
        }
    }

    internal fun revealShadow(c:Canvas,plan:RealmPlan,time:Float,register:Float) {
        if (options!=null && time>=2150f) window.close()
        val path=motion
        if (path == null || time<=3860f || register>=220f) {
            shadow(c,plan,1f-R13.ease(85f,330f,register))
            return
        }
        val base=plan.map(spec.fish)
        val pose=if (register>0f) returnPose(path,base,time,register) else path.frame(base,time,0f)
        if(options!=null) {
            val grid=shadowGrid ?: path.Grid((shadowBox.width/spec.fish.width-1)/2,
                (shadowBox.height/spec.fish.height-1)/2).also { shadowGrid=it }
            fun shadowVertices(frame:Swim.Frame) {
                grid.write(frame,vertices)
                val dx=(shadowBox.center.x-spec.fish.center.x)*frame.scale
                val dy=(shadowBox.center.y-spec.fish.center.y)*frame.scale
                for(i in 0 until (path.rows+1)*(path.columns+1)*2 step 2) {
                    vertices[i]+=dx*frame.c-dy*frame.s
                    vertices[i+1]+=dx*frame.s+dy*frame.c
                }
            }
            if(register==0f) {
                // Validate the body first. Each optional mesh can be omitted separately.
                val body=bodyGrid ?: path.Grid(0f,0f).also { bodyGrid=it }
                val selected=recovery.choose(time,android.os.SystemClock.uptimeMillis(),pose,
                    lastSafePose,travelHeading.takeUnless { path.route=="CURRENT" },path.holdBend) { proposed ->
                    body.write(proposed,vertices)
                    path.safeMesh(vertices,spec.width,ceiling,time)
                }
                if (selected==null) {
                    motionRejected=true
                    refusal="NO_SAFE_POSE"
                    V131.note(spec.owner.attempt,"firstReject" to refusal)
                    return
                }
                if (recovery.mode!="TRACKING") {
                    V131.note(spec.owner.attempt,"firstReject" to (recovery.firstReject ?: "WAVE_LIMIT"),"recovery" to recovery.mode)
                    if (selected===lastSafePose) reusedPoses++
                }
                lastSafePose=selected
                if (!path.decorationAllowed) return
                shadowVertices(selected)
                if(!path.safeMesh(vertices,spec.width,ceiling,time)) return
            } else {
                if (!path.decorationAllowed) return
                shadowVertices(pose)
            }
            val paint=pen()
            paint.color=0x14063c4b
            c.drawBitmapMesh(finish?.shadow ?: shade,path.columns,path.rows,vertices,0,null,0,paint)
            return
        }
        val save = c.save()
        try {
            c.rotate(Math.toDegrees(pose.angle.toDouble()).toFloat(),pose.center.x,pose.center.y)
            shadow(c,RealmPlan(pose.scale,pose.center-spec.fish.center*pose.scale),1f-R13.ease(85f,330f,register))
        } finally { c.restoreToCount(save) }
    }

    // A contaminated M0 belongs to the original still only. Do not put it
    // back into either the detachment or the return blend of a cleaned layer.
    private val enterImage get()=motionInput?.isolated ?: finish?.takeUnless { it.originalSafe }?.image ?: raw
    internal fun subjectMask(t: Float) = if (t >= 247f) finish?.image ?: wet else enterImage

    internal suspend fun enhance(photo: Bitmap, start: Long, cancelled: () -> Boolean):String {
        fun elapsed() = android.os.SystemClock.elapsedRealtimeNanos() - start
        fun expired() = cancelled() || (options==null && !withinEnhancementBudget(elapsed()))
        var outcome = "BODY_PREPARATION_REJECTED"
        fun prepareCandidate() {
            V131.note(spec.owner.attempt,"queueUs" to elapsed()/1000)
            V131.mark(spec.owner.attempt,"bodyStart")
            V101Receipt.note(spec.owner.attempt,"队列us" to elapsed()/1000)
            if (expired()) return
            val edited = UnderwaterFinish.build(raw,wet,photo,background,spec,::expired,motionInput) { outcome = it }
            val base=foundation
            val result=if (options==null) edited ?: return else {
                val safe=base?.layer ?: return
                val input=motionInput ?: return
                if (expired() || !input.matches(spec.owner,raw,spec.maskSha)) return
                val asset=edited?.takeIf { it.animationReady } ?: safe
                UnderwaterFinish(asset.image,asset.shadow,asset.glint,asset.complete,asset.review,
                    safe.direction,safe.turn,asset.workImage,safe.support,safe.originalSafe,asset.repaired)
            }
            if (options==null && (result.shadow.width != shade.width || result.shadow.height != shade.height)) {
                outcome = "SHADOW_SIZE"
                return
            }
            if (options!=null) {
                val key=spec.owner.attempt
                if (!result.animationReady || expired()) return
                val fixed=base ?: return
                if (result.complete && result.image !== raw && canArchive && motionInput?.permits(result.image, ::expired) == true) {
                    nextDisplay = result
                    if (BuildConfig.DEBUG) Log.d("Realm29","reviewed edit late=$locked")
                }
                val repaired=result.image!==fixed.layer.image && edited?.repaired==true
                if (repaired) stageCandidate(fixed.copy(layer=result),elapsed(),2)
                val axis=result.direction?.axis
                val tail=if(axis==null) 0f else -(if(workRaw.width>workRaw.height) axis.x else axis.y)
                val material=optionalVisual(key,"trim") { RealmTrim.create(result.workImage,spec.material,tail) }
                outcome=fixed.reason
                val optics=if(!reduced && water!=null && axis!=null && !expired()) try {
                    ScaleLight.prepare(workRaw,result.workImage,axis,water,::expired)
                } catch(_:OutOfMemoryError) {
                    V131.note(key,"opticsFailure" to "RESOURCE_MEMORY")
                    null
                } catch(e:kotlinx.coroutines.CancellationException) {
                    throw e
                } catch(_:Exception) {
                    V131.note(key,"opticsFailure" to "RESOURCE_ERROR")
                    null
                } else null
                if(expired()) { outcome="PREP_CANCELLED"; return }
                val tip=if (reduced || axis==null) null else optionalVisual(key,"tail") { retainedTip(result.image) }
                V131.note(key,"computed" to true,"state" to "COMPUTED","plan" to outcome,
                    "tail" to if (tip==null) "UNAVAILABLE" else "PREPARED",
                    "scales" to if(optics==null) "UNAVAILABLE" else "PREPARED")
                val enhanced=material!=null || optics!=null || result.image!==fixed.layer.image && !repaired || result.complete
                val ok=enhanced && stageCandidate(Prepared(result,material,fixed.plan,outcome,optics,tip),elapsed(),
                    if (repaired) 1 else 3)
                if(!ok && enhanced) outcome="WINDOW_CLOSED"
                return
            }
            synchronized(this) {
                val now = android.os.SystemClock.elapsedRealtimeNanos()
                if (cancelled() || !acceptStatic(now-start,if (locked) now-lockedNs else null,consumed,finish!=null)) {
                    outcome = "STATIC_CLOSED"
                    return
                }
                finish=result
                if (locked) {
                    outcome="STATIC_ONLY"
                    return
                }
            }
            if (back != null && PageMatte.enabled) {
                val begin = elapsed()
                val material = if (result.complete && spec.material!="A")
                    try { RealmTrim.create(result.image,spec.material) } catch (_: OutOfMemoryError) { null }
                    else null
                val planning = elapsed()
                val checked = prepareSwim(result,material?.pad ?: 0)
                outcome = checked.second
                V101Receipt.note(spec.owner.attempt,"材质us" to (planning-begin)/1000,
                    "规划us" to (elapsed()-planning)/1000,"路线判定" to outcome)
                synchronized(this) {
                    if (!expired() && !locked) {
                        pendingTrim = material
                        pendingSwim = checked.first
                        refusal = checked.second
                    }
                }
            }
        }
        try {
            prepareCandidate()
        } catch (cancel:kotlinx.coroutines.CancellationException) {
            outcome=if(cancel is kotlinx.coroutines.TimeoutCancellationException) "TIMEOUT" else "PREP_CANCELLED"
            throw cancel
        } catch (error: Exception) {
            outcome = "RESOURCE_ERROR"
            Log.w("FishV9","fallback=${error.javaClass.simpleName}")
        } catch (_: OutOfMemoryError) {
            outcome = "RESOURCE_MEMORY"
            Log.w("FishV9","fallback=memory")
        } finally {
            val ns = elapsed()
            val reason = when {
                outcome!="BODY_PREPARATION_REJECTED" -> outcome
                cancelled() -> "PREP_CANCELLED"
                options==null && !withinEnhancementBudget(ns) -> "PREP_BUDGET"
                else -> outcome
            }
            synchronized(this) {
                if (!locked && refusal=="PREPARING") refusal = reason
            }
            outcome=reason
            if (reason!="NONE" && candidate?.plan==null) V131.note(spec.owner.attempt,"firstReject" to reason)
            if (BuildConfig.DEBUG) Log.d("Natural27","enhanceNs=$ns state=$outcome")
            V131.mark(spec.owner.attempt,"bodyEnd")
            V131.note(spec.owner.attempt,"enhanceUs" to ns/1000,"outcome" to reason)
            V101Receipt.note(spec.owner.attempt,"T9us" to ns/1000,"就绪" to reason)
            if (BuildConfig.DEBUG) Log.i("FishV9","prepNs=$ns reason=$reason")
        }
        return outcome
    }

    internal fun glint(c: Canvas,p: RealmPlan,time: Float) {
        if (time !in 3420f..3800f) return
        val layer=finish?.glint ?: return
        val weight=R13.ease(3420f,3600f,time)*(1-R13.ease(3600f,3800f,time))
        val dst=p.map(spec.fish).android()
        c.saveLayer(dst,null)
        c.drawBitmap(layer,null,dst,pen(weight))
        val pos=.38f+.16f*(time-3420f)/380f
        val x=dst.left+dst.width()*pos
        val y=dst.top+dst.height()*pos
        val brush=pen()
        brush.shader=RadialGradient(x,y,max(dst.width(),dst.height())*.16f,
            Color.WHITE,Color.TRANSPARENT,Shader.TileMode.CLAMP)
        brush.xfermode=PorterDuffXfermode(PorterDuff.Mode.DST_IN)
        c.drawRect(dst,brush)
        c.restore()
    }

    private var reportedInset=false
    private fun Rect.android()=RectF(left,top,right,bottom)
    private fun pen(alpha:Float=1f)=Paint(Paint.FILTER_BITMAP_FLAG or Paint.ANTI_ALIAS_FLAG).apply {
        this.alpha=(255*alpha).roundToInt().coerceIn(0,255)
    }
    fun world(w:Float) = RealmPlan(w/spec.width,Offset.Zero)

    fun cardBackdrop(c: Canvas, plan: RealmPlan, w: Float, h: Float) {
        val plate = back ?: return backdrop(c, plan, w, h)
        if (w <= 0f || h <= 0f) return
        val bmp = plate.image.asAndroidBitmap()
        val scale = max(w / bmp.width, h / bmp.height)
        val left = (w - bmp.width * scale) * plate.scene.anchorX
        val top = (h - bmp.height * scale) * plate.scene.anchorY
        val save = c.save()
        try {
            c.clipRect(0f, 0f, w, h)
            c.drawBitmap(bmp, null, RectF(left, top, left + bmp.width * scale, top + bmp.height * scale), pen())
        } finally { c.restoreToCount(save) }
    }

    fun backdrop(c:Canvas,p:RealmPlan,w:Float,h:Float,alpha:Float=1f) {
        if(alpha<=0f) return
        val bounds=p.map(Rect(0f,0f,spec.width,spec.height))
        val paint=pen()
        c.save()
        c.clipRect(0f,0f,w,h)
        if(alpha<1) c.saveLayerAlpha(0f,0f,w,h,(255*alpha).roundToInt())
        if (bounds.left>0 || bounds.top>0 || bounds.right<w || bounds.bottom<h) {
            // Extend a strip of the already lit background. The last band is always the unmodified center.
            fun bands(lo:Float,hi:Float,n:Float,px:Int,extent:Float):List<Band> {
                val pad=max(2*spec.unit*p.scale,2f)
                val strip=(px*8*spec.unit/extent).roundToInt().coerceIn(1,px)
                return buildList {
                    if (lo>0) add(Band(0f,lo+pad,0,strip,true))
                    if (hi<n) add(Band(hi-pad,n,px-strip,px,true))
                    add(Band(lo,hi,0,px,false))
                }
            }
            val xs=bands(bounds.left,bounds.right,w,background.width,spec.width)
            val ys=bands(bounds.top,bounds.bottom,h,background.height,spec.height)
            for(x in xs) for(y in ys) {
                c.save()
                c.scale(if(x.flip) -1f else 1f, if(y.flip) -1f else 1f,(x.a+x.b)/2,(y.a+y.b)/2)
                c.drawBitmap(background,android.graphics.Rect(x.l,y.l,x.r,y.r),RectF(x.a,y.a,x.b,y.b),paint)
                c.restore()
            }
        } else c.drawBitmap(background,null,bounds.android(),paint)
        if(alpha<1) c.restore()
        c.restore()
    }
    private data class Band(val a:Float,val b:Float,val l:Int,val r:Int,val flip:Boolean)

    fun shadow(c:Canvas,p:RealmPlan,opacity:Float=1f) {
        if(opacity<=0 || motion?.decorationAllowed==false) return
        val paint=pen(.08f*opacity)
        paint.color=0xff063c4b.toInt()
        paint.alpha=(255*.08f*opacity).roundToInt().coerceIn(0,255)
        c.drawBitmap(finish?.shadow ?: shade,null,p.map(shadowBox).android(),paint)
    }

    internal val fallbackSeconds = androidx.compose.runtime.mutableFloatStateOf(0f)
    // Only the result renderer writes this on UI. The flight takes an immutable copy
    // while the save gate holds playback, before the session releases its surface.
    private var presentedFrame: PondFrame? = null
    private var presentedBody: PondBody? = null

    internal fun presented(frame: PondFrame?, body: PondBody?) {
        presentedFrame = frame
        presentedBody = body
    }

    fun departure(): PondDeparture? {
        val frame = presentedFrame ?: return null
        val body = presentedBody ?: return null
        val spine = PondSpine().apply { update(frame.pose, frame.blend) }
        val p = SwimProjection.capture(spine, frame, body)
        return PondDeparture(p.head, p.tail, p.center, frame.pose.phase.toFloat(), frame.widthPx)
    }

    private val drift by lazy { RealmDrift() }
    fun subject(c:Canvas,p:RealmPlan,weight:Float,time:Float=5000f) {
        if (weight>0f) {
            consumed=true
            if (finish!=null && !painted && options!=null) V131.note(spec.owner.attempt,"state" to "DRAWN")
            if (finish != null) painted=true
        }
        val wet=finish?.image ?: this.wet
        val dst=p.map(spec.fish).android()
        val base = proof
        if (base != null && weight == 1f && fallbackSeconds.floatValue > 0f) {
            drift.draw(c,finish?.workImage ?: workRaw,dst,base,fallbackSeconds.floatValue)
            return
        }
        if (weight > 0f && motion?.decorationAllowed!=false) trim?.let { edge ->
            val border = RectF(dst)
            border.inset(-edge.pad * dst.width() / workRaw.width, -edge.pad * dst.height() / workRaw.height)
            c.drawBitmap(edge.image, null, border, pen(weight*(options?.let { it.style.opacity(time,it.strength) } ?: 1f)))
        }
        // Once Paint quantizes either contribution to full opacity, avoid re-sampling
        // through a saveLayer with a fractional origin. Use the exact endpoint transform.
        val wetAlpha = (255 * weight).roundToInt().coerceIn(0, 255)
        if (wetAlpha == 0 || wetAlpha == 255) {
            c.drawBitmap(if (wetAlpha == 255) wet else enterImage,null,dst,pen())
            return
        }
        // ADD in an isolated transparent layer interpolates premultiplied RGB and alpha together.
        c.saveLayer(dst,null)
        c.drawBitmap(enterImage,null,dst,pen(1-weight))
        val mix=pen(weight)
        mix.xfermode=PorterDuffXfermode(PorterDuff.Mode.ADD)
        c.drawBitmap(wet,null,dst,mix)
        c.restore()
    }

    fun flip(c:Canvas,w:Float,h:Float,radius:Float,t:Float,from:RealmPlan=spec.source(w,h),hold:Boolean=false) {
        val plan=spec.flip(w,h,t,radius,from,hold)
        val wet=R13.ease(108f,247f,t)
        shadow(c,plan,R13.ease(45f,160f,t))
        // Preserve the original flip glint only while lifting. Its coverage is the actual alpha.
        val light=R13.ease(10f,168f,t)*(1-R13.ease(448f,619f,t))
        if (light<=0f) {
            subject(c,plan,wet)
            return
        }
        val box=plan.map(spec.fish).android()
        c.saveLayer(box,null)
        subject(c,plan,wet)
        val band=pen(.14f*light)
        val x=box.left+box.width()*(1.6f*t/620f-.3f)
        band.shader=LinearGradient(x-box.width()*.24f,box.top,x+box.width()*.24f,box.bottom,
            intArrayOf(0x00ffffff,0xffefffff.toInt(),0x00ffffff),null,Shader.TileMode.CLAMP)
        band.xfermode=PorterDuffXfermode(PorterDuff.Mode.SRC_ATOP)
        c.drawRect(box,band)
        c.restore()
    }

    /** The background turns independently. The fish remains in viewport coordinates. */
    fun resultTurn(
        c: Canvas,
        photo: Bitmap,
        w: Float,
        h: Float,
        progress: Float,
        from: RealmPlan = spec.immersed(w, h),
        pond: PondSession? = null,
    ) {
        val t = 620f * progress.coerceIn(0f, 1f)
        val r = R13.ease(72f, 490f, t)
        val seam = sin(PI.toFloat() * r)
        val target = spec.card(w, h)
        val saved = c.save()
        try {
            c.clipRect(0f,0f,w,h)
            if (pond?.water(c,w,h)!=true) cardBackdrop(c,target,w,h)
            if (r < 1f && abs(r-.5f) > .001f) {
                val wing = c.save()
                val matrix = Matrix()
                val camera = Camera()
                camera.setLocation(0f,0f,-720f*(w/420f)/72f)
                camera.rotateY(if (r <= .5f) -180f*r else 180f*(1f-r))
                camera.getMatrix(matrix)
                matrix.preTranslate(-w/2,-h/2)
                matrix.postScale(1-.12f*seam,1-.12f*seam)
                matrix.postRotate(-2.3f*seam)
                matrix.postTranslate(w/2-13f*(w/420f)*sin(2f*PI.toFloat()*r),h/2)
                c.concat(matrix)
                c.clipRect(0f,0f,w,h)
                if (r < .5f) {
                    val box = from.map(spec.photo).android()
                    c.saveLayer(0f,0f,w,h,null)
                    c.drawBitmap(photo,null,box,pen())
                    val erase = pen().apply { xfermode=PorterDuffXfermode(PorterDuff.Mode.DST_OUT) }
                    c.drawBitmap(raw,null,from.map(spec.fish).android(),erase)
                    c.restore()
                } else {
                    if (pond?.water(c,w,h)!=true) cardBackdrop(c,target,w,h)
                }
                c.restoreToCount(wing)
            }
            flip(c,w,h,0f,t,from,pond?.active==true)
        } finally {
            c.restoreToCount(saved)
        }
    }

    fun card(c:Canvas,w:Float,h:Float,radius:Float) {
        val p=spec.card(w,h,radius)
        if (p.roundedSafety && !reportedInset) {
            reportedInset=true
            Log.i("YujianR14","CARD_FIT_REDUCED reason=rounded_corner")
        }
        cardBackdrop(c,p,w,h)
        shadow(c,p)
        subject(c,p,1f)
    }

    /** K11 staged photo return, excluding the still-moving subject until the exact A endpoint. */
    fun cleanReturn(c:Canvas,photo:Bitmap,frame:Rect,h:Float,p:RealmPlan,windowHeight:Float,unit:Float) {
        if(h<=25) return
        val paint=pen()
        val box=frame.android()
        if(h>=315) { c.drawBitmap(photo,null,box,paint); return }
        c.saveLayer(box,null)
        c.drawBitmap(photo,null,box,paint)
        val front = -52*unit + (windowHeight + 107*unit)*R13.ease(25f,315f,h)
        val positions = FloatArray(17) { it/16f }
        val colors = IntArray(positions.size) { (255*(1-R13.ease(0f,1f,positions[it]))).roundToInt() shl 24 }
        paint.shader=LinearGradient(0f,front-48*unit,0f,front+48*unit,colors,positions,Shader.TileMode.CLAMP)
        paint.xfermode=PorterDuffXfermode(PorterDuff.Mode.DST_IN)
        c.drawRect(box,paint)
        // Before the photo expands to the window, its moving perimeter can
        // intersect the soft recovery front. Feather only the edges inside
        // the viewport. The protected subject is still drawn separately.
        val feather = 48f * unit * (1f - R13.ease(220f,315f,h))
        fun soften(x:Float, y:Float, dx:Float, dy:Float, inset:Float) {
            if (inset <= 0f || feather <= 0f) return
            val band = minOf(feather, inset, box.width() / 2f, box.height() / 2f)
            if (band < .5f) return
            paint.shader = LinearGradient(x,y,x+dx*band,y+dy*band,
                0, android.graphics.Color.BLACK, Shader.TileMode.CLAMP)
            c.drawRect(box,paint)
        }
        soften(box.left,box.top,1f,0f,box.left)
        soften(box.right,box.top,-1f,0f,420f*unit-box.right)
        soften(box.left,box.top,0f,1f,box.top)
        soften(box.left,box.bottom,0f,-1f,windowHeight-box.bottom)
        paint.shader=null
        paint.xfermode=PorterDuffXfermode(PorterDuff.Mode.DST_OUT)
        val home = p.map(spec.fish)
        // Until registration, revealing the photo minus the exact mask would
        // show a second, fish-shaped window into the scene. Hold back a broad
        // feathered field instead. Its opaque ellipse contains all four corners
        // of the source rectangle, including the filtering footprint.
        val moving = swim != null
        val protection = if (moving) ReturnField.coverage(h) else 0f
        if (protection > 0f) {
            val save = c.save()
            c.translate(home.center.x, home.center.y)
            val rx = ReturnField.extent(home.width)
            val ry = ReturnField.extent(home.height)
            c.scale(rx, ry)
            paint.alpha = (255*protection).roundToInt()
            paint.shader = RadialGradient(0f,0f,1.55f,
                intArrayOf(Color.BLACK,Color.BLACK,0),floatArrayOf(0f,1f/1.55f,1f),Shader.TileMode.CLAMP)
            c.drawRect(-1.55f,-1.55f,1.55f,1.55f,paint)
            c.restoreToCount(save)
            paint.shader = null
            paint.alpha = 255
        }
        // At h=220 the mesh is registered. Keep its raw pixels out of the
        // photo until the independent wet-to-original blend is complete.
        if (!moving || h >= 220f) c.drawBitmap(raw,null,home.android(),paint)
        c.restore()
    }

    val derivedOnly get() = options!=null
    fun attachDisplay(context:Context, entry:RealmArchive.Entry) {
        val result = nextDisplay ?: finish ?: return
        if (options==null || !result.complete || entry.spec!=spec || result.image === raw || !canArchive) return
        val seal = proof ?: return
        if (!seal.encode().contentEquals(entry.proof)) return
        seal.validate(result.image,spec,false)
        val db=archive(context)
        if(db.layer(entry,RealmArchive.DISPLAY_VERSION)!=null) return
        val data=ByteArrayOutputStream()
        check(result.image.compress(Bitmap.CompressFormat.PNG,100,data))
        db.attachBound(entry,data.toByteArray())
    }

    fun stage(context:Context,account:String,client:String,source:ScanOwner,normalized:File) {
        require(source==spec.owner && !raw.isRecycled)
        val db=archive(context)
        val version=if (account.startsWith("guest:")) db.mediaVersion(account,normalized.absolutePath)
            .substringAfterLast("#") else ""
        val saved = if (trim == null && options==null) spec.copy(material="A") else spec
        if (options!=null) {
            require(canArchive)
            val seal = requireNotNull(proof)
            encodeBase()
            db.prepare(account,client,source,saved,requireNotNull(encoded),version,proof=seal.encode())
            if (BuildConfig.DEBUG) Log.i("Realm29","base durable bytes=${encoded?.size}")
            return
        }
        val png=ByteArrayOutputStream()
        check(raw.compress(Bitmap.CompressFormat.PNG,100,png))
        db.prepare(account,client,source,saved,png.toByteArray(),version)
        finish?.let { layer ->
            runCatching {
                val data=ByteArrayOutputStream()
                check(layer.image.compress(Bitmap.CompressFormat.PNG,100,data))
                db.attach(account,client,saved,UnderwaterFinish.variant,data.toByteArray())
            }.onFailure { Log.w("FishV9","attachment skipped") }
        }
    }

    companion object {
        val enabled get() = BuildConfig.R14_REALM
        val enhancementEnabled get() = BuildConfig.R22 || V131.presentation
        fun archive(context:Context)=RealmArchive(File(context.noBackupFilesDir,"realms/r14"))

        suspend fun restore(context:Context,account:String,id:String,client:String?,image:String): RealmMaster? {
            if (!enabled) return null
            val entry=archive(context).resolve(account,id,client,image) ?: return null
            val s=entry.spec
            val pool = if (s.scene.startsWith("r262_")) {
                if (!RealmPairs.active) return null
                RealmPairs.archived.map { it.first }
            } else FishRealmRuntime.catalog(context)?.scenes ?: return null
            val asset=pool.singleOrNull {
                it.id==s.scene && it.version==s.revision && it.sha256==s.sceneSha
            } ?: error("R14_SCENE_VERSION")
            val ready=FishRealmRuntime.archivedArt(context, asset) as? FishRealmAssetResult.Ready
                ?: error("R14_ASSET")
            val raw=checkNotNull(BitmapFactory.decodeByteArray(entry.png,0,entry.png.size))
            require(raw.width==s.cut.width.toInt() && raw.height==s.cut.height.toInt())
            val second = RealmPairs.back(asset)?.let {
                if (it.file == asset.file && it.sha256 == asset.sha256) ready.copy(scene=it)
                else FishRealmRuntime.archivedArt(context, it) as? FishRealmAssetResult.Ready ?: return null
            }
            if (s.cardHash.isNotEmpty() && s.cardHash != second?.scene?.sha256) return null
            val seal = entry.proof?.let(RealmBase::decode)
            seal?.validate(raw,s)
            val master=prepare(s,ready.image.asAndroidBitmap(),raw,true,second)
            master.proof = seal
            if (master.options!=null) {
                if (!V131.presentation || second==null) return null
                val edit = runCatching {
                    val bytes = archive(context).layer(entry,RealmArchive.DISPLAY_VERSION) ?: return@runCatching null
                    val image = requireNotNull(BitmapFactory.decodeByteArray(bytes,0,bytes.size))
                    require(image.width==raw.width && image.height==raw.height)
                    seal?.validate(image,s,false)
                    image
                }.getOrNull()
                master.finish = if (seal != null) seal.layer(edit ?: raw,s,edit != null)
                    else UnderwaterFinish.from(edit ?: return null,s)
                master.trim=optionalVisual(s.owner.attempt,"restoredTrim") {
                    RealmTrim.create(requireNotNull(master.finish).workImage,s.material)
                }
                if (BuildConfig.DEBUG) Log.i("Realm29","restore sealed=${seal!=null} enhanced=${edit!=null} dir=${seal?.reason}")
            } else if (BuildConfig.R22) runCatching {
                // A saved display is immutable. Previous renderers have the same
                // attachment format, binding and dimensions. Never recompute an old catch.
                val store = archive(context)
                val flags = UnderwaterFinish.variant and 3
                val bytes = store.layer(entry,UnderwaterFinish.variant)
                    ?: (BodyRepair.VERSION-1 downTo 2).firstNotNullOfOrNull { version -> store.layer(entry,version*4+flags) }
                    ?: return@runCatching
                val info=BitmapFactory.Options().apply { inJustDecodeBounds=true }
                BitmapFactory.decodeByteArray(bytes,0,bytes.size,info)
                require(info.outWidth==raw.width && info.outHeight==raw.height)
                val image=checkNotNull(BitmapFactory.decodeByteArray(bytes,0,bytes.size))
                master.finish=UnderwaterFinish.from(image,s)
                if (PageMatte.enabled && s.material != "A") master.trim = RealmTrim.create(image,s.material)
                Log.i("FishV9","attachment restored")
            }.onFailure { Log.w("FishV9","attachment ignored") }
            return master
        }

        internal fun build(stage:ScanProjection,a:FishScanRenderAssets,locked:FishRealmRuntime.LockedScene,mask:String,input:MotionInput?=null): RealmMaster? {
            if (!enabled) return null
            val scene=locked.scene
            val v=stage.viewport
            val crop=locked.crop
            require(stage.owner.attempt==locked.attemptId && a.roi==Rect(0f,0f,1f,1f))
            require(if (V131.enabled(stage.owner.attempt)) mask.isNotBlank() else !a.displayCut)
            val spec=RealmSpec(stage.owner,mask,scene.id,scene.version,scene.sha256,v.width,v.height,
                Rect(crop.left,crop.top,crop.right,crop.bottom),stage.photo,a.photoWidth,a.photoHeight,
                a.cutoutSrcPx,stage.map(a.fishBounds),stage.map(a.centroid),1,
                V131.options(stage.owner.attempt)?.takeIf { it.enabled && locked.duration==7800 }?.token ?: locked.material,locked.back?.scene?.sha256.orEmpty())
            val pixels = input?.isolated ?: a.fishCutout.asAndroidBitmap()
            return prepare(spec,locked.image.asAndroidBitmap(),pixels,false,locked.back,input?.isolated).also {
                if (input != null) it.seal(input)
                it.route = locked.route
                it.handoffMs = locked.duration - 520f
                it.ceiling = stage.viewport.shutter.y - stage.viewport.diameter
                it.visibleArea = stage.viewport.protection
            }
        }

        private fun prepare(seed:RealmSpec,source:Bitmap,raw:Bitmap,restore:Boolean,back:FishRealmAssetResult.Ready?,isolated:Bitmap?=null):RealmMaster {
            val modern=V131Options.parse(seed.material)!=null
            val grid=if(modern) requireNotNull(FishWorkGrid.forSpec(seed)) { "GRID_PRECISION" } else null
            if(grid!=null) {
                val runtime=Runtime.getRuntime()
                val available=runtime.maxMemory()-runtime.totalMemory()+runtime.freeMemory()
                require(grid.peakBytes + 24_000_000L <= available) { "GRID_MEMORY" }
            }
            val w=seed.width
            val h=seed.height
            val scale=minOf(1f,seed.crop.width/w,sqrt(3000000f/(w*h)))
            val bw=max(1,(w*scale).roundToInt())
            val bh=max(1,(h*scale).roundToInt())
            val bg=Bitmap.createBitmap(bw,bh,Bitmap.Config.ARGB_8888)
            val canvas=Canvas(bg)
            val crop=seed.crop
            require(crop.left >= -.1f && crop.top >= -.1f && crop.right <= source.width+.1f &&
                crop.bottom <= source.height+.1f)
            val paint=Paint(Paint.ANTI_ALIAS_FLAG or Paint.FILTER_BITMAP_FLAG)
            canvas.drawBitmap(source,null,RectF(-crop.left*bw/crop.width,-crop.top*bh/crop.height,
                (source.width-crop.left)*bw/crop.width,(source.height-crop.top)*bh/crop.height),paint)
            fun sample(x:Float,y:Float)=bg.getPixel((x*bw/420).roundToInt().coerceIn(0,bw-1),
                (y*bh/935).roundToInt().coerceIn(0,bh-1))
            val side=if (restore) seed.side else RealmColor.side { x,y->sample(x.toFloat(),y.toFloat()) }
            canvas.save()
            canvas.scale(bw/420f,bh/935f)
            paint.shader=RadialGradient(if(side>0)80f else 340f,128f,580f,0x0afffae1,0x00fffae1,Shader.TileMode.CLAMP)
            canvas.drawRect(0f,0f,420f,935f,paint)
            paint.shader=LinearGradient(0f,0f,0f,935f,0x00052d39,0x07052d39,Shader.TileMode.CLAMP)
            canvas.drawRect(0f,0f,420f,935f,paint)
            canvas.restore()
            val work=grid?.sampleBitmap(isolated ?: raw) ?: isolated ?: raw
            val rw=work.width
            val rh=work.height
            val read=IntArray(rw*rh)
            work.getPixels(read,0,rw,0,0,rw,rh)
            val sx=seed.rawScale*(grid?.xPitch ?: 1f)
            val sy=seed.rawScale*(grid?.yPitch ?: 1f)
            val output=IntArray(read.size)
            val plate=IntArray(bw*bh)
            bg.getPixels(plate,0,bw,0,0,bw,bh)
            var l=rw;var top=rh;var r=0;var b=0
            val fish=seed.fish
            for(i in read.indices) {
                if(read[i] ushr 24 == 0) continue
                val u=i%rw
                val v=i/rw
                l=min(l,u);r=max(r,u+1);top=min(top,v);b=max(b,v+1)
                val x=(fish.left+(u+.5f)*sx)*420/w
                val y=(fish.top+(v+.5f)*sy)*935/h
                val ex=((x+12*side)*bw/420).toInt().coerceIn(0,bw-1)
                val ey=((y-8)*bh/935).toInt().coerceIn(0,bh-1)
                output[i]=RealmColor.wet(read,rw,i,x,y,plate[ey*bw+ex])
            }
            // Bounds in the archive remain the exact upright source bounds, including
            // thin fins which may fall between the working grid's pixel centers.
            if(grid?.scaled==true) {
                val row=IntArray(raw.width)
                l=raw.width; top=raw.height; r=0; b=0
                for(y in 0 until raw.height) {
                    raw.getPixels(row,0,raw.width,0,y,raw.width,1)
                    val first=row.indexOfFirst { it ushr 24 != 0 }
                    if (first<0) continue
                    l=min(l,first)
                    r=max(r,row.indexOfLast { it ushr 24 != 0 }+1)
                    top=min(top,y)
                    b=y+1
                }
            }
            check(r>l && b>top)
            val bounds=Rect(fish.topLeft+Offset(l.toFloat(),top.toFloat())*seed.rawScale,
                fish.topLeft+Offset(r.toFloat(),b.toFloat())*seed.rawScale)
            val spec=seed.copy(side=side,bounds=bounds)
            if(restore) require(spec==seed)
            val wet=Bitmap.createBitmap(output,rw,rh,Bitmap.Config.ARGB_8888)
            val offsets=IntArray(2)
            val blur=Paint().apply { maskFilter=BlurMaskFilter(11*spec.unit/spec.rawScale/(grid?.pitch ?: 1f),BlurMaskFilter.Blur.NORMAL) }
            val shadow=work.extractAlpha(blur,offsets)
            val at=fish.topLeft+Offset(offsets[0]*sx,offsets[1]*sy)+
                Offset(-7f*side,9f)*spec.unit
            val shade=Rect(at,at+Offset(shadow.width*sx,shadow.height*sy))
            Log.i("YujianR14","master="+spec.scene+" side="+side+" restore="+restore)
            return RealmMaster(spec,raw,bg,wet,shadow,shade,back,work)
        }
    }
}

internal fun safeToInspect(complete: Boolean, rawGaps: List<BodyProfile.Gap>) = complete && rawGaps.all { it.safe }

internal fun acceptStatic(elapsed: Long, sinceLock: Long?, used: Boolean, adopted: Boolean) =
    !used && !adopted && withinEnhancementBudget(elapsed) &&
        (sinceLock == null || sinceLock in 0L until 2_150_000_000L)
