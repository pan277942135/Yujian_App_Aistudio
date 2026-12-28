package com.yujian.ai.ui.screens

import com.yujian.ai.ui.feedback.*
import android.graphics.Bitmap
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.CubicBezierEasing
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.asPaddingValues
import androidx.compose.foundation.layout.calculateEndPadding
import androidx.compose.foundation.layout.calculateStartPadding
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.FilterQuality
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.positionInWindow
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.zIndex
import com.yujian.ai.catches.RemoteCatch
import com.yujian.ai.knowledge.FishGuideItem
import com.yujian.ai.knowledge.FishKnowledgeDetail
import com.yujian.ai.knowledge.toFallbackDetail
import com.yujian.ai.ui.designsystem.components.YuJianBackCenterTitleTopBar
import com.yujian.ai.ui.designsystem.components.YuJianBackTitleTopBar
import com.yujian.ai.ui.designsystem.components.YuJianPrimaryButton
import com.yujian.ai.ui.designsystem.components.YuJianTextAction
import com.yujian.ai.ui.designsystem.components.YuJianTextActionRole
import com.yujian.ai.ui.designsystem.spacing.YuJianSpacing
import com.yujian.ai.ui.designsystem.typography.YuJianTypography
import com.yujian.ai.ui.fishguide.FishGuideBackground
import com.yujian.ai.ui.fishguide.FishGuideCtaButton
import com.yujian.ai.ui.fishguide.FishGuideDetailLayout
import com.yujian.ai.ui.fishguide.FishGuideImageRequest
import com.yujian.ai.ui.fishguide.FishGuideImageVariant
import com.yujian.ai.ui.fishguide.FishGuideKnowledgeCardPresentation
import com.yujian.ai.ui.fishguide.FishGuideR2Tokens
import com.yujian.ai.ui.fishguide.FishGuideTransitionCoordinator
import com.yujian.ai.ui.fishguide.FishGuideTransitionPhase
import com.yujian.ai.ui.fishguide.detailActiveIndex
import com.yujian.ai.ui.fishguide.detailReleaseTarget
import com.yujian.ai.ui.fishguide.detailTapFromX
import com.yujian.ai.ui.fishguide.DetailIntent
import com.yujian.ai.ui.fishguide.PosterStage
import com.yujian.ai.ui.fishguide.posterStage
import com.yujian.ai.ui.fishguide.evaluateDetailCardTransform
import com.yujian.ai.ui.fishguide.evaluateDetailThumbTransform
import com.yujian.ai.ui.fishguide.rememberFishGuideImage
import com.yujian.ai.ui.fishguide.resolveFishGuideDetailLayout
import com.yujian.ai.ui.fishguide.savedRecordsForSpecies
import com.yujian.ai.ui.fishguide.toKnowledgeCardPresentations
import kotlin.math.abs
import kotlin.math.hypot

private val DetailTitleColor = Color(0xFF073F42)
private val DetailSecondaryColor = Color(0xFF225B5D)
private val DetailThumbFocusBorder = Color(0xFF00494A)
private val DetailCardPlaceholderBg = Color(0xFFDCECEB)
private val DetailShadowColor = Color(0x3D042D30)

private val DetailTopTitleStyle = TextStyle(
    fontWeight = FontWeight.Bold,
    fontSize = 21.sp,
    lineHeight = 30.sp,
    color = DetailTitleColor,
)

private val FrozenEase = CubicBezierEasing(
    FishGuideR2Tokens.EASE_X1,
    FishGuideR2Tokens.EASE_Y1,
    FishGuideR2Tokens.EASE_X2,
    FishGuideR2Tokens.EASE_Y2,
)

