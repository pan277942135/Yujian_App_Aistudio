package com.yujian.ai.ui.recognition.v3

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.Canvas
import androidx.compose.ui.graphics.nativeCanvas
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.gestures.detectTransformGestures
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties

/** Pure zoom/pan bounds clamp shared by the viewer and unit tests. */
object OriginalPhotoViewerMath {
    const val MIN_SCALE = 1f
    const val MAX_SCALE = 4f
    const val DOUBLE_TAP_SCALE = 2.2f

    fun clampScale(scale: Float): Float =
        if (scale.isFinite()) scale.coerceIn(MIN_SCALE, MAX_SCALE) else MIN_SCALE

    fun clampOffset(offset: Offset, scale: Float, viewport: IntSize): Offset {
        if (scale <= MIN_SCALE + 0.001f || viewport.width <= 0 || viewport.height <= 0) {
            return Offset.Zero
        }
        val maxX = ((viewport.width * (scale - 1f)) * 0.5f).coerceAtLeast(0f)
        val maxY = ((viewport.height * (scale - 1f)) * 0.5f).coerceAtLeast(0f)
        val ox = if (offset.x.isFinite()) offset.x.coerceIn(-maxX, maxX) else 0f
        val oy = if (offset.y.isFinite()) offset.y.coerceIn(-maxY, maxY) else 0f
        return Offset(ox, oy)
    }

    fun anchoredOffset(offset: Offset, point: Offset, viewport: IntSize, current: Float, next: Float): Offset {
        val pivot = point - Offset(viewport.width * .5f, viewport.height * .5f)
        return clampOffset(pivot + (offset - pivot) * (next / clampScale(current)), next, viewport)
    }

    fun nextDoubleTapScale(currentScale: Float): Float =
        if (currentScale > MIN_SCALE + 0.15f) MIN_SCALE else DOUBLE_TAP_SCALE
}

/**
 * R255-10 shared immersive fullscreen original photo viewer.
 *
 * Displays the unmodified original photo with `ContentScale.Fit`, supports pinch-to-zoom, pan,
 * double-tap zoom toggle, and back/close dismissal without mutating any persisted record state.
 * Callers pass either [bitmap] (Result A) or [customContent] (Detail remote/local file).
 */
@Composable
fun FullScreenOriginalPhotoViewer(
    onDismiss: () -> Unit,
    contentDescription: String = "原照全屏查看",
    bitmap: ImageBitmap? = null,
    realm: RealmMaster? = null,
    customContent: (@Composable (Modifier) -> Unit)? = null,
) {
    Dialog(
        onDismissRequest = onDismiss,
        properties = DialogProperties(
            usePlatformDefaultWidth = false,
            decorFitsSystemWindows = false,
        ),
    ) {
        BackHandler(enabled = true, onBack = onDismiss)
        var scale by remember { mutableFloatStateOf(OriginalPhotoViewerMath.MIN_SCALE) }
        var offset by remember { mutableStateOf(Offset.Zero) }
        var controls by remember { mutableStateOf(true) }
        var viewportSize by remember { mutableStateOf(IntSize.Zero) }

        Box(
            modifier = Modifier
                .fillMaxSize()
                .background(Color(0xF2041E26))
                .onSizeChanged { viewportSize = it }
                .pointerInput(Unit) {
                    detectTapGestures(
                        onTap = { if (PageMatte.enabled) controls = !controls },
                        onDoubleTap = { point ->
                            val next = OriginalPhotoViewerMath.nextDoubleTapScale(scale)
                            val previous = scale
                            scale = next
                            offset = if (next <= OriginalPhotoViewerMath.MIN_SCALE + 0.001f) {
                                Offset.Zero
                            } else {
                                if (PageMatte.enabled) OriginalPhotoViewerMath.anchoredOffset(offset, point, viewportSize, previous, next)
                                else OriginalPhotoViewerMath.clampOffset(offset, next, viewportSize)
                            }
                        },
                    )
                }
                .pointerInput(Unit) {
                    detectTransformGestures { centroid, pan, zoom, _ ->
                        val nextScale = OriginalPhotoViewerMath.clampScale(scale * zoom)
                        val candidateOffset = if (nextScale <= OriginalPhotoViewerMath.MIN_SCALE + 0.001f) {
                            Offset.Zero
                        } else {
                            if (PageMatte.enabled) OriginalPhotoViewerMath.anchoredOffset(
                                offset, centroid, viewportSize, scale, nextScale
                            ) + pan else offset + pan
                        }
                        scale = nextScale
                        offset = OriginalPhotoViewerMath.clampOffset(candidateOffset, nextScale, viewportSize)
                    }
                }
                .testTag("fullscreen_original_photo_viewer"),
            contentAlignment = Alignment.Center,
        ) {
            val mediaModifier = Modifier
                .fillMaxSize()
                .graphicsLayer {
                    scaleX = scale
                    scaleY = scale
                    translationX = offset.x
                    translationY = offset.y
                }
            if (realm != null && PageMatte.enabled) {
                Canvas(mediaModifier.testTag("fullscreen_realm")) {
                    realm.card(drawContext.canvas.nativeCanvas, size.width, size.height, 0f)
                }
            } else if (customContent != null) {
                customContent(mediaModifier)
            } else if (bitmap != null) {
                Image(
                    bitmap = bitmap,
                    contentDescription = contentDescription,
                    contentScale = ContentScale.Fit,
                    modifier = mediaModifier.testTag("fullscreen_original_photo_image"),
                )
            }

            if (controls) IconButton(
                onClick = onDismiss,
                modifier = Modifier
                    .align(Alignment.TopEnd)
                    .statusBarsPadding()
                    .padding(12.dp)
                    .background(Color(0x8A06212A), CircleShape)
                    .border(1.dp, Color.White.copy(alpha = 0.36f), CircleShape)
                    .semantics { this.contentDescription = "关闭全屏查看" }
                    .testTag("fullscreen_original_photo_close"),
            ) {
                Icon(
                    imageVector = Icons.Rounded.Close,
                    contentDescription = "关闭",
                    tint = Color.White,
                    modifier = Modifier.size(22.dp),
                )
            }

            if (controls) Text(
                text = "双指缩放 · 双击放大",
                color = Color.White.copy(alpha = 0.78f),
                fontSize = 12.sp,
                modifier = Modifier
                    .align(Alignment.BottomCenter)
                    .navigationBarsPadding()
                    .padding(bottom = 20.dp)
                    .background(Color(0x6606212A), RoundedCornerShape(999.dp))
                    .padding(horizontal = 14.dp, vertical = 6.dp),
            )
        }
    }
}
