package com.yujian.ai.ui.recognition.v3

import android.graphics.Bitmap
import android.graphics.Paint
import android.graphics.RectF
import androidx.compose.foundation.*
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.gestures.rememberTransformableState
import androidx.compose.foundation.gestures.transformable
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.nativeCanvas
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlin.math.min

private val titles=listOf("原照","检测框","原始分离","去手候选","可见轮廓","补全与取样","判向估计","游动预览")

internal fun V131.Snapshot.status(step:Int):String {
    if (facts["exit"]=="CANCELLED") return "CANCELLED"
    if (step>2 && facts["state"]=="OFF") return "SKIPPED"
    if (step>=4 && facts["outcome"]?.contains("BUDGET")==true) return "TIMEOUT"
    if (step==4 && facts["removed"]=="0" && facts["replaced"]=="0") return "SKIPPED"
    if (step==6 && facts["texture"]=="0" && facts["source"]=="0")
        return if (facts["outcome"]=="BODY_UNSAFE") "REJECTED" else "SKIPPED"
    if (step==7 && facts["turn"]==null && facts["heading"]!=null) return "REJECTED"
    if (step==8 && master?.motion==null) return if(facts["eligibility"]==null) "NOT_RUN" else "REJECTED"
    if (step==2) return if(boxes.isNotEmpty()) "READY" else if("boxes" in facts) "REJECTED" else "NOT_RUN"
    if (images[step-1]!=null) return "READY"
    return if(facts["exit"]!=null && facts["exit"]!="REVEAL") "REJECTED" else "NOT_RUN"
}

@Composable
fun BoxScope.V131Panel(home:Boolean, owner:String) {
    if(!V131.available) return
    DisposableEffect(owner) { onDispose { V131.clear() } }
    var open by remember(owner) { mutableStateOf(false) }
    if(!home) return
    TextButton({ open=true },Modifier.align(Alignment.TopCenter).statusBarsPadding()) { Text("V13.1") }
    if(!open) return
    Dialog({open=false}) {
        Surface(shape=MaterialTheme.shapes.large) {
            Column(Modifier.verticalScroll(rememberScrollState()).padding(12.dp)) {
                val snap=remember { V131.snapshot() }
                var config by remember { mutableStateOf(V131.next) }
                var step by remember { mutableIntStateOf(1) }
                var playing by remember { mutableStateOf(false) }
                var loop by remember { mutableStateOf(true) }
                var pair by remember { mutableStateOf(true) }
                var speed by remember { mutableFloatStateOf(1f) }
                var time by remember { mutableFloatStateOf(2300f) }
                var left by remember { mutableStateOf(V131Style.GOLD) }
                var right by remember { mutableStateOf(V131Style.FADE) }
                var level by remember { mutableFloatStateOf(92f) }
                val clipboard=LocalClipboardManager.current
                Text("完整流程 · V13.1",style=MaterialTheme.typography.titleLarge)
                Row(verticalAlignment=Alignment.CenterVertically) {
                    Text("下次增强")
                    Switch(config.enabled,{ config=config.copy(enabled=it);V131.next=config })
                    Text("留图")
                    Switch(config.inspect,{ config=config.copy(inspect=it);V131.next=config })
                }
                Text("打开留图后从相机或相册识别，返回首页查看。仅本次进程保留最近一次快照。")
                Styles(config.style) { config=config.copy(style=it);V131.next=config }
                Text("下次强度 ${config.strength}%")
                Slider(config.strength.toFloat(),{config=config.copy(strength=it.toInt());V131.next=config},valueRange=0f..100f)
                if(snap!=null) {
                    Text("$step / 8  ${titles[step-1]} · ${snap.status(step)}")
                    LaunchedEffect(playing,speed,loop) {
                        if(playing) {
                            var last=withFrameMillis { it }
                            while(playing) {
                                val now=withFrameMillis { it }
                                time+=(now-last)*speed
                                last=now
                                val limit=if(step==8) 5680f else 3300f
                                if(time>=limit) {
                                    if(step<8) { step++; time=if(step==8) 2300f else 0f }
                                    else if(loop) time=2300f else playing=false
                                }
                            }
                        }
                    }
                    val photo by produceState<Bitmap?>(null,step) {
                        value=null
                        value=withContext(Dispatchers.Default) { snap.annotated(step) }
                    }
                    val master=snap.master
                    if(step==8 && master?.motion!=null && snap.images[7]!=null) {
                        Row {
                            Replay(master,snap.images[7]!!,left,level.toInt(),time,Modifier.weight(1f))
                            if(pair) Replay(master,snap.images[7]!!,right,level.toInt(),time,Modifier.weight(1f))
                        }
                        Styles(left) { left=it }
                        if(pair) Styles(right) { right=it }
                        Text("对照强度 ${level.toInt()}%")
                        Slider(level,{level=it},valueRange=0f..100f)
                        Slider(time.coerceIn(2300f,5680f),{playing=false;time=it},valueRange=2300f..5680f)
                        Row(Modifier.horizontalScroll(rememberScrollState())) {
                            TextButton({pair=!pair}) { Text(if(pair) "单鱼" else "同帧对比") }
                            TextButton({loop=!loop}) { Text("循环 ${if(loop) "开" else "关"}") }
                            for(rate in listOf(.25f,.5f,1f)) TextButton({speed=rate}) { Text("$rate×") }
                        }
                    } else {
                        val show=photo ?: snap.images[4] ?: snap.images[0]
                        if(show!=null) {
                            if(photo==null) Text("无本步图层，显示静态参照")
                            if(step==6) {
                                Text("补全前 / 原色补全后")
                                Row {
                                    snap.images[2]?.let { Zoom(it,Modifier.weight(1f)) }
                                    snap.images[7]?.let { Zoom(it,Modifier.weight(1f)) }
                                }
                                Text("青色为取样范围，橙色为新增或替换")
                            }
                            Zoom(show,Modifier.fillMaxWidth())
                        }
                    }
                    Row(Modifier.horizontalScroll(rememberScrollState())) {
                        TextButton({playing=false;step=maxOf(1,step-1)}) { Text("上一步") }
                        TextButton({playing=false;step=minOf(8,step+1);time=2300f}) { Text("下一步") }
                        TextButton({playing=!playing}) { Text(if(playing) "暂停" else "继续") }
                        TextButton({step=1;time=0f;playing=true}) { Text("重播") }
                    }
                    Row(Modifier.horizontalScroll(rememberScrollState())) {
                        titles.forEachIndexed { i,name ->
                            TextButton({playing=false;step=i+1;time=2300f}) { Text(name) }
                        }
                    }
                    val report=(titles.indices.map { "${it+1} ${titles[it]}=${snap.status(it+1)}" }+
                        snap.facts.map { "${it.key}=${it.value}" }).joinToString("\n")
                    Text(report,style=MaterialTheme.typography.bodySmall)
                    TextButton({clipboard.setText(AnnotatedString(report))}) { Text("复制脱敏数据") }
                }
                TextButton({open=false}) { Text("关闭") }
            }
        }
    }
}

