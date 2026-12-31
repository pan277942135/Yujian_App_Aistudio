package com.yujian.ai.ui.recognition.v3

import com.yujian.ai.ui.recognition.result.ResultMetric
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.tween
import androidx.compose.foundation.*
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.*
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Modifier
import androidx.compose.ui.Alignment
import androidx.compose.ui.draw.*
import androidx.compose.ui.focus.*
import androidx.compose.ui.geometry.*
import androidx.compose.ui.graphics.*
import androidx.compose.ui.platform.*
import androidx.compose.ui.semantics.*
import androidx.compose.ui.text.*
import androidx.compose.ui.text.font.*
import androidx.compose.ui.text.input.*
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.*
import kotlin.math.*

import androidx.compose.ui.graphics.layer.GraphicsLayer
import androidx.compose.ui.graphics.layer.drawLayer
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.positionInRoot

/** Created for a single departing B face. A water plane never goes into this layer. */
class BackHeading(val layer: GraphicsLayer) {
    var origin: Offset? = null
        private set
    private var position: Offset? = null

    internal fun capture(): Modifier = Modifier
        .onGloballyPositioned { position = it.positionInRoot() }
        .drawWithContent {
            layer.record { this@drawWithContent.drawContent() }
            origin = position
            drawLayer(layer)
        }
}

val LocalBackHeading = staticCompositionLocalOf<BackHeading?> { null }

private val deep = Color(0xff063e45)
private val rule = deep.copy(.20f)

@Composable
fun ImmersiveHeading(window: ImmersiveWindow, species: String, modifier: Modifier = Modifier,
                     change: (() -> Unit)?, result04: Boolean = false, titleInk: ResultInkGeometry? = null, departingBack: Boolean = false, name: (@Composable (Modifier) -> Unit)? = null) {
    val a = window.anchors
    BoxWithConstraints(modifier.fillMaxWidth()) {
        val u = maxWidth / 393
        val size = u*a.size.toFloat()
        val span = minOf(300*u.value, size.value * species.codePointCount(0,species.length).coerceAtLeast(1)*.99f).dp
        val resultTitle = result04 && name != null
        // Center-fit the same tight bounds as ResultInkTitle. Long names use less
        // than the slot height, so the slot bottom is not the bottom of the ink.
        val aspect = when {
            !resultTitle -> null
            titleInk != null -> {
                val frame = Rect(0f, 0f, titleInk.width.toFloat(), titleInk.height.toFloat())
                val bounds = titleInk.strokes.intersect(frame).takeIf { it.isFinite && !it.isEmpty } ?: frame
                (bounds.width / bounds.height).takeIf { it.isFinite() && it > 0f }
            }
            else -> {
                val glyphs = rememberTitleGlyphs(species)
                remember(glyphs) { inkAspect(glyphs) }
            }
        }
        val capture = if (departingBack && name != null) LocalBackHeading.current else null
        Row(Modifier.offset(u*20,u*(a.title-a.size/2).toFloat()).height(size)
            .then(capture?.capture() ?: Modifier)
            .then(if (change != null) Modifier.clickable(onClickLabel = "修改鱼种", onClick = change) else Modifier),
            verticalAlignment = Alignment.CenterVertically) {
            Box(Modifier.width(span).fillMaxHeight().drawBehind {
                val w = this.size.width
                val h = this.size.height
                val inset = if (aspect != null && h > 0f) (h - w / aspect).coerceAtLeast(0f) / (2f * h) else 0f
                val drop = if (result04) .105f - inset else 0f
                drawLine(Color(0xffffcb58), Offset(w*.38f,h*(.99f+drop)),Offset(w*.94f,h*(.88f+drop)),
                    h*.04f,StrokeCap.Round)
                drawLine(Color(0xffffed94),Offset(w*.44f,h*(1+drop)),Offset(w*.91f,h*(.88f+drop)),h*.012f)
            }, contentAlignment = Alignment.CenterStart) {
                if (name != null) name(Modifier.fillMaxSize())
                else InkSpeciesTitle(species,size,topColor = Color.White,bottomColor = Color.White,maxWidthDp = span.value)
            }
            Canvas(Modifier.size(44.dp).offset(y = size*.14f)) {
                val c = center
                val d = if (resultTitle) minOf((u * 9).toPx(), this.size.width / 4)
                    else minOf(8.dp.toPx(), this.size.width / 5)
                if (result04) {
                    val pen=Path().apply {
                        moveTo(c.x-d*1.2f,c.y+d*1.2f)
                        lineTo(c.x-d*.95f,c.y+d*.44f)
                        lineTo(c.x+d*.6f,c.y-d*1.1f)
                        lineTo(c.x+d*1.1f,c.y-d*.6f)
                        lineTo(c.x-d*.44f,c.y+d*.95f)
                        close()
                    }
                    drawPath(pen,Color.White,style=androidx.compose.ui.graphics.drawscope.Stroke(d*.17f))
                    drawLine(Color.White,c+Offset(.3f*d,-.8f*d),c+Offset(.8f*d,-.3f*d),d*.14f)
                } else {
                    drawLine(Color.White,c+Offset(-d,d),c+Offset(d,-d),d*.42f)
                    drawLine(Color.White,c+Offset(-d*1.3f,d*1.3f),c+Offset(-d*.18f,d*1.3f),d*.18f)
                }
            }
        }
    }
}

