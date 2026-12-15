package com.yujian.ai.ui.home

import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.requiredSize
import androidx.compose.foundation.layout.requiredSizeIn
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.requiredWidth
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.PageSize
import androidx.compose.foundation.pager.PagerDefaults
import androidx.compose.foundation.pager.PagerSnapDistance
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shadow
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.SemanticsPropertyKey
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.CollectionInfo
import androidx.compose.ui.semantics.collectionInfo
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.TextMeasurer
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.TextUnit
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.yujian.ai.R
import com.yujian.ai.catches.CatchStatistics
import com.yujian.ai.catches.RemoteCatch
import com.yujian.ai.presentation.PresentationSanitizer
import com.yujian.ai.presentation.presentationSpeciesName
import com.yujian.ai.presentation.sanitizeOptionalText
import com.yujian.ai.ui.adaptive.SafeDrawingInsetsDp
import com.yujian.ai.ui.components.RemoteImage
import com.yujian.ai.ui.components.RemoteImageRuntimeProbe
import com.yujian.ai.ui.designsystem.components.aiorb.AIOrbCaptureVisualAssets
import com.yujian.ai.ui.designsystem.color.YuJianColors
import com.yujian.ai.ui.designsystem.Kf00Kf01FrozenGlobalBackground
import com.yujian.ai.catches.CatchCompositionStore
import com.yujian.ai.ui.designsystem.components.YuJianHeroCard
import com.yujian.ai.ui.designsystem.haptic.YuJianHaptic
import com.yujian.ai.ui.designsystem.haptic.rememberYuJianHaptic
import com.yujian.ai.ui.designsystem.components.YuJianHeroDecoration
import com.yujian.ai.ui.designsystem.components.YuJianHeroMaterial
import com.yujian.ai.ui.designsystem.components.YuJianHeroVariant
import com.yujian.ai.ui.designsystem.typography.YuJianTypography
import java.util.Locale
import kotlin.math.abs
import kotlinx.coroutines.flow.collect
import kotlinx.coroutines.flow.distinctUntilChanged

private const val GeminiHomeCardAspectRatio = 247f / 293f
private const val GeminiHomeNeighborHeightFraction = 0.667f

// Frozen acceptance contract: the settled Pager must report |offsetFraction| <= 0.001.
// Production corrects to a tighter margin so a corrected rest position cannot land on the
// acceptance edge, and it is capped per rest position so an unsnappable layout is reported
// instead of being hidden by an unbounded correction loop.
private const val GeminiHomePagerFinalAcceptanceFraction = 0.001f
private const val GeminiHomePagerCorrectionMarginFraction = 0.0004f
private const val GeminiHomePagerMaxCorrectionsPerRest = 2
private val GeminiHomeVisualNavy = YuJianColors.NormalHomeNavy
private val GeminiHomeStatisticsDivider = YuJianColors.NormalHomeAccentAqua

private data class GeminiHomePagerSnapObservation(
    val currentPage: Int,
    val targetPage: Int,
    val settledPage: Int,
    val isScrollInProgress: Boolean,
    val offsetFraction: Float,
)
// KF00 V2.1 routes signed-in defaults to the frozen NH07 asset.

/** Test-visible layout signal; the UI does not announce this as accessibility copy. */
internal val GeminiHomeTextHasVisualOverflow = SemanticsPropertyKey<Boolean>("GeminiHomeTextHasVisualOverflow")
internal val GeminiHomeRenderedFontSizeSp = SemanticsPropertyKey<Float>("GeminiHomeRenderedFontSizeSp")
internal val GeminiHomeTextLineCount = SemanticsPropertyKey<Int>("GeminiHomeTextLineCount")
internal val GeminiHomeTextLastLineCharacterCount = SemanticsPropertyKey<Int>("GeminiHomeTextLastLineCharacterCount")
internal val GeminiHomeTextLineRanges = SemanticsPropertyKey<String>("GeminiHomeTextLineRanges")
internal val GeminiHomeImageLoadStatus = SemanticsPropertyKey<String>("GeminiHomeImageLoadStatus")

/** Journal of the drawable actually rendered by the KF00 avatar slot. */
internal val GeminiHomeAvatarResourceKey = SemanticsPropertyKey<String>("GeminiHomeAvatarResourceKey")
internal val GeminiHomePagerCurrentPage = SemanticsPropertyKey<Int>("GeminiHomePagerCurrentPage")
internal val GeminiHomePagerTargetPage = SemanticsPropertyKey<Int>("GeminiHomePagerTargetPage")
internal val GeminiHomePagerSettledPage = SemanticsPropertyKey<Int>("GeminiHomePagerSettledPage")
internal val GeminiHomePagerScrollInProgress = SemanticsPropertyKey<Boolean>("GeminiHomePagerScrollInProgress")
internal val GeminiHomePagerOffsetFraction = SemanticsPropertyKey<Float>("GeminiHomePagerOffsetFraction")
internal val GeminiHomePagerCurrentRecordId = SemanticsPropertyKey<String>("GeminiHomePagerCurrentRecordId")
internal val GeminiHomePagerLeftRecordId = SemanticsPropertyKey<String>("GeminiHomePagerLeftRecordId")
internal val GeminiHomePagerRightRecordId = SemanticsPropertyKey<String>("GeminiHomePagerRightRecordId")
internal val GeminiHomeScrollOffsetPx = SemanticsPropertyKey<Int>("GeminiHomeScrollOffsetPx")
internal val GeminiHomeScrollMaximumPx = SemanticsPropertyKey<Int>("GeminiHomeScrollMaximumPx")

/**
 * NH01 Gemini V3 page. The Compose tree follows Gemini's Top / Middle / Footer
 * containers and deliberately does not consume legacy NormalHome coordinates.
 */
/**
 * KF00 V2.0: RN Home catch card renders side cards at 0.75 opacity and interpolates to 1.0.
 * The previous implementation used a flat 0.15 dark veil plus a hard `isActive` switch.
 */
internal const val GeminiHomeSideCardMinAlpha = 0.75f
/** KF00 V2.0: RN PressableScale press depth for the Home catch card. */
internal const val GeminiHomeCatchPressScale = 0.985f

