package com.yujian.ai.ui.recognition.v3

import com.yujian.ai.ui.feedback.*
import com.yujian.ai.ui.recognition.result.ResultMetric
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.tween
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.IntrinsicSize
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.statusBars
import androidx.compose.ui.layout.AlignmentLine
import androidx.compose.ui.layout.layout
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.graphics.Shadow
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Text
import androidx.compose.material3.minimumInteractiveComponentSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.rememberCoroutineScope
import kotlinx.coroutines.launch
import androidx.compose.runtime.remember
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.nativeCanvas
import androidx.compose.ui.graphics.asAndroidBitmap
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.ime
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.ui.layout.SubcomposeLayout
import androidx.compose.ui.unit.Constraints
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.boundsInRoot
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.input.TextFieldValue
import androidx.compose.ui.text.TextRange
import kotlin.math.roundToInt

class ResultFaceState {
    val turn = Animatable(0f)
    var saveBounds: Rect? = null
    var bounds: Rect? = null
    var displayPlan: PhotoDisplayPlan? = null
    var busy by mutableStateOf(false)
        private set
    var targetBack by mutableStateOf(false)
        private set
    private var animationToken = 0L

    /** Target face for a tap/toggle: reverses the active target mid-flight instead of ignoring input. */
    fun toggleTarget(): Boolean = if (busy) !targetBack else turn.value < 0.5f

    companion object {
        const val FLIP_DURATION_MS = 890

        fun reverseDurationMs(currentTurn: Float, back: Boolean): Int {
            val target = if (back) 1f else 0f
            return (FLIP_DURATION_MS * kotlin.math.abs(target - currentTurn.coerceIn(0f, 1f)))
                .roundToInt()
                .coerceAtLeast(1)
        }
    }

    suspend fun show(back: Boolean) {
        val target = if (back) 1f else 0f
        if (busy && targetBack == back) return
        if (!busy && kotlin.math.abs(turn.value - target) < 1e-4f) return
        val token = ++animationToken
        targetBack = back
        busy = true
        val durationMs = reverseDurationMs(turn.value, back)
        try {
            turn.animateTo(target, tween(durationMs, easing = androidx.compose.animation.core.LinearEasing))
        } finally {
            if (animationToken == token) busy = false
        }
    }
}

data class ResultFields(
    val time: String,
    val galleryDefault: Boolean,
    val length: String = "",
    val weight: String = "",
    val place: String = "",
    val story: String = "",
    val alias: String = "",
    val error: String? = null,
    val savingHome: Boolean? = null,
    val fromGallery: Boolean = galleryDefault,
    val heightOverWidth: Float = 1f,
    val protectedBoundsNorm: Rect? = null,
    val protectedSource: ProtectedEnvelopeSource = ProtectedEnvelopeSource.NONE,
    val uprightWidthPx: Int = 1000,
    val uprightHeightPx: Int = (1000f * (heightOverWidth.takeIf { it.isFinite() && it > 0.05f } ?: 1f)).roundToInt().coerceAtLeast(1),
    val photoIdentity: String = "result",
    val photoVersion: Long = 0L,
    val exifOrientation: Int = 1,
    val protectedSubject: ProtectedSubjectGeometry? = null,
    val timeRevision: Int = 0,
    val immersive: Boolean = false,
    val approved: PhotoDisplayPlan? = null,
    val mainBox: Rect? = null,
    val additional: Rect? = null,
    val metricDraft: String = photoIdentity,
    val metricError: ResultMetric? = null,
    val metricRequest: Int = 0,
    val titleInk: ResultInkGeometry? = null,
)

data class ResultEdits(
    val back: () -> Unit, val species: () -> Unit, val place: () -> Unit, val date: () -> Unit,
    val length: (String) -> Unit, val weight: (String) -> Unit, val story: (String) -> Unit,
    val voice: () -> Unit, val save: (Boolean) -> Unit, val error: (() -> Unit)?,
    val storyOverflow: () -> Unit = {},
)

/** Shared copy & source-visibility rules for Result and Detail info sections (R24 §02). */
object ResultSurfaceInfoPolicy {
    const val LABEL_LENGTH = "长度"
    const val LABEL_WEIGHT = "重量"
    const val LABEL_LOCATION = "地点"
    const val LABEL_TIME = "钓获时间"
    const val PLACEHOLDER_EMPTY = "待补充"

    fun locationDisplay(raw: String?): String = raw?.trim().orEmpty().ifEmpty { PLACEHOLDER_EMPTY }

    fun showsResultTimeField(fromGallery: Boolean): Boolean = fromGallery

    fun resultTimeLabel(): String = LABEL_TIME
}

fun savePressScale(ms: Float): Float = 1f - .04f * kotlin.math.sin(Math.PI.toFloat() * (ms / 100).coerceIn(0f, 1f))

@Composable
fun Modifier.savePress(accepted: Boolean): Modifier {
    val pulse = remember { Animatable(100f) }
    val pressScope = rememberCoroutineScope()
    LaunchedEffect(accepted) {
        if (accepted) pressScope.launch {
            pulse.snapTo(0f)
            pulse.animateTo(100f, tween(100, easing = androidx.compose.animation.core.LinearEasing))
        }
    }
    return graphicsLayer { scaleX = savePressScale(pulse.value); scaleY = scaleX }
}

fun captureDisplayTime(epoch: Long) = SimpleDateFormat("yyyy-MM-dd HH:mm", Locale.CHINA).format(Date(epoch))

// Child recomposition can precede the parent's echo of an IME edit.
// Only an actual change of the parent text may replace local selection/composition.
@Composable
private fun rememberResultStory(fields: ResultFields): androidx.compose.runtime.MutableState<TextFieldValue> {
    val editor = rememberSaveable(fields.photoIdentity, fields.photoVersion, stateSaver = TextFieldValue.Saver) {
        mutableStateOf(TextFieldValue(fields.story))
    }
    var parentText by rememberSaveable(fields.photoIdentity, fields.photoVersion) {
        mutableStateOf(fields.story)
    }
    if (parentText != fields.story) {
        parentText = fields.story
        if (editor.value.text != fields.story) {
            editor.value = TextFieldValue(fields.story, TextRange(fields.story.length))
        }
    }
    return editor
}

