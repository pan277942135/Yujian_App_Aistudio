package com.yujian.ai.ui.mycatches.filter

import com.yujian.ai.ui.feedback.*
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.material3.minimumInteractiveComponentSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.yujian.ai.ui.components.FishIllustration
import java.util.Locale

/**
 * Frozen `02_Species.png` multi-select species grid inside the R4 Aqua Glass bottom sheet.
 * Holds its own local selection & search query; confirms atomically back to `draft`.
 */
@Composable
fun SpeciesEditor(
    editor: FilterEditorRoute.Species,
    candidates: List<SpeciesCandidate>,
    animationsEnabled: Boolean,
    bottomInsetPadding: PaddingValues,
    onBack: () -> Unit,
    onQueryChange: (String) -> Unit,
    onToggleSpecies: (String) -> Unit,
    onClearSelection: () -> Unit,
    onConfirm: () -> Unit,
) {
    val keyboard = LocalSoftwareKeyboardController.current
    val fontScale = LocalDensity.current.fontScale

    // Filter only by search query — keep archive ordering strictly stable while user taps tiles.
    val visibleCandidates = remember(candidates, editor.searchQuery) {
        val needle = editor.searchQuery.trim().lowercase(Locale.ROOT)
        if (needle.isEmpty()) candidates
        else candidates.filter { sp ->
            sp.name.lowercase(Locale.ROOT).contains(needle) ||
                sp.key.lowercase(Locale.ROOT).contains(needle)
        }
    }
    val totalSelectedCount = editor.localSelected.size

    Column(modifier = Modifier.fillMaxSize()) {
        // Header: back + "全部鱼种" + "已选 N 种"
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(start = 10.dp, end = R4Tokens.SheetPadX, top = 0.dp, bottom = 6.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            R4BackButton(onClick = {
                keyboard?.hide()
                onBack()
            })
            Spacer(Modifier.width(2.dp))
            Text(
                text = "全部鱼种",
                color = R4Tokens.Ink,
                fontSize = 23.sp,
                fontWeight = FontWeight.Bold,
                modifier = Modifier.weight(1f),
            )
            Text(
                text = "已选 $totalSelectedCount 种",
                color = R4Tokens.SubInk,
                fontSize = 14.sp,
                fontWeight = FontWeight.Medium,
                maxLines = 1,
            )
        }

        // Local search field (the ONLY IME-enabled input inside the filter sheet)
        val searchShape = RoundedCornerShape(22.dp)
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = R4Tokens.SheetPadX)
                .height(44.dp)
                .shadow(1.dp, searchShape, ambientColor = R4Tokens.Ink.copy(alpha = 0.08f))
                .clip(searchShape)
                .background(Color(0xE8F3FCFB))
                .border(1.dp, Color.White.copy(alpha = 0.90f), searchShape)
                .padding(horizontal = 14.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Icon(
                imageVector = Icons.Rounded.Search,
                contentDescription = null,
                tint = R4Tokens.Ink.copy(alpha = 0.72f),
                modifier = Modifier.size(19.dp),
            )
            Spacer(Modifier.width(8.dp))
            Box(Modifier.weight(1f), contentAlignment = Alignment.CenterStart) {
                if (editor.searchQuery.isEmpty()) {
                    Text(
                        text = "搜索鱼种",
                        color = R4Tokens.MutedInk,
                        fontSize = 15.sp,
                        maxLines = 1,
                    )
                }
                BasicTextField(
                    value = editor.searchQuery,
                    onValueChange = onQueryChange,
                    singleLine = true,
                    textStyle = TextStyle(color = R4Tokens.Ink, fontSize = 15.sp),
                    cursorBrush = SolidColor(R4Tokens.ActiveEnd),
                    keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search),
                    keyboardActions = KeyboardActions(onSearch = { keyboard?.hide() }),
                    modifier = Modifier.fillMaxWidth(),
                )
            }
            if (editor.searchQuery.isNotEmpty()) {
                Box(
                    modifier = Modifier
                        .minimumInteractiveComponentSize()
                        .size(28.dp)
                        .clip(CircleShape)
                        .clickable(role = Role.Button) { onQueryChange("") }
                        .semantics { contentDescription = "清除鱼种搜索" },
                    contentAlignment = Alignment.Center,
                ) {
                    Icon(
                        imageVector = Icons.Rounded.Close,
                        contentDescription = null,
                        tint = R4Tokens.SubInk,
                        modifier = Modifier.size(16.dp),
                    )
                }
            }
        }

        Spacer(Modifier.height(12.dp))

        // Adaptive 3-col (2-col on narrow screen or large font) species grid
        BoxWithConstraints(
            modifier = Modifier
                .weight(1f)
                .fillMaxWidth()
                .padding(horizontal = R4Tokens.SheetPadX),
        ) {
            val columns = if (maxWidth < 345.dp || fontScale >= 1.25f) 2 else 3
            if (visibleCandidates.isEmpty()) {
                Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                    Text(
                        text = if (candidates.isEmpty()) "还没有可筛选的鱼种记录" else rfTitle(136) + " · " + rfAction(136),
                        modifier = if (candidates.isEmpty()) Modifier else Modifier.clickable(role=Role.Button) { onQueryChange("") }.padding(16.dp),
                        color = R4Tokens.MutedInk,
                        fontSize = 14.sp,
                        textAlign = TextAlign.Center,
                    )
                }
            } else {
                LazyVerticalGrid(
                    columns = GridCells.Fixed(columns),
                    modifier = Modifier.fillMaxSize(),
                    contentPadding = PaddingValues(bottom = 12.dp),
                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                    verticalArrangement = Arrangement.spacedBy(10.dp),
                ) {
                    items(visibleCandidates, key = { it.key }) { species ->
                        SpeciesGridTile(
                            species = species,
                            isSelected = species.key in editor.localSelected,
                            animationsEnabled = animationsEnabled,
                            onClick = { onToggleSpecies(species.key) },
                        )
                    }
                }
            }
        }

        // Fixed footer bar
        R4FooterBar(
            resetLabel = "清空",
            primaryLabel = "确定（$totalSelectedCount 种）",
            onReset = onClearSelection,
            onPrimary = {
                keyboard?.hide()
                onConfirm()
            },
            resetEnabled = totalSelectedCount > 0,
            primaryEnabled = true,
            resetTestTag = "mc4_species_clear",
            primaryTestTag = "mc4_species_confirm",
            animationsEnabled = animationsEnabled,
            modifier = Modifier.padding(
                top = 8.dp,
                bottom = maxOf(bottomInsetPadding.calculateBottomPadding(), 10.dp),
            ),
        )
    }
}