@Composable
internal fun GeminiNormalHomeContent(
    statistics: CatchStatistics,
    recentCatches: List<RemoteCatch>,
    resolveImageUrl: (String?) -> String?,
    accessToken: String,
    isLoggedIn: Boolean,
    avatarUrl: String?,
    onIdentify: () -> Unit,
    onLoginClick: () -> Unit,
    onSpeciesClick: () -> Unit,
    onCatchesClick: () -> Unit,
    onRecordDaysClick: (() -> Unit)? = null,
    onProfileClick: () -> Unit,
    onCatchClick: (String) -> Unit,
    isResolving: Boolean = false,
    motionState: HomeMotionState,
    runtimeAssets: GeminiNormalHomeRuntimeAssets?,
    safeInsets: SafeDrawingInsetsDp = SafeDrawingInsetsDp(),
    layoutVariant: GeminiHomeLayoutVariant = GeminiHomeLayoutVariant.ADAPTIVE_V2,
    modifier: Modifier = Modifier,
    initialSelectedCatchId: String? = null,
) {
    val records = remember(recentCatches) { orderedHomeRecords(recentCatches) }
    BoxWithConstraints(modifier = modifier.testTag("gemini-home-screen")
        .captureGeminiHomeBounds("gemini-home-screen")) {
        val safeWidth = (maxWidth - safeInsets.start - safeInsets.end).coerceAtLeast(1.dp)
        val safeHeight = (maxHeight - safeInsets.top - safeInsets.bottom).coerceAtLeast(1.dp)
        val fontScale = LocalDensity.current.fontScale
        val exactM01Exception = maxWidth.value == 320f && maxHeight.value == 480f && fontScale == 1f
        val contentMaxWidth = if (maxWidth >= 600.dp) 480.dp else 440.dp
        val layoutSpec = remember(safeWidth, safeHeight, fontScale, layoutVariant, exactM01Exception) {
            resolveGeminiHomeLayoutSpec(
                safeWidthDp = safeWidth.value,
                safeHeightDp = safeHeight.value,
                fontScale = fontScale,
                variant = layoutVariant,
                exactM01Exception = exactM01Exception,
            )
        }
        // KF00 V2.1 R2.3: one geometry spec drives avatar, orb and carousel geometry.
        val homeDensity = LocalDensity.current
        val homeGeometry = remember(
            safeWidth, safeHeight, layoutSpec, contentMaxWidth, safeInsets,
            homeDensity.fontScale, homeDensity.density, layoutVariant,
        ) {
            resolveGeminiHomeGeometry(
                windowWidthDp = maxWidth.value,
                windowHeightDp = maxHeight.value,
                startInsetDp = safeInsets.start.value,
                endInsetDp = safeInsets.end.value,
                topInsetDp = safeInsets.top.value,
                bottomInsetDp = safeInsets.bottom.value,
                fontScale = homeDensity.fontScale,
                density = homeDensity.density,
                parentContentWidthDp = minOf(safeWidth.value, contentMaxWidth.value),
                layoutVariant = layoutVariant,
            )
        }
        val avatarSize = homeGeometry.header.avatar.canvasDp.dp
        val cameraOpticalSize = homeGeometry.orb.opticalDp.dp
        val cameraVisualSize = homeGeometry.orb.artworkDp.dp
        // P0-04: touch box comes from the spec (artwork + 6dp, floor 48dp); no second clamp.
        val cameraTouchSize = homeGeometry.orb.touchDp.dp

        Box(Modifier.fillMaxSize()) {
            Box(Modifier.fillMaxSize().testTag("gemini-layer-bg-scenic-group")) {
                Box(Modifier.fillMaxSize().testTag("gemini-layer-bg-mountain-mist")) {
                    Kf00Kf01FrozenGlobalBackground(
                        modifier = Modifier.fillMaxSize().testTag("gemini-home-background")
                            .captureGeminiHomeBounds("gemini-home-background"),
                    )
                }
            }

            Column(
                modifier = Modifier.fillMaxSize()
                    // P0-03 R2.5: the system bottom inset is consumed exactly once,
                    // by this content wrapper. The Footer's trailing padding is a
                    // static visual breathing room and does not re-add the inset.
                    .padding(start = safeInsets.start, top = safeInsets.top, end = safeInsets.end,
                        bottom = safeInsets.bottom)
                    .testTag("gemini-home-content"),
            ) {
                GeminiTopSection(
                    modifier = Modifier.captureHomeExit().widthIn(max = contentMaxWidth).fillMaxWidth()
                        .align(Alignment.CenterHorizontally),
                    geometry = homeGeometry,
                    safeWidth = safeWidth,
                    safeHeight = safeHeight,
                    statistics = statistics,
                    catches = records,
                    topPadding = if (layoutVariant == GeminiHomeLayoutVariant.ADAPTIVE_V2) {
                        layoutSpec.contentTopPadding
                    } else if (safeHeight.value < 460f) 2.dp else 8.dp,
                    isResolving = isResolving,
                    isLoggedIn = isLoggedIn,
                    avatarUrl = avatarUrl,
                    resolveImageUrl = resolveImageUrl,
                    accessToken = accessToken,
                    avatarSize = avatarSize,
                    brandToStatsGap = layoutSpec.brandToStatsGap ?: clampDp(safeHeight.value * 0.042f, 18f, 34f),
                    onLoginClick = onLoginClick,
                    onProfileClick = onProfileClick,
                    onSpeciesClick = onSpeciesClick,
                    onCatchesClick = onCatchesClick,
                    onRecordDaysClick = onRecordDaysClick,
                )
                GeminiMiddleSection(
                    geometry = homeGeometry,
                    modifier = Modifier.weight(1f).captureHomeExit().widthIn(max = contentMaxWidth).fillMaxWidth()
                        .align(Alignment.CenterHorizontally)
                        .testTag("gemini-home-middle-section")
                        .captureGeminiHomeBounds("gemini-home-middle-section"),
                    safeWidth = safeWidth,
                    safeHeight = safeHeight,
                    records = records,
                    resolveImageUrl = resolveImageUrl,
                    accessToken = accessToken,
                    runtimeAssets = runtimeAssets,
                    layoutSpec = layoutSpec,
                    layoutVariant = layoutVariant,
                    initialSelectedCatchId = initialSelectedCatchId,
                    onCatchesClick = onCatchesClick,
                    onCatchClick = onCatchClick,
                )
                GeminiFooterSection(
                    modifier = Modifier.widthIn(max = contentMaxWidth).fillMaxWidth()
                        .align(Alignment.CenterHorizontally),
                    geometry = homeGeometry,
                    safeWidth = safeWidth,
                    safeHeight = safeHeight,
                    safeBottomInset = safeInsets.bottom,
                    isResolving = isResolving,
                    motionState = motionState,
                    runtimeAssets = runtimeAssets,
                    cameraVisualSize = cameraVisualSize,
                    cameraOpticalSize = cameraOpticalSize,
                    cameraTouchSize = cameraTouchSize,
                    bottomSafePadding = homeGeometry.bottomSafe.trailingPaddingDp.dp,
                    layoutSpec = layoutSpec,
                    layoutVariant = layoutVariant,
                    onIdentify = onIdentify,
                )
            }
        }
    }
}

@Composable
private fun GeminiTopSection(
    modifier: Modifier,
    geometry: GeminiHomeGeometrySpec,
    safeWidth: Dp,
    safeHeight: Dp,
    statistics: CatchStatistics,
    catches: List<RemoteCatch>,
    topPadding: Dp,
    isResolving: Boolean,
    isLoggedIn: Boolean,
    avatarUrl: String?,
    resolveImageUrl: (String?) -> String?,
    accessToken: String,
    avatarSize: Dp,
    brandToStatsGap: Dp,
    onLoginClick: () -> Unit,
    onProfileClick: () -> Unit,
    onSpeciesClick: () -> Unit,
    onCatchesClick: () -> Unit,
    onRecordDaysClick: (() -> Unit)? = null,
) {
    // Keep a stable status-area buffer; the policy bounds the header-to-stats
    // gap. System safe insets are already applied by the parent.
    // P0-01/P0-03: header padding, logo box, avatar touch box and header height all come
    // from the single geometry spec; nothing is re-derived here.
    val horizontalInset = geometry.header.horizontalPaddingDp.dp
    val avatarTargetSize = geometry.header.avatar.touchDp.dp
    val brandWidth = geometry.header.logo.widthDp.dp
    val brandHeight = geometry.header.logo.heightDp.dp
    val headerHeight = geometry.header.heightDp.dp

    Column(
        modifier = modifier.testTag("gemini-home-top-section")
            .captureGeminiHomeBounds("gemini-home-top-section")
            .padding(horizontal = horizontalInset)
            .padding(top = topPadding),
    ) {
        Row(
            modifier = Modifier.fillMaxWidth().heightIn(min = headerHeight)
                .testTag("gemini-home-header-bar")
                .captureGeminiHomeBounds("gemini-home-header-bar"),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween,
        ) {
            Image(
                painter = painterResource(R.drawable.brand_title_primary),
                contentDescription = "渔见",
                modifier = Modifier.width(brandWidth).height(brandHeight)
                    .offset(y = geometry.header.logo.verticalOffsetDp.dp)
                    .testTag("gemini-home-brand-title")
                    .captureGeminiHomeBounds("gemini-home-brand-title"),
                contentScale = ContentScale.Fit,
            )
            GeminiAvatarButton(
                isLoggedIn = isLoggedIn,
                avatarUrl = avatarUrl,
                resolveImageUrl = resolveImageUrl,
                accessToken = accessToken,
                avatarSize = avatarSize,
                touchTargetSize = avatarTargetSize,
                onLoginClick = onLoginClick,
                onProfileClick = onProfileClick,
            )
        }
        Spacer(Modifier.height(brandToStatsGap))
        GeminiStatsBar(
            statistics = statistics,
            catches = catches,
            isResolving = isResolving,
            valueFontSize = geometry.statistics.valueFontSizeDp.sp,
            labelFontSize = geometry.statistics.labelFontSizeDp.sp,
            dividerHeight = geometry.statistics.dividerHeightDp.dp,
            onSpeciesClick = onSpeciesClick,
            onCatchesClick = onCatchesClick,
            onRecordDaysClick = onRecordDaysClick,
        )
    }
}

