package com.yujian.ai.ui.screens

import android.content.Context
import android.database.ContentObserver
import android.os.Handler
import android.os.Looper
import android.provider.Settings
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.asPaddingValues
import androidx.compose.foundation.layout.calculateEndPadding
import androidx.compose.foundation.layout.calculateStartPadding
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.yujian.ai.knowledge.FishGuideItem
import com.yujian.ai.ui.designsystem.color.YuJianColors
import com.yujian.ai.ui.designsystem.components.YuJianBackCenterTitleTopBar
import com.yujian.ai.ui.designsystem.components.YuJianGlassCard
import com.yujian.ai.ui.designsystem.components.YuJianPrimaryButton
import com.yujian.ai.ui.designsystem.glass.YuJianGlassLevel
import com.yujian.ai.ui.designsystem.spacing.YuJianSpacing
import com.yujian.ai.ui.designsystem.typography.YuJianTypography
import com.yujian.ai.ui.fishguide.FishGuideBackground
import com.yujian.ai.ui.fishguide.FishGuideCtaButton
import com.yujian.ai.ui.fishguide.FishGuideFlightOrigin
import com.yujian.ai.ui.fishguide.FishGuideProgress
import com.yujian.ai.ui.fishguide.FishGuideRingView
import com.yujian.ai.ui.fishguide.FishGuideTransitionCoordinator
import com.yujian.ai.ui.fishguide.FishGuideTransitionPhase
import com.yujian.ai.ui.fishguide.litCount
import com.yujian.ai.ui.fishguide.progressFraction
import com.yujian.ai.ui.fishguide.resolveFishGuideRingLayout
import com.yujian.ai.ui.fishguide.toFishGuidePresentation

private val GuideTitleColor = Color(0xFF083D40)
private val GuideSecondaryColor = Color(0xFF336265)
private val GuideGoldCountColor = Color(0xFFBC892A)

private val FishGuidePageTitleStyle = TextStyle(
    fontWeight = FontWeight.Bold,
    fontSize = 24.sp,
    lineHeight = 30.sp,
    color = GuideTitleColor,
)

