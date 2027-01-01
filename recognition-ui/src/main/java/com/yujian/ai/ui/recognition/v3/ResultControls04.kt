package com.yujian.ai.ui.recognition.v3

import androidx.compose.foundation.*
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.*
import androidx.compose.ui.layout.Layout
import androidx.compose.ui.semantics.*
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.*

internal fun buttonY04(body: Int, footer: Int, available: Int, unit: Float): Int {
    val reserve = (36*unit).toInt()
    val gap = (12*unit).toInt()
    return maxOf(body+gap,available-footer-reserve).coerceAtMost(maxOf(body,available-footer))
}

/** Two measured slots. Let vertical scroll handle actual overflow; never clip an editor. */
@Composable
internal fun ResultForm04(modifier: Modifier, front: Boolean, bottom: Int, top: Float,
                          content: @Composable () -> Unit) {
    Layout(content,modifier) { nodes,c ->
        val facts=nodes.first().measure(c)
        val footer=nodes.last().measure(c)
        val k=c.maxWidth/393f
        val y=if (front) buttonY04(facts.height,footer.height,bottom-(top*k).toInt(),k) else facts.height
        layout(c.maxWidth,y+footer.height) {
            facts.placeRelative(0,0)
            footer.placeRelative(0,y)
        }
    }
}

internal fun Modifier.resultButton04(home: Boolean) = background(Brush.verticalGradient(
    if (home) listOf(Color(0xfffff8e1),Color(0xfffff0bd),Color(0xffffe3a0))
    else listOf(Color(0xd7ffffff),Color(0xaff6ffff),Color(0x90c9f6f6))))

@Composable
fun ResultControls04(modifier: Modifier, top: Dp, enabled: Boolean, turnReady: Boolean,
                     onBack: ()->Unit, onTurn: ()->Unit, onOriginal: ()->Unit, showingRealm: Boolean = false) {
    BoxWithConstraints(modifier.fillMaxWidth()) {
        val u=maxWidth/393
        val y=maxOf(top+2.dp,u*57-24.dp)
        Box(Modifier.fillMaxWidth().height(y+78.dp)
            .background(Brush.verticalGradient(listOf(Color(0x54022129),Color.Transparent))))
        val glass=RoundedCornerShape(50)
        fun Modifier.button(label: String, action: ()->Unit) =
            height(48.dp).clip(glass).clickable(enabled=enabled,role=Role.Button,onClick=action)
                .semantics { contentDescription=label }
        fun Modifier.glass() = clip(glass).background(Color(0x50163949))
            .border(1.dp,Color(0xdbffffff),glass)
        Row(Modifier.fillMaxWidth().padding(top=y,start=maxOf(0.dp,u*26-24.dp),
            end=maxOf(0.dp,u*35-24.dp)),verticalAlignment=Alignment.CenterVertically) {
            Canvas(Modifier.width(48.dp).button("返回",onBack)) {
                val d=8.dp.toPx()
                for (sign in listOf(-1,1)) drawLine(Color.White,center-Offset(d*.45f,0f),
                    center+Offset(d*.45f,sign*d),2.dp.toPx(),StrokeCap.Round)
            }
            Spacer(Modifier.weight(1f))
            if (turnReady) {
                Box(Modifier.width(maxOf(78.dp,u*81)).button(if (showingRealm) "原照" else "鱼境",onTurn),contentAlignment=Alignment.Center) {
                    Row(Modifier.width(maxOf(76.dp,u*78)).heightIn(min=35.dp).glass(),
                        horizontalArrangement=Arrangement.Center,verticalAlignment=Alignment.CenterVertically) {
                        Text(if (showingRealm) "原照 ⇄" else "鱼境 ⇄",color=Color.White,fontSize=15.sp,fontWeight=FontWeight.SemiBold,maxLines=1)
                    }
                }
            }
            Box(Modifier.width(48.dp).button("更多，查看原图",onOriginal),contentAlignment=Alignment.Center) {
                Canvas(Modifier.size(35.dp).glass()) {
                    for (i in -1..1) drawCircle(Color.White,1.8.dp.toPx(),center+Offset(i*7.dp.toPx(),0f))
                }
            }
        }
    }
}
