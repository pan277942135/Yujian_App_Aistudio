package com.yujian.ai.ui.recognition.v3

import android.content.res.AssetManager
import android.graphics.*
import android.util.Log
import androidx.compose.runtime.*
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.platform.LocalContext
import com.yujian.ai.recognition.ui.BuildConfig
import java.lang.ref.WeakReference
import kotlin.math.*
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/** The cut is already upright. No mesh, tail lighting, decoration or second EXIF transform. */
internal fun resultMaskRect(plan: PhotoDisplayPlan, owner: ScanOwner?, spec: RealmSpec?): Rect? {
    if (spec == null || spec.owner != owner || plan.photoIdentity != spec.owner.image ||
        plan.photoVersion != spec.owner.version || spec.uprightWidth != plan.uprightWidthPx ||
        spec.uprightHeight != plan.uprightHeightPx) return null
    val image = plan.imageDrawRect
    val sx = image.width / spec.uprightWidth
    val sy = image.height / spec.uprightHeight
    val b = spec.cut
    return Rect(image.left + b.left*sx, image.top + b.top*sy,
        image.left + b.right*sx, image.top + b.bottom*sy)
}

internal fun smooth04(v: Double): Double {
    val t = v.coerceIn(0.0, 1.0)
    return t*t*(3-2*t)
}

internal fun softGuard04(x: Double, y: Double, box: FishBox): Double {
    // Smooth elliptical distance, including corners. Never cut a rectangular hole.
    val dx = (2*x-box.left-box.right)/(box.width+16)
    val dy = (2*y-box.top-box.bottom)/(box.height+16)
    return .87*(1-smooth04((sqrt(dx*dx+dy*dy)-.63)/.75))
}

internal fun surface04(window: ImmersiveWindow, x: Double): Double {
    val a = window.anchors
    val u = x/393
    var guard = 0.0
    for (box in window.protection) {
        val t = max(box.left-x,x-box.right)/66
        guard = max(guard,min(window.p,box.bottom)+2-130*smooth04(t))
    }
    val wave = a.line-a.rise*(.29*u+.71*u*u)-4.8*sin(7.1*u)-2.7*sin(14*u+.2)+1.2*sin(19*u+1)
    return wave+ln1p(exp((guard+11-wave)/7))*7
}

/** Same surface and protected top as the full plate, sampled without decoding textures. */
internal fun previewDepth04(top: Double, y: Double): Double =
    smooth04((y - top + 50) / 68)

private data class SheetKey(val owner: ScanOwner?, val plan: String, val width: Int,
    val height: Int, val source: Int, val mask: String?, val generation: Int, val realm: Boolean)

/** Only share a completed sheet across the final draw and the incoming composition.
 * Never keep an Activity, original photo or mask alive through the transfer slot. */
private object LastSheet {
    @Volatile var value: Pair<SheetKey, WeakReference<WaterSheet04>>? = null
    fun find(key: SheetKey) = value?.takeIf { it.first == key }?.second?.get()
}