@Composable
private fun GeminiAvatarButton(
    isLoggedIn: Boolean,
    avatarUrl: String?,
    resolveImageUrl: (String?) -> String?,
    accessToken: String,
    avatarSize: Dp,
    touchTargetSize: Dp,
    onLoginClick: () -> Unit,
    onProfileClick: () -> Unit,
) {
    val resolvedUrl = if (isLoggedIn) resolveImageUrl(avatarUrl)?.takeIf(String::isNotBlank) else null
    val loadResult = remember(isLoggedIn, resolvedUrl, accessToken) { mutableStateOf<Boolean?>(null) }
    val avatarState = normalHomeAvatarState(isLoggedIn, resolvedUrl, loadResult.value)
    val description = normalHomeAvatarContentDescription(isLoggedIn)
    val click = when (normalHomeAvatarAction(isLoggedIn)) {
        NormalHomeAvatarAction.LOGIN -> onLoginClick
        NormalHomeAvatarAction.PROFILE -> onProfileClick
    }
    val stateLabel = normalHomeAvatarStateDescription(avatarState)

    Box(
        modifier = Modifier.size(touchTargetSize)
            .semantics {
                contentDescription = description
                role = Role.Button
                stateDescription = stateLabel
            }
            .clickable(role = Role.Button, onClick = click)
            .testTag("gemini-home-avatar-button")
            .captureGeminiHomeBounds("gemini-home-avatar-button"),
        contentAlignment = Alignment.Center,
    ) {
        Box(
            modifier = Modifier.size(avatarSize)
                .align(Alignment.CenterEnd).offset(y = (-1).dp)
                .testTag("gemini-home-avatar-visual")
                .captureGeminiHomeBounds("gemini-home-avatar-visual"),
        ) {
            // Avatar Contract V1.1: GUEST / DEFAULT / LOADING / FAILURE all render the
            // frozen NH07 asset; only a successfully decoded profile photo replaces it.
            // Guest identity, state description and the login click behaviour are unchanged.
            val avatarVisual = normalHomeAvatarVisual(avatarState)
            if (normalHomeAvatarUsesNh07(avatarVisual)) {
                Image(
                    painter = painterResource(R.drawable.nh07_default_avatar_3x_192),
                    contentDescription = null,
                    modifier = Modifier.fillMaxSize()
                        .testTag("gemini-home-avatar-nh07")
                        .semantics {
                            this[GeminiHomeAvatarResourceKey] = NormalHomeAvatarFallbackResourceName
                        },
                    contentScale = ContentScale.Fit,
                )
            }
            if (avatarState == NormalHomeAvatarState.PROFILE_LOADING ||
                avatarState == NormalHomeAvatarState.PROFILE_IMAGE
            ) {
                key(isLoggedIn, resolvedUrl, accessToken) {
                    RemoteImage(
                        url = resolvedUrl,
                        authToken = accessToken,
                        modifier = Modifier.fillMaxSize().clip(CircleShape)
                            .testTag("gemini-home-remote-avatar"),
                        contentDescription = null,
                        contentScale = ContentScale.Crop,
                        onLoadResult = { loadResult.value = it },
                        placeholder = { Box(Modifier.fillMaxSize()) },
                    )
                }
            }
            if (avatarState == NormalHomeAvatarState.PROFILE_LOADING) {
                Box(
                    Modifier.align(Alignment.BottomEnd).padding(3.dp).size(5.dp)
                        // Low-contrast hint only: no badge, no red dot, no extra white ring
                        // around the NH07 artwork's own baked rim.
                        .background(GeminiHomeVisualNavy.copy(alpha = 0.30f), CircleShape)
                        .testTag("gemini-home-avatar-loading-indicator"),
                )
            }
        }
    }
}

@Composable
private fun GeminiStatsBar(
    statistics: CatchStatistics,
    catches: List<RemoteCatch>,
    isResolving: Boolean,
    valueFontSize: androidx.compose.ui.unit.TextUnit,
    labelFontSize: androidx.compose.ui.unit.TextUnit,
    dividerHeight: Dp,
    onSpeciesClick: () -> Unit,
    onCatchesClick: () -> Unit,
    onRecordDaysClick: (() -> Unit)? = null,
) {
    val values = remember(statistics, catches) { resolveHomeStatValues(statistics, catches) }
    Row(
        modifier = Modifier.fillMaxWidth().testTag("gemini-home-stats-bar")
            .captureGeminiHomeBounds("gemini-home-stats-bar"),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.SpaceEvenly,
    ) {
        GeminiStatItem(
            tag = "species", value = if (isResolving) "—" else values.speciesCount.toString(),
            label = "鱼种", valueFontSize = valueFontSize, labelFontSize = labelFontSize,
            onClick = onSpeciesClick.takeUnless { isResolving },
        )
        Box(
            Modifier.width(1.dp).height(dividerHeight)
                .background(GeminiHomeStatisticsDivider)
                .testTag("gemini-home-stats-divider"),
        )
        GeminiStatItem(
            tag = "catches", value = if (isResolving) "—" else values.catchCount.toString(),
            label = "鱼获", valueFontSize = valueFontSize, labelFontSize = labelFontSize,
            onClick = onCatchesClick.takeUnless { isResolving },
        )
        Box(
            Modifier.width(1.dp).height(dividerHeight)
.background(GeminiHomeStatisticsDivider)
                .testTag("gemini-home-stats-divider"),
        )
        GeminiStatItem(
            tag = "record-days", value = if (isResolving) "—" else values.recordDays.toString(),
            label = "记录天数", valueFontSize = valueFontSize, labelFontSize = labelFontSize,
            onClick = onRecordDaysClick.takeUnless { isResolving },
        )
    }
}

@Composable
private fun RowScope.GeminiStatItem(
    tag: String,
    value: String,
    label: String,
    valueFontSize: androidx.compose.ui.unit.TextUnit,
    labelFontSize: androidx.compose.ui.unit.TextUnit,
    onClick: (() -> Unit)?,
) {
    val action = if (onClick == null) Modifier else Modifier.clickable(role = Role.Button, onClick = onClick)
    Column(
        modifier = Modifier.weight(1f).requiredSizeIn(minWidth = 48.dp, minHeight = 48.dp)
            .then(action)
            .semantics { if (onClick != null) role = Role.Button }
            .testTag("gemini-home-stat-$tag")
            .captureGeminiHomeBounds("gemini-home-stat-$tag"),
        verticalArrangement = Arrangement.Center,
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Text(
            text = value,
            style = YuJianTypography.dataNumber.copy(
                color = GeminiHomeVisualNavy,
                fontSize = valueFontSize,
                lineHeight = (valueFontSize.value * 1.14f).sp,
            ),
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier
                .semantics { this[GeminiHomeRenderedFontSizeSp] = valueFontSize.value }
                .testTag("gemini-home-stat-$tag-value")
                .captureGeminiHomeBounds("gemini-home-stat-$tag-value"),
        )
        Text(
            text = label,
            style = YuJianTypography.caption.copy(
                color = GeminiHomeVisualNavy,
                fontWeight = FontWeight.Normal,
                fontSize = labelFontSize,
                lineHeight = (labelFontSize.value * 1.2f).sp,
            ),
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.padding(top = 2.dp)
                .semantics { this[GeminiHomeRenderedFontSizeSp] = labelFontSize.value }
                .testTag("gemini-home-stat-$tag-label")
                .captureGeminiHomeBounds("gemini-home-stat-$tag-label"),
        )
    }
}

