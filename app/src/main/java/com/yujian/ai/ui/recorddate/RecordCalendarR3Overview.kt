package com.yujian.ai.ui.recorddate

import com.yujian.ai.ui.feedback.*
import com.yujian.ai.ui.recorddate.journal.*

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxHeight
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
import androidx.compose.material.icons.rounded.ChevronRight
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Outline
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.TransformOrigin
import androidx.compose.ui.graphics.graphicsLayer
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
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.yujian.ai.ui.components.FishIllustration
import com.yujian.ai.ui.components.RemoteImage

private object EnvelopePocketShape : Shape {
    override fun createOutline(
        size: Size,
        layoutDirection: LayoutDirection,
        density: Density,
    ): Outline {
        val notchY = size.height * 0.16f
        val path = Path().apply {
            moveTo(0f, notchY)
            lineTo(size.width * 0.5f, 0f)
            lineTo(size.width, notchY)
            lineTo(size.width, size.height)
            lineTo(0f, size.height)
            close()
        }
        return Outline.Generic(path)
    }
}

/**
 * Bottom frosted capsule (`44:56` split):
 *  - Left: Top-3 confirmed species ranking (round avatar, name, count+"条"; NO rank numbers/dividers)
 *  - Right: Peak photo-fan envelope (clipped fan prints emerging behind triangular-notch front pocket)
 */
@Composable
internal fun R3OverviewCapsule(
    snapshot: R3PeriodSnapshot,
    metrics: RecordCalendarR3Math.Metrics,
    revealElapsedMs: Double?,
    fanElapsedMs: Double?,
    resolveImageUrl: (String?) -> String?,
    accessToken: String,
    cacheScopeTag: String,
    onPeakClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val shape = RoundedCornerShape(metrics.capsuleCornerDp.dp)
    val density = LocalDensity.current.density

    Box(
        modifier = modifier
            .fillMaxWidth()
            .height(metrics.capsuleHeightDp.dp)
            .shadow(
                elevation = 10.dp,
                shape = shape,
                ambientColor = Color(0x1C156964),
                spotColor = Color(0x1C156964),
                clip = false,
            )
            .clip(shape)
            .background(
                Brush.linearGradient(
                    listOf(Color(0x9AEFFFFA), Color(0x66FAFFFF)),
                ),
            )
            .border(1.dp, Color(0xB0FFFFFF), shape)
            .padding(9.dp)
            .testTag("r3_overview_capsule"),
    ) {
        Row(
            modifier = Modifier.fillMaxSize(),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            // Left: Top-3 species ranking (44%)
            R3SpeciesRankPane(
                topSpecies = snapshot.topSpecies,
                metrics = metrics,
                revealElapsedMs = revealElapsedMs,
                resolveImageUrl = resolveImageUrl,
                accessToken = accessToken,
                cacheScopeTag = cacheScopeTag,
                modifier = Modifier.weight(44f).fillMaxHeight(),
            )
            // Right: Peak photo-fan envelope (56%)
            R3PeakEnvelopePane(
                peak = snapshot.peak,
                metrics = metrics,
                revealElapsedMs = revealElapsedMs,
                fanElapsedMs = fanElapsedMs,
                resolveImageUrl = resolveImageUrl,
                accessToken = accessToken,
                cacheScopeTag = cacheScopeTag,
                densityPx = density,
                onClick = onPeakClick,
                modifier = Modifier.weight(56f).fillMaxHeight(),
            )
        }
    }
}