/**
 * Responsive Aqua Glass Result surface measured identically before H and after O.
 * All rows flow dynamically beneath the variable-height Hero so keyboard, long text,
 * narrow/short screens, and expanded portrait photos never overlap buttons or errors.
 */
@OptIn(ExperimentalFoundationApi::class)
@Composable
fun ResultSurface(
    fields: ResultFields,
    actions: ResultEdits?,
    h: Float,
    errorLabel: String? = null,
    verifyOnly: Boolean = false,
    selection: PickClock? = null,
    fixedPhoto: Boolean = false,
    pending: (@Composable () -> Unit)? = null,
    pendingBack: (() -> Unit)? = null,
    hero: (@Composable (Modifier) -> Unit)? = null,
    name: (@Composable (Modifier) -> Unit)? = null,
    onHeroPlanResolved: ((PhotoDisplayPlan) -> Unit)? = null,
    locationPrompt: (@Composable () -> Unit)? = null,
    pond:PondSession?=null,
    visual: FlowR2VisualFrame? = null,
    onVisualField: ((FlowR2VisualField) -> Unit)? = null,
    speciesName: String = "",
    selectionTitle: (() -> androidx.compose.ui.layout.LayoutCoordinates?)? = null,
    frontPhoto: android.graphics.Bitmap? = null,
    frontOwner: ScanOwner? = null,
    frontMaster: RealmMaster? = null,
    showingRealm: Boolean = false,
    onHomeButton: ((Rect) -> Unit)? = null,
) {
    val ink = Color(0xFF064950)
    val labelInk = Color(0xFF375D61)
    val mutedInk = Color(0xFF54787C)
    val line = Color(0x24227877)
    val focus = LocalFocusManager.current
    val lengthFocus = remember { FocusRequester() }
    val weightFocus = remember { FocusRequester() }
    val scroll = rememberScrollState()
    var editor by remember(fields.photoIdentity, fields.metricDraft) { mutableStateOf<ResultEditor?>(null) }
    var anchor by remember { mutableStateOf(0) }
    fun edit(target: ResultEditor) {
        if (editor != target) anchor = scroll.value
        editor = target
    }
    val layout = remember(fields.photoIdentity, fields.photoVersion, visual?.epoch) { FlowR2VisualLayout() }
    val frame = visual?.takeIf { it.matches(fields, LocalDensity.current.density) }
    val readOnly = actions == null && pending == null && hero == null
    val interactive04 = fields.immersive && pending == null && !fixedPhoto && !readOnly
    // The pre-handoff form is measure-only for ink and shares the same field geometry.
    val style04 = interactive04 || (readOnly && fields.immersive)
    val enabled = actions != null && !verifyOnly && frame?.overlayOwnsInk != true
    @Composable
    fun Modifier.field(id: String, track: Pair<Float, Float>? = null) =
        visualField(id, h, track, layout, frame, onVisualField,
            if (id == "metrics") selectionTitle else null)
    val t = FishScanHandoffTrack

    BoxWithConstraints(Modifier.fillMaxSize()
        .then(if (fields.immersive && pending == null && !readOnly && !interactive04) Modifier.immersiveBasin() else Modifier)
        .onGloballyPositioned { layout.viewport = it }.field("viewport")
        .then(if (readOnly || frame?.overlayOwnsInk == true) Modifier.clearAndSetSemantics {} else Modifier)
    ) {
        val density = LocalDensity.current
        val u = (maxWidth.value / 420f).coerceIn(0.75f, 1.4f)
        val stableWidthPx = constraints.maxWidth.toFloat().coerceAtLeast(1f)
        val laneWidth = maxWidth
        val ime = WindowInsets.ime
        val navigation = WindowInsets.navigationBars
        val statusTop = WindowInsets.statusBars.getTop(density)
        val currentHeight = constraints.maxHeight
        val configuration = androidx.compose.ui.platform.LocalConfiguration.current
        var stable by remember(stableWidthPx, configuration.orientation, density.density) {
            mutableStateOf(currentHeight)
        }
        val imeBottom = ime.getBottom(density)
        LaunchedEffect(imeBottom == 0, currentHeight, scroll) {
            if (imeBottom == 0) {
                stable = currentHeight
                // A later keyboard opening (including on the same field) uses the new scroll anchor.
                androidx.compose.runtime.snapshotFlow { scroll.value }.collect { anchor = it }
            }
        }
        val stableHeight = if (imeBottom == 0) currentHeight else maxOf(stable, currentHeight)
        val nameWidth = maxWidth * (if (speciesName.codePointCount(0, speciesName.length) <= 2) .33f else .58f)
        val nameHeight = (maxWidth * .166f * density.fontScale.coerceIn(1f, 1.14f)).coerceIn(50.dp, 84.dp)
        val approved = remember(fields.immersive,fields.approved,fields.photoIdentity,fields.photoVersion,
            fields.uprightWidthPx, fields.uprightHeightPx,fields.exifOrientation,fields.protectedSubject,
            fields.mainBox,fields.additional,stableWidthPx,pending != null) {
            if (!fields.immersive || pending != null) null else {
                val request = PhotoDisplayRequest(fields.photoIdentity,fields.photoVersion,
                    fields.uprightWidthPx,fields.uprightHeightPx,fields.exifOrientation,
                    PhotoDisplayStage.RESULT_A,stableWidthPx,stableHeight.toFloat(),
                    protectedSubject = fields.protectedSubject ?: ProtectedSubjectGeometry())
                val prior = fields.approved?.takeIf { it.immersive != null && it.photoIdentity == fields.photoIdentity &&
                    it.photoVersion == fields.photoVersion && it.exifOrientation == fields.exifOrientation &&
                    it.uprightWidthPx == fields.uprightWidthPx && it.uprightHeightPx == fields.uprightHeightPx }
                prior?.takeIf { it.viewportWidthPx == stableWidthPx } ?:
                    (prior?.immersive ?: immersiveWindow(request,fields.mainBox,fields.additional)).project(request)
            }
        }
        val window = approved?.immersive
        val sheet = rememberWater04(approved.takeIf { interactive04 },frontOwner,frontPhoto,
            if (showingRealm) null else frontMaster,stableHeight, realm = showingRealm, warmRealm = frontMaster != null)
        val unit04 = laneWidth/393
        val measureHolder = remember { object { var latestPlan: PhotoDisplayPlan? = null } }
        var lastReportedPlanId by remember { mutableStateOf<String?>(null) }

        fun Modifier.tap(onClickLabel: String? = null, action: () -> Unit) =
            if (enabled) clickable(role = Role.Button, onClickLabel = onClickLabel, onClick = action) else this

        fun Modifier.track(window: Pair<Float, Float>, row: Int = -1) =
            if (selection != null && row >= 0) rfRow(selection,row) else graphicsLayer {
            alpha = FishScanHandoffTrack.ease(window, h)
            if (window != FishScanHandoffTrack.header && window != FishScanHandoffTrack.flip) {
                translationY = (26 * u).dp.toPx() * (1f - R13.ease(230f, 428f, h))
            }
        }

        Column(
            modifier = Modifier
                .fillMaxSize()
                .clipToBounds()
                .verticalScroll(scroll, enabled = frame?.overlayOwnsInk != true && (actions != null || pending != null)),
        ) {
            SubcomposeLayout(modifier = Modifier.fillMaxWidth().onGloballyPositioned {
                val plan=measureHolder.latestPlan
                if(plan!=null && plan.planId!=lastReportedPlanId) {
                    lastReportedPlanId=plan.planId
                    onHeroPlanResolved?.invoke(plan)
                    if (com.yujian.ai.recognition.ui.BuildConfig.DEBUG && plan.immersive != null) {
                        val o = plan.immersive
                        android.util.Log.d("B1","measure=$readOnly id=${plan.planId} ${o.level} ${o.width}x${o.height} p=${o.p} s=${o.s} x=${o.x} y=${o.y} main=${o.primary} extra=${o.extra} draw=${plan.imageDrawRect} source=${plan.protectedSubjectGeometry.source}")
                    }
                }
            }) { subConstraints ->
                val formConstraints = subConstraints.copy(
                    minWidth = subConstraints.maxWidth,
                    minHeight = 0,
                    maxHeight = Constraints.Infinity,
                )
                val formPlaceables = subcompose("form") {
                if (pending != null) {
                    Column(Modifier.fillMaxWidth().navigationBarsPadding().rfOutgoing(selection,false)) { pending() }
                } else if (window != null) {
                    ResultForm04(Modifier.fillMaxWidth().field("form").navigationBarsPadding(),
                        style04,stableHeight-navigation.getBottom(density),window.formTop) {
                        Column(Modifier.fillMaxWidth()) {
                        ImmersiveFacts(fields,actions.takeIf { enabled },
                            onFocus = { edit(ResultEditor.METRICS) },
                            metricModifier = Modifier.editorBounds(ResultEditor.METRICS)
                                .track(t.metrics,2).field("metrics",t.metrics),
                            factModifier = Modifier.track(t.location,3),
                            placeModifier = Modifier.field("place",t.location),
                            timeModifier = Modifier.field("time",t.location), result04 = style04)
                        if (locationPrompt != null) locationPrompt()
                        var noteActive by remember { mutableStateOf(false) }
                        GlassNote(Modifier.padding(horizontal = if (style04) unit04*14 else laneWidth*.05f)
                            .editorBounds(ResultEditor.NOTE).track(t.note,5).field("note",t.note),
                            if (enabled) actions?.voice else null,true,result04 = style04) {
                            var story by rememberResultStory(fields)
                            BasicTextField(story,{ proposed ->
                                val accepted = limitStoryEdit(story,proposed)
                                if (accepted.text != proposed.text) actions?.storyOverflow?.invoke()
                                if (accepted.text != story.text) actions?.story?.invoke(accepted.text)
                                story = accepted
                            },Modifier.weight(1f).testTag("result-story").onFocusChanged {
                                noteActive = it.isFocused
                                if (noteActive) edit(ResultEditor.NOTE)
                            }.padding(vertical = 10.dp),enabled = enabled,
                                minLines = if (noteActive) 3 else 1,maxLines = if (noteActive) 5 else 1,
                                textStyle = TextStyle(color = ink,fontSize = 15.sp,lineHeight = 21.sp),
                                decorationBox = { input ->
                                    Box {
                                        if (story.text.isEmpty()) Text("记录这次鱼获的难忘时刻…",color = mutedInk,fontSize = 14.sp,maxLines = 1)
                                        input()
                                    }
                                })
                        }
                        // Metric feedback lives in the row's IME anchor and uses the flexible gap.
                        val metricFeedback = fields.metricError != null && fields.error != null
                        RfBar(fields.error.takeUnless { metricFeedback },errorLabel,actions?.error)
                        }
                        Column(Modifier.fillMaxWidth()) {
                        val metricFeedback = fields.metricError != null && fields.error != null
                        val gap = with(density) { stableHeight.toDp() } - laneWidth*(window.formTop/393f) -
                            (76*laneWidth.value/393f).dp - 48.dp - 48.dp - 114.dp
                        val spacing = gap.coerceIn(12.dp,82.dp)
                        if (!style04) Spacer(Modifier.height(if (metricFeedback) (spacing - 24.dp).coerceAtLeast(0.dp) else spacing))
                        Row(Modifier.padding(horizontal = if (style04) unit04*14 else laneWidth*.05f).fillMaxWidth().track(t.buttons,6),
                            horizontalArrangement = Arrangement.spacedBy(if (style04) unit04*9 else 10.dp)) {
                            if (!verifyOnly) for (home in listOf(false,true)) {
                                val saving = fields.savingHome == home
                                val text = if (saving) rfTitle(6) else if (home) "保存鱼获" else "保存并补充"
                                val shape = RoundedCornerShape(32.dp)
                                Box(Modifier.weight(1f).heightIn(min = if (style04) maxOf(48.dp,unit04*57) else 56.dp)
                                    .field(if (home) "save" else "save-more",t.buttons)
                                    .onGloballyPositioned { if(home) onHomeButton?.invoke(it.boundsInRoot()) }
                                    .savePress(saving).clip(shape)
                                    .then(if (style04) Modifier.resultButton04(home) else Modifier.background(if (home) Color(0xffffe595) else Color(0x55ffffff)))
                                    .border(1.dp,Color.White,shape).tap(text) { focus.clearFocus();actions?.save?.invoke(home) }
                                    .testTag(if (home) "result-save-home" else "result-save-more"),
                                    contentAlignment = Alignment.Center) {
                                    Text(text,color = ink,fontSize = if (style04) (20*unit04.value).sp else 18.sp,fontWeight = FontWeight.Bold)
                                }
                            }
                        }
                        Spacer(Modifier.height(if (style04) 6.dp else 14.dp))
                        }
                    }
                } else
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .field("form")
                            .drawBehind {
                                drawRect(Brush.verticalGradient(listOf(Color.Transparent, Color(0x38D6FCF7), Color(0x12CFFFF7))),
                                    alpha = FishScanHandoffTrack.ease(t.location, h))
                            }
                            .padding(horizontal = 24.dp)
                            .navigationBarsPadding(),
                    ) {
                        Spacer(Modifier.height(6.dp))

                        // Species ink/text title + species selector trigger.
                        Row(
                            modifier = Modifier.fillMaxWidth().heightIn(min = 52.dp),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Box(
                                modifier = Modifier.weight(1f).heightIn(min = 44.dp),
                                contentAlignment = Alignment.CenterStart,
                            ) {
                                val slot = Modifier.widthIn(max = nameWidth).height(nameHeight)
                                    .onGloballyPositioned { layout.title = it }
                                    .field("title")
                                name?.invoke(if (frame?.overlayOwnsInk == true) slot.drawWithContent { } else slot)
                            }
                            Box(
                                modifier = Modifier
                                    .minimumInteractiveComponentSize()
                                    .heightIn(min = 48.dp)
                                    .track(t.edit, 0).field("edit", t.edit)
                                    .clip(RoundedCornerShape(12.dp))
                                    .tap("修改鱼种") { actions?.species?.invoke() }
                                    .padding(horizontal = 8.dp),
                                contentAlignment = Alignment.CenterEnd,
                            ) {
                                Text(
                                    text = "修改鱼种",
                                    modifier = Modifier.drawBehind {
                                        val x = 8.dp.toPx()
                                        val y = size.height / 2
                                        val r = 5.dp.toPx()
                                        val stroke = 1.5.dp.toPx()
                                        drawLine(ink, Offset(x-r, y+r), Offset(x+r, y-r), stroke * 2)
                                        drawLine(ink, Offset(x-r-stroke, y+r+stroke), Offset(x+r, y+r+stroke), stroke)
                                    }.padding(start = 20.dp),
                                    color = ink,
                                    fontSize = 14.sp,
                                    fontWeight = FontWeight.SemiBold,
                                    maxLines = 1,
                                )
                            }
                        }

                        if (fields.alias.isNotBlank()) {
                            Text(
                                text = fields.alias,
                                modifier = Modifier.fillMaxWidth().track(t.edit, 0).field("alias", t.edit).padding(bottom = 8.dp),
                                color = labelInk,
                                fontSize = 12.sp,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                            )
                        } else {
                            Spacer(Modifier.height(4.dp))
                        }

                        // Equal 2-column metrics row (length | weight) with hairline center divider.
                        Row(
                            modifier = Modifier.fillMaxWidth().height(IntrinsicSize.Min)
                                .editorBounds(ResultEditor.METRICS)
                                .track(t.metrics, 2).field("metrics", t.metrics)
                                .drawBehind {
                                    drawLine(line, Offset(0f, size.height - .5.dp.toPx()),
                                        Offset(size.width, size.height - .5.dp.toPx()), 1.dp.toPx())
                                }.padding(bottom = 1.dp),
                            // Align the labels at the bottom of the shared intrinsic row.
                            // The two baseline groups can differ with a placeholder or large text.
                            verticalAlignment = Alignment.Bottom,
                        ) {
                            @Composable
                            fun metricCell(first: Boolean, modifier: Modifier) {
                                val value = if (first) fields.length else fields.weight
                                var textState by rememberSaveable(stateSaver = TextFieldValue.Saver) {
                                    mutableStateOf(TextFieldValue(value))
                                }
                                // External reset/restore only. When the parent echoes the text we just
                                // emitted, keep selection and IME composition untouched.
                                if (textState.text != value) {
                                    textState = textState.copy(
                                        text = value,
                                        selection = TextRange(value.length),
                                    )
                                }
                                val displayedValue = textState.text
                                val request = if (first) lengthFocus else weightFocus
                                val title = if (first) "长度" else "重量"
                                val failed = fields.metricError == (if (first) ResultMetric.LENGTH else ResultMetric.WEIGHT)
                                LaunchedEffect(failed, enabled, fields.metricRequest) {
                                    if (failed && enabled) request.requestFocus()
                                }
                                val lanePx = (stableWidthPx - 49 * density.density) / 2 - 16 * density.density
                                val measure = androidx.compose.ui.text.rememberTextMeasurer()
                                val unit = if (first) "cm" else "kg"
                                val nominal = when {
                                    displayedValue.length > 6 -> 19f
                                    displayedValue.length > 4 -> 25f
                                    else -> 32f
                                }
                                val base = TextStyle(
                                    color = if (failed) Color(0xFF9B3124) else ink,
                                    fontWeight = FontWeight.Bold,
                                )
                                fun width(text: String, style: TextStyle) =
                                    measure.measure(text, style, softWrap = false).size.width.toFloat()
                                val unitSize = 14f * FlowR2VisualClearance.fit(
                                    lanePx / 3, width(unit, TextStyle(fontSize = 14.sp)))
                                val room = (lanePx - width(unit, TextStyle(fontSize = unitSize.sp)) - 6 * density.density).coerceAtLeast(1f)
                                fun fitted(text: String, sp: Float) =
                                    (sp * FlowR2VisualClearance.fit(room, width(text, base.copy(fontSize = sp.sp)))).sp
                                val style = base.copy(fontSize = fitted(displayedValue, nominal))
                                val placeholderSize = fitted(ResultSurfaceInfoPolicy.PLACEHOLDER_EMPTY, 18f)
                                val numberWidth = if (displayedValue.isEmpty())
                                    width(ResultSurfaceInfoPolicy.PLACEHOLDER_EMPTY, base.copy(fontSize = placeholderSize))
                                else width(displayedValue, style)
                                val inputWidth = with(density) { (numberWidth + 4.dp.toPx()).coerceAtMost(room).toDp() }
                                // Both cells share a line box even when only one placeholder is
                                // visible. Use the real scaled typeface instead of a fixed dp height.
                                val lineHeight = with(density) {
                                    measure.measure("88", base.copy(fontSize = 32.sp), softWrap = false)
                                        .size.height.toDp().coerceAtLeast(48.dp)
                                }
                                Column(
                                    modifier = modifier
                                        .fillMaxHeight()
                                        .heightIn(min = 72.dp)
                                        .clip(RoundedCornerShape(10.dp))
                                        .tap("输入鱼体$title") { request.requestFocus() }
                                        .padding(vertical = 8.dp),
                                    verticalArrangement = Arrangement.spacedBy(2.dp, Alignment.Bottom),
                                ) {
                                    Row(
                                        modifier = Modifier.fillMaxWidth().heightIn(min = lineHeight),
                                        verticalAlignment = Alignment.Bottom,
                                    ) {
                                        BasicTextField(
                                            value = textState,
                                            onValueChange = { updated ->
                                                textState = updated
                                                if (updated.text != value) {
                                                    if (first) actions?.length?.invoke(updated.text)
                                                    else actions?.weight?.invoke(updated.text)
                                                }
                                            },
                                            modifier = Modifier
                                                .width(inputWidth).alignByBaseline()
                                                .focusRequester(request)
                                                .onFocusChanged { if (it.isFocused) edit(ResultEditor.METRICS) }
                                                .testTag(if (first) "result-length" else "result-weight"),
                                            enabled = enabled,
                                            singleLine = true,
                                            textStyle = style,
                                            keyboardOptions = KeyboardOptions(
                                                keyboardType = KeyboardType.Decimal,
                                                imeAction = if (first) ImeAction.Next else ImeAction.Done,
                                            ),
                                            keyboardActions = KeyboardActions(
                                                onNext = { weightFocus.requestFocus() },
                                                onDone = { focus.clearFocus() },
                                            ),
                                            decorationBox = { input ->
                                                Box(contentAlignment = Alignment.CenterStart) {
                                                    if (displayedValue.isEmpty()) {
                                                        Text(
                                                            text = ResultSurfaceInfoPolicy.PLACEHOLDER_EMPTY,
                                                            style = style.copy(color = mutedInk, fontSize = placeholderSize),
                                                            maxLines = 1,
                                                        )
                                                    }
                                                    input()
                                                }
                                            },
                                        )
                                        Text(
                                            text = unit,
                                            color = labelInk,
                                            fontSize = unitSize.sp,
                                            modifier = Modifier.alignByBaseline().padding(start = 4.dp),
                                        )
                                    }
                                    Text(
                                        text = if (first) ResultSurfaceInfoPolicy.LABEL_LENGTH else ResultSurfaceInfoPolicy.LABEL_WEIGHT,
                                        color = labelInk,
                                        fontSize = 12.sp,
                                        maxLines = 1,
                                    )
                                }
                            }

                            metricCell(true, Modifier.weight(1f).padding(end = 12.dp))
                            Box(Modifier.width(1.dp).fillMaxHeight().padding(vertical = 10.dp).background(line))
                            metricCell(false, Modifier.weight(1f).padding(start = 12.dp))
                        }

                        // R25.2-02: unified info grammar — value on top, label below (matching length/weight).
                        val hasPlace = fields.place.isNotBlank()
                        val locationValue = ResultGeometry.placeLabel(fields.place)
                        val showTime = ResultSurfaceInfoPolicy.showsResultTimeField(fields.fromGallery)
                        Row(
                            modifier = Modifier.fillMaxWidth().height(IntrinsicSize.Min).track(t.location, 3),
                            verticalAlignment = Alignment.Top,
                        ) {
                            Column(
                                modifier = Modifier
                                    .weight(1f)
                                    .then(if (showTime) Modifier.padding(end = 12.dp) else Modifier)
                                    .minimumInteractiveComponentSize()
                                    .heightIn(min = 56.dp)
                                    .clip(RoundedCornerShape(8.dp))
                                    .tap("编辑钓获地点") { actions?.place?.invoke() }
                                    .padding(vertical = 10.dp)
                                    .testTag("result-location"),
                                verticalArrangement = Arrangement.spacedBy(3.dp),
                            ) {
                                Text(
                                    modifier = Modifier.field("place", t.location),
                                    text = locationValue,
                                    color = if (hasPlace) ink else mutedInk,
                                    fontSize = 14.sp,
                                    fontWeight = if (hasPlace) FontWeight.SemiBold else FontWeight.Medium,
                                    minLines = 2, maxLines = 2,
                                    overflow = TextOverflow.Ellipsis,
                                )
                                Text(
                                    modifier = Modifier.field("place-label", t.location),
                                    text = ResultSurfaceInfoPolicy.LABEL_LOCATION,
                                    color = labelInk,
                                    fontSize = 12.sp,
                                    maxLines = 1,
                                )
                            }

                            if (showTime) {
                                Box(Modifier.width(1.dp).fillMaxHeight().padding(vertical = 10.dp).background(line))
                                val refill = remember { Animatable(1f) }
                                LaunchedEffect(fields.timeRevision) {
                                    if (fields.timeRevision > 0 && android.animation.ValueAnimator.areAnimatorsEnabled()) {
                                        refill.snapTo(0f)
                                        refill.animateTo(1f, tween(1500))
                                    }
                                }
                                Column(
                                    modifier = Modifier
                                        .weight(1f)
                                        .padding(start = 12.dp)
                                        .minimumInteractiveComponentSize()
                                        .heightIn(min = 56.dp)
                                        .clip(RoundedCornerShape(8.dp))
                                        .drawBehind {
                                            val t = refill.value
                                            val glow = if (t < .25f) t * 4f else (1f - t) / .75f
                                            if (glow > 0f) drawRect(Color(0xffffe597).copy(alpha = .44f * glow))
                                        }
                                        .tap("编辑钓获时间") { actions?.date?.invoke() }
                                        .padding(vertical = 10.dp)
                                        .testTag("result-time"),
                                    verticalArrangement = Arrangement.spacedBy(3.dp),
                                ) {
                                    Text(
                                        modifier = Modifier.field("time", t.location).graphicsLayer {
                                            val reveal = ((refill.value * 1500 - 170) / 260).coerceIn(0f, 1f)
                                            alpha = .25f + .75f * reveal
                                            translationY = 5.dp.toPx() * (1 - reveal)
                                        },
                                text = fields.time,
                                        color = ink,
                                        fontSize = 14.sp,
                                        fontWeight = FontWeight.SemiBold,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis,
                                    )
                                    Text(
                                        modifier = Modifier.field("time-label", t.location),
                                text = ResultSurfaceInfoPolicy.resultTimeLabel(),
                                        color = labelInk,
                                        fontSize = 12.sp,
                                        maxLines = 1,
                                    )
                                }
                            }
                        }

                        Box(Modifier.fillMaxWidth().height(1.dp).track(t.location, 3).background(line))
                        if (locationPrompt != null) Box(Modifier.fillMaxWidth().track(t.location, 3)) {
                            locationPrompt()
                        }

                        // Story note section.
                        Row(
                            modifier = Modifier.fillMaxWidth().padding(top = 6.dp).track(t.note, 4).field("note-heading", t.note),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Text(
                                text = "鱼获手记",
                                modifier = Modifier.weight(1f).drawBehind {
                                    drawLine(Color(0xD5C9994D), Offset(0f, size.height),
                                        Offset(minOf(size.width, 50.dp.toPx()), size.height), 1.5.dp.toPx())
                                }.padding(bottom = 3.dp),
                                color = ink,
                                fontSize = 17.sp,
                                fontWeight = FontWeight.SemiBold,
                            )
                            Box(
                                modifier = Modifier
                                    .minimumInteractiveComponentSize()
                                    .heightIn(min = 48.dp)
                                    .clip(RoundedCornerShape(10.dp))
                                    .tap("语音录入") { actions?.voice?.invoke() }
                                    .padding(horizontal = 6.dp),
                                contentAlignment = Alignment.CenterEnd,
                            ) {
                                Text("语音录入  ›", color = labelInk, fontSize = 13.sp, maxLines = 1)
                            }
                        }

                        Box(
                            modifier = Modifier
                                .fillMaxWidth()
                                .editorBounds(ResultEditor.NOTE)
                                // Keep the four-line form reservation when only a smaller editor fits.
                                .heightIn(min = maxOf(84.dp, with(density) { 20.sp.toDp() * 4 + 24.dp }))
                                .track(t.note, 5).field("note", t.note)
                                .background(Color(0x66FFFFFF), RoundedCornerShape(14.dp))
                                .border(1.dp, Color(0xAFFFFFFF), RoundedCornerShape(14.dp))
                                .padding(horizontal = 12.dp, vertical = 12.dp),
                            contentAlignment = Alignment.TopStart,
                        ) {
                            var storyEdit by rememberResultStory(fields)
                            BasicTextField(
                                value = storyEdit,
                                onValueChange = { proposed ->
                                    val accepted = limitStoryEdit(storyEdit, proposed)
                                    if (accepted.text != proposed.text) actions?.storyOverflow?.invoke()
                                    val changed = accepted.text != storyEdit.text
                                    storyEdit = accepted
                                    if (changed) actions?.story?.invoke(accepted.text)
                                },
                                modifier = Modifier.fillMaxWidth().testTag("result-story")
                                    .layout { measurable, bounds ->
                                        val visible = currentHeight - ResultGeometry.overlap(
                                            stableHeight, currentHeight, ime.getBottom(this))
                                        val cap = ResultGeometry.noteViewport(visible, statusTop, 8.dp.roundToPx(), 12.dp.roundToPx())
                                        val field = measurable.measure(bounds.copy(
                                            maxHeight = cap.coerceIn(bounds.minHeight, bounds.maxHeight)))
                                        layout(field.width, field.height) { field.place(0, 0) }
                                    }
                                    .onFocusChanged { if (it.isFocused) edit(ResultEditor.NOTE) },
                                enabled = enabled,
                                minLines = 4,
                                textStyle = TextStyle(color = ink, fontSize = 14.sp, lineHeight = 20.sp),
                                maxLines = 4,
                                decorationBox = { input ->
                                    if (fields.story.isEmpty()) {
                                        Text(
                                            text = "记录这次鱼获的难忘时刻…",
                                            color = ink.copy(alpha = 0.53f),
                                            fontSize = 14.sp,
                                        )
                                    }
                                    input()
                                },
                            )
                        }

                        // Inline error flows naturally above the save buttons (never overlaps story or buttons).
                        RfBar(fields.error, errorLabel, actions?.error)
                        Spacer(Modifier.height(16.dp))

                        // Dual save actions flow dynamically at the bottom.
                        Row(
                            modifier = Modifier.fillMaxWidth().padding(bottom = 20.dp).track(t.buttons, 6),
                            horizontalArrangement = Arrangement.spacedBy(10.dp),
                        ) {
                            if (!verifyOnly) for (home in listOf(false, true)) {
                                val shape = RoundedCornerShape(28.dp)
                                val isSaving = fields.savingHome == home
                                val label = when {
                                    isSaving -> rfTitle(6)
                                    home -> "保存鱼获"
                                    else -> "保存并补充"
                                }
                                Box(
                                    modifier = Modifier
                                        .weight(1f)
                                        .heightIn(min = 54.dp)
                                        .field(if (home) "save" else "save-more", t.buttons)
                                    .onGloballyPositioned { if(home) onHomeButton?.invoke(it.boundsInRoot()) }
                                        .savePress(isSaving)
                                        .clip(shape)
                                        .background(if (home) Color(0xF7FFECBD) else Color(0xACE6FFFF))
                                        .border(1.dp, Color(0xDCFFFFFF), shape)
                                        .tap(label) {
                                            focus.clearFocus()
                                            actions?.save?.invoke(home)
                                        }
                                        .testTag(if (home) "result-save-home" else "result-save-more"),
                                    contentAlignment = Alignment.Center,
                                ) {
                                    Text(
                                        text = label,
                                        color = ink,
                                        fontSize = 16.sp,
                                        fontWeight = FontWeight.Bold,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis,
                                    )
                                }
                            }
                        }
                    }
                }.map { it.measure(formConstraints) }

                val measuredFormHeightPx = formPlaceables.maxOfOrNull { it.height } ?: 0
                val minHeroPx = ResultFormBudgetSpec.MIN_HERO_HEIGHT_DP * density.density
                val maxHeroPx = ResultGeometry.heroLimit(stableHeight.toFloat(), measuredFormHeightPx, minHeroPx, fixedPhoto)
                val subject = fields.protectedSubject ?: ProtectedSubjectGeometry(
                    normalizedEnvelope = fields.protectedBoundsNorm,
                    source = fields.protectedSource,
                )
                val heroPlan = approved ?: PhotoDisplayPlanner.solve(
                    PhotoDisplayRequest(
                        photoIdentity = fields.photoIdentity,
                        photoVersion = fields.photoVersion,
                        uprightWidthPx = fields.uprightWidthPx,
                        uprightHeightPx = fields.uprightHeightPx,
                        exifOrientation = fields.exifOrientation,
                        stage = PhotoDisplayStage.RESULT_A,
                        availableWidthPx = subConstraints.maxWidth.toFloat().coerceAtLeast(1f),
                        maxAvailableHeightPx = maxHeroPx,
                        minHeroHeightPx = if (fixedPhoto) maxHeroPx else minHeroPx,
                        protectedSubject = subject,
                        resultHeaderPx = statusTop + 56.dp.toPx(),
                    ),
                )
                measureHolder.latestPlan = heroPlan
                val heroHeightPx = heroPlan.heroRect.height.roundToInt().coerceAtLeast(1)
                val heroPlaceables = subcompose("hero") {
                    CompositionLocalProvider(LocalPhotoDisplayPlan provides heroPlan) {
                        Box(
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(with(density) { heroHeightPx.toDp() }).field("hero"),
                        ) {
                            hero?.invoke(Modifier.fillMaxSize())

                            if(pond?.presenting!=true && !style04) ResultHeader(fixedPhoto,
                                if(fixedPhoto) (149 * stableWidthPx/density.density/393f).dp else (136*u).dp,
                                Modifier.track(t.header), if (frame?.overlayOwnsInk == true) null else pendingBack ?: actions?.back)
                        }
                    }
                }.map { it.measure(Constraints.fixed(subConstraints.maxWidth, heroHeightPx)) }

                val formY = window?.let { (it.formTop*stableWidthPx/393f).roundToInt() } ?: heroHeightPx
                val water = sheet?.let { optical ->
                    subcompose("water04") {
                        Box(Modifier.fillMaxSize().drawWithContent {
                            optical.draw(drawContext.canvas.nativeCanvas)
                            if (com.yujian.ai.recognition.ui.BuildConfig.DEBUG)
                                android.util.Log.d("Result04","stable plan=${approved?.planId} mask=${optical.precise} t=${android.os.SystemClock.uptimeMillis()}")
                        })
                    }.single().measure(Constraints.fixed(subConstraints.maxWidth,stableHeight))
                }
                val headings = if (window == null) emptyList() else subcompose("heading") {
                    val layer = Modifier.fillMaxSize().graphicsLayer { alpha = FishScanHandoffTrack.ease(t.edit,h) }
                    ImmersiveHeading(window,speciesName,
                        if (style04) layer else layer.immersiveWater(window, pond),
                        if (enabled) actions?.species else null, result04 = style04, titleInk = fields.titleInk,
                        departingBack = showingRealm && !readOnly) { modifier ->
                        val slot = modifier.onGloballyPositioned { layout.title = it }.field("title")
                        name?.invoke(if (frame?.overlayOwnsInk == true) slot.drawWithContent {} else slot)
                    }
                }.map { it.measure(Constraints.fixed(subConstraints.maxWidth,formY)) }
                val totalHeightPx = formY + measuredFormHeightPx
                // Read insets in measure, in the same frame as the keyboard. The system can
                // resize the window or overlay it. Navigation padding is already in the form.
                val overlap = ResultGeometry.overlap(stableHeight, currentHeight, ime.getBottom(this))
                val target = editor
                val form = formPlaceables.firstOrNull()
                val editingMetrics = interactive04 && target == ResultEditor.METRICS
                val lift = if (ime.getBottom(this) > 0 && target != null && form != null &&
                    form[target.top] != AlignmentLine.Unspecified && form[target.bottom] != AlignmentLine.Unspecified
                ) ResultGeometry.lift(
                    formY + form[target.top] - anchor,
                    formY - anchor + if (editingMetrics) ResultGeometry.metricBottom(
                        form[target.bottom], fields.metricError != null && fields.error != null,
                        24.dp.roundToPx(),
                    ) else form[target.bottom],
                    currentHeight - overlap, statusTop, 8.dp.roundToPx(),
                ) else 0
                if (com.yujian.ai.recognition.ui.BuildConfig.DEBUG && window != null && target == ResultEditor.METRICS &&
                    android.util.Log.isLoggable("MetricEdit", android.util.Log.DEBUG)) {
                    android.util.Log.d("ResultMetrics", "height=$currentHeight ime=$imeBottom nav=${navigation.getBottom(this)} " +
                        "scroll=${scroll.value} anchor=$anchor lift=$lift formY=$formY total=$totalHeightPx")
                }
                val extra = (overlap - navigation.getBottom(this)).coerceAtLeast(0)
                // Keep the photo and the crest stationary. A lifted editor needs a legible
                // backdrop of its own, including the extra row used for validation feedback.
                val raised = if (interactive04 && lift > 0 && form != null) {
                    val fade = 36.dp.roundToPx()
                    subcompose("raisedForm04") {
                        Box(Modifier.fillMaxSize().background(Brush.verticalGradient(
                            listOf(Color.Transparent, Color(0xf4b5f4f1), Color(0xffcdfaf7)),
                            endY = fade * 2f)))
                    }.single().measure(Constraints.fixed(subConstraints.maxWidth,form.height + fade))
                } else null
                layout(subConstraints.maxWidth, (totalHeightPx + extra - lift).coerceAtLeast(0)) {
                    val photoY = if (interactive04) 0 else -lift
                    heroPlaceables.forEach { it.placeRelative(0, photoY) }
                    water?.placeRelative(0,0)
                    raised?.placeRelative(0, formY - lift - 36.dp.roundToPx())
                    if (raised == null) {
                        headings.forEach { it.placeRelative(0, photoY) }
                    } else if (editingMetrics && window != null) {
                        // The raised backdrop must not replace the species title. Move only
                        // the heading and editor, leaving the photo and water registered.
                        val a = window.anchors
                        val top = ((a.title - a.size / 2) * stableWidthPx / 393f).roundToInt()
                        val y = ResultGeometry.headingOffset(lift, top - anchor, statusTop + 56.dp.roundToPx())
                        headings.forEach { it.placeRelative(0, y) }
                    }
                    formPlaceables.forEach { it.placeRelative(0, formY - lift) }
                }
            }
        }

    }
}