@Composable
fun FishSpeciesDetailScreen(
    detail: FishKnowledgeDetail?,
    fallback: FishGuideItem?,
    savedCatches: List<RemoteCatch>,
    loading: Boolean,
    offlinePreview: Boolean,
    error: String?,
    resolveAssetUrl: (String?) -> String?,
    resolveCatchImageUrl: (String?) -> String?,
    onRetry: () -> Unit,
    onBack: () -> Unit,
    onRecordCatch: () -> Unit,
    onOpenCatch: (String) -> Unit,
    onOpenSpeciesCatches: (String) -> Unit,
    savedCatchesResolved: Boolean = true,
    transitionCoordinator: FishGuideTransitionCoordinator? = null,
) {
    val content = detail?.takeIf {
        it.species.status.equals("ACTIVE", ignoreCase = true) &&
            (fallback == null || it.species.id.equals(fallback.id, ignoreCase = true))
    }
        ?: fallback?.takeIf { it.catalogStatus.equals("ACTIVE", ignoreCase = true) }?.toFallbackDetail()

    val phase = transitionCoordinator?.phase
    val inFlight = phase == FishGuideTransitionPhase.ENTERING || phase == FishGuideTransitionPhase.RETURNING
    var leaving by remember { mutableStateOf(false) }
    if (phase == FishGuideTransitionPhase.RETURNING) {
        androidx.compose.runtime.SideEffect { leaving = true }
    }
    if (leaving && !inFlight) return
    FishGuideBackground(showBackdrop = !inFlight) {
        if (content == null) {
            SpeciesDetailUnavailable(
                loading = loading,
                onRetry = onRetry,
                onBack = onBack,
            )
            return@FishGuideBackground
        }

        SpeciesDetailContent(
            detail = content,
            savedCatches = savedCatches,
            savedCatchesResolved = savedCatchesResolved,
            loading = loading,
            offlinePreview = offlinePreview,
            metadataFailed = error != null,
            resolveAssetUrl = resolveAssetUrl,
            onRetry = onRetry,
            onBack = onBack,
            onRecordCatch = onRecordCatch,
            onOpenSpeciesCatches = onOpenSpeciesCatches,
            transitionCoordinator = transitionCoordinator,
        )
    }
}

