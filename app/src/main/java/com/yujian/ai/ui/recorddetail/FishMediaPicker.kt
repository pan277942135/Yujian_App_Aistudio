package com.yujian.ai.ui.recorddetail

import com.yujian.ai.ui.feedback.*
import android.graphics.Bitmap
import android.media.MediaMetadataRetriever
import android.widget.MediaController
import android.widget.VideoView
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.gestures.detectVerticalDragGestures
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.animation.core.tween
import androidx.compose.animation.core.Animatable
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.clickable
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.TextButton
import androidx.compose.runtime.key
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.viewinterop.AndroidView
import androidx.compose.ui.window.Dialog
import androidx.lifecycle.compose.LifecycleResumeEffect
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Image
import androidx.compose.material.icons.outlined.PlayCircleOutline
import androidx.compose.material.icons.rounded.CameraAlt
import androidx.compose.material.icons.rounded.ChevronLeft
import androidx.compose.material.icons.rounded.ChevronRight
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.Videocam
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.OutlinedButton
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
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.yujian.ai.catches.CatchMemoryMedia
import com.yujian.ai.ui.components.FishPhotoErrorPlaceholder
import com.yujian.ai.ui.components.RemoteImage
import com.yujian.ai.ui.designsystem.color.YuJianColors
import com.yujian.ai.ui.designsystem.components.YuJianGlassCard
import com.yujian.ai.ui.designsystem.glass.YuJianGlassLevel
import com.yujian.ai.ui.designsystem.spacing.YuJianSpacing
import com.yujian.ai.ui.designsystem.typography.YuJianTypography
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.util.Locale

private data class VideoTileMetadata(
    val thumbnail: Bitmap? = null,
    val durationLabel: String? = null,
)

