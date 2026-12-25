package com.yujian.ai.ui.recognition.v3

import android.graphics.*
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.nativeCanvas
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlin.math.*

/** R20.5 water registration. Both source images share the same destination rows. */
object AquaWater {
    private val home = floatArrayOf(0f,.24f,.51f,.58f,.63f,.69f,.76f,.81f,.91f,1f)
    private val raised = floatArrayOf(0f,.24f,.28f,.33f,.37f,.40f,.42f,.46f,.565f,.655f)
    data class Plates(val base: Bitmap, val up: Bitmap, val calm: Bitmap)
    @Volatile private var plates: Plates? = null
    @Volatile private var lakePlate: Bitmap? = null
    private val _platesVersionFlow = MutableStateFlow(0)
    /** Emits monotonically whenever the atomic trio of frozen water plates is registered. */
    val platesVersionFlow: StateFlow<Int> = _platesVersionFlow.asStateFlow()

    fun isPlatesReady(): Boolean = plates != null
    fun cachedPlates(): Plates? = plates

    fun register(base: Bitmap, up: Bitmap, calm: Bitmap, source: String = "store") {
        val changed = plates?.let { it.base !== base || it.up !== up || it.calm !== calm } ?: true
        plates = Plates(base, up, calm)
        if (changed) {
            _platesVersionFlow.value = _platesVersionFlow.value + 1
            WaterDiagnostics.logPlatesReady(
                source = source,
                ok = true,
                aquaW = base.width,
                raisedW = up.width,
                calmW = calm.width,
            )
        }
    }
    fun registerLake(lake: Bitmap) {
        lakePlate = lake
    }
    fun clearForTest() {
        plates = null
        lakePlate = null
        _platesVersionFlow.value = _platesVersionFlow.value + 1
    }
    internal fun row(i: Int,p: Float) = home[i] + (raised[i]-home[i])*p
    private fun base(x: Float) = .760f + .075f*sin(PI.toFloat()*x) - .055f*x
    internal fun crest(x: Float,p: Float): Float {
        val e = R13.ease(.05f,.76f,p)
        val energy = R13.ease(0f,.23f,p)*(1-R13.ease(.26f,.76f,p))
        return base(x)*(1-e) + 720f/935f*e + .033f*energy*sin(2*PI.toFloat()*1.25f*x-8*p)
    }
    private fun paint() = Paint(Paint.FILTER_BITMAP_FLAG or Paint.ANTI_ALIAS_FLAG)
    private const val WARP_MESH_ROWS = 48
    private val warpVertsBase = FloatArray(2 * 2 * (WARP_MESH_ROWS + 1))
    private val warpVertsUp = FloatArray(2 * 2 * (WARP_MESH_ROWS + 1))

    /** Continuous vertical row registration — zero discrete slices, zero overlapping alpha seams (RC-04). */
    fun draw(scope: DrawScope, progress: Float, phase: Float = 0f): Boolean {
        val tex = plates ?: return false
        val p = progress.coerceIn(0f, 1f)
        val c = scope.drawContext.canvas.nativeCanvas
        val w = scope.size.width
        val h = scope.size.height
        if (w <= 0 || h <= 0) return false
        val brush = paint()
        when (p) {
            0f -> c.drawBitmap(tex.base, null, RectF(0f, 0f, w, h), brush)
            1f -> c.drawBitmap(tex.up, null, RectF(0f, 0f, w, h), brush)
            else -> {
                val curRows = FloatArray(home.size) { i -> row(i, p) }
                // Single continuous mesh pass for tex.base (no band overlaps / no roundToInt seam).
                val baseVerts = fillRowWarpMesh(warpVertsBase, w, h, home, curRows)
                brush.alpha = 255
                c.drawBitmapMesh(tex.base, 1, WARP_MESH_ROWS, baseVerts, 0, null, 0, brush)
                // Single continuous mesh pass for tex.up crossfaded seamlessly over tex.base.
                val upSrc = FloatArray(raised.size + 1) { i -> if (i < raised.size) raised[i] else 1f }
                val upDst = FloatArray(curRows.size + 1) { i -> if (i < curRows.size) curRows[i] else 1f }
                val upVerts = fillRowWarpMesh(warpVertsUp, w, h, upSrc, upDst)
                brush.alpha = (p * 255f).roundToInt().coerceIn(0, 255)
                c.drawBitmapMesh(tex.up, 1, WARP_MESH_ROWS, upVerts, 0, null, 0, brush)
                // Below the lifted fold row(9,p) tex.up owns full opacity seamlessly from the same mesh tail.
                val tailTop = (row(9, p) * h).coerceIn(0f, h)
                if (tailTop < h) {
                    val save = c.save()
                    try {
                        c.clipRect(0f, tailTop, w, h)
                        brush.alpha = 255
                        c.drawBitmapMesh(tex.up, 1, WARP_MESH_ROWS, upVerts, 0, null, 0, brush)
                    } finally {
                        c.restoreToCount(save)
                    }
                }
            }
        }
        if (phase > 0f && phase < 1f) wave(c, tex, w, h, phase, p)
        return true
    }

