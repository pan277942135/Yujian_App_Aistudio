package com.yujian.ai.ui.recognition.v3

import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.RectF
import android.util.Log
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.*
import androidx.compose.ui.viewinterop.AndroidView
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.repeatOnLifecycle
import kotlinx.coroutines.*
import kotlin.math.*

/** The flip request and the background preparation have independent lifetimes.
 * Cancelling the former leaves an already running same-record prefetch reusable. */
internal class PondRequest(ready:Boolean) {
    var terminal by mutableStateOf(ready)
        private set
    private var pending by mutableStateOf<(() -> Unit)?>(null)
    val waiting get()=pending!=null
    fun request(begin:()->Unit) {
        if (waiting) cancel()
        else if (terminal) begin()
        else pending=begin
    }
    fun cancel() { pending=null }
    fun complete() { terminal=true }
    fun dispatch(enabled:Boolean) {
        if (!terminal || !enabled) return
        val begin=pending ?: return
        pending=null
        begin()
    }
}

class PondSession internal constructor(internal val master:RealmMaster?, internal val reduced:Boolean) {
    val boundMaster get() = master
    internal var requested by mutableStateOf(false)
    internal var prepared by mutableStateOf<PondScene?>(null)
    internal val request=PondRequest(master?.proof != null || master==null || !PageMatte.enabled || reduced)
    internal var leftFront=false
    internal var scene by mutableStateOf<PondScene?>(null)
    internal var time by mutableStateOf(PondTime(reduced))
    internal var stillPlan by mutableStateOf<RealmPlan?>(null)
    internal var presenting by mutableStateOf(false)
    internal var expanded by mutableStateOf(false)
    internal var closing by mutableStateOf(false)
    internal var reverse:(()->Unit)?=null
    internal var call:PondCall?=null
    internal var enabled=false
    internal var immersive by mutableStateOf(false)
    val active get()=scene!=null
    fun toggle(toBack:Boolean,stable:Boolean,change:(Boolean)->Unit) {
        if(closing) return
        requested=toBack
        if(toBack) {
            request.request {
                if(!active) {
                    time=PondTime(reduced)
                    call=null
                    scene=prepared
                    leftFront=false
                    master?.let {
                        V131.note(it.spec.owner.attempt,"pond" to when {
                            reduced -> "REDUCED"
                            active -> "DYNAMIC_REQUESTED"
                            else -> "STATIC"
                        })
                        V131.mark(it.spec.owner.attempt,"pondT")
                    }
                }
                change(true)
            }
        } else if(active && stable && presenting && !reduced) {
            closing=true
            call=null
            expanded=false
            reverse={ change(false) }
            time.home()
        } else {
            stop()
            change(false)
        }
    }
    fun collapse():Boolean {
        if(request.waiting) { request.cancel(); return true }
        if(!expanded && !immersive) return false
        expanded=false
        return true
    }
    fun stop() {
        requested=false
        request.cancel()
        presenting=false
        expanded=false
        immersive=false
        closing=false
        reverse=null
        call=null
        time.pause()
    }
    internal fun finish() {
        stop()
        scene=null
    }
    internal fun tap(at:Double,point:Offset,turn:()->Unit) {
        if(!enabled || !presenting || closing) return
        when(pondAction(at,point.y.toDouble(),reduced,closing)) {
            PondAction.RETURN -> turn()
            PondAction.CALL -> call=PondCall((at-890)/1000,point.x.toDouble(),point.y.toDouble())
            PondAction.NONE -> Unit
        }
    }

    // Same mapping as the zero-depth plate in the shader, including the two brook seams.
    fun water(c:Canvas,width:Float,height:Float):Boolean {
        val plate=scene ?: return false
        val image=plate.front
        val paint=Paint(Paint.FILTER_BITMAP_FLAG)
        val h=height*420/width
        val save=c.save()
        c.scale(width/420,width/420)
        fun strip(a:Float,b:Float,y:Float,end:Float,extra:Float=0f) {
            c.drawBitmap(image,android.graphics.Rect(0,(a*image.height).roundToInt(),image.width,(b*image.height).roundToInt()),
                RectF(-extra,y,420+extra,end),paint)
        }
        if(plate.brook) {
            strip(0f,385f/1870,0f,155f)
            strip(385f/1870,1105f/1870,154.5f,278.5f)
            strip(1105f/1870,1f,277.5f,h,6f)
        } else {
            strip(0f,.34f,0f,143f)
            strip(.34f,1f,142.5f,h)
        }
        c.restoreToCount(save)
        return true
    }
}

fun Modifier.pondUnderlay(pond:PondSession?)=drawWithContent {
    if(pond?.presenting!=true) drawContent()
}

