package com.yujian.ai.ui.screens

import com.yujian.ai.ui.feedback.*
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.boundsInWindow
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.GridItemSpan
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.BrokenImage
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.Image
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.yujian.ai.knowledge.FishGuideItem
import com.yujian.ai.ui.designsystem.components.YuJianBackTitleTopBar
import com.yujian.ai.ui.designsystem.components.YuJianTextAction
import com.yujian.ai.ui.designsystem.components.YuJianTextActionRole
import com.yujian.ai.ui.fishguide.toFishGuidePresentation
import com.yujian.ai.ui.recognition.result.RecognitionSpeciesSearch
import com.yujian.ai.ui.recognition.result.SpeciesSelectorEntryContext
import com.yujian.ai.ui.recognition.result.SpeciesSelectorRecentStore
import com.yujian.ai.ui.recognition.result.SpeciesSelectorSectionKind
import com.yujian.ai.ui.recognition.result.SpeciesThumbnailLoadResult
import com.yujian.ai.ui.recognition.result.SpeciesThumbnailLoader
import com.yujian.ai.ui.recognition.result.SpeciesThumbnailRequest
import com.yujian.ai.ui.recognition.result.SpeciesThumbnailStatus
import com.yujian.ai.ui.theme.DeepInk
import com.yujian.ai.ui.theme.MutedInk
import com.yujian.ai.ui.theme.SoftWater
import com.yujian.ai.ui.theme.WaterTeal
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