    private fun fillRowWarpMesh(
        out: FloatArray,
        w: Float,
        h: Float,
        srcKnots: FloatArray,
        dstKnots: FloatArray,
    ): FloatArray {
        for (j in 0..WARP_MESH_ROWS) {
            val s = j.toFloat() / WARP_MESH_ROWS
            val yPx = WaterTextureFlowKernel.mapRowNormalized(s, srcKnots, dstKnots) * h
            val idx = j * 4
            out[idx] = 0f
            out[idx + 1] = yPx
            out[idx + 2] = w
            out[idx + 3] = yPx
        }
        return out
    }

    /**
     * RC-05: Real UV texture displacement & slope-coupled refraction sampling the actual original
     * water plate (`tex.base` or `tex.calm`) for dynamic scenes (Home / Camera waiting).
     * Strictly NOT used on static Result, Detail, or Original Photo Viewer pages.
     */
    fun drawAmbientFlow(
        scope: DrawScope,
        timeSec: Float,
        waterTopRatio: Float = 0.72f,
        strength: Float = 1f,
        flowState: WaterFlowState = WaterFlowState.IDLE,
        useCalmPlate: Boolean = false,
    ): Boolean {
        val tex = plates ?: return false
        val w = scope.size.width
        val h = scope.size.height
        val s = strength.coerceIn(0f, 1.5f)
        if (w <= 0f || h <= 0f || s <= 0.01f) return false
        if (flowState == WaterFlowState.REDUCE_MOTION || flowState == WaterFlowState.BACKGROUND) return false
        val topNorm = waterTopRatio.coerceIn(0f, 0.94f)
        val srcBitmap = if (useCalmPlate) tex.calm else tex.base
        val clipTopPx = h * topNorm
        return WaterTextureFlow.drawFullViewport(
            scope = scope,
            bitmap = srcBitmap,
            timeSec = timeSec,
            waterTopNorm = topNorm,
            state = flowState,
            strength = s,
            alpha = 1f,
            clipTopPx = clipTopPx,
        )
    }

