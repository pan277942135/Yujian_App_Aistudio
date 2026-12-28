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
import com.yujian.ai.ui.recognition.realm.FishRealmAssetLoader
import com.yujian.ai.ui.recognition.realm.FishRealmRuntime
import java.io.*
import kotlin.math.*

// Measured from submission, including dispatcher queue time. Never await this
// budget on the reveal thread. Cancellation and the scan deadline still win.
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
) {
    private val options=V131Options.parse(spec.material)
    private val window=LayerWindow()
    internal val water = RealmPairs.playable.singleOrNull {
        it.scene.id==spec.scene && it.scene.version==spec.revision && it.scene.sha256==spec.sceneSha
    }
    @Volatile private var scales: ScaleLight? = null
    private var lockedTip: Offset? = null
    private var anchorVertices: FloatArray? = null
    internal var headAtLock: Offset? = null
        private set

    /** During revealSubject, after writing the unpadded mesh and before drawing the body. */
    internal fun surfacePoint(base: Rect, uv: Offset, s: Float): Offset {
        val path=motion
        return if (s<=3860f || path==null) base.topLeft+Offset(uv.x*base.width,uv.y*base.height)
        else TailWater.project(vertices,path.columns,path.rows,uv)
    }

    internal fun anchor(plan: RealmPlan, s: Float): Offset? {
        val uv=scales?.tip ?: return null
        if (s>=TailWater.LOCK) lockedTip?.let { return it }
        val base=plan.map(spec.fish)
        if (s<TailWater.LOCK) return surfacePoint(base,uv,s)
        val path=motion
        val head=Offset(1-uv.x,1-uv.y)
        val point=if (path==null) {
            headAtLock=surfacePoint(base,head,s)
            surfacePoint(base,uv,s)
        } else {
            // Even if the first visible frame skipped the lock, sample exactly that pose.
            val fixed=anchorVertices ?: return null
            val grid=bodyGrid ?: return null
            grid.write(path.frame(base,TailWater.leadTime(s),0f),fixed)
            if (!path.safeMesh(fixed,spec.width,ceiling)) return null
            headAtLock=TailWater.project(fixed,path.columns,path.rows,head)
            TailWater.project(fixed,path.columns,path.rows,uv)
        }
        lockedTip=point
        return point
    }
    private var shadowGrid:Swim.Grid?=null
    private var motionRejected=false
    internal val approved get() = options==null || finish?.complete==true
    internal val motion get() = swim?.takeUnless { motionRejected }
    internal val pondFinish get() = finish
    internal fun pondTexture(layer: UnderwaterFinish): Pair<Bitmap, Int> {
        val edge = trim ?: return layer.image to 0
        val image = Bitmap.createBitmap(edge.image.width, edge.image.height, Bitmap.Config.ARGB_8888)
        val canvas = Canvas(image)
        canvas.drawBitmap(edge.image, 0f, 0f, pen(options?.let { it.style.opacity(5000f,it.strength) } ?: 1f))
        canvas.drawBitmap(layer.image, edge.pad.toFloat(), edge.pad.toFloat(), pen())
        return image to edge.pad
    }
    internal val endpoint get() = finish?.image
    // Read-only evidence for the optical overlay. Never derive a new orientation.
    internal val visibleHeading get() = finish?.takeIf { it.complete }?.direction?.axis
    @Volatile private var finish: UnderwaterFinish? = null
    private var trim: RealmTrim? = null
    private var pendingTrim: RealmTrim? = null
    private var pendingSwim: Swim? = null
    private var swim: Swim? = null
    private var route = "center"
    private var ceiling = 0f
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
            window.start(android.os.SystemClock.uptimeMillis())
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

    internal fun reprojectFrom(previous: RealmMaster) {
        if (water==null || previous.water!=water || previous.spec.owner!=spec.owner ||
            previous.spec.maskSha!=spec.maskSha || previous.spec.material!=spec.material ||
            previous.raw!==raw || previous.handoffMs!=handoffMs) return
        val layer=previous.finish?.takeIf { it.complete } ?: return
        val checked=prepareSwim(layer,previous.trim?.pad ?: 0)
        trim=previous.trim
        swim=checked.first
        refusal=checked.second
        finish=layer
        scales=previous.scales
        anchorVertices=swim?.let { FloatArray(2*(it.columns+1)*(it.rows+1)) }
    }

    internal fun markEligibility(reason: String) {
        refusal = reason
        V131.note(spec.owner.attempt,"eligibility" to reason,"scene" to spec.scene)
        V131.layer(spec.owner.attempt,3,raw)
    }

    private fun prepareSwim(layer: UnderwaterFinish, pad: Int): Pair<Swim?,String> {
        if (!layer.complete) return null to "BODY_UNSAFE"
        val decision = layer.direction ?: return null to "NO_DIRECTION"
        val heading = decision.axis ?: return null to decision.reason
        V101Receipt.note(spec.owner.attempt,"鱼框" to spec.fish,"路线顶界" to ceiling,
            "路线边距" to pad*spec.rawScale,"头向分量" to "${heading.x},${heading.y}")
        if(options!=null) {
            val turn=layer.turn ?: return null to "DORSAL_CONFLICT"
            val margin=max(pad*spec.rawScale, max((shadowBox.width-spec.fish.width)/2+7*spec.unit,
                (shadowBox.height-spec.fish.height)/2+9*spec.unit))
            return Swim.orient(spec.fish,spec.width,ceiling,route,handoffMs,heading,margin,turn)
        }
        return Swim.evaluate(spec.fish,spec.width,ceiling,route,handoffMs,heading,pad*spec.rawScale)
    }

    internal fun reportDraw() {
        val layer = finish
        if (options!=null) {
            V131.note(spec.owner.attempt,"meshFrames" to samples,"reason" to refusal,
                "motion" to if (samples>0 && !motionRejected) "DRAWN" else "STATIC")
            V131.replay(this)
        }
        V101Receipt.note(spec.owner.attempt,"采用px" to (layer?.review?.texture ?: 0),
            "静态层" to when { painted -> "DRAWN"; layer!=null -> "ADOPTED"; else -> "NOT_RUN" },
            "网格" to if (samples>0) "DRAWN" else "NOT_RUN", "主体时刻数" to samples,
            "网格最大间隔ms" to maxDrawGap.takeIf { samples>1 },
            "网格最大转角rad" to maxTurnStep.takeIf { samples>1 },
            "原位保护" to if (swim!=null) "SOFT_UNTIL_REGISTERED" else "ALIGNED",
            "首帧ms" to firstMesh.takeIf { it.isFinite() }, "末帧ms" to lastMesh.takeIf { it.isFinite() },
            "中心位移px" to displacement.takeIf { samples>0 }, "网格相对尾幅px" to (tailHi-tailLo).takeIf { samples>1 })
        if ((layer?.review?.texture ?: 0)>0)
            V101Receipt.note(spec.owner.attempt,"修补" to if (painted) "DRAWN" else "ADOPTED")
    }

    private fun mesh(c: Canvas, bitmap: Bitmap, path: Swim, base: Rect, time: Float, register: Float, pad: Float, alpha:Float=1f,
                     stars: ScanWave?=null, plan: RealmPlan?=null) {
        val grid = if (pad == 0f) bodyGrid ?: path.Grid(0f,0f).also { bodyGrid=it }
            else trimGrid ?: path.Grid(pad/raw.width,pad/raw.height).also { trimGrid=it }
        grid.write(path.frame(base,time,register),vertices)
        // Draw behind the real body, with the very same unpadded vertices.
        if (plan!=null) stars?.glints(c,plan,time)
        c.drawBitmapMesh(bitmap,path.columns,path.rows,vertices,0,null,0,pen(alpha))
    }

    internal fun revealSubject(c: Canvas, plan: RealmPlan, time: Float, register: Float, stars: ScanWave?=null) {
        if (options!=null) window.close()
        if (time>=2150f) consumed=true
        val path = motion
        if (path == null || time <= 3860f || register >= 220f) {
            stars?.glints(c,plan,time)
            subject(c,plan,RealmSpec.wet(time,handoffMs),time)
            scales?.draw(c,plan.map(spec.fish),time,handoffMs,null,vertices)
            return
        }
        val base = plan.map(spec.fish)
        trim?.let {
            val opacity=options?.let { o -> o.style.opacity(time,o.strength) } ?: 1f
            if(opacity>0) mesh(c,it.image,path,base,time,register,it.pad.toFloat(),opacity)
        }
        mesh(c,finish?.image ?: wet,path,base,time,register,0f,stars=stars,plan=plan)
        scales?.draw(c,base,time,handoffMs,path,vertices)
        painted = finish != null
        if (painted && options!=null && samples==0) V131.note(spec.owner.attempt,"state" to "DRAWN")
        if (register <= 0 && time != lastMesh) {
            val pose = path.frame(base,time,register)
            if (samples++ == 0) firstMesh = time
            if (lastMesh.isFinite()) {
                maxDrawGap = max(maxDrawGap,time-lastMesh)
                maxTurnStep = max(maxTurnStep,abs(pose.angle-lastAngle))
            }
            lastAngle = pose.angle
            lastMesh = time
            displacement = max(displacement,(pose.center-spec.fish.center).getDistance())
            val tip = path.tailResidual(pose)
            tailHi = max(tailHi,tip)
            tailLo = min(tailLo,tip)
        }
    }

    internal fun revealShadow(c:Canvas,plan:RealmPlan,time:Float,register:Float) {
        if (options!=null) window.close()
        val path=motion
        if (path == null || time<=3860f || register>=220f) {
            shadow(c,plan,1f-R13.ease(85f,330f,register))
            return
        }
        val pose = path.frame(plan.map(spec.fish),time,register)
        if(options!=null) {
            val grid=shadowGrid ?: path.Grid((shadowBox.width/spec.fish.width-1)/2,
                (shadowBox.height/spec.fish.height-1)/2).also { shadowGrid=it }
            grid.write(pose,vertices)
            val dx=(shadowBox.center.x-spec.fish.center.x)*pose.scale
            val dy=(shadowBox.center.y-spec.fish.center.y)*pose.scale
            for(i in 0 until (path.rows+1)*(path.columns+1)*2 step 2) {
                vertices[i]+=dx*pose.c-dy*pose.s
                vertices[i+1]+=dx*pose.s+dy*pose.c
            }
            if(register==0f && !path.safeMesh(vertices,spec.width,ceiling)) {
                motionRejected=true
                refusal="FRAME_BOUNDS"
                return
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

    internal fun subjectMask(t: Float) = if (t >= 247f) finish?.image ?: wet else raw

    internal suspend fun enhance(photo: Bitmap, start: Long, cancelled: () -> Boolean) {
        fun elapsed() = android.os.SystemClock.elapsedRealtimeNanos() - start
        fun expired() = cancelled() || !withinEnhancementBudget(elapsed())
        var outcome = "BODY_PREPARATION_REJECTED"
        try {
            V101Receipt.note(spec.owner.attempt,"队列us" to elapsed()/1000)
            if (expired()) return
            val result = UnderwaterFinish.build(raw,wet,photo,background,spec,::expired) { outcome = it }
                ?: return
            if (result.shadow.width != shade.width || result.shadow.height != shade.height) {
                outcome = "SHADOW_SIZE"
                return
            }
            if (options!=null) {
                val key=spec.owner.attempt
                if (!result.complete || back==null || expired()) return
                val axis=result.direction?.axis
                val tail=if(axis==null) 0f else -(if(raw.width>raw.height) axis.x else axis.y)
                val material=RealmTrim.create(result.image,spec.material,tail)
                val checked=prepareSwim(result,material?.pad ?: 0)
                outcome=checked.second
                V131.note(key,"state" to "COMPUTED","plan" to outcome)
                kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.Main.immediate) {
                    val now=android.os.SystemClock.uptimeMillis()
                    val ok=window.commit(now,elapsed(),!cancelled() && V131.enabled(key) && !consumed) {
                        trim=material
                        swim=checked.first
                        refusal=outcome
                        finish=result
                        V131.note(key,"state" to "ADOPTED","route" to (swim?.route ?: "STATIC"))
                    }
                    if (!ok) outcome="WINDOW_CLOSED"
                }
                // Optional optics cannot consume the adoption budget of the V13.1 body.
                if (water!=null && axis!=null && finish===result && !expired()) {
                    val layer=ScaleLight.prepare(raw,result.image,axis,water,::expired) ?: return
                    val scratch=checked.first?.let { FloatArray(2*(it.columns+1)*(it.rows+1)) }
                    kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.Main.immediate) {
                        val now=android.os.SystemClock.elapsedRealtimeNanos()
                        if (!expired() && !consumed && V131.enabled(key) &&
                            (!locked || now-lockedNs in 0L..1_600_000_000L)) {
                            scales=layer
                            anchorVertices=scratch
                            V131.note(key,"tail" to if (layer.tip==null) "UNAVAILABLE" else "PREPARED")
                        }
                    }
                }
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
        } catch (cancel:kotlinx.coroutines.CancellationException) {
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
                !withinEnhancementBudget(ns) -> "PREP_BUDGET"
                cancelled() -> "PREP_CANCELLED"
                else -> outcome
            }
            synchronized(this) {
                if (!locked && refusal=="PREPARING") refusal = reason
            }
            V131.note(spec.owner.attempt,"enhanceUs" to ns/1000,"outcome" to reason)
            V101Receipt.note(spec.owner.attempt,"T9us" to ns/1000,"就绪" to reason)
            Log.i("FishV9","ready=${finish!=null} ns=$ns late=${expired()} attempt=${spec.owner.attempt} reason=$reason lock=$refusal")
        }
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
        if(opacity<=0) return
        val paint=pen(.08f*opacity)
        paint.color=0xff063c4b.toInt()
        paint.alpha=(255*.08f*opacity).roundToInt().coerceIn(0,255)
        c.drawBitmap(finish?.shadow ?: shade,null,p.map(shadowBox).android(),paint)
    }

    fun subject(c:Canvas,p:RealmPlan,weight:Float,time:Float=5000f) {
        if (weight>0f) {
            consumed=true
            if (finish!=null && !painted && options!=null) V131.note(spec.owner.attempt,"state" to "DRAWN")
            if (finish != null) painted=true
        }
        val wet=finish?.image ?: this.wet
        val dst=p.map(spec.fish).android()
        if (weight > 0f) trim?.let { edge ->
            val border = RectF(dst)
            val pad = edge.pad * dst.width() / raw.width
            border.inset(-pad, -pad)
            c.drawBitmap(edge.image, null, border, pen(weight*(options?.let { it.style.opacity(time,it.strength) } ?: 1f)))
        }
        // Once Paint quantizes either contribution to full opacity, avoid re-sampling
        // through a saveLayer with a fractional origin. Use the exact endpoint transform.
        val wetAlpha = (255 * weight).roundToInt().coerceIn(0, 255)
        if (wetAlpha == 0 || wetAlpha == 255) {
            c.drawBitmap(if (wetAlpha == 255) wet else raw,null,dst,pen())
            return
        }
        // ADD in an isolated transparent layer interpolates premultiplied RGB and alpha together.
        c.saveLayer(dst,null)
        c.drawBitmap(raw,null,dst,pen(1-weight))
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
        val result=finish ?: return
        if (options==null || !result.complete || entry.spec!=spec) return
        val data=ByteArrayOutputStream()
        check(result.image.compress(Bitmap.CompressFormat.PNG,100,data))
        archive(context).attachBound(entry,data.toByteArray())
    }

    fun stage(context:Context,account:String,client:String,source:ScanOwner,normalized:File) {
        val png=ByteArrayOutputStream()
        check(raw.compress(Bitmap.CompressFormat.PNG,100,png))
        val db=archive(context)
        val version=if (account.startsWith("guest:")) db.mediaVersion(account,normalized.absolutePath)
            .substringAfterLast("#") else ""
        val saved = if (trim == null && options==null) spec.copy(material="A") else spec
        db.prepare(account,client,source,saved,png.toByteArray(),version)
        if (options!=null) return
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
        val enhancementEnabled get() = BuildConfig.R22 || V131.available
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
            val ready=FishRealmAssetLoader(context).load(asset) as? com.yujian.ai.ui.recognition.realm.FishRealmAssetResult.Ready
                ?: error("R14_ASSET")
            val raw=checkNotNull(BitmapFactory.decodeByteArray(entry.png,0,entry.png.size))
            require(raw.width==s.cut.width.toInt() && raw.height==s.cut.height.toInt())
            val second = RealmPairs.back(asset)?.let {
                if (it.file == asset.file && it.sha256 == asset.sha256) ready.copy(scene=it)
                else FishRealmAssetLoader(context).load(it) as? FishRealmAssetResult.Ready ?: return null
            }
            if (s.cardHash.isNotEmpty() && s.cardHash != second?.scene?.sha256) return null
            val master=prepare(s,ready.image.asAndroidBitmap(),raw,true,second)
            if (master.options!=null) {
                if (!V131.available || second==null) return null
                val payload=archive(context).layer(entry,RealmArchive.DISPLAY_VERSION) ?: return null
                val image=BitmapFactory.decodeByteArray(payload,0,payload.size) ?: return null
                if (image.width!=raw.width || image.height!=raw.height) return null
                master.finish=UnderwaterFinish.from(image,s)
                master.trim=RealmTrim.create(image,s.material)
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

        internal fun build(stage:ScanProjection,a:FishScanRenderAssets,locked:FishRealmRuntime.LockedScene,mask:String): RealmMaster? {
            if (!enabled) return null
            val scene=locked.scene
            val v=stage.viewport
            val crop=locked.crop
            require(stage.owner.attempt==locked.attemptId && a.roi==Rect(0f,0f,1f,1f) && !a.edgeCut)
            val spec=RealmSpec(stage.owner,mask,scene.id,scene.version,scene.sha256,v.width,v.height,
                Rect(crop.left,crop.top,crop.right,crop.bottom),stage.photo,a.photoWidth,a.photoHeight,
                a.cutoutSrcPx,stage.map(a.fishBounds),stage.map(a.centroid),1,
                V131.options(stage.owner.attempt)?.takeIf { it.enabled && locked.back!=null }?.token ?: locked.material,locked.back?.scene?.sha256.orEmpty())
            return prepare(spec,locked.image.asAndroidBitmap(),a.fishCutout.asAndroidBitmap(),false,locked.back).also {
                it.route = locked.route
                it.handoffMs = locked.duration - 520f
                it.ceiling = stage.viewport.shutter.y - stage.viewport.diameter
            }
        }

        private fun prepare(seed:RealmSpec,source:Bitmap,raw:Bitmap,restore:Boolean,back:FishRealmAssetResult.Ready?):RealmMaster {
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
            val rw=raw.width
            val rh=raw.height
            val read=IntArray(rw*rh)
            raw.getPixels(read,0,rw,0,0,rw,rh)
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
                val x=(fish.left+(u+.5f)*seed.rawScale)*420/w
                val y=(fish.top+(v+.5f)*seed.rawScale)*935/h
                val ex=((x+12*side)*bw/420).toInt().coerceIn(0,bw-1)
                val ey=((y-8)*bh/935).toInt().coerceIn(0,bh-1)
                output[i]=RealmColor.wet(read,rw,i,x,y,plate[ey*bw+ex])
            }
            check(r>l && b>top)
            val bounds=Rect(fish.topLeft+Offset(l.toFloat(),top.toFloat())*seed.rawScale,
                fish.topLeft+Offset(r.toFloat(),b.toFloat())*seed.rawScale)
            val spec=seed.copy(side=side,bounds=bounds)
            if(restore) require(spec==seed)
            val wet=Bitmap.createBitmap(output,rw,rh,Bitmap.Config.ARGB_8888)
            val offsets=IntArray(2)
            val blur=Paint().apply { maskFilter=BlurMaskFilter(11*spec.unit/spec.rawScale,BlurMaskFilter.Blur.NORMAL) }
            val shadow=raw.extractAlpha(blur,offsets)
            val at=fish.topLeft+Offset(offsets[0].toFloat(),offsets[1].toFloat())*spec.rawScale+
                Offset(-7f*side,9f)*spec.unit
            val shade=Rect(at,at+Offset(shadow.width.toFloat(),shadow.height.toFloat())*spec.rawScale)
            Log.i("YujianR14","master="+spec.scene+" side="+side+" restore="+restore)
            return RealmMaster(spec,raw,bg,wet,shadow,shade,back)
        }
    }
}

internal fun safeToInspect(complete: Boolean, rawGaps: List<BodyProfile.Gap>) = complete && rawGaps.all { it.safe }

internal fun acceptStatic(elapsed: Long, sinceLock: Long?, used: Boolean, adopted: Boolean) =
    !used && !adopted && withinEnhancementBudget(elapsed) &&
        (sinceLock == null || sinceLock in 0L until 2_150_000_000L)