@Composable
internal fun rememberWater04(plan: PhotoDisplayPlan?, owner: ScanOwner?, photo: Bitmap?,
                             master: RealmMaster?, height: Int, realm: Boolean = false, warmRealm: Boolean = false): WaterSheet04? {
    val window = plan?.immersive ?: return null
    if (height <= 0 || photo == null || photo.isRecycled) return null
    val assets = LocalContext.current.assets
    val bounds = resultMaskRect(plan,owner,master?.spec)
    val mask = master?.raw?.takeIf { bounds != null && !it.isRecycled && it.hasAlpha() &&
        it.width > 1 && it.height > 1 && abs(it.width.toFloat()/it.height*bounds.height/bounds.width-1)<.025f }
    val id = SheetKey(owner,plan.planId,plan.viewportWidthPx.roundToInt(),height,photo.generationId,
        master?.spec?.maskSha,mask?.generationId ?: 0,realm)
    // Two faces, scoped to this photo generation only. Never reuse a plate
    // after the mask, layout, viewport or owner has changed.
    val faces = remember(owner,id.plan,id.width,id.height,id.source) {
        arrayOfNulls<Pair<SheetKey,WaterSheet04>>(2)
    }
    val slot = if (realm) 1 else 0
    val pending = remember(id) {
        mutableStateOf(faces[slot]?.takeIf { it.first == id }?.second ?: LastSheet.find(id))
    }
    LaunchedEffect(id) {
        if (pending.value == null) {
            val sheet = withContext(Dispatchers.Default) {
                try {
                    WaterSheet04.create(assets,plan,photo,mask,bounds,height,realm)
                } catch (e: RuntimeException) {
                    Log.w("Result04","unavailable=${e.javaClass.simpleName}")
                    null
                } catch (_: OutOfMemoryError) { null }
            }
            if (sheet != null) {
                faces[slot] = id to sheet
                LastSheet.value = id to WeakReference(sheet)
                pending.value = sheet
            }
        }
    }
    val complete = pending.value
    if (complete != null) {
        SideEffect { if (faces[slot]?.second !== complete) faces[slot] = id to complete }
        // Result A owns the protected photo and knows the exact opposite key.
        // Do not prewarm from reveal overlays or a record with no usable B face.
        if (!realm && warmRealm && bounds != null) {
            val opposite = id.copy(mask = null, generation = 0, realm = true)
            LaunchedEffect(opposite) {
                if (faces[1]?.first != opposite) {
                    val ready = withContext(Dispatchers.Default) {
                        if (photo.isRecycled || photo.generationId != id.source) null
                        else try {
                            WaterSheet04.create(assets,plan,photo,null,null,height,true)
                        } catch (_: RuntimeException) { null }
                          catch (_: OutOfMemoryError) { null }
                    }
                    if (ready != null && !photo.isRecycled && photo.generationId == id.source)
                        faces[1] = opposite to ready
                }
            }
        }
        return complete
    }
    return remember(id) { WaterSheet04.fallback(window,plan.viewportWidthPx,height) }
}

