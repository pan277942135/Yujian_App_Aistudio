package com.yujian.ai.ui.welcome

import android.view.HapticFeedbackConstants
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.layout.*
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.nativeCanvas
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LocalLifecycleOwner
import com.yujian.ai.ui.designsystem.motion.rememberYuJianReduceMotion
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlin.math.*

internal val names = listOf("鲈鱼","鳜鱼","草鱼")
internal class Layout(width: Double,height: Double) {
    val scale = min(width/393,height/638)
    val x = (width-393*scale)/2
    val y = (height-872*scale)/2
    val trim = (-2*y/scale).coerceIn(0.0,234.0)
    val cap = if(trim>0) max(0.0,trim/2-32) else 0.0
    val by = 747-trim*0.296
    val card = min(1.0,(by-310-cap)/400)
    val top = 235+cap
    val name = 554-trim*0.189
    val row = 649-trim*0.316
}

@Composable
internal fun FirstCatch(w: Welcome) {
    val ctx = LocalContext.current
    val life = LocalLifecycleOwner.current.lifecycle
    val view = LocalView.current
    val reduced = rememberYuJianReduceMotion()
    val d = w.demo
    val common = remember { mutableStateOf<Kit?>(null) }
    var world by remember(d.scene) { mutableStateOf<World?>(null) }
    var still by remember(d.shot) { mutableStateOf<Photo?>(null) }
    var muted by remember { mutableStateOf(false) }
    fun haptic(cue: Cue) {
        if(cue==Cue.LAND) w.record(Install.COMPLETED)
        if(life.currentState!=Lifecycle.State.RESUMED || !view.isHapticFeedbackEnabled) return
        view.performHapticFeedback(when(cue) {
            Cue.LIFT -> HapticFeedbackConstants.LONG_PRESS
            Cue.BITE,Cue.ECHO,Cue.LAND -> HapticFeedbackConstants.CLOCK_TICK
            Cue.SHOT -> HapticFeedbackConstants.VIRTUAL_KEY
        })
    }
    fun back() { w.demo.back()?.let { w.demo=it } ?: w.exit() }
    BackHandler { back() }
    LaunchedEffect(Unit) {
        common.value = withContext(Dispatchers.IO) { runCatching { Kit(ctx) }.getOrNull() }
        if(common.value==null) w.exit()
    }
    val kit = common.value
    LaunchedEffect(d.scene) {
        if(d.scene>=0) {
            world = withContext(Dispatchers.IO) { runCatching { World(ctx,d.scene) }.getOrNull() }
            if(world==null) w.exit()
        }
    }
    val needsShot = d.stage>=Stage.ID
    LaunchedEffect(needsShot,d.shot,world,kit) {
        val lake = world
        if(needsShot && still==null && kit!=null && lake!=null) {
            still = withContext(Dispatchers.Default) {
                runCatching { Photo(kit,lake,d.shot,reduced) }.getOrNull()
            }
            if(still==null) w.exit()
        }
    }
    val ready = kit!=null && (d.stage<=Stage.PICK || world!=null) && (!needsShot || still!=null)
    LaunchedEffect(ready,life) {
        if(!ready) return@LaunchedEffect
        life.frames { delta ->
            if(!w.current()) { w.exit(); return@frames false }
            w.demo = w.demo.tick(delta) { if(it!=Cue.ECHO || !muted) haptic(it) }
            true
        }
    }
    DisposableEffect(life) {
        val listener = androidx.lifecycle.LifecycleEventObserver { _,event ->
            if(event==Lifecycle.Event.ON_PAUSE && w.demo.stage==Stage.SWIM && w.demo.time>=4.216) muted=true
        }
        life.addObserver(listener)
        onDispose { life.removeObserver(listener) }
    }
    Box(Modifier.fillMaxSize()) {
        if(kit==null) FirstFrame()
        else {
            val painter = remember(kit,d.fish) { Scene(kit,d.fish) }
            Canvas(Modifier.fillMaxSize()) {
                painter.frame(drawContext.canvas.nativeCanvas,d,world,still,reduced,
                    Layout(size.width.toDouble(),size.height.toDouble()))
            }
        }
        BoxWithConstraints(Modifier.fillMaxSize().pointerInput(d.stage) {
            if(d.stage==Stage.PICK) {
                var dx=0f
                var dy=0f
                detectDragGestures(onDragStart={ dx=0f;dy=0f },onDragEnd={
                    if(abs(dx)>37*min(size.width/393f,size.height/638f) && abs(dx)>abs(dy))
                        w.demo=w.demo.cycle(if(dx<0) 1 else -1)
                }) { _,a -> dx+=a.x;dy+=a.y }
            }
        }) {
            val l = Layout(maxWidth.value.toDouble(),maxHeight.value.toDouble())
            @Composable
            fun hit(label: String,x: Double,y: Double,width: Double,height: Double,action: (Demo)->Unit) {
                Box(Modifier.offset((l.x+x*l.scale).dp,(l.y+y*l.scale).dp)
                    .size((width*l.scale).dp,(height*l.scale).dp)
                    .semantics { contentDescription=label }.clickable(role=Role.Button) {
                        if(w.demo.epoch==d.epoch && life.currentState==Lifecycle.State.RESUMED && w.current()) action(w.demo)
                    })
            }
            if(d.stage==Stage.PICK) {
                fun choose(i: Int) { muted=false;w.demo=w.demo.cast(i) }
                hit("选择"+names[d.fish],29.0,276.0,339.0,203.0) { choose(it.fish) }
                hit("上一种",83.0,l.name-35,72.0,72.0) { w.demo=it.cycle(-1) }
                hit("下一种",238.0,l.name-35,72.0,72.0) { w.demo=it.cycle(1) }
                hit("确认鱼种",157.0,l.name-35,79.0,72.0) { choose(it.fish) }
                names.forEachIndexed { i,name -> hit(name,23.0+i*118,l.row,110.0,118.0) { choose(i) } }
            }
            if(d.canLift || d.canShoot) hit(if(d.canLift) "起竿" else "拍照记录",133.5,l.by-64,126.0,128.0) {
                if(it.canLift) { haptic(Cue.LIFT);w.demo=it.lift() }
                else if(it.canShoot) { haptic(Cue.SHOT);w.demo=it.shoot() }
            }
            if(d.viewable) {
                hit("查看原照",196.5-149*l.card,l.top,298*l.card,392*l.card) { w.demo=it.open() }
                hit("全部鱼获",290.0,l.cap+182,102.0,52.0) { w.demo=it.open() }
                hit("重新选鱼",22.0,l.by-30,61.0,60.0) { w.demo=it.pick() }
                hit("拍照识鱼",135.5,l.by-61,122.0,135.0) { w.exit(true) }
            }
        }
        Row(Modifier.fillMaxWidth().windowInsetsPadding(WindowInsets.safeDrawing.only(WindowInsetsSides.Top+WindowInsetsSides.Horizontal)),
            horizontalArrangement=Arrangement.SpaceBetween) {
            val color = if(d.stage==Stage.PICK || d.viewable) Color(0xff05393e) else Color.White
            if(d.stage in Stage.SWIM..Stage.ID || d.stage==Stage.FULL)
                Text("〈",Modifier.semantics { contentDescription="返回" }.clickable { if(w.demo.epoch==d.epoch) back() }.padding(18.dp),color)
            else Spacer(Modifier.width(1.dp))
            Text("跳过",Modifier.clickable { w.exit() }.padding(18.dp),color)
        }
    }
}
