package com.yujian.ai.ui.home.aquaglass

import android.util.Log
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.*
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.gestures.*
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.*
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.*
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.*
import androidx.compose.ui.semantics.*
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.*
import androidx.lifecycle.*
import androidx.lifecycle.compose.LocalLifecycleOwner
import com.yujian.ai.catches.*
import com.yujian.ai.ui.home.*
import com.yujian.ai.ui.recognition.v3.RealmMotion.sm
import com.yujian.ai.ui.recognition.v3.RealmArchive
import com.yujian.ai.ui.components.loadAquaGlassPlanSourceBitmap
import kotlinx.coroutines.*
import kotlin.math.*

@OptIn(ExperimentalCoroutinesApi::class)
private val decoder=Dispatchers.IO.limitedParallelism(2)

internal data class PendingHomeSelection(
    val id: String?,
    val preferBack: Boolean,
    val consumedSaveToken: String?,
    val consumedReturnToken: String?,
)

/**
 * Pure selection resolver invoked synchronously on composition so NavHost backstack restoration
 * (which restores rememberSaveable state while ignoring changed inputs) cannot stick on an older
 * catch after a consecutive save or detail return.
 */
internal fun resolvePendingHomeSelection(
    ids: List<String>,
    savedId: String?,
    savedPreferBack: Boolean,
    appliedSaveToken: String?,
    appliedReturnToken: String?,
    tripToken: String?,
    tripRecordId: String?,
    tripHasPlayableEntry: Boolean,
    anchorRequest: String?,
    anchorPendingId: String?,
    returningToken: String?,
    returningRecordId: String?,
    focusId: String?,
): PendingHomeSelection {
    if (tripToken != null && tripRecordId != null && tripToken != appliedSaveToken && tripRecordId in ids) {
        return PendingHomeSelection(
            id = tripRecordId,
            preferBack = !tripHasPlayableEntry,
            consumedSaveToken = tripToken,
            consumedReturnToken = appliedReturnToken,
        )
    }
    if (anchorRequest != null && anchorPendingId != null && anchorRequest != appliedSaveToken && anchorPendingId in ids) {
        return PendingHomeSelection(
            id = anchorPendingId,
            preferBack = savedPreferBack,
            consumedSaveToken = anchorRequest,
            consumedReturnToken = appliedReturnToken,
        )
    }
    if (returningToken != null && returningRecordId != null && returningToken != appliedReturnToken && returningRecordId in ids) {
        return PendingHomeSelection(
            id = returningRecordId,
            preferBack = true,
            consumedSaveToken = appliedSaveToken,
            consumedReturnToken = returningToken,
        )
    }
    return PendingHomeSelection(
        id = savedId ?: focusId,
        preferBack = savedPreferBack,
        consumedSaveToken = appliedSaveToken,
        consumedReturnToken = appliedReturnToken,
    )
}

/** Freeze the drag sample used by both the canvas and the overlaid semantics.
 * A decoded page without an image is still ineligible for a visual handover. */
internal data class RealmSlide(val offset: Float, val ready: Boolean) {
    val direction = if (offset < 0f) 1 else -1
    val fraction = if (ready) (abs(offset) / 393f).coerceIn(0f, 1f) else 0f
    // Frozen D50 previews the destination. Only settle may commit it.
    val incoming = fraction >= .5f
    val outgoingX = -direction * fraction * 393f
    val incomingX = direction * (1f - fraction) * 393f
}

@Composable
private fun visiblePage(owner:String,r:RemoteCatch,url:String?,token:String,trip:SavedPhotoFlight?,retry:Int,
                        controller:CatchDetailTransitionController?, primary:Boolean):RealmPage? {
    val context=LocalContext.current
    val revision by remember(owner,r.id,r.clientRecordId){
        RealmArchive.attachmentRevision(owner,r.id,r.clientRecordId)
    }.collectAsState()
    val arrival=trip?.takeIf { it.key.owner==owner && it.key.record==r.id && it.key.version==r.imageUrl }
    var page by remember(owner,r.id,r.clientRecordId,r.imageUrl,retry) { mutableStateOf(arrival?.entry?.prepared ?: arrival?.memoryPage(owner, r, revision)) }
    LaunchedEffect(owner,r.id,r.imageUrl,revision,retry,arrival?.key) {
        // A late flight must paint its own committed pixels. Keep the old frame on screen
        // while decoding and retain the accepted page when the ticket is withdrawn.
        if(page==null || page?.restoring==true || page?.attachmentRevision!=revision || arrival!=null && page?.image!==arrival.bitmap) {
            val received = if (arrival == null && controller?.phase == CatchDetailTransitionPhase.RETURN)
                controller.session?.let { controller.localPhoto?.takeHome(it.token,owner,r) } else null
            val showOriginal:(suspend (RealmPage)->Unit)? =
                if(!primary || page!=null || arrival!=null || controller!=null) null else { original ->
                    withContext(Dispatchers.Main.immediate) {
                        if (page==null && original.attachmentRevision==revision) page=original
                    }
                }
            page=arrival?.entry?.prepared ?: arrival?.memoryPage(owner, r, revision) ?: received
                ?: withContext(decoder) {
                    RealmPage.load(context,owner,r,url,token,arrival,onOriginal=showOriginal)
                }
        }
    }
    DisposableEffect(page){ val old=page;onDispose { old?.release() } }
    return page
}

