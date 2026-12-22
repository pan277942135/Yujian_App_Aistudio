package com.yujian.ai.ui.recognition.v3

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.Easing
import androidx.compose.animation.core.tween
import androidx.compose.foundation.*
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.layout.boundsInRoot
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlinx.coroutines.launch
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

class ResultFaceState {
    val turn = Animatable(0f)
    var bounds: Rect? = null
    var busy by mutableStateOf(false)
        private set
    suspend fun show(back: Boolean) {
        if (busy || (turn.value == 1f) == back) return
        busy = true
        try {
            turn.animateTo(if (back) 1f else 0f, tween(360, easing = Easing { it*it*(3-2*it) }))
        } finally { busy = false }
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
)

data class ResultEdits(
    val back: () -> Unit, val species: () -> Unit, val place: () -> Unit, val date: () -> Unit,
    val length: (String) -> Unit, val weight: (String) -> Unit, val story: (String) -> Unit,
    val voice: () -> Unit, val save: (Boolean) -> Unit, val error: (() -> Unit)?,
)

fun savePressScale(ms: Float): Float = 1f-.04f*kotlin.math.sin(Math.PI.toFloat()*(ms/100).coerceIn(0f,1f))

@Composable
fun Modifier.savePress(accepted: Boolean): Modifier {
    val pulse = remember { Animatable(100f) }
    val pressScope = rememberCoroutineScope()
    LaunchedEffect(accepted) {
        if (accepted) pressScope.launch {
            pulse.snapTo(0f)
            pulse.animateTo(100f,tween(100,easing=androidx.compose.animation.core.LinearEasing))
        }
    }
    return graphicsLayer { scaleX = savePressScale(pulse.value); scaleY = scaleX }
}

fun captureDisplayTime(epoch: Long) = SimpleDateFormat("yyyy-MM-dd HH:mm", Locale.CHINA).format(Date(epoch))

/** The same layout is measured before H and after O. No listeners or focus during the reveal. */
@Composable
fun ResultSurface(
    fields: ResultFields,
    actions: ResultEdits?,
    h: Float,
    canFlip: Boolean,
    flip: () -> Unit = {},
    hero: (@Composable (Modifier) -> Unit)? = null,
    name: (@Composable (Modifier) -> Unit)? = null,
) {
    val ink = Color(0xFF064950)
    val line = Color(0x24227877)
    val focus = LocalFocusManager.current
    val lengthFocus = remember { FocusRequester() }
    val weightFocus = remember { FocusRequester() }
    val scroll = rememberScrollState()
    val scope = rememberCoroutineScope()
    val density = LocalDensity.current
    val enabled = actions != null
    BoxWithConstraints(Modifier.fillMaxSize()) {
        val baseHeight = remember(maxWidth) { maxHeight }
        val u = minOf(maxWidth.value / 420f, baseHeight.value / 935f)
        val originX = (maxWidth.value - 420*u) / 2
        val originY = (baseHeight.value - 935*u) / 2
        fun Modifier.at(x: Int,y: Int,w: Int,height: Int) = offset((originX+x*u).dp,(originY+y*u).dp)
            .size((w*u).dp,(height*u).dp)
        fun Modifier.tap(action: () -> Unit) = if (enabled) clickable(onClick=action) else this
        fun Modifier.track(window: Pair<Float,Float>) = graphicsLayer { alpha = FishScanHandoffTrack.ease(window,h) }
        val t = FishScanHandoffTrack
        @Composable fun label(text: String,m: Modifier,size: Int,bold: Boolean=false,align: Alignment=Alignment.Center) {
            Box(m,contentAlignment=align) {
                Text(text,color=ink,fontSize=(size*u).sp,fontWeight=if(bold) FontWeight.Bold else FontWeight.Medium,
                    maxLines=1,overflow=TextOverflow.Ellipsis)
            }
        }
        Box(Modifier.fillMaxSize().imePadding().verticalScroll(scroll, enabled = enabled)) {
            Box(Modifier.fillMaxWidth().height(baseHeight)) {
                label("识别结果",Modifier.at(100,48,220,42).track(t.header),21,true)
                label("‹",Modifier.at(16,43,56,52).track(t.header).tap { actions?.back?.invoke() },34)
                hero?.invoke(Modifier.at(28,94,364,275).clip(RoundedCornerShape((24*u).dp)))
                if (canFlip) {
                    val circle = RoundedCornerShape(50)
                    label("⇄",Modifier.at(337,314,43,43).track(t.flip).clip(circle)
                        .background(Color(0xDCF3FFFD)).tap(flip).testTag("result-flip"),23,true)
                }
                name?.invoke(Modifier.at(34,374,112,60))
                label("修改鱼种 ›",Modifier.at(249,379,131,48).track(t.edit).tap { actions?.species?.invoke() },
                    15,true,Alignment.CenterEnd)
                if (fields.alias.isNotBlank()) label(fields.alias,Modifier.at(34,422,342,24).track(t.edit),11,false,Alignment.CenterStart)
                val panel = RoundedCornerShape((26*u).dp)
                Box(Modifier.at(24,447,372,291).track(t.metrics).background(Color(0xACEDFFFD),panel)
                    .border(1.dp,Color(0xBDFFFFFF),panel))
                for (y in listOf(542,586,634)) Box(Modifier.at(42,y,336,1).track(t.metrics).background(line))
                Box(Modifier.at(207,472,1,46).track(t.metrics).background(line))
                @Composable fun metric(first: Boolean) {
                    val x = if(first) 47 else 229
                    val value = if(first) fields.length else fields.weight
                    val request = if(first) lengthFocus else weightFocus
                    val title = if(first) "长度" else "重量"
                    val failed = fields.error?.startsWith(title) == true
                    val style = TextStyle(color=if(failed) Color(0xFF9B3124) else ink,
                        fontWeight=FontWeight.Bold,fontSize=((if(value.length>6) 18 else 21)*u).sp)
                    Box(Modifier.at(x-16,455,158,83).track(t.metrics).tap { request.requestFocus() })
                    label(title,Modifier.at(x,463,98,30).track(t.metrics),14,false,Alignment.CenterStart)
                    Box(Modifier.at(x-2,490,102,38).track(t.metrics),contentAlignment=Alignment.CenterStart) {
                        BasicTextField(value, {
                            if(first) actions?.length?.invoke(it) else actions?.weight?.invoke(it)
                        }, Modifier.fillMaxWidth().focusRequester(request).onFocusChanged {
                            if (it.isFocused) scope.launch { scroll.animateScrollTo(with(density) { (270*u).dp.roundToPx() }) }
                        }.testTag(if(first) "result-length" else "result-weight"),
                            enabled=enabled, singleLine=true, textStyle=style,
                            keyboardOptions=KeyboardOptions(keyboardType=KeyboardType.Decimal,imeAction=if(first) ImeAction.Next else ImeAction.Done),
                            keyboardActions=KeyboardActions(onNext={ weightFocus.requestFocus() },onDone={ focus.clearFocus() }),
                            decorationBox={ input ->
                                if(value.isEmpty()) Text("待补充",style=style.copy(color=ink.copy(.54f)),maxLines=1)
                                input()
                            })
                    }
                    label(if(first) "cm" else "kg",Modifier.at(x+104,490,42,38).track(t.metrics),15,false,Alignment.CenterStart)
                }
                metric(true)
                metric(false)
                label("地点",Modifier.at(47,542,80,44).track(t.location),15,false,Alignment.CenterStart)
                label(fields.place.ifBlank { "待补充 ›" },Modifier.at(142,542,230,44).track(t.location),15,false,Alignment.CenterEnd)
                Box(Modifier.at(32,542,356,44).tap { actions?.place?.invoke() })
                label("时间",Modifier.at(47,586,80,44).track(t.location),15,false,Alignment.CenterStart)
                label(fields.time,Modifier.at(145,588,227,36).track(t.location),15,false,Alignment.CenterEnd)
                if(fields.galleryDefault) label("默认当前 · 可改",Modifier.at(145,613,227,18).track(t.location),10,false,Alignment.CenterEnd)
                Box(Modifier.at(32,586,356,48).tap { actions?.date?.invoke() })
                label("鱼获手记",Modifier.at(47,635,141,35).track(t.note),15,true,Alignment.CenterStart)
                label("语音录入",Modifier.at(270,634,102,36).track(t.note).tap { actions?.voice?.invoke() },14,false,Alignment.CenterEnd)
                Box(Modifier.at(42,670,336,49).track(t.note).background(Color(0xC6FFFFFF),RoundedCornerShape((14*u).dp))
                    .padding(horizontal=10.dp),contentAlignment=Alignment.CenterStart) {
                    BasicTextField(fields.story,{ actions?.story?.invoke(it) },Modifier.fillMaxWidth(),enabled=enabled,
                        textStyle=TextStyle(color=ink,fontSize=(14*u).sp),maxLines=2,decorationBox={ input ->
                            if(fields.story.isEmpty()) Text("记录这次鱼获的难忘时刻…",color=ink.copy(.53f),fontSize=(14*u).sp)
                            input()
                        })
                }
                fields.error?.let { msg ->
                    Text(msg,Modifier.at(37,740,346,44).tap { actions?.error?.invoke() },color=Color(0xFF912C20),fontSize=(13*u).sp)
                }
                for (home in listOf(false,true)) {
                    val shape = RoundedCornerShape((29*u).dp)
                    label(if(fields.savingHome==home) "保存中…" else if(home) "保存鱼获" else "保存并补充",
                        Modifier.at(if(home) 215 else 24,786,181,58).track(t.buttons).tap { focus.clearFocus(); actions?.save?.invoke(home) }
                            .savePress(fields.savingHome==home).clip(shape)
                            .background(if(home) Color(0xFFFFECBD) else Color(0xCAE6FFFF)),17,true)
                }
            }
        }
    }
}