@Composable
private fun SpeciesDetailContent(
    detail: FishKnowledgeDetail,
    savedCatches: List<RemoteCatch>,
    savedCatchesResolved: Boolean,
    loading: Boolean,
    offlinePreview: Boolean,
    metadataFailed: Boolean,
    resolveAssetUrl: (String?) -> String?,
    onRetry: () -> Unit,
    onBack: () -> Unit,
    onRecordCatch: () -> Unit,
    onOpenSpeciesCatches: (String) -> Unit,
    transitionCoordinator: FishGuideTransitionCoordinator?,
) {
    val species = detail.species
    val guideIdentity = remember(species.id, species.nameCn, species.status) {
        FishGuideItem(
            id = species.id,
            nameCn = species.nameCn,
            aliases = species.aliases,
            category = species.category,
            summary = species.summary,
            coverImage = species.coverImage,
            catalogStatus = species.status,
        )
    }
    val records = remember(guideIdentity, savedCatches) { savedRecordsForSpecies(guideIdentity, savedCatches) }
    val cards = remember(detail, resolveAssetUrl) { detail.toKnowledgeCardPresentations(resolveAssetUrl) }
    val reduceMotion = rememberFishGuideReduceMotion()
    val safeInsets = WindowInsets.safeDrawing.asPaddingValues()
    val layoutDirection = LocalLayoutDirection.current
    val density = LocalDensity.current

    // Restore settled role across detail <-> archive round trips; reset to HERO for a new species.
    val initialRoleIndex = remember(species.id) {
        val savedRole = transitionCoordinator?.savedSettledRole(species.id) ?: "HERO"
        cards.indexOfFirst { it.type == savedRole }.takeIf { it >= 0 } ?: 0
    }
    var savedPageIndex by rememberSaveable(species.id) { mutableIntStateOf(initialRoleIndex) }
    var progressX by remember(species.id) { mutableFloatStateOf(savedPageIndex.toFloat()) }
    val intent = remember(species.id) { DetailIntent() }
    var request by remember(species.id) { mutableStateOf<PageRequest?>(null) }
    val returning = transitionCoordinator?.phase == FishGuideTransitionPhase.RETURNING
    val activeFlight = transitionCoordinator?.origin?.speciesId == species.id &&
        (returning || transitionCoordinator.phase == FishGuideTransitionPhase.ENTERING)
    val flightP = if (activeFlight) transitionCoordinator!!.tracks.card else 1f
    val secondaryAlpha = if (activeFlight) transitionCoordinator!!.tracks.secondary else 1f
    val owner = androidx.lifecycle.compose.LocalLifecycleOwner.current
    fun interrupt() {
        intent.begin()
        request = null
    }
    androidx.compose.runtime.DisposableEffect(owner, species.id) {
        val observer = androidx.lifecycle.LifecycleEventObserver { _, event ->
            if (event == androidx.lifecycle.Lifecycle.Event.ON_PAUSE) {
                interrupt()
                progressX = savedPageIndex.toFloat()
            }
        }
        owner.lifecycle.addObserver(observer)
        onDispose {
            owner.lifecycle.removeObserver(observer)
            intent.begin()
        }
    }
    fun animateToX(target: Float, durationMs: Int) {
        if (transitionCoordinator?.locked == true || !owner.lifecycle.currentState.isAtLeast(androidx.lifecycle.Lifecycle.State.STARTED)) return
        request = PageRequest(intent.begin(), target, durationMs)
    }
    val secondaryOffsetY = with(density) { (28f * (1f - secondaryAlpha)).dp.toPx() }

    val subtitleText = remember(species.category, records.size, savedCatchesResolved) {
        val categoryPart = species.category.trim().takeIf(String::isNotEmpty)
        val statusPart = when {
            !savedCatchesResolved -> null
            records.isNotEmpty() -> "${records.size}次记录"
            else -> "未点亮"
        }
        listOfNotNull(categoryPart, statusPart).joinToString(" · ")
    }

    // Per-slot retry nonces so retrying one poster does not reload sibling slots.
    val slotRetryNonces = remember(species.id) { androidx.compose.runtime.mutableStateMapOf<String, Int>() }

    BoxWithConstraints(
        modifier = Modifier
            .fillMaxSize()
            .padding(
                start = safeInsets.calculateStartPadding(layoutDirection),
                end = safeInsets.calculateEndPadding(layoutDirection),
                bottom = safeInsets.calculateBottomPadding(),
            ),
    ) {
        val layout = resolveFishGuideDetailLayout(
            availableWidthDp = maxWidth.value,
            availableHeightDp = maxHeight.value - safeInsets.calculateTopPadding().value,
            fontScale = density.fontScale,
        )

        // One poster request per verified slot. The thumbnail keeps its own sampled size.
        val posters = cards.map { card ->
            androidx.compose.runtime.key(species.id, card.type, card.imageCacheIdentity) {
                rememberFishGuideImage(
                    FishGuideImageRequest(
                        url = card.imageUrl,
                        cacheIdentity = card.imageCacheIdentity,
                        variant = FishGuideImageVariant.DETAIL_POSTER,
                        targetWidthPx = with(density) { layout.mainWidthDp.dp.roundToPx() }.coerceAtLeast(128),
                        targetHeightPx = with(density) { layout.mainHeightDp.dp.roundToPx() }.coerceAtLeast(128),
                        reloadNonce = slotRetryNonces[card.type] ?: 0,
                    ),
                )
            }
        }
        val stages = cards.mapIndexed { i, card ->
            val image = posters[i]
            posterStage(card.available, loading, metadataFailed, image.bitmap?.isRecycled == false, image.failed)
        }
        val pending = request
        val target = pending?.let { detailActiveIndex(it.x) }
        val stage = target?.let { stages[it] }
        LaunchedEffect(pending, stage, target?.let { cards[it].imageCacheIdentity }, returning) {
            if (pending == null || stage == null || returning || !intent.canSettle(pending.token, stage)) return@LaunchedEffect
            if (!reduceMotion) {
                Animatable(progressX).animateTo(pending.x, tween(pending.duration, easing = FrozenEase)) {
                    if (intent.canSettle(pending.token, stage)) progressX = value
                }
            }
            if (intent.canSettle(pending.token, stage)) {
                savedPageIndex = detailActiveIndex(pending.x)
                progressX = savedPageIndex.toFloat()
                transitionCoordinator?.saveSettledRole(species.id, cards[savedPageIndex].type)
                request = null
            }
        }
        val previewIndex = detailActiveIndex(progressX, cards.size)
        val waiting = when {
            returning -> null
            stage == PosterStage.Loading -> target
            previewIndex != savedPageIndex && stages[previewIndex] == PosterStage.Loading -> previewIndex
            else -> null
        }
        val activeIndex = if (waiting != null || returning) savedPageIndex else previewIndex
        val activeCard = cards[activeIndex]
        // Keep one continuous x for both layouts. Pin the last readable poster over a pending slot.
        val layoutX = if (returning) savedPageIndex.toFloat() else progressX
        val contentModifier = Modifier
            .fillMaxSize()
            .then(if (layout.needsVerticalScroll) Modifier.verticalScroll(rememberScrollState()) else Modifier)

        Column(
            modifier = contentModifier,
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            YuJianBackCenterTitleTopBar(
                title = species.nameCn,
                onBack = onBack,
                titleStyle = DetailTopTitleStyle,
                modifier = Modifier.graphicsLayer { alpha = secondaryAlpha }
                    .fillMaxWidth()
                    .padding(horizontal = YuJianSpacing.xs),
            )

            // Subtitle (category · N次记录 / 未点亮)
            if (subtitleText.isNotBlank()) {
                Text(
                    text = subtitleText,
                    color = DetailSecondaryColor,
                    fontSize = 15.sp,
                    fontWeight = FontWeight.Normal,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    textAlign = TextAlign.Center,
                    modifier = Modifier
                        .padding(horizontal = 24.dp, vertical = 2.dp)
                        .graphicsLayer {
                            alpha = secondaryAlpha
                            translationY = secondaryOffsetY
                        },
                )
            }

            if ((offlinePreview || metadataFailed) && !loading) {
                val scene = if (offlinePreview) 150 else 151
                YuJianTextAction(
                    text = rfTitle(scene) + " · " + rfAction(scene),
                    onClick = onRetry,
                    role = YuJianTextActionRole.NORMAL,
                    showChevron = true,
                    modifier = Modifier.padding(top = 2.dp),
                )
            }

            Spacer(Modifier.weight(1f, fill = !layout.needsVerticalScroll))

            // Main 5-card continuous carousel
            val mainDragPx = FishGuideR2Tokens.DETAIL_DRAG * layout.scale * density.density
            val latestProgressX by rememberUpdatedState(progressX)
            var mainTargetWindowRect by remember { mutableStateOf<Rect?>(null) }

            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .height((layout.mainHeightDp + 16f).dp)
                    .testTag("fish_detail_carousel")
                    .pointerInput(species.id, mainDragPx) {
                        val slop = FishGuideR2Tokens.TAP_SLOP_REF * layout.scale * density.density
                        awaitEachGesture {
                            val down = awaitFirstDown(requireUnconsumed = false)
                            if (transitionCoordinator?.locked == true) return@awaitEachGesture
                            interrupt()
                            val pointerId = down.id
                            val startPos = down.position
                            val startX = latestProgressX
                            var moved = false
                            var canceled = false

                            while (true) {
                                val event = awaitPointerEvent()
                                val change = event.changes.firstOrNull { it.id == pointerId }
                                if (change == null || !change.pressed) {
                                    canceled = change == null || change.isConsumed
                                    break
                                }
                                val dx = change.position.x - startPos.x
                                val dy = change.position.y - startPos.y
                                if (!moved && hypot(dx, dy) >= slop && abs(dx) >= abs(dy) * 0.7f) {
                                    moved = true
                                }
                                if (moved) {
                                    change.consume()
                                    progressX = startX - dx / mainDragPx
                                }
                            }
                            if (moved) {
                                val goal = detailReleaseTarget(startX, progressX, canceled)
                                animateToX(goal, FishGuideR2Tokens.DETAIL_RELEASE_MS)
                            } else if (request == null && progressX != savedPageIndex.toFloat()) {
                                // A tap can interrupt settling before a drag passes the slop.
                                animateToX(detailReleaseTarget(startX, progressX, canceled = true), FishGuideR2Tokens.DETAIL_RELEASE_MS)
                            }
                        }
                    },
                contentAlignment = Alignment.Center,
            ) {
                cards.forEachIndexed { index, card ->
                    val tf = evaluateDetailCardTransform(index, layoutX, layout.scale, cards.size)
                    val pinned = waiting != null && index == savedPageIndex
                    val isCenterFlightCard = activeFlight && index == activeIndex
                    val originRect = transitionCoordinator?.origin?.rectInWindow
                    val flightOffsetX: Float
                    val flightOffsetY: Float
                    val flightScale: Float
                    val flightRot: Float
                    val flightAlpha: Float

                    if (isCenterFlightCard && originRect != null && !originRect.isEmpty && mainTargetWindowRect != null) {
                        val targetRect = mainTargetWindowRect!!
                        val startDx = originRect.center.x - targetRect.center.x
                        val startDy = originRect.center.y - targetRect.center.y
                        val startScale = (originRect.width / targetRect.width.coerceAtLeast(1f)).coerceIn(0.22f, 1f)
                        val startRot = transitionCoordinator?.origin?.rotationDeg ?: 8f
                        flightOffsetX = startDx * (1f - flightP)
                        flightOffsetY = startDy * (1f - flightP)
                        flightScale = startScale + (1f - startScale) * flightP
                        flightRot = startRot * (1f - flightP)
                        flightAlpha = 1f
                    } else if (activeFlight && index != activeIndex) {
                        flightOffsetX = 0f
                        flightOffsetY = secondaryOffsetY
                        flightScale = 1f
                        flightRot = 0f
                        flightAlpha = secondaryAlpha
                    } else {
                        flightOffsetX = 0f
                        flightOffsetY = 0f
                        flightScale = 1f
                        flightRot = 0f
                        flightAlpha = 1f
                    }

                    val isAdjacent = index != activeIndex
                    val isHeroSameSpecies = activeFlight && !returning && flightP < 1f && index == 0 &&
                        transitionCoordinator?.origin?.speciesId == species.id
                    val fallbackThumbBitmap = if (isHeroSameSpecies) transitionCoordinator?.origin?.bitmap else null

                    Box(
                        modifier = Modifier
                            .width(layout.mainWidthDp.dp)
                            .height(layout.mainHeightDp.dp)
                            .zIndex(if (pinned) 20f else tf.zIndex)
                            .then(
                                if (index == activeIndex) {
                                    Modifier.onGloballyPositioned { coords ->
                                        val p = coords.positionInWindow()
                                        val s = coords.size
                                        val rect = Rect(p.x, p.y, p.x + s.width, p.y + s.height)
                                        mainTargetWindowRect = rect
                                        transitionCoordinator?.detailTargetRect = rect
                                    }
                                } else Modifier,
                            )
                            .graphicsLayer {
                                translationX = if (pinned) 0f else with(density) { tf.translationX.dp.toPx() } + flightOffsetX
                                translationY = flightOffsetY
                                rotationZ = if (pinned) 0f else tf.rotationDeg + flightRot
                                scaleX = if (pinned) 1f else tf.scale * flightScale
                                scaleY = scaleX
                                alpha = if (pinned) 1f else (tf.alpha * flightAlpha).coerceIn(0f, 1f)
                            }
                            .then(
                                if (isAdjacent) {
                                    Modifier.clickable(
                                        interactionSource = remember { MutableInteractionSource() },
                                        indication = null,
                                        role = Role.Button,
                                    ) {
                                        val goal = detailTapFromX(latestProgressX, index)
                                        animateToX(goal, FishGuideR2Tokens.DETAIL_TAP_MS)
                                    }
                                } else Modifier,
                            )
                            .testTag("fish_detail_${card.type}")
                            .semantics {
                                contentDescription = "${displaySlotTitle(card)}，${species.nameCn}"
                                stateDescription = "第 ${index + 1} 张，共 ${cards.size} 张${if (index == activeIndex) "，当前选中" else ""}"
                            },
                    ) {
                        DetailPosterCard(
                            card = card,
                            layout = layout,
                            fallbackBitmap = fallbackThumbBitmap,
                            poster = posters[index].bitmap?.takeUnless { it.isRecycled },
                            stage = stages[index],
                            reduceMotion = reduceMotion,
                            onRetryDetail = onRetry,
                            onRetrySlot = {
                                slotRetryNonces[card.type] = (slotRetryNonces[card.type] ?: 0) + 1
                            },
                            modifier = Modifier.fillMaxSize(),
                        )
                    }
                }
            }

            // External title & counter (frozen: HERO slot external title = "鱼种概览")
            Column(
                modifier = Modifier
                    .padding(top = (if (layout.needsVerticalScroll) 8 else 14).dp)
                    .graphicsLayer {
                        alpha = secondaryAlpha
                        translationY = secondaryOffsetY
                    },
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(4.dp),
            ) {
                Text(
                    text = displaySlotTitle(activeCard),
                    color = DetailTitleColor,
                    fontSize = 21.sp,
                    fontWeight = FontWeight.Bold,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    textAlign = TextAlign.Center,
                    modifier = Modifier.testTag("fish_detail_caption"),
                )
                Text(
                    text = if (waiting == null) activeCard.pageLabel else
                        "${cards[previewIndex].pageLabel} · 正在加载${displaySlotTitle(cards[waiting])}",
                    color = DetailSecondaryColor,
                    fontSize = 15.sp,
                    fontWeight = FontWeight.Normal,
                    textAlign = TextAlign.Center,
                    modifier = Modifier.testTag("fish_detail_counter"),
                )
            }

            // Fan thumbnail strip (60×71 scaled; order 4,5,1,2,3 at page 0; continuous sync with main carousel)
            val thumbDragPx = FishGuideR2Tokens.DETAIL_THUMB_DRAG * layout.scale * density.density
            Box(
                modifier = Modifier
                    .widthIn(max = layout.contentMaxWidthDp.dp)
                    .fillMaxWidth()
                    .height((layout.thumbHeightDp + 30f).dp)
                    .padding(top = 6.dp)
                    .graphicsLayer {
                        alpha = secondaryAlpha
                        translationY = secondaryOffsetY
                    }
                    .testTag("fish_detail_fan")
                    .pointerInput(species.id, thumbDragPx) {
                        val slop = FishGuideR2Tokens.TAP_SLOP_REF * layout.scale * density.density
                        awaitEachGesture {
                            val down = awaitFirstDown(requireUnconsumed = false)
                            if (transitionCoordinator?.locked == true) return@awaitEachGesture
                            interrupt()
                            val pointerId = down.id
                            val startPos = down.position
                            val startX = latestProgressX
                            var moved = false
                            var canceled = false

                            while (true) {
                                val event = awaitPointerEvent()
                                val change = event.changes.firstOrNull { it.id == pointerId }
                                if (change == null || !change.pressed) {
                                    canceled = change == null || change.isConsumed
                                    break
                                }
                                val dx = change.position.x - startPos.x
                                if (!moved && abs(dx) >= slop) {
                                    moved = true
                                }
                                if (moved) {
                                    change.consume()
                                    progressX = startX - dx / thumbDragPx
                                }
                            }
                            if (moved) {
                                val goal = detailReleaseTarget(startX, progressX, canceled)
                                animateToX(goal, FishGuideR2Tokens.DETAIL_RELEASE_MS)
                            } else if (request == null && progressX != savedPageIndex.toFloat()) {
                                // A tap can interrupt settling before a drag passes the slop.
                                animateToX(detailReleaseTarget(startX, progressX, canceled = true), FishGuideR2Tokens.DETAIL_RELEASE_MS)
                            }
                        }
                    },
                contentAlignment = Alignment.Center,
            ) {
                cards.forEachIndexed { index, card ->
                    val tf = evaluateDetailThumbTransform(index, layoutX, layout.scale, cards.size)
                    Box(
                        modifier = Modifier
                            .size(layout.thumbWidthDp.dp, layout.thumbHeightDp.dp)
                            .zIndex(tf.zIndex)
                            .graphicsLayer {
                                translationX = with(density) { tf.translationX.dp.toPx() }
                                translationY = with(density) { tf.translationY.dp.toPx() }
                                rotationZ = tf.rotationDeg
                                scaleX = tf.scale
                                scaleY = tf.scale
                                alpha = tf.alpha
                            }
                            .clickable(
                                interactionSource = remember { MutableInteractionSource() },
                                indication = null,
                                role = Role.Button,
                            ) {
                                if (index != savedPageIndex || request != null || progressX != index.toFloat()) {
                                    val goal = detailTapFromX(latestProgressX, index)
                                    animateToX(goal, FishGuideR2Tokens.DETAIL_TAP_MS)
                                }
                            }
                            .testTag("fish_thumb_${card.type}")
                            .semantics {
                                contentDescription = "${displaySlotTitle(card)}缩略图，第${index + 1}张"
                                stateDescription = if (tf.isActive) "当前选中" else "未选中"
                            },
                    ) {
                        DetailFanThumbCard(
                            card = card,
                            layout = layout,
                            isActive = tf.isActive,
                            reloadNonce = slotRetryNonces[card.type] ?: 0,
                            modifier = Modifier.fillMaxSize(),
                        )
                    }
                }
            }

            Spacer(Modifier.weight(1f, fill = !layout.needsVerticalScroll))

            // Single bottom deep-teal pill CTA (stabilized while saved catch state is loading).
            val ctaText = when {
                !savedCatchesResolved -> "同步记录中…"
                records.isNotEmpty() -> "我的${species.nameCn}"
                else -> "去记录鱼获"
            }
            FishGuideCtaButton(
                text = ctaText,
                widthDp = layout.ctaWidthDp.dp,
                heightDp = layout.ctaHeightDp.dp,
                enabled = savedCatchesResolved && !activeFlight,
                showArrow = savedCatchesResolved,
                onClick = {
                    if (records.isNotEmpty()) {
                        onOpenSpeciesCatches(species.id)
                    } else {
                        onRecordCatch()
                    }
                },
                modifier = Modifier
                    .padding(bottom = (if (layout.needsVerticalScroll) 20 else 28).dp)
                    .graphicsLayer { alpha = secondaryAlpha; translationY = secondaryOffsetY }
                    .testTag("fish_detail_cta"),
            )
        }
    }
}

