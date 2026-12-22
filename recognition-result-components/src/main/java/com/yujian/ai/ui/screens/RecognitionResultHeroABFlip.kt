package com.yujian.ai.ui.screens

import android.util.Log
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.FilterQuality
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.yujian.ai.ui.recognition.realm.FishRealmRuntime
import com.yujian.ai.ui.recognition.v3.FishScanEnvironmentPlate
import com.yujian.ai.ui.recognition.v3.FishScanResultHandoff
import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToInt

private const val FLIP_TAG = "YujianV3Reveal"

/**
 * K12: the Result hero is one card with two faces.
 *
 *  - A face: the original photo, restored on the same rounded card the reveal landed on;
 *  - B face: 鱼境珍藏 — the real cutout fish on the lake-glass plate the reveal came from.
 *
 * Only the card rotates (90° swaps the texture, 180° lands it), 360ms in total and after the user
 * taps: it is a browsing gesture, never part of the recognition budget.
 */
@Composable
fun ResultHeroABFace(
    photo: ImageBitmap,
    handoff: FishScanResultHandoff.Frame,
    modifier: Modifier = Modifier,
) {
    val context = LocalContext.current
    val density = LocalDensity.current
    // B 面必须来自本次识别锁定的同一水境（V3.2 R2 §05/§09），不是又随机一张、也不是固定一张。
    val lockedScene = FishRealmRuntime.lastLocked
    var plate by remember(handoff.handedOffAtMs) { mutableStateOf<ImageBitmap?>(lockedScene?.image) }
    var showBack by remember(handoff.handedOffAtMs) { mutableStateOf(false) }
    LaunchedEffect(handoff.handedOffAtMs) {
        if (plate == null) plate = FishScanEnvironmentPlate.load(context)
    }

    val rotation by animateFloatAsState(
        targetValue = if (showBack) 180f else 0f,
        animationSpec = tween(durationMillis = 360, easing = FastOutSlowInEasing),
        label = "resultHeroFlip",
    )

    Box(modifier = modifier.fillMaxSize()) {
        Box(
            Modifier
                .fillMaxSize()
                .graphicsLayer {
                    rotationY = rotation
                    cameraDistance = 14f * density.density
                },
        ) {
            if (rotation <= 90f) {
                // A face: reuse shared EXIF-upright crop rect when available; fallback to aspect cover.
                Canvas(Modifier.fillMaxSize()) {
                    val srcW = photo.width.toFloat()
                    val srcH = photo.height.toFloat()
                    if (srcW <= 0f || srcH <= 0f) return@Canvas
                    val sharedCrop = handoff.sharedCropRect
                    if (sharedCrop != null && sharedCrop.width > 1f && sharedCrop.height > 1f) {
                        val cl = sharedCrop.left.roundToInt().coerceIn(0, photo.width - 1)
                        val ct = sharedCrop.top.roundToInt().coerceIn(0, photo.height - 1)
                        val cw = sharedCrop.width.roundToInt().coerceIn(1, photo.width - cl)
                        val ch = sharedCrop.height.roundToInt().coerceIn(1, photo.height - ct)
                        drawImage(
                            image = photo,
                            srcOffset = IntOffset(cl, ct),
                            srcSize = IntSize(cw, ch),
                            dstOffset = IntOffset.Zero,
                            dstSize = IntSize(size.width.roundToInt().coerceAtLeast(1), size.height.roundToInt().coerceAtLeast(1)),
                            filterQuality = FilterQuality.Medium,
                        )
                    } else {
                        val scale = max(size.width / srcW, size.height / srcH)
                        val dw = (srcW * scale).roundToInt()
                        val dh = (srcH * scale).roundToInt()
                        drawImage(
                            image = photo,
                            srcOffset = IntOffset.Zero,
                            srcSize = IntSize(photo.width, photo.height),
                            dstOffset = IntOffset(((size.width - dw) / 2f).roundToInt(), ((size.height - dh) / 2f).roundToInt()),
                            dstSize = IntSize(dw, dh),
                            filterQuality = FilterQuality.Medium,
                        )
                    }
                }
            } else {
                // B face: 鱼境珍藏, un-mirrored so the fish reads the right way round.
                Box(Modifier.fillMaxSize().graphicsLayer { rotationY = 180f }) {
                    Canvas(Modifier.fillMaxSize()) {
                        val bg = plate
                        if (bg != null) {
                            val crop = lockedScene?.takeIf { it.image === bg }?.crop
                            drawImage(
                                image = bg,
                                srcOffset = crop?.let { IntOffset(it.left.roundToInt(), it.top.roundToInt()) } ?: IntOffset.Zero,
                                srcSize = crop?.let { IntSize(it.width.roundToInt(), it.height.roundToInt()) }
                                    ?: IntSize(bg.width, bg.height),
                                dstOffset = IntOffset.Zero,
                                dstSize = IntSize(size.width.roundToInt(), size.height.roundToInt()),
                            )
                        } else {
                            drawRect(Color(0xFF0F3330))
                        }
                        val cutW = handoff.cutoutWidthPx.toFloat()
                        val cutH = handoff.cutoutHeightPx.toFloat()
                        if (cutW > 0f && cutH > 0f) {
                            val scale = min(size.width / cutW, size.height / cutH) * 0.80f
                            val dw = (cutW * scale).roundToInt().coerceAtLeast(1)
                            val dh = (cutH * scale).roundToInt().coerceAtLeast(1)
                            drawImage(
                                image = handoff.cutout,
                                srcOffset = IntOffset.Zero,
                                srcSize = IntSize(handoff.cutoutWidthPx, handoff.cutoutHeightPx),
                                dstOffset = IntOffset(
                                    ((size.width - dw) / 2f).roundToInt(),
                                    ((size.height - dh) / 2f).roundToInt() - (size.height * 0.03f).roundToInt(),
                                ),
                                dstSize = IntSize(dw, dh),
                                filterQuality = FilterQuality.Medium,
                            )
                        }
                        drawRect(
                            brush = androidx.compose.ui.graphics.Brush.verticalGradient(
                                listOf(Color.White.copy(alpha = 0.06f), Color.Transparent),
                            ),
                        )
                    }
                    Text(
                        text = "鱼境珍藏",
                        color = Color(0xFFE4C39B),
                        fontSize = 12.sp,
                        fontWeight = FontWeight.Medium,
                        modifier = Modifier
                            .align(Alignment.BottomStart)
                            .padding(start = 12.dp, bottom = 10.dp),
                    )
                }
            }
        }

        // Accessible 48dp touch target around the 32dp crisp white circular flip button (refs/03_Result.webp).
        Box(
            contentAlignment = Alignment.Center,
            modifier = Modifier
                .align(Alignment.BottomEnd)
                .padding(end = 6.dp, bottom = 6.dp)
                .size(48.dp)
                .clip(CircleShape)
                .semantics {
                    contentDescription = if (showBack) "翻回识别原照" else "翻看鱼境珍藏"
                }
                .clickable {
                    showBack = !showBack
                    Log.i(
                        FLIP_TAG,
                        "V32_RESULT_FLIP face=${if (showBack) "B" else "A"} " +
                            "sceneId=${handoff.sceneId ?: lockedScene?.scene?.key.orEmpty()} " +
                            "handoffTs=${handoff.handedOffAtMs} species=${handoff.speciesName}",
                    )
                },
        ) {
            Box(
                Modifier
                    .size(32.dp)
                    .clip(CircleShape)
                    .background(Color.White.copy(alpha = 0.90f))
                    .border(1.dp, Color(0xFFD6ECEB), CircleShape),
            ) {
                Canvas(Modifier.fillMaxSize().padding(7.dp)) {
                    val r = size.minDimension * 0.5f
                    val c = androidx.compose.ui.geometry.Offset(size.width / 2f, size.height / 2f)
                    val iconTint = Color(0xFF0F4F4C)
                    drawArc(
                        color = iconTint,
                        startAngle = 210f,
                        sweepAngle = 140f,
                        useCenter = false,
                        topLeft = androidx.compose.ui.geometry.Offset(c.x - r * 0.85f, c.y - r * 0.85f),
                        size = androidx.compose.ui.geometry.Size(r * 1.7f, r * 1.7f),
                        style = Stroke(width = r * 0.22f, cap = StrokeCap.Round),
                    )
                    drawArc(
                        color = iconTint,
                        startAngle = 30f,
                        sweepAngle = 140f,
                        useCenter = false,
                        topLeft = androidx.compose.ui.geometry.Offset(c.x - r * 0.85f, c.y - r * 0.85f),
                        size = androidx.compose.ui.geometry.Size(r * 1.7f, r * 1.7f),
                        style = Stroke(width = r * 0.22f, cap = StrokeCap.Round),
                    )
                    drawLine(
                        color = iconTint,
                        start = androidx.compose.ui.geometry.Offset(c.x + r * 0.65f, c.y - r * 0.35f),
                        end = androidx.compose.ui.geometry.Offset(c.x + r * 0.85f, c.y - r * 0.05f),
                        strokeWidth = r * 0.20f,
                        cap = StrokeCap.Round,
                    )
                }
            }
        }
    }
}
