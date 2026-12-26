package com.yujian.ai.ui.fishguide

import android.graphics.Bitmap
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.tween
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.positionInWindow
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.CustomAccessibilityAction
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.customActions
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.zIndex
import kotlinx.coroutines.launch
import kotlin.math.PI
import kotlin.math.atan2
import kotlin.math.hypot

private val RingFocusTitleColor = Color(0xFF083D40)
private val RingFocusSubtitleColor = Color(0xFF336265)

/**
 * Frozen R2 15-slot circular photo ring.
 * - Handles N = 1, 2, 3..15, and N > 15 (rolling 15-slot window, zero truncation).
 * - Exact unfold stagger (1080ms + 32ms*i, focus center 770ms delay / 420ms reveal) played once.
 * - Exact inverse-rotated rounded-rect hit-testing so single-tapping any visible card opens it.
 * - Exact drag atan2 rotation, EMA velocity, 135ms projection clamped ±65°, 380ms cubic-out snap.
 * - Accessible previous/next/enter custom semantics for TalkBack.
 */
@Composable
fun FishGuideRingView(
    items: List<FishGuidePresentationItem>,
    layout: FishGuideRingLayout,
    initialAngleDeg: Float,
    selectedSpeciesId: String?,
    pendingReturnSpeciesId: String?,
    playUnfold: Boolean,
    reduceMotion: Boolean,
    transitionCoordinator: FishGuideTransitionCoordinator,
    onUnfoldFinished: () -> Unit,
    onAngleChanged: (Float) -> Unit,
    onFocusChanged: (FishGuidePresentationItem) -> Unit,
    onCardTap: (FishGuidePresentationItem, FishGuideFlightOrigin) -> Unit,
    onFocusedOriginChanged: ((FishGuideFlightOrigin?) -> Unit)? = null,
    modifier: Modifier = Modifier,
) {
    if (items.isEmpty()) return
    val context = LocalContext.current
    val imageLoader = remember(context) { FishGuideImageLoader.get(context) }
    val density = LocalDensity.current
    val scope = rememberCoroutineScope()

    val itemIds = remember(items) { items.map { it.id } }
    var angleDeg by remember(itemIds) { mutableFloatStateOf(initialAngleDeg) }
    var snapJob by remember { mutableStateOf<kotlinx.coroutines.Job?>(null) }
    val animAngle = remember(itemIds) { Animatable(initialAngleDeg) }
    var containerWindowOffset by remember { mutableStateOf(Offset.Zero) }

    // Cache tiny thumb Bitmaps by speciesId for instant single-object flight handoff.
    val thumbBitmaps = remember(itemIds) { mutableStateMapOf<String, Bitmap?>() }

    // Unfold clock (single monotonic frame clock; runs once per fresh Fish Guide visit).
    var unfoldElapsedMs by remember(itemIds) {
        mutableFloatStateOf(if (playUnfold && !reduceMotion) 0f else ringUnfoldTotalMs(items.size.coerceAtMost(15)).toFloat())
    }
    var unfoldActive by remember(itemIds) { mutableStateOf(playUnfold && !reduceMotion) }

    LaunchedEffect(playUnfold, reduceMotion, itemIds) {
        if (!playUnfold || reduceMotion) {
            unfoldElapsedMs = ringUnfoldTotalMs(items.size.coerceAtMost(15)).toFloat()
            unfoldActive = false
            return@LaunchedEffect
        }
        unfoldActive = true
        val totalMs = ringUnfoldTotalMs(items.size.coerceAtMost(15)).toFloat()
        var startNanos = -1L
        while (unfoldActive) {
            val now = withFrameNanos { it }
            if (startNanos < 0L) startNanos = now
            val elapsed = ((now - startNanos) / 1_000_000f).coerceAtLeast(0f)
            unfoldElapsedMs = elapsed
            if (elapsed >= totalMs) {
                unfoldElapsedMs = totalMs
                unfoldActive = false
                onUnfoldFinished()
                break
            }
        }
    }

    // Ensure selected species stays valid if list refreshed / species removed / returning from detail.
    LaunchedEffect(itemIds, pendingReturnSpeciesId) {
        val targetId = pendingReturnSpeciesId ?: selectedSpeciesId
        if (!targetId.isNullOrBlank()) {
            val idx = items.indexOfFirst { it.id == targetId }
            if (idx >= 0) {
                val targetAngle = computeReturnAngleForSpecies(angleDeg, idx, items.size)
                if (pendingReturnSpeciesId != null) {
                    transitionCoordinator.pendingReturnSpeciesId = null
                    snapJob?.cancel()
                    if (reduceMotion) {
                        angleDeg = targetAngle
                        onAngleChanged(targetAngle)
                    } else {
                        snapJob = scope.launch {
                            val from = angleDeg
                            animAngle.snapTo(from)
                            animAngle.animateTo(
                                targetValue = targetAngle,
                                animationSpec = tween(
                                    durationMillis = FishGuideR2Tokens.SNAP_DURATION_MS,
                                    easing = { easeOutCubic(it) },
                                ),
                            ) {
                                angleDeg = value
                                onAngleChanged(value)
                            }
                        }
                    }
                }
            }
        }
    }

    val currentItems by rememberUpdatedState(items)
    val currentReduceMotion by rememberUpdatedState(reduceMotion)
    val currentOnFocusChanged by rememberUpdatedState(onFocusChanged)
    val currentOnAngleChanged by rememberUpdatedState(onAngleChanged)
    val currentOnCardTap by rememberUpdatedState(onCardTap)
    val currentOnUnfoldFinished by rememberUpdatedState(onUnfoldFinished)

    val windowSlots = buildRingWindow(angleDeg, items.size)
    val focusedSlot = windowSlots.firstOrNull { it.isFocused } ?: windowSlots.first()
    val focusedItem = items[focusedSlot.speciesIndex]

    LaunchedEffect(focusedItem.id) {
        currentOnFocusChanged(focusedItem)
    }
    val currentOnFocusedOriginChanged by rememberUpdatedState(onFocusedOriginChanged)

    // Bounded edge prefetch: when N > 15, prefetch only the 1 adjacent card on each outer edge.
    LaunchedEffect(focusedSlot.logicalStep, itemIds) {
        if (items.size <= FishGuideR2Tokens.RING_CAPACITY) return@LaunchedEffect
        val reqPxW = with(density) { layout.cardWidthDp.dp.roundToPx() }.coerceAtLeast(64)
        val reqPxH = with(density) { layout.cardHeightDp.dp.roundToPx() }.coerceAtLeast(64)
        listOf(focusedSlot.logicalStep - 8, focusedSlot.logicalStep + 8).forEach { step ->
            val item = items[floorMod(step, items.size)]
            if (!item.imageUrl.isNullOrBlank()) {
                imageLoader.prefetch(
                    FishGuideImageRequest(
                        url = item.imageUrl,
                        cacheIdentity = item.imageCacheIdentity,
                        variant = FishGuideImageVariant.RING_THUMB,
                        targetWidthPx = reqPxW,
                        targetHeightPx = reqPxH,
                    ),
                )
            }
        }
    }

    val diameterPx = with(density) { layout.ringDiameterDp.dp.toPx() }
    val cardWPx = with(density) { layout.cardWidthDp.dp.toPx() }
    val cardHPx = with(density) { layout.cardHeightDp.dp.toPx() }
    val cornerPx = with(density) { layout.cardCornerDp.dp.toPx() }
    val centerX = diameterPx * 0.5f
    val centerY = diameterPx * 0.5f

    // Build exact per-card placements for BOTH rendering and inverse-rotated hit testing.
    val placements = windowSlots.map { slot ->
        val unfold = evaluateRingUnfold(
            visualSlotIndex = slot.visualSlotIndex,
            slotOrbitDeg = slot.orbitBaseDeg,
            elapsedMs = unfoldElapsedMs,
            isFocused = slot.isFocused,
            reduceMotion = reduceMotion,
        )
        val effectiveOrbit = angleDeg + unfold.orbitDeg
        val effectiveRadiusPx = with(density) { (unfold.radiusRef * layout.scale).dp.toPx() }
        val (ox, oy) = ringPolarOffset(effectiveOrbit, effectiveRadiusPx)
        val cardRotation = effectiveOrbit + unfold.extraTiltDeg
        RingCardPlacement(
            speciesIndex = slot.speciesIndex,
            logicalStep = slot.logicalStep,
            centerX = centerX + ox,
            centerY = centerY + oy,
            width = cardWPx,
            height = cardHPx,
            rotationDeg = cardRotation,
            scale = unfold.scale,
            alpha = unfold.alpha,
            cornerRadius = cornerPx,
            zIndex = slot.zIndex,
            isFocused = slot.isFocused,
        )
    }
    val latestPlacements by rememberUpdatedState(placements)

    fun snapToGoal(goal: Float) {
        snapJob?.cancel()
        if (currentReduceMotion) {
            angleDeg = goal
            currentOnAngleChanged(goal)
            return
        }
        snapJob = scope.launch {
            val from = angleDeg
            animAngle.snapTo(from)
            animAngle.animateTo(
                targetValue = goal,
                animationSpec = tween(
                    durationMillis = FishGuideR2Tokens.SNAP_DURATION_MS,
                    easing = { easeOutCubic(it) },
                ),
            ) {
                angleDeg = value
                currentOnAngleChanged(value)
            }
        }
    }

    fun stepFocus(deltaSteps: Int) {
        val step = ringStepDeg(currentItems.size)
        if (step <= 0f) return
        val currentStep = ringFocusStep(angleDeg, currentItems.size)
        val goal = -(currentStep + deltaSteps) * step
        snapToGoal(goal)
    }

    val (focusCenterScale, focusCenterAlpha) = evaluateFocusCenterReveal(unfoldElapsedMs, reduceMotion)

    // Exit fade for non-flying ring chrome during ring -> detail flight (0..340ms fade, return delay 140ms / 340ms).
    val flightP = transitionCoordinator.progress.value
    val isFlyingFromRing = transitionCoordinator.fromRing &&
        transitionCoordinator.phase != FishGuideTransitionPhase.IDLE
    val flyingSpeciesId = transitionCoordinator.origin?.speciesId
    val ringChromeAlpha = if (isFlyingFromRing) {
        (1f - flightP / (340f / FishGuideR2Tokens.FLIGHT_DURATION_MS)).coerceIn(0f, 1f)
    } else 1f
    val ringChromeScale = 1f - 0.2f * (1f - ringChromeAlpha)

    val holeSizeDp = layout.innerHoleDiameterDp.dp

    Box(
        modifier = modifier
            .size(layout.ringDiameterDp.dp)
            .testTag("fish_ring")
            .onGloballyPositioned { coords ->
                containerWindowOffset = coords.positionInWindow()
            }
            .graphicsLayer {
                alpha = ringChromeAlpha
                scaleX = ringChromeScale
                scaleY = ringChromeScale
            }
            .semantics {
                contentDescription = "鱼鉴照片环，当前选中${focusedItem.name}，共${items.size}种"
                stateDescription = if (focusedItem.discovered) "${focusedItem.catches}次记录" else "未点亮"
                customActions = listOf(
                    CustomAccessibilityAction("上一条鱼种") {
                        stepFocus(-1)
                        true
                    },
                    CustomAccessibilityAction("下一条鱼种") {
                        stepFocus(1)
                        true
                    },
                    CustomAccessibilityAction("查看${focusedItem.name}详情") {
                        val p = latestPlacements.firstOrNull { it.isFocused }
                        if (p != null) {
                            val rect = Rect(
                                left = containerWindowOffset.x + p.centerX - p.width * p.scale * 0.5f,
                                top = containerWindowOffset.y + p.centerY - p.height * p.scale * 0.5f,
                                right = containerWindowOffset.x + p.centerX + p.width * p.scale * 0.5f,
                                bottom = containerWindowOffset.y + p.centerY + p.height * p.scale * 0.5f,
                            )
                            currentOnCardTap(
                                focusedItem,
                                FishGuideFlightOrigin(
                                    speciesId = focusedItem.id,
                                    speciesName = focusedItem.name,
                                    rectInWindow = rect,
                                    rotationDeg = wrapSigned(p.rotationDeg, 360f),
                                    imageUrl = focusedItem.imageUrl,
                                    imageCacheIdentity = focusedItem.imageCacheIdentity,
                                    discovered = focusedItem.discovered,
                                    bitmap = thumbBitmaps[focusedItem.id],
                                    ringAngleDeg = angleDeg,
                                ),
                            )
                        }
                        true
                    },
                )
            }
            .pointerInput(itemIds, diameterPx) {
                val tapSlopPx = FishGuideR2Tokens.TAP_SLOP_REF * layout.scale * density.density
                awaitEachGesture {
                    val down = awaitFirstDown(requireUnconsumed = false)
                    if (transitionCoordinator.locked) return@awaitEachGesture
                    val pointerId = down.id
                    // Immediately stop inertia & interrupt unfold cleanly without jumping.
                    snapJob?.cancel()
                    if (unfoldActive) {
                        unfoldActive = false
                        unfoldElapsedMs = ringUnfoldTotalMs(currentItems.size.coerceAtMost(15)).toFloat()
                        currentOnUnfoldFinished()
                    }
                    val startPos = down.position
                    val downHit = hitTestRingCard(startPos.x, startPos.y, latestPlacements)
                    val cx = size.width * 0.5f
                    val cy = size.height * 0.5f
                    val minRadiusPx = 18f * density.density
                    var lastPolarDeg = (atan2(startPos.y - cy, startPos.x - cx) * 180.0 / PI).toFloat()
                    var lastTimeMs = System.nanoTime() / 1_000_000L
                    var velocityDegPerMs = 0f
                    var moved = false
                    var canceled = false

                    while (true) {
                        val event = awaitPointerEvent()
                        val change = event.changes.firstOrNull { it.id == pointerId }
                        if (change == null || !change.pressed) {
                            canceled = change == null
                            break
                        }
                        val pos = change.position
                        if (!moved && hypot(pos.x - startPos.x, pos.y - startPos.y) >= tapSlopPx) {
                            moved = true
                        }
                        if (moved) {
                            change.consume()
                            val dist = hypot(pos.x - cx, pos.y - cy)
                            val nowMs = System.nanoTime() / 1_000_000L
                            if (dist >= minRadiusPx) {
                                val currPolar = (atan2(pos.y - cy, pos.x - cx) * 180.0 / PI).toFloat()
                                val deltaDeg = wrapSigned(currPolar - lastPolarDeg, 360f)
                                val dt = (nowMs - lastTimeMs).coerceAtLeast(10L)
                                velocityDegPerMs = 0.5f * velocityDegPerMs + 0.5f * (deltaDeg / dt)
                                angleDeg += deltaDeg
                                currentOnAngleChanged(angleDeg)
                                lastPolarDeg = currPolar
                                lastTimeMs = nowMs
                            }
                        }
                    }

                    val nowMs = System.nanoTime() / 1_000_000L
                    if (moved) {
                        val goal = computeRingSnapGoalDeg(
                            angleDeg = angleDeg,
                            velocityDegPerMs = velocityDegPerMs,
                            moveAgeMs = (nowMs - lastTimeMs).coerceAtLeast(0L),
                            totalCount = currentItems.size,
                            canceled = canceled,
                        )
                        snapToGoal(goal)
                    } else if (!canceled && downHit != null) {
                        val item = currentItems.getOrNull(downHit.speciesIndex) ?: return@awaitEachGesture
                        val rect = Rect(
                            left = containerWindowOffset.x + downHit.centerX - downHit.width * downHit.scale * 0.5f,
                            top = containerWindowOffset.y + downHit.centerY - downHit.height * downHit.scale * 0.5f,
                            right = containerWindowOffset.x + downHit.centerX + downHit.width * downHit.scale * 0.5f,
                            bottom = containerWindowOffset.y + downHit.centerY + downHit.height * downHit.scale * 0.5f,
                        )
                        currentOnCardTap(
                            item,
                            FishGuideFlightOrigin(
                                speciesId = item.id,
                                speciesName = item.name,
                                rectInWindow = rect,
                                rotationDeg = wrapSigned(downHit.rotationDeg, 360f),
                                imageUrl = item.imageUrl,
                                imageCacheIdentity = item.imageCacheIdentity,
                                discovered = item.discovered,
                                bitmap = thumbBitmaps[item.id],
                                ringAngleDeg = angleDeg,
                            ),
                        )
                    }
                }
            },
        contentAlignment = Alignment.Center,
    ) {
        // Render all visible slots; stable key by speciesId keeps bitmaps/nodes alive across steps.
        placements.forEach { placement ->
            val item = items[placement.speciesIndex]
            val isHiddenForFlight = isFlyingFromRing && item.id == flyingSpeciesId && flightP > 0.01f
            key(if (items.size > FishGuideR2Tokens.RING_CAPACITY) item.id else placement.speciesIndex) {
                Box(
                    modifier = Modifier
                        .size(layout.cardWidthDp.dp, layout.cardHeightDp.dp)
                        .zIndex(placement.zIndex)
                        .graphicsLayer {
                            translationX = placement.centerX - centerX
                            translationY = placement.centerY - centerY
                            rotationZ = placement.rotationDeg
                            scaleX = placement.scale
                            scaleY = placement.scale
                            alpha = if (isHiddenForFlight) 0f else placement.alpha
                        }
                        .testTag("fish_ring_card_${item.id}")
                        .semantics {
                            contentDescription = "${item.name}，${if (item.discovered) "已点亮，${item.catches}次记录" else "未点亮"}"
                        },
                ) {
                    FishGuideRingPhotoCard(
                        item = item,
                        widthDp = layout.cardWidthDp.dp,
                        heightDp = layout.cardHeightDp.dp,
                        cornerRadiusDp = layout.cardCornerDp.dp,
                        isFocused = placement.isFocused,
                        scaleFactor = layout.scale,
                        modifier = Modifier.fillMaxSize(),
                        onBitmapReady = { bmp ->
                            if (bmp != null) thumbBitmaps[item.id] = bmp
                        },
                    )
                }
            }
        }

        // Center ring hole focus label (stays inside the ring inner circle, max 2 lines).
        Column(
            modifier = Modifier
                .width(holeSizeDp - 8.dp)
                .zIndex(25f)
                .graphicsLayer {
                    alpha = focusCenterAlpha
                    scaleX = focusCenterScale
                    scaleY = focusCenterScale
                }
                .testTag("fish_ring_focus")
                .padding(horizontal = 4.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(2.dp),
        ) {
            Text(
                text = focusedItem.name,
                color = RingFocusTitleColor,
                fontSize = (if (focusedItem.name.length >= 6) 20f else 27f).let { (it * layout.scale).coerceIn(16f, 29f) }.sp,
                lineHeight = (if (focusedItem.name.length >= 6) 24f else 31f).let { (it * layout.scale).coerceIn(20f, 34f) }.sp,
                fontWeight = FontWeight.Bold,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis,
                textAlign = TextAlign.Center,
            )
            Text(
                text = if (focusedItem.discovered && focusedItem.catches > 0) "${focusedItem.catches}次记录" else "未点亮",
                color = RingFocusSubtitleColor,
                fontSize = (14f * layout.scale).coerceIn(12f, 15f).sp,
                fontWeight = FontWeight.Normal,
                maxLines = 1,
                textAlign = TextAlign.Center,
            )
        }
    }
}