private fun displaySlotTitle(card: FishGuideKnowledgeCardPresentation): String =
    if (card.type == "HERO") "鱼种概览" else card.label

private data class PageRequest(val token: Long, val x: Float, val duration: Int)

@Composable
private fun DetailPosterCard(
    card: FishGuideKnowledgeCardPresentation,
    layout: FishGuideDetailLayout,
    fallbackBitmap: Bitmap?,
    poster: Bitmap?,
    stage: PosterStage,
    reduceMotion: Boolean,
    onRetryDetail: () -> Unit,
    onRetrySlot: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val shape = RoundedCornerShape(layout.mainCornerDp.dp)
    val borderW = (FishGuideR2Tokens.DETAIL_MAIN_BORDER * layout.scale).dp

    Box(
        modifier = modifier
            .shadow(
                elevation = (10f * layout.scale).dp,
                shape = shape,
                ambientColor = DetailShadowColor,
                spotColor = DetailShadowColor,
            )
            .clip(shape)
            .background(DetailCardPlaceholderBg)
            .border(borderW, Color.White.copy(alpha = 0.90f), shape),
        contentAlignment = Alignment.Center,
    ) {
        val cover = fallbackBitmap?.takeUnless { it.isRecycled }
        val posterAlpha by androidx.compose.animation.core.animateFloatAsState(
            if (poster != null) 1f else 0f, tween(if (reduceMotion) 0 else 140), label = "posterReveal",
        )
        if (cover != null && posterAlpha < 1f) {
            Image(cover.asImageBitmap(), null, Modifier.fillMaxSize(), contentScale = ContentScale.Fit)
        }
        when {
            poster != null -> Image(
                bitmap = poster.asImageBitmap(),
                contentDescription = "${displaySlotTitle(card)}知识卡",
                contentScale = ContentScale.Fit,
                filterQuality = FilterQuality.High,
                modifier = Modifier.fillMaxSize().graphicsLayer { alpha = posterAlpha },
            )
            cover != null -> Unit
            stage == PosterStage.MetadataError -> DetailSlotPlaceholder(rfTitle(156), true, onRetryDetail)
            stage == PosterStage.Missing -> DetailSlotPlaceholder(rfTitle(155), false) {}
            stage == PosterStage.Failed -> DetailSlotPlaceholder(rfTitle(154), true, onRetrySlot)
            else -> DetailSlotPlaceholder("正在加载知识卡图片", false) {}
        }
    }
}