/** A single fit for the reveal endpoint and the drawing that replaces it. Keep bitmap padding. */
fun resultInkWidth(aspect: Float, slotWidth: Float, slotHeight: Float): Float =
    if (aspect.isFinite() && aspect > 0f && slotWidth > 0 && slotHeight > 0)
        minOf(slotWidth, slotHeight * aspect) else 0f

@Composable
fun ResultInkTitle(text: String, ink: androidx.compose.ui.graphics.ImageBitmap?, modifier: Modifier, geometry: ResultInkGeometry? = null, white: Boolean = false, onInkDraw: (() -> Unit)?=null) {
    val bitmap = remember(ink) { ink?.let { runCatching { it.asAndroidBitmap() }.getOrNull() } }
    BoxWithConstraints(modifier.fillMaxWidth(), contentAlignment = Alignment.CenterStart) {
        if (bitmap != null && !bitmap.isRecycled) {
            val paint = remember(white) { android.graphics.Paint(android.graphics.Paint.FILTER_BITMAP_FLAG).apply {
                if (white) colorFilter = android.graphics.PorterDuffColorFilter(android.graphics.Color.WHITE,android.graphics.PorterDuff.Mode.SRC_IN)
            } }
            androidx.compose.foundation.Canvas(Modifier.fillMaxSize().semantics { contentDescription = text }) {
                val spec = geometry ?: ResultInkGeometry(bitmap.width, bitmap.height, Rect.Zero, 0f)
                val dst = spec.destination(Rect(Offset.Zero, size))
                if (!bitmap.isRecycled) {
                    drawContext.canvas.nativeCanvas.drawBitmap(
                        bitmap, null, android.graphics.RectF(dst.left, dst.top, dst.right, dst.bottom), paint,
                    )
                    if(!dst.isEmpty) onInkDraw?.invoke()

                }
            }
        } else {
            InkSpeciesTitle(
                text = text, height = maxHeight, maxWidthDp = maxWidth.value,
                topColor = if (white) Color.White else Color(0xff082e3b),
                bottomColor = if (white) Color.White else Color(0xff07495b),
                modifier = Modifier,
            )
        }
    }
}

