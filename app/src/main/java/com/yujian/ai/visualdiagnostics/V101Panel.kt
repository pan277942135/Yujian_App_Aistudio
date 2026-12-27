package com.yujian.ai.visualdiagnostics

import androidx.compose.foundation.*
import androidx.compose.foundation.layout.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import com.yujian.ai.BuildConfig
import com.yujian.ai.ui.recognition.v3.V101Receipt
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

@Composable
private fun Choices(names: List<String>, index: Int, choose: (Int) -> Unit) {
    Row(Modifier.fillMaxWidth().horizontalScroll(rememberScrollState())) {
        names.forEachIndexed { i, label ->
            FilterChip(i == index, { choose(i) }, { Text(label) }, Modifier.padding(end=4.dp))
        }
    }
}

private fun summary(row: String): String {
    val values = row.lines().associate { it.substringBefore('=') to it.substringAfter('=') }
    val reason = values["首因"] ?: values["结果"]
    return when {
        values["网格"] == "DRAWN" -> "已绘制游动，请核对朝向、尾摆和回接。"
        reason == "RESOURCE_NOT_READY_AT_LOCK" -> "锁定时增强未就绪，保留静态。请对比同图关闭增强的结果。"
        reason == "BODY_UNSAFE" -> "轮廓仍有未解决的缺口，未游动。请试一张头尾完整、少遮挡的照片。"
        reason?.startsWith("BODY_") == true -> "主体完整性未确认，未游动。请让鱼与画面四边留出空隙。"
        reason?.startsWith("ROUTE") == true -> "当前路线不安全，保留静态。请换一条路线。"
        values["判向"] == "REJECTED" -> "头尾证据不足。请换用眼睛与尾柄清晰的侧照。"
        else -> "识别状态 $reason。请展开回执核对实际采用情况。"
    }
}

@Composable
fun BoxScope.V101Panel(home: Boolean) {
    val ctx = LocalContext.current.applicationContext
    val clipboard = LocalClipboardManager.current
    val qa = V101Receipt
    var show by remember { mutableStateOf(false) }
    var ready by remember { mutableStateOf(false) }
    var draft by remember { mutableStateOf(qa.config) }
    LaunchedEffect(Unit) {
        val first = withContext(Dispatchers.IO) {
            qa.load(ctx, BuildConfig.SOURCE_REVISION)
            val prefs = ctx.getSharedPreferences("v101_qa",0)
            (!prefs.getBoolean("seen",false)).also { prefs.edit().putBoolean("seen",true).apply() }
        }
        draft = qa.config
        ready = true
        show = first
    }
    if (!home) return
    Button({ draft = qa.config; show = true }, Modifier.align(Alignment.TopStart).statusBarsPadding().padding(6.dp),
        enabled = ready) { Text("V10.1 验收") }
    if (!show) return
    Dialog(onDismissRequest = { show = false }) {
        Surface(shape = MaterialTheme.shapes.large) {
            Column(Modifier.fillMaxWidth().verticalScroll(rememberScrollState()).padding(14.dp)) {
                Text("渔见·全效验收 V10.1", style=MaterialTheme.typography.titleLarge)
                Text("${BuildConfig.SOURCE_REVISION.take(10)} · ${if (qa.verified) "已核验 9/9" else "构建不匹配"}")
                Text(ctx.packageName, style=MaterialTheme.typography.bodySmall)
                val materials = listOf("A","B","C")
                val routes = listOf("left","center","right")
                val ms = listOf(6200,7000,7800,8600)
                Choices(listOf("溪谷","雪峰","芦湾","荷塘","月潭"),draft.scene) { draft=draft.copy(scene=it) }
                Choices(materials,materials.indexOf(draft.material)) { draft=draft.copy(material=materials[it]) }
                Choices(listOf("左岸","中央","右湾"),routes.indexOf(draft.route)) { draft=draft.copy(route=routes[it]) }
                Choices(ms.map { it.toString() },ms.indexOf(draft.duration)) { draft=draft.copy(duration=ms[it]) }
                Row(verticalAlignment=Alignment.CenterVertically) {
                    Checkbox(draft.off,{draft=draft.copy(off=it)}); Text("OFF 同图关闭增强")
                }
                Row(verticalAlignment=Alignment.CenterVertically) {
                    Checkbox(qa.overlay,{qa.overlay=it}); Text("仅本机查看叠图")
                }
                Text("应用后仅下次新识别生效")
                Row {
                    Button({qa.applyNext(draft);show=false},enabled=qa.verified) { Text("应用") }
                    TextButton({show=false}) { Text("关闭") }
                }
                if (qa.overlay && qa.preview.isNotEmpty()) {
                    var page by remember { mutableIntStateOf(0) }
                    Choices(listOf("原照","M0","审查","实际α"),page) { page=it }
                    qa.preview.getOrNull(page)?.let { Image(it.asImageBitmap(),null,Modifier.fillMaxWidth()) }
                    Text("青色边界，黄色候选，绿色原像素，蓝色补片，红色撤回")
                }
                Text("上次识别 · 最近十次",style=MaterialTheme.typography.titleMedium)
                qa.history.forEach { row ->
                    key(row) {
                        var details by remember { mutableStateOf(false) }
                        Text(row.lineSequence().first()+"  "+summary(row))
                        Row {
                            TextButton({details=!details}) { Text(if(details) "收起" else "展开") }
                            TextButton({clipboard.setText(AnnotatedString(row))}) { Text("复制脱敏回执") }
                        }
                        if (details) Text(row,style=MaterialTheme.typography.bodySmall)
                    }
                }
                TextButton({qa.clear()}) { Text("清空回执") }
            }
        }
    }
}
