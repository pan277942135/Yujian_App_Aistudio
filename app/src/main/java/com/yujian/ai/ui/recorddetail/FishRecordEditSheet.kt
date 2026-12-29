@file:OptIn(androidx.compose.foundation.ExperimentalFoundationApi::class)

package com.yujian.ai.ui.recorddetail

import com.yujian.ai.ui.feedback.*
import android.app.DatePickerDialog
import android.app.TimePickerDialog
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.relocation.BringIntoViewRequester
import androidx.compose.foundation.relocation.bringIntoViewRequester
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Mic
import androidx.compose.material3.Icon
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.ime
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.minimumInteractiveComponentSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.yujian.ai.catches.CatchRecordEditDraft
import com.yujian.ai.catches.RemoteCatch
import com.yujian.ai.knowledge.FishGuideItem
import com.yujian.ai.ui.designsystem.color.YuJianColors
import com.yujian.ai.ui.designsystem.typography.YuJianTypography
import com.yujian.ai.ui.recognition.result.SpeciesSelectorEntryContext
import com.yujian.ai.ui.screens.RecognitionSpeciesSelectorScreen
import java.util.Calendar
import kotlinx.coroutines.launch
import androidx.compose.runtime.rememberCoroutineScope

private const val ManualSpeciesId = "manual_unknown"
private const val ManualSpeciesName = "手动记录"
internal object DeltaEdit {
    private val number = Regex("""[0-9]{0,4}(\.[0-9]{0,2})?""")
    fun digit(old: String, key: String): String {
        if (key == "⌫") return old.dropLast(1)
        val next = if (old.isEmpty() && key == ".") "0." else old + key
        return if (number.matches(next)) next else old
    }
    fun story(old: String, next: String): String {
        val count = next.codePointCount(0, next.length)
        if (count <= 300 || count < old.codePointCount(0, old.length)) return next
        return old
    }
    fun dictate(old: String, words: String) =
        if (words.isBlank() || old.trimEnd().endsWith(words)) old else story(old, old + words)
}

private val FieldErrorColor = Color(0xFFC25B4E)
private val VoiceActionColor = Color(0xFF09555B)

enum class CatchEditTarget { ALL, SPECIES, LENGTH, WEIGHT, LOCATION, TIME, STORY }

/** One editing session lives above the lazy list, including while the photo or note is off screen. */
class RecordEditor internal constructor(
    val preview: RemoteCatch,
    val close: () -> Unit,
    val save: () -> Unit,
    val enabled: Boolean,
    val choose: (CatchEditTarget) -> Unit,
    val padOpen: Boolean,
    val hideInput: () -> Unit,
    val pad: @Composable () -> Unit,
    val note: @Composable () -> Unit,
    val length: String,
    val weight: String,
    val error: String?,
)

