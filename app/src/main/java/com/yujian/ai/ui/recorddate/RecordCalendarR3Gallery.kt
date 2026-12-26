package com.yujian.ai.ui.recorddate

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.ChevronLeft
import androidx.compose.material.icons.rounded.ChevronRight
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.TransformOrigin
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.layout.boundsInRoot
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.yujian.ai.ui.components.FishIllustration
import com.yujian.ai.ui.components.RemoteImage
import kotlin.math.abs

/**
 * Day Gallery modal dialog for RecordCalendar R3:
 *  - Flies open from front photo's rotated screen AABB (350ms cubic-bezier(.18,.82,.18,1))
 *  - Closes back to anchor (215ms ease-in)
 *  - Swipe photo area (clamp(dx/3, -42, 42), >28dp threshold) or arrows (315ms step)
 *  - Info area opens native catch detail (`onOpenCatch(id)`)
 *  - Consumes Back press first before screen pop.
 */
@Composable
internal fun R3DayGalleryDialog(
    year: Int,
    month: Int,
    day: Int,
    records: List<R3CatchRecord>,
    selectedCatchId: String?,
    anchorBoundsInRoot: Rect?,
    animationsEnabled: Boolean,
    resolveImageUrl: (String?) -> String?,
    accessToken: String,
    cacheScopeTag: String,
    onSelectCatchId: (String) -> Unit,
    onOpenCatch: (String) -> Unit,
    onDismissComplete: () -> Unit,
) {
    val density = LocalDensity.current.density
    var closing by remember { mutableStateOf(false) }
    var dialogBounds by remember { mutableStateOf<Rect?>(null) }
    var animElapsedMs by remember { mutableLongStateOf(if (animationsEnabled) 0L else 500L) }
    var stepElapsedMs by remember { mutableLongStateOf(400L) }
    var stepDirection by remember { mutableIntStateOf(0) }
    var dragOffsetPx by remember { mutableFloatStateOf(0f) }

    val initialIdx = remember(records, selectedCatchId) {
        if (selectedCatchId != null) {
            records.indexOfFirst { it.id == selectedCatchId }.takeIf { it >= 0 } ?: 0
        } else {
            0
        }
    }
    var currentIndex by remember(year, month, day, records.size) { mutableIntStateOf(initialIdx) }
    val safeIndex = currentIndex.coerceIn(0, (records.size - 1).coerceAtLeast(0))
    val currentRecord = records.getOrNull(safeIndex)

    fun triggerClose() {
        if (closing) return
        if (!animationsEnabled) {
            onDismissComplete()
            return
        }
        closing = true
        animElapsedMs = 0L
    }

    fun stepTo(newIndex: Int) {
        val clamped = newIndex.coerceIn(0, (records.size - 1).coerceAtLeast(0))
        if (clamped == safeIndex) return
        stepDirection = if (clamped > safeIndex) 1 else -1
        currentIndex = clamped
        stepElapsedMs = if (animationsEnabled) 0L else 400L
        records.getOrNull(clamped)?.let { onSelectCatchId(it.id) }
    }

    BackHandler { triggerClose() }

    // Open / close clock
    LaunchedEffect(closing, animationsEnabled) {
        if (!animationsEnabled) {
            animElapsedMs = 500L
            if (closing) onDismissComplete()
            return@LaunchedEffect
        }
        val duration = if (closing) 215L else 350L
        val startNanos = withFrameNanos { it }
        while (true) {
            val now = withFrameNanos { it }
            val elapsed = ((now - startNanos) / 1_000_000L).coerceAtLeast(0L)
            animElapsedMs = elapsed
            if (elapsed >= duration) {
                if (closing) onDismissComplete()
                break
            }
        }
    }

    // Photo step transition clock
    LaunchedEffect(safeIndex, stepDirection, animationsEnabled) {
        if (!animationsEnabled || stepDirection == 0 || stepElapsedMs >= 315L) return@LaunchedEffect
        val startNanos = withFrameNanos { it }
        while (true) {
            val now = withFrameNanos { it }
            val elapsed = ((now - startNanos) / 1_000_000L).coerceAtLeast(0L)
            stepElapsedMs = elapsed
            if (elapsed >= 315L) break
        }
    }

    val openCloseTransform = if (closing) {
        RecordCalendarR3Math.evaluateGalleryClose(animElapsedMs.toDouble(), 215.0)
    } else {
        RecordCalendarR3Math.evaluateGalleryOpen(animElapsedMs.toDouble(), 350.0)
    }
    val progress = openCloseTransform.progress.toFloat().coerceIn(0f, 1f)
    val modalAlpha = openCloseTransform.alpha.toFloat().coerceIn(0f, 1f)

    // Compute flying offset/scale from front photo AABB to dialog center
    val (startDx, startDy, startScale) = remember(anchorBoundsInRoot, dialogBounds) {
        val anchor = anchorBoundsInRoot
        val dlg = dialogBounds
        if (anchor != null && dlg != null && dlg.width > 0f && anchor.width > 0f) {
            val dx = anchor.center.x - dlg.center.x
            val dy = anchor.center.y - dlg.center.y
            val sc = (anchor.width / dlg.width).coerceIn(0.1f, 1f)
            Triple(dx, dy, sc)
        } else {
            Triple(0f, 24f * density, 0.88f)
        }
    }

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(R3Palette.Scrim.copy(alpha = 0.63f * progress))
            .clickable(
                interactionSource = remember { MutableInteractionSource() },
                indication = null,
                onClick = { triggerClose() },
            )
            .testTag("r3_gallery_scrim"),
        contentAlignment = Alignment.Center,
    ) {
        if (currentRecord == null) return@Box

        val shape = RoundedCornerShape(24.dp)
        Column(
            modifier = Modifier
                .fillMaxWidth(0.86f)
                .widthIn(max = 350.dp)
                .onGloballyPositioned { coords ->
                    if (dialogBounds == null) dialogBounds = coords.boundsInRoot()
                }
                .graphicsLayer {
                    val inv = 1f - progress
                    translationX = startDx * inv
                    translationY = startDy * inv
                    val sc = startScale + (1f - startScale) * progress
                    scaleX = sc
                    scaleY = sc
                    rotationZ = -7f * inv
                    alpha = modalAlpha
                    transformOrigin = TransformOrigin.Center
                }
                .shadow(
                    elevation = 20.dp,
                    shape = shape,
                    ambientColor = Color(0x45002E30),
                    spotColor = Color(0x45002E30),
                    clip = false,
                )
                .clip(shape)
                .background(
                    Brush.linearGradient(listOf(Color(0xFFFFFFFD), Color(0xFFE2F9F4))),
                )
                .border(1.dp, Color.White.copy(alpha = 0.9f), shape)
                .clickable(
                    interactionSource = remember { MutableInteractionSource() },
                    indication = null,
                    onClick = {}, // absorb taps inside modal
                )
                .padding(start = 16.dp, end = 17.dp, top = 16.dp, bottom = 19.dp)
                .testTag("r3_gallery_dialog"),
        ) {
            // Header: date + count + close
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Column(Modifier.weight(1f)) {
                    Text(
                        text = "${month}月${day}日 · ${weekdayLabel(year, month, day)}",
                        color = R3Palette.InkPrimary,
                        fontSize = 18.sp,
                        fontWeight = FontWeight.Bold,
                    )
                    Text(
                        text = "${records.size}条鱼获 · 左右滑动浏览",
                        color = R3Palette.InkSecondary.copy(alpha = 0.85f),
                        fontSize = 12.sp,
                    )
                }
                Box(
                    modifier = Modifier
                        .size(48.dp)
                        .clip(CircleShape)
                        .testTag("r3_gallery_close")
                        .semantics { contentDescription = "关闭相册" }
                        .clickable(role = Role.Button, onClick = { triggerClose() }),
                    contentAlignment = Alignment.Center,
                ) {
                    Box(
                        modifier = Modifier
                            .size(30.dp)
                            .clip(CircleShape)
                            .background(Color(0x1A073F42)),
                        contentAlignment = Alignment.Center,
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.Close,
                            contentDescription = null,
                            tint = R3Palette.InkPrimary,
                            modifier = Modifier.size(18.dp),
                        )
                    }
                }
            }

            Spacer(Modifier.height(10.dp))

            // Photo area: aspect 1.27, handles horizontal swipe
            val photoShape = RoundedCornerShape(16.dp)
            val stepAnim = RecordCalendarR3Math.evaluateGalleryStep(stepElapsedMs.toDouble(), 315.0)
            val imgUrl = remember(currentRecord.rawImageRef) { currentRecord.rawImageRef?.let(resolveImageUrl) }

            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .aspectRatio(1.27f)
                    .clip(photoShape)
                    .background(R3Palette.PhotoPlaceholderBg)
                    .border(1.dp, Color.White, photoShape)
                    .pointerInput(safeIndex, records.size) {
                        var totalDrag = 0f
                        detectHorizontalDragGestures(
                            onDragStart = { totalDrag = 0f },
                            onHorizontalDrag = { change, dragAmount ->
                                change.consume()
                                totalDrag += dragAmount
                                val limit = 42f * density
                                dragOffsetPx = (totalDrag / 3f).coerceIn(-limit, limit)
                            },
                            onDragEnd = {
                                val threshold = 28f * density
                                if (abs(totalDrag) > threshold) {
                                    if (totalDrag < 0f && safeIndex < records.lastIndex) {
                                        stepTo(safeIndex + 1)
                                    } else if (totalDrag > 0f && safeIndex > 0) {
                                        stepTo(safeIndex - 1)
                                    }
                                }
                                dragOffsetPx = 0f
                            },
                            onDragCancel = {
                                dragOffsetPx = 0f
                            },
                        )
                    }
                    .graphicsLayer {
                        val animInv = 1f - stepAnim.progress.toFloat()
                        val dir = if (stepDirection != 0) stepDirection.toFloat() else 0f
                        translationX = dragOffsetPx + dir * 52f * density * animInv
                        rotationZ = dir * 6f * animInv
                        alpha = if (stepDirection != 0) stepAnim.alpha.toFloat().coerceIn(0.1f, 1f) else 1f
                    }
                    .testTag("r3_gallery_photo_area"),
                contentAlignment = Alignment.Center,
            ) {
                if (!imgUrl.isNullOrBlank()) {
                    RemoteImage(
                        url = imgUrl,
                        authToken = accessToken,
                        cacheIdentity = "$cacheScopeTag:gallery:${currentRecord.id}",
                        contentDescription = "${currentRecord.speciesName}鱼获照片",
                        contentScale = ContentScale.Crop,
                        modifier = Modifier.fillMaxSize(),
                        placeholder = {
                            Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                                FishIllustration(size = 64.dp, bodyColor = Color(0xFF4E838A).copy(alpha = 0.7f))
                            }
                        },
                    )
                } else {
                    FishIllustration(size = 64.dp, bodyColor = Color(0xFF4E838A).copy(alpha = 0.7f))
                }
            }

            Spacer(Modifier.height(12.dp))

            // Info row: clickable to open native catch detail
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(14.dp))
                    .background(Color.White.copy(alpha = 0.68f))
                    .border(1.dp, Color.White, RoundedCornerShape(14.dp))
                    .testTag("r3_gallery_info_card")
                    .semantics { contentDescription = "查看${currentRecord.speciesName}鱼获详情" }
                    .clickable(role = Role.Button) {
                        onOpenCatch(currentRecord.id)
                    }
                    .padding(horizontal = 12.dp, vertical = 10.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                    Text(
                        text = currentRecord.speciesName,
                        color = R3Palette.InkPrimary,
                        fontSize = 16.sp,
                        fontWeight = FontWeight.Bold,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                    val metaParts = buildList {
                        currentRecord.measurementText?.let { add(it) }
                        if (currentRecord.timeText != "--:--") add(currentRecord.timeText)
                        currentRecord.location?.let { add(it) }
                    }
                    if (metaParts.isNotEmpty()) {
                        Text(
                            text = metaParts.joinToString(" · "),
                            color = R3Palette.InkSecondary,
                            fontSize = 12.5.sp,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                    }
                }
                Icon(
                    imageVector = Icons.Rounded.ChevronRight,
                    contentDescription = null,
                    tint = R3Palette.AccentTeal,
                    modifier = Modifier.size(18.dp),
                )
            }

            Spacer(Modifier.height(10.dp))

            // Stepper arrows + index counter
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween,
            ) {
                val canPrev = safeIndex > 0
                val canNext = safeIndex < records.lastIndex
                Box(
                    modifier = Modifier
                        .size(48.dp)
                        .clip(CircleShape)
                        .testTag("r3_gallery_prev")
                        .semantics { contentDescription = "上一张照片" }
                        .clickable(enabled = canPrev, role = Role.Button) { stepTo(safeIndex - 1) },
                    contentAlignment = Alignment.Center,
                ) {
                    Box(
                        modifier = Modifier
                            .size(34.dp)
                            .clip(CircleShape)
                            .background(if (canPrev) Color(0xFFE3F5F1) else Color(0x33D8E6E4)),
                        contentAlignment = Alignment.Center,
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.ChevronLeft,
                            contentDescription = null,
                            tint = if (canPrev) R3Palette.InkPrimary else R3Palette.InkMuted,
                            modifier = Modifier.size(20.dp),
                        )
                    }
                }
                Text(
                    text = "${safeIndex + 1} / ${records.size}",
                    color = R3Palette.InkPrimary,
                    fontSize = 14.sp,
                    fontWeight = FontWeight.SemiBold,
                    modifier = Modifier.testTag("r3_gallery_counter"),
                )
                Box(
                    modifier = Modifier
                        .size(48.dp)
                        .clip(CircleShape)
                        .testTag("r3_gallery_next")
                        .semantics { contentDescription = "下一张照片" }
                        .clickable(enabled = canNext, role = Role.Button) { stepTo(safeIndex + 1) },
                    contentAlignment = Alignment.Center,
                ) {
                    Box(
                        modifier = Modifier
                            .size(34.dp)
                            .clip(CircleShape)
                            .background(if (canNext) Color(0xFFE3F5F1) else Color(0x33D8E6E4)),
                        contentAlignment = Alignment.Center,
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.ChevronRight,
                            contentDescription = null,
                            tint = if (canNext) R3Palette.InkPrimary else R3Palette.InkMuted,
                            modifier = Modifier.size(20.dp),
                        )
                    }
                }
            }
        }
    }
}
