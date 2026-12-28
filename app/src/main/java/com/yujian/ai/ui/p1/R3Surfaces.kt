package com.yujian.ai.ui.p1

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.requiredSize
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.wrapContentSize
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.material3.ripple
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.draw.scale
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.BlendMode
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.CompositingStrategy
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.yujian.ai.R

/**
 * Frozen Account R3 surfaces and reusable visual primitives.
 * All bitmaps reuse the 5 existing drawable-nodpi assets; vectors use Image to keep multi-stop fills intact.
 */
@Composable
internal fun R3LoginLake(modifier: Modifier = Modifier) {
    Box(
        modifier = modifier
            .fillMaxSize()
            .background(Color(0xFFE5F6F5)),
    ) {
        Image(
            painter = painterResource(R.drawable.p1_lake),
            contentDescription = null,
            modifier = Modifier.matchParentSize(),
            alignment = Alignment.TopCenter,
            contentScale = ContentScale.Crop,
        )
        Box(Modifier.matchParentSize().background(R3Brushes.lakeFog))
    }
}

/**
 * Blended morning-lake header fading into Aqua Glass water backdrop.
 * Pass `centerY = null` for water-only screens (A12 Privacy, A13 Change Password).
 */
@Composable
internal fun R3WaterHeader(
    centerY: Dp?,
    modifier: Modifier = Modifier,
) {
    BoxWithConstraints(
        modifier = modifier
            .fillMaxSize()
            .background(Color(0xFFE9F8F6))
            .graphicsLayer { clip = true },
    ) {
        val u = (maxWidth.value / 393f).coerceIn(0.85f, 1.35f)
        Image(
            painter = painterResource(R.drawable.p1_water),
            contentDescription = null,
            modifier = Modifier.matchParentSize(),
            contentScale = ContentScale.Crop,
        )
        Box(Modifier.matchParentSize().background(R3Brushes.wash))
        Box(Modifier.matchParentSize().background(R3Brushes.tide))
        if (centerY != null) {
            val fade = centerY + 141.dp * u
            val cap = centerY + 184.dp * u
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(fade)
                    .graphicsLayer(compositingStrategy = CompositingStrategy.Offscreen)
                    .drawWithContent {
                        drawContent()
                        drawRect(R3Brushes.fogface, blendMode = BlendMode.DstIn)
                    },
            ) {
                Box(
                    Modifier
                        .fillMaxSize()
                        .wrapContentSize(Alignment.TopCenter, unbounded = true),
                ) {
                    Image(
                        painter = painterResource(R.drawable.p1_lake),
                        contentDescription = null,
                        modifier = Modifier
                            .offset(y = centerY - 280.dp * u)
                            .size(393.dp * u, 874.dp * u),
                        contentScale = ContentScale.Crop,
                        alignment = Alignment.TopCenter,
                    )
                }
            }
            Box(
                Modifier
                    .fillMaxWidth()
                    .height(cap)
                    .background(R3Brushes.depth),
            )
        }
    }
}

/**
 * R3 circular glass portrait orb (diameter = 2 * radius).
 * Default NH07 artwork scales 120/88 inside the inner 88u circle to trim transparent padding;
 * real user photos MUST render with ContentScale.Crop without 1.364x scaling.
 */
@Composable
internal fun R3Portrait(
    radius: Dp,
    modifier: Modifier = Modifier,
    image: (@Composable BoxScope.() -> Unit)? = null,
) {
    val u = radius.value / 52f
    Box(
        modifier = modifier.size(radius * 2f),
        contentAlignment = Alignment.Center,
    ) {
        Image(
            painter = painterResource(R.drawable.p1a_orb_base),
            contentDescription = null,
            modifier = Modifier.requiredSize(106.dp * u),
        )
        Box(
            modifier = Modifier
                .size(88.dp * u)
                .clip(CircleShape),
            contentAlignment = Alignment.Center,
        ) {
            if (image == null) {
                R3DefaultPicture()
            } else {
                image()
            }
        }
        Image(
            painter = painterResource(R.drawable.p1a_orb_rim),
            contentDescription = null,
            modifier = Modifier.requiredSize(106.dp * u),
        )
    }
}

@Composable
internal fun R3DefaultPicture(modifier: Modifier = Modifier) {
    Image(
        painter = painterResource(R.drawable.nh07_default_avatar_3x_192),
        contentDescription = null,
        modifier = modifier
            .fillMaxSize()
            .scale(R3PortraitDefaults.NH07_INNER_SCALE),
        contentScale = ContentScale.Crop,
    )
}

/** Soft elliptical water ripple placed behind the lower edge of the R3 avatar orb. */
@Composable
internal fun R3Reflection(
    modifier: Modifier = Modifier,
    factor: Float = 1f,
) {
    Box(
        modifier = modifier.size(252.dp * factor, 42.dp * factor),
        contentAlignment = Alignment.Center,
    ) {
        Image(
            painter = painterResource(R.drawable.p1a_ripple),
            contentDescription = null,
            modifier = Modifier.matchParentSize(),
        )
    }
}

/** Pearl badge icon container preserving multi-stop vector gradients. */
@Composable
internal fun R3Pearl(
    iconRes: Int,
    modifier: Modifier = Modifier,
) {
    Box(
        modifier = modifier.size(38.dp),
        contentAlignment = Alignment.Center,
    ) {
        Image(
            painter = painterResource(R.drawable.p1a_pearl),
            contentDescription = null,
            modifier = Modifier.matchParentSize(),
        )
        Image(
            painter = painterResource(iconRes),
            contentDescription = null,
            modifier = Modifier.size(19.5.dp),
        )
    }
}