@Composable
fun rememberRecordEditor(
    record: RemoteCatch,
    speciesCatalog: List<FishGuideItem>,
    onDismiss: () -> Unit,
    onSave: (CatchRecordEditDraft) -> Boolean,
    resolveCoverUrl: (String?) -> String? = { it },
    initialTarget: CatchEditTarget = CatchEditTarget.ALL,
): RecordEditor {
    var speciesId by remember(record.id) { mutableStateOf(record.speciesId.ifBlank { ManualSpeciesId }) }
    var speciesName by remember(record.id) { mutableStateOf(record.speciesName.ifBlank { ManualSpeciesName }) }
    var length by remember(record.id) { mutableStateOf(record.lengthCm?.toString().orEmpty()) }
    var weight by remember(record.id) { mutableStateOf(record.weightKg?.toString().orEmpty()) }
    var capturedAt by remember(record.id) { mutableStateOf(record.capturedAt) }
    var location by remember(record.id) { mutableStateOf(record.location.orEmpty()) }
    var story by remember(record.id) { mutableStateOf(record.story.orEmpty()) }
    var speciesSelectorVisible by remember { mutableStateOf(false) }
    var locationDialog by remember { mutableStateOf(false) }
    var pad by remember(record.id) { mutableStateOf<CatchEditTarget?>(null) }
    var discardConfirm by remember { mutableStateOf(false) }
    var voiceHint by remember { mutableStateOf(false) }
    var saveError by remember { mutableStateOf<String?>(null) }
    var saving by remember { mutableStateOf(false) }
    val context = LocalContext.current
    val keyboard = LocalSoftwareKeyboardController.current
    val focus = androidx.compose.ui.platform.LocalFocusManager.current
    val places = remember(context) { com.yujian.ai.privacy.OwnerLocationPreferences(context) }
    val placeOwner = remember(record.id) { places.currentOwnerKey() }
    var listening by remember(record.id) { mutableStateOf(false) }
    val voice = androidx.activity.compose.rememberLauncherForActivityResult(
        androidx.activity.result.contract.ActivityResultContracts.StartActivityForResult()
    ) { result ->
        if (listening && places.currentOwnerKey() == placeOwner && result.resultCode == android.app.Activity.RESULT_OK) {
            val words = result.data?.getStringArrayListExtra(android.speech.RecognizerIntent.EXTRA_RESULTS)?.firstOrNull()
            if (words != null) story = DeltaEdit.dictate(story, words.trim())
        }
        listening = false
    }
    fun selectPad(target: CatchEditTarget) {
        if (pad == null) { focus.clearFocus(); keyboard?.hide() }
        pad = target
    }
    val speciesOptions = remember(record.id, record.speciesId, record.speciesName, speciesCatalog) {
        buildList {
            if (record.speciesId.isNotBlank() && record.speciesName.isNotBlank()) {
                add(FishGuideItem(id = record.speciesId, nameCn = record.speciesName))
            }
            addAll(speciesCatalog)
        }.distinctBy { it.id }
    }
    // Keep manual selection reachable even if the species catalog is offline.
    val selectorSpecies = remember(speciesOptions) { speciesOptions + FishGuideItem(id = ManualSpeciesId, nameCn = ManualSpeciesName) }
    val initial = remember(record.id) {
        listOf(
            record.speciesId.ifBlank { ManualSpeciesId }, record.speciesName.ifBlank { ManualSpeciesName },
            record.lengthCm?.toString().orEmpty(), record.weightKg?.toString().orEmpty(), record.capturedAt,
            record.location.orEmpty(), record.story.orEmpty(),
        )
    }
    val current = listOf(speciesId, speciesName, length, weight, capturedAt, location, story)
    val dirty = current != initial
    val dateError = !FishRecordEditTime.isValid(capturedAt)
    // Preserve legacy measurements unless the user edits that field.
    val placeOverflow = location != record.location.orEmpty() && location.codePointCount(0,location.length) > 512
    val lengthOverflow = length != record.lengthCm?.toString().orEmpty() && (length.toDoubleOrNull() ?: 0.0) > 1000
    val weightOverflow = weight != record.weightKg?.toString().orEmpty() && (weight.toDoubleOrNull() ?: 0.0) > 1000
    val lengthInvalid = lengthOverflow || length.isNotBlank() && (length.toFloatOrNull()?.let { it.isFinite() && it > 0f } != true)
    val weightInvalid = weightOverflow || weight.isNotBlank() && (weight.toFloatOrNull()?.let { it.isFinite() && it > 0f } != true)
    val speciesInvalid = speciesName.isBlank() ||
        (speciesId != ManualSpeciesId && speciesOptions.none { it.id == speciesId })
    val saveEnabled = !saving && !placeOverflow && !speciesInvalid && !dateError && !lengthInvalid && !weightInvalid
    val imeVisible = WindowInsets.ime.getBottom(androidx.compose.ui.platform.LocalDensity.current) > 0
    val requestDismiss: () -> Unit = {
        when {
            saving -> Unit
            pad != null -> pad = null
            imeVisible -> { focus.clearFocus(); keyboard?.hide() }
            dirty -> discardConfirm = true
            else -> onDismiss()
        }
    }

    val openTimePicker: () -> Unit = {
        pad = null
        keyboard?.hide()
        val initialTime = FishRecordEditTime.calendar(capturedAt)
        DatePickerDialog(
            context,
            { _, year, month, day ->
                TimePickerDialog(
                    context,
                    { _, hour, minute ->
                        FishRecordEditTime.withDateAndTime(
                            originalValue = capturedAt,
                            year = year,
                            month = month,
                            dayOfMonth = day,
                            hourOfDay = hour,
                            minute = minute,
                        )?.let { capturedAt = it }
                    },
                    initialTime.get(Calendar.HOUR_OF_DAY),
                    initialTime.get(Calendar.MINUTE),
                    true,
                ).show()
            },
            initialTime.get(Calendar.YEAR),
            initialTime.get(Calendar.MONTH),
            initialTime.get(Calendar.DAY_OF_MONTH),
        ).show()
    }

    BackHandler(enabled = !speciesSelectorVisible && !discardConfirm && !locationDialog) {
        requestDismiss()
    }
    val requester = remember { FocusRequester() }
    var focusStory by remember { mutableStateOf(initialTarget == CatchEditTarget.STORY) }
    val choose: (CatchEditTarget) -> Unit = { target ->
        if (target != CatchEditTarget.LENGTH && target != CatchEditTarget.WEIGHT) pad = null
        when (target) {
            CatchEditTarget.LENGTH, CatchEditTarget.WEIGHT -> selectPad(target)
            CatchEditTarget.TIME -> openTimePicker()
            CatchEditTarget.LOCATION -> { keyboard?.hide(); locationDialog = true }
            CatchEditTarget.SPECIES -> { keyboard?.hide(); speciesSelectorVisible = true }
            CatchEditTarget.STORY -> focusStory = true
            CatchEditTarget.ALL -> Unit
        }
    }
    LaunchedEffect(record.id, initialTarget) { choose(initialTarget) }
    if (speciesSelectorVisible) {
        Dialog(
            onDismissRequest = { speciesSelectorVisible = false },
            properties = DialogProperties(usePlatformDefaultWidth = false, decorFitsSystemWindows = false),
        ) {
        RecognitionSpeciesSelectorScreen(
            species = selectorSpecies,
            resolveCoverUrl = resolveCoverUrl,
            selectedSpeciesId = speciesId,
            entryContext = SpeciesSelectorEntryContext.EDIT_CONFIRMED,
            onBack = { speciesSelectorVisible = false },
            onSelect = { picked ->
                speciesId = picked.id
                speciesName = picked.nameCn
                speciesSelectorVisible = false
            },
            onUnconfirmed = { speciesSelectorVisible = false },
        )
        }
    }

    if (locationDialog) {
        com.yujian.ai.ui.screens.ResultLocationPickerSheet(
            value = location, resolving = false, currentLocationError = null,
            ownerKey = placeOwner, editingHistory = true,
            onDismiss = { locationDialog = false }, onUseCurrentLocation = {},
            onSelectPlace = { if (places.currentOwnerKey() == placeOwner) location = it.name; locationDialog = false },
            onClearLocation = { location = ""; locationDialog = false },
            onClearCurrentLocationError = {}, automatic = false, onAutomaticChange = {},
        )
    }

    if (discardConfirm) {
        RfConfirm(Risk.Edit, { discardConfirm = false }) {
            discardConfirm = false
            onDismiss()
        }
    }
    val preview = record.copy(
        speciesId = speciesId, speciesName = speciesName, capturedAt = capturedAt, location = location,
        lengthCm = length.toFloatOrNull(), weightKg = weight.toFloatOrNull(), story = story,
    )
    return RecordEditor(
        preview = preview,
        close = requestDismiss,
        save = {
            if (!saving && saveEnabled && places.currentOwnerKey() == placeOwner) {
                saving = true
                saveError = null
                val id = if (speciesId == record.speciesId && speciesName == record.speciesName) record.speciesId
                    else speciesOptions.firstOrNull { it.id == speciesId }?.id ?: ManualSpeciesId
                val draft = CatchRecordEditDraft(
                    id, speciesName.trim(), capturedAt, length.toFloatOrNull(), weight.toFloatOrNull(), location, story,
                )
                if (runCatching { onSave(draft) }.getOrDefault(false) && places.currentOwnerKey() == placeOwner) {
                    keyboard?.hide()
                    onDismiss()
                } else {
                    saving = false
                    saveError = context.rfTitle(41)
                }
            }
        },
        enabled = saveEnabled, choose = choose,
        padOpen = pad != null,
        hideInput = { pad = null; focus.clearFocus(); keyboard?.hide() },
        length = length, weight = weight,
        error = saveError ?: when {
            dateError -> context.rfTitle(43)
            placeOverflow -> context.rfTitle(45)
            else -> null
        },
        pad = {
            androidx.compose.animation.AnimatedVisibility(
                visible = pad != null,
                enter = androidx.compose.animation.expandVertically(androidx.compose.animation.core.tween(291)),
                exit = androidx.compose.animation.shrinkVertically(androidx.compose.animation.core.tween(291)),
            ) {
                val bring = remember { BringIntoViewRequester() }
                LaunchedEffect(pad) {
                    kotlinx.coroutines.delay(291)
                    bring.bringIntoView()
                }
                Column(Modifier.bringIntoViewRequester(bring)) {
                    TextButton(onClick = { pad = null }) {
                        Text(if (pad == CatchEditTarget.LENGTH) "长度 · 完成" else "重量 · 完成")
                    }
                    listOf("123", "456", "789", ".0⌫").forEach { row ->
                        Row {
                            row.forEach { digit ->
                                TextButton(modifier = Modifier.weight(1f), onClick = {
                                    when (pad) {
                                        CatchEditTarget.LENGTH -> length = DeltaEdit.digit(length, digit.toString())
                                        CatchEditTarget.WEIGHT -> weight = DeltaEdit.digit(weight, digit.toString())
                                        else -> Unit
                                    }
                                }) { Text(digit.toString()) }
                            }
                        }
                    }
                }
            }
            if (lengthInvalid || weightInvalid) {
                    Text(
                        if (lengthOverflow || weightOverflow) rfTitle(47) else rfTitle(42) + " · " + rfBody(42),
                        // Negative padding is illegal in Compose; offset achieves the same visual lift.
                        modifier = Modifier.padding(start = 2.dp).offset(y = (-4).dp),
                        style = YuJianTypography.caption.copy(fontSize = 11.5.sp, lineHeight = 15.sp),
                        color = FieldErrorColor,
                    )
                }

        },
        note = {
            LaunchedEffect(focusStory) {
                if (focusStory) { requester.requestFocus(); focusStory = false }
            }
            StoryEditor(
                requester = requester, value = story, voiceHint = voiceHint,
                onShowVoiceHint = {
                    pad = null
                    if (!listening) {
                        listening = true
                        voiceHint = false
                        runCatching { voice.launch(android.content.Intent(android.speech.RecognizerIntent.ACTION_RECOGNIZE_SPEECH)
                            .putExtra(android.speech.RecognizerIntent.EXTRA_LANGUAGE_MODEL, android.speech.RecognizerIntent.LANGUAGE_MODEL_FREE_FORM)) }
                            .onFailure { listening = false; voiceHint = true }
                    }

                },
                onValueChange = { pad = null; story = DeltaEdit.story(story, it) },
            )
            if (story.codePointCount(0, story.length) >= 300) RfBar(rfTitle(46))
        },
    )
}

