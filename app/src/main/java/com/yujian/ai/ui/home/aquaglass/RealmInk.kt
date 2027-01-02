package com.yujian.ai.ui.home.aquaglass

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.*
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.Shadow
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.rotate
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.em
import androidx.compose.ui.unit.sp

// The NH07 bitmap has a 140 px opaque portrait on a 192 px transparent
// canvas. Crop that margin only on R3, without scaling the remote portrait,
// touch target or accessibility bounds.
internal fun realmDefaultPortrait(): Modifier = Modifier.clip(CircleShape).graphicsLayer {
    scaleX = 192f / 140f
    scaleY = scaleX
}

internal fun realmShutterInset(height: Float, bottomInset: Float, unit: Float): Float =
    maxOf(height * .044f + unit * 4f, bottomInset + unit * 3f)

@Composable
internal fun RealmInk(
    text: String, size: Dp, modifier: Modifier = Modifier,
    bold: Boolean = false, dark: Boolean = false, number: Boolean = false
) {
    val density = LocalDensity.current.density
    Text(text, modifier, maxLines = 1, overflow = TextOverflow.Ellipsis,
        color = if (dark) Color(0xff073c3f) else Color.White,
        style = TextStyle(
            fontSize = size.value.sp,
            fontWeight = if (bold) FontWeight(650) else FontWeight.Medium,
            lineHeight = if (number) 1.1.em else 1.32.em,
            letterSpacing = if (number) (-.04).em else 0.em,
            shadow = if (dark) null else Shadow(Color(0xaa092027), Offset(0f, density), 4 * density)
        ))
}

@Composable
internal fun RealmHeading(unit: Dp, modifier: Modifier) {
    Row(modifier, verticalAlignment = Alignment.CenterVertically) {
        val font = (unit * 24).value.sp
        Text("我的鱼境", Modifier.drawBehind {
            val u = unit.toPx()
            val center = Offset(size.width / 2, size.height - 1.5f * u)
            rotate(-4f, center) {
                drawArc(Color(0xffffecc0), 186f, 168f, false,
                    Offset(size.width * .13f, center.y), Size(size.width * .74f, 6.3f * u),
                    style = Stroke(1.6f * u, cap = StrokeCap.Round))
            }
        }, color = Color.White, maxLines = 1, style = TextStyle(
            fontSize = font, lineHeight = 1.35.em, fontWeight = FontWeight.SemiBold,
            fontFamily = FontFamily.Serif, letterSpacing = .06.em,
            shadow = Shadow(Color(0xcc041f26), Offset(0f, 2f), 9f)))
        Spacer(Modifier.width(unit * 10.2f))
        RealmChevron(unit * 16.9f, true)
    }
}

@Composable
internal fun RealmChevron(side: Dp, down: Boolean) {
    Canvas(Modifier.size(side)) {
        val u = size.width / 16
        rotate(if (down) 90f else 0f) {
            val chevron = Path().apply {
                moveTo(6 * u, 3 * u)
                lineTo(11 * u, 8 * u)
                lineTo(6 * u, 13 * u)
            }
            drawPath(chevron, Color.White.copy(.94f), style = Stroke(1.35f * u, cap = StrokeCap.Round))
        }
    }
}

@Composable
internal fun TurnHint(unit: Dp) {
    Canvas(Modifier.size(unit * 15)) {
        val u = size.width / 16
        repeat(2) { i ->
            rotate(180f * i) {
                val stroke = Stroke(1.3f * u, cap = StrokeCap.Round)
                drawArc(Color.White, 180f, 148f, false, Offset(2 * u, 2 * u),
                    Size(12 * u, 12 * u), style = stroke)
                val tip = Path().apply {
                    moveTo(10 * u, 5 * u)
                    lineTo(13.5f * u, 5.5f * u)
                    lineTo(14 * u, 2 * u)
                }
                drawPath(tip, Color.White, style = stroke)
            }
        }
    }
}

internal fun realmUsesDarkInk(lake: Lake?, photo: Boolean): Boolean =
    !photo && lake == Lake.Valley
