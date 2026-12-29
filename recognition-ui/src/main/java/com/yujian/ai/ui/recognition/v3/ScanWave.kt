package com.yujian.ai.ui.recognition.v3

import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.RectF
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.graphics.*
import androidx.compose.ui.graphics.drawscope.*
import com.yujian.ai.ui.recognition.realm.FishRealmCropRect
import kotlin.math.*
import kotlin.random.Random

/** Prepared once per selected image on Default. No decoding or full-frame allocation in draw. */
class ScanWave internal constructor(
    edges: FishContourDistanceField?,
    stage: ScanProjection,
    frozen: Bitmap,
    realm: Bitmap,
    crop: FishRealmCropRect,
    private val viewportW: Float,
    private val viewportH: Float,
    pivot: Offset,
    val master: RealmMaster?,
    internal val optics: FlowR2MainLight,
    val source: Rect,
    val localOnly: Boolean,
    private val lockTime: Float,
    internal val motionInput:MotionInput?=null,
) {
    val hasField=edges!=null
    val w = edges?.width ?: 1
    val h = edges?.height ?: 1
    private val n = w * h
    private val modern = master?.water!=null || localOnly
    val onPhoto get() = localOnly || master?.approved!=true
    private val flex=motionInput?.let { optionalVisual(it.owner.attempt,"localMesh") { PhotoFlex.plan(it.support) } }
    internal val localPrepared get()=flex!=null
    private val owner=stage.owner
    private val config=V131.options(owner.attempt)?.token
    internal var presentationLocked=false
        private set
    private var localEnabled=false
    internal fun lockPresentation(duration:Int,previous:ScanWave?=null) {
        if (presentationLocked) return
        presentationLocked=true
        master?.lockPresentation(duration)
        val input=motionInput ?: return
        // Lock the prepared fallback at S0 too. A stale viewport must never
        // revive an invalidated attempt, including when no master exists.
        localEnabled=localPrepared && (previous==null ||
            previous.localEnabled && previous.motionInput===input) &&
            V131.enabled(owner.attempt) && V131.options(owner.attempt)?.token==config &&
            input.matches(owner,input.raw,input.maskSha)
    }
    internal val action get()=optics.motion(!onPhoto,master?.actionRoute,localEnabled)
    internal fun localReport()=when {
        !onPhoto -> "INDEPENDENT"
        !localPrepared -> "NO_SAFE_REGION"
        !localEnabled -> "NOT_ADOPTED"
        else -> flex?.report()
    }
    internal fun drawLocal(c:Canvas,s:Float) {
        if (!onPhoto || !localEnabled || flex==null || motionInput==null) return
        if (!motionInput.matches(owner,motionInput.raw,motionInput.maskSha)) { localEnabled=false; return }
        flex.draw(c,motionInput.raw,source,s)
    }
    private fun localPoint(uv:Offset,s:Float):Offset {
        if (localEnabled && flex!=null && s>3860f && s<7280f) {
            flex.update(source,s)
            return flex.project(uv)
        }
        return source.topLeft+Offset(uv.x*source.width,uv.y*source.height)
    }
    internal fun target(plan:RealmPlan,s:Float):Offset? {
        if(!onPhoto) return master?.anchor(plan,s,optics)
        fun point(uv:Offset)=localPoint(uv,min(s,lockTime))
        return optics.resolve(s,lockTime,viewportW,viewportH,optics.tip?.let(::point),::point)
    }
    internal fun position(plan:RealmPlan,uv:Offset,s:Float):Offset =
        if(onPhoto || master==null) localPoint(uv,s)
        else master.surfacePoint(plan.map(source),uv,s)
    private val unit = if (modern) viewportW/420f else stage.unit
    private val dx = viewportW / unit / w
    private val dy = viewportH / unit / h
    private val ox = pivot.x / unit
    private val oy = pivot.y / unit
    private val old = IntArray(n)
    private val next = IntArray(n)
    // Gate synthetic pixels by the exact same per-cell retirement as the
    // original photo. This surface is allocated once, never read back.
    private val retired = if(hasField && master?.derivedOnly==true) IntArray(n) else null
    private val alphaMap = retired?.let { Bitmap.createBitmap(w,h,Bitmap.Config.ARGB_8888) }
    private val keep = Paint(Paint.FILTER_BITMAP_FLAG).apply {
        xfermode=android.graphics.PorterDuffXfermode(android.graphics.PorterDuff.Mode.DST_IN)
    }
    internal fun composite(c:Canvas, draw:()->Unit) {
        val mask=alphaMap
        if(mask==null || !requireNotNull(master).approved) { draw();return }
        val save=c.saveLayer(0f,0f,viewportW,viewportH,null)
        try {
            draw()
            c.drawBitmap(mask,null,RectF(0f,0f,viewportW,viewportH),keep)
        } finally { c.restoreToCount(save) }
    }
    private val out = IntArray(n)
    val surface = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888)
    val image = surface.asImageBitmap()
    private val field = FloatArray(n)
    private val coverage = FloatArray(n)
    private val nx = FloatArray(n)
    private val ny = FloatArray(n)
    private val light = FloatArray(n)
    private val diagonal = hypot(w * dx, h * dy)
    private val moon = master?.spec?.scene=="r262_moon"
    private val inside = edges?.inside ?: BooleanArray(0)
    private val photoOnlyCells=edges?.photoOnlyCells
    private val stars: TailStars?
    private val minimal=StarReceipts()
    private val starPaint=Paint(Paint.ANTI_ALIAS_FLAG).apply { color=0xffffedaf.toInt() }
    val starMode get()=if (stars!=null) "FIELD" else if (optics.outline.size>=6) "PAIR" else "UNAVAILABLE"
    fun gatherEvidence()=(stars?.receipts ?: minimal).summary()
    private val distance = edges?.let { samples -> FloatArray(n) { samples.distanceNorm[it] * diagonal } } ?: FloatArray(0)
    private val flecks = ArrayList<WaveFleck>()
    val fleckCount get() = flecks.size
    private var extent = 0f

    init {
        if (edges==null) {
            stars=null
        } else {
            val canvas = Canvas(surface)
            val paint = Paint(Paint.FILTER_BITMAP_FLAG)
            canvas.drawBitmap(frozen,null,RectF(0f,0f,w.toFloat(),h.toFloat()),paint)
            surface.getPixels(old, 0, w, 0, 0, w, h)
            if (master != null) {
                val p = master.world(w.toFloat())
                master.backdrop(canvas,p,w.toFloat(),h.toFloat())
                if (!modern) master.shadow(canvas,p)
            } else canvas.drawBitmap(realm, android.graphics.Rect(crop.left.roundToInt(), crop.top.roundToInt(),
                (crop.left + crop.width).roundToInt(), (crop.top + crop.height).roundToInt()), RectF(0f,0f,w.toFloat(),h.toFloat()), paint)
            surface.getPixels(next, 0, w, 0, 0, w, h)
            if (modern) {
                // EDT stores distance divided by grid diagonal. Restore grid distance and
                // convert its local gradient to the physical pitch on non-square samples.
                val diag=hypot(w.toFloat(),h.toFloat())
                for (i in distance.indices) {
                    if (inside[i]) continue
                    val normal=TailWater.normal(edges.distanceNorm,i,w,dx,dy)
                    nx[i]=normal.x
                    ny[i]=normal.y
                    val pitch=hypot(normal.x*dx,normal.y*dy)
                    val d=edges.distanceNorm[i]*diag*if(pitch>0f) pitch else diagonal/diag
                    distance[i]=d
                    field[i]=d
                    extent=max(extent,d)
                    val x=i%w*dx
                    val y=i/w*dy
                    val v=y*(4.25f-1.34f*(i/w)/h)
                    coverage[i]=.065f*x+.017f*v
                    light[i]=.027f*x-.053f*v
                }
                extent=min(1020f,extent)
                stars=optionalVisual(stage.owner.attempt,"starBuffer") {
                    TailStars(w,h,dx,dy,distance,nx,ny,unit).takeIf { it.hasBothSides }
                }
            } else {
                stars=null
                prepareLegacy()
            }
        }
    }

    private fun prepareLegacy() {
        val rng = Random(172923)
        val noise = FloatArray(n) { 2 * rng.nextFloat() - 1 }
        for (i in field.indices) {
            val x = (i % w) * dx
            val y = (i / w) * dy
            val u = x - ox
            val v = y - oy
            val d = hypot(u, v * 1.85f)
            val a = atan2(v * 1.85f, u)
            field[i] = d * (1f + .015f*sin(a*5+d*.018f) + .006f*sin(a*11-d*.027f) + .012f*sin(.036f*x+.024f*y))
            extent = max(extent, field[i])
            val normal = hypot(u, v * 3.42f).coerceAtLeast(.001f)
            nx[i] = u / normal
            ny[i] = v * 3.42f / normal
            light[i] = .62f + .21f*sin(9*a+x*.024f) + .15f*sin(.156f*x+.078f*y)
            val block = (i / w / 2 * 2) * w + (i % w / 2 * 2)
            coverage[i] = field[i] + (noise[i]*.45f + noise[block]*.55f)*(10+.020f*field[i])
            if (distance[i] >= 3 && rng.nextFloat() < .0058f * dx * dy) {
                val r = rng.nextFloat()
                flecks.add(WaveFleck(x,y,coverage[i],nx[i],ny[i],.7f+2*r*r,13+34*rng.nextFloat(),rng.nextFloat()-.5f,old[i]))
            }
        }
    }

    private fun channel(a: Int, b: Int, shift: Int, mix: Float, light: Float): Int {
        val x = (a ushr shift) and 255
        val y = (b ushr shift) and 255
        val v = x + (y - x) * mix
        return (v + light * if (light > 0) 255 - v else v).toInt().coerceIn(0,255) shl shift
    }
    private fun ease(a: Float,b: Float,x: Float) = FishScanHandoffTrack.ease(a,b,x)
    private fun sq(x: Float) = x*x

    fun draw(scope: DrawScope, s: Float) = with(scope) {
        if (!hasField) return@with
        val p = ((s - 2300) / 1120f).coerceIn(0f, 1f)
        val front = if (modern && onPhoto) 144f*TailWater.front(s) else if (modern) (extent+59)*TailWater.front(s) else
            (extent + 142) * FishContourDistanceField.waveCurveQ(p)
        val gain = FishScanWaveProfile.r4Gain(p)
        val width = 4 + min(9f, front * .017f)
        if (modern) contour(front,p) else for (i in out.indices) {
            val diff = front - field[i]
            if (diff < -40) { retired?.set(i,0); out[i] = old[i]; continue }
            if (diff > 150) { retired?.set(i,-1); out[i] = next[i]; continue }
            val mix = ease(10f, 53 + min(40f, front*.044f), front - coverage[i]) * ease(34f,96f,front)
            retired?.set(i,(255*mix).roundToInt().coerceIn(0,255) shl 24)
            val amp = gain * ease(0f,26f,front) * ease(0f,7f,distance[i])
            val u = diff/width
            val v = u-3.35f
            val z = u-6.7f
            val f = 1/(1+u*u)
            val b = 1/(1+v*v)
            val e = 1/(1+z*z)
            val d = amp*(9*u*f*f-5*v*b*b+2*z*e*e)
            val x = i % w + (nx[i]*d/dx).roundToInt()
            val y = i / w + (ny[i]*d/dy).roundToInt()
            val dest = if (x in 0 until w && y in 0 until h && distance[y*w+x] >= 2 && abs(d) < distance[i]) y*w+x else i
            val l = amp*((.76f*f*f+.44f*b*b+.25f*e*e)*light[i]-.23f/(1+3*sq(u-1.16f))-.10f/(1+4*sq(v-1)))
            val a = old[dest]
            val c = next[dest]
            out[i] = -0x1000000 or channel(a,c,16,mix,l) or channel(a,c,8,mix,l) or channel(a,c,0,mix,l)
        }
        if(retired!=null) alphaMap?.setPixels(retired,0,w,0,0,w,h)
        surface.setPixels(out,0,w,0,0,w,h)
        drawImage(image, dstSize = androidx.compose.ui.unit.IntSize(size.width.roundToInt(),size.height.roundToInt()))
        if (modern) return@with
        scale(unit, unit, Offset.Zero) {
            for (j in 0..2) {
                val a = ((s-2340-66*j)/(570f-2*j)).coerceIn(0f,1f)
                if (a <= 0 || a >= 1) continue
                val radius = 8 + 215*a.pow(1.58f)
                val alpha = ease(0f,.14f,a)*(1-ease(.48f,1f,a))*(1-.16f*j)
                scale(1f,.36f+.093f*a,Offset(ox,oy)) {
                    for ((off,col,stroke) in arcs) {
                        val brush = Brush.horizontalGradient(0f to Color.Transparent,.16f to col,.4f to Color.Transparent,
                            .68f to col,.88f to Color.Transparent,1f to col, startX=ox-radius,endX=ox+radius)
                        drawCircle(brush,radius+off,Offset(ox,oy),alpha*R13.auxiliary,Stroke(stroke))
                    }
                }
            }
            for (flake in flecks) {
                val u = (front-flake.arrival-15)/(100+front*.1f)
                if (u <= 0 || u >= 1) continue
                val x = flake.nx+u*(flake.dirX*flake.travelDp*.52f+flake.bias*12)
                val y = flake.ny+u*(flake.dirY*flake.travelDp*.52f-6)
                val radius = flake.radiusDp*(1-u*.74f)
                drawCircle(Color(flake.colorArgb),radius,Offset(x,y),R13.auxiliary*.95f*ease(0f,.19f,u)*(1-ease(.32f,.95f,u))*gain)
            }
        }
    }
    internal fun glints(canvas: Canvas, plan: RealmPlan, s: Float) {
        if (!modern || s !in 2300f..5110f) return
        val goal=target(plan,s)
        val available=stars
        if (available!=null) {
            available.draw(canvas,source,s,(extent+59)*TailWater.front(s),moon,viewportW,viewportH,
                goal,if (onPhoto) optics.heading else master?.visibleHeading,master?.takeUnless { onPhoto }) {
                position(plan,it,s)
            }
            return
        }
        // No sprite cache. Anchor both lights on real opposite contour samples.
        val rim=optics.outline
        if (rim.size<6) return
        val vertical=source.height>source.width
        for (side in intArrayOf(-1,1)) {
            var best=-Float.MAX_VALUE
            var selected=0
            for (i in rim.indices step 2) {
                val score=side*(if (vertical) rim[i] else rim[i+1])
                if (score>best) { best=score; selected=i }
            }
            val edge=position(plan,Offset(rim[selected],rim[selected+1]),s)
            val off=side*unit*(7f+2f*sin(s/173f))
            val start=edge+if (vertical) Offset(off,0f) else Offset(0f,off)
            val t=if (goal!=null) TailWater.gather(selected,s) else 0f
            val at=if (goal==null) start else start+(goal-start)*t
            val alpha=TailWater.ease(2300f,2600f,s)*(1-TailWater.ease(4920f,5100f,s))
            starPaint.alpha=(alpha*220).toInt()
            canvas.drawCircle(at.x,at.y,unit*3f,starPaint)
            starPaint.strokeWidth=unit
            canvas.drawLine(at.x-unit*6,at.y,at.x+unit*6,at.y,starPaint)
            canvas.drawLine(at.x,at.y-unit*6,at.x,at.y+unit*6,starPaint)
            minimal.draw(selected,s,side,at,goal,alpha,viewportW,viewportH)
        }
    }

    private fun peak(x:Float):Float = 1/sq(1+x*x)
    private fun ripple(x:Float) = sine[(x*651.8986f).toInt() and 4095]

    // CPU S variant. Keep the expensive facet calculation confined to moving water.
    private fun contour(front:Float,t:Float) {
        val local=onPhoto
        val env=ease(0f,.11f,t)*(1-ease(.81f,1f,t))
        val width=2.25f+min(6f,front*.026f)
        val flutter=ease(0f,90f,front)
        val onset=ease(0f,.16f,t)
        for (y in 0 until h) {
            val near=y.toFloat()/h
            val py=y*dy
            val v=py*(4.25f-1.34f*near)
            val laneX=322-115*near-14*ripple(py*.024f+t*1.7f)
            for (i in y*w until y*w+w) {
                var q=front-field[i]
                if (local && (inside[i] || photoOnlyCells?.get(i)==true || distance[i]>85 || q < -38 || q>210)) { out[i]=0; continue }
                if (inside[i] || q < -38) { retired?.set(i,0); out[i]=old[i]; continue }
                if (q>210) { retired?.set(i,-1); out[i]=next[i]; continue }
                val gain=env*ease(.3f,4f,distance[i])
                val x=i%w*dx
                val a=ripple(coverage[i]+3*t)
                val b=ripple(light[i]-5*t)
                val u=x+5*a+2*b
                val f=ripple(.148f*u+.23f*v+8*t)
                val g=ripple(-.227f*u+.31f*v-10*t)
                val z=ripple(.32f*u-.423f*v+12*t)
                q+=(a+1.3f*b+.6f*f)*flutter*2.3f+gain*z*.86f
                val area=ease(-12f,12f,q)*(1-ease(45f,205f,q))
                val mix=ease(-width,4.6f*width,q+area*g*1.8f)*onset
                retired?.set(i,(255*mix).roundToInt() shl 24)
                val j=q/width
                val p0=peak(j)
                val p1=peak(j-3.55f)
                val p2=peak(j-7)
                val wave=p0-.52f*peak(j-1.5f)+.56f*p1-.25f*peak(j-5)+.18f*p2
                val bend=23*(j*p0-.65f*(j-3.55f)*p1+.26f*(j-7)*p2)
                val sx=i%w+((nx[i]*bend+area*(b+f)*.77f)*gain/dx).roundToInt()
                val sy=y+((ny[i]*bend+area*(a+z)*.77f)*gain/dy).roundToInt()
                val k=if(sx in 0 until w && sy in 0 until h && distance[sy*w+sx]>=3) sy*w+sx else i
                val lane=peak((x-laneX+a*9)/(47+near*58))
                val spec=sq(.49f*a-.33f*b+.32f*f+.22f*z-(.69f-x/420)*.87f)+
                    sq(.48f*b+.45f*f+.36f*g-.23f*z+.19f-.15f*wave)
                val facets=2.55f/sq(1+26.01f*spec)+.46f/sq(1+5.29f*spec)
                val sun=facets*(.028f+lane*(.42f+1.14f*ease(-1.4f,1f,z*.79f+b*.52f+f*.24f)))
                val l=gain*(.76f*wave+1.15f*sun*area)*if(moon) .42f else 1f
                if(local) {
                    val alpha=(abs(l)*env*255*(1-ease(36f,85f,distance[i]))).roundToInt().coerceIn(0,225)
                    out[i]=(alpha shl 24) or (if(l>0) 0xE8FFF5 else 0x036377)
                    continue
                }
                // The water may refract. The retiring hand/line stays at its original
                // coordinates and must not be sampled by a neighbouring output cell.
                val photo=old[WaveIsolation.source(photoOnlyCells,i,k)]
                out[i]=-0x1000000 or channel(photo,next[k],16,mix,l) or
                    channel(photo,next[k],8,mix,l*.974f) or channel(photo,next[k],0,mix,l*.867f)
            }
        }
    }

    private companion object {
        val sine=FloatArray(4096) { sin(it*2*PI/4096).toFloat() }
    }

    private val arcs = listOf(Triple(4f,Color(0x40003D58),3.6f),Triple(1f,Color(0xB8E2FFFE),2.4f),Triple(-3f,Color(0x76D7FFFF),1.4f))
}
