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
import androidx.compose.ui.zIndex
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.nativeCanvas
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.invisibleToUser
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

class PondSession internal constructor(internal val master:RealmMaster?, internal val reduced:Boolean,
                                       internal val page:SwimPage=SwimPage.RESULT) {
    internal var rig by mutableStateOf<SwimRig?>(null)
    internal var held by mutableStateOf(false)
    internal var gesture=0L
    internal var reach:SwimRouteR2.Touch?=null
    val returning get()=closing
    fun cancelTap() { gesture++ }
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
    internal var viewport=SwimViewport(420.0,872.0)
    internal var immersive by mutableStateOf(false)
    val active get()=held || scene!=null
    fun toggle(toBack:Boolean,stable:Boolean,change:(Boolean)->Unit) {
        cancelTap()
        if(closing) {
            if(!toBack) return
            closing=false
            reverse=null
            time.resumePatrol()
            return
        }
        requested=toBack
        if(toBack) {
            request.request {
                if(!active || !stable) {
                    held=master?.proof!=null && !reduced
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
            requested=true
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
        cancelTap()
        if(request.waiting) { request.cancel(); return true }
        if(!expanded && !immersive) return false
        expanded=false
        return true
    }
    fun stop() {
        cancelTap()
        requested=false
        reach=null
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
        held=false
        scene=null
    }
    internal fun tap(at:Double,point:Offset,turn:()->Unit) {
        if(!enabled || !presenting || closing) return
        when(pondAction(at,point.y.toDouble(),reduced,closing)) {
            PondAction.RETURN -> turn()
            PondAction.CALL -> {
                val t=(at-890)/1000
                if(page==SwimPage.DETAIL) {
                    val r=rig ?: return
                    val atRoute=t-POND_APPROACH_SECONDS
                    if(reach?.let { atRoute-it.at<5.72 }==true) return
                    reach=SwimRouteR2.call(r.slender,atRoute,r.body.mirror(point.x.toDouble())*393/420,
                        viewport.inverse(point.y.toDouble(),time.depth),time.depth)
                }
                call=PondCall(t,point.x.toDouble(),point.y.toDouble())
                if(com.yujian.ai.recognition.ui.BuildConfig.DEBUG)
                    Log.d("PondR2","accepted hit at=$t page=$page depth=${time.depth}")
            }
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
fun rememberPond(master:RealmMaster?,identity:Any?,reduced:Boolean,page:SwimPage,
                 speciesId:String):PondSession {
    val session=remember(master,identity,reduced,page) { PondSession(master,reduced,page) }
    // Freeze the confirmed key once for this media owner. Edits cannot restart active motion.
    val profile=remember(session) { speciesId }
    val context=LocalContext.current.applicationContext
    LaunchedEffect(session) {
        if(master==null || !PageMatte.enabled || reduced) return@LaunchedEffect
        try {
            session.prepared=withTimeoutOrNull(15_000L) {
                withContext(Dispatchers.Default) { PondScene.prepare(context,master) { rig ->
                    withContext(Dispatchers.Main.immediate) { ensureActive()
                        session.rig=rig.copy(slender=swimSlender(profile,rig.slender)) }
                } }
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
              onResultBack:(()->Unit)?=null, editing:Boolean=false) {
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
    if(!front) SideEffect { session.leftFront=true }
    else if(session.leftFront) LaunchedEffect(session,front) { session.finish() }
    if(!stable || front || master==null || session.reduced || hero==null || root==null ||
        hero.width<2 || hero.height<2 || root.height<2 || !session.requested) {
        SideEffect { session.presenting=false; session.enabled=false }
        return
    }
    key(session,session.time) {
        PondSurface(session,hero,root,enabled,plan,turn,viewer,resultFixed,onResultBack,editing)
    }
}

// Normal result ink, including the whole species edit target, overlaps the hero.
// Keep the same drawing order for the GL surface and its pre-latch fallback.
internal fun pondImageZ(page: SwimPage, fixed: Boolean, expanded: Boolean, depth: Float, editing: Boolean = false): Float =
    if (page == SwimPage.RESULT && (editing || (!fixed && !expanded && depth == 0f))) -1f else 0f

@OptIn(androidx.compose.ui.ExperimentalComposeUiApi::class)
@Composable
private fun PondSurface(session:PondSession,hero:Rect,root:Rect,enabled:Boolean,
                        plan:PhotoDisplayPlan?,turn:()->Unit,viewer:()->Unit,resultFixed:Boolean=false,
                        onResultBack:(()->Unit)?=null, editing:Boolean=false) {
    val owner=LocalLifecycleOwner.current
    val master=requireNotNull(session.master)
    val density=LocalDensity.current
    val hardware=LocalView.current.isHardwareAccelerated
    val time=session.time
    val key=remember { SwimTrace.next() }
    val scene=session.prepared
    val rig=session.rig
    val sheet=remember(rig) { rig?.let(::SwimSheet) }
    var view by remember { mutableStateOf<PondView?>(null) }
    var ready by remember { mutableStateOf(false) }
    var depth by remember { mutableFloatStateOf(0f) }
    var hint by remember { mutableStateOf(false) }
    val visible=hero.bottom>root.top && hero.top<root.bottom
    val playing=enabled && visible
    val w=hero.width
    val h=max(hero.height,root.height)
    val y=(hero.top-root.top)*(1-depth)
    val x=(hero.left-root.left)*(1-depth)
    val current=hero.height+(h-hero.height)*depth
    val scale=420f/w
    val expanded=session.expanded
    val moving=session.closing
    val focused=androidx.compose.ui.platform.LocalWindowInfo.current.isWindowFocused
    val viewport=remember(w,h,hero.height) { SwimViewport((hero.height*scale).toDouble(),(h*scale).toDouble()) }
    val revision=remember(viewport) { SwimTrace.next().toInt() }
    val start=remember(rig,viewport) {
        rig?.body?.start(master.spec,plan?.takeIf {
            abs(it.heroRect.width-w)<1.5f && abs(it.heroRect.height-hero.height)<1.5f
        }?.toRealmPlan(master.spec) ?: master.spec.immersed(w,hero.height),w)
    }
    val driver=remember { SwimDriver(session.page,master.spec.scene) }
    val previewSpine=remember { PondSpine() }
    val drawing=remember { mutableStateOf<PondFrame?>(null) }
    val visibleLayer by remember(revision,rig) { derivedStateOf { rig!=null && drawing.value?.viewport==revision } }
    SideEffect {
        session.enabled=playing
        session.presenting=visibleLayer
        session.immersive=depth>0
        session.viewport=viewport
        if(scene!=null) session.scene=scene
    }
    DisposableEffect(session) {
        onDispose {
            view=null
            time.pause()
            session.cancelTap()
            session.presenting=false
            session.enabled=false
            if (session.page == SwimPage.RESULT) master.presented(null, null)
            master.fallbackSeconds.floatValue=0f
        }
    }
    LaunchedEffect(view,playing,focused,owner,viewport,rig) {
        if(!playing || !focused) { time.pause(); session.cancelTap(); return@LaunchedEffect }
        owner.lifecycle.repeatOnLifecycle(Lifecycle.State.RESUMED) {
            try {
                while(isActive) withFrameNanos { nanos ->
                    view?.latch()
                    time.expand=session.expanded
                    time.frame(nanos)
                    depth=time.depth.toFloat()
                    val t=(time.ms-890)/1000
                    if(rig==null || start==null || sheet==null) {
                        if(master.proof?.turn==null || session.request.terminal)
                            master.fallbackSeconds.floatValue=t.toFloat()
                    } else {
                        val frame=driver.next(key,revision,rig,start,time,viewport,w.roundToInt(),
                            h.roundToInt(),session.call,session.reach)
                        val projection=sheet.update(frame)
                        drawing.value=frame
                        // Re-evaluate an already latched early ticket before drawing a newer sheet.
                        if(!ready) view?.latch()
                        SwimTrace.pose(session.page,frame,rig.body,projection)
                        view?.offer(frame,if(ready) null else projection) { lead ->
                            val target=driver.next(key,revision,rig,start,time,viewport,frame.widthPx,
                                frame.heightPx,frame.call,session.reach,lead)
                            previewSpine.update(target.pose,target.blend)
                            target to SwimProjection.capture(previewSpine,target,rig.body)
                        }
                    }
                    hint=pondHint(time.ms,session.call!=null,session.expanded,session.closing)
                    if(time.returnMs==900.0 && session.closing) {
                        val action=session.reverse
                        session.stop()
                        action?.invoke()
                    }
                }
            } finally { time.pause() }
        }
    }
    val position=Modifier.offset { IntOffset(x.roundToInt(),y.roundToInt()) }
    val imagePosition=position.zIndex(pondImageZ(session.page,resultFixed,expanded,depth,editing))
    val bounds=imagePosition.requiredSize(with(density){w.toDp()},with(density){h.toDp()})
    if(scene!=null && hardware) key(revision) {
        // AndroidView owns a full-height buffer to expand without EGL recreation.
        // Its holder must not cover the form in the Compose accessibility tree.
        // The inline texture has no actions of its own. Its AndroidView holder otherwise
        // subtracts the whole hero from the clickable heading beneath it in Compose.
        // Keep expansion, the separate viewer button and all drawing layers intact.
        val texturePosition = if (session.page == SwimPage.DETAIL && !expanded && depth == 0f)
            imagePosition.semantics { invisibleToUser() } else imagePosition
        val viewportBounds = texturePosition.requiredSize(with(density){ w.toDp() },with(density){ current.toDp() })
            .clipToBounds().wrapContentSize(Alignment.TopStart, unbounded = true)
            .requiredSize(with(density){ w.toDp() },with(density){ h.toDp() })
        AndroidView(factory={ ctx ->
            PondView(ctx,scene,{ drawing.value },{ src,f,epoch ->
                val now=drawing.value
                val valid=src===view && f.key==key && f.viewport==now?.viewport && session.requested
                val matches=now!=null && firstLatchMatches(now,f,sheet?.lastDrawn)
                if(!ready) SwimTrace.handoff(f,now,epoch,when {
                    !valid || now==null -> "invalid_owner"
                    now.home!=f.home || now.call!=f.call || abs(now.d-f.d)>=.002 -> "route_changed"
                    matches -> "matched"
                    else -> "outside_window"
                })
                if(valid && (ready || matches)) {
                    src.accepted(f)
                    if (session.page == SwimPage.RESULT) master.presented(f, rig?.body)
                    ready=true
                    SwimTrace.event(f,epoch,"accepted")
                } else SwimTrace.event(f,epoch,"discard")
            },{ src -> if(src===view) ready=false }).also { view=it;ready=false }
        },modifier=viewportBounds.graphicsLayer { alpha=if(visibleLayer && ready) 1f else .001f })
    }
    if(!visibleLayer) return
    if(!ready && sheet!=null) androidx.compose.foundation.Canvas(bounds) {
        val f=drawing.value ?: return@Canvas
        val canvas=drawContext.canvas.nativeCanvas
        val save=canvas.save()
        try {
            canvas.clipRect(0f,0f,w,current)
            sheet.water(canvas,w,current,depth) {
                if(!session.water(canvas,w,current))
                    master.cardBackdrop(canvas,master.spec.immersed(w,current),w,current)
            }
            sheet.draw(canvas,f)
            if (session.page == SwimPage.RESULT) master.presented(f, rig?.body)
            SwimTrace.event(f,0,"sheet")
        } finally { canvas.restoreToCount(save) }
    }
    if(depth>0f || expanded) {
        Box(position.requiredSize(with(density){w.toDp()},with(density){h.toDp()})
            .realmGestures(true,true,turn,viewer,session))
    }
    if(onResultBack!=null) Box(position.width(with(density){w.toDp()})) {
        ResultHeader(resultFixed,with(density){(w*(if(resultFixed) 149f/393 else 136f/420)).toDp()},
            Modifier,onResultBack)
    }
    if(hint && session.page==SwimPage.DETAIL) Text("轻点水面，唤它过来",color=Color.White,fontSize=13.sp,
        modifier=Modifier.offset { IntOffset((x+w*.32f).roundToInt(),(y+current*.74f).roundToInt()) }
            .background(Color(0x77063542),CircleShape).padding(horizontal=10.dp,vertical=5.dp))
    if(!moving) Box(Modifier.offset {
        val half=24.dp.roundToPx()
        IntOffset((x+w*.895f).roundToInt()-half,(y+current*(.75f+.14f*depth)).roundToInt()-half)
    }.size(48.dp).background(Color(0x77063542),CircleShape)
        .semantics { contentDescription=if(expanded) "收起观鱼" else "沉浸观鱼" }
        .clickable {
            session.cancelTap()
            session.reach=session.reach?.cancel((time.ms-890)/1000-POND_APPROACH_SECONDS)
            session.expanded=!expanded
        },contentAlignment=Alignment.Center) {
        Text(if(expanded) "⤡" else "⤢",color=Color.White,fontSize=23.sp)
    }
}
