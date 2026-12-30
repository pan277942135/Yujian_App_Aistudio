package com.yujian.ai.ui.screens

import androidx.activity.compose.BackHandler
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.*
import androidx.compose.foundation.*
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.interaction.*
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.*
import androidx.compose.foundation.text.*
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.blur
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.*
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.*
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.*
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.semantics.*
import androidx.compose.ui.text.TextRange
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.*
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.*
import com.yujian.ai.knowledge.FishGuideItem
import com.yujian.ai.recognition.result.components.R
import com.yujian.ai.ui.designsystem.motion.rememberYuJianReduceMotion
import com.yujian.ai.ui.recognition.result.SpeciesSelectorEntryContext

@Composable
fun RecognitionSpeciesSelectorScreen(
    species: List<FishGuideItem>,
    selectedSpeciesId: String,
    selectedName: String,
    recentId: String?,
    entryContext: SpeciesSelectorEntryContext,
    onBack: () -> Unit,
    onChoose: (FishGuideItem) -> Boolean,
) {
    var all by rememberSaveable { mutableStateOf(false) }
    var search by rememberSaveable { mutableStateOf(false) }
    var manual by rememberSaveable { mutableStateOf(false) }
    var query by rememberSaveable(stateSaver = TextFieldValue.Saver) { mutableStateOf(TextFieldValue()) }
    var draft by rememberSaveable(stateSaver = TextFieldValue.Saver) { mutableStateOf(TextFieldValue()) }
    val homeScroll = rememberScrollState()
    val allScroll = rememberScrollState()
    val resultsScroll = rememberScrollState()
    val manualScroll = rememberScrollState()
    val keyboard = LocalSoftwareKeyboardController.current
    val focus = LocalFocusManager.current
    val requester = remember { FocusRequester() }
    val page = when {
        manual -> "手动记录"
        search -> "搜索"
        all -> "全部鱼种"
        else -> "选择鱼种"
    }
    val reduced = rememberYuJianReduceMotion()
    val feedback = LocalHapticFeedback.current
    var locked by remember { mutableStateOf(false) }
    val latestQuery = query
    val activePage by rememberUpdatedState(page)
    val recent = recentId?.takeUnless { it == selectedSpeciesId }?.let(SpeciesR2::standard)
    val extras = remember(species) {
        species.filter { it.id.isNotBlank() && it.id != SpeciesR2.MANUAL && SpeciesR2.standard(it.id) == null }
            .distinctBy { it.id }
    }
    fun choose(item: FishGuideItem) {
        if (locked || activePage != page || search && !manual && (latestQuery != query || query.composition != null)) return
        locked = true
        if (onChoose(item)) {
            keyboard?.hide()
            feedback.performHapticFeedback(HapticFeedbackType.TextHandleMove)
        } else locked = false
    }
    fun back() {
        if (locked) return
        focus.clearFocus()
        when {
            manual -> manual = false
            search -> {
                search = false
                query = TextFieldValue()
            }
            all -> all = false
            else -> onBack()
        }
    }
    BackHandler { back() }
    val progress = remember(page, reduced) { Animatable(if (search && !manual || reduced) 1f else .34f) }
    LaunchedEffect(progress) {
        if (progress.value != 1f) progress.animateTo(1f, tween(270, easing = CubicBezierEasing(.22f,.78f,.29f,1f)))
    }
    LaunchedEffect(page) {
        if (manual || search) requester.requestFocus()
    }
    LaunchedEffect(query.text) { resultsScroll.scrollTo(0) }
    Box(Modifier.fillMaxSize().background(Color(0xFFBCEFED)).pointerInput(Unit) { detectTapGestures { focus.clearFocus() } }
        .testTag("recognition-species-selector").semantics { paneTitle = "选择鱼种"; stateDescription = entryContext.name }) {
        Image(painterResource(R.drawable.yj_sp2_water), null, Modifier.matchParentSize(), contentScale = ContentScale.Crop)
        Box(Modifier.matchParentSize().background(Brush.linearGradient(
            listOf(Color(0x38EDFFFF), Color(0x6BDBFFFB), Color(0x18CCFFFE)), start = Offset(0f,0f), end = Offset(320f,1600f))))
        BoxWithConstraints(Modifier.fillMaxSize().systemBarsPadding().imePadding(), contentAlignment = Alignment.TopCenter) {
            // In landscape the width is no longer a proxy for the space left above the IME.
            val wide = LocalConfiguration.current.orientation == android.content.res.Configuration.ORIENTATION_LANDSCAPE
            val u = (maxWidth / 360).coerceAtMost(if (wide) 1.dp else 1.45.dp)
            val scale = LocalDensity.current.fontScale
            val width = if (wide) minOf(maxWidth - u * 26, 480.dp) else u * 334
            val h = maxHeight
            val gap = u * 5
            val nav = if (wide && h < 240.dp && (search || manual)) 0.dp
                else maxOf(48.dp,u * 47,u * (29 * scale))
            val field = maxOf(u * 37,u * (25 * scale))
            val footer = maxOf(u * 41,u * (26 * scale))
            val quick = maxOf(u * 58,u * (26 * scale))
            val label = maxOf(u * 33,u * (24 * scale))
            val section = maxOf(u * (if (wide) 38 else 51),u * (26 * scale))
            val columns = if (scale > 1.4f || width < 281.dp) 2 else 3
            val height = ((h - nav - field - footer - quick - label - section - u * 49 - gap * 3) / 4)
                .coerceIn(u * 80,width * .312f).coerceAtLeast(u * (50 + 25 * scale))
            Column(Modifier.width(width).fillMaxHeight()) {
                Box(Modifier.fillMaxWidth().height(nav), contentAlignment = Alignment.Center) {
                    Glyph(R.drawable.yj_sp2_back, u * 22, "返回", Modifier.align(Alignment.CenterStart)
                        .width(48.dp).fillMaxHeight().clickable { back() }.padding(end = 48.dp - u * 22))
                    Label(if (search && !manual) "选择鱼种" else page, u * 18.4f)
                }
                if (!manual) {
                    Spacer(Modifier.height(u * 7))
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Row(Modifier.weight(1f).height(field).glass(u,search).padding(horizontal = u * 11),
                            verticalAlignment = Alignment.CenterVertically) {
                            Glyph(R.drawable.yj_sp2_search,u * 19,null)
                            Spacer(Modifier.width(u * 10))
                            PickerField(query, "搜索鱼种、别名或拼音", u, ImeAction.Search,
                                Modifier.weight(1f).fillMaxHeight().testTag("recognition-species-selector-search")
                                    .focusRequester(requester).onFocusChanged { if (it.isFocused) search = true },
                                { query = it }, { keyboard?.hide() })
                            if (query.text.isNotEmpty()) Glyph(R.drawable.yj_sp2_clear,u * 20,"清空",
                                Modifier.fillMaxHeight().width(u * 30).clickable {
                                    query = TextFieldValue()
                                    requester.requestFocus()
                                    keyboard?.show()
                                })
                        }
                        if (search) Label("取消",u * 14,Modifier.clickable { back() }.padding(u * 9),jade)
                    }
                }
                val scroll = when {
                    manual -> manualScroll
                    search -> resultsScroll
                    all -> allScroll
                    else -> homeScroll
                }
                Column(Modifier.weight(1f).fillMaxWidth().graphicsLayer {
                    alpha = progress.value
                    translationY = (1f-alpha) * (u * 7).toPx() / .66f
                }.verticalScroll(scroll)) {
                    if (manual) {
                        ManualEntry(draft, u, requester, { draft = it }, {
                            if (draft.composition == null) SpeciesR2.manual(draft.text)?.let(::choose)
                        }, ::back)
                    } else {
                        val items = when {
                            search && query.text.isBlank() -> (listOfNotNull(recent) + SpeciesR2.common).distinctBy { it.id }.take(9)
                            search -> SpeciesR2.matches(query.text)
                            all -> SpeciesR2.all
                            else -> SpeciesR2.common
                        }
                        if (!search && !all) {
                            Row(horizontalArrangement = Arrangement.spacedBy(u * 10)) {
                                val current = selectedSpeciesId.takeIf { it.isNotBlank() }?.let {
                                    FishGuideItem(id = it, nameCn = selectedName)
                                }
                                listOf("当前鱼种" to current,"最近选择" to recent).forEachIndexed { i,(name,item) ->
                                    Column(Modifier.weight(1f)) {
                                        Box(Modifier.height(label + u * 13).padding(start = u * 4,bottom = u * 7),
                                            contentAlignment = Alignment.BottomStart) { Label(name,u * 14.7f) }
                                        Tile(item, i == 0 && item != null, true, u, reduced,
                                            Modifier.fillMaxWidth().height(quick).testTag("species-quick-$i"),
                                            if (i == 0) "待确认" else "暂无选择",::choose)
                                    }
                                }
                            }
                        }
                        if (items.isEmpty()) {
                            Column(Modifier.fillMaxWidth().padding(top = u * 36), horizontalAlignment = Alignment.CenterHorizontally) {
                                Glyph(R.drawable.yj_sp2_fish,u * 44,null)
                                Label("没找到匹配的鱼种",u * 16)
                                Label("换个名字试试，或在下方手动记录。",u * 13)
                                Label("重新搜索",u * 15,Modifier.clickable {
                                    query = TextFieldValue()
                                    requester.requestFocus()
                                    keyboard?.show()
                                }.padding(u * 12), jade)
                            }
                        } else {
                            Row(Modifier.fillMaxWidth().height(section),verticalAlignment = Alignment.CenterVertically) {
                                Label(when {
                                    search -> if (query.text.isBlank()) "常用鱼种" else "搜索结果"
                                    all -> "全部鱼种"
                                    else -> "常见鱼种"
                                },u * 15.7f,Modifier.weight(1f))
                                if (!search && !all) Row(Modifier.fillMaxHeight().clickable { all = true },
                                    verticalAlignment = Alignment.CenterVertically) {
                                    Label("全部鱼种",u * 13,jadeColor = jade)
                                    Glyph(R.drawable.yj_sp2_next,u * 14,null)
                                } else if (!search || query.text.isNotBlank()) Label(
                                    (if (search) "找到 " else "共 ") + items.size + " 种",u * 13,jadeColor = jade)
                            }
                            val prefix = if (search) "result" else "item"
                            Column(verticalArrangement = Arrangement.spacedBy(gap)) {
                                for (row in items.chunked(columns)) Row(horizontalArrangement = Arrangement.spacedBy(gap)) {
                                    for (item in row) key(prefix,item.id) {
                                        Tile(item,item.id == selectedSpeciesId,false,u,reduced,
                                            Modifier.weight(1f).height(height).testTag("recognition-species-$prefix-${item.id}"),"",::choose)
                                    }
                                    repeat(columns - row.size) { Spacer(Modifier.weight(1f)) }
                                }
                            }
                            if (all && !search && extras.isNotEmpty()) {
                                var expanded by rememberSaveable { mutableStateOf(false) }
                                Label("其他已有鱼种",u * 15,Modifier.fillMaxWidth().clickable { expanded = !expanded }.padding(u * 12),jade)
                                if (expanded) extras.forEach { fish ->
                                    Label(fish.nameCn,u * 15,Modifier.fillMaxWidth().clickable { choose(fish) }.padding(u * 12))
                                }
                            }
                        }
                    }
                }
                if (!manual) {
                    Spacer(Modifier.height(u * 10))
                    Row(Modifier.fillMaxWidth().height(footer).glass(u,false).clickable {
                        val text = if (search) query.text.trim() else selectedName.takeIf {
                            selectedSpeciesId == SpeciesR2.MANUAL && it !in listOf(SpeciesR2.UNKNOWN,"手动记录")
                        }.orEmpty()
                        draft = TextFieldValue(text,TextRange(text.length))
                        manual = true
                    }.padding(horizontal = u * 14),verticalAlignment = Alignment.CenterVertically) {
                        Glyph(R.drawable.yj_sp2_edit,u * 18,null)
                        Label("没找到鱼种？",u * 13.5f,Modifier.weight(1f).padding(start = u * 10))
                        Label("手动记录",u * 14,jadeColor = jade)
                        Glyph(R.drawable.yj_sp2_next,u * 15,null)
                    }
                }
                Spacer(Modifier.height(u * 9))
            }
        }
    }
}

