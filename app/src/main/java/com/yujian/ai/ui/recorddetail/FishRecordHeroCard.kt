package com.yujian.ai.ui.recorddetail

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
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
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.KeyboardArrowRight
import androidx.compose.material.icons.rounded.Flip
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.material3.minimumInteractiveComponentSize
import androidx.compose.material3.ripple
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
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
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.yujian.ai.catches.RemoteCatch
import com.yujian.ai.ui.components.FishPhotoErrorPlaceholder
import com.yujian.ai.ui.components.RemoteImage
import com.yujian.ai.ui.designsystem.color.YuJianColors
import com.yujian.ai.ui.designsystem.components.YuJianGlassCard
import com.yujian.ai.ui.designsystem.components.YuJianIconAction
import com.yujian.ai.ui.designsystem.components.YuJianIconActionFamily
import com.yujian.ai.ui.designsystem.components.YuJianIconActionTone
import com.yujian.ai.ui.designsystem.glass.YuJianGlassLevel
import com.yujian.ai.ui.designsystem.typography.YuJianTypography
import com.yujian.ai.ui.home.aquaglass.CatchDetailTransitionTimings

/**
 * KF00 V2 Detail Hero Card (`Catch_Detail_V2.png` + `02_CONTRACT.md` §4–§5):
 * - 22 dp rounded card, 1 dp crisp white highlight rim, subtle bottom-left scrim.
 * - Species name `22.sp` bold white + single meta row + bottom-right translucent dark glass `编辑 >` pill.
 * - Large font (`>= 1.3x`) or narrow width (`< 300 dp`) moves metadata cleanly below the photo.
 * - Real 360 ms 3D Y-axis flip between A (source photo) and B (saved fish memory); text never mirrors.
 * - Photo tap is strictly decoupled from `编辑 >` so accidental taps never open the editor.
 */