@Composable
fun RecognitionSpeciesSelectorScreen(
    species: List<FishGuideItem>,
    resolveCoverUrl: (String?) -> String?,
    selectedSpeciesId: String,
    entryContext: SpeciesSelectorEntryContext,
    onBack: () -> Unit,
    onSelect: (FishGuideItem) -> Unit,
    onUnconfirmed: () -> Unit,
    onSelectAt: ((FishGuideItem,Offset?) -> Unit)? = null,
) {
    val context = LocalContext.current
    val configuration = LocalConfiguration.current
    val recentStore = remember(context) { SpeciesSelectorRecentStore(context) }
    var recentIds by remember(context) { mutableStateOf(recentStore.read()) }
    var query by remember { mutableStateOf("") }
    var settledQuery by remember { mutableStateOf("") }
    var queryGeneration by remember { mutableIntStateOf(0) }
    var committing by remember { mutableStateOf(false) }
    var choosingId by remember(selectedSpeciesId) { mutableStateOf(selectedSpeciesId) }
    val scope = rememberCoroutineScope()

    // 2 columns normally; graceful 1-column fallback on very narrow screens or large font scales.
    val columns = if (configuration.screenWidthDp <= 340 || configuration.fontScale >= 1.3f) 1 else 2

    val uniqueSpecies = remember(species) { RecognitionSpeciesSearch.dedupeById(species) }
    val resolvedMedia = remember(uniqueSpecies, resolveCoverUrl) {
        uniqueSpecies.toFishGuidePresentation(resolveCoverUrl)
            .associate { it.id to (it.imageUrl to it.imageCacheIdentity) }
    }
    val defaultSections = remember(uniqueSpecies, selectedSpeciesId, recentIds) {
        RecognitionSpeciesSearch.buildDefaultSections(
            species = uniqueSpecies,
            selectedSpeciesId = selectedSpeciesId,
            recentIds = recentIds,
        )
    }

    val feedback = androidx.compose.ui.platform.LocalHapticFeedback.current
    val reduced = com.yujian.ai.ui.designsystem.motion.rememberYuJianReduceMotion()
    fun choose(item: FishGuideItem, origin: Offset?) {
        if (committing) return
        committing = true
        choosingId = item.id
        scope.launch {
            if (onSelectAt == null && !reduced) delay(110L)
            feedback.performHapticFeedback(androidx.compose.ui.hapticfeedback.HapticFeedbackType.TextHandleMove)
            recentIds = recentStore.commit(item.id)
            if (onSelectAt != null) onSelectAt(item,origin) else onSelect(item)
        }
    }

    // Latest-query-wins debounced search.
    LaunchedEffect(query) {
        val generation = ++queryGeneration
        if (query.isBlank()) {
            settledQuery = ""
        } else {
            delay(180L)
            if (generation == queryGeneration) {
                settledQuery = query
            }
        }
    }

    val searching = query.isNotBlank() && query != settledQuery
    val results = remember(uniqueSpecies, settledQuery) {
        if (settledQuery.isBlank()) emptyList() else RecognitionSpeciesSearch.search(uniqueSpecies, settledQuery)
    }

    Box(Modifier.fillMaxSize()) {
        BgContentSurface()
        Column(Modifier.fillMaxSize()) {
            YuJianBackTitleTopBar(title = "选择鱼种", onBack = onBack)

            OutlinedTextField(
                value = query,
                onValueChange = { query = it },
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 20.dp, vertical = 8.dp)
                    .testTag("recognition-species-selector-search"),
                singleLine = true,
                placeholder = { Text("搜索鱼种、别名或拼音", color = MutedInk) },
                leadingIcon = { Icon(Icons.Rounded.Search, contentDescription = null, tint = MutedInk) },
                trailingIcon = if (query.isNotEmpty()) {
                    {
                        IconButton(onClick = { query = "" }, enabled = !committing) {
                            Icon(Icons.Rounded.Close, contentDescription = "清除搜索", tint = MutedInk)
                        }
                    }
                } else null,
                enabled = !committing,
                shape = RoundedCornerShape(16.dp),
                colors = OutlinedTextFieldDefaults.colors(
                    focusedContainerColor = Color(0xDDF7FAFB),
                    unfocusedContainerColor = Color(0xCFF7FAFB),
                    focusedBorderColor = WaterTeal,
                    unfocusedBorderColor = Color(0x4DFFFFFF),
                ),
            )

            when {
                query.isBlank() -> {
                    LazyVerticalGrid(
                        columns = GridCells.Fixed(columns),
                        modifier = Modifier.weight(1f).fillMaxWidth(),
                        contentPadding = PaddingValues(horizontal = 20.dp, vertical = 8.dp),
                        horizontalArrangement = Arrangement.spacedBy(10.dp),
                        verticalArrangement = Arrangement.spacedBy(10.dp),
                    ) {
                        defaultSections.forEach { section ->
                            item(
                                key = "header:${section.kind.name}:${section.title}",
                                span = { GridItemSpan(maxLineSpan) },
                            ) {
                                Text(
                                    text = section.title,
                                    color = if (section.kind == SpeciesSelectorSectionKind.GROUPED_INITIAL) MutedInk else DeepInk,
                                    fontSize = if (section.kind == SpeciesSelectorSectionKind.GROUPED_INITIAL) 14.sp else 17.sp,
                                    lineHeight = 22.sp,
                                    fontWeight = FontWeight.SemiBold,
                                    modifier = Modifier.padding(top = 8.dp, bottom = 2.dp),
                                )
                            }
                            items(
                                items = section.items,
                                key = { item -> "species:${item.id}" },
                            ) { item ->
                                val media = resolvedMedia[item.id]
                                SpeciesGridCard(
                                    item = item,
                                    selected = item.id == choosingId,
                                    pinnedLabel = if (section.kind == SpeciesSelectorSectionKind.PINNED_SELECTED) "已选择" else null,
                                    imageUrl = media?.first,
                                    mediaVersionKey = media?.second,
                                    enabled = !committing,
                                    testTag = "recognition-species-item-${item.id}",
                                    onClick = { choose(item,it) },
                                )
                            }
                        }
                    }
                }
                searching -> {
                    Box(Modifier.weight(1f).fillMaxWidth(), contentAlignment = Alignment.TopCenter) {
                        CircularProgressIndicator(
                            color = WaterTeal,
                            modifier = Modifier.padding(top = 32.dp).size(26.dp),
                            strokeWidth = 2.dp,
                        )
                    }
                }
                results.isEmpty() -> {
                    Column(
                        Modifier.weight(1f).fillMaxWidth().padding(top = 36.dp),
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.spacedBy(12.dp),
                    ) {
                        Text(rfTitle(29) + " · " + rfBody(29), color = MutedInk, fontSize = 15.sp, lineHeight = 22.sp)
                        YuJianTextAction(
                            text = rfAction(29),
                            onClick = { query = "" },
                            role = YuJianTextActionRole.NORMAL,
                            enabled = !committing,
                        )
                    }
                }
                else -> {
                    LazyVerticalGrid(
                        columns = GridCells.Fixed(columns),
                        modifier = Modifier.weight(1f).fillMaxWidth(),
                        contentPadding = PaddingValues(horizontal = 20.dp, vertical = 8.dp),
                        horizontalArrangement = Arrangement.spacedBy(10.dp),
                        verticalArrangement = Arrangement.spacedBy(10.dp),
                    ) {
                        items(
                            items = results,
                            key = { item -> "search:${item.id}" },
                        ) { item ->
                            val media = resolvedMedia[item.id]
                            SpeciesGridCard(
                                item = item,
                                selected = item.id == choosingId,
                                pinnedLabel = if (item.id == selectedSpeciesId) "已选择" else null,
                                imageUrl = media?.first,
                                mediaVersionKey = media?.second,
                                enabled = !committing,
                                testTag = "recognition-species-result-${item.id}",
                                onClick = { choose(item,it) },
                            )
                        }
                    }
                }
            }

            if (entryContext != SpeciesSelectorEntryContext.EDIT_CONFIRMED) {
                Box(
                    Modifier
                        .fillMaxWidth()
                        .navigationBarsPadding()
                        .padding(horizontal = 24.dp, vertical = 12.dp),
                    contentAlignment = Alignment.Center,
                ) {
                    YuJianTextAction(
                        text = "暂不确认鱼种",
                        onClick = onUnconfirmed,
                        role = YuJianTextActionRole.MUTED,
                        enabled = !committing,
                    )
                }
            }
        }
    }
}