@Composable
fun FishMediaPicker(
    media: List<CatchMemoryMedia> = emptyList(),
    onAddPhotosOrVideos: () -> Unit,
    onContinuePhoto: () -> Unit,
    onRecordVideo: () -> Unit,
    fontScale: Float,
    onRemove: ((CatchMemoryMedia) -> Unit)? = null,
    onRestore: ((CatchMemoryMedia, Int) -> Unit)? = null,
) {
    var selectedId by remember { mutableStateOf<String?>(null) }
    var removedEntry by remember { mutableStateOf<Pair<CatchMemoryMedia, Int>?>(null) }
    val selectedIndex = remember(media, selectedId) { media.indexOfFirst { it.id == selectedId } }
    if (selectedIndex >= 0) {
        val current = media[selectedIndex]
        MemoryPreview(
            media = current,
            onDismiss = { selectedId = null },
            action = if (onRemove == null) null else "移除",
            onAction = {
                removedEntry = if (onRestore != null) current to selectedIndex else null
                selectedId = null
                onRemove?.invoke(current)
            },
            index = selectedIndex,
            total = media.size,
            onPrevious = if (media.size > 1 && selectedIndex > 0) {
                { selectedId = media[selectedIndex - 1].id }
            } else null,
            onNext = if (media.size > 1 && selectedIndex < media.lastIndex) {
                { selectedId = media[selectedIndex + 1].id }
            } else null,
        )
    }
    val photos = remember(media) { media.count { !it.isVideo } }
    val videos = media.size - photos
    val countLabel = remember(photos, videos) {
        buildList {
            if (photos > 0) add("$photos 张照片")
            if (videos > 0) add("$videos 段视频")
        }.joinToString(" · ")
    }

    YuJianGlassCard(
        modifier = Modifier.fillMaxWidth(),
        level = YuJianGlassLevel.Medium,
        shape = RoundedCornerShape(20.dp),
        contentPadding = PaddingValues(16.dp),
    ) {
        Column(modifier = Modifier.fillMaxWidth()) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween,
            ) {
                Text(
                    text = FishMemoryEmptyStateCopy.title,
                    style = YuJianTypography.sectionTitle,
                )
                if (countLabel.isNotEmpty()) {
                    Text(
                        text = countLabel,
                        style = YuJianTypography.caption.copy(fontSize = 12.sp, lineHeight = 16.sp),
                        color = YuJianColors.MistBlueGray,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
            }

            if (media.isEmpty()) {
                Text(
                    FishMemoryEmptyStateCopy.hint,
                    style = YuJianTypography.caption.copy(fontSize = 13.sp, lineHeight = 18.sp),
                    color = YuJianColors.MistBlueGray,
                    modifier = Modifier.padding(top = 4.dp),
                )
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(top = 10.dp, bottom = 6.dp)
                        .heightIn(min = if (fontScale >= 1.3f) 116.dp else 100.dp),
                    contentAlignment = Alignment.Center,
                ) {
                    Column(
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.spacedBy(6.dp),
                    ) {
                        Box(Modifier.size(if (fontScale >= 1.3f) 60.dp else 52.dp)) {
                            Icon(
                                Icons.Outlined.Image,
                                contentDescription = null,
                                tint = YuJianColors.MistBlueGray,
                                modifier = Modifier.fillMaxSize().padding(2.dp),
                            )
                            Icon(
                                Icons.Outlined.PlayCircleOutline,
                                contentDescription = null,
                                tint = YuJianColors.MistBlueGray,
                                modifier = Modifier.align(Alignment.BottomEnd).size(22.dp),
                            )
                        }
                        Text(
                            FishMemoryEmptyStateCopy.titleLine,
                            style = YuJianTypography.sectionTitle.copy(fontSize = 18.sp, lineHeight = 24.sp),
                            textAlign = TextAlign.Center,
                        )
                        Text(
                            FishMemoryEmptyStateCopy.helper,
                            style = YuJianTypography.caption.copy(fontSize = 13.sp, lineHeight = 18.sp),
                            color = YuJianColors.MistBlueGray,
                            textAlign = TextAlign.Center,
                        )
                    }
                }
            }

            var present by remember { mutableStateOf(false) }
            TextButton(onClick = { present = true }, modifier = Modifier.testTag("memory_add_button")) { Text("添加") }
            if (present) {
                var dismiss by remember { mutableStateOf(false) }
                val slide = remember { Animatable(0f) }
                val shade = remember { Animatable(0f) }
                LaunchedEffect(dismiss) {
                    shade.animateTo(if (dismiss) 0f else 1f, tween(if (dismiss) 212 else 220))
                }
                LaunchedEffect(dismiss) {
                    slide.animateTo(if (dismiss) 0f else 1f, tween(if (dismiss) 220 else 335,
                        easing = androidx.compose.animation.core.CubicBezierEasing(.21f,.78f,.24f,1f)))
                    if (dismiss) present = false
                }
                Dialog(onDismissRequest = { dismiss = true }, properties =
                    androidx.compose.ui.window.DialogProperties(usePlatformDefaultWidth = false)) {
                    Box(Modifier.fillMaxSize(), contentAlignment = Alignment.BottomCenter) {
                        Box(Modifier.fillMaxSize().background(Color.Black.copy(alpha = .28f * shade.value))
                            .clickable { dismiss = true })
                        Column(Modifier.fillMaxWidth().graphicsLayer { translationY = (1-slide.value)*size.height }
                            .background(Color(0xFFF1FAFA), RoundedCornerShape(22.dp)).navigationBarsPadding()
                            .pointerInput(Unit) {
                                var dy = 0f
                                detectVerticalDragGestures(onDragStart = { dy = 0f },
                                    onDragEnd = { if (dy > 65.dp.toPx()) dismiss = true }) { _, d -> dy += d }
                            }.padding(18.dp)) {
                            TextButton(onClick = { dismiss = true }) { Text("关闭") }
                            BoxWithConstraints(modifier = Modifier.fillMaxWidth().padding(top = 10.dp)) {
                if (FishMemoryActionLayout.resolve(maxWidth.value, fontScale) == FishMemoryActionsArrangement.STACKED) {
                    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        MemoryMediaAction(
                            label = FishMemoryEmptyStateCopy.addMedia,
                            icon = Icons.Outlined.Image,
                            onClick = { present = false; onAddPhotosOrVideos() },
                            modifier = Modifier.fillMaxWidth().testTag("detail_add_media_button"),
                        )
                        MemoryMediaAction(
                            label = FishMemoryEmptyStateCopy.continuePhoto,
                            icon = Icons.Rounded.CameraAlt,
                            onClick = { present = false; onContinuePhoto() },
                            modifier = Modifier.fillMaxWidth().testTag("detail_continue_photo_button"),
                        )
                        MemoryMediaAction(
                            label = FishMemoryEmptyStateCopy.recordVideo,
                            icon = Icons.Rounded.Videocam,
                            onClick = { present = false; onRecordVideo() },
                            modifier = Modifier.fillMaxWidth().testTag("detail_record_video_button"),
                        )
                    }
                } else {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                    ) {
                        MemoryMediaAction(
                            label = FishMemoryEmptyStateCopy.addMedia,
                            icon = Icons.Outlined.Image,
                            onClick = { present = false; onAddPhotosOrVideos() },
                            modifier = Modifier.weight(1.1f).testTag("detail_add_media_button"),
                        )
                        MemoryMediaAction(
                            label = FishMemoryEmptyStateCopy.continuePhoto,
                            icon = Icons.Rounded.CameraAlt,
                            onClick = { present = false; onContinuePhoto() },
                            modifier = Modifier.weight(1f).testTag("detail_continue_photo_button"),
                        )
                        MemoryMediaAction(
                            label = FishMemoryEmptyStateCopy.recordVideo,
                            icon = Icons.Rounded.Videocam,
                            onClick = { present = false; onRecordVideo() },
                            modifier = Modifier.weight(1f).testTag("detail_record_video_button"),
                        )
                    }
                }
            }
                        }
                    }
                }
            }
            if (media.isNotEmpty()) {
                Column(
                    modifier = Modifier.fillMaxWidth().padding(top = 12.dp),
                    verticalArrangement = Arrangement.spacedBy(YuJianSpacing.xs),
                ) {
                    media.chunked(3).forEach { row ->
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(YuJianSpacing.xs),
                        ) {
                            row.forEach { item ->
                                Box(
                                    modifier = Modifier
                                        .weight(1f)
                                        .aspectRatio(1.06f)
                                        .clip(RoundedCornerShape(12.dp))
                                        .clickable(role = Role.Button, onClickLabel = if (item.isVideo) "播放视频" else "查看照片") {
                                            selectedId = item.id
                                        },
                                ) {
                                    key(item.id) { MemoryMediaTile(item) }
                                }
                            }
                            repeat((3 - row.size).coerceAtLeast(0)) {
                                Spacer(modifier = Modifier.weight(1f).aspectRatio(1.06f))
                            }
                        }
                    }
                }
            }
            if (removedEntry != null && onRestore != null) {
                val (restorable, restoreIdx) = removedEntry!!
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(top = 10.dp)
                        .clip(RoundedCornerShape(12.dp))
                        .background(Color(0xD6EBF8F7))
                        .padding(start = 12.dp, end = 4.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween,
                ) {
                    Text(
                        text = "已从这条鱼获移除",
                        style = YuJianTypography.caption.copy(fontSize = 13.sp),
                        color = YuJianColors.DeepInk,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.weight(1f),
                    )
                    TextButton(
                        onClick = {
                            removedEntry = null
                            onRestore(restorable, restoreIdx)
                        },
                        modifier = Modifier.heightIn(min = 48.dp).testTag("memory_undo_remove_button"),
                    ) {
                        Text("撤回", color = YuJianColors.DeepLakeBlue, fontWeight = FontWeight.SemiBold)
                    }
                }
            }
        }
    }
}