@Composable
fun FishRecordHeroCard(
    record: RemoteCatch,
    imageUrl: String?,
    bsideUrl: String?,
    showBside: Boolean,
    canFlip: Boolean,
    bsideReloadToken: Int,
    accessToken: String,
    heroHeight: Dp,
    heroWidthDp: Int = 353,
    fontScale: Float = 1f,
    suppressPhoto: Boolean = false,
    metaAlpha: Float = 1f,
    reduceMotion: Boolean = false,
    onEdit: () -> Unit,
    onFlip: () -> Unit,
    onBsideLoadResult: (Boolean) -> Unit,
    onTargetPhotoRectChanged: ((Rect, Float) -> Unit)? = null,
    onFirstPhotoDrawn: (() -> Unit)? = null,
    onIntrinsicSize: ((Int, Int) -> Unit)? = null,
) {
    val metadata = FishRecordDetailPresentation.heroMetadata(record)
    val metaLine = FishRecordDetailPresentation.heroMetaLine(record)
    val heroCornerDp = 22.dp
    val heroShape = RoundedCornerShape(heroCornerDp)
    val density = LocalDensity.current
    val cornerPx = with(density) { heroCornerDp.toPx() }
    val placeMetaBelow = fontScale >= 1.3f || heroWidthDp < 300

    // Single Animatable driving continuous 3D Y-axis flip (0° = A, 180° = B).
    val flipAngle = remember(record.id) { Animatable(if (showBside && canFlip) 180f else 0f) }
    LaunchedEffect(showBside, canFlip, reduceMotion) {
        val target = if (showBside && canFlip) 180f else 0f
        if (reduceMotion) {
            flipAngle.snapTo(target)
        } else {
            flipAngle.animateTo(
                targetValue = target,
                animationSpec = tween(
                    durationMillis = CatchDetailTransitionTimings.FLIP_MS,
                    easing = FastOutSlowInEasing,
                ),
            )
        }
    }

    val angle = flipAngle.value
    val renderBsideFace = canFlip && angle >= 90f
    val displayedUrl = if (renderBsideFace) bsideUrl else imageUrl
    val mediaMode = FishRecordHeroMediaPolicy.mode(renderBsideFace)

    Column(modifier = Modifier.fillMaxWidth()) {
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .height(heroHeight)
                .graphicsLayer {
                    rotationY = angle
                    cameraDistance = 12f * density.density
                }
                .onGloballyPositioned { coords ->
                    onTargetPhotoRectChanged?.invoke(coords.boundsInRoot(), cornerPx)
                }
                .clip(heroShape),
        ) {
            // Keep inner face upright on B side so neither the image nor overlay copy is mirrored.
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .graphicsLayer {
                        rotationY = if (renderBsideFace) 180f else 0f
                    },
            ) {
                Box(
                    modifier = Modifier
                        .fillMaxSize()
                        .graphicsLayer { alpha = if (suppressPhoto) 0f else 1f },
                ) {
                    RemoteImage(
                        url = displayedUrl,
                        authToken = accessToken,
                        modifier = Modifier.fillMaxSize(),
                        contentDescription = if (renderBsideFace) {
                            "${metadata.speciesName} 鱼获记忆"
                        } else {
                            "${metadata.speciesName} 鱼获照片"
                        },
                        contentScale = if (mediaMode == FishRecordHeroImageMode.EVIDENCE_FIT) {
                            ContentScale.Fit
                        } else {
                            ContentScale.Crop
                        },
                        preserveEvidenceWithFitBackdrop = mediaMode == FishRecordHeroImageMode.EVIDENCE_FIT,
                        trimVerifiedLetterbox = mediaMode == FishRecordHeroImageMode.EVIDENCE_FIT,
                        smartFishPhoto = !renderBsideFace,
                        fishPhotoSourceVersion = record.id,
                        reloadToken = if (renderBsideFace) bsideReloadToken else 0,
                        onIntrinsicSize = if (!renderBsideFace) onIntrinsicSize else null,
                        onLoadResult = { loaded ->
                            if (renderBsideFace) {
                                onBsideLoadResult(loaded)
                            } else if (loaded) {
                                onFirstPhotoDrawn?.invoke()
                            }
                        },
                        placeholder = {
                            FishPhotoErrorPlaceholder()
                        },
                    )
                }

                if (!placeMetaBelow) {
                    Box(
                        modifier = Modifier
                            .fillMaxSize()
                            .alpha(metaAlpha)
                            .background(
                                Brush.verticalGradient(
                                    colorStops = arrayOf(
                                        0.0f to Color.Transparent,
                                        0.56f to Color.Transparent,
                                        1.0f to Color(0xA6081926),
                                    ),
                                ),
                            ),
                    )
                }

                if (canFlip) {
                    YuJianIconAction(
                        icon = Icons.Rounded.Flip,
                        contentDescription = if (showBside) "切回鱼获照片" else "切换鱼获记忆",
                        onClick = onFlip,
                        modifier = Modifier
                            .align(Alignment.TopEnd)
                            .padding(8.dp)
                            .alpha(metaAlpha)
                            .testTag("detail_flip_button"),
                        family = YuJianIconActionFamily.UTILITY,
                        tone = YuJianIconActionTone.ON_MEDIA,
                        supportDisc = true,
                    )
                }

                if (!placeMetaBelow) {
                    Row(
                        modifier = Modifier
                            .align(Alignment.BottomStart)
                            .fillMaxWidth()
                            .alpha(metaAlpha)
                            .padding(start = 16.dp, end = 12.dp, bottom = 12.dp),
                        verticalAlignment = Alignment.Bottom,
                        horizontalArrangement = Arrangement.spacedBy(10.dp),
                    ) {
                        Column(modifier = Modifier.weight(1f).padding(bottom = 2.dp)) {
                            Text(
                                text = metadata.speciesName,
                                style = YuJianTypography.heroTitle.copy(
                                    fontSize = 22.sp,
                                    lineHeight = 28.sp,
                                    fontWeight = FontWeight.Bold,
                                    letterSpacing = 0.5.sp,
                                    color = Color.White,
                                ),
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                            )
                            metaLine?.let { meta ->
                                Text(
                                    text = meta,
                                    modifier = Modifier.padding(top = 2.dp),
                                    style = YuJianTypography.caption.copy(
                                        fontSize = 13.sp,
                                        lineHeight = 18.sp,
                                        color = Color.White.copy(alpha = 0.90f),
                                    ),
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                )
                            }
                        }
                        HeroEditPill(
                            onClick = onEdit,
                            onMedia = true,
                        )
                    }
                }
            }

            // Crisp 1 dp Aqua Glass outer highlight rim.
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .border(1.dp, Color.White.copy(alpha = 0.88f), heroShape),
            )
        }

        if (placeMetaBelow) {
            Spacer(Modifier.height(10.dp))
            YuJianGlassCard(
                modifier = Modifier.fillMaxWidth().alpha(metaAlpha),
                level = YuJianGlassLevel.Medium,
                shape = RoundedCornerShape(18.dp),
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = metadata.speciesName,
                            style = YuJianTypography.sectionTitle.copy(
                                fontSize = 22.sp,
                                lineHeight = 28.sp,
                                fontWeight = FontWeight.Bold,
                                color = YuJianColors.DeepInk,
                            ),
                            maxLines = 2,
                            overflow = TextOverflow.Ellipsis,
                        )
                        metaLine?.let { meta ->
                            Text(
                                text = meta,
                                modifier = Modifier.padding(top = 2.dp),
                                style = YuJianTypography.caption.copy(
                                    fontSize = 13.sp,
                                    lineHeight = 18.sp,
                                    color = YuJianColors.MistBlueGray,
                                ),
                                maxLines = 2,
                                overflow = TextOverflow.Ellipsis,
                            )
                        }
                    }
                    HeroEditPill(
                        onClick = onEdit,
                        onMedia = false,
                    )
                }
            }
        }
    }
}

