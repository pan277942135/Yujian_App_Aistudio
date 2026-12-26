package com.yujian.ai.ui.designsystem.components

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.ChevronRight
import androidx.compose.material.icons.rounded.LocationOn
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.yujian.ai.catches.RemoteCatch
import com.yujian.ai.ui.components.FishIllustration
import com.yujian.ai.ui.components.RemoteImage
import com.yujian.ai.ui.imagery.FishPhotoBoundingBox
import com.yujian.ai.ui.mycatches.FishRecordPresentation
import com.yujian.ai.ui.mycatches.resolveArchiveCardSecondaryLines
import com.yujian.ai.ui.theme.CardWhite
import com.yujian.ai.ui.theme.DeepInk
import com.yujian.ai.ui.theme.FishGreen
import com.yujian.ai.ui.theme.MutedInk
import com.yujian.ai.ui.theme.SoftWater

private val ArchiveHeadlineInk = Color(0xFF073F42)
private val ArchiveSecondaryInk = Color(0xFF225B5D)
private val ArchivePhotoBackdrop = Color(0xFFD8F0EE)
private val ArchiveCardShadow = Color(0x12073F42)

@Composable
fun YuJianFishRecordRowCard(
    record: RemoteCatch,
    presentation: FishRecordPresentation,
    accessToken: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    archiveR3Style: Boolean = false,
    thumbnailWidth: Dp = 104.dp,
    thumbnailHeight: Dp = 82.dp,
    isCompactLayout: Boolean = false,
    nameFontSizeSp: Float = 18f,
    measureFontSizeSp: Float = 15f,
    unitFontSizeSp: Float = 13f,
    hideDate: Boolean = false,
    sharedDayLocation: String? = null,
    timeFallbackLabel: String? = null,
    fishBoundingBox: FishPhotoBoundingBox? = null,
    fishSubjectAmbiguous: Boolean = false,
    cacheIdentity: String? = null,
    photoModifier: Modifier = Modifier,
) {
    if (archiveR3Style) {
        ArchiveR3FishRecordRowCard(
            record = record,
            presentation = presentation,
            accessToken = accessToken,
            onClick = onClick,
            modifier = modifier,
            photoModifier = photoModifier,
            thumbnailWidth = thumbnailWidth,
            thumbnailHeight = thumbnailHeight,
            isCompactLayout = isCompactLayout,
            nameFontSizeSp = nameFontSizeSp,
            measureFontSizeSp = measureFontSizeSp,
            unitFontSizeSp = unitFontSizeSp,
            hideDate = hideDate,
            sharedDayLocation = sharedDayLocation,
            timeFallbackLabel = timeFallbackLabel,
            fishBoundingBox = fishBoundingBox,
            fishSubjectAmbiguous = fishSubjectAmbiguous,
            cacheIdentity = cacheIdentity,
        )
        return
    }
    Column(
        modifier = modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(18.dp))
            .background(CardWhite.copy(alpha = 0.90f))
            .clickable(onClick = onClick)
            .padding(10.dp),
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Box(
                modifier = Modifier
                    .size(82.dp)
                    .clip(RoundedCornerShape(14.dp))
                    .background(SoftWater),
                contentAlignment = Alignment.Center,
            ) {
                RemoteImage(
                    url = presentation.imageUrl,
                    authToken = accessToken,
                    modifier = Modifier.size(82.dp),
                    contentDescription = "${presentation.speciesName} 鱼获照片",
                    contentScale = ContentScale.Crop,
                    placeholder = {
                        FishIllustration(size = 50.dp, bodyColor = FishGreen.copy(alpha = 0.62f))
                    },
                )
            }
            Spacer(Modifier.width(14.dp))
            Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text(
                        presentation.speciesName,
                        color = DeepInk,
                        fontSize = 17.sp,
                        fontWeight = FontWeight.SemiBold,
                        maxLines = 1,
                        modifier = Modifier.weight(1f),
                    )
                    presentation.annotations.firstOrNull()?.let { YuJianAchievementAnnotation(it) }
                }
                presentation.measurementLabel?.let { Text(it, color = DeepInk.copy(alpha = 0.82f), fontSize = 12.sp) }
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    presentation.location?.let { Text(it, color = MutedInk, fontSize = 11.sp, maxLines = 1, modifier = Modifier.weight(1f)) }
                    if (!hideDate) {
                        Text(presentation.dateLabel, color = MutedInk, fontSize = 11.sp)
                    }
                }
            }
            Text("›", color = MutedInk, fontSize = 28.sp, modifier = Modifier.widthIn(min = 24.dp))
        }
    }
}

