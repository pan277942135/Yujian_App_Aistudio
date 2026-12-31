package com.yujian.ai.ui.recognition.v3

import com.yujian.ai.ui.screens.drawFlowR2Backdrop
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.drawscope.scale
import android.graphics.Typeface
import com.yujian.ai.ui.designsystem.components.drawR212CrystalHighlights
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.RoundRect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.BlendMode
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.PathMeasure
import androidx.compose.ui.graphics.PathOperation
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.asAndroidBitmap
import androidx.compose.ui.graphics.drawscope.CanvasDrawScope
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.clipPath
import androidx.compose.ui.graphics.drawscope.drawIntoCanvas
import androidx.compose.ui.graphics.drawscope.rotate
import androidx.compose.ui.graphics.drawscope.withTransform
import androidx.compose.ui.graphics.nativeCanvas
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.IntSize
import com.yujian.ai.ui.recognition.realm.FishRealmCropRect
import kotlin.math.cos
import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToInt
import kotlin.math.sin
import kotlin.math.sqrt

/**
 * V3.2 R4 reveal compositor (frozen R3.3 visual rhythm: S → O = 6200ms).
 *
 * Key invariants enforced:
 *  - P0-01: Photo stays EXIF-upright Fit (`min(Vw/Iw, Vh/Ih)`) with soft Aqua Glass edge fade.
 *  - P0-02: Single shared optical center `C` for shutter, shatter, ink tight-bounds, and burst.
 *  - P0-03: STRICT ZERO visibility of the new fish realm before S+2300ms. From 2300..3420ms,
 *           a belly-pivot elliptical wave + baked granular old-scene flecks peel back the old
 *           scene outside the fish mask and clear to zero by 3420ms.
 *  - P0-04: K07/K08 bounce scales strictly by `frame.fishScale` (1.0 -> safePeak(<=1.06) -> 1.0)
 *           around centroid; NO `heroGrow` multiplied in.
 *  - P0-05: K09 parallel real-shutter disassembly (264 samples, short arcs <= 0.18D) and
 *           rank-driven wet ink (`InkRevealR32.agsl` + fallback) locked to `C`.
 *  - B08: One tiered celebration (36 / 52 / 64 blooms, 950ms) + 10ms quiet.
 *  - P0-08/09: Single-pass `PhotoReturn` (`alpha = M + (1-M)*E`), NO `drawFormSkeleton`.
 *  - P0-10: `LongScanR33` directional scan (0..720ms) + strict 2-loop arc-length perimeter
 *           (720..1720ms slow + 1720..2220ms fast @ 2x) + scale glint (2220..2420ms).
 */