@Composable
private fun GeminiMiddleSection(
    geometry: GeminiHomeGeometrySpec,
    modifier: Modifier,
    safeWidth: Dp,
    safeHeight: Dp,
    records: List<RemoteCatch>,
    resolveImageUrl: (String?) -> String?,
    accessToken: String,
    runtimeAssets: GeminiNormalHomeRuntimeAssets?,
    layoutSpec: GeminiHomeLayoutSpec,
    layoutVariant: GeminiHomeLayoutVariant,
    initialSelectedCatchId: String?,
    onCatchesClick: () -> Unit,
    onCatchClick: (String) -> Unit,
) {
    val fontScale = LocalDensity.current.fontScale
    val titleFontSize = responsiveSp(safeHeight, safeWidth, 0.02625f, 18f, 21f)
    val actionFontSize = responsiveSp(safeHeight, safeWidth, 0.021f, 13f, 15f)
    val titleLineHeight = titleFontSize.value * 1.2f * fontScale
    val headerHeight = maxOf(48.dp, (titleLineHeight + 8f).dp)
    val measuredTitleHeightPx = remember(titleFontSize, fontScale) { mutableStateOf(0) }
    val measuredTitleHeightDp = measuredTitleHeightPx.value.takeIf { it > 0 }?.let { heightPx ->
        with(LocalDensity.current) { heightPx.toDp().value }
    } ?: titleLineHeight
    // Measure the actual Text bounds inside the 48dp header row. When a compact
    // profile needs an 8dp gap, shift the card and its 48dp action target upward
    // together instead of allowing the legacy row inset to override the frozen target.
    val titleRowInset = ((headerHeight.value - measuredTitleHeightDp) / 2f).coerceAtLeast(0f)
    val rawHeaderGap = layoutSpec.titleToCardGap.value - titleRowInset
    val cardVerticalOffset = if (layoutVariant == GeminiHomeLayoutVariant.ADAPTIVE_V2) {
        minOf(0f, rawHeaderGap).dp
    } else {
        0.dp
    }
    val headerGap = rawHeaderGap.coerceAtLeast(0f).dp
    BoxWithConstraints(modifier = modifier) {
        val adaptiveLayout = layoutSpec.topAlignMiddleGroup
        val configuredLeadingGap = layoutSpec.statsToTitleGap?.let {
            (it.value - titleRowInset).coerceAtLeast(0f)
        } ?: clampDp(safeHeight.value * 0.01f, 4f, 10f).value
        val cardShiftUp = (-cardVerticalOffset.value).coerceAtLeast(0f)
        // The title text is centered in its measured 48dp row. Keep the visual
        // Stats-to-title gap at its contract value; move the card and its action
        // target together when the title-to-card gap requires it.
        val baseLeadingGap = configuredLeadingGap.dp
        val configuredTrailingGap = layoutSpec.cardToFooterGap ?: clampDp(safeHeight.value * 0.01f, 4f, 10f)
        // The visual card is offset up, so reduce the reserved trailing spacer by the same
        // amount; this preserves the card-to-CTA breathing room instead of creating blank space.
        val baseTrailingGap = (configuredTrailingGap.value - cardShiftUp).coerceAtLeast(0f).dp
        val availableCardHeight = (maxHeight - baseLeadingGap - headerHeight - headerGap - baseTrailingGap)
            .coerceAtLeast(0.dp)

        // P0-02 R2.6: the single measured geometry solver. After the MiddleSection
        // measures the real remaining width/height, this one call produces the only
        // final card/track/neighbor/inset geometry the Pager may consume.
        val resolved = resolveResolvedHomeGeometry(
            availableWidthDp = maxWidth.value,
            availableCardHeightDp = availableCardHeight.value,
            maxCardWidthDp = layoutSpec.maxCardWidth.value,
            maxCardHeightDp = layoutSpec.maxCardHeight.value,
            minReadableCardHeightDp = layoutSpec.minReadableCardHeight.value,
            neighborHeightFraction = GeminiHomeNeighborHeightFraction,
            peekTopOffsetDp = 15f,
            hasNeighbors = records.size > 1,
            // ScrollPolicy single source: the solver receives the measured Top/Footer chrome
            // (the space this section did not get) and the frozen variant policy, then owns
            // the only scroll decision. No caller-side OR chain remains.
            headerHeightDp = headerHeight.value,
            leadingGapDp = baseLeadingGap.value,
            trailingGapDp = baseTrailingGap.value,
            pageChromeHeightDp = (safeHeight - maxHeight).value.coerceAtLeast(0f),
            pageHeightDp = safeHeight.value,
            frozenPolicyRequiresScroll = geometry.scrollPolicy == GeminiHomeScrollPolicy.SCROLL,
        )
        val cardHeight = resolved.cardHeightDp.dp
        // B-05 frozen allocation: all measured surplus is split equally across the two
        // inter-band gaps. This prevents capped remainder from accumulating after the Hero.
        val surplusSplit = if (layoutSpec.contentFirstSizing) {
            geminiHomeWeightedSurplusSplit(
                middleHeightDp = maxHeight.value,
                contentHeightDp = headerHeight.value + headerGap.value + cardHeight.value +
                    baseLeadingGap.value + baseTrailingGap.value,
                policy = geometry.gapPolicy,
            )
        } else {
            Triple(0f, 0f, 0f)
        }
        val leadingGap = baseLeadingGap + surplusSplit.first.dp
        val trailingGap = baseTrailingGap + surplusSplit.second.dp
        val outerSlack = surplusSplit.third.dp
        // P0-01: card width comes from the same joint solve as the card height.
        val cardWidth = resolved.cardWidthDp.dp
        val groupHeight = leadingGap + headerHeight + headerGap + cardHeight + trailingGap
        // ScrollPolicy has exactly one producer (the solver) and one consumer (this branch).
        val needsScroll = resolved.scrollPolicy == GeminiHomeScrollPolicy.SCROLL
        val scrollState = rememberScrollState()
        SideEffect {
            GeminiHomeGeometryProbe.recordScrollState(
                GeminiHomeGeometryProbe.ScrollState(scrollState.value, scrollState.maxValue),
            )
        }
        val contentModifier = if (needsScroll) {
            Modifier.fillMaxWidth().heightIn(min = maxHeight).verticalScroll(scrollState)
                .semantics {
                    this[GeminiHomeScrollOffsetPx] = scrollState.value
                    this[GeminiHomeScrollMaximumPx] = scrollState.maxValue
                }
                .testTag("gemini-home-short-screen-scroll")
                .captureGeminiHomeBounds("gemini-home-short-screen-scroll")
        } else {
            Modifier.fillMaxSize().testTag("gemini-home-middle-layout")
                .captureGeminiHomeBounds("gemini-home-middle-layout")
        }

        Column(
            modifier = contentModifier,
            verticalArrangement = if (adaptiveLayout || needsScroll) Arrangement.Top else Arrangement.Center,
        ) {
            Spacer(Modifier.height(leadingGap))
            GeminiSectionHeader(
                modifier = Modifier.fillMaxWidth().height(headerHeight),
                safeWidth = safeWidth,
                titleFontSize = titleFontSize,
                actionFontSize = actionFontSize,
                actionVerticalOffset = cardVerticalOffset,
                onCatchesClick = onCatchesClick,
                onTitleMeasuredHeight = { heightPx -> measuredTitleHeightPx.value = heightPx },
            )
            Spacer(Modifier.height(headerGap))
            if (records.isEmpty()) {
                Box(
                    modifier = Modifier.fillMaxWidth().height(cardHeight)
                        .captureGeminiHomeBounds("gemini-home-empty-carousel")
                        .semantics {
                            collectionInfo = CollectionInfo(rowCount = 1, columnCount = 0)
                            stateDescription = "暂无鱼获，0 条记录"
                        }
                        .testTag("gemini-home-empty-carousel"),
                    contentAlignment = Alignment.Center,
                ) {
                    Box(
                        Modifier.size(width = cardWidth, height = cardHeight)
                            .clip(RoundedCornerShape(16.dp))
                            .background(YuJianColors.MistWhite.copy(alpha = 0.26f)),
                    )
                }
            } else {
                GeminiCatchCarousel(
                    geometry = geometry,
                    resolved = resolved,
                    modifier = Modifier.offset(y = cardVerticalOffset).fillMaxWidth().height(cardHeight)
                        .testTag("gemini-home-carousel-track")
                        .captureGeminiHomeBounds("gemini-home-carousel-track"),
                    records = records,
                    resolveImageUrl = resolveImageUrl,
                    accessToken = accessToken,
                    safeWidth = safeWidth,
                    safeHeight = safeHeight,
                    cardWidth = cardWidth,
                    cardHeight = cardHeight,
                    runtimeAssets = runtimeAssets,
                    layoutVariant = layoutVariant,
                    initialSelectedCatchId = initialSelectedCatchId,
                    onCatchClick = onCatchClick,
                )
            }
            Spacer(Modifier.height(trailingGap + outerSlack))
        }
    }
}

@Composable
private fun GeminiSectionHeader(
    modifier: Modifier,
    safeWidth: Dp,
    titleFontSize: TextUnit,
    actionFontSize: TextUnit,
    actionVerticalOffset: Dp,
    onCatchesClick: () -> Unit,
    onTitleMeasuredHeight: (Int) -> Unit,
) {
    val horizontalInset = clampDp(safeWidth.value * 0.088f, 24f, 42f)
    Row(
        modifier = modifier.padding(horizontal = horizontalInset).testTag("gemini-home-section-header")
            .captureGeminiHomeBounds("gemini-home-section-header"),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.SpaceBetween,
    ) {
        Text(
            text = "最近鱼获",
            style = YuJianTypography.sectionTitle.copy(
                color = GeminiHomeVisualNavy,
                fontSize = titleFontSize,
                lineHeight = (titleFontSize.value * 1.2f).sp,
            ),
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            onTextLayout = { onTitleMeasuredHeight(it.size.height) },
            modifier = Modifier
                .semantics { this[GeminiHomeRenderedFontSizeSp] = titleFontSize.value }
                .testTag("gemini-home-section-title")
                .captureGeminiHomeBounds("gemini-home-section-title"),
        )
        Box(
            modifier = Modifier.requiredSize(48.dp)
                .semantics(mergeDescendants = true) {
                    contentDescription = "全部鱼获"
                    role = Role.Button
                }
                .clickable(role = Role.Button, onClick = onCatchesClick)
                .testTag("gemini-home-section-all")
                .captureGeminiHomeBounds("gemini-home-section-all"),
            contentAlignment = Alignment.Center,
        ) {
            Row(
                modifier = Modifier.offset(y = actionVerticalOffset),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(4.dp),
            ) {
            Text(
                text = "全部",
                style = YuJianTypography.body.copy(
                    color = GeminiHomeVisualNavy,
                    fontSize = actionFontSize,
                    lineHeight = (actionFontSize.value * 1.2f).sp,
                ),
                maxLines = 1,
                modifier = Modifier
                    .semantics { this[GeminiHomeRenderedFontSizeSp] = actionFontSize.value }
                    .testTag("gemini-home-section-all-label")
                    .captureGeminiHomeBounds("gemini-home-section-all-label"),
            )
            Text(
                text = "›",
                style = YuJianTypography.body.copy(
                    color = GeminiHomeVisualNavy,
                    fontSize = actionFontSize,
                    lineHeight = (actionFontSize.value * 1.2f).sp,
                ),
                maxLines = 1,
                modifier = Modifier
                    .semantics { this[GeminiHomeRenderedFontSizeSp] = actionFontSize.value }
                    .testTag("gemini-home-section-chevron"),
            )
            }
        }
    }
}

