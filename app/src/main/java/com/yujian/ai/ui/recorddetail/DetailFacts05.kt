package com.yujian.ai.ui.recorddetail

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.LocationOn
import androidx.compose.material.icons.outlined.Schedule
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontStyle
import androidx.compose.ui.text.font.FontWeight
import com.yujian.ai.ui.recognition.v3.ImmersiveFacts
import com.yujian.ai.ui.recognition.v3.ResultFields
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp

/** Read-only detail slots. Editing still enters the record editor with the original value. */
@Composable
internal fun DetailFacts05(length: String?, weight: String?, location: String, time: String,
                           modifier: Modifier, open: (CatchEditTarget) -> Unit) {
    if (!length.isNullOrBlank() && !weight.isNullOrBlank()) {
        ImmersiveFacts(ResultFields(time,false,length,weight,location),null,modifier,
            editMetric = { open(if (it) CatchEditTarget.LENGTH else CatchEditTarget.WEIGHT) },
            onPlace = { open(CatchEditTarget.LOCATION) }, onTime = { open(CatchEditTarget.TIME) },
            result04 = true)
        return
    }
    val ink = Color(0xff074649)
    BoxWithConstraints(modifier.fillMaxWidth()) {
        val scale = (maxWidth.value / 393f).coerceIn(.75f,1.18f)
        val zoom = scale / LocalDensity.current.fontScale.coerceAtLeast(1f)
        @Composable fun RowScope.metric(value: String?, unit: String, label: String, target: CatchEditTarget) {
            Column(Modifier.weight(1f).clickable(role=Role.Button) { open(target) }
                .heightIn(min=(74*scale).dp),horizontalAlignment=Alignment.CenterHorizontally,
                verticalArrangement=Arrangement.Center) {
                if (value.isNullOrBlank()) Text("待补充",color=ink,fontSize=(24*zoom).sp)
                else Row(verticalAlignment=Alignment.Bottom) {
                    val fit = minOf(45f,215f/value.length)*zoom
                    Text(value,Modifier.alignByBaseline(),fontFamily=FontFamily.Serif,
                        fontStyle=FontStyle.Italic,fontWeight=FontWeight.Bold,fontSize=fit.sp,maxLines=1,color=ink)
                    Text(" $unit",Modifier.alignByBaseline(),fontFamily=FontFamily.Serif,
                        fontStyle=FontStyle.Italic,fontWeight=FontWeight.Bold,fontSize=(22*zoom).sp,color=ink)
                }
                Text(label,color=ink,fontWeight=FontWeight.Bold,fontSize=(18*zoom).sp)
            }
        }
        Column {
            Row(Modifier.fillMaxWidth(),verticalAlignment=Alignment.CenterVertically) {
                metric(length,"cm","长度",CatchEditTarget.LENGTH)
                Spacer(Modifier.size(1.dp,44.dp).background(ink.copy(alpha=.24f)))
                metric(weight,"kg","重量",CatchEditTarget.WEIGHT)
            }
            Row(Modifier.fillMaxWidth().padding(horizontal=(18*scale).dp),verticalAlignment=Alignment.CenterVertically) {
                Row(Modifier.weight(1f).heightIn(min=48.dp).clickable(role=Role.Button) { open(CatchEditTarget.LOCATION) },
                    verticalAlignment=Alignment.CenterVertically) {
                    Icon(Icons.Outlined.LocationOn,"地点",Modifier.size((19*scale).dp),ink)
                    Text(location.ifBlank { "待补充" },Modifier.padding(horizontal=4.dp),fontSize=(16*zoom).sp,
                        maxLines=1,overflow=TextOverflow.Ellipsis,color=ink)
                }
                Row(Modifier.heightIn(min=48.dp).clickable(role=Role.Button) { open(CatchEditTarget.TIME) },
                    verticalAlignment=Alignment.CenterVertically) {
                    Icon(Icons.Outlined.Schedule,"时间",Modifier.size((18*scale).dp),ink)
                    Text(time.ifBlank { "待补充" },Modifier.padding(start=4.dp),fontSize=(16*zoom).sp,
                        maxLines=1,color=ink)
                }
            }
        }
    }
}
