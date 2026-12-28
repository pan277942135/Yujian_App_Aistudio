package com.yujian.ai.ui.home.dawn

import android.graphics.LinearGradient
import android.graphics.Paint
import android.graphics.Rect
import android.graphics.RectF
import android.graphics.Shader
import android.os.SystemClock
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.sizeIn
import androidx.compose.foundation.layout.width
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.drawIntoCanvas
import androidx.compose.ui.graphics.drawscope.rotate
import androidx.compose.ui.graphics.drawscope.scale
import androidx.compose.ui.graphics.drawscope.withTransform
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.nativeCanvas
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import com.yujian.ai.ui.adaptive.rememberSafeDrawingInsets
import com.yujian.ai.ui.designsystem.components.R212CrystalShadowStyle
import com.yujian.ai.ui.designsystem.components.R212CrystalSpec
import com.yujian.ai.ui.home.CaptureNavigationTransition
import com.yujian.ai.ui.home.HomeCameraButton
import com.yujian.ai.ui.home.HomeMotionState
import com.yujian.ai.ui.home.captureHomeExit
import com.yujian.ai.ui.home.r3ShutterLens
import com.yujian.ai.ui.home.r3WaterOwner
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.max
import kotlin.math.pow
import kotlin.math.roundToInt
import kotlin.math.sin

/**
 * Exact R21.2 V8 dawn lakeside math & seeded constants from `reference/makeDawn.js`
 * and `vectors/{float,sun}.csv`.
 */
internal object R212DawnMath {
    const val CANVAS_W = 841f
    const val CANVAS_H = 1870f

    const val FLOAT_PIVOT_X = 629.5f
    const val FLOAT_PIVOT_Y = 1087f
    const val PATCH_ORIGIN_X = 606
    const val PATCH_ORIGIN_Y = 976
    const val PATCH_W = 47
    const val PATCH_H = 213
    const val SPLIT_Y = 1087 - 976 // 111
    const val REFLECTION_ROWS = PATCH_H - SPLIT_Y // 102

    const val TITLE_X = 127f
    const val TITLE_Y = 174f
    const val TITLE_W = 616f
    const val TITLE_H = 308f

    const val CTA_LABEL_CX = 420.5f
    const val CTA_LABEL_CY = 1441f
    const val CAUSTIC_CX = 420.5f
    const val CAUSTIC_CY = 1654f
    const val ALBUM_ICON_X = 319f
    const val ALBUM_ICON_Y = 1773f
    const val ALBUM_ICON_W = 35f
    const val ALBUM_ICON_H = 29f
    const val ALBUM_LABEL_CX = 444.5f
    const val ALBUM_LABEL_CY = 1788f

    const val RIPPLE_PERIOD_SEC = 3.62f
    const val MAX_STEP_SEC = 0.080f

    val MIST_RECTS = arrayOf(
        MistLayer(94f, 585f, 560f, 133f, 0.21f),
        MistLayer(222f, 672f, 711f, 171f, 0.23f),
        MistLayer(92f, 771f, 871f, 113f, 0.28f),
    )

    data class MistLayer(val x: Float, val y: Float, val w: Float, val h: Float, val alpha: Float)
    data class FloatPose(val dx: Float, val dy: Float, val angleRad: Float)
    data class RippleState(val cx: Float, val cy: Float, val rx: Float, val ry: Float, val alpha: Float)
    data class SunFleck(val x: Float, val y: Float, val r: Float, val phaseRad: Float)

    /** Exact float motion around waterline pivot (629.5, 1087). */
    fun floatPose(t: Float): FloatPose {
        val td = t.toDouble()
        val dx = (2.6 * sin(1.18 * td) + 0.83 * sin(2.21 * td)).toFloat()
        val dy = (4.4 * sin(1.78 * td) + 1.05 * sin(3.3 * td)).toFloat()
        val angle = (0.021 * sin(1.57 * td) + 0.012 * sin(2.7 * td)).toFloat()
        return FloatPose(dx, dy, angle)
    }

    /** Exact two-ripple bobber ring parameters (3.62s period, half-period phase offset). */
    fun ripple(t: Float, index: Int, pose: FloatPose): RippleState {
        val p = (((t / RIPPLE_PERIOD_SEC) + index * 0.5f) % 1f + 1f) % 1f
        val rx = 8f + p * 102f
        val ry = rx * 0.188f
        val alpha = sin(PI * p).toFloat().coerceAtLeast(0f).pow(1.3f)
        return RippleState(
            cx = FLOAT_PIVOT_X + pose.dx * (1f - p),
            cy = FLOAT_PIVOT_Y + pose.dy * (1f - p),
            rx = rx,
            ry = ry,
            alpha = alpha,
        )
    }