@Composable
internal fun FishScanRevealOverlay(
    photo: ImageBitmap,
    environment: ImageBitmap?,
    assets: FishScanRenderAssets?,
    frame: FishScanFrame,
    speciesName: String?,
    typeface: Typeface,
    modifier: Modifier = Modifier,
    sceneCrop: FishRealmCropRect? = null,
    shutterImage: ImageBitmap? = null,
    shardSamples: List<ShutterParticleSample> = emptyList(),
    inkAsset: InkRankAsset? = null,
    wave: ScanWave? = null,
    noContour:Boolean=false,
    water:com.yujian.ai.ui.screens.FlowR2VisualWater?=null,
    celebrationTier: FishScanCelebrationTier = FishScanCelebrationTier.NORMAL,
    /** Measured Result hero card rectangle in root canvas coordinates (optional). */
    resultHeroRect: Rect? = null,
    /** Measured Result title center in root canvas coordinates (optional). */
    resultTitleCenter: Offset? = null,
    /** Measured Result title width in px (optional). */
    resultTitleWidthPx: Float? = null,
    /** Subject-safe crop in photo pixels for K11 -> Result Face A (null keeps whole-frame FIT). */
    targetCropRect: Rect? = null,
    /** Unified display plan for K11 -> Result Face A target placement & crop (eliminates blur sidebars). */
    targetPhotoPlan: PhotoDisplayPlan? = null,
    /** V2.2 side-channel draw receipt collector (never alters visuals or timing). */
    drawReceiptCollector: FishDrawReceiptCollector? = null,
    drawReceiptKey: String? = null,
    drawFrameSeq: Long = -1L,
    drawEpoch: Any? = null,
    draws: FlowDraws? = null,
    preludeMs: androidx.compose.runtime.LongState? = null,
    edgeMs: androidx.compose.runtime.LongState? = null,
    onPhotoDrawn: () -> Unit = {},
    onInkDrawn: (Offset) -> Unit = {},
    timeline: CrystalTimeline? = null,
    original: ScanPlate,
    beamHeading:Offset=Offset.Unspecified,
    onFinalDrawn: () -> Unit = {},
    waitElapsedMs: androidx.compose.runtime.LongState? = null,
    waitActive: Boolean = false,
    reduceMotion: Boolean = false,
    liveFrame: (() -> FishScanFrame)? = null,
    liveSequence: (() -> Long)? = null,
) {
    val density = LocalDensity.current
    val dp = density.density
    val appContext = LocalContext.current.applicationContext
    remember { V32WaterReceipt.reset() }
    val light = timeline ?: remember(original.stage.owner) { CrystalTimeline(android.os.SystemClock.uptimeMillis()) }
    val tick = crystalTime(light)
    val batch = light.bloom
    val waitRenderer=if(waitElapsedMs!=null) rememberWaitGlow(original) else null
    val transfer=remember(resultHeroRect,original) {
        val view=original.stage.viewport
        resultHeroRect?.let { PageTransfer(it.width,it.height,view.width,view.height) }
    }
    // Keep the outgoing card's matte unchanged. On return the immersed page extends to
    // the bottom of the viewport. Its photo already has a separate curved optical edge.
    val incomingPage = remember(original, targetPhotoPlan?.immersive != null, transfer) {
        if (targetPhotoPlan?.immersive == null) transfer else {
            val view = original.stage.viewport
            PageTransfer(view.width, view.height, view.width, view.height)
        }
    }
    val returnPaint=remember { android.graphics.Paint(android.graphics.Paint.FILTER_BITMAP_FLAG) }
    val edge = rememberEdge(photo.asAndroidBitmap(),targetPhotoPlan)
    val waterGeometry = rememberWater04(targetPhotoPlan,original.stage.owner,photo.asAndroidBitmap(),
        wave?.master,original.stage.viewport.height.roundToInt())
    val inkCoat=remember(wave?.master,environment) {
        FlowInk.from(wave?.master?.background ?: environment?.asAndroidBitmap())
    }
    val painter = remember { CatchSpray.Renderer() }
    val optics = remember(original.stage.owner) { TailLight() }
    val shutter = remember(original.stage.owner) { Shutter06Draw() }
    val lite = remember(appContext) {
        appContext.getSystemService(android.app.ActivityManager::class.java)?.isLowRamDevice == true
    }
    val inkSent = remember(drawReceiptKey, original) { java.util.concurrent.atomic.AtomicBoolean() }
    val finalSent = remember(drawReceiptKey, original, water, drawEpoch) { java.util.concurrent.atomic.AtomicBoolean() }
    val perimeter = light.perimeter
    // The upright photo and its edge gradients are stationary between wait
    // restoration and the wave. Cache at exact viewport resolution for this
    // owner only. A late build, hardware photo or large viewport draws directly.
    val stationary = remember(original, photo) { androidx.compose.runtime.mutableStateOf<android.graphics.Bitmap?>(null) }
    androidx.compose.runtime.LaunchedEffect(original, photo) {
        val view=original.stage.viewport
        val w=view.width.toInt()
        val h=view.height.toInt()
        if (!RealmMaster.enhancementEnabled || w<=0 || h<=0 || w.toLong()*h>1_200_000L ||
            view.width!=w.toFloat() || view.height!=h.toFloat()) return@LaunchedEffect
        val source=photo.asAndroidBitmap()
        if (android.os.Build.VERSION.SDK_INT>=26 && source.config==android.graphics.Bitmap.Config.HARDWARE)
            return@LaunchedEffect
        stationary.value=kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.Default) {
            try {
                android.graphics.Bitmap.createBitmap(w,h,android.graphics.Bitmap.Config.ARGB_8888).also {
                    original.draw(android.graphics.Canvas(it),source)
                    it.prepareToDraw()
                }
            } catch (_: OutOfMemoryError) { null }
              catch (_: IllegalArgumentException) { null }
        }
    }
    // The projection is stationary through the last glint. A resize or different
    // attempt rebuilds it. Later stages draw their own moving cutout.
    val arc = remember(drawReceiptKey, assets, original) {
        assets?.contour?.takeIf { it.segments.isNotEmpty() }?.let { contour ->
            val stage = original.stage
            val box = stage.photo
            ProjectedArc(
                FishScanGeometryPaths.contourPathMapped(contour, box.width, box.height, box.left, box.top),
                stage.viewport.window, stage.unit,
            )
        }
    }
    val beams=remember(arc,original,waitRenderer,beamHeading,reduceMotion,noContour) {
        if(arc!=null && arc.length>0 && waitRenderer!=null && !reduceMotion && !noContour)
            FlowBeams(original.stage,arc.measure,original.lightField,beamHeading.takeUnless { it==Offset.Unspecified })
        else null
    }
    val hidden = androidx.compose.runtime.produceState(false,appContext) {
        value = kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.IO) { FishScanDebugClock.waterIconHidden(appContext) }
    }
    val resolvedShutter = shutterImage ?: SharedShutterAsset.current()
    val resolvedShards = shardSamples
    val fallbackWater=remember(original.stage.owner) { com.yujian.ai.ui.screens.FlowR2VisualWater(null) }
    val platesVersion by AquaWater.platesVersionFlow.collectAsState()

    Canvas(modifier = modifier.fillMaxSize()) {
        // Take both observations from this draw snapshot, including skipped ticks.
        val frame = liveFrame?.invoke() ?: frame
        val drawFrameSeq = liveSequence?.invoke() ?: drawFrameSeq
        val local = frame.revealMs
        val animated = Shutter06Motion.active(local, frame.sElapsedMs==null && waitElapsedMs!=null,
            reduceMotion || celebrationTier==FishScanCelebrationTier.OFF, hidden.value)
        val restore = if ((frame.sElapsedMs ?: 0L)<=2300L) 0f else 1f
        val glow = waitRenderer.takeIf { restore < 1f }
        val _waterPlatesToken = platesVersion
        val w = size.width
        val h = size.height
        val aspect = assets?.aspect ?: (photo.width.toFloat() / photo.height.coerceAtLeast(1).toFloat())
        val sEl = (frame.sElapsedMs ?: 0L).toFloat()

        // Single shared optical center C (shutter, shatter, ink tight-bounds, celebration).
        // B02: prefer the actual measured Home/Camera optical anchor and visible diameter.
        val stage = original.stage
        draws?.begin(stage.viewport,stage.viewport.window)
        val waitBox = stage.photo
        val opticalCenter = stage.viewport.shutter
        val measuredDiam = stage.viewport.diameter
        val shutterRadius = measuredDiam * .5f
        val shutterTopY = opticalCenter.y - shutterRadius
        val unit = stage.unit
        val stageCard = targetPhotoPlan?.heroRect ?: resultHeroRect ?: Rect(w * .064f, h * .1f, w * .936f, h * .395f)

        val cardW: Float
        val cardH: Float
        val cardLeft: Float
        val cardTop: Float
        val endPlan = wave?.master?.spec?.let { spec ->
            targetPhotoPlan?.toRealmPlan(spec)?.map(spec.photo)
                ?: spec.immersed(stageCard.width, stageCard.height).map(spec.photo)
        }
        if (targetPhotoPlan != null) {
            cardW = targetPhotoPlan.imageDrawRect.width
            cardH = targetPhotoPlan.imageDrawRect.height
            cardLeft = stageCard.left + targetPhotoPlan.imageDrawRect.left
            cardTop = stageCard.top + targetPhotoPlan.imageDrawRect.top
        } else if (endPlan != null) {
            cardW=endPlan.width
            cardH=endPlan.height
            cardLeft=stageCard.left+endPlan.left
            cardTop=stageCard.top+endPlan.top
        } else if (targetCropRect != null && targetCropRect.width > 1f && targetCropRect.height > 1f) {
            val sx = stageCard.width / targetCropRect.width
            val sy = stageCard.height / targetCropRect.height
            cardW = photo.width * sx
            cardH = photo.height * sy
            cardLeft = stageCard.left - targetCropRect.left * sx
            cardTop = stageCard.top - targetCropRect.top * sy
        } else {
            val cardFitScale = min(stageCard.width / aspect, stageCard.height)
            cardW = aspect * cardFitScale
            cardH = cardFitScale
            cardLeft = stageCard.left + (stageCard.width - cardW) * 0.5f
            cardTop = stageCard.top + (stageCard.height - cardH) * 0.5f
        }

        val hMs = frame.h440Ms
        val realH = frame.transition*520
        val cardEase = R13.ease(0f,248f,realH)
        val waterEase = FishScanHandoffTrack.ease(FishScanHandoffTrack.waterOut, hMs)
        val waterExit = FishScanHandoffTrack.ease(0f to 36f, hMs)
        val realmOut = R13.ease(148f,419f,realH)

        val clipLeft = lerp(0f, stageCard.left, cardEase)
        val clipTop = lerp(0f, stageCard.top, cardEase)
        val clipRight = lerp(w, stageCard.right, cardEase)
        val clipBottom = lerp(h, stageCard.bottom, cardEase)
        val clipH = (clipBottom - clipTop).coerceAtLeast(1f)

        // Both plates must use the same transform through the 248..365ms overlap.
        // A stationary outgoing photograph produces a second fish at the old scale.
        val destination = NaturalFraming.returnBox(stage.photo,Rect(cardLeft,cardTop,
            cardLeft+cardW,cardTop+cardH),realH)
        val dstW = destination.width
        val dstH = destination.height
        val dstLeft = destination.left
        val dstTop = destination.top

        fun mapX(nx: Float) = dstLeft + nx * dstW
        fun mapY(ny: Float) = dstTop + ny * dstH

        drawFlowR2Backdrop(water?.seamYPx,water ?: fallbackWater)
        if (realH<419f && _waterPlatesToken>=0) {
            val native=drawContext.canvas.nativeCanvas
            val layer=if(realH>148f) native.saveLayerAlpha(0f,0f,w,h,(255*(1-realmOut)).roundToInt()) else -1
            try { AquaWater.draw(this,cardEase) } finally { if(layer>=0) native.restoreToCount(layer) }
        }
        val stageRadius = CornerRadius(0f)
        val stagePath = Path().apply {
            addRoundRect(RoundRect(clipLeft, clipTop, clipRight, clipBottom, stageRadius))
        }

        val canvasContour = arc?.path
        val canvasLength = arc?.length ?: 0f

        val fishBounds = assets?.fishBounds ?: Rect(0.2f, 0.25f, 0.8f, 0.72f)
        val fishCanvasBounds = Rect(
            mapX(fishBounds.left),
            mapY(fishBounds.top),
            mapX(fishBounds.right),
            mapY(fishBounds.bottom),
        )
        val centroid = assets?.centroid ?: fishBounds.center
        val fishPivot = Offset(mapX(centroid.x), mapY(centroid.y))

        val master = wave?.master?.takeUnless { wave.onPhoto }
        val photoOnly=wave?.onPhoto!=false && frame.sceneVisible
        val plan = master?.let {
            val k = dstW / stage.photo.width
            RealmPlan(k,Offset(dstLeft,dstTop)-stage.photo.topLeft*k).bounce(it.spec.centroid,frame.fishScale)
        }
        val lightPlan=plan ?: RealmPlan(1f,Offset.Zero)
        val plate = master?.background?.asImageBitmap() ?: environment
        val activeCrop = sceneCrop.takeIf { master == null }
        val plateBitmap = if (frame.sceneVisible) plate?.asAndroidBitmap() else null
        val cropW = activeCrop?.width?.takeIf { it > 0f } ?: (plate?.width?.toFloat() ?: w)
        val cropH = activeCrop?.height?.takeIf { it > 0f } ?: (plate?.height?.toFloat() ?: h)
        val plateScaleX = w / cropW
        val plateScaleY = h / cropH
        val plateOffsetX = -(activeCrop?.left ?: 0f) * plateScaleX
        val plateOffsetY = -(activeCrop?.top ?: 0f) * plateScaleY

        var photoReturnShaderDrawn = false
        // 2. P0-03 STRICT GATE: Zero pixels of the new fish realm may draw before S+2300ms!
        if (!frame.sceneVisible || sEl <= 2300f || (photoOnly && returnAlphaForPhoto(realH)<1f)) {
            drawIntoCanvas { canvas ->
                val bitmap = photo.asAndroidBitmap()
                val fadeLayer=if(photoOnly && realH>0f) canvas.nativeCanvas.saveLayerAlpha(
                    0f,0f,w,h,(255*(1-returnAlphaForPhoto(realH))).roundToInt()) else -1
                val ready=stationary.value
                when {
                    photoOnly && realH>0f -> original.draw(canvas.nativeCanvas,bitmap,destination)
                    glow!=null -> glow.drawPhoto(canvas.nativeCanvas, original, bitmap, waitBox, restore)
                    ready!=null && ready.width.toFloat()==w && ready.height.toFloat()==h ->
                        canvas.nativeCanvas.drawBitmap(ready,null,android.graphics.RectF(0f,0f,w,h),null)
                    else -> original.draw(canvas.nativeCanvas, bitmap)
                }
                if(fadeLayer>=0) {
                    transfer?.softenExit(canvas.nativeCanvas,w,h,min(destination.bottom,clipBottom),cardEase)
                    canvas.nativeCanvas.restoreToCount(fadeLayer)
                }
            }
            onPhotoDrawn()
            draws?.record(0,sEl.toLong(),destination,if (photoOnly) 1f-returnAlphaForPhoto(realH) else 1f)
            val lead=preludeMs?.longValue ?: -1L
            val opticalMs=if(frame.sElapsedMs!=null) 1880L+sEl.toLong() else lead
            if(noContour && frame.sElapsedMs!=null && waitRenderer!=null && !reduceMotion) {
                val alpha=FlowR2MainLight.edgeAlpha(sEl)
                if(alpha>0f) {
                    waitRenderer.drawOutside(drawContext.canvas.nativeCanvas,
                        FlowR2MainLight.edgeClock(sEl,edgeMs?.longValue ?: 0),alpha)
                    draws?.record(1,sEl.toLong())
                }
            } else if (glow!=null && !reduceMotion && opticalMs<1940L && (waitActive || lead>=0)) {
                val canvas=drawContext.canvas.nativeCanvas
                val alpha=1f-R13.ease(1410f,1940f,opticalMs.toFloat())
                if (alpha > .005f) {
                    glow.drawOutside(canvas,if(lead<0) waitElapsedMs?.longValue ?: 0 else edgeMs?.longValue ?: 1470,alpha)
                    draws?.record(1,if(lead<0) -(waitElapsedMs?.longValue ?: 0) else opticalMs)
                }
            }
            if (!noContour && !reduceMotion && beams!=null && opticalMs in 1350L..2250L) {
                val count=beams.draw(drawContext.canvas.nativeCanvas,opticalMs)
                if (count>0) draws?.record(2,opticalMs)
                if (com.yujian.ai.recognition.ui.BuildConfig.DEBUG)
                    android.util.Log.d("Capture03","token=${original.display.token} key=${original.display.effective} optical=$opticalMs active=$count")
            }
            if(lead>=0) draws?.prelude=lead
            if(photoOnly && wave!=null && sEl>2300 && !reduceMotion) {
                if(sEl<3420f && wave.hasField) {
                    wave.draw(this,sEl)
                    draws?.record(7,sEl.toLong())
                }
                if (sEl>3860f && sEl<7280f) {
                    val radius=stage.plane.clipRadius
                    clipPath(Path().apply { addRoundRect(RoundRect(waitBox.left,waitBox.top,
                        waitBox.right,waitBox.bottom,CornerRadius(radius))) }) {
                        wave.drawLocal(drawContext.canvas.nativeCanvas,sEl)
                    }
                }
                wave.glints(drawContext.canvas.nativeCanvas,lightPlan,sEl)
            }
        } else if (frame.wave < 1f && wave != null) {
            if (wave.hasField) {
                wave.draw(this, sEl)
                draws?.record(7,sEl.toLong())
            } else {
                val canvas=drawContext.canvas.nativeCanvas
                original.draw(canvas,photo.asAndroidBitmap())
                master?.let {
                    it.backdrop(canvas,it.world(w),w,h,TailWater.ease(2300f,3420f,sEl))
                }
            }
            if (master?.water!=null && plan!=null) {
                master.shadow(drawContext.canvas.nativeCanvas,plan,TailWater.ease(3080f,3420f,sEl))
            }
        } else if(!photoOnly) {
            // Post-K06 (>=3420ms): old scene dissolved to zero; fish realm fills background until K11 glass out.
            val realmAlpha = (1f - realmOut).coerceIn(0f, 1f)
            if (master != null && plan != null) {
                val alpha = realmAlpha
                val canvas = drawContext.canvas.nativeCanvas
                master.backdrop(canvas,master.world(w),w,h,alpha)
                if (!reduceMotion && master.water?.scene?.id=="r262_lotus" && sEl<master.handoffMs) {
                    val u=w/420f
                    for (j in 0 until 12) {
                        val p=((sEl-3420)*.001f*(.7f+.09f*(j%5))+.713f*j)%1f
                        val x=(30+360*((.37f+j*.618f)%1f))*u
                        val y=(190+580*((j*.437f)%1f))*h/935f
                        for (i in 0..1) {
                            val r=(2+29*p+3*i)*u
                            val opacity=.32f*kotlin.math.sin(p*Math.PI.toFloat())*(1-p)*(1f-.52f*i)
                            drawOval(Color(0xffd4fffe),Offset(x-r,y-r*.41f),
                                androidx.compose.ui.geometry.Size(2*r,.82f*r),opacity,
                                androidx.compose.ui.graphics.drawscope.Stroke(.55f*u))
                        }
                    }
                }
                if(realH<370f) master.revealShadow(canvas,plan,sEl,hMs)
            } else if (realmAlpha > 0.005f) {
                if (plate != null) {
                    val srcOff = sceneCrop?.let { IntOffset(it.left.roundToInt(), it.top.roundToInt()) } ?: IntOffset.Zero
                    val srcSz = sceneCrop?.let { IntSize(it.width.roundToInt(), it.height.roundToInt()) }
                        ?: IntSize(plate.width, plate.height)
                    drawImage(
                        image = plate,
                        srcOffset = srcOff,
                        srcSize = srcSz,
                        dstOffset = IntOffset.Zero,
                        dstSize = IntSize(w.roundToInt().coerceAtLeast(1), h.roundToInt().coerceAtLeast(1)),
                        alpha = realmAlpha,
                    )
                } else {
                    drawFlowR2Backdrop(water?.seamYPx,water ?: fallbackWater)
                }
            }
        }
        // Return through the very same page-space mask used by Result face A.
        val returnAlpha = returnAlphaForPhoto(realH)
        if(returnAlpha>0f && incomingPage!=null) {
            val native=drawContext.canvas.nativeCanvas
            val saved=native.saveLayerAlpha(stageCard.left,stageCard.top,stageCard.right,stageCard.bottom,
                (255*returnAlpha).roundToInt())
            try {
                native.translate(stageCard.left,stageCard.top)
                incomingPage.draw(native,if (targetPhotoPlan?.immersive == null) master else null,
                    {targetPhotoPlan},{0f}) {
                    if (targetPhotoPlan?.immersive != null) {
                        drawImmersiveOriginal(native,photo.asAndroidBitmap(),targetPhotoPlan,edge)
                    } else native.drawBitmap(photo.asAndroidBitmap(),null,android.graphics.RectF(
                        dstLeft-stageCard.left,dstTop-stageCard.top,
                        dstLeft-stageCard.left+dstW,dstTop-stageCard.top+dstH),returnPaint)
                }
                photoReturnShaderDrawn=true
                draws?.record(14,sEl.toLong(),stageCard,returnAlpha)
            } finally { native.restoreToCount(saved) }
        }
        // 3. P0-04: Real fish cutout, pixel-locked to photo mapping. Bounce strictly by frame.fishScale.
        val cutout = assets?.fishCutout
        if (master != null && plan != null && frame.sceneVisible && sEl > 2300f) {
            if (realH < 370f) clipPath(stagePath) {
                val scopeCanvas=drawContext.canvas.nativeCanvas
                val entry=if (wave?.hasField==false) TailWater.ease(2300f,3420f,sEl) else 1f
                val opacity=entry*(1f-R13.ease(345f,370f,realH))
                val group=if(opacity<1f) scopeCanvas.saveLayerAlpha(0f,0f,w,h,(opacity*255).roundToInt()) else -1
                try {
                val native=drawContext.canvas.nativeCanvas
                // Once gathering begins, the target may be *inside* an opaque fish.
                // Keep that part of the light above the subject, drawing each star only once.
                val behind=wave.takeIf { !reduceMotion && sEl<4170f }
                fun subject() {
                    if(animated && local!=null && !noContour && wave!=null && sEl in 2320f..3820f)
                        shutter.festival.early(native,wave,plan,sEl,measuredDiam/160)
                    master.revealSubject(native,plan,sEl,hMs,behind)
                }
                if (frame.wave<1f && wave?.hasField==true && master.derivedOnly) {
                    wave.composite(native) { subject() }
                } else subject()
                if(!reduceMotion && sEl>=4170f) wave?.glints(native,plan,sEl)
                if (master.water==null && com.yujian.ai.recognition.ui.BuildConfig.R22_GLINT)
                    master.glint(drawContext.canvas.nativeCanvas,plan,sEl)
                draws?.record(9,sEl.toLong(),if (com.yujian.ai.recognition.ui.BuildConfig.DEBUG)
                    master.drawBounds(plan,sEl,hMs) else plan.map(master.spec.fish),opacity)
                } finally { if(group>=0) scopeCanvas.restoreToCount(group) }
            }
        } else if (!photoOnly && cutout != null && frame.sceneVisible && sEl > 2300f) {
            val cw = dstW * (assets.cutoutSrcPx.width / assets.photoWidth)
            val chh = dstH * (assets.cutoutSrcPx.height / assets.photoHeight)
            val cx = dstLeft + (assets.cutoutSrcPx.left / assets.photoWidth) * dstW
            val cy = dstTop + (assets.cutoutSrcPx.top / assets.photoHeight) * dstH
            val s = frame.fishScale
            val dl = fishPivot.x + (cx - fishPivot.x) * s
            val dt = fishPivot.y + (cy - fishPivot.y) * s
            val cutoutAlpha = if (photoReturnShaderDrawn || realH >= 370f) 0f else 1f
            if (cutoutAlpha > 0.01f) {
                clipPath(stagePath) {
                    drawImage(
                        image = cutout,
                        srcOffset = IntOffset.Zero,
                        srcSize = IntSize(cutout.width, cutout.height),
                        dstOffset = IntOffset(dl.roundToInt(), dt.roundToInt()),
                        dstSize = IntSize((cw * s).roundToInt().coerceAtLeast(1), (chh * s).roundToInt().coerceAtLeast(1)),
                        alpha = cutoutAlpha,
                    )
                    if (sEl in 3590f..3610f) android.util.Log.i("FishScan",
                        "V32_SCALE_PEAK draw=$drawFrameSeq elapsed=$sEl scale=$s pivot=$fishPivot bounds=$fishCanvasBounds size=${cw*s}x${chh*s}")
                }
            }
        }

        // 4. P0-10 K03: LongScanR33 directional soft band (0..720ms, strictly inside fish mask).
        if (canvasContour != null && frame.sElapsedMs != null && sEl >= 0f && sEl < 720f) {
            // Move the mask and its scan in exactly the same map as the upright photo.
            val k = waitBox.width / stage.photo.width
            withTransform({
                if (glow != null) {
                    val radius = stage.plane.clipRadius
                    clipPath(Path().apply { addRoundRect(RoundRect(waitBox.left, waitBox.top, waitBox.right, waitBox.bottom, CornerRadius(radius))) })
                }
                translate(waitBox.left - stage.photo.left * k, waitBox.top - stage.photo.top * k)
                scale(k, k, Offset.Zero)
            }) {
                drawR4LongScan(fishPath = canvasContour, bounds = fishCanvasBounds, sMs = sEl)
                if(FishScanWaveProfile.r4LongScanEnvelope(sEl)>.005f) draws?.record(3,sEl.toLong())
            }
        }


        // 5. P0-10 K04/K05: Strict 2-loop arc-length perimeter (720..1720 slow, 1720..2220 fast @ 2x).
        if (arc != null && canvasLength > 0f && frame.orbitPass > 0 && frame.orbitFade > 0.01f) {
            val effAlpha = frame.orbitFade * (1f - waterEase)
            val trace = R13.Trace(sEl, perimeter.sample(sEl))
            val didDraw = arc.issue(this, trace)
            if (didDraw) {
                perimeter.drawn(sEl, trace.head)
                draws?.record(3+frame.orbitPass,sEl.toLong())
            }
            if (didDraw && drawReceiptCollector != null && drawReceiptKey != null && drawFrameSeq >= 0L &&
                canvasLength.isFinite() && canvasLength > 0f
            ) {
                light.trace(frame.orbitPass,trace.coverage,trace.head)
                val loopP = trace.head
                val visible = w > 1f && h > 1f && effAlpha > FishDrawReceiptCollector.MIN_EFFECTIVE_ALPHA
                if (visible && kotlin.math.abs(loopP - (frame.orbitProgress - frame.orbitPass + 1f)) > .001f) {
                    android.util.Log.i("FishScan", "V3_ARC_DRAW seq=$drawFrameSeq ms=$sEl " +
                        "pass=${frame.orbitPass} head=$loopP fade=$effAlpha")
                }
                drawReceiptCollector.issued(
                    key = drawReceiptKey,
                    frameSeq = drawFrameSeq,
                    pass = frame.orbitPass,
                    p = loopP,
                    alpha = effAlpha.coerceIn(0f, 1f),
                    visible = visible,
                )
            }
        }

        // 6. Glint (鳞光): 2220..2420ms, peak 2290ms, strictly inside fish mask.
        if (canvasContour != null && frame.glintAlpha > 0.01f) {
            draws?.record(6,sEl.toLong())
            clipPath(canvasContour) {
                val gx = lerp(
                    fishCanvasBounds.left - fishCanvasBounds.width * 0.25f,
                    fishCanvasBounds.right + fishCanvasBounds.width * 0.25f,
                    frame.glintProgress,
                )
                val bandHalf = (fishCanvasBounds.width * 0.20f).coerceAtLeast(24f * dp)
                drawRect(
                    brush = Brush.linearGradient(
                        0.0f to Color.Transparent,
                        0.35f to Color(0xFFD3FFFF).copy(alpha = 0.22f * frame.glintAlpha),
                        0.55f to Color(0xFFFFF7D7).copy(alpha = 0.56f * frame.glintAlpha),
                        0.80f to Color(0xFFD4FFF7).copy(alpha = 0.25f * frame.glintAlpha),
                        1.0f to Color.Transparent,
                        start = Offset(gx - bandHalf, fishCanvasBounds.top),
                        end = Offset(gx + bandHalf, fishCanvasBounds.bottom),
                    ),
                    topLeft = Offset(fishCanvasBounds.left, fishCanvasBounds.top),
                    size = fishCanvasBounds.size,
                    blendMode = BlendMode.Screen,
                )
            }
        }

        // 7. Species ink sizing locked to the SAME optical center C (zero drift during K09->K10!).
        val inkAspect = inkAsset?.aspect ?: 2f
        val baseInkW = min(249f * unit, 117f * unit * inkAspect)
        val baseInkH = (baseInkW / inkAspect.coerceAtLeast(0.1f)).coerceAtLeast(1f)
        val endWidth = resultTitleWidthPx ?: min(w * .33f, w * .166f * inkAspect)
        val endCenter = resultTitleCenter ?: Offset(w * 0.072f + endWidth * 0.5f, h * 0.421f)
        val inkRect=inkDestination(unit,inkAspect,opticalCenter,endCenter,endWidth,realH)
        val inkDrawW=inkRect.width
        val inkDrawH=inkRect.height

        // Keep the pending and photographic owners on the same optical clock.
        val now = if (animated && (local==null || local<5750f)) tick.value else light.origin
        val shutterAge = light.age(now).toFloat()
        // V24-03 §5: sample ONLY the currently visible live scene behind the shutter (shared AquaGlass
        // backdrop before the K06 wave reaches the shutter, and locked fish realm once wave covers it).
        val useRealmForShutter = !photoOnly && frame.sceneVisible && frame.wave >= 1f && plateBitmap != null
        val waterPlate: android.graphics.Bitmap?
        val waterScaleX: Float
        val waterScaleY: Float
        val waterOffsetX: Float
        val waterOffsetY: Float
        if (!photoOnly && frame.sceneVisible && frame.wave < 1f && wave?.hasField==true) {
            waterPlate = wave.surface
            waterScaleX = w / wave.w
            waterScaleY = h / wave.h
            waterOffsetX = 0f
            waterOffsetY = 0f
        } else if (useRealmForShutter) {
            waterPlate = plateBitmap
            waterScaleX = plateScaleX
            waterScaleY = plateScaleY
            waterOffsetX = plateOffsetX
            waterOffsetY = plateOffsetY
        } else {
            waterPlate = original.frozen
            waterScaleX = w / original.frozen.width
            waterScaleY = h / original.frozen.height
            waterOffsetX = 0f
            waterOffsetY = 0f
        }
        if (animated) {
            val f=local ?: -1f
            val c=drawContext.canvas.nativeCanvas
            val k=measuredDiam/160
            val image=resolvedShutter?.asAndroidBitmap()?.takeUnless { it.isRecycled }
            val wet=f<5750 && shutter.water.refract(c,opticalCenter,k,shutterAge,f,waterPlate,
                waterScaleX,waterScaleY,waterOffsetX,waterOffsetY,!frame.sceneVisible)
            val visible=1f-realmOut
            // Only the water still exposed by the real page handoff may retain the afterglow.
            val save=c.save()
            if(realH>0) c.clipRect(clipLeft,clipTop,clipRight,clipBottom)
            shutter.draw(c,stage.viewport,shutterAge,f,image,inkAsset.takeIf { local!=null },
                inkRect,baseInkW,baseInkH,visible,lite)
            c.restoreToCount(save)
            if(image==null && f<4410) {
                drawCrystalShutter(center=opticalCenter,radius=shutterRadius,phase=light.phase(now),
                    rScaledMs=0f,inkCenter=opticalCenter,shutterImage=null,water=null)
            } else if(shutter.crystalDrawn) {
                light.drawn(now)
                if(f<4340) drawR212CrystalHighlights(
                    center=opticalCenter,boxDiameter=measuredDiam*Shutter06Motion.scale(shutterAge,f),
                    timeSec=shutterAge*.001f,alpha=1-R13.ease(4250f,4340f,f),shine=1f)
            }
            if(local!=null && inkAsset!=null && inkAsset.text.isNotBlank()) {
                if(!noContour && wave?.optics?.source==LightSource.TAIL) {
                    optics.draw(this,master,local,sEl,opticalCenter,shutterRadius,
                        stage.fillsWindow,wave.optics) { wave.target(lightPlan,sEl) }
                    if (com.yujian.ai.recognition.ui.BuildConfig.DEBUG &&
                        local in 3448f..4090f && optics.lastRay!=null) {
                        V131.note(stage.owner.attempt,"launches" to optics.launches,
                            "lightOriginPx" to optics.lastRay?.origin,"lightGoalPx" to optics.lastRay?.goal,
                            "lightHeadPx" to optics.lastHead,"arrivalDrawS" to optics.arrivedAt)
                    }
                }
                if (shutter.crystalDrawn && f in 4090f..<4410f && shutterRadius>1f)
                    draws?.record(17,sEl.toLong(),Rect(opticalCenter.x-shutterRadius,opticalCenter.y-shutterRadius,
                        opticalCenter.x+shutterRadius,opticalCenter.y+shutterRadius))
                if (shutter.bandDrawn && shutter.crystalDrawn && f>=4410) draws?.record(18,sEl.toLong())
                fun mark(fish: Shutter06Koi, code: Int) {
                    if(fish.visibility<=0) return
                    val at=opticalCenter+fish.head*k
                    draws?.record(code,sEl.toLong(),Rect(at.x-14*k,at.y-14*k,at.x+14*k,at.y+14*k),fish.visibility)
                }
                mark(shutter.left,10)
                mark(shutter.right,16)
            }
            if(com.yujian.ai.recognition.ui.BuildConfig.DEBUG)
                shutter.observe(stage.owner.attempt.take(8),drawFrameSeq,if(local==null) -1f else sEl,
                    f,shutterAge,stage.viewport,wet,visible)
        } else if (local!=null) {
            if(!hidden.value && local<4410) drawCrystalShutter(center=opticalCenter,radius=shutterRadius,
                phase=0f,rScaledMs=0f,inkCenter=opticalCenter,shutterImage=resolvedShutter,water=null)
        } else {
            val revealRipple=com.yujian.ai.ui.home.R24FineRipple.sample(ms=light.age(tick.value).toFloat(),
                sMs=sEl,kind="capture")
            drawCrystalShutter(
                center = opticalCenter,
                radius = shutterRadius,
                phase = light.phase(now),
                rScaledMs = frame.rScaledMs,
                inkCenter = opticalCenter,
                inkWidth = baseInkW,
                inkHeight = baseInkH,
                shutterImage = resolvedShutter,
                shardSamples = resolvedShards,
                water = null,
                scene = waterPlate,
                sceneScaleX = waterScaleX,
                sceneScaleY = waterScaleY,
                sceneOffsetX = waterOffsetX,
                sceneOffsetY = waterOffsetY,
                hideGlass = hidden.value,
                shine = R13.shine(sEl),
                fineRipple = revealRipple.takeUnless { glow != null && frame.sElapsedMs == null },
            )

            if (batch.twoBeats && !hidden.value && sEl in 3590f..3910f) {
                val strength = R13.ease(3590f,3660f,sEl) * (1-R13.ease(3820f,3910f,sEl))
                val x = opticalCenter.x + unit * (-40f + 75f*((sEl-3590f)/280f).coerceIn(0f,1f))
                val band = Brush.horizontalGradient(
                    0f to Color.Transparent, .32f to Color(0xE6FFD27B), .60f to Color.White,
                    .77f to Color(0xBBFFF3CC), 1f to Color.Transparent,
                    startX = x-20*unit, endX = x+20*unit,
                )
                rotate(-45f, opticalCenter) {
                    drawCircle(band, shutterRadius, opticalCenter, strength)
                }
            }
            if (glow == null && revealRipple.rings.isNotEmpty()) light.drawn(android.os.SystemClock.uptimeMillis())

            if (frame.rScaledMs >= 65f) {
                // The broad light fades independently of the glyph's narrow contrast rim.
                val glowAlpha = R13.glow(sEl)
                if (glowAlpha > 0.01f) {
                    val center = Offset(inkRect.center.x, inkRect.center.y)
                    scale(1.1f, .54f, center) {
                        drawCircle(Brush.radialGradient(listOf(Color(0xEEE6FFF6), Color.Transparent),
                            center, 182 * unit), 182 * unit, center, glowAlpha)
                    }
                }
            }

        }

        if (waterGeometry != null && realH > 100f) {
            val canvas = drawContext.canvas.nativeCanvas
            waterGeometry.draw(canvas,R13.ease(100f,395f,realH))
            if (com.yujian.ai.recognition.ui.BuildConfig.DEBUG)
                android.util.Log.d("Result04","transfer h=$realH plan=${targetPhotoPlan?.planId} mask=${waterGeometry.precise} t=${android.os.SystemClock.uptimeMillis()}")
        }
        // Both clocks feed one ink pass. Only a completed native draw can acknowledge the title.
        val showInk = if (local != null) local >= 4850f else frame.rScaledMs >= 100f
        val center = Offset(inkRect.center.x, inkRect.center.y)
        val completeInk = showInk && inkAsset != null && inkAsset.text.isNotBlank() &&
            inkCoat.draw(drawContext.canvas.nativeCanvas,android.graphics.RectF(
                center.x-inkDrawW/2,center.y-inkDrawH/2,center.x+inkDrawW/2,center.y+inkDrawH/2),
                local ?: 0f,photoOnly,realmOut,waterGeometry != null && realH > 185f) {
                fun deposit(ms: Float, rim: Float) = drawInkName(
                    inkAsset, center.x, center.y, inkDrawW, inkDrawH, ms, 1f, haloAlpha=rim)
                val painted=if(local!=null && animated && local<5430f) {
                    // Two disjoint rank masks. Never expose a full-name halo before the last stroke.
                    val canvas=drawContext.canvas.nativeCanvas
                    fun half(right: Boolean): Boolean {
                        val saved=canvas.save()
                        try {
                            val split=center.x.roundToInt().toFloat()
                            canvas.clipRect(if(right) split else inkRect.left, inkRect.top,
                                if(right) inkRect.right else split,inkRect.bottom)
                            val ms=shutter.inkTime(inkAsset,local,right)
                            return ms>114f && deposit(ms,0f)
                        } finally { canvas.restoreToCount(saved) }
                    }
                    val left=half(false)
                    half(true) || left
                } else deposit(frame.rScaledMs,if(local!=null) photoInkRim(inkCoat.darkInk(photoOnly,realmOut),realH)
                    else 4f * cardEase * (1f - cardEase) * R13.glow(sEl))
                if(painted) draws?.record(11,sEl.toLong(),inkRect)
                painted
            } && frame.rScaledMs >= 360f && (local == null || local >= 5430f)
        if (completeInk) {
            draws?.record(12,sEl.toLong(),inkRect,1f)
            if (inkSent.compareAndSet(false,true)) onInkDrawn(center)
            if (photoReturnShaderDrawn && frame.transition >= 1f && finalSent.compareAndSet(false,true)) onFinalDrawn()
        }

        if (local == null) {
            val burstMs = frame.gElapsedMs
            val maxPieces = celebrationTier.pieceCount
            if (frame.rScaledMs > 265f && burstMs < 800f && hMs == 0f) {
                val strength = R13.ripple(sEl)
                repeat(3) { j ->
                    val radius = (42 + 29 * j + max(0f,burstMs) * .06f) * unit
                    drawOval(Color(0xAAE7FFFF), Offset(inkRect.center.x-radius,inkRect.center.y+60*unit-radius*.096f),
                        Size(radius*2,radius*.192f),strength,Stroke(1.2f*unit))
                }
            }

            // One batch after this attempt's ink draw. A late receipt never moves G, H or O.
            if (burstMs >= 0f && !batch.complete) {
                val view = original.stage.viewport
                batch.sample(burstMs,maxPieces,completeInk,inkRect.center.x,inkRect.center.y,unit,inkDrawH,
                    view.safeLeft,w-view.safeRight,view.safeTop)
                if (batch.visible > 0) painter.draw(this,batch)
                V32WaterReceipt.confettiPieces = batch.peak
                if (burstMs >= batch.duration) {
                    batch.complete = true
                    V32WaterReceipt.confettiIssued = true
                    light.mark("bloomParents",batch.launched.toLong())
                    light.mark("bloomChildren",batch.split.toLong())
                    light.mark("bloomRepeatedLaunches",batch.duplicates.toLong())
                    light.mark("bloomLastVisibleG",batch.lastVisible.toLong())
                    light.mark("bloomPeakVisible",V32WaterReceipt.confettiPieces.toLong())
                    android.util.Log.i("YujianV3Reveal", "V32_CATCH_SPRAY tier="+celebrationTier.name+
                        " parents="+batch.launched+" children="+batch.split+" lastG="+batch.lastVisible+
                        " peakDrawn="+V32WaterReceipt.confettiPieces+" window=${batch.duration}ms twoBeats=${batch.twoBeats}")
                }
            }
        }
        if(w>1 && h>1 && frame.sElapsedMs!=null) {
            if(!photoOnly && frame.fishScale>1f && frame.sceneVisible) draws?.record(8,sEl.toLong())
            if(frame.transition>0f && completeInk) draws?.record(13,sEl.toLong())
            if(frame.transition>=1f && completeInk && photoReturnShaderDrawn) draws?.record(15,sEl.toLong())
            draws?.submit(sEl.toLong(),stage.viewport)
        }
    }
}