@Composable
fun FishGuideHomeScreen(
    species: List<FishGuideItem>,
    loading: Boolean,
    offlinePreview: Boolean,
    error: String?,
    resolveAssetUrl: (String?) -> String?,
    onBack: () -> Unit,
    onRetry: () -> Unit,
    onSpeciesClick: (FishGuideItem) -> Unit,
    transitionCoordinator: FishGuideTransitionCoordinator? = null,
    onSpeciesClickWithOrigin: ((FishGuideItem, FishGuideFlightOrigin) -> Unit)? = null,
) {
    val localCoordinator = remember { FishGuideTransitionCoordinator() }
    val coordinator = transitionCoordinator ?: localCoordinator
    val reduceMotion = rememberFishGuideReduceMotion()
    val presentedItems = remember(species, resolveAssetUrl) {
        species.toFishGuidePresentation(resolveAssetUrl)
    }

    var focusedSpeciesId by rememberSaveable {
        mutableStateOf(coordinator.savedSelectedSpeciesId ?: species.firstOrNull()?.id)
    }
    val focusedItem = remember(presentedItems, focusedSpeciesId) {
        presentedItems.firstOrNull { it.id == focusedSpeciesId } ?: presentedItems.firstOrNull()
    }

    val safeInsets = WindowInsets.safeDrawing.asPaddingValues()
    val layoutDirection = LocalLayoutDirection.current
    val density = LocalDensity.current

    // Non-flying chrome fade during ring -> detail shared-element transition.
    val flightP = coordinator.progress.value
    val isFlyingFromRing = coordinator.fromRing && coordinator.phase != FishGuideTransitionPhase.IDLE
    val chromeAlpha = if (isFlyingFromRing) {
        (1f - flightP / (340f / 490f)).coerceIn(0f, 1f)
    } else 1f
    val chromeScale = 1f - 0.16f * (1f - chromeAlpha)

    val handleOpen = { item: FishGuideItem, origin: FishGuideFlightOrigin? ->
        coordinator.savedSelectedSpeciesId = item.id
        if (origin != null && onSpeciesClickWithOrigin != null) {
            onSpeciesClickWithOrigin(item, origin)
        } else {
            onSpeciesClick(item)
        }
    }

    FishGuideBackground {
        if (loading && species.isEmpty()) {
            FishGuideLoadingState(onBack)
            return@FishGuideBackground
        }

        BoxWithConstraints(
            modifier = Modifier
                .fillMaxSize()
                .padding(
                    start = safeInsets.calculateStartPadding(layoutDirection),
                    end = safeInsets.calculateEndPadding(layoutDirection),
                    bottom = safeInsets.calculateBottomPadding(),
                ),
        ) {
            val layout = resolveFishGuideRingLayout(
                availableWidthDp = maxWidth.value,
                availableHeightDp = maxHeight.value - safeInsets.calculateTopPadding().value,
                fontScale = density.fontScale,
            )

            val contentModifier = Modifier
                .fillMaxSize()
                .then(if (layout.needsVerticalScroll) Modifier.verticalScroll(rememberScrollState()) else Modifier)

            Column(
                modifier = contentModifier,
                horizontalAlignment = Alignment.CenterHorizontally,
            ) {
                YuJianBackCenterTitleTopBar(
                    title = "鱼鉴",
                    onBack = onBack,
                    titleStyle = FishGuidePageTitleStyle,
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = YuJianSpacing.xs),
                )

                if (offlinePreview) {
                    Text(
                        text = "离线内容",
                        style = YuJianTypography.caption.copy(color = GuideSecondaryColor.copy(alpha = 0.85f)),
                        modifier = Modifier.padding(top = 2.dp),
                    )
                } else if (error != null && species.isNotEmpty()) {
                    Text(
                        text = "鱼种资料暂时无法更新",
                        style = YuJianTypography.caption.copy(color = GuideSecondaryColor.copy(alpha = 0.85f)),
                        modifier = Modifier.padding(top = 2.dp),
                    )
                }

                if (species.isEmpty()) {
                    Spacer(Modifier.weight(1f, fill = !layout.needsVerticalScroll))
                    FishGuideEmptyState(
                        error = error,
                        loading = loading,
                        onRetry = onRetry,
                    )
                    Spacer(Modifier.weight(1f, fill = !layout.needsVerticalScroll))
                } else {
                    Column(
                        modifier = Modifier
                            .widthIn(max = layout.contentMaxWidthDp.dp)
                            .fillMaxWidth()
                            .graphicsLayer {
                                alpha = chromeAlpha
                                scaleX = chromeScale
                                scaleY = chromeScale
                            },
                        horizontalAlignment = Alignment.CenterHorizontally,
                    ) {
                        Spacer(Modifier.height((if (layout.needsVerticalScroll) 6 else 12).dp))
                        FishGuideCenteredProgressHeader(
                            species = species,
                            progressWidthDp = layout.progressWidthDp,
                            fontScale = density.fontScale,
                            reduceMotion = reduceMotion,
                        )
                    }

                    Spacer(Modifier.weight(1f, fill = !layout.needsVerticalScroll))

                    var focusedOrigin by remember { mutableStateOf<FishGuideFlightOrigin?>(null) }

                    FishGuideRingView(
                        items = presentedItems,
                        layout = layout,
                        initialAngleDeg = coordinator.savedRingAngleDeg,
                        selectedSpeciesId = focusedSpeciesId,
                        pendingReturnSpeciesId = coordinator.pendingReturnSpeciesId,
                        playUnfold = !coordinator.hasPlayedUnfoldThisSession,
                        reduceMotion = reduceMotion,
                        transitionCoordinator = coordinator,
                        onUnfoldFinished = { coordinator.hasPlayedUnfoldThisSession = true },
                        onAngleChanged = { coordinator.savedRingAngleDeg = it },
                        onFocusChanged = { item ->
                            focusedSpeciesId = item.id
                            coordinator.savedSelectedSpeciesId = item.id
                        },
                        onCardTap = { item, origin ->
                            handleOpen(item.source, origin)
                        },
                        onFocusedOriginChanged = { focusedOrigin = it },
                        modifier = Modifier.padding(vertical = 4.dp),
                    )

                    Text(
                        text = "滑动旋转 · 轻点鱼卡查看详情",
                        color = GuideSecondaryColor.copy(alpha = 0.88f),
                        fontSize = 14.sp,
                        fontWeight = FontWeight.Normal,
                        textAlign = TextAlign.Center,
                        modifier = Modifier
                            .padding(top = 8.dp, bottom = 10.dp)
                            .graphicsLayer {
                                alpha = chromeAlpha
                                scaleX = chromeScale
                                scaleY = chromeScale
                            },
                    )

                    Spacer(Modifier.weight(1f, fill = !layout.needsVerticalScroll))

                    focusedItem?.let { current ->
                        FishGuideCtaButton(
                            text = "查看${current.name}",
                            widthDp = layout.ctaWidthDp.dp,
                            heightDp = layout.ctaHeightDp.dp,
                            onClick = {
                                handleOpen(
                                    current.source,
                                    focusedOrigin?.takeIf { it.speciesId == current.id && !it.rectInWindow.isEmpty },
                                )
                            },
                            modifier = Modifier
                                .padding(bottom = (if (layout.needsVerticalScroll) 20 else 28).dp)
                                .testTag("fish_species_action"),
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun FishGuideCenteredProgressHeader(
    species: List<FishGuideItem>,
    progressWidthDp: Float,
    fontScale: Float,
    reduceMotion: Boolean,
) {
    val speciesIds = remember(species) { species.map { it.id } }
    val currentLitCount = species.litCount()
    var previousLitCount by remember(speciesIds) { mutableIntStateOf(currentLitCount) }
    val progressDuration = if (currentLitCount < previousLitCount) 240 else 300
    SideEffect { previousLitCount = currentLitCount }
    val countSp = if (fontScale > 1.25f) 40.sp else 52.sp

    Column(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = YuJianSpacing.md)
            .semantics(mergeDescendants = true) {
                contentDescription = "已点亮 $currentLitCount / ${species.size} 种"
            },
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        Text(
            text = buildAnnotatedString {
                withStyle(
                    SpanStyle(
                        fontWeight = FontWeight.Medium,
                        fontSize = 18.sp,
                        color = GuideTitleColor,
                    ),
                ) { append("已点亮 ") }
                withStyle(
                    SpanStyle(
                        fontWeight = FontWeight.Bold,
                        fontSize = countSp,
                        color = GuideGoldCountColor,
                    ),
                ) { append("$currentLitCount") }
                withStyle(
                    SpanStyle(
                        fontWeight = FontWeight.Normal,
                        fontSize = 19.sp,
                        color = GuideTitleColor.copy(alpha = 0.85f),
                    ),
                ) { append(" / ") }
                withStyle(
                    SpanStyle(
                        fontWeight = FontWeight.SemiBold,
                        fontSize = 21.sp,
                        color = GuideTitleColor,
                    ),
                ) { append("${species.size}") }
                withStyle(
                    SpanStyle(
                        fontWeight = FontWeight.Normal,
                        fontSize = 18.sp,
                        color = GuideTitleColor.copy(alpha = 0.85f),
                    ),
                ) { append(" 种") }
            },
            textAlign = TextAlign.Center,
            maxLines = 1,
        )
        FishGuideProgress(
            fraction = species.progressFraction(),
            modifier = Modifier
                .width(progressWidthDp.dp)
                .testTag("fish_guide_progress"),
            reduceMotion = reduceMotion,
            durationMillis = progressDuration,
        )
    }
}

@Composable
private fun FishGuideLoadingState(onBack: () -> Unit) {
    val safeInsets = WindowInsets.safeDrawing.asPaddingValues()
    Column(
        modifier = Modifier
            .fillMaxSize()
            .padding(bottom = safeInsets.calculateBottomPadding())
            .semantics { contentDescription = "正在加载鱼鉴资料" },
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        YuJianBackCenterTitleTopBar(
            title = "鱼鉴",
            onBack = onBack,
            titleStyle = FishGuidePageTitleStyle,
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = YuJianSpacing.xs),
        )
        Spacer(Modifier.height(18.dp))
        Box(
            Modifier
                .width(190.dp)
                .height(42.dp)
                .background(Color.White.copy(alpha = 0.36f), RoundedCornerShape(10.dp)),
        )
        Spacer(Modifier.height(10.dp))
        Box(
            Modifier
                .width(204.dp)
                .height(5.dp)
                .background(Color.White.copy(alpha = 0.42f), RoundedCornerShape(50)),
        )
        Spacer(Modifier.weight(1f))
        Box(
            Modifier
                .size(260.dp)
                .background(Color.White.copy(alpha = 0.22f), RoundedCornerShape(130.dp)),
        )
        Spacer(Modifier.weight(1f))
        Box(
            Modifier
                .width(232.dp)
                .height(54.dp)
                .padding(bottom = 0.dp)
                .background(Color(0x55096161), RoundedCornerShape(27.dp)),
        )
        Spacer(Modifier.height(28.dp))
    }
}

@Composable
private fun FishGuideEmptyState(
    error: String?,
    loading: Boolean,
    onRetry: () -> Unit,
) {
    val failed = error != null
    YuJianGlassCard(
        modifier = Modifier
            .fillMaxWidth()
            .widthIn(max = 420.dp)
            .padding(horizontal = YuJianSpacing.md, vertical = YuJianSpacing.md),
        level = YuJianGlassLevel.Light,
        contentPadding = PaddingValues(YuJianSpacing.lg),
    ) {
        Column(
            modifier = Modifier.fillMaxWidth(),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(YuJianSpacing.xs),
        ) {
            Text(
                text = when {
                    failed -> "当前无法加载鱼种资料"
                    loading -> "正在加载鱼种资料"
                    else -> "暂无可用鱼种资料"
                },
                style = YuJianTypography.sectionTitle,
                textAlign = TextAlign.Center,
            )
            Text(
                text = if (failed) "检查网络后重试" else "稍后可以再次查看鱼种资料。",
                style = YuJianTypography.caption,
                textAlign = TextAlign.Center,
            )
            if (failed && !loading) {
                YuJianPrimaryButton(
                    text = "检查网络后重试",
                    onClick = onRetry,
                    leadingIcon = { Icon(Icons.Rounded.Refresh, contentDescription = null) },
                    modifier = Modifier.padding(top = YuJianSpacing.xs),
                )
            }
        }
    }
}

@Composable
internal fun rememberFishGuideReduceMotion(): Boolean {
    val context = LocalContext.current.applicationContext
    var reduceMotion by remember(context) { mutableStateOf(readFishGuideReduceMotion(context)) }

    DisposableEffect(context) {
        val resolver = context.contentResolver
        val observer = object : ContentObserver(Handler(Looper.getMainLooper())) {
            override fun onChange(selfChange: Boolean) {
                reduceMotion = readFishGuideReduceMotion(context)
            }
        }
        val uri = Settings.Global.getUriFor(Settings.Global.ANIMATOR_DURATION_SCALE)
        runCatching { resolver.registerContentObserver(uri, false, observer) }
        val transitionUri = Settings.Global.getUriFor(Settings.Global.TRANSITION_ANIMATION_SCALE)
        runCatching { resolver.registerContentObserver(transitionUri, false, observer) }
        onDispose { runCatching { resolver.unregisterContentObserver(observer) } }
    }

    return reduceMotion
}

private fun readFishGuideReduceMotion(context: Context): Boolean = runCatching {
    Settings.Global.getFloat(context.contentResolver, Settings.Global.ANIMATOR_DURATION_SCALE, 1f) <= 0f ||
        Settings.Global.getFloat(context.contentResolver, Settings.Global.TRANSITION_ANIMATION_SCALE, 1f) <= 0f
}.getOrDefault(false)