    /**
     * Draws the single seam-anchored water backdrop for Detail / Result / Scrollable views (F03).
     * Samples `r205_raised` anchored strictly at [frame.seamYPx] so backdrop and foreground share
     * identical texture coordinates. Extends the lower calm body to cover the entire bottom edge
     * when the Hero scrolls upward — never repeats a second crest.
     */
    fun drawAnchored(scope: DrawScope, frame: WaterFrame): Boolean {
        val tex = plates ?: return false
        if (!frame.isValid) return false
        val w = scope.size.width
        val h = scope.size.height
        if (w <= 0f || h <= 0f) return false
        val c = scope.drawContext.canvas.nativeCanvas
        val brush = paint()
        // R25.3: once the real photo seam has scrolled above the viewport, show calm water only.
        // Never anchor a raised crest/wave at y<=0, which would paint a second membrane on screen.
        if (frame.seamYPx <= 0.65f) {
            c.drawBitmap(tex.calm, null, RectF(0f, 0f, w, h), brush)
            return true
        }
        val span = WaterTextureAnchor.raisedSpanForSeam(w, h, frame.seamYPx)
        // If span starts below top (e.g. tall portrait hero), fill behind hero with upper raised tone.
        if (span.topPx > 0f) {
            val srcTopEnd = (WaterTextureAnchor.RAISED_FEATHER_START * tex.up.height).roundToInt()
                .coerceIn(1, tex.up.height)
            c.drawBitmap(
                tex.up,
                Rect(0, 0, tex.up.width, srcTopEnd),
                RectF(0f, 0f, w, span.topPx + 1f),
                brush,
            )
        }
        // Draw the single registered `r205_raised` plate clipped to the viewport.
        if (span.bottomPx > 0f && span.topPx < h) {
            c.drawBitmap(tex.up, null, RectF(0f, span.topPx, w, span.bottomPx), brush)
        }
        // Always guarantee full bottom coverage with calm lower water when Hero scrolls offscreen:
        // mirror-flip the bottom calm band about `span.bottomPx` so row 1.0 meets row 1.0 seamlessly.
        if (span.bottomPx < h) {
            val coverTop = span.bottomPx.coerceAtLeast(0f)
            val mirrorSrcTop = (0.86f * tex.up.height).roundToInt()
                .coerceIn(0, (tex.up.height - 1).coerceAtLeast(0))
            val flipSave = c.save()
            try {
                c.clipRect(0f, coverTop, w, h + 0.5f)
                if (span.bottomPx > 0f) {
                    c.translate(0f, coverTop + (h + 0.5f))
                    c.scale(1f, -1f)
                }
                c.drawBitmap(
                    tex.up,
                    Rect(0, mirrorSrcTop, tex.up.width, tex.up.height),
                    RectF(0f, coverTop - 1f, w, h + 0.5f),
                    brush,
                )
            } finally {
                c.restoreToCount(flipSave)
            }
        }
        if (frame.wavePhase > 0f && frame.wavePhase < 1f && frame.isSeamInViewport()) {
            wave(c, tex, w, h, frame.wavePhase, frame.liftProgress.coerceIn(0f, 1f))
        }
        return true
    }

    /** Apply the foreground to its own layer only. Never erase the underlying water. */
    fun foreground(scope: DrawScope, p:Float, master:RealmMaster, plan:RealmPlan,
                   windowBottom:Float, opacity:Float,phase:Float=0f) {
        if (plates==null || opacity<=0 || p<=0) return
        val c=scope.drawContext.canvas.nativeCanvas
        val w=scope.size.width
        val h=scope.size.height
        val top=row(2,p)*h
        if (windowBottom<=top) return
        val save=c.saveLayerAlpha(0f,top,w,windowBottom,(255*opacity).roundToInt().coerceIn(0,255))
        try {
            c.clipRect(0f,top,w,windowBottom)
            draw(scope,p,phase)
            val pen=paint()
            pen.shader=LinearGradient(0f,top,0f,row(6,p)*h,
                intArrayOf(0,0x57000000,Color.BLACK),floatArrayOf(0f,.5f,1f),Shader.TileMode.CLAMP)
            pen.xfermode=PorterDuffXfermode(PorterDuff.Mode.DST_IN)
            c.drawRect(0f,top,w,windowBottom,pen)
            pen.shader=null
            pen.xfermode=PorterDuffXfermode(PorterDuff.Mode.DST_OUT)
            val b=plan.map(master.spec.fish)
            val u=w/420f
            fun protect(x:Float,y:Float) {
                c.drawBitmap(master.raw,null,RectF(b.left+x,b.top+y,b.right+x,b.bottom+y),pen)
            }
            protect(0f,0f)
            protect(-u,0f)
            protect(u,0f)
            protect(0f,-u)
            protect(0f,u)
        } finally { c.restoreToCount(save) }
    }

