package com.yujian.ai.ui.recorddetail

import androidx.compose.foundation.*
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.KeyboardArrowRight
import androidx.compose.material.icons.rounded.*
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.*
import androidx.compose.ui.text.*
import androidx.compose.ui.text.font.*
import androidx.compose.ui.text.input.TextFieldValue
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.yujian.ai.catches.RemoteCatch
import com.yujian.ai.ui.recognition.v3.InkSpeciesTitle
import com.yujian.ai.ui.recognition.v3.ResultSurfaceInfoPolicy
import com.yujian.ai.ui.recorddetail.CatchEditTarget.*

private val Ink = Color(0xFF084444)
private val Rule = Color(0x34296765)
private const val Missing = "待补充"
internal val LocalEditProgress = compositionLocalOf { 0f }
internal val LocalKeyProgress = compositionLocalOf { 0f }

@Composable
internal fun FishRecordMetadata(
    record: RemoteCatch, heroWidthDp: Int, effectiveMetaAlpha: Float, onEdit: () -> Unit,
    editor: RecordEditor? = null, onQuickEdit: (CatchEditTarget) -> Unit = { onEdit() },
) {
    val meta = FishRecordDetailPresentation.heroMetadata(record)
    val scale = LocalDetailLayout.current.scale
    val keys = LocalKeyProgress.current
    val edit = LocalEditProgress.current
    val active = editor?.padOpen == true
    val note = editor?.noteActive == true
    val large = (LocalDensity.current.fontScale - 1f).coerceAtLeast(0f)
    val margin = (20 * scale).dp
    Column(Modifier.fillMaxWidth().alpha(effectiveMetaAlpha).padding(horizontal = margin)) {
        Row(Modifier.fillMaxWidth().height(((if (note) 56f else 76f - keys * 16) * scale).dp)
            .detailBounds("species").clickable { onQuickEdit(SPECIES) },
            verticalAlignment = Alignment.CenterVertically) {
            BoxWithConstraints(Modifier.weight(1f)) {
                InkSpeciesTitle(meta.speciesName, ((if (note || active) 30 else 38) * scale).dp,
                    maxWidthDp = minOf(maxWidth.value, (heroWidthDp - 120).coerceAtLeast(80).toFloat()))
            }
            Row(Modifier.clip(RoundedCornerShape(20.dp)).background(Color.White.copy(alpha = .4f))
                .border(1.dp, Color.White, RoundedCornerShape(20.dp)).padding(9.dp),
                verticalAlignment = Alignment.CenterVertically) {
                Icon(Icons.Rounded.Edit, null, Modifier.size(14.dp), tint = Ink)
                Text(if (editor == null) "修改鱼种" else "更换鱼种", color = Ink, fontSize = 13.sp, maxLines = 1)
            }
        }
        if (note) return@Column
        val measure = (84f - edit + 13 * keys) * scale + 30 * large
        Row(Modifier.fillMaxWidth().height(measure.dp).detailBounds("measure")
            .padding(horizontal = (8 * (1 - edit)).dp),
            horizontalArrangement = Arrangement.spacedBy((10 * scale).dp)) {
            for (target in listOf(LENGTH, WEIGHT)) {
                val length = target == LENGTH
                val number = if (length) record.lengthCm else record.weightKg
                val value = if (editor?.active == target) {
                    if (length) editor.length else editor.weight
                } else number?.takeIf { it.isFinite() && it > 0 }?.toString().orEmpty()
                Metric(target, value, editor, Modifier.weight(1f).fillMaxHeight()) { onQuickEdit(target) }
                if (length && editor == null) Box(Modifier.padding(vertical = 13.dp).fillMaxHeight().width(1.dp).background(Rule))
            }
        }
        val time = FishRecordEditTime.presentation(record.capturedAt)?.dateTime
            ?: FishRecordDetailPresentation.capturedAt(record)
        val fields = listOf(
            Triple(TIME, ResultSurfaceInfoPolicy.LABEL_TIME, time.orEmpty()),
            Triple(LOCATION, ResultSurfaceInfoPolicy.LABEL_LOCATION, meta.location.orEmpty()),
        )
        if (editor != null) {
            Spacer(Modifier.height((9 * scale * edit * (1 - keys)).dp))
            Column(Modifier.fillMaxWidth().height(((77 + 34 * edit - keys * 19) * scale + 42 * large).dp)
                .detailBounds("facts")) {
                for ((target, label, value) in fields) {
                    Row(Modifier.weight(1f).fillMaxWidth().fact(target, onQuickEdit).padding(horizontal = 4.dp),
                        verticalAlignment = Alignment.CenterVertically) {
                        Icon(if (target == TIME) Icons.Rounded.DateRange else Icons.Rounded.LocationOn, null,
                            Modifier.size(16.dp), tint = Ink)
                        Text(label, color = Ink, fontSize = 14.sp, maxLines = 1)
                        Text(value.ifBlank { Missing }, Modifier.weight(1f).padding(start = 6.dp),
                            textAlign = androidx.compose.ui.text.style.TextAlign.End,
                            color = Ink, fontSize = (15 * scale).sp, maxLines = if (target == TIME) 2 else 1,
                            overflow = TextOverflow.Ellipsis)
                        Icon(Icons.AutoMirrored.Rounded.KeyboardArrowRight, null, Modifier.size(16.dp), tint = Ink)
                    }
                    DividerLine()
                }
            }
        } else {
            DividerLine()
            Row(Modifier.fillMaxWidth().height((((77 + 43 * edit - keys * 19) * scale + 36 * large).coerceAtLeast(71f)).dp)
                .detailBounds("facts").padding(horizontal = 8.dp)) {
                for ((target, label, value) in fields.reversed()) {
                    if (target == TIME) Box(Modifier.padding(vertical = 14.dp).width(1.dp).fillMaxHeight().background(Rule))
                    Column(Modifier.weight(1f).fillMaxHeight().fact(target, onQuickEdit)
                        .padding(start = if (target == TIME) 12.dp else 0.dp, end = 4.dp),
                        verticalArrangement = Arrangement.Center) {
                        Text(label, fontSize = 13.sp, lineHeight = 18.sp, color = Ink)
                        Text(value.ifBlank { Missing }, fontSize = (14 * scale).sp, lineHeight = 18.sp,
                            fontWeight = FontWeight.SemiBold, maxLines = 2, overflow = TextOverflow.Ellipsis, color = Ink)
                    }
                }
            }
            DividerLine()
        }
    }
}