@Composable
fun rememberPond(master:RealmMaster?,identity:Any?,reduced:Boolean):PondSession {
    val session=remember(master,identity,reduced) { PondSession(master,reduced) }
    val context=LocalContext.current.applicationContext
    LaunchedEffect(session) {
        if(master==null || !PageMatte.enabled || reduced) return@LaunchedEffect
        try {
            session.prepared=withTimeoutOrNull(15_000L) {
                withContext(Dispatchers.Default) { PondScene.prepare(context,master) }
            }
            V131.note(master.spec.owner.attempt,"pondPreparation" to if(session.prepared==null) "TIMEOUT" else "READY")
        } catch(e:CancellationException) {
            throw e
        } catch(e:Throwable) {
            if(e !is Exception && e !is OutOfMemoryError) throw e
            val reason=when(e.message) {
                "DORSAL_CONFLICT","NO_SAFE_DISPLAY","DEGENERATE","BROKEN_CONTOUR" -> e.message
                else -> e.javaClass.simpleName
            }
            V131.note(master.spec.owner.attempt,"pondPreparation" to reason)
            Log.i("PondR2","Lightweight fallback $reason")
        }
        ensureActive()
        if (master.proof != null) Log.i("Realm29", "pond=" + when {
            session.prepared != null -> "TURN"
            master.proof?.head == null -> "CURRENT"
            else -> "LIGHT_MESH"
        })
        session.request.complete()
    }
    DisposableEffect(session) { onDispose { session.finish() } }
    return session
}

@Composable
fun PondLayer(session:PondSession,stable:Boolean,front:Boolean,enabled:Boolean,hero:Rect?,root:Rect?,
              plan:PhotoDisplayPlan?,turn:()->Unit,viewer:()->Unit,resultFixed:Boolean=false,
              onResultBack:(()->Unit)?=null) {
    if(session.request.waiting) {
        val owner=LocalLifecycleOwner.current
        if(enabled) {
            Text("鱼境准备中 · 取消",color=Color.White,fontSize=14.sp,
                modifier=Modifier.offset {
                    IntOffset(16.dp.roundToPx(),((hero?.center?.y ?: 0f)-(root?.top ?: 0f)).roundToInt())
                }.background(Color(0xcc063c4b),CircleShape)
                    .clickable { session.request.cancel() }.padding(horizontal=16.dp,vertical=14.dp))
        }
        LaunchedEffect(owner,session,enabled,session.request.terminal) {
            if(enabled && session.request.terminal) owner.lifecycle.repeatOnLifecycle(Lifecycle.State.RESUMED) {
                session.request.dispatch(true)
            }
        }
    }
    // An ordinary flip never waits on the optional GL prefetch. Adopt it only at a stable B.
    val master = session.master
    // A stationary B can precede the first GL frame or remain on screen under reduced motion.
    // Mirror the exact held/card endpoint used in RealmMaster.flip, including its photo anchor.
    val still = if (stable && !front && master != null && hero != null && hero.width >= 2 && hero.height >= 2) {
        if (session.active) plan?.toRealmPlan(master.spec) ?: master.spec.immersed(hero.width,hero.height)
        else master.spec.card(hero.width,hero.height)
    } else null
    SideEffect { session.stillPlan = still }
    val back = !front && stable && session.requested && !session.reduced
    LaunchedEffect(session,back,session.prepared) {
        if (back && !session.active && session.prepared!=null && !session.closing) {
            session.scene = session.prepared
        }
    }
    if (back && !session.presenting && master?.proof!=null && enabled) {
        val owner = LocalLifecycleOwner.current
        LaunchedEffect(session,owner) {
            val time=session.time
            try {
                owner.lifecycle.repeatOnLifecycle(Lifecycle.State.RESUMED) {
                    try {
                        while(isActive) withFrameNanos {
                            if(!session.presenting) {
                                time.frame(it)
                                master.fallbackSeconds.floatValue=((time.ms-890)/1000).toFloat()
                            }
                        }
                    } finally { time.pause() }
                }
            } finally { master.fallbackSeconds.floatValue=0f }
        }
    }
    val scene=session.scene ?: return
    if(!front) SideEffect { session.leftFront=true }
    else if(session.leftFront) LaunchedEffect(session,front) { session.finish() }
    if(!stable || hero==null || root==null || hero.width<2 || hero.height<2 || root.height<2) {
        SideEffect { session.presenting=false; session.enabled=false }
        return
    }
    key(session,session.time) {
        PondSurface(session,scene,hero,root,enabled,plan,turn,viewer,resultFixed,onResultBack)
    }
}