@Composable
private fun DetailFanThumbCard(
    card: FishGuideKnowledgeCardPresentation,
    layout: FishGuideDetailLayout,
    isActive: Boolean,
    reloadNonce: Int,
    modifier: Modifier = Modifier,
) {
    val density = LocalDensity.current
    val reqW = remember(layout.thumbWidthDp, density) { with(density) { layout.thumbWidthDp.dp.roundToPx() }.coerceAtLeast(64) }
    val reqH = remember(layout.thumbHeightDp, density) { with(density) { layout.thumbHeightDp.dp.roundToPx() }.coerceAtLeast(64) }
    val request = remember(card.imageUrl, card.imageCacheIdentity, reqW, reqH, reloadNonce) {
        FishGuideImageRequest(
            url = card.imageUrl,
            cacheIdentity = card.imageCacheIdentity,
            variant = FishGuideImageVariant.DETAIL_THUMB,
            targetWidthPx = reqW,
            targetHeightPx = reqH,
            reloadNonce = reloadNonce,
        )
    }
    val imageState = rememberFishGuideImage(request)
    val outerCorner = (10f * layout.scale).dp
    val outerShape = RoundedCornerShape(outerCorner)
    val innerShape = RoundedCornerShape((outerCorner - 2.dp).coerceAtLeast(4.dp))

    Box(
        modifier = modifier
            .shadow(
                elevation = (if (isActive) 6f else 3f).dp,
                shape = outerShape,
                ambientColor = DetailShadowColor,
                spotColor = DetailShadowColor,
            )
            .clip(outerShape)
            .background(DetailCardPlaceholderBg)
            .then(
                if (isActive) {
                    Modifier
                        .border(2.dp, DetailThumbFocusBorder, outerShape)
                        .padding(2.dp)
                        .border(1.dp, Color.White.copy(alpha = 0.94f), innerShape)
                } else {
                    Modifier.border(1.2.dp, Color.White.copy(alpha = 0.9f), outerShape)
                },
            ),
        contentAlignment = Alignment.Center,
    ) {
        val bmp = imageState.bitmap
        val imgMod = if (isActive) Modifier.fillMaxSize().clip(innerShape) else Modifier.fillMaxSize().clip(outerShape)
        if (bmp != null && !bmp.isRecycled) {
            Image(
                bitmap = bmp.asImageBitmap(),
                contentDescription = null,
                contentScale = ContentScale.Fit,
                filterQuality = FilterQuality.Medium,
                modifier = imgMod,
            )
        } else {
            Text(
                text = displaySlotTitle(card).take(2),
                color = DetailSecondaryColor.copy(alpha = 0.72f),
                fontSize = (11f * layout.scale).coerceIn(10f, 13f).sp,
                fontWeight = FontWeight.Medium,
                maxLines = 1,
                textAlign = TextAlign.Center,
            )
        }
    }
}