private fun Modifier.fact(target: CatchEditTarget, edit: (CatchEditTarget) -> Unit) =
    testTag(if (target == TIME) "detail_time_cell" else "detail_location_cell").clickable(role = Role.Button) { edit(target) }

@Composable
private fun DividerLine() = Box(Modifier.fillMaxWidth().height(.5.dp).background(Rule))

@Composable
private fun Metric(target: CatchEditTarget, value: String, editor: RecordEditor?, modifier: Modifier, edit: () -> Unit) {
    val length = target == LENGTH
    val label = if (length) "鱼体长度" else "鱼体重量"
    val unit = if (length) "cm" else "kg"
    val card = editor != null && !editor.padOpen
    val shape = RoundedCornerShape(17.dp)
    val scale = LocalDetailLayout.current.scale
    val density = LocalDensity.current
    Column(modifier.testTag("detail_${target.name}").clip(shape)
        .then(if (card) Modifier.background(Brush.linearGradient(listOf(Color(0xA8FFFFFF), Color(0x48FFFFFF))))
            .border(1.dp, Color.White, shape) else Modifier)
        .clickable(role = Role.Button, onClickLabel = "编辑$label", onClick = edit)
        .padding(horizontal = if (card) (13 * scale).dp else 3.dp),
        verticalArrangement = Arrangement.Center) {
        @Composable fun labelRow() {
            Row(verticalAlignment = Alignment.CenterVertically) {
                if (card) Icon(if (length) Icons.Rounded.Straighten else Icons.Rounded.MonitorWeight,
                    null, Modifier.size(17.dp), tint = Ink)
                Text(label, color = Ink, fontSize = (14 * scale).sp, lineHeight = (20 * scale).sp, maxLines = 1)
            }
        }
        if (editor != null) labelRow()
        if (editor?.active == target) {
            SelectedNumber(value, unit, editor)
        } else {
            val small = value.length > 5 || density.fontScale > 1.1f
            val font = (if (value.isEmpty()) 17 else if (small) 22 else if (editor != null) 31 else 35) * scale
            Row(Modifier.fillMaxWidth().heightIn(min = (38 * scale).dp), verticalAlignment = Alignment.CenterVertically) {
                Text(buildAnnotatedString {
                    append(value.ifEmpty { Missing })
                    if (value.isNotEmpty()) withStyle(SpanStyle(fontSize = (font * .68f).sp)) { append(" $unit") }
                }, Modifier.weight(1f).detailBounds("value${target.name}"), maxLines = 1, color = Ink,
                    fontSize = font.sp, fontWeight = FontWeight.Bold, fontFamily = FontFamily.Serif,
                    fontStyle = FontStyle.Italic, overflow = TextOverflow.Ellipsis,
                    onTextLayout = { if (com.yujian.ai.BuildConfig.DEBUG)
                        android.util.Log.d("DetailLayout", "baseline${target.name} ${it.firstBaseline} ${it.hasVisualOverflow}") })
                if (editor != null && !small) Icon(Icons.Rounded.Edit, null, Modifier.size(15.dp), tint = Ink)
            }
        }
        if (editor == null) labelRow()
    }
}

