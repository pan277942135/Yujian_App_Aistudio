package com.yujian.ai.ui.feedback

import android.content.Context
import androidx.compose.animation.*
import androidx.compose.animation.core.*
import androidx.compose.foundation.*
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.*
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.*
import androidx.compose.ui.graphics.*
import androidx.compose.ui.platform.*
import androidx.compose.ui.semantics.*
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.*
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import com.yujian.ai.recognition.ui.R
import com.yujian.ai.ui.designsystem.motion.rememberYuJianReduceMotion
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

private val ink = Color(0xFF073E43)
private val deep = Color(0xFF086565)
val glass = Brush.linearGradient(0f to Color(0xD1FFFFFF), .57f to Color(0x94FAFFFF), 1f to Color(0xC7EAFFFC))
val gold = Brush.linearGradient(listOf(Color(0xFFFFF2CC),Color(0xFFFFE4A4)))

fun Context.rfTitle(number: Int, count: Int? = null): String {
    val id = FeedbackScenes[number].title
    return if (count == null) getString(id) else getString(id, count)
}

@Composable fun rfTitle(number: Int) = LocalContext.current.rfTitle(number)
@Composable fun rfBody(number: Int) = FeedbackScenes[number].detail.takeIf { it != 0 }?.let { LocalContext.current.getString(it) }.orEmpty()
@Composable fun rfAction(number: Int, other: Boolean = false): String {
    val scene = FeedbackScenes[number]
    return LocalContext.current.getString(if (other) scene.secondary else scene.primary)
}

@Composable
fun RfConfirm(
    risk: Risk, onStay: () -> Unit, video: Boolean = false, detail: String? = null, onDiscard: () -> Unit,
) {
    val id = risk.number
    val reduced = rememberYuJianReduceMotion()
    val scope = rememberCoroutineScope()
    val choice = remember(risk) { Decision() }
    val opacity = remember { Animatable(0f) }
    val focus = remember { FocusRequester() }
    val currentStay by rememberUpdatedState(onStay)
    val currentDiscard by rememberUpdatedState(onDiscard)
    fun end(discard: Boolean) {
        choice.resolve(discard, {
            scope.launch {
                opacity.animateTo(0f,tween(if (reduced) 0 else 140, easing = FastOutLinearInEasing))
                currentDiscard()
            }
        }, {
            scope.launch {
                opacity.animateTo(0f,tween(if (reduced) 0 else 140, easing = FastOutLinearInEasing))
                currentStay()
            }
        })
    }
    Dialog({ end(false) }, properties = DialogProperties(usePlatformDefaultWidth = false)) {
        val window = (LocalView.current.parent as? androidx.compose.ui.window.DialogWindowProvider)?.window
        SideEffect {
            window?.setDimAmount(.38f * opacity.value)
            if (android.os.Build.VERSION.SDK_INT >= 31) window?.setBackgroundBlurRadius((12 * opacity.value).toInt())
        }
        val context = LocalContext.current
        val preview = risk == Risk.Preview && video
        val title = if (preview) context.getString(R.string.rf_video) else rfTitle(id)
        val body = detail ?: if (preview) context.getString(R.string.rf_video_body) else rfBody(id)
        val destructive = if (preview) context.getString(R.string.rf_video_action) else rfAction(id,true)
        val safe = rfAction(id)
        val draft = id in listOf(1,3,4)
        val shape = RoundedCornerShape(28.dp)
        BoxWithConstraints(Modifier.padding(12.dp).widthIn(max=329.dp).fillMaxWidth()
            .graphicsLayer {
                alpha = opacity.value
                val scale = if (reduced) 1f else .96f + alpha * .04f
                scaleX = scale
                scaleY = scale
            }.clip(shape).background(Brush.verticalGradient(listOf(Color(0xFFF2FFFF), Color(0xFFD3F4F1))))
            .border(1.dp, Color.White, shape)
            .testTag(if (draft) "recognition-discard-confirmation" else "feedback-$id")) {
            val vertical = maxWidth < 298.dp || LocalDensity.current.fontScale > 1.15f
            Column(Modifier.fillMaxWidth().verticalScroll(rememberScrollState()).padding(18.dp),
                horizontalAlignment = Alignment.CenterHorizontally) {
                Box(Modifier.size(100.dp,62.dp), contentAlignment = Alignment.Center) {
                    Canvas(Modifier.fillMaxSize()) {
                        for (i in 0..1) drawOval(Color.White.copy(alpha=.9f),
                            androidx.compose.ui.geometry.Offset((2+9*i).dp.toPx(),39.dp.toPx()),
                            androidx.compose.ui.geometry.Size((96-18*i).dp.toPx(),(18-4*i).dp.toPx()),
                            style = androidx.compose.ui.graphics.drawscope.Stroke(1.dp.toPx()))
                    }
                    val symbol = when(risk) {
                        Risk.Photo, Risk.Video, Risk.Preview -> Icons.Outlined.PhotoLibrary
                        Risk.Logout -> Icons.Outlined.Logout
                        Risk.Profile -> Icons.Outlined.Person
                        Risk.Retake -> Icons.Outlined.CameraAlt
                        else -> Icons.Outlined.EditNote
                    }
                    Icon(symbol,null,Modifier.size(48.dp).background(glass,RoundedCornerShape(24.dp)).padding(9.dp),tint=deep)
                }
                Text(title,color=ink,fontSize=21.sp,fontWeight=FontWeight.Bold,textAlign=TextAlign.Center)
                Text(body,Modifier.padding(vertical=14.dp),color=Color(0xFF395E62),fontSize=15.sp,textAlign=TextAlign.Center)
                @Composable fun action(danger:Boolean, mod:Modifier) {
                    Button(onClick={end(danger)},modifier=mod.heightIn(min=48.dp)
                        .then(if (danger) Modifier else Modifier.focusRequester(focus))
                        .testTag(if (draft) "recognition-discard-"+if (danger) "confirm" else "continue-editing"
                            else "rf-$id-"+if (danger) "discard" else "stay"),
                        colors=ButtonDefaults.buttonColors(
                            containerColor=if(danger) Color(0xDBFFFFFF) else deep,
                            contentColor=if(danger) Color(0xFF943F30) else Color.White),
                        contentPadding=PaddingValues(6.dp)) {
                        Text(if(danger) destructive else safe,fontSize=15.sp,textAlign=TextAlign.Center)
                    }
                    // BoxWithConstraints subcomposes its children during measurement.
                    // Request only once the safe button's own composition is attached.
                    if (!danger) LaunchedEffect(focus, risk) { focus.requestFocus() }
                }
                if (vertical) {
                    action(true,Modifier.fillMaxWidth())
                    Spacer(Modifier.height(8.dp))
                    action(false,Modifier.fillMaxWidth())
                } else Row(horizontalArrangement=Arrangement.spacedBy(8.dp)) {
                    action(true,Modifier.weight(1f))
                    action(false,Modifier.weight(1f))
                }
            }
        }
        LaunchedEffect(risk) {
            opacity.animateTo(1f,tween(if(reduced) 0 else 180,easing=LinearOutSlowInEasing))
        }
    }
}

