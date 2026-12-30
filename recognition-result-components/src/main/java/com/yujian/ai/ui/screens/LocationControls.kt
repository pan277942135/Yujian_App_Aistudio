package com.yujian.ai.ui.screens

import androidx.compose.animation.core.*
import androidx.compose.foundation.*
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.layout.layout
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.positionOnScreen
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.*
import androidx.compose.ui.platform.*
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.TextFieldValue
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.*
import com.yujian.ai.recognition.result.components.R
import com.yujian.ai.ui.recognition.result.RecognitionPlace

internal val sheetWash = Brush.verticalGradient(listOf(Color(0xffeafcf8),Color(0xffd5f6f2),Color(0xfff1fcfa)))

@Composable
internal fun LocationAction(
    title: String, enabled: Boolean, modifier: Modifier = Modifier, icon: Boolean = false,
    secondary: Boolean = false, action: () -> Unit,
) {
    val fill = if (secondary) listOf(Color(0xffd8f8f9), Color(0xffcef5f6))
        else listOf(Color(0xffffedaf), Color(0xffffda75))
    Row(modifier.heightIn(min = 48.dp).clip(CircleShape)
        .background(Brush.verticalGradient(fill)).border(1.dp,Color.White.copy(.7f),CircleShape)
        .clickable(enabled = enabled, role = androidx.compose.ui.semantics.Role.Button, onClick = action)
        .padding(horizontal = 10.dp, vertical = 6.dp),
        horizontalArrangement = Arrangement.Center, verticalAlignment = Alignment.CenterVertically) {
        if (icon) {
            Image(painterResource(R.drawable.yj_loc31_place), null, Modifier.size(22.dp))
            Spacer(Modifier.width(6.dp))
        }
        Text(title, color = LocationInk.copy(alpha = if (enabled) 1f else .44f),
            fontSize = if (icon) 18.sp else 17.sp, fontWeight = FontWeight.Bold, textAlign = TextAlign.Center)
    }
}

@Composable
internal fun PlaceField(
    editing: Boolean, manual: Boolean, input: TextFieldValue, change: (TextFieldValue) -> Unit,
    onOpen: () -> Unit,
) {
    val keyboard = LocalSoftwareKeyboardController.current
    val request = remember { FocusRequester() }
    val hint = if (manual) "填写钓点名称" else stringResource(R.string.yj_loc31_search)
    Row(Modifier.fillMaxWidth().heightIn(min = 48.dp).clip(CircleShape).background(Color.White)
        .border(1.dp, Color(0x11093f41), CircleShape)
        .then(if (editing) Modifier else Modifier.clickable(onClick = onOpen).testTag("location-search-open"))
        .padding(start = 14.dp, end = 4.dp), verticalAlignment = Alignment.CenterVertically) {
        Image(painterResource(R.drawable.yj_loc31_search), null, Modifier.size(20.dp))
        Spacer(Modifier.width(10.dp))
        if (editing) {
            BasicTextField(input, change, Modifier.weight(1f).focusRequester(request)
                .testTag("recognition-location-search"), singleLine = true,
                textStyle = TextStyle(color = LocationInk, fontSize = 16.sp),
                keyboardOptions = KeyboardOptions(imeAction = if (manual) ImeAction.Done else ImeAction.Search),
                keyboardActions = KeyboardActions(onDone = { keyboard?.hide() }, onSearch = { keyboard?.hide() }),
                decorationBox = { inner ->
                    Box {
                        if (input.text.isEmpty()) Text(hint, color = Color.Gray, fontSize = 16.sp)
                        inner()
                    }
                })
            if (input.text.isNotEmpty()) IconButton({ change(TextFieldValue()) }) {
                Image(painterResource(R.drawable.yj_loc31_close), "清空输入", Modifier.size(15.dp))
            }
            LaunchedEffect(manual) { request.requestFocus(); keyboard?.show() }
        } else Text(hint, fontSize = 16.sp, color = Color(0xff737b7b), maxLines = 1, overflow = TextOverflow.Ellipsis)
    }
}