@Composable
private fun HeroEditPill(
    onClick: () -> Unit,
    onMedia: Boolean,
) {
    val pillShape = RoundedCornerShape(999.dp)
    val bgColor = if (onMedia) Color(0x6B081B24) else YuJianColors.DeepLakeBlue.copy(alpha = 0.10f)
    val borderColor = if (onMedia) Color.White.copy(alpha = 0.42f) else YuJianColors.DeepLakeBlue.copy(alpha = 0.25f)
    val fgColor = if (onMedia) Color.White else YuJianColors.DeepLakeBlue
    // Outer Box reserves >= 48 dp touch target; visual pill inside stays sleek to match Catch_Detail_V2.png.
    Box(
        modifier = Modifier
            .minimumInteractiveComponentSize()
            .heightIn(min = 48.dp)
            .clip(pillShape)
            .clickable(
                interactionSource = remember { MutableInteractionSource() },
                indication = ripple(color = fgColor),
                role = Role.Button,
                onClick = onClick,
            )
            .semantics { contentDescription = "编辑鱼获信息" }
            .testTag("detail_edit_button"),
        contentAlignment = Alignment.Center,
    ) {
        Row(
            modifier = Modifier
                .background(bgColor, pillShape)
                .border(1.dp, borderColor, pillShape)
                .padding(horizontal = 12.dp, vertical = 6.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text(
                text = "编辑",
                style = YuJianTypography.caption.copy(
                    fontSize = 13.sp,
                    lineHeight = 18.sp,
                    fontWeight = FontWeight.Medium,
                    color = fgColor,
                ),
                maxLines = 1,
            )
            Spacer(Modifier.width(2.dp))
            Icon(
                imageVector = Icons.AutoMirrored.Rounded.KeyboardArrowRight,
                contentDescription = null,
                tint = fgColor,
                modifier = Modifier.size(16.dp),
            )
        }
    }
}