@Composable
private fun ArchiveR3FishRecordRowCard(
    record: RemoteCatch,
    presentation: FishRecordPresentation,
    accessToken: String,
    onClick: () -> Unit,
    modifier: Modifier,
    photoModifier: Modifier,
    thumbnailWidth: Dp,
    thumbnailHeight: Dp,
    isCompactLayout: Boolean,
    nameFontSizeSp: Float,
    measureFontSizeSp: Float,
    unitFontSizeSp: Float,
    hideDate: Boolean,
    sharedDayLocation: String?,
    timeFallbackLabel: String?,
    fishBoundingBox: FishPhotoBoundingBox?,
    fishSubjectAmbiguous: Boolean,
    cacheIdentity: String?,
) {
    val shape = RoundedCornerShape(19.dp)
    val fontScale = LocalDensity.current.fontScale
    val badge = presentation.annotations.firstOrNull()
    val wrapBadgeBelow = isCompactLayout || fontScale >= 1.2f
    val secondary = remember(presentation, sharedDayLocation, timeFallbackLabel) {
        resolveArchiveCardSecondaryLines(
            presentation = presentation,
            sharedDayLocation = sharedDayLocation,
            timeFallback = timeFallbackLabel,
        )
    }
    val measurementText = remember(secondary.measurement, measureFontSizeSp, unitFontSizeSp) {
        secondary.measurement?.let { raw ->
            buildStyledMeasurement(raw, measureFontSizeSp, unitFontSizeSp)
        }
    }

    Box(
        modifier = modifier
            .fillMaxWidth()
            .testTag("archive_catch_card_${record.id}")
            .drawBehind {
                val radiusPx = 19.dp.toPx()
                val offsetY = 4.dp.toPx()
                drawRoundRect(
                    color = ArchiveCardShadow,
                    topLeft = Offset(0f, offsetY),
                    size = Size(size.width, size.height),
                    cornerRadius = CornerRadius(radiusPx, radiusPx),
                )
            }
            .clip(shape)
            .background(
                brush = Brush.verticalGradient(
                    0.0f to Color(0xA3FFFFFF),
                    0.78f to Color(0x6EF0FFFF),
                    1.0f to Color(0x85E7FFFF),
                ),
            )
            .drawBehind {
                val strokeWidth = 1.dp.toPx()
                val inset = strokeWidth / 2f
                val radiusPx = (19.dp.toPx() - inset).coerceAtLeast(0f)
                drawRoundRect(
                    brush = Brush.verticalGradient(
                        0.0f to Color.White.copy(alpha = 0.78f),
                        0.55f to Color.White.copy(alpha = 0.60f),
                        1.0f to Color.White.copy(alpha = 0.44f),
                    ),
                    topLeft = Offset(inset, inset),
                    size = Size(size.width - strokeWidth, size.height - strokeWidth),
                    cornerRadius = CornerRadius(radiusPx, radiusPx),
                    style = Stroke(width = strokeWidth),
                )
            }
            .clickable(onClick = onClick)
            .heightIn(min = 98.dp)
            .padding(start = 8.dp, top = 8.dp, bottom = 8.dp, end = 10.dp),
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Box(
                modifier = Modifier
                    .size(width = thumbnailWidth, height = thumbnailHeight)
                    .then(photoModifier)
                    .clip(RoundedCornerShape(14.dp))
                    .background(ArchivePhotoBackdrop),
                contentAlignment = Alignment.Center,
            ) {
                RemoteImage(
                    url = presentation.imageUrl,
                    authToken = accessToken,
                    modifier = Modifier.fillMaxSize(),
                    contentDescription = "${presentation.speciesName} 鱼获照片",
                    contentScale = ContentScale.Fit,
                    cacheIdentity = cacheIdentity ?: record.id,
                    smartFishPhoto = true,
                    fishBoundingBox = fishBoundingBox,
                    fishSubjectAmbiguous = fishSubjectAmbiguous,
                    fishPhotoSourceVersion = cacheIdentity ?: "${record.id}:${record.imageUrl}",
                    fishSubjectRetentionThreshold = 1.0f,
                    placeholder = {
                        FishIllustration(size = 44.dp, bodyColor = FishGreen.copy(alpha = 0.56f))
                    },
                )
            }
            Spacer(Modifier.width(11.dp))
            Column(
                modifier = Modifier.weight(1f),
                verticalArrangement = Arrangement.spacedBy(3.dp),
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                ) {
                    Text(
                        text = presentation.speciesName,
                        color = ArchiveHeadlineInk,
                        fontSize = nameFontSizeSp.sp,
                        lineHeight = (nameFontSizeSp + 4f).sp,
                        fontWeight = FontWeight.SemiBold,
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.weight(1f, fill = false),
                    )
                    if (badge != null && !wrapBadgeBelow) {
                        YuJianArchiveGrowthBadge(annotation = badge)
                    }
                }
                if (measurementText != null) {
                    Text(
                        text = measurementText,
                        color = ArchiveSecondaryInk,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
                if (secondary.location != null) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(2.dp),
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.LocationOn,
                            contentDescription = null,
                            tint = ArchiveSecondaryInk.copy(alpha = 0.80f),
                            modifier = Modifier.size(13.dp),
                        )
                        Text(
                            text = secondary.location,
                            color = ArchiveSecondaryInk.copy(alpha = 0.88f),
                            fontSize = 12.sp,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                    }
                } else if (secondary.timeFallback != null) {
                    Text(
                        text = secondary.timeFallback,
                        color = ArchiveSecondaryInk.copy(alpha = 0.88f),
                        fontSize = unitFontSizeSp.sp,
                        maxLines = 1,
                    )
                }
                if (!hideDate && presentation.dateLabel.isNotBlank()) {
                    Text(
                        text = presentation.dateLabel,
                        color = ArchiveSecondaryInk.copy(alpha = 0.72f),
                        fontSize = 11.sp,
                        maxLines = 1,
                    )
                }
                if (badge != null && wrapBadgeBelow) {
                    Spacer(Modifier.height(1.dp))
                    YuJianArchiveGrowthBadge(annotation = badge)
                }
            }
            Spacer(Modifier.width(4.dp))
            Box(
                modifier = Modifier.size(width = 14.dp, height = 20.dp),
                contentAlignment = Alignment.Center,
            ) {
                Icon(
                    imageVector = Icons.Rounded.ChevronRight,
                    contentDescription = null,
                    tint = ArchiveSecondaryInk.copy(alpha = 0.58f),
                    modifier = Modifier.size(18.dp),
                )
            }
        }
    }
}

private fun buildStyledMeasurement(
    raw: String,
    valueSp: Float,
    unitSp: Float,
) = buildAnnotatedString {
    val unitTokens = Regex("(cm|kg|·)")
    var cursor = 0
    unitTokens.findAll(raw).forEach { match ->
        if (match.range.first > cursor) {
            pushStyle(SpanStyle(fontSize = valueSp.sp, fontWeight = FontWeight.Medium))
            append(raw.substring(cursor, match.range.first))
            pop()
        }
        pushStyle(
            SpanStyle(
                fontSize = unitSp.sp,
                fontWeight = FontWeight.Normal,
                color = ArchiveSecondaryInk.copy(alpha = 0.88f),
            ),
        )
        append(match.value)
        pop()
        cursor = match.range.last + 1
    }
    if (cursor < raw.length) {
        pushStyle(SpanStyle(fontSize = valueSp.sp, fontWeight = FontWeight.Medium))
        append(raw.substring(cursor))
        pop()
    }
}