@Composable
private fun MemoryMediaTile(media: CatchMemoryMedia) {
    var videoMeta by remember(media.id) { mutableStateOf<VideoTileMetadata?>(null) }
    LaunchedEffect(media.id, media.isVideo, media.filePath) {
        if (media.isVideo) {
            videoMeta = withContext(Dispatchers.IO) {
                runCatching {
                    val retriever = MediaMetadataRetriever()
                    try {
                        retriever.setDataSource(media.filePath)
                        val frame = retriever.getFrameAtTime(0L)
                        val durationMs = retriever.extractMetadata(
                            MediaMetadataRetriever.METADATA_KEY_DURATION,
                        )?.toLongOrNull()
                        VideoTileMetadata(
                            thumbnail = frame,
                            durationLabel = durationMs?.let(::formatDurationLabel),
                        )
                    } finally {
                        retriever.release()
                    }
                }.getOrNull()
            }
        }
    }
    when {
        media.isVideo && videoMeta?.thumbnail != null -> {
            Box(Modifier.fillMaxSize()) {
                Image(
                    bitmap = videoMeta!!.thumbnail!!.asImageBitmap(),
                    contentDescription = "鱼获视频缩略图",
                    modifier = Modifier.fillMaxSize(),
                    contentScale = ContentScale.Crop,
                )
                VideoDurationBadge(
                    label = videoMeta?.durationLabel,
                    modifier = Modifier.align(Alignment.BottomStart).padding(6.dp),
                )
            }
        }
        media.isVideo -> {
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .background(YuJianColors.DeepLakeBlue.copy(alpha = 0.16f)),
            ) {
                Icon(
                    Icons.Rounded.Videocam,
                    contentDescription = "视频",
                    tint = YuJianColors.DeepLakeBlue,
                    modifier = Modifier.align(Alignment.Center).size(28.dp),
                )
                VideoDurationBadge(
                    label = videoMeta?.durationLabel,
                    modifier = Modifier.align(Alignment.BottomStart).padding(6.dp),
                )
            }
        }
        else -> RemoteImage(
            url = "file://${media.filePath}",
            modifier = Modifier.fillMaxSize(),
            contentDescription = "鱼获照片",
            smartFishPhoto = true,
            fishPhotoSourceVersion = media.id,
            placeholder = { FishPhotoErrorPlaceholder() },
        )
    }
}

