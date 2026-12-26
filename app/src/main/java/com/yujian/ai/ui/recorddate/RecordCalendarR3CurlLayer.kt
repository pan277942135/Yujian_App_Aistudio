package com.yujian.ai.ui.recorddate

import android.graphics.Matrix as AndroidMatrix
import android.graphics.Paint
import android.graphics.Path as AndroidPath
import android.graphics.RectF
import android.graphics.Shader
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.Outline
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.TransformOrigin
import androidx.compose.ui.graphics.drawscope.drawIntoCanvas
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.nativeCanvas
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import kotlin.math.PI
import kotlin.math.max
import kotlin.math.tan

/**
 * Unified forward/reverse page-curl overlay matching `Motion.md` and `tools/R3Motion.java`.
 * Critical visual contract:
 *  - Under page is vertically scaled from top-center to frame height `h`.
 *  - Front page is clipped to exact polygon `[(0,0), (W,0), (W, right), (0, left)]`.
 *  - Skewed gradient back-sheet is NOT clipped by the rounded paper container so it rises ABOVE
 *    the top edge (`backTop < 0`).
 *  - 12 binding rings stay pinned at the highest z-layer above the curl sheet.
 */
internal data class R3CurlTransitionState(
    val sourceSnapshot: R3PeriodSnapshot,
    val targetSnapshot: R3PeriodSnapshot,
    val sourceHeightDp: Float,
    val targetHeightDp: Float,
    val reverse: Boolean,
    val t: Double,
    val selectedYear: Int,
    val selectedMonth: Int,
    val selectedDay: Int,
    val targetSelectedYear: Int,
    val targetSelectedMonth: Int,
    val targetSelectedDay: Int,
)

private class TrapezoidClipShape(
    private val leftPx: Float,
    private val rightPx: Float,
) : Shape {
    override fun createOutline(
        size: Size,
        layoutDirection: LayoutDirection,
        density: Density,
    ): Outline {
        val path = Path().apply {
            moveTo(0f, 0f)
            lineTo(size.width, 0f)
            lineTo(size.width, rightPx.coerceIn(0f, size.height))
            lineTo(0f, leftPx.coerceIn(0f, size.height))
            close()
        }
        return Outline.Generic(path)
    }
}