@Composable
private fun GeminiCatchCarousel(
    geometry: GeminiHomeGeometrySpec,
    resolved: ResolvedHomeGeometry,
    modifier: Modifier,
    records: List<RemoteCatch>,
    resolveImageUrl: (String?) -> String?,
    accessToken: String,
    safeWidth: Dp,
    safeHeight: Dp,
    cardWidth: Dp,
    cardHeight: Dp,
    runtimeAssets: GeminiNormalHomeRuntimeAssets?,
    layoutVariant: GeminiHomeLayoutVariant,
    initialSelectedCatchId: String?,
    onCatchClick: (String) -> Unit,
) {
    val pageCount = records.size
    val hasNeighborPages = pageCount > 1
    val initialPage = remember(records, initialSelectedCatchId) {
        records.indexOfFirst { it.id == initialSelectedCatchId }
            .takeIf { initialSelectedCatchId != null && it >= 0 } ?: 0
    }
    val pagerState = rememberPagerState(initialPage = initialPage, pageCount = { pageCount })
    // One light tick per real user settle. Initial composition and any programmatic correction
    // never fire because the settled page must actually change after a gesture.
    val catchHaptic = rememberYuJianHaptic()
    var lastSettledPage by remember(pageCount) { mutableIntStateOf(initialPage) }
    LaunchedEffect(pagerState.settledPage, pagerState.isScrollInProgress) {
        if (!pagerState.isScrollInProgress && pagerState.settledPage != lastSettledPage) {
            lastSettledPage = pagerState.settledPage
            catchHaptic.perform(YuJianHaptic.Feedback.Light)
        }
    }
    // P0-03 R2.6: the Pager consumes the single resolved geometry; it must not
    // mix the pre-measurement spec.carousel values with the post-joint-scale card.
    val trackWidth = resolved.trackWidthDp.dp
    val pageSpacing = resolved.pageSpacingDp.dp
    val neighborWidth = resolved.neighborWidthDp.dp
    // KF00 V2.1: one uniform side scale. The solved x/y scales differed by ~8%, which squashed
    // the neighbour photo slightly. The horizontal scale is the one that carries the frozen
    // 10%-14% peek contract, so it becomes the uniform value and the photo keeps its aspect.
    val sideScaleUniform = resolved.neighborScaleX.coerceIn(0.10f, 1f)
    val sideScaleX = sideScaleUniform
    val sideScaleY = sideScaleUniform
    val neighborTranslationY = with(LocalDensity.current) {
        resolved.neighborTranslationYDp.dp.toPx()
    }
    val contentInset = resolved.contentInsetStartDp.dp

    val activeId = records.getOrNull(pagerState.currentPage)?.id
    // PagerState fields that change during fling/settling must be observed as
    // snapshot state. Reading them from SideEffect only records the last
    // recomposition and can leave the runtime probe stuck at a half-page offset.
    LaunchedEffect(pagerState, records) {
        snapshotFlow {
            val page = pagerState.currentPage
            GeminiHomeGeometryProbe.PagerState(
                currentPage = page,
                targetPage = pagerState.targetPage,
                settledPage = pagerState.settledPage,
                isScrollInProgress = pagerState.isScrollInProgress,
                offsetFraction = pagerState.currentPageOffsetFraction,
                currentId = records.getOrNull(page)?.id,
                leftId = records.getOrNull(page - 1)?.id,
                rightId = records.getOrNull(page + 1)?.id,
                pageCount = pageCount,
            )
        }.distinctUntilChanged().collect { state ->
            GeminiHomeGeometryProbe.recordPagerState(state)
        }
    }
    val pagerPageWidthPx = with(LocalDensity.current) { cardWidth.toPx() }
    // CorrectionTrigger only: how far an at-rest residual may drift before the
    // production snap fires. Density-aware, not a fixed 6px across all devices.
    // FinalAcceptance (the residual the settled Pager must satisfy) is a frozen
    // test contract restored independently; the two must not be widened together.
    val correctionTriggerPx = with(LocalDensity.current) { 2.dp.toPx() }
    val effectivePageStepPx = with(LocalDensity.current) { (cardWidth + pageSpacing).toPx() }
    val finalAcceptancePx =
        (GeminiHomePagerFinalAcceptanceFraction - GeminiHomePagerCorrectionMarginFraction) *
            effectivePageStepPx
    LaunchedEffect(pagerState, records, pagerPageWidthPx, effectivePageStepPx) {
        // Bounded residual-nulling correction. `scrollToPage(page)` re-snaps through the
        // layout's own anchor, which is exactly where the contentPadding/spacing rounding
        // residual comes from, so it can be a no-op. Scrolling by the measured residual
        // nulls `currentPageOffsetFraction` directly; the loop is capped per (current,
        // settled) rest position so a genuinely unsnappable layout cannot spin forever.
        var correctionsForRest = 0
        var restKey: Pair<Int, Int>? = null
        snapshotFlow {
            GeminiHomePagerSnapObservation(
                currentPage = pagerState.currentPage,
                targetPage = pagerState.targetPage,
                settledPage = pagerState.settledPage,
                isScrollInProgress = pagerState.isScrollInProgress,
                offsetFraction = pagerState.currentPageOffsetFraction,
            )
        }.distinctUntilChanged().collect { observed ->
            val atRestOnCurrentPage = !observed.isScrollInProgress &&
                observed.targetPage == observed.currentPage &&
                observed.settledPage == observed.currentPage
            if (!atRestOnCurrentPage || observed.currentPage !in records.indices) {
                return@collect
            }
            val key = observed.currentPage to observed.settledPage
            if (key != restKey) {
                restKey = key
                correctionsForRest = 0
            }
            val atRestResidualPx = abs(observed.offsetFraction) * effectivePageStepPx
            if (atRestResidualPx <= finalAcceptancePx) {
                return@collect
            }
            if (atRestResidualPx > correctionTriggerPx) {
                // A residual this large is not rounding drift; leave it to the Pager itself
                // instead of hiding a real layout defect with a correction.
                return@collect
            }
            if (correctionsForRest >= GeminiHomePagerMaxCorrectionsPerRest) {
                return@collect
            }
            correctionsForRest += 1
            val deltaPx = -observed.offsetFraction * effectivePageStepPx
            pagerState.scroll { scrollBy(deltaPx) }
        }
    }
    Box(
        modifier = modifier.semantics {
            collectionInfo = CollectionInfo(rowCount = 1, columnCount = pageCount)
            stateDescription = activeId?.let { "当前鱼获 $it，第 ${pagerState.currentPage + 1} 条，共 $pageCount 条" }
                ?: "暂无鱼获，0 条记录"
            this[GeminiHomePagerCurrentPage] = pagerState.currentPage
            this[GeminiHomePagerTargetPage] = pagerState.targetPage
            this[GeminiHomePagerSettledPage] = pagerState.settledPage
            this[GeminiHomePagerScrollInProgress] = pagerState.isScrollInProgress
            this[GeminiHomePagerOffsetFraction] = pagerState.currentPageOffsetFraction
            activeId?.let { this[GeminiHomePagerCurrentRecordId] = it }
            records.getOrNull(pagerState.currentPage - 1)?.id?.let { this[GeminiHomePagerLeftRecordId] = it }
            records.getOrNull(pagerState.currentPage + 1)?.id?.let { this[GeminiHomePagerRightRecordId] = it }
        }.captureGeminiHomeBounds("gemini-home-catch-carousel"),
        contentAlignment = Alignment.TopCenter,
    ) {
        HorizontalPager(
            state = pagerState,
            // D2: the parent Box is `fillMaxWidth()`, so its constraints pin the child to
            // minWidth == maxWidth == availableWidth and a plain `width()` (or width()+slack)
            // is overridden. `requiredWidth` makes the Pager viewport exactly the solved
            // track width, so `contentInset = (track - card) / 2` really centres every page,
            // including the last one, instead of being clamped by the parent.
            modifier = Modifier
                .requiredWidth(trackWidth)
                .height(cardHeight)
                .semantics {
                    collectionInfo = CollectionInfo(rowCount = 1, columnCount = pageCount)
                    stateDescription = activeId?.let {
                        "当前鱼获 $it，第 ${pagerState.currentPage + 1} 条，共 $pageCount 条"
                    } ?: "暂无鱼获，0 条记录"
                    this[GeminiHomePagerCurrentPage] = pagerState.currentPage
                    this[GeminiHomePagerTargetPage] = pagerState.targetPage
                    this[GeminiHomePagerSettledPage] = pagerState.settledPage
                    this[GeminiHomePagerScrollInProgress] = pagerState.isScrollInProgress
                    this[GeminiHomePagerOffsetFraction] = pagerState.currentPageOffsetFraction
                    activeId?.let { this[GeminiHomePagerCurrentRecordId] = it }
                    records.getOrNull(pagerState.currentPage - 1)?.id?.let { this[GeminiHomePagerLeftRecordId] = it }
                    records.getOrNull(pagerState.currentPage + 1)?.id?.let { this[GeminiHomePagerRightRecordId] = it }
                }
                .testTag("gemini-home-catch-pager")
                .captureGeminiHomeBounds("gemini-home-catch-pager"),
            pageSize = PageSize.Fixed(cardWidth),
            flingBehavior = PagerDefaults.flingBehavior(
                state = pagerState,
                pagerSnapDistance = PagerSnapDistance.atMost(1),
            ),
            contentPadding = PaddingValues(horizontal = contentInset),
            pageSpacing = pageSpacing,
            beyondViewportPageCount = if (hasNeighborPages) 1 else 0,
            userScrollEnabled = hasNeighborPages,
            key = { page -> records[page].id },
        ) { page ->
            val record = records[page]
            // ONE continuous progress value drives every moving property below.
            val signedDistance = (pagerState.currentPage - page) + pagerState.currentPageOffsetFraction
            val motion = geminiHomeCardMotion(
                signedDistance = signedDistance,
                sideScaleX = sideScaleX,
                sideScaleY = sideScaleY,
            )
            val focus = motion.focus
            val active = page == pagerState.currentPage
            val pageTag = when {
                !hasNeighborPages -> "gemini-home-card-main-active"
                page < pagerState.currentPage -> "gemini-home-card-peek-left"
                page > pagerState.currentPage -> "gemini-home-card-peek-right"
                else -> "gemini-home-card-main-active"
            }
            Box(
                modifier = Modifier.fillMaxSize().graphicsLayer {
                    // Continuous and monotonic in the single Pager progress value: no
                    // currentPage-triggered jump in scale, drop or opacity.
                    scaleX = motion.scaleX
                    scaleY = motion.scaleY
                    translationY = neighborTranslationY * motion.translationYFactor
                    alpha = motion.cardAlpha
                }.testTag(pageTag).captureGeminiHomeBounds("$pageTag-${record.id}"),
                contentAlignment = Alignment.TopCenter,
            ) {
                GeminiCatchCard(
                    item = record,
                    imageUrl = resolveImageUrl(record.imageUrl),
                    accessToken = accessToken,
                    safeWidth = safeWidth,
                    cardWidth = cardWidth,
                    cardHeight = cardHeight,
                    safeHeight = safeHeight,
                    runtimeAssets = runtimeAssets,
                    isActive = active,
                    overlayAlpha = focus,
                    layoutVariant = layoutVariant,
                    onClick = { onCatchClick(record.id) },
                )
            }
        }
    }
}