@Composable
internal fun HomeRealmScene(records:List<RemoteCatch>,focusId:String?,owner:String,statistics:CatchStatistics,
    resolve:(String?)->String?,token:String,motion:HomeMotionState,controller:CatchDetailTransitionController?,
    open:((CatchTransitionSource)->Unit)?,fallback:(String)->Unit,onDraw:((String)->Unit)?,
    identify:()->Unit,species:()->Unit,catches:()->Unit,days:()->Unit,modifier:Modifier,
    avatar:@Composable (Dp)->Unit,notice:@Composable ()->Unit) {
    val trip=LocalSaveFlight.current?.takeIf { it.key.owner==owner && it.key.home }
    val entry=trip?.entry?.takeUnless { it.stopped }
    val ids=remember(records){records.map { it.id }}
    val context=LocalContext.current
    var group by rememberSaveable(owner){ mutableStateOf(true) }
    var pending by remember(owner,records,token){ mutableStateOf<Pair<String,String>?>(null) }
    val session=remember(owner,records,token){ Any() }
    val anchor=controller?.homeAnchor
    val returning=controller?.session?.takeIf { controller.phase==CatchDetailTransitionPhase.RETURN }
    var id by rememberSaveable(owner){ mutableStateOf(trip?.key?.record ?: returning?.recordId ?: focusId) }
    var appliedSaveToken by rememberSaveable(owner){ mutableStateOf<String?>(null) }
    var appliedReturnToken by rememberSaveable(owner){ mutableStateOf<String?>(null) }
    var previous by remember(owner){ mutableIntStateOf(0) }
    val lifecycle=LocalLifecycleOwner.current.lifecycle
    var preferBack by rememberSaveable(owner){ mutableStateOf(returning!=null || trip!=null && entry==null) }
    val resolved=resolvePendingHomeSelection(
        ids=ids,
        savedId=id,
        savedPreferBack=preferBack,
        appliedSaveToken=appliedSaveToken,
        appliedReturnToken=appliedReturnToken,
        tripToken=trip?.key?.token,
        tripRecordId=trip?.key?.record,
        tripHasPlayableEntry=entry!=null,
        anchorRequest=anchor?.request,
        anchorPendingId=anchor?.pendingId,
        returningToken=returning?.token,
        returningRecordId=returning?.recordId,
        focusId=focusId,
    )
    SideEffect {
        if(id!=resolved.id && resolved.id!=null) id=resolved.id
        if(preferBack!=resolved.preferBack) preferBack=resolved.preferBack
        if(appliedSaveToken!=resolved.consumedSaveToken) appliedSaveToken=resolved.consumedSaveToken
        if(appliedReturnToken!=resolved.consumedReturnToken) appliedReturnToken=resolved.consumedReturnToken
    }
    val effectiveId=resolved.id
    val effectivePreferBack=resolved.preferBack
    val index=RealmPaging.index(ids,effectiveId,previous)
    val record=records[index]
    val count=ids.size
    val current=record.id
    val scope=key(session,current){ rememberCoroutineScope() }
    var review by remember(session,current){ mutableStateOf<Any?>(null) }
    var replayTime by remember(review){ mutableFloatStateOf(0f) }
    var replayStart by remember(review){ mutableLongStateOf(0L) }
    // An unavailable attachment is not a user choice. Do not latch a
    // transient original-only frame into the saved face preference.
    var recovered by remember(session,current,record.imageUrl,record.clientRecordId) {
        mutableStateOf<RealmPage?>(null)
    }
    var mode by remember(session,current){ mutableStateOf(RealmMode.Idle) }
    var opening by remember(session, current) { mutableStateOf<RealmPick?>(null) }
    var dx by remember(session,current){ mutableFloatStateOf(0f) }
    var flip by remember(current){ mutableFloatStateOf(0f) }
    var retry by remember(current){ mutableIntStateOf(0) }
    val pages=mutableMapOf<Int,RealmPage?>()
    // Restore the actual receiving card before decoding neighbours. All normal
    // pages and school members remain available after its real draw receipt.
    val receiving = returning?.recordId == current && returning.ownerScope == owner &&
        returning.sourceVersion == record.imageUrl
    val directReturn = trip?.fromMemory == true && trip.key.record == current &&
        trip.key.version == record.imageUrl
    // Let the selected record enter the same keyed window as a swipe target.
    // Keep the current card alive until the real destination owns its pixels.
    val pickIndex = opening?.let { ids.indexOf(it.record.id) } ?: -1
    val requestedIndex = if (mode == RealmMode.Sheet) pickIndex else ids.indexOf(pending?.first)
    val window = if (entry != null || receiving || directReturn) {
        listOf(index, pickIndex).distinct()
    } else {
        listOf(index, RealmPaging.next(index, 1, count), RealmPaging.next(index, -1, count),
            requestedIndex).distinct()
    }.filter { it >= 0 }
    for(i in window) {
        // The first composition has no visible pixels. Do not let adjacent
        // photos compete with the current archive for both decoder workers.
        if (i != index && (pages[index] == null || pages[index]?.restoring==true)) break
        val r=records[i]
        pages[i]=key(owner,r,token) {
            visiblePage(owner,r,resolve(r.imageUrl),token,trip,if(i==index) retry else 0,if(receiving && i==index) controller else null,i==index)
        }
    }
    val loadingPage=pages[index]
    recovered?.takeIf { loadingPage!=null && !loadingPage.restoring && !loadingPage.viewable &&
        it.attachmentRevision==loadingPage.attachmentRevision && it.record==record &&
        it.image===loadingPage.image }?.let { pages[index]=it }
    DisposableEffect(recovered) { val lease=recovered;onDispose { lease?.release() } }
    val page=pages[index]
    val companions=rememberSchool(context,owner,records,page.takeUnless { receiving || directReturn || it?.restoring==true },pages,resolve,token)
    val back=effectivePreferBack || page?.viewable==false
    val arriving=entry!=null && !entry.stopped && entry.record.id==current &&
        entry.record.imageUrl==record.imageUrl && entry.record.clientRecordId==record.clientRecordId
    val interactive=LocalResultLanding.current.interactive && !arriving && review==null
    // A low-confidence save can have a verified guest original but no sealed B.
    // Use the same scoped verifier as detail. Never start work for prefetched cards.
    val recoverVisible = interactive && !receiving && trip == null && mode == RealmMode.Idle &&
        owner.startsWith("guest:") && !record.clientRecordId.isNullOrBlank() &&
        page?.image != null && !page.restoring && !page.viewable && page.body == null &&
        com.yujian.ai.ui.recognition.v3.RealmMaster.enabled
    LaunchedEffect(owner, current, record.imageUrl, record.clientRecordId, page, recoverVisible) {
        if (!recoverVisible || page == null) return@LaunchedEffect
        val digest = page.sourceDigest.ifEmpty {
            // A direct flight supplies an in-memory photo instead of a decoded file.
            withContext(Dispatchers.IO) {
                try {
                    val repo = com.yujian.ai.catches.GuestCatchRepository(context.applicationContext as com.yujian.ai.YujianApplication)
                    com.yujian.ai.ui.recorddetail.ResultPhotoCompositionStore.content(repo.verifiedPhoto(record))
                } catch (e: kotlinx.coroutines.CancellationException) {
                    throw e
                } catch (_: Exception) {
                    ""
                }
            }
        }
        if (digest.isBlank()) return@LaunchedEffect
        val screen = context.resources.displayMetrics
        val verified=com.yujian.ai.ui.recorddetail.restoreVisibleGuest(context,owner,record,digest,
            page.attachmentRevision,screen.widthPixels,screen.heightPixels) ?: return@LaunchedEffect
        val revisions=RealmArchive.attachmentRevision(owner,record.id,record.clientRecordId)
        if(revisions.value!=page.attachmentRevision) return@LaunchedEffect
        val restored=withContext(decoder) { page.withVerifiedRealm(context,owner,digest,verified) }
            ?: return@LaunchedEffect
        if(revisions.value==page.attachmentRevision) recovered=restored else restored.release()
    }
    val ticket=remember(current,ids,anchor?.request,trip?.key?.token){anchor?.begin()}
    LaunchedEffect(current,ticket,page) {
        previous=index
        if(ticket!=null) anchor?.publish(ticket,ids,current,user=false)
    }
    val detailTouch = remember(session, current) { DetailTouch() }
    var now by remember(session){ mutableLongStateOf(0L) }
    val reduced=motion.reduceMotion
    DisposableEffect(lifecycle,session,current) {
        val observer=LifecycleEventObserver { _,event ->
            if(event==Lifecycle.Event.ON_STOP){ review=null;pending=null;opening=null }
        }
        lifecycle.addObserver(observer)
        onDispose { lifecycle.removeObserver(observer) }
    }
    fun select(i:Int,realm:Boolean=false){
        pending=null
        if(realm) { preferBack=false }
        anchor?.let { it.publish(it.begin(),ids,ids[i],true) }
        mode=RealmMode.Idle;dx=0f;id=ids[i]
    }
    suspend fun animate(ms:Float,update:(Float)->Unit) {
        val start=withFrameNanos { it }
        var p=0f
        while(p<1f) withFrameNanos {
            p=if(reduced) 1f else ((it-start)/1e6f/ms).coerceIn(0f,1f)
            update(p)
        }
    }
    fun turn(){
        if(!interactive || mode!=RealmMode.Idle || page?.viewable!=true) return
        pending=null
        flip=if(back)1f else 0f
        mode=RealmMode.Flip
        scope.launch {
            animate(1080f){ flip=if(back) 1-it else it }
            preferBack=!back;mode=RealmMode.Idle
        }
    }
    fun release(advance:Boolean,world:RealmWorld){
        val start=dx
        val dir=if(start<0)1 else -1
        val target=RealmPaging.next(index,dir,count)
        val forward=advance && count>1 && pages[target]?.image!=null
        val to=if(forward) -dir*393f else 0f
        mode=RealmMode.Settle
        scope.launch {
            animate(RealmPaging.duration(start/393,to/393,back)){ dx=start+(to-start)*sm(0f,1f,it) }
            if(forward) { world.clearInteraction();world.age=world.slideAge;select(target) } else { dx=0f;mode=RealmMode.Idle }
        }
    }
    BoxWithConstraints(modifier.fillMaxSize().captureHomeExit().background(Color(0xff124e57))) {
        val unit=maxWidth/393
        val loading=page==null
        val screenHeight=maxHeight
        val tall=maxWidth*20 <= maxHeight*9
        val s=constraints.maxWidth/393f
        val h=(constraints.maxHeight/s).roundToInt().coerceIn(645,960).toFloat()
        val sys=WindowInsets.safeDrawing.asPaddingValues()
        val top=maxOf(screenHeight*.06f,sys.calculateTopPadding()+unit*5)
        val footer = with(LocalDensity.current) {
            fun line(size: Float) = (unit.value * size).sp.toDp().value * 1.32f
            realmFooter(screenHeight.value, sys.calculateBottomPadding().value, unit.value,
                if (count > 12) line(12.18f) else unit.value * 3.93f, line(17.29f))
        }
        val lens = footer.lens.dp
        val shutterInset = footer.inset.dp
        val engine=remember(session,h){ RealmCanvas(h) }
        val world=engine.world
        SideEffect { world.school=companions }
        val pickedPage = pages[pickIndex]
        LaunchedEffect(opening, pickedPage, mode) {
            val request = opening ?: return@LaunchedEffect
            if (mode != RealmMode.Sheet || pickIndex < 0) {
                opening = null
                return@LaunchedEffect
            }
            val target = pickedPage ?: return@LaunchedEffect
            val r = request.record
            val actual = RealmArchive.attachmentRevision(owner, r.id, r.clientRecordId).value
            // A decoded failure still owns the existing per-card retry action.
            if (request.matches(target.record, target.attachmentRevision) && actual == request.revision &&
                interactive && lifecycle.currentState.isAtLeast(Lifecycle.State.RESUMED)) {
                world.clearInteraction()
                world.age = 0f
                select(pickIndex, true)
            }
            opening = null
        }
        val readyTarget=pages[ids.indexOf(pending?.first)]
        LaunchedEffect(pending,readyTarget,page) {
            val request=pending ?: return@LaunchedEffect
            val art=page?.art ?: return@LaunchedEffect
            if(readyTarget==null) return@LaunchedEffect
            val i=ids.indexOf(request.first)
            if(i>=0 && readyTarget.playable && readyTarget.version==request.second &&
                interactive && mode==RealmMode.Idle && !back && world.promote(request.first,request.second,art)) {
                select(i,true)
            }
            pending=null
        }
        LaunchedEffect(page?.version,engine){
            if(page==null || !page.playable) { world.clearInteraction();review=null;pending=null }
            if(page!=null && page.playable && world.leaderId==current && world.leaderVersion!=page.version) {
                world.clearInteraction();review=null;pending=null
            }
            world.leaderId=current
            world.leaderVersion=page?.version
        }
        val preparing = controller?.phase == CatchDetailTransitionPhase.PREPARE &&
            controller.session?.recordId == current
        // Keep the photographed source steady until the overlay has actually drawn.
        // The source and overlay receipts still gate navigation and release.
        val freeze=mode==RealmMode.Viewer || mode==RealmMode.Sheet || (back && preparing)
        val running=rememberUpdatedState(!back && !arriving && review==null && mode!=RealmMode.Flip)
        val dragging=rememberUpdatedState(mode==RealmMode.Drag || mode==RealmMode.Settle)
        val target=rememberUpdatedState(group)
        LaunchedEffect(lifecycle,engine,reduced,freeze,page,detailTouch,if(reduced) group else false,if(reduced) companions.size else 0) {
            if(page==null || freeze) return@LaunchedEffect
            lifecycle.repeatOnLifecycle(Lifecycle.State.RESUMED) {
                var previousNs=0L
                do {
                    withFrameNanos { ns ->
                        val dt=if(previousNs==0L)0f else (ns-previousNs)/1e9f
                        previousNs=ns
                        // Do not enqueue another full refraction pass behind
                        // a detail press. Keep the last actual source pixels.
                        if (reduced || now == 0L || !detailTouch.held) {
                            world.tick(dt,running.value,dragging.value,target.value,reduced)
                            now=ns
                        }
                    }
                } while(isActive && !reduced)
            }
        }
        fun choose(fish:SchoolFish){
            if(interactive && mode==RealmMode.Idle && !back && group) pending=fish.record.id to fish.version
        }
        fun tap(x:Float,y:Float){
            if(back){
                if(y in .08f*h.. .666f*h && page?.image!=null) {
                    if(page.viewable) turn() else mode=RealmMode.Viewer
                }
                return
            }
            if(y in .676f*h.. .766f*h && x<264f){turn();return}
            if(y !in .35f*h.. .676f*h) return
            val hit=world.hit(x,y)
            when {
                hit==null -> { pending=null;world.touch(x,y,group && world.mix>.01f) }
                hit.leader -> turn()
                group -> pending=hit.id to hit.version
            }
        }
        val planes=pages.mapValues { (_,a) ->
            if (a?.image == null) null else {
                val r = a.record
                key(owner, r.id, r.clientRecordId, r.imageUrl, h) {
                    // An attachment revision upgrades B only. Preserve the first A
                    // rectangle for this photo, without retaining its old draw lease.
                    val frozen = remember { android.graphics.RectF(RealmPhotoPlane(a,h).image) }
                    remember(a) { RealmPhotoPlane(a,h).apply { image.set(frozen) } }
                }
            }
        }
        val plane=planes[index]
        val ack=remember(page,entry){ CompletableDeferred<Unit>() }
        val endpoint=remember(plane,s){ plane?.endpoint(s) }
        val stamp="$s/$h"
        val legacy=trip?.takeIf { it.bitmap===page?.image && entry==null && it.key.record==current && it.key.version==record.imageUrl }
        val actual=remember(page){ CompletableDeferred<PhotoEndpoint>() }
        // A resting original has a static display list. Its first paint can be its only
        // paint. Register the actual receiving plane during apply, before drawing it.
        DisposableEffect(endpoint,legacy,index,stamp) {
            if (legacy != null && endpoint != null && !endpoint.image.isEmpty)
                legacy.measured(legacy.key,endpoint,true,index,stamp)
            onDispose { }
        }
        LaunchedEffect(endpoint,returning,current,record.imageUrl) {
            if(endpoint!=null && !endpoint.image.isEmpty &&
                returning?.recordId==current && returning.sourceVersion==record.imageUrl)
                controller?.onHomeTargetMeasured(current,endpoint.box,0f)
        }
        LaunchedEffect(ack){ ack.await();onDraw?.invoke(current) }
        fun detail():Boolean {
            if(mode!=RealmMode.Idle || !interactive) return false
            anchor?.let { it.publish(it.begin(),ids,current,true) }
            val b=page?.image
            if(back && b!=null && actual.isCompleted && endpoint!=null && open!=null){
                open(CatchTransitionSource(current,index,record.imageUrl,record.imageUrl,
                    endpoint.box,endpoint.box,0f,bitmap=b,sourceAspectRatio=b.width.toFloat()/b.height,
                    sourcePose=endpoint,sourceFitsCover=false,ownerScope=owner,sourceField=page.blur,
                    sourceDigest=page.sourceDigest,sourceClient=page.record.clientRecordId))
                controller?.localPhoto?.retain(requireNotNull(page))
            } else fallback(current)
            return true
        }
        val gesture=Modifier.pointerInput(session,current,count,interactive,back,page,group,engine,pages[RealmPaging.next(index,1,count)],pages[RealmPaging.next(index,-1,count)]){
            if(!interactive || page==null) return@pointerInput
            awaitEachGesture {
                val down=awaitFirstDown()
                if(mode!=RealmMode.Idle) return@awaitEachGesture
                var locked=false
                var finished=false
                try {
                    while(true) {
                        val e=awaitPointerEvent()
                        val move=e.changes.singleOrNull() ?: break
                        if(move.isConsumed) break
                        val d=(move.position-down.position)/s
                        if(!locked && abs(d.y)>8 && abs(d.y)>abs(d.x)) break
                        if(!locked && abs(d.x)>=8 && abs(d.x)>=abs(d.y)){
                            pending=null;locked=true;mode=RealmMode.Drag
                        }
                        if(locked) {
                            move.consume()
                            dx=if(count>1) d.x.coerceIn(-393f,393f) else 0f
                        }
                        if(!move.pressed){
                            finished=true
                            if(locked) release(RealmPaging.advance(dx,move.uptimeMillis-down.uptimeMillis),world)
                            else if(d.getDistance()<8) tap(down.position.x/s,down.position.y/s)
                            break
                        }
                    }
                } finally { if(locked && !finished) release(false,world) }
            }
        }
        val distance = dx
        val adjacent = RealmPaging.next(index, if (distance < 0f) 1 else -1, count)
        val other = planes[adjacent]?.takeIf { adjacent != index && it.page.image != null }
        val slide = RealmSlide(distance, other != null && page?.image != null)
        val otherBack = effectivePreferBack || other?.page?.viewable != true
        val p=if(mode==RealmMode.Flip) flip else if(back)1f else 0f
        // Sample in the graphics layer. Changing opacity must not rebuild the pager,
        // hit actions and all controls on every landing frame.
        fun launchTime()=if(arriving) entry!!.frame else if(review!=null) replayTime else 5f
        fun chrome()=sm(3.57f,4.34f,launchTime())
        fun info()=if(loading) 0f else sm(3.92f,4.7f,launchTime())
        val visible=if(slide.incoming) other?.page else page
        val showBack=if(slide.incoming) otherBack else p>=.46f
        val shownLake=if(visible===page) world.held?.lake ?: visible?.lake else visible?.lake
        val darkInk = realmUsesDarkInk(shownLake, showBack)
        val view = LocalView.current
        // The dawn policy belongs to the empty home. Only own the system
        // icons while this destination is resumed, including after a return.
        DisposableEffect(view, lifecycle, darkInk) {
            val window = (view.context as? android.app.Activity)?.window
            val bars = window?.let { androidx.core.view.WindowCompat.getInsetsController(it, view) }
            val observer = LifecycleEventObserver { _, event ->
                if (event == Lifecycle.Event.ON_RESUME) bars?.isAppearanceLightStatusBars = darkInk
            }
            lifecycle.addObserver(observer)
            onDispose { lifecycle.removeObserver(observer) }
        }
        val hidden=returning?.recordId==current && (controller?.progress ?: 0f)>0
        val restingPhoto = back && p == 1f && mode == RealmMode.Idle &&
            !arriving && review == null && slide.fraction == 0f
        Canvas(Modifier.fillMaxSize().graphicsLayer().then(gesture).testTag("home-realm").semantics {
            contentDescription=if(showBack) "鱼获原照" else "我的鱼境游鱼"
            if(interactive && mode==RealmMode.Idle && visible?.viewable==false && visible.image!=null) onClick("查看原图"){
                if(interactive && mode==RealmMode.Idle) mode=RealmMode.Viewer
                true
            }
            if(page?.viewable==true) onClick(if(back) "看鱼境" else "看原照"){turn();true}
            customActions=buildList {
                add(CustomAccessibilityAction("鱼获详情"){detail()})
                if(!back && group && interactive) for(fish in companions){
                    add(CustomAccessibilityAction("选择${fish.record.speciesName}，第${ids.indexOf(fish.record.id)+1}条"){
                        choose(fish);true
                    })
                }
            }
        }) {
            if (plane == null || page == null || page.image == null || hidden) return@Canvas
            val ns = if (restingPhoto) 0L else now
            if (!realmFrameReady(ns, receiving, back && mode == RealmMode.Idle,
                    arriving || review != null)) return@Canvas
            val c=drawContext.canvas.nativeCanvas
            c.saved {
                scale(s,s)
                val replay=review
                if(arriving || replay!=null) {
                    val ticket=if(replay==null) entry else null
                    if(ticket!=null && ticket.prepared!==page) {ticket.stop();return@saved}
                    val start=ticket?.started ?: replayStart
                    if(start==0L) {
                        world.clearInteraction()
                        if(ticket!=null) ticket.started=ns else replayStart=ns
                    }
                    val elapsed = if (start == 0L) 0f else (ns - start) / 1e9f
                    val t = if (ticket?.departure != null && trip?.startOnBack == true)
                        ticket.handoff.time(elapsed) else elapsed
                    if(t<4.8f){
                        engine.enter(this@Canvas,if(ticket==null)null else trip,ticket,plane,t,s,ticket?.run ?: replay!!)
                        if(t>=3.5f) { if(ticket!=null) ticket.frame=t else replayTime=t }
                    } else {
                        world.age=t-4.8f
                        world.landing=true
                        world.rightwardLanding = if (ticket?.departure?.rightward == true)
                            page.record.id to page.version else null
                        engine.draw(c,plane,0f,null,false,RealmSlide(0f,false))
                        if(ticket!=null) ticket.landed.complete(true) else review=null
                        ack.complete(Unit)
                    }
                    if(ticket!=null) {
                        ticket.overlay=false
                        ticket.first.complete(Unit)
                    }
                } else {
                    val t=world.age
                    if (restingPhoto) {
                        world.startFrame()
                        plane.paintPlate(c, 1f)
                    } else engine.draw(c,plane,p,other,otherBack,slide)
                    if(com.yujian.ai.BuildConfig.DEBUG && mode==RealmMode.Flip)
                        Log.d("HomeR21","flip $p $t")
                    if(mode==RealmMode.Idle) {
                        if(back && endpoint!=null) {
                            actual.complete(endpoint)
                            legacy?.drawn(legacy.key,endpoint,true,page.image,index,stamp)
                            if(returning!=null) controller?.receivedHome(returning.token,owner,current,record.imageUrl,CardStamp(index,stamp))
                        }
                        ack.complete(Unit)
                    }
                }
            }
        }
        if (restingPhoto && plane != null && !hidden) {
            // The clock only invalidates the refraction band, never the photo
            // or the detail button. Use the same paint path as slide and flip.
            val bandTop = ((h * .663f - 80f) * s).roundToInt() / s
            Canvas(Modifier.offset(y = unit * bandTop).fillMaxWidth().height(unit * 160f)
                .graphicsLayer()) {
                @Suppress("UNUSED_VARIABLE") val frame = now
                drawContext.canvas.nativeCanvas.saved {
                    scale(s, s)
                    translate(0f, -bandTop)
                    plane.paintRim(this, world.now, engine.water)
                }
            }
        }
        val fallbackPhoto=trip?.takeIf { it.key.record==current && it.key.version==record.imageUrl && !it.bitmap.isRecycled }?.bitmap
        if(loading && fallbackPhoto!=null) {
            Image(fallbackPhoto.asImageBitmap(),null,Modifier.fillMaxSize().graphicsLayer { alpha=0.88f },contentScale=ContentScale.Crop)
        }
        if(page!=null && page.image==null) TextButton(onClick={retry++},Modifier.align(Alignment.Center)) {Text("暂无照片 · 重试",color=Color.White)}
        if(loading && fallbackPhoto==null) CircularProgressIndicator(Modifier.align(Alignment.Center).size(26.dp),color=Color.White,strokeWidth=2.dp)
        val enabled=interactive && mode==RealmMode.Idle
        val slideAlpha=1-.85f*(1-abs(1-2*slide.fraction))
        val flipAlpha=1-sm(.14f,.45f,p)+sm(.48f,.84f,p)
        Box(Modifier.fillMaxSize().graphicsLayer { alpha=chrome() }) {
            visible?.mark?.let {
                Image(it.asImageBitmap(),"渔见",Modifier.offset(unit*26,top+unit*2).size(unit*73.5f,unit*45),
                    contentScale=ContentScale.Fit,colorFilter=if(darkInk) ColorFilter.tint(Color(0xff062e34)) else ColorFilter.tint(Color.White))
            }
            Box(Modifier.align(Alignment.TopEnd).padding(end=unit*25.55f,top=top+unit)){avatar(unit*39.3f)}
            Box(Modifier.offset(unit*100,top-unit*10).width(unit*214)){notice()}
        }
        // Record-specific ink and thumbnail travel with their own decoded media.
        // Shared controls remain disabled until the settled card owns the gestures.
        @Composable
        fun cardInk(card: RealmPage?, photoFace: Boolean, offset: Float, opacity: Float) {
            val item = card?.record ?: return
            if (card.image == null) return
            Box(Modifier.offset(unit*offset,0.dp).fillMaxSize().graphicsLayer {
                clip=true
                alpha=info()*flipAlpha*opacity
            }) {
                if (!photoFace) {
                    val radius=RoundedCornerShape(unit*8.25f)
                    Box(Modifier.fillMaxWidth().offset(y=screenHeight*.61f).height(screenHeight*.2f)
                        .background(Brush.verticalGradient(listOf(Color.Transparent,Color(0x47011719),Color.Transparent))))
                    Image(card.image.asImageBitmap(),"鱼获缩略图",Modifier.offset(unit*26,screenHeight*.678f)
                        .size(unit*55,unit*64.85f).shadow(unit*6,radius)
                        .border(unit,Color(0xffffedb5),radius),contentScale=ContentScale.Crop)
                }
                val stampText=formatHomeCardTimestamp(item.capturedAt,item.createdAt).replace("  ",if(photoFace)"\n" else " ")
                Column(Modifier.offset(unit*(if(photoFace)26 else 94),screenHeight*(if(photoFace).145f else .678f))
                    .width(unit*(if(photoFace)226 else 163))) {
                    if(photoFace && item.speciesName.isNotBlank()){
                        com.yujian.ai.ui.recognition.v3.InkSpeciesTitle(item.speciesName,
                                unit * realmPhotoTitleSize(item.speciesName, card.image.width >= card.image.height),
                            topColor=Color.White,bottomColor=Color.White,maxWidthDp=unit.value*202)
                        Spacer(Modifier.height(unit*10))
                        RealmPhotoDate(stampText, unit)
                        Spacer(Modifier.height(unit*13))
                        Box(Modifier.size(unit*27,unit*1.5f).background(Color(0xfff5d692)))
                    } else {
                        Row(verticalAlignment=Alignment.CenterVertically) {
                            RealmInk(item.speciesName,unit*22.4f,Modifier.widthIn(max=unit*133.6f),bold=true)
                            Spacer(Modifier.width(unit*7))
                            TurnHint(unit)
                        }
                        Spacer(Modifier.height(unit*4))
                        RealmInk(stampText,unit*14.15f)
                    }
                }
            }
        }
        if (slide.fraction > 0f && (p > 0f || otherBack)) {
            cardInk(page,p>=.46f,slide.outgoingX,1f)
            cardInk(other?.page,otherBack,slide.incomingX,1f)
        } else {
            cardInk(visible,showBack,0f,slideAlpha)
        }
        Box(Modifier.fillMaxSize().graphicsLayer { alpha=info()*slideAlpha*flipAlpha }) {
            val values=listOf(statistics.speciesCount,statistics.totalCatches,statistics.recordDays)
            val actions=listOf(species,catches,days)
            // The Android system face has a lower cap line than the frozen
            // browser face. Keep the entire three-button row interactive.
            if (showBack) {
                Spacer(Modifier.offset(unit * 19.65f, screenHeight * .695f + unit * 62)
                    .width(unit * 349.77f).height(unit)
                    .background(Brush.horizontalGradient(listOf(Color.Transparent, Color(0x75ffffff),
                        Color(0x59ffffff), Color.Transparent))))
            }
            val statLift = if(showBack) 0.dp else unit*6
            Row(Modifier.offset(unit*(if(showBack) 21f else 58.95f),screenHeight*(if(showBack).695f else .123f))
                .width(unit*(if(showBack)230f else 275.1f)),verticalAlignment=Alignment.CenterVertically) {
                for(i in values.indices) {
                    if(i>0) Spacer(Modifier.offset(y=-statLift).size(unit,unit*15.72f)
                        .background((if(darkInk) Color(0xff073c3f) else Color.White).copy(.32f)))
                    Column(Modifier.weight(1f).clickable(enabled=enabled,onClick=actions[i]),
                        horizontalAlignment=Alignment.CenterHorizontally){
                        RealmInk(values[i].toString(),unit*(if(showBack)23.2f else 27.1f),
                            Modifier.offset(y=-statLift*1.55f),bold=true,dark=darkInk,number=true)
                        Spacer(Modifier.height(screenHeight*.0025f))
                        RealmInk(listOf("鱼种","鱼获","天")[i],unit*13,Modifier.offset(y=-statLift),dark=darkInk)
                    }
                }
            }
            if (realmShowsSchoolSelector(visible?.playable == true, showBack)) {
                val available=companions.isNotEmpty()
                val glass = if (visible === page) world.held ?: visible?.art else visible?.art
                Row(Modifier.align(Alignment.TopEnd).padding(top=screenHeight*.265f,end=unit*25.15f)
                    .height(maxOf(screenHeight*(if(tall).041f else .046f),unit*34.6f))
                    .shadow(unit*5,CircleShape,clip=true)
                    .lakeGlass(glass, tall)
                    .background(Brush.linearGradient(listOf(Color(0x800a3437), Color(0xad052c32))))
                    .border(unit,Brush.verticalGradient(listOf(Color(0xb8ffffff),Color(0x40ffffff),Color(0x7affffff))),CircleShape)
                    .padding(unit*3), horizontalArrangement = Arrangement.spacedBy(unit*3)){
                    for(option in listOf(false,true)) {
                        val chosen=option==(group && available)
                        val active=enabled && (!option || available)
                        SchoolChoice(option,chosen,active,available,unit){
                            pending=null;group=option
                        }
                    }
                }
            }
            if(!showBack) {
                RealmHeading(unit,Modifier.offset(unit*27.5f,screenHeight*(if(tall).27f else .2675f))
                    .testTag("home-realm-sheet").clickable(enabled=enabled,role=Role.Button){mode=RealmMode.Sheet})

            }
            if(!showBack && page?.playable==true && enabled){
                Column(Modifier.align(Alignment.BottomEnd).padding(end=unit*26.33f,bottom=screenHeight*.074f+unit*3)
                    .testTag("home-realm-review").semantics { contentDescription = "新鱼入境，体验群鱼惊散" }.clickable(role=Role.Button) {
                        pending=null;group=true
                        if(!reduced){ world.mix=if(companions.isEmpty())0f else 1f;review=Any() }
                    },horizontalAlignment=Alignment.CenterHorizontally){
                    DiveIcon(unit)
                    Spacer(Modifier.height(unit*5))
                    RealmInk("新鱼入境", unit*13, Modifier.offset(y = -unit*2))
                }
            }
            if(showBack) {
                Column(Modifier.align(Alignment.TopEnd).padding(top=screenHeight*.14f,end=unit*24),
                    horizontalAlignment = Alignment.End) {
                    if (visible?.viewable == true)
                        GlassAction("看鱼境", enabled, glyph = PhotoGlyph.Lake, unit = unit) { turn() }
                    GlassAction("鱼获详情",enabled,waiting = preparing, touch = detailTouch){detail()}
                }
                Box(Modifier.align(Alignment.TopEnd).padding(top=screenHeight*.594f,end=unit*22.4f)) {
                    GlassAction("查看原图", enabled && visible?.image != null,
                        glyph = PhotoGlyph.Expand, unit = unit) { mode=RealmMode.Viewer }
                }
            }
            Row(Modifier.align(Alignment.TopEnd).padding(top=screenHeight*.686f,end=unit*26)
                .clickable(enabled=enabled,onClick=catches).padding(vertical=unit*11),
                verticalAlignment=Alignment.CenterVertically) {
                RealmInk("全部鱼获",unit*14.5f)
                RealmChevron(unit*14,false)
            }
            if(count>1) Row(Modifier.align(Alignment.TopCenter).padding(top=(if (showBack) footer.back else footer.front).dp),
                horizontalArrangement=Arrangement.spacedBy(unit*5.5f)) {
                val mark=if(slide.incoming) adjacent else index
                if(count>12) RealmInk("${mark+1} / $count",unit*12.18f)
                else repeat(count) { i->
                    val weight by animateFloatAsState(if(i==mark) 1f else 0f,tween(300),label="realm page")
                    Box(Modifier.size(unit*(3.93f+11.79f*weight),unit*3.93f)
                        .background(lerp(Color.White.copy(.52f),Color(0xfffff5ce),weight),CircleShape))
                }
            }
        }
        Column(Modifier.align(Alignment.BottomCenter).padding(bottom=shutterInset)
            .graphicsLayer { alpha=chrome() },horizontalAlignment=Alignment.CenterHorizontally) {
            HomeCameraButton(onClick={ if(enabled) identify() },motionState=motion,visualSize=lens,
                touchTargetSize=lens,opticalRatio=1f,modifier=Modifier.testTag("aqua-home-cta-button"))
            Spacer(Modifier.height(screenHeight*.009f))
            RealmInk("拍照识鱼", unit*17.29f, Modifier.offset(y = -unit*4.5f), bold=true)
        }
        if(mode==RealmMode.Viewer && page?.image!=null) FullPhoto(page.image,resolve(record.imageUrl),token){mode=RealmMode.Idle}
        if (mode == RealmMode.Sheet) RealmPicker(owner, records, resolve, token, current, opening,
            close = { opening = null; mode = RealmMode.Idle },
            pick = { pending = null; opening = it })
    }
}