private fun returnAlphaForPhoto(realH:Float) = R13.ease(248f,365f,realH)

/** LongScanR33 directional soft band (horizontal L->R or vertical B->T) clipped to real fish mask. */
private fun DrawScope.drawR4LongScan(fishPath: Path, bounds: Rect, sMs: Float) {
    val env = FishScanWaveProfile.r4LongScanEnvelope(sMs)
    if (env <= 0.005f || bounds.width <= 1f || bounds.height <= 1f) return
    val horizontal = FishScanWaveProfile.r4LongScanAxis(bounds.left, bounds.top, bounds.right, bounds.bottom)
    val extent = if (horizontal) bounds.width else bounds.height
    val center = FishScanWaveProfile.r4LongScanCenter(bounds.left, bounds.top, bounds.right, bounds.bottom, sMs)
    val half = extent * 0.14f
    val brush = if (horizontal) {
        Brush.horizontalGradient(
            0.00f to Color.Transparent,
            0.22f to Color(0xFFB6FAFF).copy(alpha = 0.10f * env),
            0.39f to Color(0xFFECFFFF).copy(alpha = 0.28f * env),
            0.50f to Color(0xFFFFFCE5).copy(alpha = 0.502f * env),
            0.61f to Color(0xFFECFFFF).copy(alpha = 0.28f * env),
            0.78f to Color(0xFFB6FAFF).copy(alpha = 0.10f * env),
            1.00f to Color.Transparent,
            startX = center - half,
            endX = center + half,
        )
    } else {
        Brush.verticalGradient(
            0.00f to Color.Transparent,
            0.22f to Color(0xFFB6FAFF).copy(alpha = 0.10f * env),
            0.39f to Color(0xFFECFFFF).copy(alpha = 0.28f * env),
            0.50f to Color(0xFFFFFCE5).copy(alpha = 0.502f * env),
            0.61f to Color(0xFFECFFFF).copy(alpha = 0.28f * env),
            0.78f to Color(0xFFB6FAFF).copy(alpha = 0.10f * env),
            1.00f to Color.Transparent,
            startY = center - half,
            endY = center + half,
        )
    }
    clipPath(fishPath) {
        drawRect(
            brush = brush,
            topLeft = bounds.topLeft,
            size = bounds.size,
            blendMode = BlendMode.Screen,
        )
    }
}