    /** Exact horizontal/vertical mist plume drift in 841x1870 lake coordinates. */
    fun mistPosition(t: Float, index: Int): Offset {
        val layer = MIST_RECTS[index]
        val mx = layer.x + 39f * sin(0.19f * t + 2f * index)
        val my = layer.y + 4f * cos(0.31f * t + index)
        return Offset(mx, my)
    }

    /** Exact 42 seeded sun flecks reproducing `makeDawn.js` (seed=2102 after 3 cloud grids). */
    val SUN_FLECKS: List<SunFleck> by lazy {
        var seed = 2102L
        fun nextRand(): Double {
            seed = (1664525L * seed + 1013904223L) and 0xFFFFFFFFL
            return seed.toDouble() / 4294967296.0
        }
        // Advance through the 3 cloud noise grids [4, 9, 21, 47] used in makeDawn.js
        repeat(3) {
            for (n in intArrayOf(4, 9, 21, 47)) {
                repeat((n + 2) * (n + 2)) { nextRand() }
            }
        }
        List(42) {
            val x = (748.0 + (nextRand() - 0.5) * 94.0).toFloat()
            val y = (878.0 + nextRand() * 275.0).toFloat()
            val r = (2.0 + nextRand() * 9.0).toFloat()
            val phase = (nextRand() * 2.0 * PI).toFloat()
            SunFleck(x, y, r, phase)
        }
    }

    /** Aspect-cover transform from 841x1870 lake coordinates to the live window. */
    data class LakeTransform(val scale: Float, val offsetX: Float, val offsetY: Float) {
        fun mapX(lx: Float): Float = offsetX + lx * scale
        fun mapY(ly: Float): Float = offsetY + ly * scale
    }

    fun coverTransform(width: Float, height: Float): LakeTransform {
        val scale = max(width / CANVAS_W, height / CANVAS_H)
        return LakeTransform(
            scale = scale,
            offsetX = (width - CANVAS_W * scale) / 2f,
            offsetY = (height - CANVAS_H * scale) / 2f,
        )
    }
}

/**
 * R21.2 V8 Dawn Lakeside Empty Home.
 *
 * Strictly zero top brand/tagline/login/avatar/stats/cards/dots. Only:
 * - Static dawn lake + mist (3 layers) + single dynamic float + non-rigid reflection
 *   + 2 ripples (3.62s) + 42 seeded sun flecks + caustic foot glints
 * - Title calligraphy `r212_title.png` ("从第一条鱼开始")
 * - "拍照识鱼" label + unified R21.2 crystal shutter (shared anchor C / box D = 86*s)
 * - Independent "从相册选择" entry (>=48dp touch target, zero camera permission)
 */