@Composable
private fun Label(text:String,size:Int,strong:Boolean=false,dark:Boolean=false){
    val font=(size/LocalDensity.current.fontScale.coerceAtLeast(1.18f)*1.1f).sp
    Text(text,color=if(dark) Color(0xff073c3f) else Color.White,fontSize=font,lineHeight=font*1.36f,
        fontWeight=if(strong) FontWeight.Bold else FontWeight.Normal,maxLines=if('\n' in text)2 else 1,
        overflow=TextOverflow.Ellipsis,style=LocalTextStyle.current.copy(shadow=if(dark)null else Shadow(Color(0xcc00151a),Offset(0f,2f),7f)))
}

// The photo can already be bound while NavHost is between STARTED and
// RESUMED. The return lease ends at its first draw, before the world clock
// necessarily ticks. A stationary photo must still paint on the next draw.
internal fun realmFrameReady(
    timeNanos: Long, receiving: Boolean, idlePhoto: Boolean, playing: Boolean
): Boolean = timeNanos != 0L || receiving || (idlePhoto && !playing)

/** One gesture on one card. Never carries a navigation or owns the bitmap. */
internal class DetailTouch {
    var held by mutableStateOf(false)
        private set

    fun down() { held = true }
    fun release() { held = false }
}

@Composable
internal fun GlassAction(label:String,enabled:Boolean,
                        waiting:Boolean=false,touch:DetailTouch?=null,
                        glyph: PhotoGlyph? = null, unit: Dp = 1.dp, click:()->Unit){
    val idle = Color(0x620b2631)
    val face = if (touch == null) Modifier.background(idle, CircleShape) else {
        // Invalidate just the button's display list at pointer DOWN. Clickable
        // remains the only owner of click, semantics and gesture cancellation.
        Modifier.graphicsLayer().drawBehind {
            val active = waiting || touch.held
            val radius = size.minDimension / 2f
            drawRoundRect(if (active) Color(0xb9046571) else idle,
                cornerRadius = androidx.compose.ui.geometry.CornerRadius(radius, radius))
            if (active && com.yujian.ai.BuildConfig.DEBUG) {
                Log.d("Detail051", "press:ink waiting=$waiting up=${android.os.SystemClock.uptimeMillis()}")
            }
        }.pointerInput(touch,enabled,waiting) {
            if (!enabled || waiting) return@pointerInput
            awaitEachGesture {
                val pass = androidx.compose.ui.input.pointer.PointerEventPass.Initial
                val down = awaitFirstDown(requireUnconsumed = false, pass = pass)
                try {
                    touch.down()
                    if (com.yujian.ai.BuildConfig.DEBUG) {
                        Log.d("Detail051","press:down event=${down.uptimeMillis} up=${android.os.SystemClock.uptimeMillis()}")
                    }
                    waitForUpOrCancellation(pass)
                } finally {
                    touch.release()
                }
            }
        }
    }
    val inset = when (glyph) {
        PhotoGlyph.Expand -> Modifier.size(unit * 37.73f)
        PhotoGlyph.Lake -> Modifier.padding(horizontal = unit * 13.76f, vertical = unit * 7.07f)
        null -> Modifier.padding(horizontal = 13.dp, vertical = 8.dp)
    }
    Row(Modifier.padding(bottom=6.dp).then(face)
        .border(.8.dp,Color(0xaaffffff),CircleShape).semantics { contentDescription=label }
        .clickable(interactionSource=null,indication=LocalIndication.current,
            enabled=enabled && !waiting,onClick=click).then(inset),
        horizontalArrangement = Arrangement.Center, verticalAlignment = Alignment.CenterVertically) {
        if (glyph != null) RealmPhotoGlyph(glyph, unit)
        if (glyph == PhotoGlyph.Lake) {
            Spacer(Modifier.width(unit * 5.5f))
            RealmInk(label, unit * 14.15f)
        } else if (glyph == null) Label(label,14)
    }
}

