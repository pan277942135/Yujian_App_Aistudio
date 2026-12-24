package com.yujian.ai.ui.screens

import androidx.compose.ui.graphics.nativeCanvas
import com.yujian.ai.ui.recognition.v3.AquaWater
import com.yujian.ai.ui.recognition.v3.RealmPlan
import com.yujian.ai.ui.recognition.v3.WaterFace
import com.yujian.ai.ui.recognition.v3.WaterFrame
import com.yujian.ai.ui.recognition.v3.WaterPage
import com.yujian.ai.ui.recognition.v3.WaterTextureAnchor
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.sizeIn
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.graphics.FilterQuality
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asAndroidBitmap
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.layout.boundsInRoot
import androidx.compose.ui.layout.boundsInWindow
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import com.yujian.ai.ui.recognition.v3.FishScanResultHandoff
import com.yujian.ai.ui.recognition.v3.ResultFaceState
import kotlin.math.*

/** Only the image turns. Both faces stay upright at the edge-on texture swap. */
@Composable
fun ResultHeroABFace(
    photo: ImageBitmap,
    handoff: FishScanResultHandoff.Frame?,
    state: ResultFaceState,
    enabled: Boolean,
    flip: () -> Unit,
    modifier: Modifier,
    waterPhase: () -> Float = { 0f },
    waterFrame: WaterFrame? = null,
    onBounds: (Rect) -> Unit,
) {
    val platesVersion by AquaWater.platesVersionFlow.collectAsState()
    Canvas(modifier.sizeIn(minWidth = 48.dp, minHeight = 48.dp)
        .onGloballyPositioned {
            state.bounds = it.boundsInRoot()
            onBounds(it.boundsInWindow())
        }
        .clipToBounds()
        .clickable(enabled = enabled && handoff?.realm != null, onClickLabel = "翻转鱼获照片", onClick = flip)
        .testTag("recognition-result-hero")
    ) {
        val _waterPlatesToken = platesVersion
        val w = size.width
        val h = size.height
        fun centered(bitmap: ImageBitmap, scale: Float, cy: Float = .5f, opacity: Float = 1f) {
            val bw = (bitmap.width * scale).roundToInt().coerceAtLeast(1)
            val bh = (bitmap.height * scale).roundToInt().coerceAtLeast(1)
            drawImage(
                bitmap,
                dstOffset = IntOffset(((w - bw) / 2).roundToInt(), (h * cy - bh / 2).roundToInt()),
                dstSize = IntSize(bw, bh),
                alpha = opacity,
                filterQuality = FilterQuality.Medium,
            )
        }
        val scene = handoff?.realm
        val tNorm = state.turn.value.coerceIn(0f, 1f)
        val master = handoff?.master
        var activePlan: RealmPlan? = null
        val activeFace: WaterFace

        if (scene != null && tNorm > 0f && tNorm < 1f && master != null) {
            activeFace = WaterFace.TURNING
            master.resultTurn(drawContext.canvas.nativeCanvas, photo.asAndroidBitmap(), w, h, tNorm)
            activePlan = master.spec.flip(w, h, 620f * tNorm, 0f, master.spec.immersed(w, h))
        } else if (tNorm >= .5f && scene != null) {
            activeFace = WaterFace.BACK
            if (master != null) {
                master.card(drawContext.canvas.nativeCanvas, w, h, 0f)
                activePlan = master.spec.card(w, h, 0f)
            } else {
                centered(scene, max(w / scene.width, h / scene.height))
                val fish = handoff.cutout
                centered(fish, min(w / fish.width * .89f, h / fish.height * .88f), .487f)
            }
        } else {
            activeFace = if (tNorm > 0.001f) WaterFace.TURNING else WaterFace.FRONT
            val crop = handoff?.sharedCropRect
            val spec = master?.spec
            if (spec != null) {
                val plan = spec.immersed(w, h)
                activePlan = plan
                val frame = plan.map(spec.photo)
                if (frame.width + .5f < w || frame.height + .5f < h) {
                    val soft = handoff.soft ?: photo
                    centered(soft, max(w / soft.width, h / soft.height), opacity = .22f)
                }
                drawImage(
                    photo,
                    dstOffset = IntOffset(frame.left.roundToInt(), frame.top.roundToInt()),
                    dstSize = IntSize(frame.width.roundToInt(), frame.height.roundToInt()),
                    filterQuality = FilterQuality.Medium,
                )
            } else if (crop != null) {
                val s = w / crop.width
                drawImage(
                    photo,
                    dstOffset = IntOffset((-crop.left * s).roundToInt(), (-crop.top * s).roundToInt()),
                    dstSize = IntSize((photo.width * s).roundToInt(), (photo.height * s).roundToInt()),
                    filterQuality = FilterQuality.Medium,
                )
            } else {
                val soft = handoff?.soft ?: photo
                centered(soft, max(w / soft.width, h / soft.height), opacity = .22f)
                centered(photo, min(w / photo.width, h / photo.height))
            }
        }

        // F02 & F04: Continuous foreground water membrane for ALL faces (A, turning, B, and reverse),
        // sampling the exact shared R20.5 texture coordinates and protecting the active pose fish silhouette.
        val phase = waterPhase()
        val hasTrustedSubject = master != null && activePlan != null
        val localFrame = (waterFrame ?: WaterFrame.heroSeamFrame(
            page = WaterPage.RESULT,
            face = activeFace,
            viewportWidthPx = w,
            viewportHeightPx = max(h, w * WaterTextureAnchor.DESIGN_ASPECT_H_OVER_W),
            heroRectRootPx = Rect(0f, 0f, w, h),
            liftProgress = 1f,
            wavePhase = phase,
            opacity = 1f,
            masterReady = hasTrustedSubject,
            ownerKey = "result_hero",
        )).copy(
            face = activeFace,
            wavePhase = phase,
            masterReady = hasTrustedSubject && _waterPlatesToken >= 0,
        )
        AquaWater.foregroundAnchored(
            scope = this,
            frame = localFrame,
            localMinTopPx = 0f,
            localClipLeftPx = 0f,
            localClipRightPx = w,
            protectSubject = if (master != null && activePlan != null) {
                { canvas -> AquaWater.protectMasterSubject(canvas, master, activePlan, w) }
            } else null,
        )
    }
}

