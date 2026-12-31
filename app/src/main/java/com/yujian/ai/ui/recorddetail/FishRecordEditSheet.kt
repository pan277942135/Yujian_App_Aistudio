@file:OptIn(androidx.compose.foundation.ExperimentalFoundationApi::class)

package com.yujian.ai.ui.recorddetail

import com.yujian.ai.ui.feedback.*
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
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.*
import androidx.compose.ui.text.TextRange
import androidx.compose.ui.text.input.TextFieldValue
import androidx.compose.ui.platform.LocalWindowInfo
import androidx.compose.runtime.*
import kotlinx.coroutines.flow.first
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Mic
import androidx.compose.material3.Icon
import androidx.activity.compose.BackHandler
import androidx.compose.runtime.saveable.rememberSaveable
import com.yujian.ai.ui.screens.CatchTimeSheet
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
import com.yujian.ai.ui.screens.SpeciesR2
import kotlinx.coroutines.launch
import androidx.compose.runtime.rememberCoroutineScope

private const val ManualSpeciesId = "manual_unknown"
private const val ManualSpeciesName = "手动记录"
internal object DeltaEdit {
    private val number = Regex("""[0-9]{0,4}(\.[0-9]{0,2})?""")
    fun digit(old: String, key: String) = replace(TextFieldValue(old, TextRange(old.length)), key).text

    fun replace(old: TextFieldValue, key: String): TextFieldValue {
        val erase = key == "⌫"
        val start = if (erase && old.selection.collapsed) (old.selection.start - 1).coerceAtLeast(0)
            else old.selection.min
        val insert = if (erase) "" else key
        val raw = old.text.replaceRange(start, old.selection.max, insert)
        val prefix = if (raw.startsWith('.')) "0" else ""
        val next = prefix + raw
        if (!number.matches(next) && !(erase && next.length < old.text.length)) return old
        return TextFieldValue(next, TextRange(start + prefix.length + insert.length))
    }

