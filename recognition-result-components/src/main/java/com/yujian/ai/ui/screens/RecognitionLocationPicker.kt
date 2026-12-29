package com.yujian.ai.ui.screens

import com.yujian.ai.ui.feedback.*
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.yujian.ai.ui.designsystem.components.YuJianTextAction
import com.yujian.ai.ui.designsystem.components.YuJianTextActionRole
import com.yujian.ai.ui.recognition.result.RecognitionPlace
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.union
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.ime
import androidx.compose.material3.Switch
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import com.yujian.ai.privacy.OwnerLocationPreferences
import com.yujian.ai.privacy.DeltaPlace
import com.yujian.ai.ui.recognition.result.searchRecognitionPlaces
import com.yujian.ai.ui.theme.DeepInk
import com.yujian.ai.ui.theme.MutedInk
import com.yujian.ai.ui.theme.WaterTeal
import kotlinx.coroutines.delay
import kotlinx.coroutines.ensureActive

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ResultLocationPickerSheet(
    value: String,
    resolving: Boolean,
    currentLocationError: String?,
    onDismiss: () -> Unit,
    onUseCurrentLocation: () -> Unit,
    onSelectPlace: (RecognitionPlace) -> Unit,
    onClearLocation: () -> Unit,
    onClearCurrentLocationError: () -> Unit,
    automatic: Boolean,
    onAutomaticChange: (Boolean) -> Unit,
    ownerKey: String,
    editingHistory: Boolean = false,
    fromGallery: Boolean = false,
) {
    val context = LocalContext.current
    val store = remember(context) { OwnerLocationPreferences(context) }
    var recent by remember(ownerKey, value) {
        mutableStateOf(store.visibleRecents(currentPlaceName = value, ownerKey = ownerKey)
            .map { RecognitionPlace(it.name, it.secondaryAddress) })
    }
    var input by remember(ownerKey, value) { mutableStateOf(androidx.compose.ui.text.input.TextFieldValue(value)) }
    val query = DeltaPlace.clean(input.text)
    val valid = input.composition == null && DeltaPlace.valid(query)
    var dismissed by remember(ownerKey) { mutableStateOf(false) }
    fun dismiss() {
        if (dismissed) return
        dismissed = true
        onDismiss()
    }
    var invalidChoice by remember(ownerKey) { mutableStateOf(false) }
    fun choose(place: RecognitionPlace) {
        if (dismissed || input.composition != null || store.currentOwnerKey() != ownerKey) return
        invalidChoice = !DeltaPlace.valid(place.name)
        if (!invalidChoice) onSelectPlace(place.copy(name = DeltaPlace.clean(place.name)))
    }
    var settledQuery by remember(ownerKey) { mutableStateOf("") }
    var results by remember(ownerKey) { mutableStateOf(emptyList<RecognitionPlace>()) }
    var searching by remember { mutableStateOf(false) }
    var providerError by remember { mutableStateOf(false) }
    LaunchedEffect(query, valid, ownerKey, value, dismissed) {
        if (dismissed) return@LaunchedEffect
        if (!valid || query == value) {
            settledQuery = ""
            results = emptyList()
            searching = false
            providerError = false
        } else {
            searching = true
            providerError = false
            delay(300L)
            if (store.currentOwnerKey() != ownerKey) return@LaunchedEffect
            settledQuery = query
            val found = searchRecognitionPlaces(context, query)
            kotlinx.coroutines.currentCoroutineContext().ensureActive()
            if (store.currentOwnerKey() != ownerKey) return@LaunchedEffect
            results = found.orEmpty()
            providerError = found == null
            searching = false
        }
    }

    // A separate Dialog window may report zero navigation inset. Retain the host bounds too.
    val hostInsets = WindowInsets.safeDrawing
    Dialog(
        onDismissRequest = ::dismiss,
        properties = DialogProperties(usePlatformDefaultWidth = false, decorFitsSystemWindows = false),
    ) {
        // Floating windows can still fit the parent frame to the status bar even
        // when the content is measured at full screen height. Apply bars only once.
        val dialog = androidx.compose.ui.platform.LocalView.current.parent as? androidx.compose.ui.window.DialogWindowProvider
        androidx.compose.runtime.DisposableEffect(dialog) {
            if (android.os.Build.VERSION.SDK_INT >= 30 && dialog != null) {
                val window = dialog.window
                window.attributes = window.attributes.apply { setFitInsetsTypes(0) }
                window.setSoftInputMode(android.view.WindowManager.LayoutParams.SOFT_INPUT_ADJUST_NOTHING)
            }
            onDispose { }
        }
        androidx.compose.foundation.layout.BoxWithConstraints(
            Modifier.fillMaxSize().windowInsetsPadding(hostInsets.union(WindowInsets.safeDrawing)).imePadding(),
            contentAlignment = Alignment.BottomCenter,
        ) {
            val scale = LocalConfiguration.current.fontScale
            val keyboard = androidx.compose.ui.platform.LocalSoftwareKeyboardController.current
            val focus = androidx.compose.ui.platform.LocalFocusManager.current
            val imeOpen = WindowInsets.ime.getBottom(androidx.compose.ui.platform.LocalDensity.current) > 0
            androidx.activity.compose.BackHandler(enabled = imeOpen) {
                focus.clearFocus()
                keyboard?.hide()
            }
            val short = imeOpen || maxHeight * .82f < 360.dp * scale.coerceAtLeast(1f)
            Box(Modifier.fillMaxSize().clickable(
                interactionSource = remember { androidx.compose.foundation.interaction.MutableInteractionSource() },
                indication = null, onClick = ::dismiss,
            ))
            Column(
                Modifier.fillMaxWidth().heightIn(max = maxHeight * .82f)
                    .background(Color(0xFFF0F8F7), RoundedCornerShape(topStart = 24.dp, topEnd = 24.dp))
                    .padding(horizontal = 20.dp, vertical = 8.dp)
                    .testTag("recognition-location-page"),
                verticalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                    Text("钓获地点", modifier = Modifier.weight(1f), color = DeepInk, fontSize = 21.sp, lineHeight = 26.sp, fontWeight = FontWeight.Medium)
                    YuJianTextAction(text = "取消", onClick = ::dismiss, role = YuJianTextActionRole.MUTED)
                }
                val scrolling = Modifier.weight(1f, fill = false).verticalScroll(rememberScrollState())
                Column(if (short) scrolling else Modifier.weight(1f, fill = false), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                        OutlinedTextField(
                            value = input,
                            keyboardOptions = androidx.compose.foundation.text.KeyboardOptions(imeAction = androidx.compose.ui.text.input.ImeAction.Done),
                            keyboardActions = androidx.compose.foundation.text.KeyboardActions(onDone = {
                                if (valid) choose(RecognitionPlace(query))
                            }),
                            onValueChange = {
                                input = it
                                invalidChoice = false
                                onClearCurrentLocationError()
                            },
                            modifier = Modifier.weight(1f).heightIn(min = 48.dp).testTag("recognition-location-search"),
                            singleLine = true,
                            placeholder = { Text("输入水域或钓点", color = MutedInk) },
                            leadingIcon = { Icon(Icons.Rounded.Search, contentDescription = null, tint = MutedInk) },
                            trailingIcon = if (query.isNotEmpty()) {
                                { IconButton(onClick = { input = androidx.compose.ui.text.input.TextFieldValue(); invalidChoice = false; onClearCurrentLocationError() }) { Icon(Icons.Rounded.Close, contentDescription = "清除搜索", tint = MutedInk) } }
                            } else null,
                            shape = RoundedCornerShape(16.dp),
                            colors = OutlinedTextFieldDefaults.colors(
                                focusedContainerColor = Color(0xDDF7FAFB),
                                unfocusedContainerColor = Color(0xCFFFFFFF),
                                focusedBorderColor = WaterTeal,
                                unfocusedBorderColor = Color(0x47FFFFFF),
                            ),
                        )

                        androidx.compose.material3.TextButton(
                            enabled = valid,
                            onClick = { choose(RecognitionPlace(query)) },
                            modifier = Modifier.testTag("recognition-location-manual"),
                        ) { Text("填入") }
                    }
                    if (!editingHistory) {
                        val label = when {
                            resolving -> "正在定位…"
                            currentLocationError != null -> "定位失败，再试一次"
                            else -> "使用当前位置"
                        }
                        Text(label, color = WaterTeal, fontSize = 16.sp, modifier = Modifier
                        .fillMaxWidth().heightIn(min = 48.dp).clip(RoundedCornerShape(14.dp))
                        .background(Color(0xCFFFFFFF))
                        .clickable(enabled = !resolving, role = Role.Button, onClick = { if (!dismissed && store.currentOwnerKey() == ownerKey) onUseCurrentLocation() })
                        .padding(14.dp))
                    }
                    Column(if (short) Modifier else scrolling, verticalArrangement = Arrangement.spacedBy(6.dp)) {
                        if (value.isNotBlank()) {
                            YuJianTextAction(text = "清除当前地点", onClick = onClearLocation, role = YuJianTextActionRole.MUTED)
                        }
                        if (invalidChoice || (query.isNotBlank() && !valid && input.composition == null)) {
                            Text(rfTitle(39), color = Color(0xFF963E27))
                        }
                        if (query.isBlank() || query == value) {
                            if (recent.isNotEmpty()) {
                                Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                                    Text("最近使用", modifier = Modifier.weight(1f), color = DeepInk, fontSize = 15.sp, lineHeight = 22.sp, fontWeight = FontWeight.SemiBold)
                                    YuJianTextAction(text = "清除", onClick = { store.clearRecents(ownerKey); recent = emptyList() }, role = YuJianTextActionRole.MUTED)
                                }
                                recent.forEachIndexed { index, place ->
                                    PlaceRow(place, testTag = "recognition-location-recent-$index") {
                                        choose(place)
                                    }
                                }
                            }
                        } else if (!valid) { /* composition or over limit */ } else if (searching || settledQuery != query) {
                            Box(Modifier.fillMaxWidth().padding(top = 16.dp), contentAlignment = Alignment.Center) {
                                CircularProgressIndicator(color = WaterTeal, modifier = Modifier.size(24.dp), strokeWidth = 2.dp)
                            }
                        } else if (providerError) {
                            Text(rfTitle(35) + " · " + rfBody(35), color = MutedInk, fontSize = 14.sp, lineHeight = 20.sp, modifier = Modifier.padding(vertical = 12.dp))
                        } else if (results.isEmpty()) {
                            Text(rfTitle(36) + " · " + rfBody(36), color = MutedInk, fontSize = 14.sp, lineHeight = 20.sp, modifier = Modifier.padding(vertical = 12.dp))
                        } else {
                            results.forEachIndexed { index, place ->
                                PlaceRow(place, testTag = "recognition-location-result-$index") {
                                    choose(place)
                                }
                            }
                        }
                    }
                    if (!editingHistory) {
                        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                            Text("自动填写钓获地点", modifier = Modifier.weight(1f), color = DeepInk, fontSize = 16.sp)
                            Switch(checked = automatic, onCheckedChange = onAutomaticChange, modifier = Modifier.testTag("recognition-location-auto"))
                        }
                        if (fromGallery) Text("拍摄地可能和当前位置不同", color = MutedInk, fontSize = 13.sp)
                    }
                }
            }
        }
    }
}

@Composable
private fun PlaceRow(place: RecognitionPlace, testTag: String, onClick: () -> Unit) {
    Row(
        Modifier.fillMaxWidth().heightIn(min = 56.dp).clip(RoundedCornerShape(12.dp))
            .background(Color(0xCFFFFFFF)).clickable(role = Role.Button, onClick = onClick)
            .semantics(mergeDescendants = true) { contentDescription = listOf(place.name, place.secondaryAddress).filter(String::isNotBlank).joinToString("，") }
            .testTag(testTag).padding(horizontal = 12.dp, vertical = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text("⌖", color = WaterTeal, fontSize = 20.sp, modifier = Modifier.width(24.dp))
        Spacer(Modifier.width(8.dp))
        Column(Modifier.weight(1f)) {
            Text(place.name, color = DeepInk, fontSize = 15.sp, lineHeight = 21.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
            if (place.secondaryAddress.isNotBlank()) Text(place.secondaryAddress, color = MutedInk, fontSize = 12.sp, lineHeight = 17.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
        }
    }
}