@Composable
private fun PondSurface(session:PondSession,scene:PondScene,hero:Rect,root:Rect,enabled:Boolean,
                        plan:PhotoDisplayPlan?,turn:()->Unit,viewer:()->Unit,resultFixed:Boolean=false,
              onResultBack:(()->Unit)?=null) {
    val owner=LocalLifecycleOwner.current
    val master=requireNotNull(session.master)
    val density=LocalDensity.current
    val hardware=LocalView.current.isHardwareAccelerated
    val time=session.time
    var view by remember { mutableStateOf<PondView?>(null) }
    var ready by remember { mutableStateOf(false) }
    var depth by remember { mutableFloatStateOf(0f) }
    var hint by remember { mutableStateOf(false) }
    val visible=hero.bottom>root.top && hero.top<root.bottom
    val playing=enabled && visible && hardware
    val w=hero.width
    val h=max(hero.height,root.height)
    val start=scene.body.start(master.spec,plan?.takeIf {
        abs(it.heroRect.width-w)<1.5f && abs(it.heroRect.height-hero.height)<1.5f
    }?.toRealmPlan(master.spec) ?: master.spec.immersed(w,hero.height),w)
    val y=(hero.top-root.top)*(1-depth)
    val x=(hero.left-root.left)*(1-depth)
    val current=hero.height+(h-hero.height)*depth
    val scale=420f/w
    val expanded=session.expanded
    val currentStart by rememberUpdatedState(start)
    val moving=session.closing
    val focused=androidx.compose.ui.platform.LocalWindowInfo.current.isWindowFocused
    val visibleLayer=playing && ready
    SideEffect {
        session.enabled=playing
        session.presenting=visibleLayer
        session.immersive=depth>0
    }
    DisposableEffect(session) {
        onDispose { time.pause(); session.presenting=false; session.enabled=false }
    }
    fun fallback() {
        val reverse=session.reverse
        session.prepared=null
        session.finish()
        if(reverse==null) session.requested=true
        reverse?.invoke()
    }
    if(!hardware) {
        LaunchedEffect(session) { Log.w("PondR2","No hardware layer"); fallback() }
        return
    }
    LaunchedEffect(view,playing,focused,owner,expanded,moving,w,h,hero.height) {
        val surface=view ?: return@LaunchedEffect
        if(!playing) {
            if(moving) { session.reverse?.invoke(); session.stop() }
            return@LaunchedEffect
        }
        if(!focused) return@LaunchedEffect
        owner.lifecycle.repeatOnLifecycle(Lifecycle.State.RESUMED) {
            try {
                var waitingSince=0L
                while(isActive) {
                    val nanos=withFrameNanos { it }
                    if(!ready) {
                        if(waitingSince==0L) waitingSince=nanos
                        if(nanos-waitingSince>2_000_000_000L) {
                            Log.w("PondR2","Surface unavailable")
                            fallback()
                            break
                        }
                    }
                    if(!surface.isAvailable || surface.width<1 || surface.height<1) continue
                    time.expand=expanded
                    if(ready || session.reduced) time.frame(nanos)
                    depth=time.depth.toFloat()
                    val height=hero.height+(h-hero.height)*depth
                    val frame=PondFrame(currentStart,(time.ms-890)/1000,time.depth,time.returnMs,session.call,
                        height*scale,h*scale,surface.width,surface.height)
                    surface.offer(frame)
                    hint=!session.reduced && pondHint(time.ms,session.call!=null,expanded,moving)
                    if(time.returnMs==900.0) {
                        session.reverse?.invoke()
                        session.reverse=null
                        session.presenting=false
                        break
                    }
                    if(session.reduced && ready) break
                }
            } finally { time.pause() }
        }
    }
    val position=Modifier.offset { IntOffset(x.roundToInt(),y.roundToInt()) }
    AndroidView(factory={ ctx ->
        PondView(ctx,scene,{ ready=true },{ fallback() }).also { view=it }
    },modifier=position.requiredSize(with(density){w.toDp()},with(density){h.toDp()})
        .graphicsLayer { alpha=if(visibleLayer) 1f else if(playing) .001f else 0f })
    if(!visibleLayer) return
    if(depth>0f || expanded) {
        Box(position.requiredSize(with(density){w.toDp()},with(density){h.toDp()})
            .realmGestures(true,true,turn,viewer,session))
    }
    if(onResultBack!=null) Box(position.width(with(density){w.toDp()})) {
        ResultHeader(resultFixed,with(density){(w*(if(resultFixed) 149f/393 else 136f/420)).toDp()},
            Modifier,onResultBack)
    }
    if(hint) Text("轻点水面，唤它过来",color=Color.White,fontSize=13.sp,
        modifier=Modifier.offset { IntOffset((x+w*.32f).roundToInt(),(y+current*.74f).roundToInt()) }
            .background(Color(0x77063542),CircleShape).padding(horizontal=10.dp,vertical=5.dp))
    if(!moving) Box(Modifier.offset {
        val half=24.dp.roundToPx()
        IntOffset((x+w*.895f).roundToInt()-half,(y+current*(.75f+.14f*depth)).roundToInt()-half)
    }.size(48.dp).background(Color(0x77063542),CircleShape)
        .semantics { contentDescription=if(expanded) "收起观鱼" else "沉浸观鱼" }
        .clickable { session.expanded=!expanded },contentAlignment=Alignment.Center) {
        Text(if(expanded) "⤡" else "⤢",color=Color.White,fontSize=23.sp)
    }
}