@Composable
private fun SpeciesGridTile(
    species: SpeciesCandidate,
    isSelected: Boolean,
    animationsEnabled: Boolean,
    onClick: () -> Unit,
) {
    val drawableRes = remember(species.key, species.name) {
        FilterAssets.speciesDrawableRes(species.key, species.name)
    }
    val interactionSource = remember { MutableInteractionSource() }
    val pressed by interactionSource.collectIsPressedAsState()
    val scale by animateFloatAsState(
        targetValue = if (pressed && animationsEnabled) 0.96f else 1f,
        animationSpec = tween(if (animationsEnabled) R4Tokens.PressDurationMs else 0),
        label = "speciesTileScale",
    )
    val borderColor by animateColorAsState(
        targetValue = if (isSelected) Color(0xFF45B5B8) else Color.White.copy(alpha = 0.88f),
        animationSpec = tween(if (animationsEnabled) R4Tokens.ChoiceDurationMs else 0),
        label = "speciesTileBorder",
    )
    val tileShape = RoundedCornerShape(16.dp)
    val bgBrush = if (isSelected) {
        Brush.verticalGradient(listOf(Color(0xE8D4F4F4), Color(0xE8B9E8E9)))
    } else {
        Brush.verticalGradient(listOf(Color(0xE8F3FCFB), Color(0xE0E0F5F4)))
    }

    Box(
        modifier = Modifier
            .fillMaxWidth()
            .heightIn(min = 122.dp)
            .graphicsLayer {
                scaleX = scale
                scaleY = scale
            }
            .shadow(
                elevation = if (isSelected) 3.dp else 1.dp,
                shape = tileShape,
                ambientColor = R4Tokens.ActiveMid.copy(alpha = 0.14f),
            )
            .clip(tileShape)
            .background(bgBrush)
            .border(if (isSelected) 1.5.dp else 1.dp, borderColor, tileShape)
            .clickable(
                interactionSource = interactionSource,
                indication = null,
                role = Role.Checkbox,
                onClick = onClick,
            )
            .semantics {
                selected = isSelected
                contentDescription = "${species.name} ${species.count}条"
            }
            .padding(horizontal = 6.dp, vertical = 8.dp),
    ) {
        // Top-right selection badge
        Box(
            modifier = Modifier
                .align(Alignment.TopEnd)
                .size(21.dp)
                .clip(CircleShape)
                .then(
                    if (isSelected) {
                        Modifier.background(R4Tokens.ActiveEnd)
                    } else {
                        Modifier
                            .background(Color.White.copy(alpha = 0.55f))
                            .border(1.3.dp, R4Tokens.SubInk.copy(alpha = 0.58f), CircleShape)
                    },
                ),
            contentAlignment = Alignment.Center,
        ) {
            if (isSelected) {
                Icon(
                    imageVector = Icons.Rounded.Check,
                    contentDescription = null,
                    tint = Color.White,
                    modifier = Modifier.size(14.dp),
                )
            }
        }

        Column(
            modifier = Modifier
                .fillMaxWidth()
                .align(Alignment.Center)
                .padding(top = 12.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(4.dp),
        ) {
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(62.dp),
                contentAlignment = Alignment.Center,
            ) {
                if (drawableRes != null) {
                    Image(
                        painter = painterResource(id = drawableRes),
                        contentDescription = null,
                        contentScale = ContentScale.Fit,
                        modifier = Modifier.fillMaxSize(),
                    )
                } else {
                    FishIllustration(
                        size = 56.dp,
                        bodyColor = Color(0xFF4F8E8F).copy(alpha = 0.72f),
                    )
                }
            }
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.Center,
            ) {
                Text(
                    text = species.name,
                    color = R4Tokens.Ink,
                    fontSize = 14.sp,
                    fontWeight = FontWeight.SemiBold,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                Spacer(Modifier.width(4.dp))
                Text(
                    text = species.count.toString(),
                    color = R4Tokens.SubInk,
                    fontSize = 12.sp,
                    fontWeight = FontWeight.Normal,
                    maxLines = 1,
                )
            }
        }
    }
}