@Composable
private fun GeminiCatchCard(
    item: RemoteCatch,
    imageUrl: String?,
    accessToken: String,
    safeWidth: Dp,
    cardWidth: Dp,
    cardHeight: Dp,
    safeHeight: Dp,
    runtimeAssets: GeminiNormalHomeRuntimeAssets?,
    isActive: Boolean,
    overlayAlpha: Float,
    layoutVariant: GeminiHomeLayoutVariant,
    onClick: () -> Unit,
) {
    val textGap = clampDp(safeHeight.value * 0.006f, 2f, 5f)
    val currentFontScale = LocalDensity.current.fontScale
    val imageLoadStatus = remember(item.id, imageUrl) { mutableStateOf("LOADING") }
    SideEffect { RemoteImageRuntimeProbe.recordLoadStatus(item.id, imageLoadStatus.value) }
    // Display-only subject geometry: the record's own field first, then the bounded local store
    // that the save path filled from the detector result this install already produced.
    val context = LocalContext.current
    val compositionStore = remember(context) { CatchCompositionStore(context) }
    val compositionHint = remember(item.id, imageUrl, item.compositionHint) {
        item.compositionHint ?: compositionStore.hintFor(item.clientRecordId ?: item.id, imageUrl)
    }
    val fishBoundingBox = remember(compositionHint) { compositionHint?.toFishPhotoBoundingBox() }
    val allowAuxiliaryWrapping = geminiHomeShouldWrapAuxiliaryText(
        cardWidthDp = cardWidth.value,
        fontScale = currentFontScale,
        variant = layoutVariant,
    )
    val allowSpeciesWrapping = geminiHomeShouldWrapSpeciesTitle(
        cardWidthDp = cardWidth.value,
        fontScale = currentFontScale,
        variant = layoutVariant,
    )
    val speciesSize = responsiveSp(safeHeight, safeWidth, 0.0275f, 18f, 22f)
    val measurementSize = responsiveSp(safeHeight, safeWidth, 0.020f, 14f, 16f)
    val metadataSize = responsiveSp(safeHeight, safeWidth, 0.0175f, 12f, 14f)
    val footerVerticalPadding = geminiHomeHeroFooterPaddingVertical(cardHeight.value).dp
    val footerHorizontalPadding = if (layoutVariant == GeminiHomeLayoutVariant.ADAPTIVE_V2) {
        // Scale the inner inset continuously so the long metadata line budget gets
        // usable width on compact cards without changing the Hero's outer geometry.
        geminiHomeHeroFooterPaddingHorizontal(cardWidth.value).dp
    } else {
        if (cardWidth.value < 190f) 12.dp else 20.dp
    }
    val species = presentationSpeciesName(item.speciesName)
    val measurements = buildList {
        item.lengthCm?.takeIf { it > 0f }?.let { add("${formatGeminiNumber(it)} cm") }
        item.weightKg?.takeIf { it > 0f }?.let { add("${formatGeminiNumber(it)} kg") }
    }.joinToString(" · ")
    val time = PresentationSanitizer.formatHomeTimestamp(item.capturedAt, item.createdAt)
        ?.takeIf { it.isNotBlank() }
    val location = sanitizeOptionalText(item.location)
        ?.let(::normalizeGeminiHomeLocation)
        ?.takeIf { it.isNotBlank() }
    val metadataStyle = YuJianTypography.caption.copy(
        color = YuJianColors.OnDark.copy(alpha = 0.86f),
        fontSize = metadataSize,
        lineHeight = (metadataSize.value * 1.3f).sp,
    )
    val metadataTextMeasurer = rememberTextMeasurer()
    val metadataMaxWidthPx = with(LocalDensity.current) {
        (cardWidth - footerHorizontalPadding * 2).coerceAtLeast(1.dp).roundToPx()
    }
    // Keep the time intact. If time+location cannot fit on one line, put the time
    // on line one and pre-ellipsize the optional location to one complete line.
    // This prevents a final lone CJK character such as “号” and keeps TextLayoutResult
    // free of accidental overflow even when Compose would otherwise report no overflow.
    val metadata = remember(time, location, metadataStyle, metadataMaxWidthPx, currentFontScale, metadataTextMeasurer) {
        val combined = listOfNotNull(time, location).joinToString(" · ")
        when {
            combined.isBlank() -> ""
            time != null && location != null -> {
                if (geminiHomeTextFitsSingleLine(combined, metadataTextMeasurer, metadataStyle, metadataMaxWidthPx)) {
                    combined
                } else {
                    val fittedLocation = geminiHomeEllipsizeSingleLine(
                        location, metadataTextMeasurer, metadataStyle, metadataMaxWidthPx,
                    )
                    if (fittedLocation.isBlank()) time else "$time\n$fittedLocation"
                }
            }
            time != null -> time
            location != null -> geminiHomeEllipsizeSingleLine(
                location, metadataTextMeasurer, metadataStyle, metadataMaxWidthPx,
            )
            else -> ""
        }
    }
    val metadataMaxLines = if (metadata.contains('\n')) 2 else 1
    val speciesTextOverflow = remember(item.id) { mutableStateOf(false) }
    val measurementTextOverflow = remember(item.id) { mutableStateOf(false) }
    val metadataTextOverflow = remember(item.id) { mutableStateOf(false) }
    val speciesLineCount = remember(item.id) { mutableStateOf(0) }
    val speciesLineRanges = remember(item.id) { mutableStateOf("") }
    val measurementLineCount = remember(item.id) { mutableStateOf(0) }
    val measurementLineRanges = remember(item.id) { mutableStateOf("") }
    val metadataLineCount = remember(item.id) { mutableStateOf(0) }
    val metadataLastLineCharacterCount = remember(item.id) { mutableStateOf(0) }
    val metadataLineRanges = remember(item.id) { mutableStateOf("") }

    YuJianHeroCard(
        title = species,
        metadata = emptyList(),
        variant = YuJianHeroVariant.HOME,
        modifier = Modifier.fillMaxSize().captureGeminiHomeBounds(
            if (isActive) "gemini-home-catch-card-${item.id}" else "gemini-home-catch-neighbor-${item.id}",
        ),
        heightOverride = cardHeight,
        cornerRadius = 16.dp,
        footerPaddingHorizontal = footerHorizontalPadding,
        footerPaddingVertical = footerVerticalPadding,
        footerContentFillWidth = true,
        onClick = onClick,
        // HOME-only dynamic overlay: the gradient values are frozen; only how much of the
        // overlay is painted during a drag changes.
        overlayAlpha = overlayAlpha,
        pressScale = GeminiHomeCatchPressScale,
        semanticsTag = if (isActive) "gemini-home-catch-card-${item.id}" else "gemini-home-catch-neighbor-${item.id}",
        footerTag = "gemini-home-catch-footer-${item.id}",
        // KF00 V2.1 B: the legacy PNG shadow/gradient/outline were stretched with FillBounds
        // outside the rounded clip, which produced colour bands, square corners and material
        // seams. The HOME surface now uses the continuous native material instead; the frozen
        // PNG assets stay on the bundle for provenance but are no longer drawn here.
        material = YuJianHeroMaterial.KF00_NATIVE,
        decoration = YuJianHeroDecoration(),
        footerContent = {
            Column(
                modifier = Modifier.fillMaxWidth()
                    .captureGeminiHomeBounds("gemini-home-catch-footer-${item.id}"),
            ) {
                // Fade with the same progress value; at rest a side card keeps zero nodes so
                // accessibility still announces only the centred catch.
                if (overlayAlpha > 0.001f) {
                Text(
                    text = species,
                    style = YuJianTypography.sectionTitle.copy(
                        color = YuJianColors.OnDark,
                        fontSize = speciesSize,
                        lineHeight = (speciesSize.value * 1.2f).sp,
                        fontWeight = FontWeight.Bold,
                        shadow = Shadow(YuJianColors.DeepLakeBlue.copy(alpha = 0.38f), blurRadius = 2f),
                    ),
                    maxLines = if (allowSpeciesWrapping) 2 else 1,
                    overflow = TextOverflow.Ellipsis,
                    onTextLayout = {
                        speciesTextOverflow.value = it.hasVisualOverflow
                        speciesLineCount.value = it.lineCount
                        speciesLineRanges.value = (0 until it.lineCount).joinToString(";") { line ->
                            "${it.getLineStart(line)}:${it.getLineEnd(line, visibleEnd = true)}"
                        }
                    },
                    modifier = Modifier
                        .semantics {
                            this[GeminiHomeTextHasVisualOverflow] = speciesTextOverflow.value
                            this[GeminiHomeTextLineCount] = speciesLineCount.value
                            this[GeminiHomeTextLineRanges] = speciesLineRanges.value
                            this[GeminiHomeRenderedFontSizeSp] = speciesSize.value
                        }
                        .testTag("gemini-home-catch-species-${item.id}")
                        .captureGeminiHomeBounds("gemini-home-catch-species-${item.id}"),
                )
                if (measurements.isNotBlank()) {
                    Text(
                        text = measurements,
                        style = YuJianTypography.body.copy(
                            color = YuJianColors.OnDark.copy(alpha = 0.95f),
                            fontSize = measurementSize,
                            lineHeight = (measurementSize.value * 1.2f).sp,
                            fontWeight = FontWeight.Medium,
                        ),
                        maxLines = if (allowAuxiliaryWrapping) 2 else 1,
                        overflow = TextOverflow.Ellipsis,
                        onTextLayout = {
                            measurementTextOverflow.value = it.hasVisualOverflow
                            measurementLineCount.value = it.lineCount
                            measurementLineRanges.value = (0 until it.lineCount).joinToString(";") { line ->
                                "${it.getLineStart(line)}:${it.getLineEnd(line, visibleEnd = true)}"
                            }
                        },
                        modifier = Modifier.padding(top = textGap)
                            .semantics {
                                this[GeminiHomeTextHasVisualOverflow] = measurementTextOverflow.value
                                this[GeminiHomeTextLineCount] = measurementLineCount.value
                                this[GeminiHomeTextLineRanges] = measurementLineRanges.value
                                this[GeminiHomeRenderedFontSizeSp] = measurementSize.value
                        }
                            .testTag("gemini-home-catch-measurement-${item.id}")
                            .captureGeminiHomeBounds("gemini-home-catch-measurement-${item.id}"),
                    )
                }
                if (metadata.isNotBlank()) {
                    Text(
                        text = metadata,
                        style = metadataStyle,
                        maxLines = metadataMaxLines,
                        overflow = TextOverflow.Clip,
                        onTextLayout = {
                            metadataTextOverflow.value = it.hasVisualOverflow
                            metadataLineCount.value = it.lineCount
                            metadataLastLineCharacterCount.value = if (it.lineCount > 0) {
                                it.getLineEnd(it.lineCount - 1, visibleEnd = true) -
                                    it.getLineStart(it.lineCount - 1)
                            } else {
                                0
                            }
                            metadataLineRanges.value = (0 until it.lineCount).joinToString(";") { line ->
                                "${it.getLineStart(line)}:${it.getLineEnd(line, visibleEnd = true)}"
                            }
                        },
                        modifier = Modifier.padding(top = textGap)
                            .semantics {
                                this[GeminiHomeTextHasVisualOverflow] = metadataTextOverflow.value
                                this[GeminiHomeRenderedFontSizeSp] = metadataSize.value
                                this[GeminiHomeTextLineCount] = metadataLineCount.value
                                this[GeminiHomeTextLastLineCharacterCount] = metadataLastLineCharacterCount.value
                                this[GeminiHomeTextLineRanges] = metadataLineRanges.value
                            }
                            .testTag("gemini-home-catch-metadata-${item.id}")
                            .captureGeminiHomeBounds("gemini-home-catch-metadata-${item.id}"),
                    )
                }
                }
            }
        },
        media = {
            Box(Modifier.fillMaxSize().testTag("gemini-home-catch-media-${item.id}")
                .captureGeminiHomeBounds("gemini-home-catch-media-${item.id}")
                .semantics { this[GeminiHomeImageLoadStatus] = imageLoadStatus.value }) {
                RemoteImage(
                    url = imageUrl,
                    authToken = accessToken,
                    modifier = Modifier.fillMaxSize(),
                    contentDescription = "${presentationSpeciesName(item.speciesName)} 鱼获照片",
                    contentScale = ContentScale.Crop,
                    // KF00 V2.0: subject-safe cover when a trusted fish box exists (real detector
                    // geometry, never re-inferred here), otherwise full-frame natural fusion.
                    // The EXIF-oriented decode inside this path is independent of the old
                    // preserveEvidenceWithFitBackdrop flag.
                    onLoadResult = { loaded ->
                        val status = if (loaded) "READY" else "FALLBACK"
                        imageLoadStatus.value = status
                        RemoteImageRuntimeProbe.recordLoadStatus(item.id, status)
                    },
                    smartFishPhoto = true,
                    fishBoundingBox = fishBoundingBox,
                    fishSubjectAmbiguous = compositionHint?.ambiguous == true,
                    fishPhotoSourceVersion = item.id,
                    placeholder = {
                        Box(
                            Modifier.fillMaxSize()
                                .background(Color(0xFF294858).copy(alpha = 0.50f))
                                .semantics { this[GeminiHomeImageLoadStatus] = imageLoadStatus.value }
                                .testTag("gemini-home-catch-image-placeholder-${item.id}")
                                .captureGeminiHomeBounds("gemini-home-catch-image-placeholder-${item.id}"),
                        )
                    },
                )
                // The previous flat 0.15 neighbour veil is replaced by the continuous card
                // alpha + overlayAlpha driven by the same Pager progress.
            }
        },
    )
}