private val ink = Color(0xFF073C40)
private val jade = Color(0xFF008672)

@Composable
private fun Label(text: String, size: Dp, modifier: Modifier = Modifier, jadeColor: Color = ink) {
    Text(text,modifier,color = jadeColor,fontSize = size.value.sp,fontWeight = FontWeight.SemiBold,
        maxLines = 1,overflow = TextOverflow.Ellipsis,lineHeight = (size.value * 1.22f).sp)
}

@Composable
private fun Glyph(icon: Int, size: Dp, description: String?, modifier: Modifier = Modifier) {
    Box(modifier,contentAlignment = Alignment.Center) {
        Image(painterResource(icon),description,Modifier.size(size))
    }
}

private fun Modifier.glass(u: Dp, highlighted: Boolean): Modifier {
    val shape = RoundedCornerShape(u * 12.4f)
    return clip(shape).background(Brush.linearGradient(listOf(Color(0x9CFFFFFF),Color(0x58FFFFFF))))
        .border(if (highlighted) u * 1.15f else u * .85f,if (highlighted) jade else Color(0xDEFFFFFF),shape)
}

@Composable
private fun Tile(
    item: FishGuideItem?, checked: Boolean, quick: Boolean, u: Dp, reduced: Boolean,
    modifier: Modifier, empty: String, choose: (FishGuideItem) -> Unit,
) {
    val interaction = remember { MutableInteractionSource() }
    val pressed by interaction.collectIsPressedAsState()
    val scale by animateFloatAsState(if (pressed && !reduced) .964f else 1f,tween(140))
    val tint by animateColorAsState(if (pressed) Color(0xAAADFFEE) else if (checked) Color(0x55E9FFFA)
        else Color.Transparent,tween(if (reduced) 0 else 200))
    Box(modifier.graphicsLayer { scaleX = scale; scaleY = scale }.glass(u,checked).background(tint)
        .semantics { selected = checked }
        .clickable(interactionSource = interaction,indication = null,enabled = item != null) { item?.let(choose) },
        contentAlignment = Alignment.Center) {
        if (item == null) Label(empty,u * 14,jadeColor = Color(0xFF477474))
        else if (quick) {
            Row(Modifier.fillMaxSize().padding(horizontal = u * 8), verticalAlignment = Alignment.CenterVertically) {
                Fish(item.id,Modifier.width(u * 72).fillMaxHeight(.78f),u)
                Label(item.nameCn,u * 14.5f,Modifier.weight(1f).padding(start = u * 6))
                if (checked) Badge(u * 18)
            }
        } else {
            Column(Modifier.fillMaxSize().padding(horizontal = u * 4,vertical = u * 7),
                horizontalAlignment = Alignment.CenterHorizontally) {
                Fish(item.id,Modifier.weight(1f).fillMaxWidth(),u)
                Label(item.nameCn,u * 14)
            }
            if (checked) Box(Modifier.align(Alignment.TopEnd).padding(u * 4)) { Badge(u * 15) }
        }
    }
}