@Composable
fun ResultPlaceConsent(enabled: Boolean, onSkip: () -> Unit, onEnable: () -> Unit) {
    val ink = Color(0xFF064950)
    Column(Modifier.fillMaxWidth().padding(vertical = 6.dp)
        .background(Color(0xCEFFFFFF), RoundedCornerShape(20.dp))
        .padding(horizontal = 16.dp, vertical = 10.dp).testTag("result-location-prompt")) {
        Text(rfTitle(31), color = ink, fontSize = 16.sp, fontWeight = FontWeight.Bold)
        Text(rfBody(31), color = Color(0xFF375D61), fontSize = 13.sp, lineHeight = 18.sp)
        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
            androidx.compose.material3.TextButton(onClick = onSkip, enabled = enabled, modifier = Modifier.weight(1f)) {
                Text(rfAction(31,true), color = ink)
            }
            androidx.compose.material3.TextButton(onClick = onEnable, enabled = enabled, modifier = Modifier.weight(1.4f),
                colors = androidx.compose.material3.ButtonDefaults.textButtonColors(
                    containerColor = Color(0xFF007871), disabledContainerColor = Color(0xFF007871),
                )) { Text(rfAction(31), color = Color.White) }
        }
    }
}

@Composable
internal fun ResultHeader(fixedPhoto:Boolean, scrim:androidx.compose.ui.unit.Dp,
                          track:Modifier, pendingBack:(()->Unit)?) {
    // Subtle top scrim for legible white back/title controls over photos.
    Box(
        modifier = Modifier
            .fillMaxWidth()
            .height(scrim)
            .then(track)
            .background(
                Brush.verticalGradient(
                    if (fixedPhoto) listOf(Color(0x8C022129), Color(0x5203262B), Color(0x0000222D))
                else listOf(Color(0xAB052938), Color(0x60052938), Color.Transparent),
                ),
            ),
    )

    Row(
        modifier = Modifier
            .fillMaxWidth()
            .statusBarsPadding()
            .padding(horizontal = 8.dp, vertical = 4.dp)
            .then(track),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Box(
            modifier = Modifier
                .minimumInteractiveComponentSize()
                .widthIn(min = 48.dp)
                .heightIn(min = 48.dp)
                .clip(RoundedCornerShape(24.dp))
                .then(if (pendingBack != null) Modifier.clickable(onClick = pendingBack)
            else Modifier)
                .semantics { contentDescription = "返回" },
            contentAlignment = Alignment.Center,
        ) {
            Text("‹", color = Color.White, fontSize = 32.sp, fontWeight = FontWeight.Medium,
                style = TextStyle(shadow = Shadow(Color(0x99052830), Offset(0f, 2f), 5f)))
        }
        Text(
            text = "识别结果",
            style = TextStyle(shadow = Shadow(Color(0x99052830), Offset(0f, 2f), 5f)),
            modifier = Modifier.weight(1f).padding(end = 48.dp),
            color = Color.White,
            fontSize = 19.sp,
            fontWeight = FontWeight.SemiBold,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            textAlign = androidx.compose.ui.text.style.TextAlign.Center,
        )
    }
}