    fun invalid(value: String, original: Float?) = value.isNotEmpty() && value != original?.toString() &&
        (value.toDoubleOrNull()?.let { it > 0 && it <= 1000 } != true)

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
    val whole: Boolean,
    val active: CatchEditTarget?,
    val selection: TextRange,
    val select: (TextRange) -> Unit,
    val noteActive: Boolean,
    val padOpen: Boolean,
    val hideInput: () -> Unit,
    val press: (String) -> Unit,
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
    val session = remember(record.id, record.clientRecordId, record.imageUrl) { EditLifetime() }
    DisposableEffect(session) { onDispose { session.dispose() } }
    var speciesId by rememberSaveable(record.id) { mutableStateOf(record.speciesId.ifBlank { ManualSpeciesId }) }
    var speciesName by rememberSaveable(record.id) { mutableStateOf(record.speciesName.ifBlank { ManualSpeciesName }) }
    var length by remember(record.id) { mutableStateOf(record.lengthCm?.toString().orEmpty()) }
    var weight by remember(record.id) { mutableStateOf(record.weightKg?.toString().orEmpty()) }
    var location by rememberSaveable(record.id) { mutableStateOf(record.location.orEmpty()) }
    var story by remember(record.id) { mutableStateOf(record.story.orEmpty()) }
    var previousId by rememberSaveable(record.id) { mutableStateOf<String?>(null) }
    var speciesSelectorVisible by rememberSaveable(record.id) { mutableStateOf(false) }
    var locationDialog by rememberSaveable(record.id) { mutableStateOf(false) }
    var pad by remember(record.id) { mutableStateOf<CatchEditTarget?>(null) }
    val requester = remember { FocusRequester() }
    var focusStory by remember { mutableStateOf(initialTarget == CatchEditTarget.STORY) }
    var storyFocused by remember { mutableStateOf(false) }
    var selection by remember { mutableStateOf(TextRange.Zero) }
    var discardConfirm by remember { mutableStateOf(false) }
    var voiceHint by remember { mutableStateOf(false) }
    var saveError by remember { mutableStateOf<String?>(null) }
    var saving by remember { mutableStateOf(false) }
    val context = LocalContext.current
    val keyboard = LocalSoftwareKeyboardController.current
    val focus = androidx.compose.ui.platform.LocalFocusManager.current
    val places = remember(context) { com.yujian.ai.privacy.OwnerLocationPreferences(context) }
    val placeOwner = remember(record.id) { places.currentOwnerKey() }
    val timeSession = "$placeOwner|${record.id}|${record.clientRecordId}|${record.imageUrl}"
    var capturedAt by rememberSaveable(timeSession) { mutableStateOf(record.capturedAt) }
    var timeVisible by rememberSaveable(timeSession) { mutableStateOf(false) }
    var initialHandled by rememberSaveable(timeSession, initialTarget) { mutableStateOf(false) }
    var selectedPlace by remember(record.id, placeOwner) {
        mutableStateOf<com.yujian.ai.ui.recognition.result.RecognitionPlace?>(null)
    }
    var listening by remember(record.id) { mutableStateOf(false) }
    val voice = androidx.activity.compose.rememberLauncherForActivityResult(
        androidx.activity.result.contract.ActivityResultContracts.StartActivityForResult()
    ) { result ->
        if (session.live && listening && places.currentOwnerKey() == placeOwner && result.resultCode == android.app.Activity.RESULT_OK) {
            val words = result.data?.getStringArrayListExtra(android.speech.RecognizerIntent.EXTRA_RESULTS)?.firstOrNull()
            if (words != null) story = DeltaEdit.dictate(story, words.trim())
        }
        listening = false
    }
    fun selectPad(target: CatchEditTarget) {
        if (pad == target) return
        focusStory = false
        if (pad == null) { focus.clearFocus(); keyboard?.hide() }
        selection = TextRange(0, if (target == CatchEditTarget.LENGTH) length.length else weight.length)
        pad = target
    }
    val speciesOptions = remember(record.id, record.speciesId, record.speciesName, speciesCatalog) {
        buildList {
            if (record.speciesId.isNotBlank() && record.speciesName.isNotBlank()) {
                add(FishGuideItem(id = record.speciesId, nameCn = record.speciesName))
            }
            addAll(speciesCatalog)
            addAll(SpeciesR2.all)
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
    val lengthInvalid = DeltaEdit.invalid(length, record.lengthCm)
    val weightInvalid = DeltaEdit.invalid(weight, record.weightKg)
    val speciesInvalid = speciesName.isBlank() ||
        (speciesId != ManualSpeciesId && speciesOptions.none { it.id == speciesId })
    val saveEnabled = !saving && !placeOverflow && !speciesInvalid && !dateError && !lengthInvalid && !weightInvalid
    val imeVisible = WindowInsets.ime.getBottom(androidx.compose.ui.platform.LocalDensity.current) > 0
    val hide: () -> Unit = {
        pad = null
        focusStory = false
        focus.clearFocus()
        keyboard?.hide()
    }
    var hadIme by remember { mutableStateOf(false) }
    LaunchedEffect(imeVisible, storyFocused) {
        if (storyFocused && imeVisible) hadIme = true
        if (!storyFocused) hadIme = false
        if (storyFocused && !imeVisible && hadIme) focus.clearFocus()
    }
    val requestDismiss: () -> Unit = {
        if (!saving) {
            hide()
            if (dirty) discardConfirm = true else onDismiss()
        }
    }

    val openTimePicker: () -> Unit = {
        if (session.live && !saving && !timeVisible && places.currentOwnerKey() == placeOwner) {
            hide()
            timeVisible = true
        }
    }
    if (timeVisible) {
        val calendar = remember(capturedAt) { FishRecordEditTime.calendar(capturedAt) }
        val stored = calendar.timeInMillis.takeIf { FishRecordEditTime.presentation(capturedAt) != null }
        CatchTimeSheet(timeSession, stored, null, calendar.timeZone,
            onDismiss = { timeVisible = false },
            onConfirm = { epoch ->
                if (session.live && timeVisible && !saving && places.currentOwnerKey() == placeOwner && epoch != stored) {
                    val value = com.yujian.ai.ui.screens.CatchMinute.from(epoch, calendar.timeZone)
                    val updated = FishRecordEditTime.withDateAndTime(capturedAt, value.year, value.month - 1,
                        value.day, value.hour, value.minute)
                    if (updated != null) capturedAt = updated
                }
                timeVisible = false
            })
    }
    BackHandler(enabled = !timeVisible && !speciesSelectorVisible && !discardConfirm && !locationDialog) {
        if (pad != null || storyFocused || imeVisible || focusStory) hide() else requestDismiss()
    }
    val choose: (CatchEditTarget) -> Unit = { target ->
        if (target == CatchEditTarget.STORY) pad = null
        else if (target != CatchEditTarget.LENGTH && target != CatchEditTarget.WEIGHT) hide()
        when (target) {
            CatchEditTarget.LENGTH, CatchEditTarget.WEIGHT -> selectPad(target)
            CatchEditTarget.TIME -> openTimePicker()
            CatchEditTarget.LOCATION -> { keyboard?.hide(); locationDialog = true }
            CatchEditTarget.SPECIES -> { keyboard?.hide(); speciesSelectorVisible = true }
            CatchEditTarget.STORY -> focusStory = true
            CatchEditTarget.ALL -> Unit
        }
    }
    LaunchedEffect(record.id, initialTarget) {
        if (!initialHandled && initialTarget != CatchEditTarget.STORY && initialTarget != CatchEditTarget.ALL) {
            initialHandled = true
            choose(initialTarget)
        }
    }
    if (speciesSelectorVisible) {
        Dialog(
            onDismissRequest = { speciesSelectorVisible = false },
            properties = DialogProperties(usePlatformDefaultWidth = false, decorFitsSystemWindows = false),
        ) {
            // The picker consumes bars and IME once. A fitted platform dialog would crop its footer.
            val window = (androidx.compose.ui.platform.LocalView.current.parent as?
                androidx.compose.ui.window.DialogWindowProvider)?.window
            DisposableEffect(window) {
                window?.setDimAmount(0f)
                if (android.os.Build.VERSION.SDK_INT >= 30 && window != null) {
                    window.attributes = window.attributes.apply { setFitInsetsTypes(0) }
                    window.insetsController?.setSystemBarsAppearance(
                        android.view.WindowInsetsController.APPEARANCE_LIGHT_STATUS_BARS,
                        android.view.WindowInsetsController.APPEARANCE_LIGHT_STATUS_BARS,
                    )
                    window.setSoftInputMode(android.view.WindowManager.LayoutParams.SOFT_INPUT_ADJUST_NOTHING)
                }
                onDispose { }
            }
            val recent = remember(timeSession, speciesId, previousId) {
                previousId ?: SpeciesR2.previous(context, placeOwner, speciesId)
            }
            RecognitionSpeciesSelectorScreen(
                species = selectorSpecies,
                selectedSpeciesId = speciesId,
                selectedName = speciesName,
                recentId = recent,
                entryContext = SpeciesSelectorEntryContext.EDIT_CONFIRMED,
                onBack = { speciesSelectorVisible = false },
                onChoose = { picked ->
                    if (session.live && !saving && speciesSelectorVisible && places.currentOwnerKey() == placeOwner) {
                        previousId = SpeciesR2.leaving(speciesId, picked.id, recent)
                        speciesId = picked.id
                        speciesName = picked.nameCn
                        speciesSelectorVisible = false
                        true
                    } else false
                },
            )
        }
    }

    if (locationDialog) {
        com.yujian.ai.ui.screens.ResultLocationPickerSheet(
            value = location, resolving = false, currentLocationError = null,
            ownerKey = placeOwner, editingHistory = true,
            onDismiss = { locationDialog = false }, initial = selectedPlace,
            onSelectPlace = {
                if (places.currentOwnerKey() == placeOwner) {
                    selectedPlace = it
                    location = it.name
                }
                locationDialog = false
            },
            onClearLocation = {
                if (places.currentOwnerKey() == placeOwner) {
                    selectedPlace = null
                    location = ""
                }
                locationDialog = false
            },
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
            if (!saving && saveEnabled && places.currentOwnerKey() == placeOwner && session.begin()) {
                saving = true
                saveError = null
                val id = if (speciesId == record.speciesId && speciesName == record.speciesName) record.speciesId
                    else speciesOptions.firstOrNull { it.id == speciesId }?.id ?: ManualSpeciesId
                val draft = CatchRecordEditDraft(
                    id, speciesName.trim(), capturedAt, length.toFloatOrNull(), weight.toFloatOrNull(), location, story,
                )
                if (runCatching { onSave(draft) }.getOrDefault(false) && session.live && places.currentOwnerKey() == placeOwner) {
                    if (speciesId != record.speciesId || speciesName != record.speciesName) {
                        runCatching { SpeciesR2.saved(context, placeOwner, id) }
                    }
                    if (location != record.location.orEmpty() && com.yujian.ai.privacy.DeltaPlace.valid(location)) {
                        places.commitRecentOnSave(com.yujian.ai.privacy.SavedPlaceEntry(location), placeOwner)
                    }
                    keyboard?.hide()
                    onDismiss()
                } else {
                    saving = false
                    saveError = "保存失败，修改仍保留在这里，请重试。"
                }
            }
        },
        enabled = saveEnabled, choose = choose,
        whole = initialTarget == CatchEditTarget.ALL,
        active = pad, selection = selection, select = { selection = it },
        noteActive = focusStory || storyFocused,
        padOpen = pad != null,
        hideInput = hide,
        length = length, weight = weight,
        error = saveError ?: when {
            lengthOverflow || weightOverflow -> rfTitle(47)
            lengthInvalid || weightInvalid -> rfTitle(42) + " · " + rfBody(42)
            voiceHint -> "语音输入不可用，请手动填写"
            dateError -> context.rfTitle(43)
            placeOverflow -> context.rfTitle(45)
            else -> null
        },
        press = { key ->
            pad?.let { target ->
                val isLength = target == CatchEditTarget.LENGTH
                val next = DeltaEdit.replace(TextFieldValue(if (isLength) length else weight, selection), key)
                if (isLength) length = next.text else weight = next.text
                selection = next.selection
                saveError = null
            }
        },
        note = {
            val window = LocalWindowInfo.current
            val compact = pad != null
            if (!compact) {
                LaunchedEffect(focusStory, window) {
                    if (focusStory) {
                        snapshotFlow { window.isWindowFocused }.first { it }
                        requester.requestFocus()
                        keyboard?.show()
                        focusStory = false
                    }
                }
            }
            StoryEditor(
                requester = requester, value = story, compact = compact, focused = storyFocused,
                onFocus = { storyFocused = it }, expand = { choose(CatchEditTarget.STORY) },
                onShowVoiceHint = {
                    hide()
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
        },
    )
}

/** Invalidates retained callbacks, even when the next record has the same display name. */
internal class EditLifetime {
    var live = true
        private set
    private var submitted: Long? = null
    fun begin(now: Long = android.os.SystemClock.uptimeMillis()): Boolean {
        if (!live || submitted?.let { now - it < 250 } == true) return false
        submitted = now
        return true
    }
    fun dispose() {
        live = false
    }
}

@Composable
private fun StoryEditor(
    requester: FocusRequester, value: String, compact: Boolean, focused: Boolean,
    onFocus: (Boolean) -> Unit, expand: () -> Unit, onShowVoiceHint: () -> Unit,
    onValueChange: (String) -> Unit,
) {
    val scale = LocalDetailLayout.current.scale
    val hint = "记录这一刻的感受…"
    Column(Modifier.fillMaxWidth()) {
        Row(Modifier.fillMaxWidth().height(((if (compact) 50 else if (focused) 45 else 55) * scale).dp),
            verticalAlignment = Alignment.CenterVertically) {
            Text("鱼获手记", Modifier.clickable(onClick = expand), color = VoiceActionColor,
                fontWeight = if (compact) FontWeight.Normal else FontWeight.Bold,
                fontSize = if (compact) 14.sp else 18.sp)
            if (compact) Text(value.ifBlank { hint }, Modifier.weight(1f).clickable(onClick = expand)
                .padding(horizontal = 12.dp, vertical = 8.dp).testTag("detail_note_compact"),
                color = VoiceActionColor, maxLines = 1, overflow = androidx.compose.ui.text.style.TextOverflow.Ellipsis)
            else Spacer(Modifier.weight(1f))
            Row(Modifier.minimumInteractiveComponentSize().clickable(role = Role.Button, onClick = onShowVoiceHint),
                verticalAlignment = Alignment.CenterVertically) {
                Icon(Icons.Rounded.Mic, "语音录入", tint = VoiceActionColor, modifier = Modifier.size(18.dp))
                if (!compact) Text("语音录入", fontSize = 14.sp, color = VoiceActionColor)
            }
        }
        if (!compact) {
            val shape = RoundedCornerShape(17.dp)
            Box(Modifier.fillMaxWidth().height(maxOf(92f, (if (focused) 100 else 116) * scale).dp)
                .detailBounds("story").clip(shape).background(Color.White.copy(alpha = if (focused) .85f else .42f))
                .border(1.dp, if (focused) VoiceActionColor else Color.White, shape)) {
                BasicTextField(
                    value = value, onValueChange = onValueChange,
                    modifier = Modifier.fillMaxSize().focusRequester(requester)
                        .onFocusChanged { onFocus(it.isFocused) }.testTag("fish_record_story_input")
                        .padding(start = 14.dp, end = 14.dp, top = 10.dp, bottom = 30.dp),
                    textStyle = YuJianTypography.body.copy(fontSize = 16.sp, lineHeight = 23.sp, color = VoiceActionColor),
                    cursorBrush = SolidColor(VoiceActionColor),
                    decorationBox = { field ->
                        Box { if (value.isEmpty()) Text(hint, color = YuJianColors.MistBlueGray, fontSize = 16.sp); field() }
                    },
                )
                Text("${value.codePointCount(0, value.length)} / 300",
                    Modifier.align(Alignment.BottomEnd).padding(end = 14.dp, bottom = 6.dp).testTag("detail_count"),
                    color = VoiceActionColor, fontSize = 12.sp, lineHeight = 16.sp)
            }
        }
    }
}