@Composable
private fun GeminiFooterSection(
    modifier: Modifier,
    geometry: GeminiHomeGeometrySpec,
    safeWidth: Dp,
    safeHeight: Dp,
    safeBottomInset: Dp,
    isResolving: Boolean,
    motionState: HomeMotionState,
    runtimeAssets: GeminiNormalHomeRuntimeAssets?,
    cameraVisualSize: Dp,
    cameraOpticalSize: Dp,
    cameraTouchSize: Dp,
    bottomSafePadding: Dp,
    layoutSpec: GeminiHomeLayoutSpec,
    layoutVariant: GeminiHomeLayoutVariant,
    onIdentify: () -> Unit,
) {
    val compactViewport = safeHeight.value < 460f
    val adaptiveV2 = layoutVariant == GeminiHomeLayoutVariant.ADAPTIVE_V2
    // P0-02: the bottom safe area is resolved once in the geometry spec.
    val verticalPadding = maxOf(
        bottomSafePadding,
        if (adaptiveV2) {
            if (safeBottomInset >= 40.dp) layoutSpec.footerBottomPaddingLargeInset
            else layoutSpec.footerBottomPaddingSmallInset
        } else when {
            compactViewport -> 2.dp
            safeBottomInset >= 40.dp -> 6.dp
            else -> 8.dp
        },
    )
    val topPadding = if (adaptiveV2) layoutSpec.footerTopPadding else if (compactViewport) 2.dp else 4.dp
    val gap = if (adaptiveV2) layoutSpec.ctaCameraGap else if (compactViewport) 6.dp else 11.dp
    val labelSize = responsiveSp(safeHeight, safeWidth, 0.022f, 14f, 17f)
    val horizontalInset = clampDp(safeHeight.value * 0.01f, 8f, 12f)
    val ctaTextOverflow = remember(labelSize) { mutableStateOf(false) }
    val ctaLineCount = remember(labelSize) { mutableStateOf(0) }
    val ctaLineRanges = remember(labelSize) { mutableStateOf("") }
    Column(
        modifier = modifier.testTag("gemini-home-footer-cta")
            .captureGeminiHomeBounds("gemini-home-footer-cta")
            .padding(horizontal = horizontalInset)
            .padding(top = topPadding, bottom = verticalPadding),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(gap),
    ) {
        if (!isResolving) {
            Box(
                modifier = Modifier.testTag("gemini-home-cta-decorated-label")
                    .captureGeminiHomeBounds("gemini-home-cta-decorated-label"),
                contentAlignment = Alignment.Center,
            ) {
                Text(
                    text = "拍照识鱼",
                    style = YuJianTypography.body.copy(
                        // The CTA sits directly over light aqua water; match the deep-navy
                        // hierarchy used by the brand, statistics and section heading.
                        color = GeminiHomeVisualNavy,
                        fontWeight = FontWeight.SemiBold,
                        fontSize = labelSize,
                        lineHeight = (labelSize.value * 1.25f).sp,
                    ),
                    textAlign = TextAlign.Center,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    onTextLayout = {
                        ctaTextOverflow.value = it.hasVisualOverflow
                        ctaLineCount.value = it.lineCount
                        ctaLineRanges.value = (0 until it.lineCount).joinToString(";") { line ->
                            "${it.getLineStart(line)}:${it.getLineEnd(line, visibleEnd = true)}"
                        }
                    },
                    modifier = Modifier
                        .semantics {
                            this[GeminiHomeRenderedFontSizeSp] = labelSize.value
                            this[GeminiHomeTextHasVisualOverflow] = ctaTextOverflow.value
                            this[GeminiHomeTextLineCount] = ctaLineCount.value
                            this[GeminiHomeTextLineRanges] = ctaLineRanges.value
                        }
                        .testTag("gemini-home-cta-label")
                        .captureGeminiHomeBounds("gemini-home-cta-label"),
                )
            }
        }
        if (runtimeAssets != null) {
            // D1 space budget: the frozen orb component keeps its visual size and its
            // >= 48dp touch target, but the column slot is the artwork height instead of
            // the (artwork + 6dp) touch box, so the 6dp of empty padding around the art is
            // given back to the HeroCard. `allowVisualOverflow` lets the art paint into the
            // reclaimed band, so nothing visible moves.
            Box(
                modifier = Modifier.height(cameraVisualSize).fillMaxWidth(),
                contentAlignment = Alignment.BottomCenter,
            ) {
            HomeCameraButton(
                onClick = onIdentify,
                modifier = Modifier.testTag("gemini-home-camera")
                    .captureGeminiHomeBounds("gemini-home-camera"),
                motionState = motionState,
                runtimeAssets = runtimeAssets,
                visualSize = cameraVisualSize,
                touchTargetSize = cameraTouchSize,
                allowVisualOverflow = true,
                opticalRatio = if (cameraVisualSize.value > 0f) {
                    (cameraOpticalSize.value / cameraVisualSize.value).coerceIn(0.1f, 1f)
                } else {
                    1f
                },
            )
            }
        } else {
            // Show the approved camera art while runtime motion masks decode.
            // No vector or hand-drawn fallback is used.
            Box(
                modifier = Modifier.size(cameraTouchSize)
                    .semantics {
                        contentDescription = "开始识鱼"
                        role = Role.Button
                    }
                    .clickable(role = Role.Button, onClick = onIdentify)
                    .testTag("gemini-home-camera")
                    .captureGeminiHomeBounds("gemini-home-camera"),
                contentAlignment = Alignment.Center,
            ) {
                Image(
                    painter = painterResource(AIOrbCaptureVisualAssets.HOME_IDLE),
                    contentDescription = null,
                    modifier = Modifier.size(cameraVisualSize).testTag("gemini-home-camera-art")
                        .captureGeminiHomeBounds("gemini-home-camera-art"),
                    contentScale = ContentScale.Fit,
                )
            }
        }
    }
}