@Composable
private fun R3SpeciesRankPane(
    topSpecies: List<R3SpeciesRankEntry>,
    metrics: RecordCalendarR3Math.Metrics,
    revealElapsedMs: Double?,
    resolveImageUrl: (String?) -> String?,
    accessToken: String,
    cacheScopeTag: String,
    modifier: Modifier = Modifier,
) {
    Column(
        modifier = modifier
            .padding(start = 6.dp, end = 2.dp, top = 4.dp, bottom = 4.dp),
    ) {
        Text(
            text = "鱼获排行",
            color = R3Palette.InkPrimary,
            fontSize = 15.sp,
            fontWeight = FontWeight.Bold,
            maxLines = 1,
        )
        Spacer(Modifier.height(6.dp))
        if (topSpecies.isEmpty()) {
            Box(Modifier.weight(1f).fillMaxWidth(), contentAlignment = Alignment.CenterStart) {
                Text(
                    text = rfTitle(148),
                    color = Color(0xFF42625F),
                    fontSize = 12.5.sp,
                )
            }
        } else {
            Column(
                modifier = Modifier.weight(1f).fillMaxWidth(),
                verticalArrangement = Arrangement.spacedBy(8.dp, Alignment.CenterVertically),
            ) {
                topSpecies.forEachIndexed { idx, item ->
                    val reveal = revealElapsedMs?.let { RecordCalendarR3Math.evaluateStatReveal(3 + idx, it) }
                    val imgUrl = remember(item.avatarImageRef) { item.avatarImageRef?.let(resolveImageUrl) }
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .graphicsLayer {
                                if (reveal != null) {
                                    alpha = reveal.alpha.toFloat().coerceIn(0f, 1f)
                                    translationY = reveal.dyDp.dp.toPx()
                                }
                            }
                            .testTag("r3_rank_item_$idx"),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(if (metrics.isCompactWidth) 4.dp else 6.dp),
                    ) {
                        if (metrics.showAvatar) {
                            Box(
                                modifier = Modifier
                                    .size(metrics.avatarSizeDp.dp)
                                    .shadow(1.5.dp, CircleShape, ambientColor = Color(0x2B08312F), spotColor = Color(0x2B08312F), clip = false)
                                    .clip(CircleShape)
                                    .background(R3Palette.PhotoPlaceholderBg)
                                    .border(1.5.dp, Color.White, CircleShape),
                                contentAlignment = Alignment.Center,
                            ) {
                                if (!imgUrl.isNullOrBlank()) {
                                    RemoteImage(
                                        url = imgUrl,
                                        authToken = accessToken,
                                        cacheIdentity = "$cacheScopeTag:avatar:${item.avatarRecordId ?: item.speciesKey}",
                                        contentDescription = null,
                                        contentScale = ContentScale.Crop,
                                        modifier = Modifier.fillMaxSize(),
                                        placeholder = {
                                            FishIllustration(size = metrics.avatarSizeDp.dp * 0.65f, bodyColor = Color(0xFF4E838A))
                                        },
                                    )
                                } else {
                                    FishIllustration(size = metrics.avatarSizeDp.dp * 0.65f, bodyColor = Color(0xFF4E838A))
                                }
                            }
                        }
                        Text(
                            text = item.speciesName,
                            color = R3Palette.InkPrimary,
                            fontSize = if (metrics.isCompactWidth) 13.sp else 14.sp,
                            fontWeight = FontWeight.Medium,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                            modifier = Modifier.weight(1f),
                        )
                        Row(
                            verticalAlignment = Alignment.Bottom,
                            horizontalArrangement = Arrangement.spacedBy(1.dp),
                        ) {
                            Text(
                                text = item.count.toString(),
                                color = R3Palette.InkPrimary,
                                fontSize = if (metrics.isCompactWidth) 14.sp else 15.sp,
                                fontWeight = FontWeight.Bold,
                                maxLines = 1,
                            )
                            Text(
                                text = "条",
                                color = R3Palette.InkSecondary,
                                fontSize = 11.sp,
                                maxLines = 1,
                            )
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun R3PeakEnvelopePane(
    peak: R3PeakEnvelope,
    metrics: RecordCalendarR3Math.Metrics,
    revealElapsedMs: Double?,
    fanElapsedMs: Double?,
    resolveImageUrl: (String?) -> String?,
    accessToken: String,
    cacheScopeTag: String,
    densityPx: Float,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val envShape = RoundedCornerShape(19.dp)
    val fanPrints = peak.fanRecords.take(3)
    val dateReveal = revealElapsedMs?.let { RecordCalendarR3Math.evaluateStatReveal(6, it) }
    val numReveal = revealElapsedMs?.let { RecordCalendarR3Math.evaluateStatReveal(7, it) }

    BoxWithConstraints(
        modifier = modifier
            .clip(envShape)
            .background(
                Brush.linearGradient(
                    listOf(Color(0xFFC7EBE4), Color(0xFF96D6CC)),
                ),
            )
            .border(1.dp, Color(0xA6FFFFFF), envShape)
            .testTag("r3_peak_envelope")
            .semantics {
                contentDescription = if (peak.enabled) {
                    "${peak.dateLabel}，${peak.subtitle}，${peak.count}条鱼获，点击查看"
                } else {
                    peak.subtitle
                }
            }
            .clickable(
                enabled = peak.enabled,
                role = Role.Button,
                onClick = onClick,
            ),
    ) {
        val envW = maxWidth
        val envH = maxHeight

        // Inner fan window: MUST clip so emerging prints stay inside the envelope frame!
        Box(
            modifier = Modifier
                .fillMaxSize()
                .clip(envShape),
        ) {
            if (fanPrints.isNotEmpty()) {
                val baseConfigs = listOf(
                    Triple(0.05f, 0.14f, -13f),
                    Triple(0.26f, 0.06f, -4f),
                    Triple(0.51f, 0.13f, 14f),
                )
                val widthFractions = listOf(0.46f, if (fanPrints.size > 2) 0.49f else 0.46f, 0.46f)
                fanPrints.forEachIndexed { j, rec ->
                    val anchor = if (j == minOf(1, fanPrints.lastIndex)) rememberAnchor(rec, Part.Fan) else null
                    val (xFrac, yFrac, baseRot) = baseConfigs[j]
                    val wf = widthFractions[j]
                    val fanAnim = fanElapsedMs?.let { RecordCalendarR3Math.evaluateEnvelopeFan(j, it) }
                    val imgUrl = remember(rec.rawImageRef) { rec.rawImageRef?.let(resolveImageUrl) }
                    val printW = envW * wf
                    val printCorner = printW * 0.13f
                    val printShape = RoundedCornerShape(printCorner)
                    Box(
                        modifier = Modifier
                            .width(printW)
                            .aspectRatio(0.86f)
                            .graphicsLayer {
                                val baseTx = envW.value * xFrac * densityPx
                                val baseTy = envH.value * yFrac * densityPx
                                val animDy = (fanAnim?.dyDp?.toFloat() ?: 0f) * densityPx
                                val animRot = fanAnim?.extraDeg?.toFloat() ?: 0f
                                translationX = baseTx
                                translationY = baseTy + animDy
                                rotationZ = baseRot + animRot
                                alpha = fanAnim?.alpha?.toFloat()?.coerceIn(0f, 1f) ?: 1f
                                transformOrigin = TransformOrigin.Center
                            }
                            .tracked(anchor)
                            .shadow(
                                elevation = 3.dp,
                                shape = printShape,
                                ambientColor = Color(0x380A3231),
                                spotColor = Color(0x401B383A),
                                clip = false,
                            )
                            .clip(printShape)
                            .background(Color.White)
                            .padding(start = 4.dp, top = 4.dp, end = 4.dp, bottom = 7.dp),
                    ) {
                        Box(
                            modifier = Modifier
                                .fillMaxSize()
                                .clip(RoundedCornerShape(printCorner * 0.65f))
                                .background(R3Palette.PhotoPlaceholderBg),
                            contentAlignment = Alignment.Center,
                        ) {
                            if (!imgUrl.isNullOrBlank()) {
                                RemoteImage(
                                    url = imgUrl,
                                    authToken = accessToken,
                                    onLoadResult = { anchor?.ready = it },
                                    cacheIdentity = "$cacheScopeTag:fan:${rec.id}",
                                    contentDescription = null,
                                    contentScale = paperPhotoScale,
                                    modifier = Modifier.fillMaxSize().padding(printCorner * 0.65f * 0.30f),
                                    placeholder = {
                                        FishIllustration(size = printW * 0.5f, bodyColor = Color(0xFF4E838A))
                                    },
                                )
                            } else {
                                FishIllustration(size = printW * 0.5f, bodyColor = Color(0xFF4E838A))
                            }
                        }
                    }
                }
            }
        }

        // Front pocket with triangular notch (47% height at bottom)
        Box(
            modifier = Modifier
                .align(Alignment.BottomCenter)
                .fillMaxWidth()
                .fillMaxHeight(0.49f)
                .clip(EnvelopePocketShape)
                .background(
                    Brush.verticalGradient(
                        listOf(Color(0xFFF8FFFC), Color(0xFFD7F5EC)),
                    ),
                ),
        ) {
            // Subtle white fold highlight along top notch edge
            Canvas(Modifier.fillMaxSize()) {
                val notchY = size.height * 0.16f
                val p = Path().apply {
                    moveTo(0f, notchY + 0.5f)
                    lineTo(size.width * 0.5f, 0.5f)
                    lineTo(size.width, notchY + 0.5f)
                }
                drawPath(
                    path = p,
                    color = Color.White.copy(alpha = 0.85f),
                    style = androidx.compose.ui.graphics.drawscope.Stroke(width = 1.dp.toPx()),
                )
            }
            Row(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(start = 12.dp, end = 8.dp, top = 12.dp, bottom = 6.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Column(
                    modifier = Modifier
                        .weight(1f)
                        .graphicsLayer {
                            if (dateReveal != null) {
                                alpha = dateReveal.alpha.toFloat().coerceIn(0f, 1f)
                                translationY = dateReveal.dyDp.dp.toPx()
                            }
                        },
                ) {
                    Text(
                        text = peak.dateLabel,
                        color = R3Palette.InkPrimary,
                        fontSize = if (metrics.isNarrow344) 14.sp else 17.sp,
                        fontWeight = FontWeight.Bold,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                    Text(
                        text = when (peak.subtitle) {
                    "本月暂无鱼获" -> rfTitle(146)
                    "全年暂无鱼获" -> rfTitle(147)
                    else -> peak.subtitle
                },
                        color = Color(0xFF446762),
                        fontSize = 11.5.sp,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
                if (peak.enabled && peak.count > 0) {
                    Spacer(Modifier.width(4.dp))
                    Box(
                        modifier = Modifier
                            .graphicsLayer {
                                if (numReveal != null) {
                                    alpha = numReveal.alpha.toFloat().coerceIn(0f, 1f)
                                    translationY = numReveal.dyDp.dp.toPx()
                                }
                            }
                            .widthIn(min = 43.dp)
                            .height(43.dp)
                            .background(
                                Brush.linearGradient(listOf(Color(0xFFFFFAE5), Color(0xFFFFE5AA))),
                                RoundedCornerShape(100.dp),
                            )
                            .border(1.dp, Color(0xFFE3BC67), RoundedCornerShape(100.dp))
                            .border(2.dp, Color(0x88FFFFFF), RoundedCornerShape(100.dp))
                            .padding(horizontal = 6.dp),
                        contentAlignment = Alignment.Center,
                    ) {
                        Row(
                            verticalAlignment = Alignment.Bottom,
                            horizontalArrangement = Arrangement.spacedBy(1.dp),
                        ) {
                            Text(
                                text = peak.count.toString(),
                                color = Color(0xFF7A4A14),
                                fontSize = 19.sp,
                                fontWeight = FontWeight.Bold,
                                maxLines = 1,
                            )
                            Text(
                                text = "条",
                                color = Color(0xFF7A4A14),
                                fontSize = 10.sp,
                                fontWeight = FontWeight.Medium,
                                maxLines = 1,
                                modifier = Modifier.padding(bottom = 2.dp),
                            )
                        }
                    }
                    if (!metrics.isNarrow344) {
                        Icon(
                            imageVector = Icons.Rounded.ChevronRight,
                            contentDescription = null,
                            tint = Color(0xFF467571),
                            modifier = Modifier.padding(start = 2.dp).size(16.dp),
                        )
                    }
                }
            }
        }
    }
}