/**
 * Keep Skia from tessellating a separate GPU path for every sample in the four
 * translucent bands. Paint the original strokes in a tightly bounded, device-pixel
 * buffer and issue the composite once. No resizing, replay, or guessed mask.
 */
private class ProjectedArc(val path: Path, viewport: Rect, private val unit: Float) {
    val measure = PathMeasure().apply { setPath(path, true) }
    val length = measure.length.takeIf { it.isFinite() && it > 0f } ?: 0f
    private val outside = Path().apply {
        addRect(viewport)
        if (!op(this, path, PathOperation.Difference)) reset()
    }
    private val bounds = path.getBounds().inflate(10f * unit + 2f).intersect(viewport)
    private val offset = IntOffset(kotlin.math.floor(bounds.left).toInt(), kotlin.math.floor(bounds.top).toInt())
    private val width = kotlin.math.ceil(bounds.right).toInt() - offset.x
    private val height = kotlin.math.ceil(bounds.bottom).toInt() - offset.y
    private class Plane(w: Int, h: Int) {
        val bitmap = android.graphics.Bitmap.createBitmap(w, h, android.graphics.Bitmap.Config.ARGB_8888)
        val image = bitmap.asImageBitmap()
        val canvas = androidx.compose.ui.graphics.Canvas(image)
    }
    private val planes = arrayOfNulls<Plane>(3)
    private var next = 0
    private val ink = CanvasDrawScope()

