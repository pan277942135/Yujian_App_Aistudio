package com.yujian.ai.ui.screens
import com.yujian.ai.ui.recognition.v3.pondUnderlay
import com.yujian.ai.ui.recognition.v3.PondSession
import com.yujian.ai.ui.recognition.v3.realmGestures
import com.yujian.ai.ui.recognition.v3.PageMatte
import com.yujian.ai.ui.recognition.v3.pageMatte

import androidx.compose.ui.graphics.nativeCanvas
import com.yujian.ai.ui.recognition.v3.AquaWater
import com.yujian.ai.ui.recognition.v3.RealmPlan
import com.yujian.ai.ui.recognition.v3.WaterFace
import com.yujian.ai.ui.recognition.v3.WaterFrame
import com.yujian.ai.ui.recognition.v3.WaterPage
import com.yujian.ai.ui.recognition.v3.WaterTextureAnchor
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.sizeIn
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.graphics.FilterQuality
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asAndroidBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.positionInRoot
import androidx.compose.ui.layout.positionInWindow
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import android.media.ExifInterface
import com.yujian.ai.ui.recognition.v3.FishScanResultHandoff
import com.yujian.ai.ui.recognition.v3.LocalPhotoDisplayPlan
import com.yujian.ai.ui.recognition.v3.PhotoDisplayPlan
import com.yujian.ai.ui.recognition.v3.PhotoDisplayPlanner
import com.yujian.ai.ui.recognition.v3.PhotoDisplayRequest
import com.yujian.ai.ui.recognition.v3.PhotoDisplayStage
import com.yujian.ai.ui.recognition.v3.ResultFaceState
import kotlin.math.*