private fun responsiveSp(height: Dp, width: Dp, ratio: Float, minimum: Float, maximum: Float) =
    ((height.value * ratio).coerceIn(minimum, maximum) *
        geminiHomeResponsiveFontScale(width.value, height.value)).sp

private fun clampDp(value: Float, minimum: Float, maximum: Float) =
    value.coerceIn(minimum, maximum).dp

private fun formatGeminiNumber(value: Float): String =
    String.format(Locale.US, "%.2f", value).trimEnd('0').trimEnd('.')


private fun normalizeGeminiHomeLocation(value: String): String =
    value.trim().trimEnd(' ', '·', '•', ',', '，', '.', '。', ';', '；', ':', '：', '、', '-', '—', '_').trim()

private fun geminiHomeTextFitsSingleLine(
    value: String,
    textMeasurer: TextMeasurer,
    style: TextStyle,
    maxWidthPx: Int,
): Boolean {
    if (value.isBlank() || maxWidthPx <= 0) return false
    val layout = textMeasurer.measure(
        text = AnnotatedString(value),
        style = style,
        overflow = TextOverflow.Clip,
        softWrap = false,
        maxLines = 1,
        constraints = Constraints(maxWidth = maxWidthPx),
    )
    return !layout.hasVisualOverflow
}

private fun geminiHomeEllipsizeSingleLine(
    value: String,
    textMeasurer: TextMeasurer,
    style: TextStyle,
    maxWidthPx: Int,
): String {
    val normalized = normalizeGeminiHomeLocation(value)
    if (normalized.isBlank() || maxWidthPx <= 0) return ""
    if (geminiHomeTextFitsSingleLine(normalized, textMeasurer, style, maxWidthPx)) return normalized
    val ellipsis = "…"
    if (!geminiHomeTextFitsSingleLine(ellipsis, textMeasurer, style, maxWidthPx)) return ""
    val codePoints = normalized.codePointCount(0, normalized.length)
    if (codePoints < 2) return ""
    var low = 2
    var high = codePoints
    var best = 0
    while (low <= high) {
        val middle = (low + high) / 2
        val end = normalized.offsetByCodePoints(0, middle)
        val prefix = normalized.substring(0, end).trimEnd()
        val candidate = prefix + ellipsis
        if (prefix.codePointCount(0, prefix.length) >= 2 &&
            geminiHomeTextFitsSingleLine(candidate, textMeasurer, style, maxWidthPx)
        ) {
            best = middle
            low = middle + 1
        } else {
            high = middle - 1
        }
    }
    if (best < 2) return ""
    val end = normalized.offsetByCodePoints(0, best)
    return normalized.substring(0, end).trimEnd() + ellipsis
}