    fun issue(dst: DrawScope, trace: R13.Trace): Boolean = with(dst) {
        if (bounds.isEmpty || outside.isEmpty || width <= 0 || height <= 0) return false
        var painted = false
        // Keep total scratch storage bounded on tablets. Large projections take
        // the identical direct vector path without a second raster surface.
        if (width.toLong() * height > 1_048_576L) {
            clipPath(outside) { painted = drawR4TwoLoopPerimeter(measure, length, trace, unit) }
        } else {
            val plane = planes[next] ?: Plane(width, height).also { planes[next] = it }
            next = (next + 1) % planes.size
            plane.bitmap.eraseColor(0)
            ink.draw(dst, layoutDirection, plane.canvas, size) {
                withTransform({ translate(-offset.x.toFloat(), -offset.y.toFloat()) }) {
                    painted = drawR4TwoLoopPerimeter(measure, length, trace, unit)
                }
            }
            if (painted) clipPath(outside) { drawImage(plane.image, Offset(offset.x.toFloat(), offset.y.toFloat())) }
        }
        painted
    }
}

private val cyan = intArrayOf(0xf2ffff,0x91faff,0x52d5fd,0x4ae9d9)
private val gold = intArrayOf(0xfffeed,0xffdf97,0x89f6f4,0x72caff)

