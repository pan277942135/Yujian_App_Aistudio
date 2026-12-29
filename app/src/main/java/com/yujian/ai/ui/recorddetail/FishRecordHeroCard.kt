package com.yujian.ai.ui.recorddetail
import com.yujian.ai.ui.recognition.v3.pondUnderlay
import com.yujian.ai.ui.recognition.v3.PondSession
import com.yujian.ai.ui.recognition.v3.realmGestures
import com.yujian.ai.ui.recognition.v3.PageMatte
import com.yujian.ai.ui.recognition.v3.pageMatte

import com.yujian.ai.ui.recognition.v3.RealmMaster
import com.yujian.ai.ui.home.aquaglass.waterEdge
import com.yujian.ai.ui.home.aquaglass.LocalLanding
import com.yujian.ai.ui.home.aquaglass.PhotoEndpoint
import com.yujian.ai.ui.home.aquaglass.drawSharedSource
import com.yujian.ai.ui.home.aquaglass.FishContourMaskBuilder
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.graphics.asAndroidBitmap
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.KeyboardArrowRight
import androidx.compose.material.icons.rounded.Flip
import androidx.compose.material.icons.rounded.OpenInFull
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.material3.minimumInteractiveComponentSize
import androidx.compose.material3.ripple
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.BlendMode
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.CompositingStrategy
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.drawscope.drawIntoCanvas
import androidx.compose.ui.graphics.drawscope.inset
import com.yujian.ai.ui.recognition.v3.AquaWater
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.nativeCanvas
import com.yujian.ai.ui.recognition.v3.HeroEdgeBlendBand
import com.yujian.ai.ui.recognition.v3.HeroSubjectProtection
import com.yujian.ai.ui.recognition.v3.InkSpeciesTitle
import com.yujian.ai.ui.recognition.v3.heroBottomEdgeBlend
import com.yujian.ai.ui.recognition.v3.SharedShutterAnchor
import com.yujian.ai.ui.recognition.v3.WaterFace
import com.yujian.ai.ui.recognition.v3.WaterFrame
import com.yujian.ai.ui.recognition.v3.WaterPage
import com.yujian.ai.ui.recognition.v3.WaterTextureAnchor
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.layout.positionInRoot
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.yujian.ai.catches.RemoteCatch
import com.yujian.ai.ui.components.FishPhotoErrorPlaceholder
import com.yujian.ai.ui.components.RemoteImage
import com.yujian.ai.ui.designsystem.color.YuJianColors
import com.yujian.ai.ui.designsystem.components.YuJianGlassCard
import com.yujian.ai.ui.designsystem.glass.YuJianGlassLevel
import com.yujian.ai.ui.designsystem.typography.YuJianTypography
import com.yujian.ai.ui.home.aquaglass.CatchDetailTransitionTimings
import com.yujian.ai.ui.home.aquaglass.FishFilmCausticsTexture
import com.yujian.ai.ui.home.aquaglass.FishFilmDecision
import com.yujian.ai.ui.home.aquaglass.FishFilmMotion
import com.yujian.ai.ui.home.aquaglass.FishFilmRenderer
import com.yujian.ai.ui.home.aquaglass.FishFilmVerification
import com.yujian.ai.ui.recognition.realm.FishRealmCropRect
import kotlin.math.abs
import kotlin.math.roundToInt

/**
 * KF00 V2.2 Detail Hero Card（「一面记忆，一面鱼境」):
 * - When verified `HOME_AND_FLIP` with real upright cutout + locked clean water realm:
 *   runs the layered `890ms` (`localT 0..620`) flip where the room wing rotates away, the clean
 *   water realm stays calm underneath, and the upright real fish cutout lifts (never flips/mirrors)
 *   with warm sun fan + soft contact shadow + caustics shimmer. Mid-flip tap reverses smoothly.
 * - Otherwise falls back cleanly to static A/B switching (no fake 3D float/lift/synthetic contour).
 * - `fallbackFadeAlpha` drives the real `160ms` fade fallback when transition prepare times out.
 * - All interactive controls reserve `>= 48.dp` touch targets.
 */