@Composable
private fun VideoDurationBadge(
    label: String?,
    modifier: Modifier = Modifier,
) {
    Row(
        modifier = modifier
            .background(Color(0x99061A24), RoundedCornerShape(999.dp))
            .padding(horizontal = 6.dp, vertical = 2.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Icon(
            imageVector = Icons.Rounded.PlayArrow,
            contentDescription = null,
            tint = Color.White,
            modifier = Modifier.size(12.dp),
        )
        if (!label.isNullOrBlank()) {
            Spacer(Modifier.width(2.dp))
            Text(
                text = label,
                style = YuJianTypography.caption.copy(
                    fontSize = 10.sp,
                    lineHeight = 13.sp,
                    fontWeight = FontWeight.Medium,
                    color = Color.White,
                ),
                maxLines = 1,
            )
        }
    }
}

@Composable
private fun MemoryMediaAction(
    label: String,
    icon: ImageVector,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    OutlinedButton(
        onClick = onClick,
        modifier = modifier.heightIn(min = 48.dp),
        shape = RoundedCornerShape(14.dp),
        border = BorderStroke(1.dp, Color.White.copy(alpha = 0.88f)),
        colors = ButtonDefaults.outlinedButtonColors(
            containerColor = Color.White.copy(alpha = 0.34f),
            contentColor = YuJianColors.DeepLakeBlue,
        ),
        contentPadding = PaddingValues(horizontal = 6.dp, vertical = 8.dp),
    ) {
        Icon(icon, contentDescription = null, tint = YuJianColors.DeepLakeBlue, modifier = Modifier.size(16.dp))
        Text(
            label,
            modifier = Modifier.padding(start = 4.dp),
            style = YuJianTypography.caption.copy(fontSize = 12.sp, lineHeight = 16.sp, fontWeight = FontWeight.Medium),
            color = YuJianColors.DeepInk,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
        )
    }
}

private fun formatDurationLabel(durationMs: Long): String {
    val totalSeconds = (durationMs / 1000L).coerceAtLeast(0L)
    val minutes = totalSeconds / 60L
    val seconds = totalSeconds % 60L
    return String.format(Locale.US, "%02d:%02d", minutes, seconds)
}


@Composable
internal fun MemoryPreview(
    media: CatchMemoryMedia,
    onDismiss: () -> Unit,
    action: String?,
    onAction: () -> Unit,
    capture: Boolean = false,
    saving: Boolean = false,
    message: String? = null,
    index: Int = 0,
    total: Int = 1,
    onPrevious: (() -> Unit)? = null,
    onNext: (() -> Unit)? = null,
) {
    var confirm by remember(media.id) { mutableStateOf(false) }
    var failed by remember(media.id) { mutableStateOf(false) }
    var attempt by remember(media.id) { mutableStateOf(0) }
    val titleText = if (total > 1) {
        "${if (capture) "确认添加" else "鱼获记忆"}  ${index + 1} / $total"
    } else {
        if (capture) "确认添加" else "鱼获记忆"
    }
    val transition = remember { Animatable(0f) }
    val change = remember(media.id) { Animatable(0f) }
    LaunchedEffect(Unit) { transition.animateTo(1f, tween(if (capture) 195 else 355)) }
    LaunchedEffect(media.id) { change.animateTo(1f, tween(173)) }
    fun closePreview() {
        if (!saving) { if (capture) confirm = true else onDismiss() }
    }
    Dialog(onDismissRequest = ::closePreview) {
        Column(
            Modifier.fillMaxWidth().graphicsLayer {
                alpha = transition.value
                scaleX = .94f + .06f * transition.value
                scaleY = scaleX
            }.clip(RoundedCornerShape(26.dp)).background(Color(0xFFE2F7F7)),
        ) {
            Row(
                modifier = Modifier.fillMaxWidth().padding(horizontal = 8.dp, vertical = 4.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween,
            ) {
                IconButton(
                    onClick = { onPrevious?.invoke() },
                    enabled = onPrevious != null && !saving,
                    modifier = Modifier.testTag("memory_prev_button"),
                ) {
                    if (total > 1) {
                        Icon(Icons.Rounded.ChevronLeft, contentDescription = "上一项", tint = if (onPrevious != null) YuJianColors.DeepLakeBlue else Color.Transparent)
                    }
                }
                Text(
                    text = titleText,
                    style = YuJianTypography.sectionTitle.copy(fontSize = 15.sp),
                    color = YuJianColors.DeepInk,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.testTag("memory_preview_counter"),
                )
                IconButton(
                    onClick = { onNext?.invoke() },
                    enabled = onNext != null && !saving,
                    modifier = Modifier.testTag("memory_next_button"),
                ) {
                    if (total > 1) {
                        Icon(Icons.Rounded.ChevronRight, contentDescription = "下一项", tint = if (onNext != null) YuJianColors.DeepLakeBlue else Color.Transparent)
                    }
                }
            }
            Box(
                Modifier.fillMaxWidth().weight(1f, fill = false).aspectRatio(0.76f)
                    .graphicsLayer { alpha = change.value }
                    .pointerInput(media.id, total, saving) {
                        var dx = 0f
                        var dy = 0f
                        detectDragGestures(onDragStart = { dx = 0f; dy = 0f }, onDragEnd = {
                            if (!saving && !capture) {
                                if (kotlin.math.abs(dx) > kotlin.math.abs(dy)) {
                                    if (dx > 28.dp.toPx()) onPrevious?.invoke()
                                    if (dx < -28.dp.toPx()) onNext?.invoke()
                                } else if (dy > 80.dp.toPx()) closePreview()
                            }
                        }) { _, d -> dx += d.x; dy += d.y }
                    }
                    .background(Color.Black),
                contentAlignment = Alignment.Center,
            ) {
                if (failed) {
                    Column(horizontalAlignment = Alignment.CenterHorizontally) {
                        Text(if (media.isVideo) "视频暂时打不开" else rfTitle(55), color = Color.White)
                        TextButton(onClick = { attempt++; failed = false }) {
                            Text(rfAction(55), color = Color.White)
                        }
                    }
                } else key(media.id, attempt) {
                    if (media.isVideo) {
                        var player by remember { mutableStateOf<VideoView?>(null) }
                        LifecycleResumeEffect(media.id) {
                            onPauseOrDispose { player?.pause() }
                        }
                        AndroidView(
                            modifier = Modifier.fillMaxSize(),
                            factory = { context ->
                                VideoView(context).apply {
                                    player = this
                                    setMediaController(MediaController(context).also { it.setAnchorView(this) })
                                    setOnErrorListener { _, _, _ -> failed = true; true }
                                    setVideoPath(media.filePath)
                                    start()
                                }
                            },
                            onRelease = {
                                it.stopPlayback()
                                player = null
                            },
                        )
                    } else {
                        RemoteImage(
                            url = "file://${media.filePath}",
                            contentDescription = "鱼获照片",
                            contentScale = ContentScale.Fit,
                            modifier = Modifier.fillMaxSize(),
                            reloadToken = attempt,
                            onLoadResult = { failed = !it },
                        )
                    }
                }
            }
            if (capture && !confirm) RfBar(message ?: rfTitle(64) + " " + rfBody(64))
            Row(Modifier.fillMaxWidth().padding(8.dp), horizontalArrangement = Arrangement.SpaceEvenly) {
                TextButton(enabled = !saving, onClick = ::closePreview) { Text(if (capture) "重拍" else "关闭") }
                if (action != null) {
                    TextButton(
                        enabled = !saving && (!failed || !capture),
                        onClick = { if (capture) onAction() else confirm = true },
                    ) { Text(if (saving) "保存中…" else action) }
                }
            }
        }
    }
    if (confirm) {
        val risk = FeedbackPolicy.mediaRisk(capture, media.isVideo)
        androidx.compose.runtime.key(media.id) {
            RfConfirm(risk, { confirm = false }, video = media.isVideo) {
                confirm = false
                if (capture) onDismiss() else onAction()
            }
        }
    }
}