@Composable
private fun Fish(id: String, modifier: Modifier, u: Dp) {
    Box(modifier,contentAlignment = Alignment.Center) {
        val art = SpeciesR2.art(id)
        if (art == null) Glyph(if (id == SpeciesR2.MANUAL) R.drawable.yj_sp2_edit else R.drawable.yj_sp2_fish,u * 24,null)
        else {
            val painter = painterResource(art)
            Image(painter,null,Modifier.matchParentSize().offset(y = u * 3).blur(u * 2),
                colorFilter = ColorFilter.tint(Color(0x200C4133)),contentScale = ContentScale.Fit)
            Image(painter,null,Modifier.matchParentSize(),contentScale = ContentScale.Fit)
        }
    }
}

@Composable
private fun Badge(size: Dp) {
    Box(Modifier.size(size).background(jade,CircleShape),contentAlignment = Alignment.Center) {
        Image(painterResource(R.drawable.yj_sp2_ok),null,Modifier.size(size * .73f),colorFilter = ColorFilter.tint(Color.White))
    }
}

@Composable
private fun PickerField(
    value: TextFieldValue, hint: String, u: Dp, action: ImeAction, modifier: Modifier,
    change: (TextFieldValue) -> Unit, done: () -> Unit,
) {
    BasicTextField(value, change, modifier, singleLine = true, cursorBrush = SolidColor(jade),
        textStyle = TextStyle(color = ink,fontSize = (u.value * 14.5f).sp),
        keyboardOptions = KeyboardOptions(imeAction = action),
        keyboardActions = KeyboardActions(onSearch = { done() },onDone = { done() }),
        decorationBox = { inner ->
            Box(contentAlignment = Alignment.CenterStart) {
                if (value.text.isEmpty()) Label(hint,u * 14,jadeColor = Color(0xFF477474))
                inner()
            }
        })
}