    /**
     * Unified seam-anchored foreground water membrane used by Result A/B/turn (F02/F04),
     * Detail A/B/turn/scroll (F03/F04), and Home <-> Detail / Save photo flights (F06).
     *
     * Draws strictly inside its own isolated saveLayer so the underlying backdrop is never cleared
     * by DST_OUT. When [protectSubject] is null (master/Mask unavailable), uses a compact safe-edge
     * feather band so real subject pixels near the bottom edge stay protected without fake masks.
     */
    fun foregroundAnchored(
        scope: DrawScope,
        frame: WaterFrame,
        localMinTopPx: Float = 0f,
        localClipRightPx: Float = scope.size.width,
        localClipLeftPx: Float = 0f,
        protectSubject: ((Canvas) -> Unit)? = null,
    ): Boolean {
        val tex = plates ?: return false
        val effOpacity = frame.effectiveOpacity()
        if (effOpacity <= 0.004f) return false
        val w = scope.size.width
        val h = scope.size.height
        if (w <= 0f || h <= 0f) return false
        val band = WaterTextureAnchor.foregroundFeatherBand(
            viewportWidthPx = frame.viewportWidthPx,
            viewportHeightPx = frame.viewportHeightPx,
            seamYPx = frame.seamYPx,
            masterReady = frame.masterReady && protectSubject != null,
            minTopBoundPx = localMinTopPx,
        )
        if (band.isEmpty) return false
        val clipL = localClipLeftPx.coerceIn(0f, w)
        val clipR = localClipRightPx.coerceIn(clipL, w)
        if (clipR <= clipL + 0.5f) return false
        val c = scope.drawContext.canvas.nativeCanvas
        val span = WaterTextureAnchor.raisedSpanForSeam(
            viewportWidthPx = frame.viewportWidthPx,
            viewportHeightPx = frame.viewportHeightPx,
            seamYPx = frame.seamYPx,
        )
        val alphaByte = (255f * effOpacity).roundToInt().coerceIn(0, 255)
        val save = c.saveLayerAlpha(clipL, band.topPx, clipR, band.bottomPx, alphaByte)
        try {
            c.clipRect(clipL, band.topPx, clipR, band.bottomPx)
            val brush = paint()
            c.drawBitmap(tex.up, null, RectF(0f, span.topPx, frame.viewportWidthPx, span.bottomPx), brush)
            val pen = paint()
            pen.shader = LinearGradient(
                0f, band.topPx, 0f, band.bottomPx,
                intArrayOf(0, 0x57000000, Color.BLACK),
                floatArrayOf(0f, 0.5f, 1f),
                Shader.TileMode.CLAMP,
            )
            pen.xfermode = PorterDuffXfermode(PorterDuff.Mode.DST_IN)
            c.drawRect(clipL, band.topPx, clipR, band.bottomPx, pen)
            if (protectSubject != null) {
                protectSubject(c)
            }
        } finally {
            c.restoreToCount(save)
        }
        WaterDiagnostics.logWaterFrame(frame)
        return true
    }

    /**
     * Convenience DST_OUT fish protection helper matching the active face/turn [RealmPlan].
     * Always operates strictly inside the caller's isolated foreground saveLayer.
     */
    fun protectMasterSubject(c: Canvas, master: RealmMaster, plan: RealmPlan, viewportWidthPx: Float) {
        val pen = paint().apply { xfermode = PorterDuffXfermode(PorterDuff.Mode.DST_OUT) }
        val b = plan.map(master.spec.fish)
        val u = (viewportWidthPx / 420f).coerceAtLeast(0.5f)
        fun stamp(dx: Float, dy: Float) {
            c.drawBitmap(master.raw, null, RectF(b.left + dx, b.top + dy, b.right + dx, b.bottom + dy), pen)
        }
        stamp(0f, 0f)
        stamp(-u, 0f)
        stamp(u, 0f)
        stamp(0f, -u)
        stamp(0f, u)
    }

    /**
     * F01: Feathered R20.5 `r205_calm` (841×430) edge drawn ABOVE the live CameraX PreviewView /
     * FrozenPreview and BELOW all interactive capture controls, strictly anchored to [seamYPx].
     * Matches frozen R20.5 HTML `v24DrawCameraBottom`: vertically flipped top 116px strip masked by
     * `DST_IN` vertical gradient (0.0 -> transparent, 0.64 -> 0xAE, 1.0 -> opaque at seamYPx).
     */
    fun cameraSeamForeground(
        scope: DrawScope,
        seamYPx: Float,
        opacity: Float = 1f,
    ): Boolean {
        val tex = plates ?: return false
        val w = scope.size.width
        val h = scope.size.height
        if (w <= 0f || h <= 0f || opacity <= 0.004f) return false
        val clampedSeam = seamYPx.coerceIn(0f, h)
        val band = WaterTextureAnchor.cameraSeamFeatherBand(w, clampedSeam)
        if (band.isEmpty) return false
        val c = scope.drawContext.canvas.nativeCanvas
        val alphaByte = (255f * opacity.coerceIn(0f, 1f)).roundToInt().coerceIn(0, 255)
        val srcH = WaterTextureAnchor.CALM_EDGE_SRC_PX.coerceAtMost(tex.calm.height)
        val save = c.saveLayerAlpha(0f, band.topPx, w, band.bottomPx, alphaByte)
        try {
            c.clipRect(0f, band.topPx, w, band.bottomPx)
            val flipSave = c.save()
            c.translate(0f, band.bottomPx + band.topPx)
            c.scale(1f, -1f)
            c.drawBitmap(
                tex.calm,
                Rect(0, 0, tex.calm.width, srcH),
                RectF(0f, band.topPx, w, band.bottomPx),
                paint(),
            )
            c.restoreToCount(flipSave)
            val mask = paint().apply {
                shader = LinearGradient(
                    0f, band.topPx, 0f, band.bottomPx,
                    intArrayOf(0x00000000, 0xAE000000.toInt(), Color.BLACK),
                    floatArrayOf(0f, 0.64f, 1f),
                    Shader.TileMode.CLAMP,
                )
                xfermode = PorterDuffXfermode(PorterDuff.Mode.DST_IN)
            }
            c.drawRect(0f, band.topPx, w, band.bottomPx, mask)
        } finally {
            c.restoreToCount(save)
        }
        return true
    }