@Composable
internal fun LocationRow(place: RecognitionPlace, recent: Boolean, index: Int, select: () -> Unit) {
    val tag = if (recent) "recent" else "result"
    Row(Modifier.fillMaxWidth().heightIn(min = if (recent) 48.dp else 66.dp)
        .background(Color.White).testTag("recognition-location-$tag-$index")
        .clickable(onClick = select).padding(horizontal = 15.dp, vertical = 6.dp),
        verticalAlignment = Alignment.CenterVertically) {
        Image(painterResource(if (recent) R.drawable.yj_loc31_recent else R.drawable.yj_loc31_place),
            null,Modifier.size(20.dp))
        Column(Modifier.padding(start = 12.dp)) {
            Text(place.name, color = LocationInk, fontSize = 16.sp, fontWeight = FontWeight.SemiBold,
                maxLines = 2, overflow = TextOverflow.Ellipsis)
            if (!recent && place.secondaryAddress.isNotBlank()) Text(place.secondaryAddress,
                fontSize = 13.sp, color = LocationSub, maxLines = 2, overflow = TextOverflow.Ellipsis)
        }
    }
}

@Composable
fun LocationFirstUseDialog(place: String, choose: (Boolean) -> Unit) {
    Dialog({ choose(false) }, properties = DialogProperties(usePlatformDefaultWidth = false, decorFitsSystemWindows = false)) {
        val window = (LocalView.current.parent as? DialogWindowProvider)?.window
        SideEffect { window?.setDimAmount(0f) }
        val appear = remember { Animatable(0f) }
        LaunchedEffect(Unit) { appear.animateTo(1f, tween(240)) }
        var windowTop by remember { mutableFloatStateOf(0f) }
        BoxWithConstraints(Modifier.fillMaxSize().onGloballyPositioned {
            val origin = it.positionOnScreen().y
            if (origin.isFinite()) windowTop = origin
        }.background(Color(0x78032226))
            .clickable(remember { MutableInteractionSource() }, indication = null) { choose(false) },
            contentAlignment = Alignment.Center) {
            val safe = WindowInsets.safeDrawing
            val shape = RoundedCornerShape(24.dp)
            Column(Modifier.fillMaxWidth(.88f).windowInsetsPadding(safe.only(WindowInsetsSides.Horizontal))
                .layout { measurable, constraints ->
                    // The frozen center is relative to the full dialog window.
                    // Insets constrain placement without shifting that center.
                    val height = constraints.maxHeight
                    val top = safe.getTop(this).coerceAtMost(height)
                    val bottom = (height - safe.getBottom(this)).coerceAtLeast(top)
                    val card = measurable.measure(constraints.copy(minHeight = 0, maxHeight = bottom - top))
                    val center = if (height >= 540.dp.roundToPx()) height * (361f / 795f) - windowTop else height / 2f
                    val y = (center - card.height / 2f + .5f).toInt().coerceIn(top, bottom - card.height)
                    layout(card.width, height) { card.placeRelative(0, y) }
                }.graphicsLayer {
                    alpha = appear.value
                    scaleX = .95f + .05f*appear.value
                    scaleY = scaleX
                }.clip(shape).background(sheetWash).border(1.dp,Color.White,shape)
                .clickable(remember { MutableInteractionSource() }, indication = null) {}
                .verticalScroll(rememberScrollState()).padding(horizontal = 16.dp, vertical = 20.dp).testTag("location-first-use"),
                horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Image(painterResource(R.drawable.yj_loc31_confirmed), null, Modifier.size(35.dp))
                Text(stringResource(R.string.yj_loc31_filled, place), fontSize = 14.sp, color = Color(0xff008766),
                    maxLines = 2, overflow = TextOverflow.Ellipsis)
                Text(stringResource(R.string.yj_loc31_ask), fontSize = 20.sp, color = LocationInk,
                    fontWeight = FontWeight.Bold, textAlign = TextAlign.Center)
                Text(stringResource(R.string.yj_loc31_explain), fontSize = 15.sp,
                    color = LocationSub, textAlign = TextAlign.Center)
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    LocationAction("仅这一次", true, Modifier.weight(1f), secondary = true) { choose(false) }
                    LocationAction("默认填入", true, Modifier.weight(1f)) { choose(true) }
                }
            }
        }
    }
}