@Composable private fun Styles(selected:V131Style,select:(V131Style)->Unit) {
    Row(Modifier.horizontalScroll(rememberScrollState())) {
        for(style in V131Style.values()) FilterChip(style==selected,{select(style)},{Text(style.title)})
    }
}

@Composable private fun Zoom(image:Bitmap,modifier:Modifier) {
    var zoom by remember(image) { mutableFloatStateOf(1f) }
    var pos by remember(image) { mutableStateOf(Offset.Zero) }
    val gesture=rememberTransformableState { factor,pan,_ ->
        zoom=(zoom*factor).coerceIn(1f,8f)
        pos=if(zoom<=1f) Offset.Zero else pos+pan
    }
    Box(modifier.height(180.dp).clipToBounds().transformable(gesture)) {
        Image(image.asImageBitmap(),"双指局部放大",Modifier.fillMaxSize().graphicsLayer {
            scaleX=zoom;scaleY=zoom;translationX=pos.x;translationY=pos.y
        })
    }
}

@Composable private fun Replay(master:RealmMaster,raw:Bitmap,style:V131Style,strength:Int,time:Float,modifier:Modifier) {
    val path=master.motion ?: return
    val s=master.spec
    val options=V131Options(true,style,strength)
    val layers by produceState<Pair<Bitmap,RealmTrim?>?>(null,options) {
        value=null
        value=withContext(Dispatchers.Default) {
            val pixels=IntArray(raw.width*raw.height)
            raw.getPixels(pixels,0,raw.width,0,0,raw.width,raw.height)
            val body=V131Surface.body(pixels,raw.width,raw.height,options)
            body to RealmTrim.create(body,options.token)
        }
    }
    val vertices=remember { FloatArray((path.rows+1)*(path.columns+1)*2) }
    val grid=remember { path.Grid(0f,0f) }
    val trim=layers?.second
    val border=remember(trim) { trim?.let { path.Grid(it.pad.toFloat()/raw.width,it.pad.toFloat()/raw.height) } }
    val paint=remember { Paint(Paint.FILTER_BITMAP_FLAG) }
    Canvas(modifier.aspectRatio(s.width/s.height)) {
        val c=drawContext.canvas.nativeCanvas
        val saved=c.save()
        c.scale(size.width/s.width,size.height/s.height)
        c.drawBitmap(master.background,null,RectF(0f,0f,s.width,s.height),null)
        val pose=path.frame(s.fish,time,0f)
        if(trim!=null && border!=null) {
            border.write(pose,vertices)
            paint.alpha=(255*style.opacity(time,strength)).toInt()
            c.drawBitmapMesh(trim.image,path.columns,path.rows,vertices,0,null,0,paint)
        }
        grid.write(pose,vertices)
        paint.alpha=255
        c.drawBitmapMesh(layers?.first ?: raw,path.columns,path.rows,vertices,0,null,0,paint)
        c.restoreToCount(saved)
    }
}