    fun camera(
        scope: DrawScope,
        phase: Float,
        seamYPx: Float? = null,
        ambientTimeSec: Float? = null,
        flowState: WaterFlowState = WaterFlowState.IDLE,
    ): Boolean {
        val tex = plates ?: return false
        val w = scope.size.width
        val h = scope.size.height
        if (w <= 0 || h <= 0) return false
        val c = scope.drawContext.canvas.nativeCanvas
        val y = (seamYPx?.takeIf { it.isFinite() && it > 0f } ?: (720f * h / 935f)).coerceIn(0f, h)
        val pen = paint()
        c.drawBitmap(tex.base, null, RectF(0f, 0f, w, h), pen)
        val band = WaterTextureAnchor.cameraSeamFeatherBand(w, y)
        if (!band.isEmpty) {
            val save = c.saveLayer(0f, band.topPx, w, band.bottomPx, null)
            try {
                val flip = c.save()
                c.translate(0f, band.bottomPx + band.topPx)
                c.scale(1f, -1f)
                c.drawBitmap(
                    tex.calm,
                    Rect(0, 0, tex.calm.width, WaterTextureAnchor.CALM_EDGE_SRC_PX.coerceAtMost(tex.calm.height)),
                    RectF(0f, band.topPx, w, band.bottomPx),
                    pen,
                )
                c.restoreToCount(flip)
                val mask = paint().apply {
                    shader = LinearGradient(
                        0f, band.topPx, 0f, band.bottomPx,
                        intArrayOf(0x00000000, 0xAE000000.toInt(), Color.BLACK),
                        floatArrayOf(0f, 0.64f, 1f),
                        Shader.TileMode.CLAMP,
                    )
                    xfermode = PorterDuffXfermode(PorterDuff.Mode.DST_IN)
                }
                c.drawRect(0f, band.topPx, w, band.bottomPx, mask)
            } finally {
                c.restoreToCount(save)
            }
        }
        val calmDst = RectF(0f, y, w, h)
        if (ambientTimeSec != null &&
            flowState != WaterFlowState.REDUCE_MOTION &&
            flowState != WaterFlowState.BACKGROUND &&
            calmDst.height() > 2f
        ) {
            WaterTextureFlow.draw(
                canvas = c,
                bitmap = tex.calm,
                dstRect = calmDst,
                viewportW = w,
                viewportH = h,
                timeSec = ambientTimeSec,
                waterTopNorm = 0f,
                state = flowState,
                strength = 0.85f,
                alpha = 1f,
                clipTopPx = y,
            )
        } else {
            c.drawBitmap(tex.calm, null, calmDst, pen)
        }
        if (phase > 0f && phase < 1f) wave(c, tex, w, h, phase, 0f)
        return true
    }