@Composable
private fun DetailSlotPlaceholder(
    text: String,
    showRetry: Boolean,
    onRetry: () -> Unit,
) {
    Column(
        modifier = Modifier
            .fillMaxSize()
            .padding(24.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.Center,
    ) {
        Text(
            text = text,
            color = DetailSecondaryColor,
            fontSize = 14.sp,
            fontWeight = FontWeight.Medium,
            textAlign = TextAlign.Center,
        )
        if (showRetry) {
            YuJianTextAction(
                text = "重试",
                onClick = onRetry,
                role = YuJianTextActionRole.STRONG,
                showChevron = true,
                modifier = Modifier.padding(top = 12.dp),
            )
        }
    }
}

private fun detailUnavailableCopy(status: String): String = when (status.uppercase()) {
    "DRAFT", "PENDING" -> "知识卡尚未发布"
    "ARCHIVED" -> "当前知识卡版本已归档"
    "SPECIES_MISMATCH", "ROLE_MISMATCH" -> "知识卡资产信息不匹配"
    "INVALID_URL", "URL_UNRESOLVED_OR_DUPLICATE" -> "知识卡图片地址无效"
    "MISSING_VERSION", "MISSING_STATUS" -> "知识卡版本信息缺失"
    else -> "知识卡图片暂不可用"
}

@Composable
private fun SpeciesDetailUnavailable(
    loading: Boolean,
    onRetry: () -> Unit,
    onBack: () -> Unit,
) {
    val safeInsets = WindowInsets.safeDrawing.asPaddingValues()
    val layoutDirection = LocalLayoutDirection.current
    val safeStart = safeInsets.calculateStartPadding(layoutDirection)
    val safeEnd = safeInsets.calculateEndPadding(layoutDirection)
    Column(
        Modifier
            .fillMaxSize()
            .padding(bottom = safeInsets.calculateBottomPadding()),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        YuJianBackTitleTopBar(
            title = "鱼种详情",
            onBack = onBack,
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = YuJianSpacing.xs),
        )
        if (loading) {
            Column(
                modifier = Modifier
                    .widthIn(max = 360.dp)
                    .fillMaxWidth()
                    .padding(start = safeStart + 24.dp, end = safeEnd + 24.dp, top = 28.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(18.dp),
            ) {
                Box(Modifier.fillMaxWidth(0.45f).height(20.dp).background(Color.White.copy(alpha = 0.35f), RoundedCornerShape(8.dp)))
                Box(Modifier.fillMaxWidth().height(340.dp).background(Color.White.copy(alpha = 0.42f), RoundedCornerShape(23.dp)))
                Box(Modifier.width(232.dp).height(54.dp).background(Color(0x55096161), RoundedCornerShape(27.dp)))
            }
        } else {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(start = safeStart + YuJianSpacing.lg, end = safeEnd + YuJianSpacing.lg, top = 56.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                Text(
                    text = rfTitle(156),
                    style = YuJianTypography.sectionTitle,
                    textAlign = TextAlign.Center,
                )
                Text(
                    text = "检查网络后重试",
                    style = YuJianTypography.caption,
                    textAlign = TextAlign.Center,
                )
                YuJianPrimaryButton(
                    text = "重试",
                    onClick = onRetry,
                    modifier = Modifier.padding(top = 6.dp),
                    leadingIcon = { Icon(Icons.Rounded.Refresh, contentDescription = null, modifier = Modifier.size(17.dp)) },
                )
            }
        }
    }
}