@Composable
private fun StoryEditor(
    requester: FocusRequester,
    value: String,
    voiceHint: Boolean,
    onShowVoiceHint: () -> Unit,
    onValueChange: (String) -> Unit,
) {
    val bringIntoViewRequester = remember { BringIntoViewRequester() }
    val scope = rememberCoroutineScope()
    Column(
        modifier = Modifier.fillMaxWidth().padding(top = 2.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text(
                "鱼获手记",
                modifier = Modifier.weight(1f),
                style = YuJianTypography.body.copy(
                    fontSize = 14.sp,
                    lineHeight = 20.sp,
                    fontWeight = FontWeight.Bold,
                    letterSpacing = 1.sp,
                ),
                color = YuJianColors.DeepLakeBlue,
            )
            Row(
                modifier = Modifier
                    .minimumInteractiveComponentSize()
                    .clip(RoundedCornerShape(8.dp))
                    .clickable(role = Role.Button, onClick = onShowVoiceHint)
                    .padding(2.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(4.dp),
            ) {
                Icon(Icons.Rounded.Mic, contentDescription = "语音录入", tint = VoiceActionColor, modifier = Modifier.size(14.dp))
                Text(
                    "语音录入",
                    style = YuJianTypography.caption.copy(fontSize = 12.sp, lineHeight = 16.sp, fontWeight = FontWeight.Medium),
                    color = VoiceActionColor,
                )
            }
        }
        BasicTextField(
            value = value,
            onValueChange = onValueChange,
            modifier = Modifier.fillMaxWidth().heightIn(min = 56.dp)
                .focusRequester(requester)
                .clip(RoundedCornerShape(10.dp))
                .background(Color(0x80FFFFFF))
                .bringIntoViewRequester(bringIntoViewRequester)
                .onFocusChanged { focus ->
                    if (focus.isFocused) scope.launch { bringIntoViewRequester.bringIntoView() }
                }
                .padding(horizontal = 14.dp, vertical = 10.dp)
                .testTag("fish_record_story_input"),
            textStyle = YuJianTypography.body.copy(fontSize = 13.5.sp, lineHeight = 22.sp, color = YuJianColors.DeepLakeBlue),
            cursorBrush = SolidColor(YuJianColors.DeepLakeBlue),
            keyboardOptions = KeyboardOptions.Default.copy(imeAction = ImeAction.Default),
            minLines = 2,
            decorationBox = { innerTextField ->
                Box(Modifier.fillMaxWidth().heightIn(min = 56.dp)) {
                    if (value.isEmpty()) {
                        Text(
                            "记录这一刻的感受…",
                            style = YuJianTypography.body.copy(fontSize = 13.5.sp, lineHeight = 22.sp),
                            color = YuJianColors.MistBlueGray,
                        )
                    }
                    innerTextField()
                }
            },
        )
        if (voiceHint) {
            Text(
                "语音输入不可用，请手动填写",
                style = YuJianTypography.caption.copy(fontSize = 11.5.sp, lineHeight = 15.sp),
                color = YuJianColors.MistBlueGray,
            )
        }
    }
}
