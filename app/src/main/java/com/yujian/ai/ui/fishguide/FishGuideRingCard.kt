package com.yujian.ai.ui.fishguide

import com.yujian.ai.ui.feedback.*
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.SetMeal
import androidx.compose.foundation.layout.size
import android.graphics.Bitmap
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ColorFilter
import androidx.compose.ui.graphics.ColorMatrix
import androidx.compose.ui.graphics.FilterQuality
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp

private val RingGoldOuterBrush = Brush.linearGradient(
    colors = listOf(Color(0xFFF3D47E), Color(0xFFC28E2A), Color(0xFFEABF5A)),
)
private val RingGrayscaleFilter = ColorFilter.colorMatrix(
    ColorMatrix().apply { setToSaturation(0f) },
)
private val RingSurfaceMist = Color(0xFFDCECEB)
private val RingDeepInk = Color(0xFF083D40)
private val RingShadowColor = Color(0x45052A2C)

/**
 * Compact photo-only card for the Fish Guide R2 15-slot circular ring (`77×101` logical ref).
 * - Unlit species use GPU ColorMatrix `saturation = 0f` (never double-decodes a gray copy).
 * - Focus card wears the warm gold outer border + fine white inner highlight.
 * - Keeps no text overlays inside the small tile so photos stay crisp and uncluttered.
 */
@Composable
internal fun FishGuideRingPhotoCard(
    item: FishGuidePresentationItem,
    widthDp: Dp,
    heightDp: Dp,
    cornerRadiusDp: Dp,
    isFocused: Boolean,
    scaleFactor: Float,
    modifier: Modifier = Modifier,
    onBitmapReady: ((Bitmap?) -> Unit)? = null,
) {
    val density = LocalDensity.current
    val reqW = remember(widthDp, density) { with(density) { widthDp.roundToPx() }.coerceAtLeast(64) }
    val reqH = remember(heightDp, density) { with(density) { heightDp.roundToPx() }.coerceAtLeast(64) }
    val request = remember(item.imageUrl, item.imageCacheIdentity, reqW, reqH) {
        FishGuideImageRequest(
            url = item.imageUrl,
            cacheIdentity = item.imageCacheIdentity,
            variant = FishGuideImageVariant.RING_THUMB,
            targetWidthPx = reqW,
            targetHeightPx = reqH,
        )
    }
    val imageState = rememberFishGuideImage(request)
    LaunchedEffect(imageState.bitmap) {
        onBitmapReady?.invoke(imageState.bitmap)
    }

    val shape = RoundedCornerShape(cornerRadiusDp)
    val borderWidth = (if (isFocused) FishGuideR2Tokens.RING_BORDER_FOCUS else FishGuideR2Tokens.RING_BORDER_DEFAULT) * scaleFactor
    val innerShape = RoundedCornerShape((cornerRadiusDp - borderWidth.dp).coerceAtLeast(4.dp))
    val elevationDp = ((if (isFocused) 7f else 4f) * scaleFactor).dp

    Box(
        modifier = modifier
            .shadow(
                elevation = elevationDp,
                shape = shape,
                ambientColor = RingShadowColor,
                spotColor = RingShadowColor,
            )
            .clip(shape)
            .background(RingSurfaceMist)
            .then(
                if (isFocused) {
                    Modifier
                        .border(borderWidth.dp, RingGoldOuterBrush, shape)
                        .padding(borderWidth.dp)
                        .border(0.7.dp, Color.White.copy(alpha = 0.85f), innerShape)
                } else {
                    Modifier.border(borderWidth.dp, Color.White.copy(alpha = 0.92f), shape)
                },
            ),
        contentAlignment = Alignment.Center,
    ) {
        val bmp = imageState.bitmap
        val imgMod = if (isFocused) Modifier.fillMaxSize().clip(innerShape) else Modifier.fillMaxSize().clip(shape)
        if (bmp != null && !bmp.isRecycled) {
            Image(
                bitmap = bmp.asImageBitmap(),
                contentDescription = null,
                contentScale = ContentScale.Crop,
                alignment = Alignment.TopCenter,
                colorFilter = if (item.discovered) null else RingGrayscaleFilter,
                filterQuality = FilterQuality.Medium,
                modifier = imgMod,
            )
        } else {
            Box(
                modifier = imgMod.background(
                    if (item.discovered) {
                        Brush.verticalGradient(listOf(Color(0xFFD9EEED), Color(0xFFB5D8D7)))
                    } else {
                        Brush.verticalGradient(listOf(Color(0xFFE3E7E7), Color(0xFFCDD4D4)))
                    },
                ),
                contentAlignment = Alignment.Center,
            ) {
            androidx.compose.foundation.layout.Column(horizontalAlignment = Alignment.CenterHorizontally) {
                androidx.compose.material3.Icon(Icons.Rounded.SetMeal,rfTitle(153),Modifier.size((32*scaleFactor).dp),
                    tint=RingDeepInk.copy(alpha=.58f))
                Text(item.name, color = RingDeepInk, fontSize = (13f * scaleFactor).coerceIn(10f,16f).sp,
                    fontWeight = FontWeight.SemiBold, maxLines = 2, overflow = TextOverflow.Ellipsis,
                    textAlign = TextAlign.Center,modifier=Modifier.padding(horizontal=4.dp))
            }
            }
        }
    }
}
