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
            turn.animateTo(if (back) 1f else 0f, tween(890, easing = androidx.compose.animation.core.LinearEasing))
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
    val fromGallery: Boolean = galleryDefault,
    val heightOverWidth: Float = 1f,
    val backFace: Boolean = false,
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
        val u = maxWidth.value / 420f
        val baseHeight = maxOf(maxHeight, (935*u).dp)
        val originX = 0f
        val originY = 0f
        val j = FishResultFramingPlanner.photoHeight(fields.heightOverWidth)
        val f = j + 75
        fun Modifier.at(x: Int,y: Int,w: Int,height: Int) = offset((originX+x*u).dp,(originY+y*u).dp)
            .size((w*u).dp,(height*u).dp)
        fun Modifier.tap(action: () -> Unit) = if (enabled) clickable(onClick=action) else this
        fun Modifier.track(window: Pair<Float,Float>) = graphicsLayer { alpha = FishScanHandoffTrack.ease(window,h)
            if (window != FishScanHandoffTrack.header && window != FishScanHandoffTrack.flip) translationY = (26*u).dp.toPx() * (1f-R13.ease(230f,428f,h))
        }
        val t = FishScanHandoffTrack
        @Composable fun label(text: String,m: Modifier,size: Int,bold: Boolean=false,align: Alignment=Alignment.Center, color:Color=ink) {
            Box(m,contentAlignment=align) {
                Text(text,color=color,fontSize=(size*u).sp,fontWeight=if(bold) FontWeight.Bold else FontWeight.Medium,
                    maxLines=1,overflow=TextOverflow.Ellipsis)
            }
        }
        Box(Modifier.fillMaxSize().imePadding().verticalScroll(scroll, enabled = enabled)) {
            Box(Modifier.fillMaxWidth().height(baseHeight)) {
                hero?.invoke(Modifier.at(0,0,420,j))
                val circle = RoundedCornerShape(50)
                Box(Modifier.at(0,0,420,152).track(t.header).background(
                    androidx.compose.ui.graphics.Brush.verticalGradient(
                        listOf(Color(0x99052938),Color.Transparent))))
                label("识别结果",Modifier.at(104,45,212,46).track(t.header),21,true,color=Color.White)
                label("‹",Modifier.at(8,43,48,48).track(t.header).tap { actions?.back?.invoke() },
                    34,true,color=Color.White)
                if (canFlip) {
                    label(if(fields.backFace) "看原图 ↻" else "看鱼境 ↻",
                        Modifier.at(305,94,96,48).track(t.flip).tap(flip)
                            .testTag("result-flip").padding(vertical=(6*u).dp).clip(circle)
                            .background(Color(0x99072F38)).border(1.dp,Color(0x80FFFFFF),circle),
                        14,true,color=Color.White)
                }
                name?.invoke(Modifier.at(30,j,152,60))
                label("修改鱼种 ›",Modifier.at(249,j+6,131,48).track(t.edit).tap { actions?.species?.invoke() },
                    15,true,Alignment.CenterEnd)
                if (fields.alias.isNotBlank()) label(fields.alias,Modifier.at(36,j+53,342,21).track(t.edit),11,false,Alignment.CenterStart)
                for (y in listOf(f+95,f+161)) Box(Modifier.at(36,y,348,1).track(t.metrics).background(line))
                Box(Modifier.at(210,f+10,1,65).track(t.metrics).background(line))
                @Composable fun metric(first: Boolean) {
                    val x = if(first) 36 else 224
                    val value = if(first) fields.length else fields.weight
                    val request = if(first) lengthFocus else weightFocus
                    val title = if(first) "长度" else "重量"
                    val failed = fields.error?.startsWith(title) == true
                    val style = TextStyle(color=if(failed) Color(0xFF9B3124) else ink,
                        fontWeight=FontWeight.Bold,fontSize=((if(value.length>6) 19 else if(value.length>4) 27 else 38)*u).sp)
                    Box(Modifier.at(x-10,f,164,86).track(t.metrics).tap { request.requestFocus() })
                    label("鱼体$title",Modifier.at(x,f+53,98,30).track(t.metrics),14,false,Alignment.CenterStart)
                    Box(Modifier.at(x,f,116,52).track(t.metrics),contentAlignment=Alignment.CenterStart) {
                        BasicTextField(value, {
                            if(first) actions?.length?.invoke(it) else actions?.weight?.invoke(it)
                        }, Modifier.fillMaxWidth().focusRequester(request).onFocusChanged {
                            if (it.isFocused) scope.launch { scroll.animateScrollTo(with(density) { (270*u).dp.roundToPx() }) }
                        }.testTag(if(first) "result-length" else "result-weight"),
                            enabled=enabled, singleLine=true, textStyle=style,
                            keyboardOptions=KeyboardOptions(keyboardType=KeyboardType.Decimal,imeAction=if(first) ImeAction.Next else ImeAction.Done),
                            keyboardActions=KeyboardActions(onNext={ weightFocus.requestFocus() },onDone={ focus.clearFocus() }),
                            decorationBox={ input ->
                                if(value.isEmpty()) Text("待补充",style=style.copy(color=Color(0xFF54787C),fontSize=(20*u).sp),maxLines=1)
                                input()
                            })
                    }
                    label(if(first) "cm" else "kg",Modifier.at(x+118,f+10,42,38).track(t.metrics),15,false,Alignment.CenterStart)
                }
                metric(true)
                metric(false)
                val placeWidth = if (fields.fromGallery) 160 else 348
                label("钓获地点",Modifier.at(36,f+103,69,48).track(t.location),13,false,Alignment.CenterStart)
                label(fields.place.ifBlank { "待补充 ›" },Modifier.at(105,f+103,placeWidth-69,48).track(t.location),14,false,Alignment.CenterEnd)
                Box(Modifier.at(36,f+103,placeWidth,48).tap { actions?.place?.invoke() })
                if (fields.fromGallery) {
                    label(if (fields.galleryDefault) "钓获时间 · 可改" else "钓获时间",
                        Modifier.at(224,f+99,163,26).track(t.location),12,false,Alignment.CenterStart)
                    label(fields.time,Modifier.at(224,f+125,163,30).track(t.location),14,false,Alignment.CenterEnd)
                    Box(Modifier.at(224,f+102,163,54).tap { actions?.date?.invoke() })
                }
                label("鱼获手记",Modifier.at(36,f+167,141,35).track(t.note),15,true,Alignment.CenterStart)
                label("语音录入",Modifier.at(270,f+164,114,42).track(t.note).tap { actions?.voice?.invoke() },14,false,Alignment.CenterEnd)
                Box(Modifier.at(36,f+208,348,if(fields.fromGallery) 91 else 108).track(t.note).background(Color(0x76FFFFFF),RoundedCornerShape((14*u).dp))
                    .padding(horizontal=10.dp),contentAlignment=Alignment.CenterStart) {
                    BasicTextField(fields.story,{ actions?.story?.invoke(it) },Modifier.fillMaxWidth(),enabled=enabled,
                        textStyle=TextStyle(color=ink,fontSize=(14*u).sp),maxLines=2,decorationBox={ input ->
                            if(fields.story.isEmpty()) Text("记录这次鱼获的难忘时刻…",color=ink.copy(.53f),fontSize=(14*u).sp)
                            input()
                        })
                }
                fields.error?.let { msg ->
                    Text(msg,Modifier.at(37,798,346,30).tap { actions?.error?.invoke() },color=Color(0xFF912C20),fontSize=(13*u).sp)
                }
                for (home in listOf(false,true)) {
                    val shape = RoundedCornerShape((29*u).dp)
                    label(if(fields.savingHome==home) "保存中…" else if(home) "保存鱼获" else "保存并补充",
                        Modifier.at(if(home) 215 else 24,830,181,58).track(t.buttons).tap { focus.clearFocus(); actions?.save?.invoke(home) }
                            .savePress(fields.savingHome==home).clip(shape)
                            .background(if(home) Color(0xFFFFECBD) else Color(0xCAE6FFFF)),17,true)
                }
            }
        }
    }
}
