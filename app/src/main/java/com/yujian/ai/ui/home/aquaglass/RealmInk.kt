package com.yujian.ai.ui.home.aquaglass

import androidx.compose.runtime.remember
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.FilterQuality
import androidx.compose.ui.unit.IntSize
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

internal data class RealmFooter(val front: Float, val back: Float, val inset: Float, val lens: Float)

// Centre text on the dot track. Reserve the taller back face for both sides
// so the camera and its capture anchor stay fixed throughout the flip.
internal fun realmFooter(height: Float, bottom: Float, unit: Float, pageLine: Float, captionLine: Float): RealmFooter {
    val lift = ((pageLine - unit * 3.93f) / 2f).coerceAtLeast(0f)
    val front = height * .782f - lift
    val back = maxOf(height * .79f - lift, height * .695f + unit * 68f)
    val available = height - back - pageLine - unit * 8f - height * .009f - captionLine
    val diameter = minOf(unit * 86.46f, height * .108f)
    val inset = minOf(realmShutterInset(height, bottom, unit), available - diameter)
        .coerceAtLeast(bottom + unit * 3f)
    return RealmFooter(front, back, inset, minOf(diameter, (available - inset).coerceAtLeast(48f)))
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

// A small sample of the matching section of the lake is the frosted
// underlay. Neither the window nor the animated fish layer is read back.
@Composable
internal fun Modifier.lakeGlass(art: RealmArt?, tall: Boolean): Modifier {
    val frost = remember(art?.sky, art?.lake, tall) {
        art?.let {
            val sky = it.sky
            val top = (sky.height * it.lake.end * .265f / .352f).toInt()
            val bottom = (sky.height * it.lake.end * (if (tall) .306f else .311f) / .352f).toInt()
            val area = android.graphics.Rect((sky.width * .617f).toInt(), top, (sky.width * .936f).toInt(), bottom)
            val sample = android.graphics.Bitmap.createBitmap(13, 5, android.graphics.Bitmap.Config.ARGB_8888)
            android.graphics.Canvas(sample).drawBitmap(sky, area, android.graphics.Rect(0, 0, 13, 5),
                android.graphics.Paint(android.graphics.Paint.FILTER_BITMAP_FLAG))
            sample.asImageBitmap()
        }
    }
    return this.drawBehind {
        if (frost != null) drawImage(frost, dstSize = IntSize(size.width.toInt(), size.height.toInt()),
            filterQuality = FilterQuality.Medium)
    }
}

internal fun realmPhotoTitleSize(name: String, wide: Boolean): Float = when {
    name.codePointCount(0, name.length) > 4 -> 31.44f
    wide -> 42.05f
    else -> 57.38f
}


// In the frozen DOM the mode selector belongs to the front face. The
// visible side also owns accessibility and tap targets during a drag.
internal fun realmShowsSchoolSelector(playable: Boolean, photoFace: Boolean) =
    playable && !photoFace

internal enum class PhotoGlyph { Lake, Expand }

@Composable
internal fun RealmPhotoGlyph(glyph: PhotoGlyph, unit: Dp) {
    Canvas(Modifier.size(unit * 18.86f)) {
        val u = size.width / 24f
        val path = Path().apply {
            if (glyph == PhotoGlyph.Lake) {
                moveTo(2*u,12*u)
                quadraticTo(11*u,0f,21*u,18*u)
                lineTo(21*u,6*u)
                quadraticTo(12*u,22*u,2*u,12*u)
                close()
            } else {
                moveTo(14*u,4*u); lineTo(20*u,4*u); lineTo(20*u,10*u)
                moveTo(20*u,4*u); lineTo(13*u,11*u)
                moveTo(10*u,20*u); lineTo(4*u,20*u); lineTo(4*u,14*u)
                moveTo(4*u,20*u); lineTo(11*u,13*u)
            }
        }
        drawPath(path, Color.White, style = Stroke(1.6f*u, cap = StrokeCap.Round))
        if (glyph == PhotoGlyph.Lake) drawCircle(Color.White, .9f*u, Offset(6*u,12*u))
    }
}

@Composable
internal fun RealmPhotoDate(stamp: String, unit: Dp) {
    Text(stamp, color = Color.White, maxLines = 2, overflow = TextOverflow.Ellipsis,
        style = TextStyle(fontFamily = FontFamily.Serif, fontWeight = FontWeight.Medium,
            fontSize = (unit * 17.69f).value.sp, lineHeight = 1.42.em,
            shadow = Shadow(Color(0xaa092027), Offset(0f, 2f), 5f)))
}