@Composable
internal fun R3CurlAnimatedPaper(
    state: R3CurlTransitionState,
    today: Triple<Int, Int, Int>,
    metrics: RecordCalendarR3Math.Metrics,
    paperWidthDp: Dp,
    grain: ImageBitmap,
    resolveImageUrl: (String?) -> String?,
    accessToken: String,
    cacheScopeTag: String,
    modifier: Modifier = Modifier,
) {
    val density = LocalDensity.current
    val frame = RecordCalendarR3Math.evaluateCurlFrame(
        t = state.t,
        reverse = state.reverse,
        oldH = state.sourceHeightDp.toDouble(),
        newH = state.targetHeightDp.toDouble(),
    )

    val underSnap = if (state.reverse) state.sourceSnapshot else state.targetSnapshot
    val underH = if (state.reverse) state.sourceHeightDp else state.targetHeightDp
    val underSelY = if (state.reverse) state.selectedYear else state.targetSelectedYear
    val underSelM = if (state.reverse) state.selectedMonth else state.targetSelectedMonth
    val underSelD = if (state.reverse) state.selectedDay else state.targetSelectedDay
    val underDrop = if (!state.reverse && underSnap.mode == RecordCalendarViewMode.MONTH) state.t else null

    val frontSnap = if (state.reverse) state.targetSnapshot else state.sourceSnapshot
    val frontH = if (state.reverse) state.targetHeightDp else state.sourceHeightDp
    val frontSelY = if (state.reverse) state.targetSelectedYear else state.selectedYear
    val frontSelM = if (state.reverse) state.targetSelectedMonth else state.selectedMonth
    val frontSelD = if (state.reverse) state.targetSelectedDay else state.selectedDay
    val frontDrop = if (state.reverse && frontSnap.mode == RecordCalendarViewMode.MONTH) state.t else null

    val currentHDp = frame.h.toFloat().dp
    val frontLeftPx = with(density) { frame.left.toFloat().dp.toPx() }
    val frontRightPx = with(density) { frame.right.toFloat().dp.toPx() }
    val drawFront = frontLeftPx > 0.5f || frontRightPx > 0.5f

    Box(
        modifier = modifier
            .fillMaxWidth()
            .height(currentHDp),
    ) {
        // 1. 4-sheet backing stack aligned to current frame height
        R3BackingSheetsStack(
            paperCornerDp = metrics.paperCornerDp.dp,
            modifier = Modifier.fillMaxSize(),
        )

        // 2. Under page scaled vertically from top-center
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .height(underH.dp)
                .graphicsLayer {
                    scaleY = if (underH > 0f) (frame.h.toFloat() / underH) else 1f
                    transformOrigin = TransformOrigin(0.5f, 0f)
                },
        ) {
            R3CalendarPaperFace(
                snapshot = underSnap,
                selectedYear = underSelY,
                selectedMonth = underSelM,
                selectedDay = underSelD,
                today = today,
                metrics = metrics,
                paperHeightDp = underH.dp,
                grain = grain,
                resolveImageUrl = resolveImageUrl,
                accessToken = accessToken,
                cacheScopeTag = cacheScopeTag,
                interactive = false,
                dropProgress = underDrop,
                dropReverse = state.reverse,
            )
        }

        // 3. Front page clipped to exact trapezoid polygon
        if (drawFront) {
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(frontH.dp)
                    .clip(TrapezoidClipShape(frontLeftPx, frontRightPx)),
            ) {
                R3CalendarPaperFace(
                    snapshot = frontSnap,
                    selectedYear = frontSelY,
                    selectedMonth = frontSelM,
                    selectedDay = frontSelD,
                    today = today,
                    metrics = metrics,
                    paperHeightDp = frontH.dp,
                    grain = grain,
                    resolveImageUrl = resolveImageUrl,
                    accessToken = accessToken,
                    cacheScopeTag = cacheScopeTag,
                    interactive = false,
                    dropProgress = frontDrop,
                    dropReverse = state.reverse,
                )
            }
        }

        // 4. Asymmetric skewed gradient back-sheet (UNCLIPPED so it extends ABOVE y = 0)
        val backHeightDp = max(0.0, frame.left + 1.0 - frame.backTop)
        if (backHeightDp > 0.5 && frame.opacity > 0.005) {
            val backPaint = remember { Paint(Paint.ANTI_ALIAS_FLAG) }
            val edgePaint = remember {
                Paint(Paint.ANTI_ALIAS_FLAG).apply {
                    style = Paint.Style.STROKE
                }
            }
            val shadowPaint = remember { Paint(Paint.ANTI_ALIAS_FLAG) }
            val path = remember { AndroidPath() }
            val matrix = remember { AndroidMatrix() }
            val rect = remember { RectF() }

            Canvas(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(currentHDp),
            ) {
                val wPx = size.width
                val backHPx = backHeightDp.toFloat() * density.density
                val topPx = frame.backTop.toFloat() * density.density
                val bottomLeftPx = topPx + backHPx
                val radL = frame.radiusL.toFloat() * density.density
                val radR = frame.radiusR.toFloat() * density.density
                val radB = 5f * density.density
                val skewSlope = tan(frame.skewDeg * PI / 180.0).toFloat()
                val sx = frame.scaleX.toFloat()
                val op = frame.opacity.toFloat().coerceIn(0f, 1f)

                rect.set(0f, 0f, wPx, backHPx)
                val radii = floatArrayOf(
                    radL, radL,
                    radR, radR,
                    radB, radB,
                    radB, radB,
                )
                path.reset()
                path.addRoundRect(rect, radii, AndroidPath.Direction.CW)

                matrix.reset()
                matrix.setScale(sx, 1f)
                matrix.postSkew(0f, skewSlope)
                matrix.postTranslate(0f, bottomLeftPx - backHPx)
                path.transform(matrix)

                drawIntoCanvas { canvas ->
                    val nc = canvas.nativeCanvas
                    val saveCount = nc.saveLayerAlpha(
                        -40f * density.density,
                        topPx - 48f * density.density,
                        wPx * sx + 48f * density.density,
                        bottomLeftPx + 48f * density.density,
                        (op * 255f).toInt().coerceIn(0, 255),
                    )

                    // Soft shape-following drop shadow RGB(12,34,33)
                    val sAlpha = frame.shadowAlpha.toFloat().coerceIn(0f, 1f)
                    val sy = frame.shadowY.toFloat() * density.density
                    val blurPx = (frame.blur.toFloat() * density.density).coerceAtLeast(1f)
                    shadowPaint.shader = null
                    shadowPaint.color = android.graphics.Color.argb(
                        (sAlpha * 255f).toInt().coerceIn(0, 255),
                        12,
                        34,
                        33,
                    )
                    shadowPaint.maskFilter = android.graphics.BlurMaskFilter(
                        blurPx,
                        android.graphics.BlurMaskFilter.Blur.NORMAL,
                    )
                    nc.save()
                    nc.translate(0f, sy)
                    nc.drawPath(path, shadowPaint)
                    nc.restore()

                    // 7-stop vertical paper back gradient
                    val colors = intArrayOf(
                        0xFFE1E2DC.toInt(),
                        0xFFFFFEFA.toInt(),
                        0xFFFFFFFC.toInt(),
                        0xFFF7F7F4.toInt(),
                        0xFFE4E5E2.toInt(),
                        0xFFC1C5C1.toInt(),
                        0xFFF5F5EF.toInt(),
                    )
                    val stops = floatArrayOf(0f, 0.06f, 0.24f, 0.51f, 0.79f, 0.97f, 1f)
                    backPaint.maskFilter = null
                    backPaint.shader = android.graphics.LinearGradient(
                        0f,
                        topPx,
                        0f,
                        bottomLeftPx,
                        colors,
                        stops,
                        Shader.TileMode.CLAMP,
                    )
                    nc.drawPath(path, backPaint)

                    // Subtle 1dp white top crease highlight
                    edgePaint.strokeWidth = 1f * density.density
                    edgePaint.color = 0xCCFFFFFF.toInt()
                    val edgePath = AndroidPath().apply {
                        moveTo(radL * 0.4f, 0.8f * density.density)
                        lineTo(wPx - radR * 0.4f, 0.8f * density.density)
                    }
                    edgePath.transform(matrix)
                    nc.drawPath(edgePath, edgePaint)

                    nc.restoreToCount(saveCount)
                }
            }
        }

        // 5. Fixed 12 metal binding rings ALWAYS on top
        R3BindingRingsOverlay(paperWidthDp = paperWidthDp)
    }
}