private fun DrawScope.drawR4TwoLoopPerimeter(
    measure: PathMeasure, length: Float, trace: R13.Trace, dp: Float,
): Boolean {
    if (trace.coverage <= 0f || trace.fade <= 0 || !length.isFinite() || length <= 0) return false
    fun stroke(path: Path, width: Float, color: Color, opacity: Float) {
        drawPath(path,color.copy(alpha = opacity), style = Stroke(width=width*dp,cap=StrokeCap.Round,join=StrokeJoin.Round))
    }
    val line = FishScanGeometryPaths.partialOf(measure,length,0f,trace.coverage)
    if (line.isEmpty) return false
    stroke(line,4.2f,Color(0xff07536d),trace.base)
    stroke(line,2.4f,Color(0xffeaffff),trace.core)
    var tip = false
    trace.forTail { from,to,z,band ->
        val path = FishScanGeometryPaths.partialOf(measure,length,from,to)
        val t = .3f+.7f*z
        fun channel(shift: Int) = trace.mix(((cyan[band] shr shift) and 255).toFloat(),
            ((gold[band] shr shift) and 255).toFloat()).roundToInt()
        val col = Color(channel(16),channel(8),channel(0))
        val a = z*trace.fade
        stroke(path,t*trace.mix(13f,19f),col,a*trace.mix(.12f,.16f))
        stroke(path,t*trace.mix(8f,11f),col,a*trace.mix(.24f,.34f))
        stroke(path,t*trace.mix(4f,6f),col,a*trace.mix(.62f,.86f))
        stroke(path,t*2.4f,Color.White,a)
        if (z == 1f && !path.isEmpty) tip = true
    }
    return tip
}

private fun lerp(a: Float, b: Float, t: Float): Float = a + (b - a) * t

private fun smoothRange(a: Float, b: Float, x: Float): Float {
    if (b <= a) return if (x >= b) 1f else 0f
    val t = ((x - a) / (b - a)).coerceIn(0f, 1f)
    return t * t * (3f - 2f * t)
}