@Composable
private fun ManualEntry(
    draft: TextFieldValue, u: Dp, requester: FocusRequester, change: (TextFieldValue) -> Unit,
    submit: () -> Unit, back: () -> Unit,
) {
    val count = SpeciesR2.count(draft.text)
    val match = SpeciesR2.exact(draft.text)
    val allowed = SpeciesR2.manual(draft.text) != null && draft.composition == null
    Column(Modifier.fillMaxWidth().padding(vertical = u * 15).glass(u,false).padding(u * 16),
        verticalArrangement = Arrangement.spacedBy(u * 14)) {
        Label("鱼种名称（选填）",u * 17)
        PickerField(draft,"输入当地叫法或鱼名",u,ImeAction.Done,Modifier.fillMaxWidth()
            .heightIn(min = 52.dp).glass(u,true).padding(horizontal = u * 12)
            .testTag("species-manual").focusRequester(requester),change) {
            if (allowed && count > 0) submit()
        }
        Label("$count / 20",u * 14,Modifier.align(Alignment.End))
        Text(when {
            count > 20 -> "请将名称缩短到 20 个字以内。"
            SpeciesR2.manual(draft.text) == null -> "请使用单行名称。"
            match != null -> "已匹配标准鱼种「${match.nameCn}」。"
            count == 0 -> "不确定鱼种？可先留空，之后再补充。"
            else -> "此名称仅用于本条记录，之后仍可修改。"
        },color = if (allowed) ink else Color(0xFF983C24),fontSize = (u.value * 14).sp)
        Box(Modifier.fillMaxWidth().heightIn(min = 52.dp).clip(RoundedCornerShape(u * 14))
            .background(Brush.linearGradient(listOf(Color(0xFF008E7C),Color(0xFF026860))),alpha = if (allowed) 1f else .4f)
            .clickable(enabled = allowed) { submit() },contentAlignment = Alignment.Center) {
            Label(when {
                count == 0 -> "暂不填鱼种"
                match != null -> "使用${match.nameCn}"
                else -> "使用这个名称"
            },u * 16,jadeColor = Color.White)
        }
        Box(Modifier.fillMaxWidth().heightIn(min = 48.dp).clickable { back() },contentAlignment = Alignment.Center) {
            Label("取消",u * 15,jadeColor = jade)
        }
    }
}