@Composable
private fun FullPhoto(preview:android.graphics.Bitmap,url:String?,token:String,close:()->Unit){
    BackHandler(onBack=close)
    var zoom by remember{mutableFloatStateOf(1f)}
    var offset by remember{mutableStateOf(Offset.Zero)}
    val full by produceState(preview,url) {
        value=withContext(decoder){loadAquaGlassPlanSourceBitmap(url,token,2560,2560)} ?: preview
    }
    Box(Modifier.fillMaxSize().background(Color.Black).pointerInput(Unit){
        detectTransformGestures { _,pan,factor,_->
            zoom=(zoom*factor).coerceIn(1f,6f)
            val limit=(zoom-1)*.5f
            offset=Offset((offset.x+pan.x).coerceIn(-size.width*limit,size.width*limit),
                (offset.y+pan.y).coerceIn(-size.height*limit,size.height*limit))
        }
    }) {
        Image(full.asImageBitmap(),"完整原照",Modifier.fillMaxSize().graphicsLayer {
            scaleX=zoom; scaleY=zoom;translationX=offset.x;translationY=offset.y
        },contentScale=ContentScale.Fit)
        Box(Modifier.statusBarsPadding().padding(18.dp)){ GlassAction("关闭",true,click=close) }
    }
}

@Composable
private fun SchoolChoice(group:Boolean,chosen:Boolean,active:Boolean,available:Boolean,unit:Dp,click:()->Unit){
    val interactions=remember { MutableInteractionSource() }
    val pressed by interactions.collectIsPressedAsState()
    val amount by animateFloatAsState(if(chosen)1f else 0f,tween(260),label="school selection")
    val zoom by animateFloatAsState(if(pressed).96f else 1f,tween(100),label="school press")
    Box(Modifier.widthIn(min=unit*57.4f).fillMaxHeight()
        .graphicsLayer {scaleX=zoom;scaleY=zoom;shape=CircleShape;shadowElevation=amount*3}
        .background(Brush.verticalGradient(listOf(Color(0xfffaffff).copy(alpha=amount),
            Color(0xffdaefe9).copy(alpha=amount))),CircleShape)
        .selectable(chosen,interactions,null,active,Role.RadioButton,click)
        .semantics {
            contentDescription=if(group)"群鱼共游" else "单鱼欣赏"
            if(group && !available) stateDescription="暂无其他鱼种的可游鱼获"
        },contentAlignment=Alignment.Center) {
        Text(if(group)"共游" else "单鱼",fontSize=(unit*12.89f).value.sp,fontWeight=FontWeight(550),maxLines=1,
            color=lerp(Color.White.copy(if(group && !available).6f else 1f),Color(0xff0d4c4a),amount))
    }
}

@Composable
private fun DiveIcon(unit:Dp){
    Canvas(Modifier.size(unit*44).shadow(unit*3,CircleShape,clip=true)
        .background(Brush.linearGradient(listOf(Color(0x58e2ffff),Color(0x4c00364e))))
        .border(.8.dp,Color(0x99ffffff),CircleShape)){
        val u=size.width/44
        val line=androidx.compose.ui.graphics.drawscope.Stroke(1.35f*u,cap=StrokeCap.Round)
        val fin=Path().apply {
            moveTo(12*u,24*u);quadraticTo(16*u,14*u,25*u,14*u)
            lineTo(29*u,10*u);lineTo(28*u,16*u);lineTo(32*u,20*u)
            quadraticTo(21*u,16*u,17*u,24*u)
            moveTo(18*u,24*u);quadraticTo(22*u,26*u,27*u,24*u)
            moveTo(10*u,28*u);quadraticTo(22*u,34*u,34*u,28*u)
        }
        drawPath(fin,Color.White,style=line)
        drawCircle(Color.White,u,Offset(10*u,21*u))
        drawCircle(Color.White,.85f*u,Offset(14*u,18*u))
    }
}