@Composable
private fun SpeciesGridCard(
    item: FishGuideItem,
    selected: Boolean,
    pinnedLabel: String?,
    imageUrl: String?,
    mediaVersionKey: String?,
    enabled: Boolean,
    testTag: String,
    onClick: (Offset?) -> Unit,
) {
    var origin by remember(item.id) { mutableStateOf<Offset?>(null) }
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .heightIn(min = 68.dp)
            .clip(RoundedCornerShape(16.dp))
            .background(if (selected) SoftWater else Color(0xEAF7FAFB))
            .border(
                width = if (selected) 2.dp else 1.dp,
                color = if (selected) WaterTeal else Color(0x40FFFFFF),
                shape = RoundedCornerShape(16.dp),
            )
            .semantics(mergeDescendants = true) {
                this.selected = selected
                if (selected) stateDescription = "已选择"
            }
            .clickable(enabled = enabled, role = Role.Button) { onClick(origin) }
            .testTag(testTag)
            .padding(horizontal = 10.dp, vertical = 10.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        SpeciesThumbnail(
            speciesId = item.id,
            speciesName = item.nameCn,
            imageUrl = imageUrl,
            mediaVersionKey = mediaVersionKey,
            modifier = Modifier.size(width = 56.dp, height = 42.dp),
        )
        Spacer(Modifier.width(10.dp))
        Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
            Text(
                text = item.nameCn,
                modifier = Modifier.onGloballyPositioned { origin=it.boundsInWindow().center },
                color = DeepInk,
                fontSize = 15.sp,
                lineHeight = 20.sp,
                fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Medium,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis,
            )
            val subtitle = pinnedLabel ?: item.aliases.firstOrNull()?.takeIf(String::isNotBlank)
            if (subtitle != null) {
                Text(
                    text = subtitle,
                    color = if (pinnedLabel != null) WaterTeal else MutedInk,
                    fontSize = 11.sp,
                    lineHeight = 14.sp,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
        }
        if (selected) {
            SelectedMark(Modifier.padding(start = 6.dp))
        }
    }
}

/**
 * Lazy, singleflight, downsampled species thumbnail with explicit LOADING / READY / MISSING / FAILED
 * states. Never masquerades a generic fish icon as a real species photo and never blocks selection.
 */
@Composable
private fun SpeciesThumbnail(
    speciesId: String,
    speciesName: String,
    imageUrl: String?,
    mediaVersionKey: String?,
    modifier: Modifier = Modifier,
) {
    val density = LocalDensity.current
    val targetWidthPx = with(density) { 56.dp.roundToPx() }.coerceAtLeast(64)
    val targetHeightPx = with(density) { 42.dp.roundToPx() }.coerceAtLeast(48)
    val request = remember(speciesId, imageUrl, mediaVersionKey, targetWidthPx, targetHeightPx) {
        SpeciesThumbnailRequest(
            speciesId = speciesId,
            imageUrl = imageUrl,
            mediaVersionKey = mediaVersionKey,
            targetWidthPx = targetWidthPx,
            targetHeightPx = targetHeightPx,
        )
    }
    var state by remember(request.cacheKey) {
        val cached = SpeciesThumbnailLoader.peek(request)
        mutableStateOf(
            when {
                imageUrl.isNullOrBlank() -> SpeciesThumbnailLoadResult(SpeciesThumbnailStatus.MISSING)
                cached != null -> SpeciesThumbnailLoadResult(SpeciesThumbnailStatus.READY, cached)
                else -> SpeciesThumbnailLoadResult(SpeciesThumbnailStatus.LOADING)
            },
        )
    }
    LaunchedEffect(request.cacheKey) {
        if (imageUrl.isNullOrBlank()) {
            state = SpeciesThumbnailLoadResult(SpeciesThumbnailStatus.MISSING)
            return@LaunchedEffect
        }
        if (state.status == SpeciesThumbnailStatus.READY && state.bitmap != null) return@LaunchedEffect
        state = SpeciesThumbnailLoader.load(request)
    }

    Box(
        modifier = modifier
            .clip(RoundedCornerShape(10.dp))
            .background(Color(0x14227877)),
        contentAlignment = Alignment.Center,
    ) {
        when (state.status) {
            SpeciesThumbnailStatus.READY -> {
                val bmp = state.bitmap
                if (bmp != null && !bmp.isRecycled) {
                    Image(
                        bitmap = bmp.asImageBitmap(),
                        contentDescription = "${speciesName}照片",
                        modifier = Modifier.fillMaxSize(),
                        contentScale = ContentScale.Crop,
                    )
                } else {
                    Icon(
                        imageVector = Icons.Rounded.BrokenImage,
                        contentDescription = "图片暂不可用",
                        tint = MutedInk.copy(alpha = 0.7f),
                        modifier = Modifier.size(18.dp),
                    )
                }
            }
            SpeciesThumbnailStatus.LOADING -> {
                Box(Modifier.fillMaxSize().background(Color(0x1A227877)))
            }
            SpeciesThumbnailStatus.MISSING -> {
                Icon(
                    imageVector = Icons.Rounded.Image,
                    contentDescription = "暂无物种图片",
                    tint = MutedInk.copy(alpha = 0.55f),
                    modifier = Modifier.size(18.dp),
                )
            }
            SpeciesThumbnailStatus.FAILED -> {
                Icon(
                    imageVector = Icons.Rounded.BrokenImage,
                    contentDescription = "图片加载失败",
                    tint = MutedInk.copy(alpha = 0.65f),
                    modifier = Modifier.size(18.dp),
                )
            }
        }
    }
}

@Composable
private fun SelectedMark(modifier: Modifier = Modifier) {
    Box(modifier.size(20.dp).clip(CircleShape).background(WaterTeal), contentAlignment = Alignment.Center) {
        Icon(Icons.Rounded.Check, contentDescription = "已选择", tint = Color.White, modifier = Modifier.size(14.dp))
    }
}