@Composable
internal fun R212DawnEmptyHome(
    onIdentify: () -> Unit,
    onAlbumClick: () -> Unit,
    motionState: HomeMotionState,
    modifier: Modifier = Modifier,
) {
    val assets = rememberR212DawnAssets(enabled = true)
    val appContext = androidx.compose.ui.platform.LocalContext.current.applicationContext
    // R24.1 F02: Prewarm the 3 frozen R20.5 water plates off the main thread so cold empty-home
    // first capture / gallery -> Reveal -> Result A never misses the shared water membrane.
    LaunchedEffect(appContext) {
        com.yujian.ai.ui.home.aquaglass.WaterPlatesPreloader.preload(appContext, source = "empty_home")
    }
    val safeInsets = rememberSafeDrawingInsets()
    val density = LocalDensity.current
    val lifecycle = LocalLifecycleOwner.current.lifecycle
    val transitionActive = CaptureNavigationTransition.active.value

    var resumed by remember { mutableStateOf(lifecycle.currentState.isAtLeast(Lifecycle.State.RESUMED)) }
    DisposableEffect(lifecycle) {
        val observer = LifecycleEventObserver { _, event ->
            when (event) {
                Lifecycle.Event.ON_RESUME -> resumed = true
                Lifecycle.Event.ON_PAUSE, Lifecycle.Event.ON_STOP -> resumed = false
                else -> Unit
            }
        }
        lifecycle.addObserver(observer)
        onDispose { lifecycle.removeObserver(observer) }
    }

    var captureTrigger by remember { mutableStateOf(0) }
    var lastAlbumClickMs by remember { mutableStateOf(0L) }
    // Independent dawn lake clock (~30Hz cadence, clamped <=80ms step, paused offscreen / during transition).
    var lakeTimeSec by remember { mutableFloatStateOf(0f) }
    val lakeAnimated = resumed && motionState.running && !motionState.reduceMotion && !transitionActive
    LaunchedEffect(lakeAnimated) {
        if (!lakeAnimated) return@LaunchedEffect
        var lastMs = SystemClock.uptimeMillis()
        while (true) {
            withFrameNanos {
                val nowMs = SystemClock.uptimeMillis()
                val dtMs = (nowMs - lastMs).coerceAtLeast(0L)
                if (dtMs >= 32L) {
                    val stepSec = (dtMs / 1000f).coerceAtMost(R212DawnMath.MAX_STEP_SEC)
                    lakeTimeSec += stepSec
                    lastMs = nowMs
                }
            }
        }
    }

    BoxWithConstraints(
        modifier = modifier
            .fillMaxSize()
            .background(Color(0xFFCDE5DF))
            .testTag("r212-dawn-empty-home"),
    ) {
        val wDp = maxWidth.value
        val hDp = maxHeight.value
        val safeTopDp = safeInsets.top.value
        val safeBottomDp = safeInsets.bottom.value
        val designScale = R212CrystalSpec.standardDesignScale(wDp, hDp)
        val crystalCenterDp = R212CrystalSpec.standardCenter(wDp, hDp)
        val crystalBoxDp = R212CrystalSpec.standardBoxDiameter(wDp, hDp)
        val lakeTransformDp = remember(wDp, hDp) { R212DawnMath.coverTransform(wDp, hDp) }

        // Keep bottom controls clear of gesture/3-button bars and prevent collisions at 320dp / 2.0x font scale.
        val fontScale = density.fontScale
        val albumHeightDp = 48f
        val baseAlbumTopDp = (lakeTransformDp.mapY(R212DawnMath.ALBUM_LABEL_CY) - albumHeightDp / 2f)
            .coerceAtMost(hDp - safeBottomDp - albumHeightDp - 4f)
        val crystalTopDp = (crystalCenterDp.y - crystalBoxDp / 2f)
            .coerceAtMost(baseAlbumTopDp - crystalBoxDp - 4f)
        val resolvedCrystalCenterY = crystalTopDp + crystalBoxDp / 2f
        val promptLineHeightDp = 24f * fontScale
        val promptCenterYDp = minOf(
            lakeTransformDp.mapY(R212DawnMath.CTA_LABEL_CY),
            crystalTopDp - promptLineHeightDp * 0.55f - 8f,
        )

        val titleLeftDp = lakeTransformDp.mapX(R212DawnMath.TITLE_X)
        val titleTopDp = max(safeTopDp + 8f, lakeTransformDp.mapY(R212DawnMath.TITLE_Y))
        val titleWidthDp = R212DawnMath.TITLE_W * lakeTransformDp.scale
        val titleHeightDp = R212DawnMath.TITLE_H * lakeTransformDp.scale

        val lakePlateAlpha = if (transitionActive && CaptureNavigationTransition.fromEmptyHome.value) {
            CaptureNavigationTransition.lakeAlpha()
        } else {
            1f
        }

        // 1. Decorative lake canvas (non-interactive, no semantics, no click/haptic)
        val drawPaint = remember { Paint(Paint.ANTI_ALIAS_FLAG or Paint.FILTER_BITMAP_FLAG) }
        val strokePaint = remember {
            Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.STROKE }
        }
        val useDynamic = assets != null && !motionState.reduceMotion
        val navOwner = r3WaterOwner()
        Canvas(
            modifier = Modifier
                .fillMaxSize()
                .graphicsLayer { alpha = lakePlateAlpha }
                .r3ShutterLens(owner = navOwner, cameraPage = false)
                .clearAndSetSemantics { },
        ) {
            val loaded = assets ?: return@Canvas
            val tx = R212DawnMath.coverTransform(size.width, size.height)
            val lakeDst = RectF(
                tx.offsetX,
                tx.offsetY,
                tx.offsetX + R212DawnMath.CANVAS_W * tx.scale,
                tx.offsetY + R212DawnMath.CANVAS_H * tx.scale,
            )

            // Draw patched lake when dynamic float is ready, or original unpatched single-float plate.
            drawIntoCanvas { canvas ->
                val nc = canvas.nativeCanvas
                drawPaint.alpha = 255
                val plate = if (useDynamic) loaded.lakePatched else loaded.lakeBase
                nc.drawBitmap(plate, null, lakeDst, drawPaint)

                // RC-05: real UV displacement over the lower dawn lake water surface only
                // (strictly below horizon/trees/mountains; paused under reduce-motion or offscreen).
                if (useDynamic && lakeAnimated) {
                    val waterHorizonY = lakeDst.top + lakeDst.height() * 0.585f
                    com.yujian.ai.ui.recognition.v3.WaterTextureFlow.draw(
                        canvas = nc,
                        bitmap = plate,
                        dstRect = lakeDst,
                        viewportW = size.width,
                        viewportH = size.height,
                        timeSec = lakeTimeSec,
                        waterTopNorm = 0.585f,
                        state = com.yujian.ai.ui.recognition.v3.WaterFlowState.IDLE,
                        strength = 0.78f,
                        alpha = 1f,
                        clipTopPx = waterHorizonY,
                    )
                }

                // Caustic foot layer stays aligned with lake coordinates.
                if (!useDynamic) {
                    nc.drawBitmap(loaded.caustic, null, lakeDst, drawPaint)
                }
            }

            if (useDynamic) {
                val t = lakeTimeSec
                withTransform({
                    translate(tx.offsetX, tx.offsetY)
                    scale(tx.scale, tx.scale, pivot = Offset.Zero)
                }) {
                    // 3 mist layers
                    drawIntoCanvas { canvas ->
                        val nc = canvas.nativeCanvas
                        for (i in 0..2) {
                            val layer = R212DawnMath.MIST_RECTS[i]
                            val pos = R212DawnMath.mistPosition(t, i)
                            drawPaint.alpha = (layer.alpha * 255f).roundToInt().coerceIn(0, 255)
                            nc.drawBitmap(
                                loaded.mist(i),
                                null,
                                RectF(pos.x, pos.y, pos.x + layer.w, pos.y + layer.h),
                                drawPaint,
                            )
                        }
                        drawPaint.alpha = 255
                    }

                    // Dynamic bobber stem rotated around waterline pivot (629.5, 1087)
                    val pose = R212DawnMath.floatPose(t)
                    val pivotX = R212DawnMath.FLOAT_PIVOT_X + pose.dx
                    val pivotY = R212DawnMath.FLOAT_PIVOT_Y + pose.dy
                    val angleDeg = (pose.angleRad * 180.0 / PI).toFloat()
                    rotate(degrees = angleDeg, pivot = Offset(pivotX, pivotY)) {
                        drawIntoCanvas { canvas ->
                            val nc = canvas.nativeCanvas
                            val sx = R212DawnMath.PATCH_ORIGIN_X + pose.dx
                            val sy = R212DawnMath.PATCH_ORIGIN_Y + pose.dy
                            nc.drawBitmap(
                                loaded.stem,
                                null,
                                RectF(sx, sy, sx + loaded.stem.width, sy + loaded.stem.height),
                                drawPaint,
                            )
                        }
                    }

                    // Non-rigid strip-by-strip bobber reflection (2px bands)
                    drawIntoCanvas { canvas ->
                        val nc = canvas.nativeCanvas
                        val src = Rect(0, 0, loaded.reflection.width, 2)
                        val dst = RectF()
                        var j = 0
                        while (j < R212DawnMath.REFLECTION_ROWS) {
                            val sway = sin(j * 0.38f + t * 3.4f) * 1.36f * j / 100f + pose.angleRad * j
                            src.top = j
                            src.bottom = (j + 2).coerceAtMost(loaded.reflection.height)
                            val dxLeft = R212DawnMath.PATCH_ORIGIN_X + pose.dx + sway
                            val dyTop = R212DawnMath.FLOAT_PIVOT_Y + pose.dy + j - 0.6f
                            dst.set(dxLeft, dyTop, dxLeft + R212DawnMath.PATCH_W, dyTop + 2.35f)
                            nc.drawBitmap(loaded.reflection, src, dst, drawPaint)
                            j += 2
                        }
                    }

                    // Two local 3.62s water ripples around the float
                    for (i in 0..1) {
                        val r = R212DawnMath.ripple(t, i, pose)
                        if (r.alpha > 0.01f) {
                            drawIntoCanvas { canvas ->
                                val nc = canvas.nativeCanvas
                                strokePaint.strokeWidth = 1.6f
                                strokePaint.shader = LinearGradient(
                                    r.cx - r.rx,
                                    r.cy,
                                    r.cx + r.rx,
                                    r.cy,
                                    intArrayOf(
                                        0x9EFFFDF0.toInt(),
                                        0x12FFFDEB,
                                        0xBEFFFDDD.toInt(),
                                        0x55FFFEF7,
                                    ),
                                    floatArrayOf(0f, 0.48f, 0.87f, 1f),
                                    Shader.TileMode.CLAMP,
                                )
                                strokePaint.alpha = (r.alpha * 255f).roundToInt().coerceIn(0, 255)
                                nc.drawOval(r.cx - r.rx, r.cy - r.ry, r.cx + r.rx, r.cy + r.ry, strokePaint)

                                strokePaint.shader = null
                                strokePaint.color = 0x39055359
                                strokePaint.strokeWidth = 1.0f
                                strokePaint.alpha = (r.alpha * 0x39).roundToInt().coerceIn(0, 255)
                                nc.drawArc(
                                    r.cx - r.rx,
                                    r.cy - r.ry + 1.8f,
                                    r.cx + r.rx,
                                    r.cy + r.ry + 1.8f,
                                    0f,
                                    180f,
                                    false,
                                    strokePaint,
                                )
                            }
                        }
                    }

                    // 42 seeded sunlight glints on the right water patch
                    for (fleck in R212DawnMath.SUN_FLECKS) {
                        val c = cos(t * (1.7f + fleck.phaseRad * 0.14f) + fleck.phaseRad * 4f)
                        val strength = if (c > 0f) 0.82f * c.pow(6) else 0f
                        if (strength > 0.01f) {
                            drawDawnGlint(
                                center = Offset(
                                    fleck.x + sin(t + fleck.phaseRad) * 3f,
                                    fleck.y + cos(t * 1.7f + fleck.phaseRad) * 1.65f,
                                ),
                                radius = fleck.r,
                                strength = strength,
                                ratioY = 0.20f,
                            )
                        }
                    }

                    // Static foot caustic plate + twin orbiting highlights around (420.5, 1654)
                    drawIntoCanvas { canvas ->
                        drawPaint.alpha = 255
                        canvas.nativeCanvas.drawBitmap(loaded.caustic, null, RectF(0f, 0f, R212DawnMath.CANVAS_W, R212DawnMath.CANVAS_H), drawPaint)
                    }
                    for (i in 0..1) {
                        val a = 0.86f * t + PI.toFloat() * i + 0.28f * sin(0.92f * t)
                        drawDawnGlint(
                            center = Offset(
                                R212DawnMath.CAUSTIC_CX + 219f * cos(a),
                                R212DawnMath.CAUSTIC_CY + 55f * sin(a) - 4f * cos(a),
                            ),
                            radius = 37f,
                            strength = 0.92f,
                            ratioY = 0.23f,
                        )
                        drawDawnGlint(
                            center = Offset(
                                R212DawnMath.CAUSTIC_CX + 165f * cos(-a),
                                R212DawnMath.CAUSTIC_CY + 40f * sin(-a),
                            ),
                            radius = 26f,
                            strength = 0.74f,
                            ratioY = 0.23f,
                        )
                    }
                }
            }
        }

        // 2. Calligraphy title ("从第一条鱼开始") — original transparent PNG, never re-typeset
        assets?.let { loaded ->
            Image(
                bitmap = remember(loaded.title) { loaded.title.asImageBitmap() },
                contentDescription = "从第一条鱼开始",
                contentScale = ContentScale.Fit,
                modifier = Modifier
                    .offset(x = titleLeftDp.dp, y = titleTopDp.dp)
                    .size(width = titleWidthDp.dp, height = titleHeightDp.dp)
                    .captureHomeExit()
                    .testTag("r212-dawn-title"),
            )
        }

        // 3. "拍照识鱼" text prompt — shares click action with the crystal shutter
        val promptSp = (35f / R212DawnMath.CANVAS_W * R212CrystalSpec.DESIGN_WINDOW_WIDTH * designScale).coerceIn(14f, 22f).sp
        Box(
            modifier = Modifier
                .offset(
                    x = (crystalCenterDp.x - 100f).dp,
                    y = (promptCenterYDp - promptLineHeightDp / 2f).dp,
                )
                .width(200.dp)
                .heightIn(min = 48.dp)
                .captureHomeExit()
                .clickable(
                    interactionSource = remember { MutableInteractionSource() },
                    indication = null,
                    enabled = !transitionActive,
                    role = Role.Button,
                    onClick = { captureTrigger += 1 },
                )
                .clearAndSetSemantics { }
                .testTag("r212-dawn-capture-label"),
            contentAlignment = Alignment.Center,
        ) {
            Text(
                text = "拍照识鱼",
                color = Color(0xFF074D51),
                fontSize = promptSp,
                fontWeight = FontWeight.Medium,
                textAlign = TextAlign.Center,
                maxLines = 1,
            )
        }

        // 4. Unified R21.2 crystal shutter — exact shared anchor C & box D = 86 * s
        val shutterTouchDp = max(crystalBoxDp, 48f)
        HomeCameraButton(
            onClick = onIdentify,
            motionState = motionState,
            visualSize = crystalBoxDp.dp,
            touchTargetSize = shutterTouchDp.dp,
            opticalRatio = 1f,
            fromEmptyHome = true,
            shadowStyle = R212CrystalShadowStyle.DAWN_LAKE,
            contentDescription = "拍照识鱼",
            externalTrigger = captureTrigger,
            modifier = Modifier
                .offset(
                    x = (crystalCenterDp.x - shutterTouchDp / 2f).dp,
                    y = (resolvedCrystalCenterY - shutterTouchDp / 2f).dp,
                )
                .testTag("r212-dawn-crystal-shutter"),
        )

        // 5. Independent "从相册选择" button — crisp rounded line-art album icon, >=48dp touch target
        val albumSp = (14.5f * designScale.coerceIn(0.88f, 1.15f)).sp
        Row(
            modifier = Modifier
                .align(Alignment.TopCenter)
                .offset(y = baseAlbumTopDp.dp)
                .sizeIn(minWidth = 48.dp, minHeight = 48.dp)
                .captureHomeExit()
                .clickable(
                    enabled = !transitionActive,
                    role = Role.Button,
                    onClick = {
                        val now = SystemClock.elapsedRealtime()
                        if (now - lastAlbumClickMs >= 500L) {
                            lastAlbumClickMs = now
                            onAlbumClick()
                        }
                    },
                )
                .padding(horizontal = 16.dp, vertical = 10.dp)
                .semantics {
                    contentDescription = "从相册选择"
                    role = Role.Button
                }
                .testTag("r212-dawn-album-entry"),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            Canvas(Modifier.size(width = 18.dp, height = 15.dp)) {
                val stroke = (1.5f.dp.toPx()).coerceAtLeast(1.2f)
                val ink = Color(0xFF104F52)
                drawRoundRect(
                    color = ink,
                    topLeft = Offset(stroke / 2f, stroke / 2f),
                    size = Size(size.width - stroke, size.height - stroke),
                    cornerRadius = CornerRadius(3.dp.toPx(), 3.dp.toPx()),
                    style = Stroke(width = stroke),
                )
                drawCircle(
                    color = ink,
                    radius = size.height * 0.14f,
                    center = Offset(size.width * 0.30f, size.height * 0.35f),
                )
                val hill = androidx.compose.ui.graphics.Path().apply {
                    moveTo(size.width * 0.14f, size.height * 0.80f)
                    lineTo(size.width * 0.42f, size.height * 0.50f)
                    lineTo(size.width * 0.60f, size.height * 0.68f)
                    lineTo(size.width * 0.78f, size.height * 0.44f)
                    lineTo(size.width * 0.90f, size.height * 0.80f)
                }
                drawPath(hill, ink, style = Stroke(width = stroke * 0.85f))
            }
            Text(
                text = "从相册选择",
                color = Color(0xFF104F52),
                fontSize = albumSp,
                fontWeight = FontWeight.Medium,
                maxLines = 1,
            )
        }
    }
}

private fun DrawScope.drawDawnGlint(
    center: Offset,
    radius: Float,
    strength: Float,
    ratioY: Float,
) {
    val alpha = strength.coerceIn(0f, 1f)
    if (alpha <= 0.005f || radius <= 0.2f) return
    withTransform({
        translate(center.x, center.y)
        scale(1f, ratioY, pivot = Offset.Zero)
    }) {
        drawCircle(
            brush = Brush.radialGradient(
                colorStops = arrayOf(
                    0f to Color(255, 255, 244).copy(alpha = alpha),
                    0.3f to Color(255, 247, 201).copy(alpha = (alpha * 0.42f).coerceIn(0f, 1f)),
                    1f to Color(255, 255, 234).copy(alpha = 0f),
                ),
                center = Offset.Zero,
                radius = radius,
            ),
            radius = radius,
            center = Offset.Zero,
        )
    }
}