// An IME edit can recompose this child before the parent has echoed its new text.
// Save only text and selection. A new input session must not inherit composition.
@Composable
private fun rememberMetricEditor(raw: String): MutableState<TextFieldValue> {
    val editor = rememberSaveable(stateSaver = TextFieldValue.Saver) {
        mutableStateOf(TextFieldValue(raw, TextRange(raw.length)))
    }
    var lastParent by rememberSaveable { mutableStateOf(raw) }
    if (lastParent != raw) {
        lastParent = raw
        if (editor.value.text != raw) editor.value = TextFieldValue(raw, TextRange(raw.length))
    }
    return editor
}

/** Shared layout for the production result and the persisted detail. All lanes scale by width. */
@Composable
fun ImmersiveFacts(fields: ResultFields, actions: ResultEdits?, modifier: Modifier = Modifier,
                   editMetric: ((Boolean) -> Unit)? = null, onFocus: () -> Unit = {},
                   metricModifier: Modifier = Modifier, factModifier: Modifier = Modifier,
                   placeModifier: Modifier = Modifier, timeModifier: Modifier = Modifier,
                   onPlace: (() -> Unit)? = actions?.place, onTime: (() -> Unit)? = actions?.date, result04: Boolean = false) {
    val density = LocalDensity.current
    val measure = rememberTextMeasurer()
    val focus = LocalFocusManager.current
    val weights = remember { List(2) { FocusRequester() } }
    val style = TextStyle(color = deep,fontWeight = FontWeight.Bold)
    BoxWithConstraints(modifier.fillMaxWidth()) {
        val u = maxWidth / 393
        fun fitted(text: String, base: Float, lane: Dp, serif: Boolean = false): TextStyle {
            val sp = base*u.value
            val initial = style.copy(fontSize = sp.sp,
                fontFamily = if (serif) FontFamily.Serif else FontFamily.Default,
                fontStyle = if (serif) FontStyle.Italic else FontStyle.Normal)
            val measured = measure.measure(text,initial,softWrap = false).size.width
            return initial.copy(fontSize = (sp * min(1f,with(density) { lane.toPx() } / measured.coerceAtLeast(1))).sp)
        }
        Column(Modifier.padding(horizontal = u*12)) {
            Row(Modifier.fillMaxWidth().height(IntrinsicSize.Min).then(metricModifier)) {
                repeat(2) { idx ->
                    key(fields.metricDraft, fields.photoVersion, idx) {
                        val first = idx == 0
                        val title = if (first) "长度" else "重量"
                        val unit = if (first) "cm" else "kg"
                        val raw = if (first) fields.length else fields.weight
                        val editor = if (editMetric == null) rememberMetricEditor(raw) else null
                        val value = editor?.value?.text ?: raw
                        val trace = com.yujian.ai.recognition.ui.BuildConfig.DEBUG &&
                            android.util.Log.isLoggable("MetricEdit", android.util.Log.DEBUG)
                        if (trace && editor != null) SideEffect {
                            android.util.Log.d("MetricEdit", "$idx parent=${raw.length} shown=${value.length} selection=${editor.value.selection}")
                        }
                        val hint = ResultSurfaceInfoPolicy.PLACEHOLDER_EMPTY
                        val number = value.ifEmpty { hint }
                        val request = weights[idx]
                        val failed = fields.metricError == (if (first) ResultMetric.LENGTH else ResultMetric.WEIGHT)
                        LaunchedEffect(failed,fields.metricRequest,actions != null) {
                            if (failed && actions != null && editor != null) request.requestFocus()
                        }
                        val empty04 = result04 && value.isEmpty()
                        val type = fitted(number,if (empty04) 22f else if (value.isEmpty()) 26f else 45f,u*133,!empty04)
                            .let { if (empty04) it.copy(fontWeight=FontWeight.Normal) else it }
                            .copy(color = if (failed) Color(0xff972916) else deep)
                        val unitStyle = if (empty04) fitted(unit,15f,u*32)
                            .copy(fontWeight=FontWeight.Normal,color=deep.copy(alpha=.68f))
                        else fitted(unit,22f,u*34,true)
                        val room = with(density) { measure.measure(number,type,softWrap = false).size.width.toDp() + 3.dp }
                        Column(Modifier.weight(1f).heightIn(min = u*76)
                            .clickable(enabled = actions != null || editMetric != null,onClickLabel = "编辑鱼体$title") {
                                if (editMetric != null) editMetric(first) else request.requestFocus()
                            },horizontalAlignment = Alignment.CenterHorizontally,verticalArrangement = Arrangement.Center) {
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                if (editor == null) Text(number,Modifier.alignByBaseline(),style = type)
                                else BasicTextField(editor.value,{ proposed ->
                                    val changed = proposed.text != editor.value.text
                                    editor.value = proposed
                                    if (trace) android.util.Log.d("MetricEdit",
                                        "$idx accepted=${proposed.text.length} selection=${proposed.selection} composing=${proposed.composition}")
                                    if (changed) {
                                        if (first) actions?.length?.invoke(proposed.text) else actions?.weight?.invoke(proposed.text)
                                    }
                                },Modifier.width(room).alignByBaseline().focusRequester(request)
                                    .onFocusChanged { if (it.isFocused) onFocus() }
                                    .testTag(if (first) "result-length" else "result-weight"),
                                    textStyle = type,enabled = actions != null,singleLine = true,
                                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal,
                                        imeAction = if (first) ImeAction.Next else ImeAction.Done),
                                    keyboardActions = KeyboardActions(onNext = { weights[1].requestFocus() },
                                        onDone = { focus.clearFocus() }),
                                    decorationBox = { input -> Box { if (value.isEmpty()) Text(hint,style = type); input() } })
                                if (result04) Spacer(Modifier.width(if (editor == null) u*5 else u*2))
                                Text(unit,Modifier.alignByBaseline(),style = unitStyle)
                            }
                            Text(title,style = fitted(title,18f,u*120))
                        }
                    }
                    if (idx == 0) Box(Modifier.padding(vertical = 8.dp).width(1.dp).fillMaxHeight().background(rule))
                }
            }
            if (fields.metricError != null && fields.error != null) {
                Text(fields.error, Modifier.align(Alignment.CenterHorizontally)
                    .editorBounds(ResultEditor.METRICS).heightIn(min = 24.dp)
                    .semantics { liveRegion = LiveRegionMode.Polite },
                    color = Color(0xff972916), fontSize = 14.sp)
            }
            Row(Modifier.fillMaxWidth().heightIn(min = maxOf(48.dp,u*54)).then(factModifier),
                verticalAlignment = Alignment.CenterVertically) {
                val glow = remember { Animatable(1f) }
                LaunchedEffect(fields.timeRevision) {
                    if (fields.timeRevision > 0 && android.animation.ValueAnimator.areAnimatorsEnabled()) {
                        glow.snapTo(0f)
                        glow.animateTo(1f,tween(1500))
                    }
                }
                repeat(if (fields.fromGallery || editMetric != null) 2 else 1) { i ->
                    val clock = i == 1
                    val action = if (clock) onTime else onPlace
                    val label = if (clock) "钓获时间" else "地点"
                    val text = if (clock) fields.time else ResultSurfaceInfoPolicy.locationDisplay(fields.place)
                    if (clock) Box(Modifier.width(1.dp).height(u*19).background(rule))
                    Row(Modifier.weight(if (clock) (if (result04) 1.15f else 1.26f) else 1f).heightIn(min = 48.dp)
                        .testTag(if (clock) "result-time" else "result-location")
                        .clickable(enabled = action != null,onClickLabel = "编辑$label") { action?.invoke() }
                        .drawBehind { if (clock) drawRect(Color(0xffffdf88).copy(.52f*sin(glow.value*PI.toFloat()).coerceIn(0f,1f))) }
                        .padding(horizontal = u*6),verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.Center) {
                        Canvas(Modifier.size(u*19).semantics { contentDescription = label }) {
                            val d = size.width
                            val stroke = d*(if (result04) .062f else .073f)
                            val c = if (clock) center else Offset(d*.5f,d*.39f)
                            drawCircle(deep,d*(if (clock) .415f else .32f),c,style = androidx.compose.ui.graphics.drawscope.Stroke(stroke))
                            if (clock) {
                                drawLine(deep,c,c-Offset(0f,d*.29f),stroke)
                                drawLine(deep,c,c+Offset(d*.20f,d*.1f),stroke)
                            } else {
                                drawCircle(deep,d*.095f,c)
                                for (sign in listOf(-1,1)) drawLine(deep,c+Offset(sign*d*.26f,d*.18f),Offset(d*.5f,d*.94f),stroke)
                            }
                        }
                        Spacer(Modifier.width(u*5))
                        Text(text,if (clock) timeModifier else placeModifier,
                            style = fitted(if (clock) text else "四字地名示例",if (result04 && !clock) 17f else 16f,u*(if (clock) 162 else 118)),
                            maxLines = if (clock || result04) 1 else 2,overflow = TextOverflow.Ellipsis)
                    }
                }
            }
        }
    }
}