internal class WaterSheet04 private constructor(
    private val plate: Bitmap?, val area: RectF, private val ink: Paint, val precise: Boolean
) {
    fun draw(canvas: Canvas, opacity: Float = 1f) {
        ink.alpha = (opacity.coerceIn(0f,1f)*255).roundToInt()
        if (plate != null) canvas.drawBitmap(plate,null,area,ink) else canvas.drawRect(area,ink)
    }

    companion object {
        private fun paint() = Paint(Paint.ANTI_ALIAS_FLAG or Paint.FILTER_BITMAP_FLAG or Paint.DITHER_FLAG)
        fun fallback(w: ImmersiveWindow, width: Float, height: Int): WaterSheet04 {
            val k = width / 393f
            val bottom = height / k
            val first = min(w.p-85,w.anchors.line-w.anchors.rise-100).toFloat()
            if (bottom <= first || k<=0f) return WaterSheet04(null,RectF(),paint(),false)
            // The old placeholder filled a horizontal rectangle even where the
            // subject crossed the waterline. Follow the locked contour from frame one.
            val cols=99
            val rows=160
            val pixels=IntArray(cols*rows)
            for(i in 0 until cols) {
                val x=(i+.5)*393/cols
                val top=surface04(w,x)
                for(j in 0 until rows) {
                    val y=first+(j+.5)*(bottom-first)/rows
                    val cover=previewDepth04(top,y)
                    if (cover==0.0) continue
                    val deep=smooth04((y-top)/max(1.0,bottom-top))
                    val glow=4*deep*(1-deep)
                    pixels[j*cols+i]=Color.argb((cover*255).roundToInt(),
                        (104+34*deep+82*glow).roundToInt(),
                        (215+12*deep+29*glow).roundToInt(),
                        (216+7*deep+26*glow).roundToInt())
                }
            }
            val preview=Bitmap.createBitmap(pixels,cols,rows,Bitmap.Config.ARGB_8888)
            return WaterSheet04(preview,RectF(0f,first*k,width,height.toFloat()),paint(),false)
        }

        fun create(assets: AssetManager, plan: PhotoDisplayPlan, photo: Bitmap, mask: Bitmap?,
                   bounds: Rect?, height: Int, realm: Boolean = false): WaterSheet04 {
            val w = requireNotNull(plan.immersive)
            val k = plan.viewportWidthPx/393f
            val h = height/k
            val line = w.anchors.line.toFloat()
            val first = min(w.p-85,w.anchors.line-w.anchors.rise-100).toInt()
            if (h <= first+1) return fallback(w,plan.viewportWidthPx,height)
            val cols = min(786,plan.viewportWidthPx.roundToInt()).coerceAtLeast(1)
            val density = cols/393f
            val rows = ceil((h-first)*density).toInt().coerceIn(1,2400)
            val image = Bitmap.createBitmap(cols,rows,Bitmap.Config.ARGB_8888)
            val c = Canvas(image)
            c.scale(density,density)
            c.translate(0f,-first.toFloat())
            val ink = paint()
            val last = max(h,line+1)
            val reach = min(75f,(last-line)*.48f)
            val deep = (.799f*last).coerceIn(line+reach,(line+last)*.5f+reach*.5f)
            ink.shader = LinearGradient(0f,0f,0f,last,
                intArrayOf(0xff007984.toInt(),0xff27acb0.toInt(),0xff8be5e4.toInt(),
                    0xffb1f2ef.toInt(),0xffcbfaf6.toInt(),0xff8ae3df.toInt()),
                floatArrayOf(0f,(line-105)/last,line/last,(line+reach)/last,deep/last,1f),Shader.TileMode.CLAMP)
            c.drawPaint(ink)
            ink.shader = null
            val texture = try {
                assets.open("result_immersive_04/water_submerged.png").use { BitmapFactory.decodeStream(it) }
            } catch (_: java.io.IOException) { null }
            if (texture != null) {
                ink.xfermode = PorterDuffXfermode(PorterDuff.Mode.SCREEN)
                // Retain the source's caustic peaks without whitening every midtone.
                ink.colorFilter = ColorMatrixColorFilter(floatArrayOf(
                    1.65f,0f,0f,0f,-136f, 0f,1.65f,0f,0f,-136f,
                    0f,0f,1.65f,0f,-136f, 0f,0f,0f,1f,0f))
                ink.alpha = 117
                c.drawBitmap(texture,null,RectF(0f,line-124,393f,h),ink)
                ink.colorFilter = null
                ink.alpha = 255
                ink.xfermode = null
                texture.recycle()
            }
            ink.shader = RadialGradient(197f,h*.796f,295f,0x4aeafffa,0x008cdedc,Shader.TileMode.CLAMP)
            c.drawPaint(ink)
            ink.shader = null
            val extras = plan.protectedSubjectGeometry
            val guards = extras.memberBoundsNorm.mapNotNull { box ->
                PhotoDisplayPlanner.orientNormBox(box,PhotoDisplayPlanner.exifToPlannerEnum(plan.exifOrientation),
                    extras.boundsInRawExifSpace).fishBox()?.transform(w.width*w.s,w.height*w.s,w.x,w.y)
            }.ifEmpty { w.protection }
            val exact = mask != null && bounds != null && !mask.isRecycled
            band(image,first,density,w,photo,if (exact || realm) emptyList() else guards)
            accents(c,w,h,ink)
            if (exact) {
                val b = requireNotNull(bounds)
                val dst = RectF(b.left/k,b.top/k,b.right/k,b.bottom/k)
                // Only punch the private optical plate. Dilate by 1.5 design units and feather outwards.
                ink.xfermode = PorterDuffXfermode(PorterDuff.Mode.DST_OUT)
                ink.maskFilter = BlurMaskFilter(4.5f,BlurMaskFilter.Blur.NORMAL)
                c.drawBitmap(requireNotNull(mask),null,dst,ink)
                ink.maskFilter = null
                repeat(8) {
                    val a = PI*it/4
                    val r = RectF(dst).apply { offset(1.5f*cos(a).toFloat(),1.5f*sin(a).toFloat()) }
                    c.drawBitmap(mask,null,r,ink)
                }
                c.drawBitmap(mask,null,dst,ink)
            }
            image.prepareToDraw()
            if (BuildConfig.DEBUG) Log.d("Result04","ready=${plan.planId} mask=$exact roi=$bounds line=$line rise=${w.anchors.rise} texture=${texture!=null} size=${plan.viewportWidthPx}x$height")
            return WaterSheet04(image,RectF(0f,first*k,plan.viewportWidthPx,height.toFloat()),paint(),exact)
        }

        /** Build once, only in the strip crossed by the crest. Encode the original
         * photo's coefficient as transparency instead of baking it into the plate. */
        private fun band(sheet: Bitmap, first: Int, d: Float, w: ImmersiveWindow,
                         photo: Bitmap, guards: List<FishBox>) {
            val width = sheet.width
            val height = min(sheet.height,ceil((w.anchors.line+60-first)*d).toInt())
            val view = Bitmap.createBitmap(width,height,Bitmap.Config.ARGB_8888)
            val dst = RectF((w.x*d).toFloat(),((w.y-first)*d).toFloat(),
                ((w.x+w.width*w.s)*d).toFloat(),((w.y+w.height*w.s-first)*d).toFloat())
            Canvas(view).drawBitmap(photo,null,dst,paint())
            val src = IntArray(width*height)
            view.getPixels(src,0,width,0,0,width,height)
            view.recycle()
            val target = IntArray(src.size)
            sheet.getPixels(target,0,width,0,0,width,height)
            fun sample(x: Double,y: Double) = src[((y-first)*d).toInt().coerceIn(0,height-1)*width+
                (x*d).toInt().coerceIn(0,width-1)]
            val samples = IntArray(40) { i ->
                val x = (i+.5)*393/40
                var r=0; var g=0; var b=0; var n=0
                repeat(6) { j ->
                    val y = w.p-7-j*6.5
                    val pixel = sample(x,y)
                    if (Color.alpha(pixel)>240 && w.protection.none { x in it.left..it.right && y in it.top..it.bottom }) {
                        r+=Color.red(pixel); g+=Color.green(pixel); b+=Color.blue(pixel); n++
                    }
                }
                if (n==0) Color.rgb(55,119,130) else Color.rgb(r/n,g/n,b/n)
            }
            val field = IntArray(samples.size) { x ->
                fun mean(shift: Int): Int {
                    var sum = 0
                    for (i in -3..3) {
                        val pixel = samples[(x+i).coerceIn(samples.indices)]
                        sum += ((pixel ushr shift) and 255)*(4-abs(i))
                    }
                    return sum/16
                }
                Color.rgb(mean(16),mean(8),mean(0))
            }
            for (i in 0 until width) {
                val x = (i+.5)/d
                val u = x/393
                val top = surface04(w,x)
                val rail = 7.7+5.6*sin(10*u-.2)+1.6*cos(17*u)
                val shine = .26+.55*bell((u-.825)/.112)+.34*bell((u-.19)/.085)
                val prism = 5.3*sin(12*u+1)+2.2*sin(25*u)
                val start = min(top-84,w.p-77)
                val col = (u+.014*sin(u*13)).coerceIn(0.0,1.0)*38.99
                val left = field[col.toInt()]
                val right = field[col.toInt()+1]
                val fx = col-col.toInt()
                val dark = (.61+.16*sin(3*u))*bell((x-88)/137)
                for (j in 0 until height) {
                    val id = j*width+i
                    val y = first+(j+.5)/d
                    if (y<start) { target[id]=0; continue }
                    val depth = y-top
                    if (depth>56) continue
                    val z = depth-rail
                    val edge = smooth04((depth+1.3)/2.3)*smooth04((1-z)/2.8)
                    val ray = bell((depth-prism-2)/.94)*.89*shine+.51*bell((z+8*sin(10*u))/2)*(.46+.42*sin(19*u))
                    val light = (shine*(.91*bell(depth/.85)+.43*bell(depth/3.3)+.45*bell(depth/8))+
                        .40*bell(z/.99)+ray+.13*bell((z-3)/4.5)).coerceIn(0.0,1.0)
                    val shade = 1-.065*bell((depth-4)/2.5)-.025*bell((z-4)/6)
                    val extend = smooth04((y-w.p+59)/58)
                    val a = min(top-64,w.p-24)
                    val teal = smooth04((y-a)/(top-a+18))*.83
                    val deep = smooth04((depth+14)/65)
                    val shadow = dark*bell((y-w.anchors.title)/78)
                    val reflection = .11*edge+.05*bell((depth-7)/12)
                    val refracted = sample(x+edge*prism,min(w.p-1,y-edge*(6+2*sin(u*14))))
                    val bend = if (Color.alpha(refracted)>240) edge else 0.0
                    val keep = (1-extend)*(1-shadow)*(1-bend)*((1-teal)*(1-deep)*(1-reflection)+reflection)*shade*(1-light)
                    val opacity = 1-keep
                    if (opacity<.002) { target[id]=0; continue }
                    var protect=0.0
                    for (box in guards) protect=max(protect,softGuard04(x,y,box))
                    val alpha = (opacity*smooth04((y-start)/34)*(1-protect*(1-extend))*255).roundToInt()
                    fun channel(shift: Int,tint: Double,dim: Double): Int {
                        fun rgb(color: Int) = (color ushr shift) and 255
                        val env = ((1-fx)*rgb(left)+fx*rgb(right))*(if (shift==16) .78 else .86)
                        val base = rgb(refracted)*bend*(1-extend)+env*extend
                        val clear = base*(1-shadow)+dim*shadow
                        val below = (clear*(1-teal)+teal*tint)*(1-deep)+deep*rgb(target[id])
                        val value = (below*(1-reflection)+reflection*clear)*shade
                        return ((value*(1-light)+255*light)/opacity).roundToInt().coerceIn(0,255)
                    }
                    target[id]=Color.argb(alpha,channel(16,62.0,0.0),channel(8,204.0,56.0),channel(0,207.0,64.0))
                }
            }
            sheet.setPixels(target,0,width,0,0,width,height)
        }

        private fun bell(t: Double) = exp(-t*t)

        private fun accents(c: Canvas, w: ImmersiveWindow, h: Float, ink: Paint) {
            fun flare(x: Float,y: Float,rx: Float,ry: Float,angle: Float,color: Int) {
                val save = c.save()
                c.translate(x,y)
                c.rotate(angle)
                c.scale(rx,ry)
                ink.shader=RadialGradient(0f,0f,1f,color,0x00ffe9b0,Shader.TileMode.CLAMP)
                c.drawCircle(0f,0f,1f,ink)
                ink.shader=null
                c.restoreToCount(save)
            }
            val cy=surface04(w,322.0).toFloat()+2
            flare(322f,cy,43f,17f,-24.64f,0xeefef2bc.toInt())
            flare(322f,cy,29f,1.05f,-24.64f,Color.WHITE)
            flare(322f,cy,.98f,12f,-24.64f,Color.WHITE)
            for ((x,dy,r) in listOf(Triple(358f,49f,8.4f),Triple(377f,76f,3f),Triple(346f,-17f,5.1f))) {
                val y=surface04(w,x.toDouble()).toFloat()+dy
                if (w.protection.any { x+r>it.left && x-r<it.right && y-r<it.bottom && y+r>it.top }) continue
                ink.shader=RadialGradient(x,y,r,intArrayOf(0x06defcff,0x24008790,0xafffffff.toInt()),
                    floatArrayOf(0f,.69f,1f),Shader.TileMode.CLAMP)
                c.drawCircle(x,y,r,ink)
                ink.shader=null
                ink.style=Paint.Style.STROKE
                ink.color=0xdeffffff.toInt()
                ink.strokeWidth=r*.17f
                c.drawArc(x-r*.78f,y-r*.78f,x+r*.78f,y+r*.78f,214f,42f,false,ink)
                ink.style=Paint.Style.FILL
            }
            val caustic=Path().apply {
                moveTo(-80f,18f);quadTo(-40f,25f,0f,0f);quadTo(21f,-12f,66f,-14f)
                moveTo(0f,0f);quadTo(-4f,-24f,-39f,-44f)
                moveTo(0f,0f);quadTo(16f,13f,22f,38f)
            }
            for ((x,y,s) in listOf(Triple(56f,795f,1.1f),Triple(344f,851f,.81f),Triple(159f,872f,.52f),
                Triple(287f,739f,.55f),Triple(40f,860f,.75f),Triple(374f,722f,.94f),Triple(225f,775f,.56f))) {
                val py=h*y/872
                if (py<w.anchors.line+75) continue
                val save=c.save()
                c.translate(x,py);c.scale(s,s)
                ink.color=0xbffafffe.toInt()
                ink.strokeWidth=1.8f
                ink.style=Paint.Style.STROKE
                c.drawPath(caustic,ink)
                ink.style=Paint.Style.FILL
                flare(0f,0f,25f,11f,-11f,0xddffffff.toInt())
                flare(0f,0f,4.1f,4.1f,0f,Color.WHITE)
                flare(0f,0f,1.1f,13f,-17f,0xeeffffff.toInt())
                c.restoreToCount(save)
            }
            ink.color=Color.WHITE
        }
    }
}
