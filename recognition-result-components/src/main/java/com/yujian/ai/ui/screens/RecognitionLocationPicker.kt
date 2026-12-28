package com.yujian.ai.ui.screens

import com.yujian.ai.ui.feedback.*
import androidx.compose.foundation.background
import androidx.compose.foundation.border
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
import com.yujian.ai.ui.designsystem.components.WaterSheet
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
import androidx.compose.material3.Switch
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import com.yujian.ai.privacy.OwnerLocationPreferences
import com.yujian.ai.privacy.DeltaPlace
import com.yujian.ai.ui.recognition.result.RecognitionResultInputValidation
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
) {
    val context = LocalContext.current
    val store = remember(context) { OwnerLocationPreferences(context) }
    var recent by remember(ownerKey, value) {
        mutableStateOf(store.visibleRecents(currentPlaceName = value, ownerKey = ownerKey)
            .map { RecognitionPlace(it.name, it.secondaryAddress) })
    }
    var input by remember { mutableStateOf(androidx.compose.ui.text.input.TextFieldValue()) }
    val query = DeltaPlace.clean(input.text)
    val valid = input.composition == null && DeltaPlace.valid(query)
    var invalidChoice by remember { mutableStateOf(false) }
    fun choose(place: RecognitionPlace) {
        if (input.composition != null) return
        invalidChoice = !DeltaPlace.valid(place.name)
        if (!invalidChoice) onSelectPlace(place.copy(name = DeltaPlace.clean(place.name)))
    }
    var settledQuery by remember { mutableStateOf("") }
    var results by remember { mutableStateOf(emptyList<RecognitionPlace>()) }
    var searching by remember { mutableStateOf(false) }
    var providerError by remember { mutableStateOf(false) }
    LaunchedEffect(query, valid) {
        if (!valid) {
            settledQuery = ""
            results = emptyList()
            searching = false
            providerError = false
        } else {
            searching = true
            providerError = false
            delay(300L)
            settledQuery = query
            val found = searchRecognitionPlaces(context, query)
            kotlinx.coroutines.currentCoroutineContext().ensureActive()
            results = found.orEmpty()
            providerError = found == null
            searching = false
        }
    }

    // A separate Dialog window may report zero navigation inset. Retain the host bounds too.
    val hostInsets = WindowInsets.safeDrawing
    Dialog(
        onDismissRequest = onDismiss,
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
        Column(
            Modifier.fillMaxSize().background(Color(0xFFF0F8F7))
                .windowInsetsPadding(hostInsets.union(WindowInsets.safeDrawing)).imePadding().padding(horizontal = 20.dp, vertical = 8.dp)
                .testTag("recognition-location-page"),
            verticalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                Text(rfTitle(if(editingHistory) 38 else 37), modifier = Modifier.weight(1f), color = DeepInk, fontSize = 21.sp, lineHeight = 26.sp, fontWeight = FontWeight.Medium)
                YuJianTextAction(text = "取消", onClick = onDismiss, role = YuJianTextActionRole.MUTED)
            }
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
                modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp).testTag("recognition-location-search"),
                singleLine = true,
                placeholder = { Text("搜索地点（如：千岛湖、富春江）", color = MutedInk) },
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

            Column(
                Modifier.weight(1f).fillMaxWidth().verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(6.dp),
            ) {
                if (invalidChoice || (query.isNotBlank() && !valid && input.composition == null)) {
                    Text(rfTitle(39), color = Color(0xFF963E27))
                }
                if (valid) {
                    val entry = RecognitionPlace(query.trim())
                    PlaceRow(entry.copy(secondaryAddress = if (providerError) rfAction(35) else rfAction(36)), "recognition-location-manual") {
                        choose(entry)
                    }
                }
                if (query.isBlank()) {
                    if (!editingHistory) {
                        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                            Text("以后自动填写", modifier = Modifier.weight(1f), color = DeepInk, fontSize = 16.sp)
                            Switch(checked = automatic, onCheckedChange = onAutomaticChange, modifier = Modifier.testTag("recognition-location-auto"))
                        }
                        Text("以系统授权为准，当前位置可能与拍摄地不同。", color = MutedInk, fontSize = 13.sp)
                    }
                    if (value.isNotBlank()) {
                        Text("当前地点 · " + value, color = DeepInk, fontSize = 15.sp)
                    }
                    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                        Text("最近使用", modifier = Modifier.weight(1f), color = DeepInk, fontSize = 15.sp, lineHeight = 22.sp, fontWeight = FontWeight.SemiBold)
                        if (recent.isNotEmpty()) {
                            YuJianTextAction(text = "清除", onClick = { store.clearRecents(ownerKey); recent = emptyList() }, role = YuJianTextActionRole.MUTED)
                        }
                    }
                    if (recent.isEmpty()) {
                        Text(rfBody(37), color = MutedInk, fontSize = 14.sp, lineHeight = 20.sp, modifier = Modifier.padding(vertical = 4.dp))
                    } else {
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
                currentLocationError?.let {
                    Text(it, color = MutedInk, fontSize = 13.sp, lineHeight = 18.sp, modifier = Modifier.padding(top = 4.dp).testTag("recognition-location-current-error"))
                }
            }

            if (!editingHistory) Row(
                Modifier.fillMaxWidth().heightIn(min = 48.dp).clip(RoundedCornerShape(14.dp))
                    .background(Color(0xCFFFFFFF)).border(1.dp, Color(0x33FFFFFF), RoundedCornerShape(14.dp))
                    .clickable(enabled = !resolving, role = Role.Button, onClick = onUseCurrentLocation)
                    .semantics { contentDescription = if (resolving) "正在获取位置" else "仅本次使用当前位置" }
                    .padding(horizontal = 14.dp, vertical = 10.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text(if (resolving) "正在获取位置…" else "仅本次使用当前位置", modifier = Modifier.weight(1f), color = DeepInk, fontSize = 15.sp, lineHeight = 22.sp)
                if (resolving) CircularProgressIndicator(color = WaterTeal, modifier = Modifier.size(20.dp), strokeWidth = 2.dp)
            }
            if (value.isNotBlank()) {
                YuJianTextAction(text = "清除", onClick = onClearLocation, role = YuJianTextActionRole.MUTED)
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
