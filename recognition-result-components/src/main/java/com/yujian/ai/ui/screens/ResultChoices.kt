package com.yujian.ai.ui.screens

import androidx.compose.animation.core.*
import androidx.compose.foundation.*
import androidx.compose.foundation.interaction.*
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.*
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.*
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.layout.*
import androidx.compose.ui.platform.*
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.*
import com.yujian.ai.model.RecognitionCandidate
import com.yujian.ai.ui.components.*
import com.yujian.ai.ui.feedback.*
import com.yujian.ai.ui.designsystem.motion.rememberYuJianReduceMotion

private val textInk = Color(0xFF073E43)

@Composable
private fun Modifier.choiceTap(enabled: Boolean, retry: Boolean, action: () -> Unit): Modifier {
    val interaction = remember { MutableInteractionSource() }
    val down by interaction.collectIsPressedAsState()
    val reduced = rememberYuJianReduceMotion()
    val size by animateFloatAsState(if (!down || reduced) 1f else if (retry) .97f else .967f,
        tween(160), label="choice-press")
    return graphicsLayer { scaleX=size; scaleY=size }
        .clickable(interaction, indication=null, enabled=enabled, role=Role.Button, onClick=action)
}

@Composable
fun ResultChoices(
    scene: Int, enabled: Boolean,
    candidates: List<RecognitionCandidate> = emptyList(), images: Map<String,String?> = emptyMap(),
    choose: (RecognitionCandidate,Offset?) -> Unit = { _,_ -> }, primary: () -> Unit, secondary: () -> Unit,
) {
    require(FeedbackScenes[scene].pageOnly)
    val retry = scene == 25 || scene == 26
    val medium = scene == 27
    BoxWithConstraints(Modifier.fillMaxWidth()) {
        val unit = (maxWidth.value / 393f).coerceIn(.76f,1.35f)
        val height = LocalConfiguration.current.screenHeightDp
        val compact = height < 750
        val gap = if (compact) .52f else unit
        val wideText = LocalDensity.current.fontScale > 1.2f || maxWidth < 335.dp
        val w = maxWidth
        Column(Modifier.fillMaxWidth(),horizontalAlignment=Alignment.CenterHorizontally) {
            if (retry) {
                Spacer(Modifier.height((42*gap).dp))
                Box(Modifier.size(124.dp,76.dp),contentAlignment=Alignment.Center) {
                    Canvas(Modifier.fillMaxSize()) {
                        val stroke = Stroke(1.5.dp.toPx())
                        drawOval(Color.White.copy(.83f),Offset(16.dp.toPx(),56.dp.toPx()),
                            androidx.compose.ui.geometry.Size(92.dp.toPx(),12.dp.toPx()),style=stroke)
                        drawCircle(glass,31.dp.toPx())
                        drawCircle(Color.White,31.dp.toPx(),style=stroke)
                        drawCircle(Color(0xFFFFDF91),4.dp.toPx(),center+Offset(26.dp.toPx(),-21.dp.toPx()))
                    }
                    Icon(Icons.Rounded.CropFree,null,Modifier.size(40.dp),tint=Color(0xFF137571))
                    Icon(if(scene==25) Icons.Rounded.SetMeal else Icons.Rounded.Adjust,null,
                        Modifier.size(if (scene==25) 23.dp else 18.dp),tint=textInk)
                }
                Spacer(Modifier.height((14*gap).dp))
            } else Spacer(Modifier.height((35*gap).dp))
            Text(rfTitle(scene),Modifier.padding(horizontal=14.dp),color=textInk,fontWeight=FontWeight.Bold,
                fontSize=(if(retry) 26 else 25).sp,lineHeight=34.sp,textAlign=TextAlign.Center)
            Spacer(Modifier.height((10*gap).dp))
            Text(rfBody(scene),Modifier.padding(horizontal=12.dp),color=Color(0xFF386267),
                fontSize=(if(retry) 16 else if(medium) 14 else 15).sp,lineHeight=22.sp,textAlign=TextAlign.Center)
            Spacer(Modifier.height(((if(retry) 42 else if(medium) 45 else 50)*gap).dp))
            if (medium && candidates.isNotEmpty()) {
                @Composable fun card(item: RecognitionCandidate) {
                    val shape = RoundedCornerShape(20.dp)
                    var source by remember(item.speciesKey) { mutableStateOf<Offset?>(null) }
                    Column(Modifier.width(if(wideText) w*.8f else w*(109f/393f))
                        .heightIn(min=(136*unit).dp).clip(shape).background(glass).border(1.dp,Color.White,shape)
                        .testTag("recognition-candidate-"+item.speciesKey)
                        .choiceTap(enabled,false) { choose(item,source) }.padding(horizontal=(7*unit).dp),
                        horizontalAlignment=Alignment.CenterHorizontally) {
                        Spacer(Modifier.height((17*unit).dp))
                        val mod = Modifier.size((95*unit).dp,(63*unit).dp)
                        val url = images[item.speciesKey]
                        @Composable fun placeholder() {
                            Box(mod,contentAlignment=Alignment.Center) {
                                Icon(Icons.Rounded.SetMeal,rfTitle(30),Modifier.size(42.dp),tint=Color(0xFF659B99))
                            }
                        }
                        if (url.isNullOrBlank()) placeholder() else RemoteImage(url=url,modifier=mod,
                            contentDescription=null,contentScale=ContentScale.Fit,placeholder={ placeholder() })
                        Spacer(Modifier.height((14*unit).dp))
                        Text(item.speciesName,Modifier.onGloballyPositioned { source=it.boundsInWindow().center },
                            fontSize=18.sp,fontWeight=FontWeight.Bold,textAlign=TextAlign.Center,color=textInk)
                        Spacer(Modifier.height(8.dp))
                    }
                }
                if (wideText) Column(verticalArrangement=Arrangement.spacedBy(8.dp)) {
                    candidates.forEach { card(it) }
                } else Row(horizontalArrangement=Arrangement.spacedBy((9*unit).dp)) { candidates.forEach { card(it) } }
                Spacer(Modifier.height((29*gap).dp))
            }
            @Composable fun action(second:Boolean) {
                val shape = RoundedCornerShape(32.dp)
                val label = rfAction(scene,second)
                val icon = when {
                    medium -> Icons.Rounded.ChevronRight
                    retry && second -> Icons.Rounded.PhotoLibrary
                    !retry && !second -> Icons.Rounded.SetMeal
                    else -> Icons.Rounded.PhotoCamera
                }
                Row(Modifier.fillMaxWidth((if (medium) 301f else if(retry) 333f else 331f)/393f)
                    .heightIn(min=if (medium) 54.dp else 57.dp).clip(shape)
                    .background(if (second || medium) glass else gold).border(1.dp,Color.White,shape)
                    .testTag(if (scene==25) "recognition-no-fish-"+if(second) "gallery" else "retake" else "rf-$scene-$second")
                    .choiceTap(enabled,retry,if(second) secondary else primary).padding(8.dp),
                    horizontalArrangement=Arrangement.Center,verticalAlignment=Alignment.CenterVertically) {
                    if (!medium) Icon(icon,null,Modifier.size(22.dp),tint=textInk)
                    Text(label,Modifier.padding(horizontal=8.dp),fontSize=16.sp,color=textInk,fontWeight=FontWeight.Bold)
                    if (medium) Icon(icon,null,Modifier.size(20.dp),tint=textInk)
                }
            }
            action(false)
            if(!medium) {
                Spacer(Modifier.height((if(retry) 15 else 17).dp))
                action(true)
            }
            Spacer(Modifier.height(16.dp))
        }
    }
}