@Composable
fun FishRecordHeroCard(
    record: RemoteCatch,
    imageUrl: String?,
    bsideUrl: String?,
    showBside: Boolean,
    canFlip: Boolean,
    bsideReloadToken: Int,
    accessToken: String,
    heroHeight: Dp,
    heroWidthDp: Int = 353,
    fontScale: Float = 1f,
    suppressPhoto: Boolean = false,
    metaAlpha: Float = 1f,
    reduceMotion: Boolean = false,
    verification: FishFilmVerification? = null,
    cleanRealmBitmap: ImageBitmap? = null,
    cleanRealmCrop: FishRealmCropRect? = null,
    master: RealmMaster? = null,
    pond: PondSession? = null,
    cutoutBitmap: ImageBitmap? = null,
    fallbackFadeAlpha: Float = 1f,
    onEdit: () -> Unit,
    onFlip: () -> Unit,
    owner: String = "",
    original: android.graphics.Bitmap? = null,
    restoring: Boolean = false,
    onMotion: (moving:Boolean, atFront:Boolean) -> Unit = { _,_ -> },
    onBsideLoadResult: (Boolean) -> Unit,
    onTargetPhotoRectChanged: ((Rect, Float) -> Unit)? = null,
    onFirstPhotoDrawn: (() -> Unit)? = null,
    onFirstPhotoDrawnWithVersion: ((String) -> Unit)? = null,
    onIntrinsicSize: ((Int, Int) -> Unit)? = null,
    waterFrame: WaterFrame? = null,
    displayPlan: com.yujian.ai.ui.recognition.v3.PhotoDisplayPlan? = null,
    protectedSubject: com.yujian.ai.ui.recognition.v3.ProtectedSubjectGeometry =
        com.yujian.ai.ui.recognition.v3.ProtectedSubjectGeometry(),
    enableForegroundWaterMembrane: Boolean = false,
    viewportWidthPx: Float = 0f,
    viewportHeightPx: Float = 0f,
    exifOrientation: Int = androidx.exifinterface.media.ExifInterface.ORIENTATION_NORMAL,
    onOpenOriginal: (() -> Unit)? = null,
    separateMetadata: Boolean = false,
    onDismissInput: (() -> Unit)? = null,
    onQuickEdit: (CatchEditTarget) -> Unit = { onEdit() },
) {
    val platesVersion by AquaWater.platesVersionFlow.collectAsState()
    val metadata = FishRecordDetailPresentation.heroMetadata(record)
    val heroCornerDp = 0.dp
    val heroShape = RoundedCornerShape(heroCornerDp)
    val density = LocalDensity.current
    val context = LocalContext.current
    val cornerPx = with(density) { heroCornerDp.toPx() }

    val verifiedRec = verification?.record
    val layeredFlipReady = canFlip &&
        (master != null || (!reduceMotion &&
        verification?.decision == FishFilmDecision.HOME_AND_FLIP &&
        verifiedRec != null)) &&
        cutoutBitmap != null &&
        cleanRealmBitmap != null

    var remoteDecodedDims by remember(record.id, imageUrl) { mutableStateOf<Pair<Int, Int>?>(null) }
    val silhouette = remember(verification?.pathBytes) {
        verification?.pathBytes?.let { FishContourMaskBuilder.buildPath(it,1f,1f,0f,0f) }
    }
    val sourceBounds = remember(silhouette) {
        silhouette?.let { path -> android.graphics.RectF().also { path.computeBounds(it,true) } }
    }
    fun resolveDetailFusionInputs(
        heroWidthPx: Float,
        heroHeightPx: Float,
        imageDrawRectHeroPx: Rect?,
    ): Pair<HeroEdgeBlendBand, HeroSubjectProtection> {
        val effectiveSubject = protectedSubject.takeIf { it.isTrusted }
            ?: com.yujian.ai.ui.recognition.v3.PhotoDisplayPlanner.protectedSubjectFromSpec(master?.spec)
        val protection = HeroSubjectProtection.resolve(
            heroWidthPx = heroWidthPx,
            heroHeightPx = heroHeightPx,
            imageDrawRectHeroPx = imageDrawRectHeroPx,
            master = master,
            pathBytes = verification?.pathBytes,
            protectedSubject = effectiveSubject,
            exifOrientation = exifOrientation,
        )
        val band = HeroEdgeBlendBand.resolve(
            heroWidthPx = heroWidthPx,
            heroHeightPx = heroHeightPx,
            viewportWidthPx = viewportWidthPx,
            viewportHeightPx = viewportHeightPx,
            hasTrustedProtection = protection.hasTrustedProtection,
        )
        return band to protection
    }
    fun resolveRemoteHeroImageRect(heroWidthPx: Float, heroHeightPx: Float): Rect? {
        val matching = displayPlan?.takeIf {
            abs(it.heroRect.width - heroWidthPx) < 1.5f &&
                abs(it.heroRect.height - heroHeightPx) < 1.5f
        }
        if (matching != null) return matching.imageDrawRect
        val dims = remoteDecodedDims ?: verifiedRec?.let {
            if (it.uprightWidthPx > 0 && it.uprightHeightPx > 0) it.uprightWidthPx to it.uprightHeightPx else null
        } ?: return null
        return com.yujian.ai.ui.recognition.v3.PhotoDisplayPlanner.solve(
            com.yujian.ai.ui.recognition.v3.PhotoDisplayRequest(
                photoIdentity = record.id,
                uprightWidthPx = dims.first,
                uprightHeightPx = dims.second,
                exifOrientation = exifOrientation,
                stage = com.yujian.ai.ui.recognition.v3.PhotoDisplayStage.DETAIL_A,
                availableWidthPx = heroWidthPx,
                maxAvailableHeightPx = heroHeightPx,
                minHeroHeightPx = heroHeightPx,
                protectedSubject = protectedSubject.takeIf { it.isTrusted }
                    ?: com.yujian.ai.ui.recognition.v3.PhotoDisplayPlanner.protectedSubjectFromSpec(master?.spec),
            ),
        ).imageDrawRect
    }
    fun origin(w: Float, h: Float): Rect? {
        val activeDisplay = displayPlan?.takeIf {
            abs(it.heroRect.width - w) < 1.5f && abs(it.heroRect.height - h) < 1.5f
        }
        if (master != null) {
            val frontPlan = activeDisplay?.toRealmPlan(master.spec) ?: master.spec.immersed(w, h)
            return frontPlan.map(master.spec.fish)
        }
        val rec = verifiedRec ?: return null
        val bounds = sourceBounds ?: return null
        val imgRect = activeDisplay?.imageDrawRect
            ?: PhotoEndpoint.fit(Rect(0f, 0f, w, h), rec.uprightWidthPx.toFloat() / rec.uprightHeightPx, 0f).image
        return Rect(
            imgRect.left + (bounds.left - .004f) * imgRect.width,
            imgRect.top + (bounds.top - .004f) * imgRect.height,
            imgRect.left + (bounds.right + .004f) * imgRect.width,
            imgRect.top + (bounds.bottom + .004f) * imgRect.height,
        )
    }

    // Layered flip local timeline (0 = A photo, 620 = B fish realm). Reverses smoothly mid-flight.
    val localT = remember(record.id) {
        Animatable(if (showBside && layeredFlipReady) FishFilmMotion.FLIP_LOCAL_MS else 0f)
    }
    LaunchedEffect(showBside, layeredFlipReady, reduceMotion,restoring) {
        if (canFlip) android.util.Log.d("FishFilm", "layered=$layeredFlipReady master=${master != null} " +
            "back=$showBside restoring=$restoring reduce=$reduceMotion")
        if (!layeredFlipReady) return@LaunchedEffect
        val target = if (showBside) FishFilmMotion.FLIP_LOCAL_MS else 0f
        val delta = abs(target - localT.value)
        // A decode can switch renderers while the front is already visible.
        // A zero-distance flip must not claim the detail back gesture.
        if (delta == 0f) {
            onMotion(false, target == 0f)
            return@LaunchedEffect
        }
        onMotion(true,false)
        val durationMs = ((delta / FishFilmMotion.FLIP_LOCAL_MS) *
            (if(restoring) FishFilmMotion.FLIP_RESTORE_BEFORE_POP_MS else FishFilmMotion.FLIP_WALL_MS))
            .roundToInt()
            .coerceAtLeast(1)
        if (reduceMotion) localT.snapTo(target) else localT.animateTo(
            targetValue = target,
            animationSpec = tween(durationMillis = durationMs, easing = LinearEasing),
        )
        androidx.compose.runtime.withFrameNanos { }
        onMotion(false,target==0f)
    }

    // Static A/B fallback fade (B14: no fake 3D full-card flip when layered assets are unavailable).
    val simpleFade = remember(record.id) {
        Animatable(if (showBside && canFlip && !layeredFlipReady) 1f else 0f)
    }
    LaunchedEffect(showBside, canFlip, layeredFlipReady, reduceMotion,restoring) {
        if (layeredFlipReady) return@LaunchedEffect
        val target = if (showBside && canFlip) 1f else 0f
        if (target == simpleFade.value) {
            onMotion(false, target == 0f)
            return@LaunchedEffect
        }
        onMotion(true,false)
        if (reduceMotion) {
            simpleFade.snapTo(target)
        } else {
            simpleFade.animateTo(
                targetValue = target,
                animationSpec = tween(
                    durationMillis = CatchDetailTransitionTimings.FALLBACK_FADE_MS,
                    easing = FastOutSlowInEasing,
                ),
            )
        }
        androidx.compose.runtime.withFrameNanos { }
        onMotion(false,target==0f)
    }

    val pose = if (layeredFlipReady) FishFilmMotion.flipFromLocalT(localT.value) else null
    val caustics = remember(context, layeredFlipReady) {
        if (layeredFlipReady && master == null) FishFilmCausticsTexture.get(context) else null
    }
    val renderSimpleBside = !layeredFlipReady && canFlip && simpleFade.value >= 0.5f
    val showBLabel = pose?.showBLabel ?: (showBside && canFlip)
    val effectiveMetaAlpha = metaAlpha
    val effectiveBtnAlpha = metaAlpha

    // Notify parent once real A-side photo pixels are actually drawn (never while suppressed).
    var reportedFirstFrameFor by remember(record.id, imageUrl) { mutableStateOf(false) }
    val landing = LocalLanding.current?.takeIf { it.matches(owner,record.id,record.imageUrl,false,null) }
    LaunchedEffect(landing,showBside) { if (showBside) landing?.cancelled = true }
    var aPhotoLoaded by remember(record.id, imageUrl) { mutableStateOf(false) }

    Column(
        modifier = Modifier
            .fillMaxWidth()
            .graphicsLayer { alpha = fallbackFadeAlpha.coerceIn(0f, 1f) },
    ) {
                val heroFlipRunning = if (layeredFlipReady) {
                    localT.isRunning || (localT.value > 2f && localT.value < FishFilmMotion.FLIP_LOCAL_MS - 1f)
                } else {
                    simpleFade.isRunning
                }
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(heroHeight)
                        .then(com.yujian.ai.ui.screens.LocalArchivePhotoModifier.current(record))
                        .onGloballyPositioned { coords ->
                            val pos = coords.positionInRoot()
                            onTargetPhotoRectChanged?.invoke(
                                Rect(
                                    left = pos.x,
                                    top = pos.y,
                                    right = pos.x + coords.size.width,
                                    bottom = pos.y + coords.size.height,
                                ),
                                cornerPx,
                            )
                        }
                        .clip(heroShape)
                        // Both the shared bitmap and the planned crop use Canvas. Label the
                        // visible A face here, without announcing its hidden copy behind B.
                        .then(when {
                            layeredFlipReady && showBside -> Modifier.semantics {
                                contentDescription = "${metadata.speciesName} 鱼获记忆"
                            }
                            !suppressPhoto && !showBside && !renderSimpleBside && !heroFlipRunning &&
                                (original != null || (aPhotoLoaded && reportedFirstFrameFor)) -> Modifier.semantics {
                                    contentDescription = "${metadata.speciesName} 鱼获照片"
                                }
                            else -> Modifier
                        })
                        .pondUnderlay(pond)
                        .pageMatte(master, viewportWidthPx, viewportHeightPx, { displayPlan }, {
                            if (layeredFlipReady) localT.value else if (renderSimpleBside) 620f else 0f
                        }, pond)
                        .then(if (onDismissInput != null) Modifier.clickable(onClick = onDismissInput) else if (canFlip && onOpenOriginal != null) {
                            Modifier.realmGestures(!suppressPhoto, showBside, onFlip, onOpenOriginal, pond)
                        } else Modifier.clickable(
                            enabled = (!showBside && !heroFlipRunning && onOpenOriginal != null) || (showBside && canFlip),
                            onClick = {
                                if (!showBside && !heroFlipRunning && onOpenOriginal != null) {
                                    onOpenOriginal()
                                } else if (showBside && canFlip) {
                                    onFlip()
                                }
                            },
                        )),
                ) {
            if (layeredFlipReady && pose != null && (master != null || verifiedRec != null) && cleanRealmBitmap != null && cutoutBitmap != null) {
                fun androidx.compose.ui.graphics.drawscope.DrawScope.paintWater() {
                    if (master != null) {
                        val plan = master.spec.card(size.width,size.height,cornerPx)
                        if(pond?.water(drawContext.canvas.nativeCanvas,size.width,size.height)!=true)
                                master.cardBackdrop(drawContext.canvas.nativeCanvas,plan,size.width,size.height)
                        return
                    }
                    val cw = cleanRealmBitmap.width.toFloat()
                    val ch = cleanRealmBitmap.height.toFloat()
                    val (srcOffset, srcSize) = if (cleanRealmCrop != null &&
                        cleanRealmCrop.width > 0.01f && cleanRealmCrop.height > 0.01f
                    ) {
                        val resolved = SharedShutterAnchor.resolveCropPixels(
                            left = cleanRealmCrop.left,
                            top = cleanRealmCrop.top,
                            right = cleanRealmCrop.right,
                            bottom = cleanRealmCrop.bottom,
                            bitmapWidth = cleanRealmBitmap.width,
                            bitmapHeight = cleanRealmBitmap.height,
                        )
                        val sx = resolved.left.roundToInt().coerceIn(0, (cleanRealmBitmap.width - 1).coerceAtLeast(0))
                        val sy = resolved.top.roundToInt().coerceIn(0, (cleanRealmBitmap.height - 1).coerceAtLeast(0))
                        val sw = resolved.width.roundToInt().coerceIn(1, (cleanRealmBitmap.width - sx).coerceAtLeast(1))
                        val sh = resolved.height.roundToInt().coerceIn(1, (cleanRealmBitmap.height - sy).coerceAtLeast(1))
                        IntOffset(sx, sy) to IntSize(sw, sh)
                    } else {
                        // Aspect-preserving cover crop centered slightly high to preserve upper light.
                        val targetAspect = size.width / size.height.coerceAtLeast(1f)
                        val srcAspect = cw / ch.coerceAtLeast(1f)
                        val (sw, sh) = if (srcAspect > targetAspect) {
                            (ch * targetAspect).roundToInt().coerceIn(1, cleanRealmBitmap.width) to cleanRealmBitmap.height
                        } else {
                            cleanRealmBitmap.width to (cw / targetAspect).roundToInt().coerceIn(1, cleanRealmBitmap.height)
                        }
                        val sx = ((cleanRealmBitmap.width - sw) * 0.5f).roundToInt().coerceAtLeast(0)
                        val sy = ((cleanRealmBitmap.height - sh) * 0.35f).roundToInt().coerceAtLeast(0)
                        IntOffset(sx, sy) to IntSize(sw, sh)
                    }
                    drawImage(
                        image = cleanRealmBitmap,
                        srcOffset = srcOffset,
                        srcSize = srcSize,
                        dstOffset = IntOffset.Zero,
                        dstSize = IntSize(size.width.roundToInt().coerceAtLeast(1), size.height.roundToInt().coerceAtLeast(1)),
                    )
                }
                if (pose.localT > 0.5f) {
                    Canvas(Modifier.fillMaxSize()
                        .graphicsLayer { alpha = if (suppressPhoto) 0f else 1f }
                        .testTag("detail_realm_backdrop")) { paintWater() }
                }

                // The photograph dissolves inside the turning wing. Keep its water face
                // visible beyond the side-on instant while the real fish stays upright.
                if (pose.localT < FishFilmMotion.FLIP_LOCAL_MS) {
                    val punchOutFish = pose.localT > 2f
                    Box(
                        modifier = Modifier
                            .fillMaxSize()
                            .graphicsLayer {
                                alpha = if (suppressPhoto) 0f else 1f
                                shape = RoundedCornerShape(heroCornerDp * (1f + .409f * pose.seam))
                                clip = true
                                rotationY = pose.wingAngleYDeg
                                rotationZ = pose.wingAngleZDeg
                                scaleX = pose.wingScale
                                scaleY = pose.wingScale
                                translationX = pose.wingShiftUnit * density.density
                                cameraDistance = 720f * density.density
                            }
                            .drawWithContent {
                                if (pose.localT > 0.5f) paintWater()
                                drawContent()
                                if (!PageMatte.enabled && pose.seam > 0f) {
                                    drawRect(Color.White, alpha = .16f * pose.seam)
                                    drawRoundRect(Color.White, alpha = .90f * pose.seam,
                                        cornerRadius = androidx.compose.ui.geometry.CornerRadius(cornerPx*(1f+.409f*pose.seam)),
                                        style = androidx.compose.ui.graphics.drawscope.Stroke(1.5.dp.toPx()))
                                }
                            }
                            .graphicsLayer {
                                alpha = pose.oldRoomAlpha
                                compositingStrategy = CompositingStrategy.Offscreen
                            }
                            .drawWithContent {
                                drawContent()
                                if (punchOutFish) {
                                    val start = origin(size.width,size.height) ?: return@drawWithContent
                                    val cutL = start.left
                                    val cutT = start.top
                                    val cutW = start.width.coerceAtLeast(1f)
                                    val cutH = start.height.coerceAtLeast(1f)
                                    drawImage(
                                        image = cutoutBitmap,
                                        srcOffset = IntOffset.Zero,
                                        srcSize = IntSize(cutoutBitmap.width, cutoutBitmap.height),
                                        dstOffset = IntOffset(cutL.roundToInt(), cutT.roundToInt()),
                                        dstSize = IntSize(cutW.roundToInt(), cutH.roundToInt()),
                                        blendMode = BlendMode.DstOut,
                                    )
                                }
                                if (!suppressPhoto && aPhotoLoaded && !reportedFirstFrameFor) {
                                    reportedFirstFrameFor = true
                                    onFirstPhotoDrawn?.invoke()
                                    onFirstPhotoDrawnWithVersion?.invoke(record.imageUrl)
                                }
                            },
                    ) {
                        if (original != null) {
                            Canvas(Modifier.fillMaxSize()) {
                                val activeDisplay = displayPlan?.takeIf {
                                    abs(it.heroRect.width - size.width) < 1.5f &&
                                        abs(it.heroRect.height - size.height) < 1.5f
                                }
                                val targetPose = if (activeDisplay != null) {
                                    PhotoEndpoint.fromPlan(Rect(Offset.Zero, size), cornerPx, activeDisplay)
                                } else {
                                    PhotoEndpoint.detail(
                                        Rect(Offset.Zero, size),
                                        original.width.toFloat() / original.height,
                                        cornerPx,
                                        master?.spec,
                                    )
                                }
                                val (blendBand, protection) = resolveDetailFusionInputs(
                                    heroWidthPx = size.width,
                                    heroHeightPx = size.height,
                                    imageDrawRectHeroPx = targetPose.image,
                                )
                                var painted = false
                                if (!PageMatte.enabled && !enableForegroundWaterMembrane && pose.localT <= 2f && !showBside) {
                                    HeroEdgeBlendBand.drawWithBottomFade(
                                        canvas = drawContext.canvas.nativeCanvas,
                                        width = size.width,
                                        height = size.height,
                                        band = blendBand,
                                        protection = protection,
                                    ) {
                                        painted = drawSharedSource(original, targetPose)
                                    }
                                } else {
                                    painted = drawSharedSource(original, targetPose)
                                }
                                if (painted && !suppressPhoto) onFirstPhotoDrawnWithVersion?.invoke(record.imageUrl)
                            }
                        } else RemoteImage(
                            url = imageUrl,
                            authToken = accessToken,
                            modifier = Modifier
                                .fillMaxSize()
                                .heroBottomEdgeBlend(
                                    enabled = !PageMatte.enabled && !enableForegroundWaterMembrane && pose.localT <= 2f && !showBside,
                                ) { w, h ->
                                    resolveDetailFusionInputs(
                                        heroWidthPx = w,
                                        heroHeightPx = h,
                                        imageDrawRectHeroPx = resolveRemoteHeroImageRect(w, h),
                                    )
                                },
                            contentDescription = null,
                            contentScale = ContentScale.Crop,
                            smartFishPhoto = false,
                            fishPhotoSourceVersion = record.id,
                            customDisplayPlan = displayPlan,
                            customHeroSolver = { w, h, imgW, imgH ->
                                com.yujian.ai.ui.recognition.v3.PhotoDisplayPlanner.solve(
                                    com.yujian.ai.ui.recognition.v3.PhotoDisplayRequest(
                                        photoIdentity = record.id,
                                        uprightWidthPx = imgW,
                                        uprightHeightPx = imgH,
                                        exifOrientation = exifOrientation,
                                        stage = com.yujian.ai.ui.recognition.v3.PhotoDisplayStage.DETAIL_A,
                                        availableWidthPx = w,
                                        maxAvailableHeightPx = h,
                                        minHeroHeightPx = h,
                                        protectedSubject = protectedSubject.takeIf { it.isTrusted }
                                            ?: com.yujian.ai.ui.recognition.v3.PhotoDisplayPlanner.protectedSubjectFromSpec(master?.spec),
                                    ),
                                )
                            },
                            onIntrinsicSize = { iw, ih ->
                                if (iw > 0 && ih > 0) remoteDecodedDims = iw to ih
                                onIntrinsicSize?.invoke(iw, ih)
                            },
                            onLoadResult = { loaded ->
                                aPhotoLoaded = loaded
                            },
                            placeholder = { FishPhotoErrorPlaceholder() },
                        )
                    }
                }

                // Layer 2 & 3 (Top): warm radial sun fan + upright real fish cutout + contact shadow + caustics.
                if (pose.localT > 2f) {
                    val liftPx = 22f * density.density * pose.lift
                    Canvas(
                        modifier = Modifier
                            .fillMaxSize()
                            .graphicsLayer { alpha = if (suppressPhoto) 0f else 1f }
                            .testTag("detail_fish_cutout_layer"),
                    ) {
                        val start = origin(size.width,size.height) ?: return@Canvas
                        if (master != null) {
                            val frontPlan = displayPlan?.takeIf {
                                abs(it.heroRect.width - size.width) < 1.5f &&
                                    abs(it.heroRect.height - size.height) < 1.5f
                            }?.toRealmPlan(master.spec) ?: master.spec.immersed(size.width, size.height)
                            master.flip(
                                drawContext.canvas.nativeCanvas,
                                size.width,
                                size.height,
                                cornerPx,
                                pose.localT,
                                frontPlan, pond?.active==true,
                            )
                            return@Canvas
                        }
                        val vertically = requireNotNull(verifiedRec).isVerticalFish
                        val b = pose.floatProgress
                        val factor = if(vertically) .92f+.09f*pose.lift else .89f+.043f*pose.lift
                        val targetScale = minOf(size.width/start.width, size.height/start.height)*factor
                        val scale = 1+(targetScale-1)*b
                        val drawW = (start.width*scale).coerceIn(1f,size.width)
                        val drawH = (start.height*scale).coerceIn(1f,size.height)
                        val cx = (start.center.x+(size.width*.5f-start.center.x)*b).coerceIn(drawW/2,size.width-drawW/2)
                        val goal = size.height * if(vertically) .448f else .462f
                        val cy = (start.center.y+(goal-start.center.y)*b-liftPx).coerceIn(drawH/2,size.height-drawH/2)
                        val drawLeft = cx-drawW/2
                        val drawTop = cy-drawH/2

                        // Warm radial sun fan behind lifting fish.
                        if (pose.lift > 0.01f || pose.localT >= FishFilmMotion.FLIP_SIDE_SWITCH_LOCAL_T) {
                            val fanAlpha = (0.45f * pose.lift + 0.18f * (pose.localT / FishFilmMotion.FLIP_LOCAL_MS)).coerceIn(0f, 0.65f)
                            drawCircle(
                                brush = Brush.radialGradient(
                                    colorStops = arrayOf(
                                        0f to Color(0xFFFFF7D1).copy(alpha = fanAlpha),
                                        0.52f to Color(0xFF9DF0EE).copy(alpha = fanAlpha * 0.42f),
                                        1f to Color.Transparent,
                                    ),
                                    center = Offset(cx, cy),
                                    radius = maxOf(drawW, drawH) * 0.92f,
                                ),
                                center = Offset(cx, cy),
                                radius = maxOf(drawW, drawH) * 0.92f,
                            )
                        }

                        // Soft contact shadow directly underneath lifting fish.
                        if (pose.lift > 0.02f) {
                            drawOval(
                                color = Color(0xFF06232D).copy(alpha = 0.24f * pose.lift),
                                topLeft = Offset(cx - drawW * 0.36f, drawTop + drawH + liftPx * 0.35f - drawH * 0.06f),
                                size = androidx.compose.ui.geometry.Size(drawW * 0.72f, (drawH * 0.12f).coerceAtLeast(8f)),
                            )
                        }

                        // Upright real fish cutout (NEVER flips horizontally or vertically!).
                        drawImage(
                            image = cutoutBitmap,
                            srcOffset = IntOffset.Zero,
                            srcSize = IntSize(cutoutBitmap.width, cutoutBitmap.height),
                            dstOffset = IntOffset(drawLeft.roundToInt(), drawTop.roundToInt()),
                            dstSize = IntSize(drawW.roundToInt(), drawH.roundToInt()),
                        )

                        // Subtle caustics shimmer during mid-flip across fish silhouette.
                        val pathBytes = verification.pathBytes
                        if (pose.filmLight > 0.01f && pathBytes != null && caustics != null) {
                            val bounds = sourceBounds ?: return@Canvas
                            val sx = drawW/(bounds.width()+.008f)
                            val sy = drawH/(bounds.height()+.008f)
                            val fishPath = android.graphics.Path(silhouette ?: return@Canvas)
                            fishPath.transform(android.graphics.Matrix().apply {
                                setScale(sx,sy)
                                postTranslate(drawLeft-(bounds.left-.004f)*sx,drawTop-(bounds.top-.004f)*sy)
                            })
                            drawIntoCanvas { canvas ->
                                FishFilmRenderer.drawFallbackFilm(
                                    canvas = canvas.nativeCanvas,
                                    maskPath = fishPath,
                                    caustics = caustics,
                                    widthPx = size.width,
                                    heightPx = size.height,
                                    centerX = cx,
                                    centerY = cy,
                                    isVertical = vertically,
                                    strength = pose.filmLight * 0.65f,
                                    phase = pose.filmPhase,
                                    direction = if (showBside) 1 else -1,
                                )
                            }
                        }
                    }
                    LaunchedEffect(showBside, pose.localT >= FishFilmMotion.FLIP_LOCAL_MS * 0.9f) {
                        if (showBside && pose.localT >= FishFilmMotion.FLIP_LOCAL_MS * 0.9f) {
                            onBsideLoadResult(true)
                        }
                    }
                }
            } else {
                // Static A/B fallback (clean fade swap; no fake 3D flip/lift/synthetic realm).
                val displayedUrl = if (renderSimpleBside) bsideUrl else imageUrl
                val mediaMode = FishRecordHeroMediaPolicy.mode(renderSimpleBside)
                val simpleMediaAlpha = if (renderSimpleBside) {
                    ((simpleFade.value - 0.5f) * 2f).coerceIn(0f, 1f)
                } else {
                    (1f - simpleFade.value * 2f).coerceIn(0f, 1f)
                }
                Box(
                    modifier = Modifier
                        .fillMaxSize()
                        .graphicsLayer {
                            alpha = (if (suppressPhoto) 0f else 1f) * simpleMediaAlpha
                        }
                        .drawWithContent {
                            drawContent()
                            if (!suppressPhoto && !renderSimpleBside && aPhotoLoaded && !reportedFirstFrameFor) {
                                reportedFirstFrameFor = true
                                onFirstPhotoDrawn?.invoke()
                                onFirstPhotoDrawnWithVersion?.invoke(record.imageUrl)
                            }
                        },
                ) {
                    if (!renderSimpleBside && original != null) {
                        Canvas(Modifier.fillMaxSize()) {
                            val activeDisplay = displayPlan?.takeIf {
                                abs(it.heroRect.width - size.width) < 1.5f &&
                                    abs(it.heroRect.height - size.height) < 1.5f
                            }
                            val targetPose = if (activeDisplay != null) {
                                PhotoEndpoint.fromPlan(Rect(Offset.Zero, size), cornerPx, activeDisplay)
                            } else {
                                PhotoEndpoint.detail(
                                    Rect(Offset.Zero, size),
                                    original.width.toFloat() / original.height,
                                    cornerPx,
                                    master?.spec,
                                )
                            }
                            val (blendBand, protection) = resolveDetailFusionInputs(
                                heroWidthPx = size.width,
                                heroHeightPx = size.height,
                                imageDrawRectHeroPx = targetPose.image,
                            )
                            var painted = false
                            if (!PageMatte.enabled && !enableForegroundWaterMembrane && !heroFlipRunning && !showBside) {
                                HeroEdgeBlendBand.drawWithBottomFade(
                                    canvas = drawContext.canvas.nativeCanvas,
                                    width = size.width,
                                    height = size.height,
                                    band = blendBand,
                                    protection = protection,
                                ) {
                                    painted = drawSharedSource(original, targetPose)
                                }
                            } else {
                                painted = drawSharedSource(original, targetPose)
                            }
                            if (painted && !suppressPhoto) onFirstPhotoDrawnWithVersion?.invoke(record.imageUrl)
                        }
                    } else RemoteImage(
                        url = displayedUrl,
                        authToken = accessToken,
                        modifier = Modifier
                            .fillMaxSize()
                            .heroBottomEdgeBlend(
                                enabled = !PageMatte.enabled && !enableForegroundWaterMembrane && !renderSimpleBside && !heroFlipRunning && !showBside,
                            ) { w, h ->
                                resolveDetailFusionInputs(
                                    heroWidthPx = w,
                                    heroHeightPx = h,
                                    imageDrawRectHeroPx = resolveRemoteHeroImageRect(w, h),
                                )
                            },
                        contentDescription = if (renderSimpleBside) "${metadata.speciesName} 鱼获记忆" else null,
                        contentScale = if (renderSimpleBside && mediaMode == FishRecordHeroImageMode.EVIDENCE_FIT) {
                            ContentScale.Fit
                        } else {
                            ContentScale.Crop
                        },
                        preserveEvidenceWithFitBackdrop = renderSimpleBside && mediaMode == FishRecordHeroImageMode.EVIDENCE_FIT,
                        trimVerifiedLetterbox = renderSimpleBside && !RealmMaster.enabled && mediaMode == FishRecordHeroImageMode.EVIDENCE_FIT,
                        smartFishPhoto = false,
                        fishPhotoSourceVersion = record.id,
                        customDisplayPlan = if (!renderSimpleBside) displayPlan else null,
                        customHeroSolver = if (!renderSimpleBside) {
                            { w, h, imgW, imgH ->
                                com.yujian.ai.ui.recognition.v3.PhotoDisplayPlanner.solve(
                                    com.yujian.ai.ui.recognition.v3.PhotoDisplayRequest(
                                        photoIdentity = record.id,
                                        uprightWidthPx = imgW,
                                        uprightHeightPx = imgH,
                                        exifOrientation = exifOrientation,
                                        stage = com.yujian.ai.ui.recognition.v3.PhotoDisplayStage.DETAIL_A,
                                        availableWidthPx = w,
                                        maxAvailableHeightPx = h,
                                        minHeroHeightPx = h,
                                        protectedSubject = protectedSubject.takeIf { it.isTrusted }
                                            ?: com.yujian.ai.ui.recognition.v3.PhotoDisplayPlanner.protectedSubjectFromSpec(master?.spec),
                                    ),
                                )
                            }
                        } else null,
                        reloadToken = if (renderSimpleBside) bsideReloadToken else 0,
                        onIntrinsicSize = if (!renderSimpleBside) {
                            { iw, ih ->
                                if (iw > 0 && ih > 0) remoteDecodedDims = iw to ih
                                onIntrinsicSize?.invoke(iw, ih)
                            }
                        } else null,
                        onLoadResult = { loaded ->
                            if (renderSimpleBside) {
                                onBsideLoadResult(loaded)
                            } else {
                                aPhotoLoaded = loaded
                            }
                        },
                        placeholder = { FishPhotoErrorPlaceholder() },
                    )
                }
            }

            // R25.4 P0-01: Detail Hero uses the unified static root backdrop without an independent
            // dynamic water membrane over the photo/content seam.
            if (!suppressPhoto && enableForegroundWaterMembrane) {
                Canvas(Modifier.fillMaxSize().testTag("detail_water_foreground")) {
                    val _waterPlatesToken = platesVersion
                    val w = size.width
                    val h = size.height
                    val t = if (layeredFlipReady) localT.value else 0f
                    val phase = if (landing != null && !landing.cancelled && !reduceMotion) {
                        (1f - landing.elapsed / 540f).coerceIn(0f, 1f)
                    } else 0f
                    val activeFace = when {
                        !layeredFlipReady -> if (renderSimpleBside) WaterFace.BACK else WaterFace.FRONT
                        t <= 2f -> WaterFace.FRONT
                        t >= FishFilmMotion.FLIP_LOCAL_MS - 1f -> WaterFace.BACK
                        else -> WaterFace.TURNING
                    }
                    val baseFrontPlan = master?.let { m ->
                        displayPlan?.takeIf {
                            abs(it.heroRect.width - w) < 1.5f && abs(it.heroRect.height - h) < 1.5f
                        }?.toRealmPlan(m.spec) ?: m.spec.immersed(w, h)
                    }
                    val activePlan = master?.let { m ->
                        val front = requireNotNull(baseFrontPlan)
                        when {
                            !layeredFlipReady -> front
                            t <= 2f -> front
                            t >= FishFilmMotion.FLIP_LOCAL_MS - 1f -> if(pond?.active==true) front else m.spec.card(w, h, cornerPx)
                            else -> m.spec.flip(w, h, t, cornerPx, front,pond?.active==true)
                        }
                    }
                    val localFrame = (waterFrame?.let { wf -> wf.forHeroLocalOverlay() }
                        ?: WaterFrame.heroSeamFrame(
                            page = WaterPage.DETAIL,
                            face = activeFace,
                            viewportWidthPx = w,
                            viewportHeightPx = maxOf(h, w * WaterTextureAnchor.DESIGN_ASPECT_H_OVER_W),
                            heroRectRootPx = Rect(0f, 0f, w, h),
                            liftProgress = 1f,
                            wavePhase = phase,
                            opacity = 1f,
                            masterReady = master != null && activePlan != null,
                            ownerKey = "detail_hero",
                        )).copy(
                            face = activeFace,
                            wavePhase = phase,
                            masterReady = master != null && activePlan != null && _waterPlatesToken >= 0,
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

        if (!separateMetadata) FishRecordMetadata(record, heroWidthDp, effectiveMetaAlpha, onEdit, onQuickEdit = onQuickEdit)
    }
}

@Composable
internal fun FishRecordMetadata(record: RemoteCatch, heroWidthDp: Int, effectiveMetaAlpha: Float, onEdit: () -> Unit,
    editor: RecordEditor? = null,
    onQuickEdit: (CatchEditTarget) -> Unit = { onEdit() },
) {
    val metadata = FishRecordDetailPresentation.heroMetadata(record)
    Column(Modifier.fillMaxWidth().alpha(effectiveMetaAlpha).padding(horizontal=24.dp)) {
        Row(Modifier.fillMaxWidth(),verticalAlignment=Alignment.CenterVertically) {
            Box(Modifier.weight(1f)) {
                InkSpeciesTitle(
                    text=metadata.speciesName,
                    height=42.dp,
                    maxWidthDp=(heroWidthDp-140).coerceAtLeast(100).toFloat(),
                )
            }
            HeroEditPill(onClick={ onQuickEdit(CatchEditTarget.SPECIES) },onMedia=false)
        }
        @Composable fun metricCell(value: String?, title: String, m: Modifier, target: CatchEditTarget) {
            Column(
                m.minimumInteractiveComponentSize()
                    .heightIn(min = 56.dp)
                    .clip(RoundedCornerShape(8.dp))
                    .clickable(role = Role.Button, onClickLabel = "编辑$title") { onQuickEdit(target) }
                    .padding(vertical = 8.dp),
                verticalArrangement = Arrangement.spacedBy(2.dp),
            ) {
                val display = when {
                editor == null -> value
                target == CatchEditTarget.LENGTH -> editor.length.takeIf { it.isNotBlank() }?.plus(" cm")
                else -> editor.weight.takeIf { it.isNotBlank() }?.plus(" kg")
            }
            // Keep the unit in the same measured run as the numeric value, including live edits.
            val text = display ?: com.yujian.ai.ui.recognition.v3.ResultSurfaceInfoPolicy.PLACEHOLDER_EMPTY
            val measurer = androidx.compose.ui.text.rememberTextMeasurer()
            val base = androidx.compose.material3.LocalTextStyle.current.copy(
                fontStyle = androidx.compose.ui.text.font.FontStyle.Italic,
                fontWeight = FontWeight.Bold,
                fontSize = if (display != null) 24.sp else 16.sp,
            )
            val width = measurer.measure(text, style = base, softWrap = false).size.width
            val room = with(androidx.compose.ui.platform.LocalDensity.current) {
                (((heroWidthDp - 49f) / 2f - 12f).dp.toPx())
            }
            val fit = com.yujian.ai.ui.recognition.v3.FlowR2VisualClearance.fit(room, width.toFloat())
            Text(text, style = base.copy(fontSize = base.fontSize * fit),
                color = if (display == null) Color(0xFF54787C) else Color(0xFF064950),
                maxLines = 1, softWrap = false)
                Text(title, color = Color(0xFF375D61), fontSize = 12.sp, maxLines = 1)
            }
        }
        @Composable fun labelTopCell(value: String?, title: String, m: Modifier, target: CatchEditTarget, testTag: String, maxLines: Int = 2) {
            Column(
                m.minimumInteractiveComponentSize()
                    .heightIn(min = 56.dp)
                    .clip(RoundedCornerShape(8.dp))
                    .clickable(role = Role.Button, onClickLabel = "编辑$title") { onQuickEdit(target) }
                    .padding(vertical = 10.dp)
                    .testTag(testTag),
                verticalArrangement = Arrangement.spacedBy(3.dp),
            ) {
                Text(title, color = Color(0xFF375D61), fontSize = 12.sp, maxLines = 1)
                Text(
                    value?.takeIf(String::isNotBlank)
                        ?: com.yujian.ai.ui.recognition.v3.ResultSurfaceInfoPolicy.PLACEHOLDER_EMPTY,
                    color = if (value.isNullOrBlank()) Color(0xFF54787C) else Color(0xFF064950),
                    fontSize = 14.sp,
                    fontWeight = if (value.isNullOrBlank()) FontWeight.Medium else FontWeight.SemiBold,
                    maxLines = maxLines,
                    overflow = TextOverflow.Ellipsis,
                )
            }
        }
        fun number(x: Float?, unit: String): String? = x?.takeIf { it.isFinite() && it > 0f }?.let {
            "%.3f".format(java.util.Locale.US, it).trimEnd('0').trimEnd('.') + " " + unit
        }
        Row(
            Modifier.fillMaxWidth().height(androidx.compose.foundation.layout.IntrinsicSize.Min),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            metricCell(
                number(record.lengthCm, "cm"),
                "鱼体长度",
                Modifier.weight(1f).padding(end = 12.dp),
                CatchEditTarget.LENGTH,
            )
            Box(Modifier.width(1.dp).fillMaxHeight().padding(vertical = 10.dp).background(Color(0x24227877)))
            metricCell(
                number(record.weightKg, "kg"),
                "鱼体重量",
                Modifier.weight(1f).padding(start = 12.dp),
                CatchEditTarget.WEIGHT,
            )
        }
        editor?.pad?.invoke()
        Box(Modifier.fillMaxWidth().height(1.dp).background(Color(0x24227877)))
        Row(
            Modifier.fillMaxWidth().height(androidx.compose.foundation.layout.IntrinsicSize.Min),
            verticalAlignment = Alignment.Top,
        ) {
            labelTopCell(
                metadata.location,
                com.yujian.ai.ui.recognition.v3.ResultSurfaceInfoPolicy.LABEL_LOCATION,
                Modifier.weight(1f).padding(end = 12.dp),
                CatchEditTarget.LOCATION,
                testTag = "detail_location_cell",
                maxLines = 2,
            )
            Box(Modifier.width(1.dp).fillMaxHeight().padding(vertical = 10.dp).background(Color(0x24227877)))
            labelTopCell(
                FishRecordEditTime.presentation(record.capturedAt)?.let {
                    if (editor == null) it.dateTime else it.dateTime + "\n" + it.timeZoneLabel
                } ?: FishRecordDetailPresentation.capturedAt(record),
                com.yujian.ai.ui.recognition.v3.ResultSurfaceInfoPolicy.LABEL_TIME,
                Modifier.weight(1f).padding(start = 12.dp),
                CatchEditTarget.TIME,
                testTag = "detail_time_cell",
                maxLines = 3,
            )
        }
    }
}

@Composable
internal fun HeroFlipPill(
    label: String,
    contentDescription: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val pillShape = RoundedCornerShape(999.dp)
    Box(
        modifier = modifier
            .minimumInteractiveComponentSize()
            .heightIn(min = 48.dp)
            .clip(pillShape)
            .clickable(
                interactionSource = remember { MutableInteractionSource() },
                indication = ripple(color = Color.White),
                role = Role.Button,
                onClick = onClick,
            )
            .semantics { this.contentDescription = contentDescription }
            .testTag("detail_flip_button"),
        contentAlignment = Alignment.Center,
    ) {
        Row(
            modifier = Modifier
                .background(Color(0x6B081B24), pillShape)
                .border(1.dp, Color.White.copy(alpha = 0.44f), pillShape)
                .padding(horizontal = 12.dp, vertical = 6.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(4.dp),
        ) {
            Text(
                text = label,
                style = YuJianTypography.caption.copy(
                    fontSize = 13.sp,
                    lineHeight = 18.sp,
                    fontWeight = FontWeight.Medium,
                    color = Color.White,
                ),
                maxLines = 1,
            )
            Icon(
                imageVector = Icons.Rounded.Flip,
                contentDescription = null,
                tint = Color.White,
                modifier = Modifier.size(15.dp),
            )
        }
    }
}

@Composable
private fun HeroEditPill(
    onClick: () -> Unit,
    onMedia: Boolean,
) {
    val pillShape = RoundedCornerShape(999.dp)
    val bgColor = if (onMedia) Color(0x6B081B24) else YuJianColors.DeepLakeBlue.copy(alpha = 0.10f)
    val borderColor = if (onMedia) Color.White.copy(alpha = 0.42f) else YuJianColors.DeepLakeBlue.copy(alpha = 0.25f)
    val fgColor = if (onMedia) Color.White else YuJianColors.DeepLakeBlue
    Box(
        modifier = Modifier
            .minimumInteractiveComponentSize()
            .heightIn(min = 48.dp)
            .clip(pillShape)
            .clickable(
                interactionSource = remember { MutableInteractionSource() },
                indication = ripple(color = fgColor),
                role = Role.Button,
                onClick = onClick,
            )
            .semantics { contentDescription = "修改鱼种" }
            .testTag("detail_species_button"),
        contentAlignment = Alignment.Center,
    ) {
        Row(
            modifier = Modifier
                .background(bgColor, pillShape)
                .border(1.dp, borderColor, pillShape)
                .padding(horizontal = 12.dp, vertical = 6.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text(
                text = "修改鱼种",
                style = YuJianTypography.caption.copy(
                    fontSize = 13.sp,
                    lineHeight = 18.sp,
                    fontWeight = FontWeight.Medium,
                    color = fgColor,
                ),
                maxLines = 1,
            )
            Spacer(Modifier.width(2.dp))
            Icon(
                imageVector = Icons.AutoMirrored.Rounded.KeyboardArrowRight,
                contentDescription = null,
                tint = fgColor,
                modifier = Modifier.size(16.dp),
            )
        }
    }
}

@Composable
private fun HeroOriginalPhotoPill(
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val pillShape = RoundedCornerShape(999.dp)
    Box(
        modifier = modifier
            .minimumInteractiveComponentSize()
            .heightIn(min = 48.dp)
            .clip(pillShape)
            .clickable(
                interactionSource = remember { MutableInteractionSource() },
                indication = ripple(color = Color.White),
                role = Role.Button,
                onClickLabel = "全屏查看原照",
                onClick = onClick,
            )
            .semantics { contentDescription = "全屏查看原照" }
            .testTag("detail_open_original_photo_button"),
        contentAlignment = Alignment.Center,
    ) {
        Row(
            modifier = Modifier
                .background(Color(0x6B081B24), pillShape)
                .border(1.dp, Color.White.copy(alpha = 0.44f), pillShape)
                .padding(horizontal = 10.dp, vertical = 6.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(4.dp),
        ) {
            Icon(
                imageVector = Icons.Rounded.OpenInFull,
                contentDescription = null,
                tint = Color.White,
                modifier = Modifier.size(14.dp),
            )
            Text(
                text = "原照",
                style = YuJianTypography.caption.copy(
                    fontSize = 12.sp,
                    lineHeight = 16.sp,
                    fontWeight = FontWeight.Medium,
                    color = Color.White,
                ),
                maxLines = 1,
            )
        }
    }
}
