package com.yujian.ai.ui.p1

import android.graphics.BitmapFactory
import androidx.compose.animation.core.CubicBezierEasing
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.size
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import com.yujian.ai.R

/** Frozen P1 sRGB visual tokens (reference viewport 393×872). */
internal object P1Colors {
    val InkPrimary = Color(0xFF073C42)
    val InkSecondary = Color(0xFF40686B)
    val InkMuted = Color(0xFF4E7073)
    val InkDeep = Color(0xFF063E43)
    val ActionTeal = Color(0xFF006E66)
    val WarningCoral = Color(0xFF9E432D)
    val SoftWhiteRim = Color(0xF2FFFFFF)
    val GlassCardFill = Color(0xDDF4FFFD)
    val GlassCardFillStrong = Color(0xEEFAFFFE)

    val LakeFogBrush: Brush = Brush.verticalGradient(
        0.0f to Color(0x1FF3FDFB),
        0.42f to Color(0x00EFFFFF),
        0.74f to Color(0x99B2F6ED),
        1.0f to Color(0x78CEFBF9),
    )

    val WaterWashBrush: Brush = Brush.verticalGradient(
        0.0f to Color(0x28F3FDFB),
        0.35f to Color(0x18E6FBF8),
        0.78f to Color(0x55C8F5EF),
        1.0f to Color(0x7ABCF1EC),
    )

    val FormMilkBrush: Brush = Brush.verticalGradient(
        0.0f to Color(0xFAFAFFFE),
        0.38f to Color(0xF2EDFCF9),
        0.76f to Color(0xDEE2FDF9),
        1.0f to Color(0xBFD6FCF8),
    )

    val MossPrimaryBrush: Brush = Brush.linearGradient(
        colors = listOf(
            Color(0xFF078E83),
            Color(0xFF006F6C),
            Color(0xFF025359),
        ),
    )
}

internal object P1Motion {
    const val FORM_SWITCH_MS = 330
    const val PROMPT_ENTER_DELAY_MS = 530
    const val PROMPT_ENTER_MS = 310
    const val PROMPT_DISMISS_MS = 325
    const val AVATAR_EXPAND_MS = 380
    val FormEase = CubicBezierEasing(0.21f, 0.77f, 0.20f, 1f)
}

/** Morning-lake backdrop for Auth R3 (A01/A02/A07/A08). */
@Composable
internal fun P1MorningLakeBackdrop(modifier: Modifier = Modifier) {
    Box(modifier = modifier.fillMaxSize().background(Color(0xFFE5F6F5))) {
        Image(
            painter = painterResource(R.drawable.p1_lake),
            contentDescription = null,
            modifier = Modifier.fillMaxSize(),
            contentScale = ContentScale.Crop,
        )
        Box(modifier = Modifier.fillMaxSize().background(P1Colors.LakeFogBrush))
    }
}

/** Static Aqua Glass water backdrop for Settings & Privacy (S01–S19). */
@Composable
internal fun P1WaterBackdrop(modifier: Modifier = Modifier) {
    Box(modifier = modifier.fillMaxSize().background(Color(0xFFE9F8F6))) {
        Image(
            painter = painterResource(R.drawable.p1_water),
            contentDescription = null,
            modifier = Modifier.fillMaxSize(),
            contentScale = ContentScale.Crop,
        )
        Box(modifier = Modifier.fillMaxSize().background(P1Colors.WaterWashBrush))
    }
}

internal enum class P1BadgeHalf {
    SECURITY_SHIELD,
    PRIVACY_DROP,
}

/**
 * Draws either half of the frozen 1200×600 `p1_badge.webp` split sprite:
 * left 600×600 = security shield (S02), right 600×600 = privacy water drop (S03).
 */
@Composable
internal fun P1BadgeHalfIcon(
    half: P1BadgeHalf,
    contentDescription: String?,
    modifier: Modifier = Modifier,
    size: Dp = 88.dp,
) {
    val context = LocalContext.current
    val sprite = remember(context) {
        runCatching {
            BitmapFactory.decodeResource(context.resources, R.drawable.p1_badge)?.asImageBitmap()
        }.getOrNull()
    }
    if (sprite == null) {
        Box(modifier = modifier.size(size))
        return
    }
    val halfWidth = sprite.width / 2
    val srcOffset = when (half) {
        P1BadgeHalf.SECURITY_SHIELD -> IntOffset(0, 0)
        P1BadgeHalf.PRIVACY_DROP -> IntOffset(halfWidth, 0)
    }
    val srcSize = IntSize(halfWidth, sprite.height)
    val a11yModifier = if (!contentDescription.isNullOrBlank()) {
        modifier.semantics { this.contentDescription = contentDescription }
    } else {
        modifier
    }
    Canvas(modifier = a11yModifier.size(size)) {
        drawImage(
            image = sprite,
            srcOffset = srcOffset,
            srcSize = srcSize,
            dstOffset = IntOffset.Zero,
            dstSize = IntSize(this.size.width.toInt().coerceAtLeast(1), this.size.height.toInt().coerceAtLeast(1)),
        )
    }
}