@Composable
private fun SelectedNumber(value: String, unit: String, editor: RecordEditor) {
    var result by remember { mutableStateOf<TextLayoutResult?>(null) }
    val range = editor.selection
    val invalid = DeltaEdit.invalid(value, null)
    Row(Modifier.fillMaxWidth().height((51 * LocalDetailLayout.current.scale).dp)
        .background(Color(0xAAFFFFFF), RoundedCornerShape(12.dp))
        .border(1.dp, if (invalid) Color(0xFFAC3328) else Ink, RoundedCornerShape(12.dp))
        .padding(horizontal = 8.dp), verticalAlignment = Alignment.CenterVertically) {
        Text(value, Modifier.weight(1f).testTag("detail_selection")
            .semantics {
                editableText = AnnotatedString(value)
                textSelectionRange = range
                setSelection { start, end, _ ->
                    if (start !in 0..value.length || end !in 0..value.length) false
                    else { editor.select(TextRange(start, end)); true }
                }
            }
            .pointerInput(value) { detectTapGestures(
                onLongPress = { editor.select(TextRange(0, value.length)) },
                onTap = { point -> result?.let { editor.select(TextRange(it.getOffsetForPosition(point))) } },
            ) }
            .drawBehind {
                val layout = result?.takeIf { it.layoutInput.text.text == value } ?: return@drawBehind
                if (range.collapsed) {
                    val r = layout.getCursorRect(range.start)
                    drawLine(Ink, r.topLeft, r.bottomLeft, 1.5.dp.toPx())
                } else drawPath(layout.getPathForRange(range.min, range.max), Color(0x8048CDC5))
            }, fontWeight = FontWeight.Bold, color = Ink, maxLines = 1,
            fontSize = (if (value.length > 5) 18 else 24).sp, onTextLayout = { result = it })
        Text(unit, color = Ink, fontSize = 15.sp)
    }
}

@Composable
internal fun DetailKeypad(editor: RecordEditor?, progress: Float) {
    if (progress <= 0f) return
    val layout = LocalDetailLayout.current
    Column(Modifier.fillMaxWidth().height(layout.keypad.dp)
        .offset(y = (layout.keypad * (1f - progress)).dp)
        .detailBounds("pad").testTag("detail_keypad").background(Color(0xFFE3ECEC))
        .padding(start = 6.dp, end = 6.dp, top = 7.dp, bottom = maxOf(7f, layout.nav).dp),
        verticalArrangement = Arrangement.spacedBy(6.dp)) {
        for (keys in listOf("123", "456", "789", ".0⌫")) {
            Row(Modifier.fillMaxWidth().weight(1f), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                for (key in keys) {
                    val erase = key == '⌫'
                    Box(Modifier.weight(1f).fillMaxHeight().clip(RoundedCornerShape(8.dp))
                        .background(if (erase) Color(0xFFC5D7DA) else Color.White)
                        .testTag("detail_key_$key").clickable(enabled = editor?.padOpen == true, role = Role.Button) {
                            editor?.press?.invoke(key.toString())
                        }, contentAlignment = Alignment.Center) {
                        if (erase) Icon(Icons.Rounded.Backspace, "退格", tint = Ink)
                        else Text(key.toString(), color = Ink, fontSize = 24.sp)
                    }
                }
            }
        }
    }
}