    /**
     * V8 / R255-02: Empty-home <-> camera 540ms transition.
     * The full dawn lake photo ONLY fades out cleanly via [lakeAlpha] (matching R24 `--rLake`).
     * The bottom wave samples strictly from real water plates (`tex.aqua`/`tex.calm`), NEVER
     * squeezing the full sky/mountain/tree lake photograph into the bottom wave strip.
     */
    fun cameraLake(scope: DrawScope, phase: Float, lakeAlpha: Float, seamYPx: Float? = null): Boolean {
        val tex = plates
        val lake = lakePlate ?: return if (tex != null) camera(scope, phase, seamYPx) else false
        val w = scope.size.width
        val h = scope.size.height
        if (w <= 0 || h <= 0) return false
        val c = scope.drawContext.canvas.nativeCanvas
        val pen = paint()
        if (tex != null) {
            camera(scope, 0f, seamYPx)
        }
        val clampedLakeAlpha = lakeAlpha.coerceIn(0f, 1f)
        if (clampedLakeAlpha > 0.004f) {
            val scale = max(w / lake.width, h / lake.height)
            val ox = (w - lake.width * scale) / 2f
            val oy = (h - lake.height * scale) / 2f
            pen.alpha = (255 * clampedLakeAlpha).roundToInt().coerceIn(0, 255)
            c.drawBitmap(lake, null, RectF(ox, oy, ox + lake.width * scale, oy + lake.height * scale), pen)
            pen.alpha = 255
        }
        if (phase > 0f && phase < 1f) {
            if (tex != null) {
                wave(c, tex, w, h, phase, 0f)
            } else {
                // Cold-boot fallback before water plates register: crop ONLY the lower calm water
                // region of the lake photo (preserving aspect ratio, zero sky/mountains/trees).
                val srcTop = (lake.height * 0.77f).roundToInt().coerceIn(0, (lake.height - 1).coerceAtLeast(0))
                val srcRect = Rect(0, srcTop, lake.width, lake.height)
                val waterDstTop = h * 0.77f
                val alpha = ((0.79f - phase) / 0.22f).coerceIn(0f, 1f)
                if (alpha > 0.004f) {
                    pen.alpha = (255 * alpha).roundToInt().coerceIn(0, 255)
                    c.drawBitmap(lake, srcRect, RectF(0f, waterDstTop, w, h), pen)
                    pen.alpha = 255
                }
            }
        }
        return true
    }

    /** Each destination owns one clock. Recomposition cannot start another one. */
    @androidx.compose.runtime.Composable
    fun arrival(token:String?): androidx.compose.runtime.State<Float> =
        androidx.compose.runtime.produceState(0f,token) {
            if (token == null) return@produceState
            val start=androidx.compose.runtime.withFrameMillis { it }
            do {
                val elapsed=androidx.compose.runtime.withFrameMillis { it-start }
                value=(1f-elapsed/540f).coerceIn(0f,1f)
            } while (value>0f)
        }

    /** Piecewise linear vertical transport about the original camera crest.
     * Translate the raised pass without compressing the amplitude or period. */
    private fun wave(c:Canvas,tex:Plates,w:Float,h:Float,p:Float,lift:Float) {
        val shift=.345f*lift
        val opacity=((.79f-p)/.22f).coerceIn(0f,1f)
        val pen=paint()
        val saved=c.save()
        try {
            c.translate(0f,-shift*h)
            c.clipRect(0f,h*.755f,w,h)
            c.saveLayer(0f,h*.755f,w,h,null)
            c.drawBitmap(tex.calm,null,RectF(0f,h*(1-430f/1870),w,h),pen)
            val b=if(lift>.5f) tex.up else tex.base
            val columns=48
            val rows=64
            val points=FloatArray(2*(columns+1)*(rows+1))
            val top=.64f+.065f*R13.ease(.05f,.76f,p)
            for(i in 0..columns) {
                val x=i.toFloat()/columns
                val origin=base(x)
                val peak=crest(x,p)
                for(j in 0..rows) {
                    val y=j.toFloat()/rows+shift
                    val at=if(y<=origin) top+(peak-top)*(y-.64f)/(origin-.64f)
                        else peak+(1-peak)*(y-origin)/(1-origin)
                    val k=2*(j*(columns+1)+i)
                    points[k]=w*x
                    points[k+1]=h*at
                }
            }
            pen.alpha=(255*opacity).roundToInt()
            c.drawBitmapMesh(b,columns,rows,points,0,null,0,pen)
            pen.alpha=255
            pen.xfermode=PorterDuffXfermode(PorterDuff.Mode.DST_IN)
            pen.shader=LinearGradient(0f,.755f*h,0f,h,
                intArrayOf(0,Color.BLACK,Color.BLACK,if(lift>0) 0 else Color.BLACK),
                floatArrayOf(0f,.11f,.755f,1f),Shader.TileMode.CLAMP)
            c.drawRect(0f,.755f*h,w,h,pen)
        } finally { c.restoreToCount(saved) }
    }
}