@Composable
fun GlassNote(modifier: Modifier = Modifier, action: (() -> Unit)?, voice: Boolean, result04: Boolean = false,
              content: @Composable RowScope.() -> Unit) {
    val shape = RoundedCornerShape(if (result04) 24.dp else 15.dp)
    Row(modifier.fillMaxWidth().heightIn(min = 48.dp).clip(shape)
        .background(Color(0x52ffffff)).border(1.dp,if (result04) Color(0xe5ffffff) else Color(0xaaffffff),shape)
        .padding(start = if (result04) 18.dp else 12.dp,end = if (result04) 8.dp else 0.dp),verticalAlignment = Alignment.CenterVertically) {
        content()
        Canvas(Modifier.size(48.dp).clickable(enabled = action != null,
            onClickLabel = if (voice) "语音录入" else "编辑鱼获手记") { action?.invoke() }) {
            val c = center-Offset(5.dp.toPx(),0f)
            val d = 8.dp.toPx()
            if (voice) {
                drawLine(deep,c-Offset(0f,.65f*d),c+Offset(0f,.14f*d),.78f*d,StrokeCap.Round)
                drawArc(deep,0f,180f,false,c-Offset(.75f*d,.65f*d),Size(1.5f*d,1.4f*d),
                    style = androidx.compose.ui.graphics.drawscope.Stroke(d*.17f))
                drawLine(deep,c+Offset(0f,d*.7f),c+Offset(0f,d*1.14f),.2f*d)
            } else drawLine(deep,c+Offset(-d,d),c+Offset(d,-d),.52f*d)
            val arrow = c+Offset(d*2.5f,0f)
            for (sign in listOf(-1,1)) drawLine(deep,arrow,arrow+Offset(-.5f*d,sign*.55f*d),.15f*d)
        }
    }
}