/** Shared R3 moss primary CTA button with top highlight arc and soft teal drop shadow. */
@Composable
internal fun R3PrimaryButton(
    text: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
    loading: Boolean = false,
    height: Dp = 53.dp,
    cornerRadius: Dp = 27.dp,
    dimWhenDisabled: Boolean = true,
    highlightArc: Boolean = true,
) {
    val shape = RoundedCornerShape(cornerRadius)
    val contentAlpha = if (!enabled && dimWhenDisabled) 0.55f else 1f
    Box(
        modifier = modifier
            .heightIn(min = height)
            .shadow(
                elevation = if (enabled) 10.dp else 0.dp,
                shape = shape,
                ambientColor = R3Brushes.shadowTint.copy(alpha = 0.25f),
                spotColor = R3Brushes.shadowTint.copy(alpha = 0.28f),
            )
            .clip(shape)
            .alpha(contentAlpha)
            .background(R3Brushes.moss)
            .border(1.dp, Color.White.copy(alpha = 0.90f), shape)
            .clickable(
                // Authentication CTAs deliberately accept taps to explain missing input.
                // Disabled edit/save actions must also be disabled in accessibility.
                enabled = !loading && (enabled || !dimWhenDisabled),
                role = Role.Button,
                interactionSource = remember { MutableInteractionSource() },
                indication = ripple(color = Color.White.copy(alpha = 0.28f)),
                onClick = onClick,
            ),
        contentAlignment = Alignment.Center,
    ) {
        Canvas(Modifier.matchParentSize()) {
            val w = size.width
            val h = size.height
            if (highlightArc && w > 24f && h > 12f) {
                val arc = Path().apply {
                    moveTo(10.dp.toPx(), h * 0.26f)
                    quadraticTo(w * 0.5f, -h * 0.09f, w - 8.dp.toPx(), h * 0.22f)
                }
                drawPath(
                    path = arc,
                    color = Color.White.copy(alpha = 0.18f),
                    style = Stroke(width = 0.85.dp.toPx(), cap = StrokeCap.Round),
                )
            }
        }
        Row(
            verticalAlignment = Alignment.CenterVertically,
            modifier = Modifier.padding(horizontal = 20.dp, vertical = 10.dp),
        ) {
            if (loading) {
                androidx.compose.material3.CircularProgressIndicator(
                    modifier = Modifier.size(18.dp),
                    color = Color.White,
                    strokeWidth = 2.dp,
                )
                Spacer(Modifier.width(10.dp))
            }
            Text(
                text = text,
                color = Color.White,
                fontSize = 17.sp,
                fontWeight = FontWeight.SemiBold,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }
    }
}

/** R3 centered top bar matching back arrow center (31, 63) and 20sp SemiBold #073C42 title. */
@Composable
internal fun R3TopBar(
    title: String,
    onBack: () -> Unit,
    modifier: Modifier = Modifier,
    backEnabled: Boolean = true,
) {
    Row(
        modifier = modifier
            .fillMaxWidth()
            .statusBarsPadding()
            .heightIn(min = 52.dp)
            .padding(horizontal = 7.dp, vertical = 2.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Box(
            modifier = Modifier
                .size(48.dp)
                .clip(CircleShape)
                .clickable(
                    enabled = backEnabled,
                    role = Role.Button,
                    onClick = onBack,
                )
                .semantics { contentDescription = "返回" }
                .testTag("r3_top_bar_back"),
            contentAlignment = Alignment.Center,
        ) {
            Image(
                painter = painterResource(R.drawable.p1_ic_back),
                contentDescription = null,
                modifier = Modifier.size(21.dp),
            )
        }
        Text(
            text = title,
            color = P1Colors.InkPrimary,
            fontSize = 20.sp,
            fontWeight = FontWeight.SemiBold,
            textAlign = TextAlign.Center,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.weight(1f),
        )
        Spacer(Modifier.size(48.dp))
    }
}

internal fun Modifier.r3SettingsGroup(corner: Dp = 25.dp): Modifier {
    val shape = RoundedCornerShape(corner)
    return shadow(
        elevation = 8.dp,
        shape = shape,
        ambientColor = R3Brushes.shadowTint.copy(alpha = 0.08f),
        spotColor = R3Brushes.shadowTint.copy(alpha = 0.12f),
    )
        .clip(shape)
        .background(R3Brushes.aurora)
        .border(1.1.dp, R3Brushes.thin, shape)
}

internal fun Modifier.r3FormPlate(): Modifier {
    val shape = RoundedCornerShape(32.dp)
    return shadow(
        elevation = 16.dp,
        shape = shape,
        ambientColor = R3Brushes.shadowTint.copy(alpha = 0.17f),
        spotColor = R3Brushes.shadowTint.copy(alpha = 0.22f),
    )
        .clip(shape)
        .background(R3Brushes.milk)
        .border(1.4.dp, Color.White.copy(alpha = 0.95f), shape)
}

internal fun Modifier.r3InputRow(): Modifier {
    val shape = RoundedCornerShape(18.dp)
    return clip(shape)
        .background(R3Brushes.fieldFill)
        .border(1.dp, R3Brushes.fieldBorder, shape)
}