@Composable
fun RfBar(message: String?, label: String? = null, action: (() -> Unit)? = null, modifier: Modifier = Modifier) {
    val reduced = rememberYuJianReduceMotion()
    val rise = with(LocalDensity.current) { 8.dp.roundToPx() }
    AnimatedContent(message, modifier, transitionSpec = {
        (fadeIn(tween(180)) + slideInVertically(tween(180)) { if(reduced) 0 else rise })
            .togetherWith(fadeOut(tween(140)))
    }, label="inline-feedback") { text ->
        if (!text.isNullOrBlank()) Row(
            Modifier.fillMaxWidth().padding(vertical=4.dp).background(Color(0xDDF4FFFF),RoundedCornerShape(16.dp))
                .padding(horizontal=12.dp).semantics { liveRegion=LiveRegionMode.Polite },
            verticalAlignment=Alignment.CenterVertically
        ) {
            Text(text,Modifier.weight(1f).padding(vertical=8.dp),color=ink,fontSize=14.sp)
            if(action!=null && label!=null) TextButton(onClick=action,enabled=text==message) { Text(label,color=deep) }
        }
    }
}

@Composable
fun RfNotice(number: Int, onFinish: () -> Unit, modifier: Modifier = Modifier, count: Int? = null) {
    val accessibility = LocalAccessibilityManager.current
    val done by rememberUpdatedState(onFinish)
    val fade = remember(number) { Animatable(0f) }
    val scene = FeedbackScenes.inline(number)
    LaunchedEffect(scene) {
        fade.animateTo(1f,tween(160))
        delay(accessibility?.calculateRecommendedTimeoutMillis(2000L,containsText=true) ?: 2000L)
        fade.animateTo(0f,tween(120))
        done()
    }
    Text(LocalContext.current.rfTitle(number,count),
        modifier.graphicsLayer { alpha=fade.value }.background(Color(0xED083F44),RoundedCornerShape(22.dp))
            .padding(horizontal=18.dp,vertical=10.dp).semantics { liveRegion=LiveRegionMode.Polite },
        color=Color.White,fontSize=14.sp)
}