/** Only the image turns. Both faces stay upright at the edge-on texture swap. */
@Composable
fun ResultHeroABFace(
    photo: ImageBitmap,
    handoff: FishScanResultHandoff.Frame?,
    state: ResultFaceState,
    modifier: Modifier,
    choiceEdge: Boolean = false,
    waterPhase: () -> Float = { 0f },
    waterFrame: WaterFrame? = null,
    displayPlan: PhotoDisplayPlan? = null,
    enableForegroundWaterMembrane: Boolean = false,
    viewportWidthPx: Float = 0f,
    viewportHeightPx: Float = 0f,
    protectedSubject: com.yujian.ai.ui.recognition.v3.ProtectedSubjectGeometry =
        com.yujian.ai.ui.recognition.v3.ProtectedSubjectGeometry(),
    trustedContour: com.yujian.ai.ai.subject.FishSubjectContourGeometry? = null,
    onTapOriginal: (() -> Unit)? = null,
    onTurn: (() -> Unit)? = null,
    pond: PondSession? = null,
    onBounds: (Rect) -> Unit,
    onRootLayoutBounds: ((Rect) -> Unit)? = null,
) {
    val platesVersion by AquaWater.platesVersionFlow.collectAsState()
    val inheritedPlan = LocalPhotoDisplayPlan.current ?: displayPlan
    val edge = com.yujian.ai.ui.recognition.v3.rememberEdge(photo.asAndroidBitmap(), inheritedPlan)
    // The pending face and contour fallback supply their own mask. Never stack two fades.
    val pageTransfer = inheritedPlan?.immersive == null && PageMatte.enabled && !choiceEdge && !enableForegroundWaterMembrane && handoff?.master != null
    Canvas(modifier.sizeIn(minWidth = 48.dp, minHeight = 48.dp)
        .onGloballyPositioned {
            val rootPos = it.positionInRoot()
            val fullRoot = Rect(
                left = rootPos.x,
                top = rootPos.y,
                right = rootPos.x + it.size.width,
                bottom = rootPos.y + it.size.height,
            )
            state.bounds = fullRoot
            onRootLayoutBounds?.invoke(fullRoot)
            val windowPos = it.positionInWindow()
            onBounds(
                Rect(
                    left = windowPos.x,
                    top = windowPos.y,
                    right = windowPos.x + it.size.width,
                    bottom = windowPos.y + it.size.height,
                ),
            )
        }
        .clipToBounds()
        .pondUnderlay(pond)
        .then(if (pageTransfer) Modifier.pageMatte(handoff?.master, viewportWidthPx, viewportHeightPx,
            { state.displayPlan }, { state.turn.value * 620f }, pond) else Modifier)
        .then(
            if (PageMatte.enabled && onTurn != null && onTapOriginal != null) {
                Modifier.realmGestures(true, state.turn.value == 1f, onTurn, onTapOriginal, pond)
            } else if (onTapOriginal != null) {
                Modifier
                    .clickable(
                        interactionSource = remember { MutableInteractionSource() },
                        indication = null,
                        role = Role.Image,
                        onClickLabel = "查看原照",
                        onClick = onTapOriginal,
                    )
                    .semantics { contentDescription = "鱼获原照，点击全屏查看" }
            } else {
                Modifier
            },
        )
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
        val scene = handoff?.realm ?: pond?.boundMaster?.background?.asImageBitmap()
        val tNorm = state.turn.value.coerceIn(0f, 1f)
        val master = handoff?.master ?: pond?.boundMaster
        val candidatePlan = inheritedPlan ?: handoff?.displayPlan
        val fallbackSubject = protectedSubject.takeIf { it.isTrusted }
            ?: handoff?.protectedSubject?.takeIf { it.isTrusted }
            ?: PhotoDisplayPlanner.protectedSubjectFromSpec(master?.spec).takeIf { it.isTrusted }
            ?: com.yujian.ai.ui.recognition.v3.ProtectedSubjectGeometry()
        val fallbackRequest = PhotoDisplayRequest(
            photoIdentity = handoff?.imageId ?: "result",
            photoVersion = handoff?.version ?: 0L,
            uprightWidthPx = photo.width,
            uprightHeightPx = photo.height,
            exifOrientation = handoff?.exifOrientation ?: ExifInterface.ORIENTATION_NORMAL,
            stage = PhotoDisplayStage.RESULT_A,
            availableWidthPx = w,
            maxAvailableHeightPx = h,
            minHeroHeightPx = h,
            protectedSubject = fallbackSubject,
        )
        val sharedCropPlan = handoff?.sharedCropRect?.takeIf { candidatePlan == null }?.let { crop ->
            val pw = photo.width.toFloat().coerceAtLeast(1f)
            val ph = photo.height.toFloat().coerceAtLeast(1f)
            val normCrop = Rect(
                (crop.left / pw).coerceIn(0f, 1f),
                (crop.top / ph).coerceIn(0f, 1f),
                (crop.right / pw).coerceIn(0f, 1f),
                (crop.bottom / ph).coerceIn(0f, 1f),
            )
            PhotoDisplayPlanner.solveCanonical(
                request = fallbackRequest,
                canonical = com.yujian.ai.ui.recognition.v3.PhotoCompositionSpec(
                    heroAspect = w / h.coerceAtLeast(1f),
                    cropNorm = normCrop,
                ),
            )
        }
        val resolvedPlan = candidatePlan?.takeIf {
            abs(it.heroRect.width - w) < 1.5f && abs(it.heroRect.height - h) < 1.5f
        } ?: sharedCropPlan ?: PhotoDisplayPlanner.solve(fallbackRequest)
        // Only the measured A surface can publish a permanent plan.
        val frontPlan = master?.spec?.let { resolvedPlan.toRealmPlan(it) }
        var activePlan: RealmPlan? = null
        val activeFace: WaterFace

        if (scene != null && tNorm > 0f && tNorm < 1f && master != null) {
            activeFace = WaterFace.TURNING
            val turnStart = frontPlan ?: master.spec.immersed(w, h)
            master.resultTurn(drawContext.canvas.nativeCanvas, photo.asAndroidBitmap(), w, h, tNorm, from = turnStart, pond = pond)
            activePlan = master.spec.flip(w, h, 620f * tNorm, 0f, turnStart,pond?.active==true)
        } else if (tNorm >= .5f && scene != null) {
            activeFace = WaterFace.BACK
            if (master != null) {
                if (pond?.active==true && frontPlan!=null) {
                    master.resultTurn(drawContext.canvas.nativeCanvas,photo.asAndroidBitmap(),w,h,1f,frontPlan,pond)
                } else master.card(drawContext.canvas.nativeCanvas, w, h, 0f)
                activePlan = if(pond?.active==true) frontPlan else master.spec.card(w, h, 0f)
            } else {
                centered(scene, max(w / scene.width, h / scene.height))
                handoff?.cutout?.let { fish ->
                    centered(fish, min(w / fish.width * .89f, h / fish.height * .88f), .487f)
                }
            }
        } else {
            activeFace = if (tNorm > 0.001f) WaterFace.TURNING else WaterFace.FRONT
            val drawRect = resolvedPlan.imageDrawRect
            if (resolvedPlan.immersive != null) {
                com.yujian.ai.ui.recognition.v3.drawImmersiveOriginal(drawContext.canvas.nativeCanvas, photo.asAndroidBitmap(), resolvedPlan, edge)
            } else if (!pageTransfer && activeFace == WaterFace.FRONT && !enableForegroundWaterMembrane) {
                val protection = com.yujian.ai.ui.recognition.v3.HeroSubjectProtection.resolve(
                    heroWidthPx = w,
                    heroHeightPx = h,
                    imageDrawRectHeroPx = drawRect,
                    master = master,
                    pathBytes = handoff?.visualSnapshot?.pathBytes,
                    contour = trustedContour,
                    protectedSubject = fallbackSubject,
                    exifOrientation = handoff?.exifOrientation ?: ExifInterface.ORIENTATION_NORMAL,
                )
                val mask = if (protection is com.yujian.ai.ui.recognition.v3.HeroSubjectProtection.TrustedBBoxes)
                    com.yujian.ai.ui.recognition.v3.HeroSubjectProtection.None else protection
                val blendBand = com.yujian.ai.ui.recognition.v3.HeroEdgeBlendBand.resolve(
                    heroWidthPx = w,
                    heroHeightPx = h,
                    viewportWidthPx = viewportWidthPx,
                    viewportHeightPx = viewportHeightPx,
                    hasTrustedProtection = mask.hasTrustedProtection,
                )
                val androidBmp = photo.asAndroidBitmap()
                val dstRectF = android.graphics.RectF(drawRect.left, drawRect.top, drawRect.right, drawRect.bottom)
                val paint = android.graphics.Paint(android.graphics.Paint.FILTER_BITMAP_FLAG)
                com.yujian.ai.ui.recognition.v3.HeroEdgeBlendBand.drawWithBottomFade(
                    canvas = drawContext.canvas.nativeCanvas,
                    width = w,
                    height = h,
                    band = blendBand.copy(pageEdge = true),
                    protection = mask,
                    choiceEdge = choiceEdge,
                ) { nc ->
                    nc.drawBitmap(androidBmp, null, dstRectF, paint)
                }
            } else {
                drawImage(
                    image = photo,
                    dstOffset = IntOffset(drawRect.left.roundToInt(), drawRect.top.roundToInt()),
                    dstSize = IntSize(
                        drawRect.width.roundToInt().coerceAtLeast(1),
                        drawRect.height.roundToInt().coerceAtLeast(1),
                    ),
                    filterQuality = FilterQuality.Medium,
                )
            }
            if (frontPlan != null) {
                activePlan = frontPlan
            }
        }

        // R25.4 P0-01: Result page uses a unified static Aqua Glass root backdrop with no
        // independent separator water wave or foreground membrane overlay.
        if (enableForegroundWaterMembrane) {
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
}

