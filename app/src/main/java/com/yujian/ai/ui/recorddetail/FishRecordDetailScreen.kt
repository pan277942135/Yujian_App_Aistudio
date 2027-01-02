package com.yujian.ai.ui.recorddetail

import com.yujian.ai.ui.recognition.v3.GlassNote
import com.yujian.ai.ui.recognition.v3.ImmersiveHeading
import com.yujian.ai.ui.recognition.v3.ImmersiveWindow
import com.yujian.ai.ui.recognition.v3.PhotoDisplayPlan
import androidx.compose.foundation.border
import androidx.compose.ui.semantics.paneTitle
import androidx.compose.ui.graphics.nativeCanvas
import androidx.compose.animation.core.Animatable
import com.yujian.ai.ui.recognition.v3.rememberEdge
import com.yujian.ai.ui.recognition.v3.rememberDetailOptics05
import com.yujian.ai.ui.home.aquaglass.CatchSharedPhotoOverlay
import com.yujian.ai.ui.home.aquaglass.AquaGlassStaticArchiveBackdrop
import com.yujian.ai.ui.recognition.v3.fishBox
import com.yujian.ai.ui.recognition.v3.formTop
import com.yujian.ai.ui.recognition.v3.project
import com.yujian.ai.ui.recognition.v3.rememberPond
import com.yujian.ai.ui.recognition.v3.PondLayer
import com.yujian.ai.ui.feedback.*
import com.yujian.ai.ui.recognition.v3.PageMatte

import com.yujian.ai.ui.recognition.v3.RealmMaster
import com.yujian.ai.ui.home.aquaglass.SavedPhotoFlight
import com.yujian.ai.ui.home.aquaglass.PhotoEndpoint
import androidx.activity.compose.PredictiveBackHandler
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.statusBars
import androidx.compose.foundation.clickable
import androidx.compose.foundation.Canvas
import androidx.compose.ui.draw.clip
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.ui.graphics.Color
import androidx.compose.material3.TextButton
import com.yujian.ai.ui.recognition.v3.RealmArchive
import android.content.Context
import android.graphics.BitmapFactory
import android.provider.Settings
import androidx.compose.animation.animateContentSize
import androidx.compose.animation.core.animate
import androidx.compose.animation.core.tween
import androidx.compose.foundation.interaction.DragInteraction
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.input.nestedscroll.NestedScrollConnection
import androidx.compose.ui.input.nestedscroll.NestedScrollSource
import androidx.compose.ui.input.nestedscroll.nestedScroll
import androidx.compose.ui.unit.Velocity
import kotlinx.coroutines.Job
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.imeAnimationTarget
import androidx.compose.foundation.layout.imeAnimationSource
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.ime
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.gestures.animateScrollBy
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Flip
import androidx.compose.material.icons.rounded.Edit
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import kotlinx.coroutines.flow.first
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.layout.SubcomposeLayout
import androidx.compose.ui.layout.positionInRoot
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.exifinterface.media.ExifInterface
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import com.yujian.ai.catches.BsideStatus
import com.yujian.ai.catches.CatchMemoryMedia
import com.yujian.ai.catches.RemoteCatch
import com.yujian.ai.ui.adaptive.rememberAdaptiveLayoutProfile
import com.yujian.ai.ui.adaptive.rememberSafeDrawingInsets
import com.yujian.ai.ui.designsystem.color.YuJianColors
import com.yujian.ai.ui.designsystem.components.YuJianBackTitleTopBar
import com.yujian.ai.ui.designsystem.components.YuJianGlassCard
import com.yujian.ai.ui.designsystem.components.YuJianIconAction
import com.yujian.ai.ui.designsystem.components.YuJianIconActionFamily
import com.yujian.ai.ui.designsystem.components.YuJianIconActionTone
import com.yujian.ai.ui.designsystem.components.YuJianPrimaryButton
import com.yujian.ai.ui.designsystem.components.YuJianTextAction
import com.yujian.ai.ui.designsystem.glass.YuJianGlassLevel
import com.yujian.ai.ui.designsystem.radius.YuJianRadius
import com.yujian.ai.ui.designsystem.spacing.YuJianSpacing
import com.yujian.ai.ui.designsystem.typography.YuJianTypography
import com.yujian.ai.ui.home.aquaglass.AquaGlassMapsLoadState
import com.yujian.ai.ui.home.aquaglass.CatchDetailTransitionController
import com.yujian.ai.ui.home.aquaglass.CatchDetailTransitionPhase
import com.yujian.ai.ui.home.aquaglass.CatchDetailTransitionTimings
import com.yujian.ai.ui.home.aquaglass.CatchVisualGeometryStore
import com.yujian.ai.ui.home.aquaglass.FishContourMaskBuilder
import com.yujian.ai.ui.home.aquaglass.FishFilmDecision
import com.yujian.ai.ui.home.aquaglass.FishFilmMotion
import com.yujian.ai.ui.home.aquaglass.FishFilmVerification
import com.yujian.ai.ui.home.aquaglass.LocalLanding
import com.yujian.ai.ui.home.aquaglass.WaterPlatesPreloader
import com.yujian.ai.ui.home.aquaglass.rememberAquaGlassFrozenMapsLoadState
import com.yujian.ai.ui.home.aquaglass.resolveAquaGlassCapability
import com.yujian.ai.ui.home.rememberHomeMotionState
import com.yujian.ai.ui.recognition.realm.FishRealmRuntime
import com.yujian.ai.ui.recognition.v3.AquaWater
import com.yujian.ai.ui.recognition.v3.PhotoDisplayPlanner
import com.yujian.ai.ui.recognition.v3.PhotoDisplayRequest
import com.yujian.ai.ui.recognition.v3.PhotoDisplayStage
import com.yujian.ai.ui.recognition.v3.ProtectedEnvelopeSource
import com.yujian.ai.ui.recognition.v3.ProtectedSubjectGeometry
import com.yujian.ai.ui.recognition.v3.ResultFormBudgetSpec
import com.yujian.ai.ui.recognition.v3.WaterFace
import com.yujian.ai.ui.recognition.v3.WaterSeamGeometry
import com.yujian.ai.ui.recognition.v3.WaterPage
import com.yujian.ai.ui.screens.BgContentSurface
import java.io.File
import kotlin.math.roundToInt
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

private const val FishRecordDetailPreferences = "fish_record_detail_v1"

@Composable
fun FishRecordDetailScreen(
    uiState: FishRecordDetailUiState,
    initialSection: String = "",
    imageUrlFor: (RemoteCatch) -> String?,
    bsideUrlFor: (RemoteCatch) -> String?,
    accessToken: String,
    onBack: () -> Unit,
    onRetry: () -> Unit,
    onOpenFishGuide: (RemoteCatch) -> Unit,
    onShare: (RemoteCatch) -> Unit,
    onEditRecord: (RemoteCatch) -> Unit,
    onAddMedia: (RemoteCatch) -> Unit,
    onContinuePhoto: (RemoteCatch) -> Unit,
    onRecordVideo: (RemoteCatch) -> Unit,
    onGenerateMemory: ((RemoteCatch) -> Unit)?,
    onRefreshBsideStatus: suspend (String) -> Boolean,
    fromHome: Boolean = false,
    directSave: SavedPhotoFlight? = null,
    onDirectBox: (PhotoEndpoint) -> Unit = {},
    transitionController: CatchDetailTransitionController? = null,
    onRequestBack: (() -> Unit)? = null,
    ownerScope: String,
    onFirstPhotoDrawn: ((String) -> Unit)? = null,
    mediaMessage: @Composable () -> Unit = {},
    onRemoveMedia: (suspend (RemoteCatch, CatchMemoryMedia) -> Unit)? = null,
    onQuickEdit: (RemoteCatch, CatchEditTarget) -> Unit = { record, _ -> onEditRecord(record) },
    ownsDetailReads: () -> Boolean = { true },
    recordEditor: (@Composable () -> RecordEditor)? = null,
) {
    val configuration = LocalConfiguration.current
    val safeInsets = rememberSafeDrawingInsets()
    val adaptiveProfile = rememberAdaptiveLayoutProfile(
        configuration.screenWidthDp.dp,
        configuration.screenHeightDp.dp,
    )
    val geometry = FishRecordDetailGeometryResolver.resolve(adaptiveProfile)
    val context = LocalContext.current
    val density = LocalDensity.current
    val scope = rememberCoroutineScope()
    val reduceMotion = remember(context) { isSystemReduceMotionEnabled(context) }

    // Continuous Aqua Glass V6 backdrop shared with KF00 Home (never enlarges catch photo as backdrop).
    val mapsLoadState = rememberAquaGlassFrozenMapsLoadState(retryNonce = 0)
    val maps = (mapsLoadState.value as? AquaGlassMapsLoadState.Ready)?.maps
    val capability = remember(maps) { maps?.let(::resolveAquaGlassCapability) }
    val motionState = rememberHomeMotionState()
    val platesVersion by AquaWater.platesVersionFlow.collectAsState()
    LaunchedEffect(context, platesVersion) {
        if (!AquaWater.isPlatesReady()) {
            WaterPlatesPreloader.preload(context.applicationContext, source = "detail_screen")
        }
    }
    var detailRootRect by remember { mutableStateOf<Rect?>(null) }
    var detailHeroBoundsRoot by remember { mutableStateOf<Rect?>(null) }
    var detailHeroVisible by remember { mutableStateOf(true) }
    var detailActiveFace by remember { mutableStateOf(WaterFace.FRONT) }
    var detailMasterReady by remember { mutableStateOf(false) }
    val detailLanding = LocalLanding.current
    val detailLandingPhase = if (detailLanding != null && !detailLanding.cancelled && !reduceMotion) {
        (1f - detailLanding.elapsed / 540f).coerceIn(0f, 1f)
    } else 0f
    val detailWaterFrame = remember(
        detailRootRect,
        detailHeroBoundsRoot,
        detailHeroVisible,
        detailActiveFace,
        detailMasterReady,
        detailLandingPhase,
        platesVersion,
    ) {
        val rootRect = detailRootRect
        val heroRoot = detailHeroBoundsRoot
        if (rootRect != null && heroRoot != null && rootRect.width > 0f && rootRect.height > 0f) {
            // R25.3-05: geometry uses the full un-clipped Hero rect. When the Hero item has
            // left composition, clamp its last known bottom above the viewport so only calm
            // water is drawn instead of fabricating a second offscreen membrane.
            val effectiveHero = if (!detailHeroVisible && heroRoot.bottom > rootRect.top) {
                heroRoot.translate(0f, (rootRect.top - 1f) - heroRoot.bottom)
            } else {
                heroRoot
            }
            WaterSeamGeometry.fromRootRects(effectiveHero, rootRect).toWaterFrame(
                page = WaterPage.DETAIL,
                face = detailActiveFace,
                liftProgress = 1f,
                wavePhase = detailLandingPhase,
                opacity = 1f,
                masterReady = detailMasterReady,
                ownerKey = "detail",
            )
        } else null
    }

    DetailWindow()
    val navPx = WindowInsets.navigationBars.getBottom(density)
    val statusPx = WindowInsets.statusBars.getTop(density)
    val detailImeBottomPx = WindowInsets.ime.getBottom(density)
    LaunchedEffect(detailImeBottomPx, statusPx, navPx) {
        if (com.yujian.ai.BuildConfig.DEBUG)
            android.util.Log.d("DetailLayout", "insets $statusPx $navPx $detailImeBottomPx")
    }
    var lockedDetailSeamYPx by remember { mutableStateOf<Float?>(null) }
    val liveDetailSeamYPx = when {
        detailWaterFrame == null -> null
        !detailHeroVisible -> -1f
        else -> detailWaterFrame.seamYPx
    }
    if (liveDetailSeamYPx != null) {
        lockedDetailSeamYPx = liveDetailSeamYPx
    }
    Box(
        modifier = Modifier
            .fillMaxSize()
            .onGloballyPositioned { coords ->
                val pos = coords.positionInRoot()
                detailRootRect = Rect(
                    left = pos.x,
                    top = pos.y,
                    right = pos.x + coords.size.width,
                    bottom = pos.y + coords.size.height,
                )
            },
    ) {
        // Follow the measured photo while the field keyboard compacts the hero.
        BgContentSurface(
            modifier = Modifier.testTag("detail-aqua-backdrop"),
            seamYPx = lockedDetailSeamYPx,
            followScroll = true,
        )

        when (uiState) {
            FishRecordDetailUiState.Loading -> DetailStateFrame(onRequestBack ?: onBack) {
                LoadingDetailState(geometry.heroHeightDp.dp)
            }
            FishRecordDetailUiState.Empty -> DetailStateFrame(onRequestBack ?: onBack) {
                DetailMessage(
                    message = rfTitle(133) + " · " + rfBody(133),
                    actionLabel = "返回我的鱼获",
                    onAction = onRequestBack ?: onBack,
                )
            }
            is FishRecordDetailUiState.Error -> DetailStateFrame(onRequestBack ?: onBack) {
                DetailMessage(
                    message = rfTitle(134),
                    actionLabel = rfAction(134),
                    onAction = onRetry,
                    secondaryLabel = "返回我的鱼获",
                    onSecondary = onRequestBack ?: onBack,
                )
            }
            is FishRecordDetailUiState.Success -> {
                val record = uiState.record
                val identity05 = listOf(ownerScope, record.id, record.clientRecordId, record.imageUrl)
                val resolvedSourceUrl = imageUrlFor(record)
                val warm = remember(identity05, transitionController?.session?.token) {
                    transitionController?.session?.let {
                        transitionController.localPhoto?.detail(it.token,ownerScope,record)
                    }
                }
                var dimensions051 by remember(identity05) { mutableStateOf(warm?.dimensions) }
                var content051 by remember(identity05) { mutableStateOf(warm?.digest) }
                fun mark051(stage: String) {
                    if (com.yujian.ai.BuildConfig.DEBUG) android.util.Log.d("Detail051",
                        "$stage up=${android.os.SystemClock.uptimeMillis()} cpu=${android.os.SystemClock.currentThreadTimeMillis()}")
                }
                val attachmentRevision by remember(ownerScope, record.id, record.clientRecordId) {
                    RealmArchive.attachmentRevision(ownerScope, record.id, record.clientRecordId)
                }.collectAsState()
                var restored05 by remember(identity05, attachmentRevision) { mutableStateOf(false) }
                var loaded by remember(identity05) { mutableStateOf(warm != null) }
                var acceptedComposition by remember(identity05) { mutableStateOf(warm?.composition) }
                LaunchedEffect(identity05) {
                    if (!ownsDetailReads()) {
                        mark051("read:retired")
                        return@LaunchedEffect
                    }
                    mark051("read:start")
                    if (warm != null) {
                        mark051("read:prefetched")
                        return@LaunchedEffect
                    }
                    val read = withContext(Dispatchers.IO) {
                        mark051("io:start")
                        com.yujian.ai.ui.home.aquaglass.DetailPhotoRead.read(context,ownerScope,record,resolvedSourceUrl)
                    }
                    dimensions051 = read.dimensions
                    content051 = read.digest
                    acceptedComposition = read.composition
                    loaded = true
                    mark051("read:commit")
                }
                val lifecycleOwner = LocalLifecycleOwner.current
                // Seed image aspect from active transition session bitmap if available so hero height
                // matches the aspect bucket on frame 1 without a layout jump.
                val sourceSession = transitionController?.session?.takeIf {
                    it.recordId == record.id && it.ownerScope == ownerScope && it.sourceVersion == record.imageUrl
                }
                DisposableEffect(transitionController, sourceSession?.token, record.id) {
                    val token = sourceSession?.token
                    onDispose {
                        if (token != null) transitionController?.abandonDetail051(record.id, token)
                    }
                }
                val directPhoto = directSave?.takeIf {
                    !it.key.home && it.key.record == record.id && it.key.owner == ownerScope && it.key.version == record.imageUrl
                }
                val original = sourceSession?.bitmap?.takeUnless { it.isRecycled }
                    ?: directPhoto?.bitmap?.takeUnless { it.isRecycled }
                val remoteReceipt = remember(identity05, resolvedSourceUrl, accessToken) {
                    if (ownerScope.startsWith("guest:") || !RealmMaster.enabled) null
                    else com.yujian.ai.ui.components.DetailPhotoReceipt()
                }
                val currentDigest = when {
                    original == null -> remoteReceipt?.digest
                    original === sourceSession?.bitmap ->
                        sourceSession?.takeIf { it.sourceClient == record.clientRecordId }?.sourceDigest
                    else -> directPhoto?.takeIf { it.key.client == record.clientRecordId }?.sourceDigest
                }
                var restoredMaster by remember(identity05, attachmentRevision) { mutableStateOf<RealmMaster?>(null) }
                LaunchedEffect(ownerScope,record.id,record.clientRecordId,record.imageUrl,attachmentRevision) {
                    if (!ownsDetailReads()) {
                        mark051("read:retired")
                        return@LaunchedEffect
                    }
                    mark051("archive:start")
                    if (RealmMaster.enabled) restoredMaster = withContext(Dispatchers.IO) {
                        mark051("archive:io")
                        runCatching {
                            RealmMaster.restore(context,ownerScope,record.id,record.clientRecordId,record.imageUrl)
                        }.onFailure { android.util.Log.w("FishScan","R14_DETAIL_UNAVAILABLE",it) }.getOrNull()
                    }
                    restored05 = true
                    mark051("archive:commit")
                }
                val master = restoredMaster?.takeIf {
                    detailMatchesPhoto(ownerScope, currentDigest, it.spec.owner.sha)
                }
                LaunchedEffect(master) { detailMasterReady = master != null }
                val bsideUrl = if (restoredMaster == null && (remoteReceipt == null || restored05)) bsideUrlFor(record) else null
                val localBsideReady = bsideUrl?.startsWith("file://") == true
                val bsideReady = master != null || localBsideReady || (record.bsideStatus == BsideStatus.READY && !bsideUrl.isNullOrBlank())
                val listState = androidx.compose.runtime.key(ownerScope, record.id, record.clientRecordId, record.imageUrl) { rememberLazyListState() }
                val editor = androidx.compose.runtime.key(ownerScope, record.id, record.clientRecordId, record.imageUrl) {
                    recordEditor?.invoke()
                }
                val anchor = remember(ownerScope, record.id, record.clientRecordId, record.imageUrl) { FlowR2VisualAnchor() }
                // Capture before hiding memory. Re-measuring the shorter edit list can clamp its offset.
                fun captureBrowse() = anchor.capture(listState.firstVisibleItemIndex,
                    listState.firstVisibleItemScrollOffset, listState.layoutInfo.visibleItemsInfo.firstOrNull()?.key)
                fun startWhole() {
                    captureBrowse()
                    onEditRecord(record)
                }
                fun startQuick(target: CatchEditTarget) {
                    captureBrowse()
                    onQuickEdit(record, target)
                }
                val padProgress by androidx.compose.animation.core.animateFloatAsState(
                    if (editor?.padOpen == true) 1f else 0f,
                    tween(if (reduceMotion || editor?.noteActive == true) 0 else 291, easing = DetailCurve),
                    label = "detail keypad",
                )
                val editProgress by androidx.compose.animation.core.animateFloatAsState(
                    if (editor == null) 0f else 1f,
                    tween(if (reduceMotion) 0 else 365, easing = DetailCurve), label = "detail edit",
                )
                val memoryAnchor = "memory:" + record.id
                LaunchedEffect(anchor, editor != null) {
                    if (editor != null) {
                        captureBrowse()
                        listState.scrollToItem(0)
                    } else if (anchor.active) {
                        snapshotFlow { editProgress == 0f && listState.layoutInfo.totalItemsCount >= 3 }.first { it }
                        anchor.take(3, listOf("hero", "story", memoryAnchor))?.let { (item, offset) ->
                            listState.scrollToItem(item, offset)
                        }
                    }
                }
                LaunchedEffect(editor?.padOpen, editor?.noteActive, detailRootRect?.size) {
                    if (editor?.noteActive == true && (detailRootRect?.let { it.width > it.height } == true)) {
                        listState.scrollToItem(1, -statusPx - with(density) { 64.dp.roundToPx() })
                    } else if (editor?.padOpen == true || editor?.noteActive == true) listState.scrollToItem(0)
                }
                var seekMemory by androidx.compose.runtime.saveable.rememberSaveable(ownerScope, record.id) {
        mutableStateOf(initialSection == "memory")
    }
    // Keep the repository list untouched until each independent undo interval expires.
    val hidden = remember(ownerScope, record.id) { androidx.compose.runtime.mutableStateMapOf<String, CatchMemoryMedia>() }
    val unlinking = remember(ownerScope,record.id) { androidx.compose.runtime.mutableStateMapOf<String,Boolean>() }
    val latestRecord by androidx.compose.runtime.rememberUpdatedState(record)
    val latestRemove by androidx.compose.runtime.rememberUpdatedState(onRemoveMedia)
    val memoryKey = "memory:" + record.id
                val revealPreferences = remember(context) {
                    context.getSharedPreferences(FishRecordDetailPreferences, Context.MODE_PRIVATE)
                }
                val revealKey = remember(ownerScope, record.id) { "first_b_reveal_done:$ownerScope:${record.id}" }
                var firstRevealDone by remember(revealKey) {
                    mutableStateOf(revealPreferences.getBoolean(revealKey, false))
                }
                var showingBside by remember(ownerScope, record.id, record.imageUrl) { mutableStateOf(false) }
                var autoRevealStarted by remember(record.id) { mutableStateOf(false) }
                var heroVisible by remember(record.id) { mutableStateOf(false) }
                var pageResumed by remember(record.id, lifecycleOwner) {
                    mutableStateOf(lifecycleOwner.lifecycle.currentState.isAtLeast(Lifecycle.State.RESUMED))
                }
                var bsideImageLoaded by remember(record.id, bsideUrl) { mutableStateOf(false) }
                var bsideUnavailable by remember(record.id, bsideUrl) {
                    mutableStateOf(bsideReady && master == null && bsideUrl.isNullOrBlank())
                }
                var bsideReloadToken by remember(record.id) { mutableStateOf(0) }
                var returningFromBside by remember(record.id) { mutableStateOf(false) }
                var showOriginalViewer by remember(ownerScope, record.id, record.imageUrl) { mutableStateOf(false) }

                // V2.2 real persisted geometry + upright fish cutout + clean locked water realm.
                var filmVerification by remember(record.id, ownerScope, reduceMotion) {
                    mutableStateOf<FishFilmVerification?>(null)
                }
                var cutoutBitmap by remember(record.id, ownerScope) { mutableStateOf<ImageBitmap?>(null) }
                var cleanRealmBitmap by remember(record.id, ownerScope) { mutableStateOf<ImageBitmap?>(null) }
                LaunchedEffect(record.id, ownerScope, resolvedSourceUrl, reduceMotion) {
                    if (!ownsDetailReads()) {
                        mark051("read:retired")
                        return@LaunchedEffect
                    }
                    val result = withContext(Dispatchers.IO) {
                        val localPhoto = resolvedSourceUrl
                            ?.removePrefix("file://")
                            ?.let(::File)
                            ?.takeIf { it.exists() }
                        val v = CatchVisualGeometryStore.verifyAndLoad(
                            context = context,
                            ownerScope = ownerScope,
                            recordId = record.id,
                            clientRecordId = record.clientRecordId,
                            localPhotoFile = localPhoto,
                            reduceMotion = reduceMotion,
                        )
                        if (!RealmMaster.enabled && v.decision == FishFilmDecision.HOME_AND_FLIP && v.record != null) {
                            val rec = v.record
                            val cut = rec.cutoutFilePath?.let { path ->
                                val f = File(path)
                                if (f.exists()) runCatching { BitmapFactory.decodeFile(f.absolutePath)?.asImageBitmap() }.getOrNull()
                                else null
                            }
                            val scene = rec.sceneId?.let { id ->
                                FishRealmRuntime.catalog(context)?.scenes?.firstOrNull { it.id == id }
                            }
                            val realm = scene?.let { s ->
                                runCatching {
                                    context.assets.open("fish_realm/assets/${s.file}").use { stream ->
                                        BitmapFactory.decodeStream(stream)?.asImageBitmap()
                                    }
                                }.getOrNull()
                            }
                            Triple(v, cut, realm)
                        } else {
                            Triple(v, null, null)
                        }
                    }
                    filmVerification = result.first
                    cutoutBitmap = result.second
                    cleanRealmBitmap = result.third
                }

                val request = transitionController?.session
                LaunchedEffect(request?.token, ownerScope, record.id, record.imageUrl, original) {
                    if (com.yujian.ai.BuildConfig.DEBUG && request != null) android.util.Log.i("CatchDetailTransition", "DETAIL_OBSERVE " +
                        "owner=${request.ownerScope == ownerScope} record=${request.recordId == record.id} " +
                        "version=${request.sourceVersion == record.imageUrl} source=${sourceSession != null} " +
                        "bitmap=${original != null} up=${android.os.SystemClock.uptimeMillis()}")
                }
                var intrinsicSizePx by remember(ownerScope, record.id, record.imageUrl) {
                    mutableStateOf<Pair<Int, Int>?>(null)
                }
                var detailProtectedSubject by remember(ownerScope, record.id, record.imageUrl) {
                    mutableStateOf(ProtectedSubjectGeometry())
                }
                LaunchedEffect(identity05, master, filmVerification) {
                    detailProtectedSubject = withContext(Dispatchers.Default) {
                        val currentMaster = master
                        if (currentMaster != null) {
                            PhotoDisplayPlanner.protectedSubjectFromSpec(
                                spec = currentMaster.spec,
                                maskBitmap = currentMaster.raw,
                            )
                        } else {
                            val bytes = filmVerification?.pathBytes
                            val pathBounds = bytes?.let {
                                FishContourMaskBuilder.buildPath(it, 1f, 1f, 0f, 0f)?.let { p ->
                                    android.graphics.RectF().also { rf -> p.computeBounds(rf, true) }
                                }
                            }
                            if (pathBounds != null && pathBounds.width() > 0.005f && pathBounds.height() > 0.005f) {
                                ProtectedSubjectGeometry(
                                    normalizedEnvelope = Rect(
                                        pathBounds.left.coerceIn(0f, 1f),
                                        pathBounds.top.coerceIn(0f, 1f),
                                        pathBounds.right.coerceIn(0f, 1f),
                                        pathBounds.bottom.coerceIn(0f, 1f),
                                    ),
                                    source = ProtectedEnvelopeSource.REAL_MASK,
                                )
                            } else {
                                ProtectedSubjectGeometry()
                            }
                        }
                    }
                }
                val localDims = dimensions051
                val uprightDims = remember(original, localDims, master?.spec, filmVerification?.record, intrinsicSizePx) {
                    val masterSpec = master?.spec
                    val verRecord = filmVerification?.record
                    val cachedIntrinsic = intrinsicSizePx
                    when {
                        original != null && !original.isRecycled -> original.width to original.height
                        masterSpec != null -> masterSpec.uprightWidth to masterSpec.uprightHeight
                        verRecord != null &&
                            verRecord.uprightWidthPx > 0 &&
                            verRecord.uprightHeightPx > 0 ->
                            verRecord.uprightWidthPx to verRecord.uprightHeightPx
                        localDims != null -> localDims.widthPx to localDims.heightPx
                        cachedIntrinsic != null -> cachedIntrinsic
                        else -> null
                    }
                }
                val saved = acceptedComposition?.immersive?.takeIf { w ->
                    localDims?.let { it.widthPx == w.width && it.heightPx == w.height } ?: true
                }
                val fallbackWindow = remember(ownerScope, record.id,record.imageUrl,loaded,
                    identity05,localDims,intrinsicSizePx,record.compositionHint,saved,uprightDims,detailProtectedSubject) {
                    val dims = localDims?.let { it.widthPx to it.heightPx } ?: intrinsicSizePx ?: uprightDims
                    val hint = record.compositionHint?.takeIf { it.isValid && !it.ambiguous && it.confidence >= .45f &&
                        it.coordinateSpace == "DISPLAY_ORIENTED" }
                    if (!loaded || saved != null || dims == null) null else {
                        val main = hint?.let { Rect(it.left,it.top,it.right,it.bottom).fishBox() }
                        val mask = detailProtectedSubject.normalizedEnvelope?.takeIf { detailProtectedSubject.isTrusted }?.fishBox()
                        ImmersiveWindow.auto(dims.first,dims.second,main ?: mask,mask?.takeIf { main != null })
                    }
                }
                // Pending is not a negative detection. A real box or the persisted
                // projection may launch immediately, without waiting for B or alpha.
                val candidate = fallbackWindow?.takeIf { it.primary != null || restored05 }
                val token051 = sourceSession?.token ?: directPhoto?.key?.token
                var selected by remember(identity05, token051) { mutableStateOf<ImmersiveWindow?>(null) }
                val inFlight = transitionController?.hasActiveSessionFor(record.id) == true &&
                    transitionController.phase != CatchDetailTransitionPhase.DETAIL_A
                val improve = remember(identity05, token051) { Animatable(1f) }
                var previous by remember(identity05, token051) { mutableStateOf<ImmersiveWindow?>(null) }
                LaunchedEffect(identity05, token051, saved, candidate, inFlight, editor != null) {
                    val next = candidate ?: return@LaunchedEffect
                    if (saved != null || editor != null) return@LaunchedEffect
                    val current = selected
                    if (current == null) {
                        selected = next
                    } else if (detailUpgrade051(current, next, inFlight)) {
                        if (!reduceMotion) {
                            improve.snapTo(0f)
                            previous = current
                        }
                        selected = next
                    }
                }
                val browse = saved ?: selected ?: candidate
                val before = previous.takeIf { saved == null }
                val amount = if (before == null) 1f else improve.value
                // A restored contour changes the optical key, never a saved projection.
                val planCache = remember(identity05, browse, localDims, safeInsets) {
                    object { var value: PhotoDisplayPlan? = null }
                }
                val fullWidth = geometry.heroWidthDp + 2 * geometry.horizontalMarginDp
                var measured by remember(identity05, token051, browse, safeInsets) { mutableStateOf<PhotoEndpoint?>(null) }

                // Transition reveal channels driven by single root Animatable progress.
                val activeTransition = transitionController?.hasActiveSessionFor(record.id) == true &&
                    transitionController.session?.fallbackFade == false &&
                    transitionController.phase != CatchDetailTransitionPhase.DETAIL_A
                // Restore only this visible guest record, after normal archive and staged lookup.
                LaunchedEffect(identity05,attachmentRevision,restored05,content051,activeTransition,bsideReady) {
                    if (!ownsDetailReads()) {
                        mark051("read:retired")
                        return@LaunchedEffect
                    }
                    val digest=content051 ?: return@LaunchedEffect
                    if (!restored05 || activeTransition || bsideReady || !bsideUrl.isNullOrBlank() ||
                        !RealmMaster.enabled || !ownerScope.startsWith("guest:") ||
                        record.clientRecordId.isNullOrBlank()) return@LaunchedEffect
                    val screen=context.resources.displayMetrics
                    val repaired=restoreVisibleGuest(context,ownerScope,record,digest,attachmentRevision,
                        screen.widthPixels,screen.heightPixels)
                    if(repaired!=null && master==null && repaired.spec.cardHash.isNotBlank())
                        restoredMaster=repaired
                }
                val tProgress = if (activeTransition) transitionController?.progress ?: 1f else 1f
                val metaAlpha = if (activeTransition) CatchDetailTransitionTimings.metaReveal(tProgress) else 1f
                val noteAlpha = if (activeTransition) CatchDetailTransitionTimings.noteReveal(tProgress) else 1f
                val galleryAlpha = if (activeTransition) CatchDetailTransitionTimings.galleryReveal(tProgress) else 1f
                val noteRisePx = with(density) { CatchDetailTransitionTimings.NOTE_RISE_DP.dp.toPx() }
                val galleryRisePx = with(density) { CatchDetailTransitionTimings.GALLERY_RISE_DP.dp.toPx() }
                val suppressHeroPhoto = (transitionController?.suppressesDetailPhoto(record.id) == true && tProgress < 1f) ||
                    (directSave != null && directSave.progress.value < 1f && !directSave.targetDrawn.isCompleted &&
                        com.yujian.ai.ui.home.aquaglass.LocalSaveFlight.current === directSave)
                val fallbackFadeAlpha = if (transitionController?.session?.recordId == record.id) {
                    transitionController.fallbackFadeAlpha
                } else 1f
                var flipMoving by remember(record.id) { mutableStateOf(false) }
                val popTarget = onRequestBack ?: onBack
                val pond = rememberPond(master,listOf(ownerScope,record.id,record.imageUrl),reduceMotion,com.yujian.ai.ui.recognition.v3.SwimPage.DETAIL,record.speciesId)
                var pondAtBack by remember(pond) { mutableStateOf(false) }
                val handleBack: () -> Unit = {
                    if (!returningFromBside && !pond.collapse()) {
                        pond.stop()
                        if (heroVisible && (showingBside || flipMoving)) {
                            returningFromBside = true
                            showingBside = false
                        } else popTarget()
                    }
                }
                PredictiveBackHandler(enabled = !showOriginalViewer && editor == null && (showingBside || flipMoving || returningFromBside)) { events ->
                    try {
                        events.collect { }
                        handleBack()
                    } catch (cancelled: kotlinx.coroutines.CancellationException) {
                        // No navigation or face mutation before gesture commit.
                    }
                }

                DisposableEffect(lifecycleOwner, record.id) {
                    val observer = LifecycleEventObserver { _, event ->
                        when (event) {
                            Lifecycle.Event.ON_RESUME -> pageResumed = true
                            Lifecycle.Event.ON_PAUSE, Lifecycle.Event.ON_STOP -> pageResumed = false
                            else -> Unit
                        }
                    }
                    lifecycleOwner.lifecycle.addObserver(observer)
                    onDispose { lifecycleOwner.lifecycle.removeObserver(observer) }
                }

                LaunchedEffect(listState, record.id) {
                    snapshotFlow {
                        listState.layoutInfo.visibleItemsInfo.any { it.index == 0 }
                    }
                        .distinctUntilChanged()
                        .collect { visible ->
                            heroVisible = visible
                            detailHeroVisible = visible
                            // A recycled LazyColumn hero cannot acknowledge a flip completion.
                            if (!visible) {
                                flipMoving = false
                                if (returningFromBside) {
                                    returningFromBside = false
                                    popTarget()
                                }
                            }
                        }
                }
                LaunchedEffect(showingBside, flipMoving, bsideReady) {
                    detailActiveFace = when {
                        !bsideReady -> WaterFace.FRONT
                        flipMoving -> WaterFace.TURNING
                        showingBside -> WaterFace.BACK
                        else -> WaterFace.FRONT
                    }
                }

                LaunchedEffect(record.id, record.bsideStatus, bsideUrl, master) {
                    if (!bsideReady) {
                        showingBside = false
                        bsideUnavailable = false
                        bsideImageLoaded = false
                    } else if (master == null && bsideUrl.isNullOrBlank()) {
                        showingBside = false
                        bsideUnavailable = true
                        bsideImageLoaded = false
                    } else {
                        bsideUnavailable = false
                        bsideImageLoaded = false
                    }
                }

                // Opening from Home ALWAYS lands on A (`fromHome = true` suppresses auto B-side flip).
                LaunchedEffect(
                    record.id,
                    record.bsideStatus,
                    bsideUrl, master,
                    firstRevealDone,
                    autoRevealStarted,
                    heroVisible,
                    pageResumed,
                    bsideUnavailable,
                    fromHome,
                ) {
                    if (
                        heroVisible && editor == null &&
                        pageResumed &&
                        !bsideUnavailable &&
                        FishRecordDetailPresentation.shouldAutoRevealBside(
                            status = if (bsideReady) BsideStatus.READY else record.bsideStatus,
                            hasAsset = (master != null || !bsideUrl.isNullOrBlank()),
                            firstRevealDone = firstRevealDone,
                            fromHome = fromHome || directSave != null,
                        ) &&
                        !autoRevealStarted
                    ) {
                        autoRevealStarted = true
                        pond.toggle(true, false) { showingBside = it }
                    }
                }

                LaunchedEffect(record.id, showingBside, bsideImageLoaded, heroVisible, pageResumed, firstRevealDone) {
                    if (showingBside && bsideImageLoaded && heroVisible && pageResumed && !firstRevealDone) {
                        withFrameNanos { }
                        if (showingBside && bsideImageLoaded && heroVisible && pageResumed) {
                            revealPreferences.edit().putBoolean(revealKey, true).apply()
                            firstRevealDone = true
                        }
                    }
                }

                LaunchedEffect(record.id, record.bsideStatus, pageResumed) {
                    if (record.bsideStatus == BsideStatus.GENERATING && pageResumed) {
                        for (attempt in 0 until 8) {
                            delay(2_000)
                            if (onRefreshBsideStatus(record.id)) break
                        }
                    }
                }

                var pull by remember(record.id) { mutableFloatStateOf(0f) }
                var springBack by remember(record.id) { mutableStateOf<Job?>(null) }
                val allowPull by rememberUpdatedState(
                    editor == null && pageResumed && !showingBside && !flipMoving && !returningFromBside &&
                        !showOriginalViewer && !activeTransition && !reduceMotion,
                )
                val requestBack by rememberUpdatedState(handleBack)
                fun cancelPull() {
                    springBack?.cancel()
                    springBack = scope.launch {
                        animate(pull, 0f, animationSpec = tween(225)) { value, _ -> pull = value }
                    }
                }
                val flightPending = directPhoto != null && com.yujian.ai.ui.home.aquaglass.LocalSaveFlight.current === directPhoto
    LaunchedEffect(seekMemory, listState, activeTransition, flightPending, editor == null) {
        if (!seekMemory || editor != null || activeTransition || flightPending) return@LaunchedEffect
        snapshotFlow { listState.layoutInfo.totalItemsCount }.first { it >= 3 }
        val layout = listState.layoutInfo
        val item = layout.visibleItemsInfo.firstOrNull { it.key == memoryKey }
        // Seeking the final item by index aims its top at the top of the list.
        // On a nearly full screen this hits the end stop on the first frame.
        val reveal = item?.let {
            memoryRevealOffset(it.offset, it.size, layout.viewportStartOffset,
                layout.viewportEndOffset, layout.afterContentPadding)
        }
        when {
            reveal == 0 -> Unit
            reduceMotion -> listState.scrollToItem(2)
            reveal == null -> listState.animateScrollToItem(2)
            else -> listState.animateScrollBy(reveal.toFloat(), tween(291, easing = DetailCurve))
        }
        snapshotFlow { listState.layoutInfo.visibleItemsInfo.any { item ->
            item.key == memoryKey && item.offset + item.size > 0 && item.offset < listState.layoutInfo.viewportEndOffset
        } }.first { it }
        seekMemory = false
    }
    val pullReturn = remember(record.id, density, listState) {
                    object : NestedScrollConnection {
                        override fun onPreScroll(available: Offset, source: NestedScrollSource): Offset {
                            if (source != NestedScrollSource.UserInput || !allowPull ||
                                listState.canScrollBackward || (pull <= 0f && available.y <= 0f)
                            ) return Offset.Zero
                            springBack?.cancel()
                            val old = pull
                            pull = (pull + available.y).coerceIn(0f, 250f * density.density)
                            return Offset(0f, pull - old)
                        }

                        override suspend fun onPreFling(available: Velocity): Velocity {
                            if (pull <= 0f) return Velocity.Zero
                            val commit = allowPull && shouldReturnFromDetail(
                                pull / density.density, available.y / density.density,
                            )
                            springBack?.cancel()
                            if (commit) requestBack() else cancelPull()
                            return Velocity(0f, available.y)
                        }
                    }
                }
                LaunchedEffect(listState, record.id) {
                    listState.interactionSource.interactions.collect { event ->
                        if (event is DragInteraction.Start) seekMemory = false
            if (event is DragInteraction.Cancel && pull > 0f) cancelPull()
                    }
                }
                for ((id, media) in hidden.toMap()) androidx.compose.runtime.key(ownerScope, record.id, id) {
        LaunchedEffect(media) {
            kotlinx.coroutines.delay(5600L)
            if (mayUnlink(pageResumed, hidden[id], media, latestRecord.memoryMedia)) {
                unlinking[id] = true
                try { latestRemove?.invoke(latestRecord, media) } finally { unlinking.remove(id) }
            }
            hidden.remove(id)
        }
    }
    LaunchedEffect(pageResumed) {
                    if (!pageResumed) {
            hidden.clear()
                        springBack?.cancel()
                        pull = 0f
                    }
                }
                SubcomposeLayout(
                    Modifier.fillMaxSize().nestedScroll(pullReturn).graphicsLayer {
                        translationY = pull
                        val progress = (pull / (240f * density.density)).coerceIn(0f, 1f)
                        scaleX = 1f - 0.10f * progress
                        scaleY = scaleX
                    },
                ) { constraints ->
                    val rootW = constraints.maxWidth.toFloat().coerceAtLeast(1f)
                    val rootH = constraints.maxHeight.toFloat().coerceAtLeast(1f)
                    val safeStartPx = with(density) { safeInsets.start.toPx() }
                    val safeEndPx = with(density) { safeInsets.end.toPx() }
                    val maxContentPx = if (rootW > rootH && rootH < density.density * 500) rootW else with(density) { FishRecordDetailGeometryResolver.MAX_CONTENT_WIDTH_DP.dp.toPx() }
                    val columnWidthPx = (rootW - safeStartPx - safeEndPx).coerceIn(1f, maxContentPx)
                    val dp = density.density
                    val viewport = DetailLayout(columnWidthPx / dp, rootH / dp, navPx / dp)
                    val ime = detailImeBottomPx / dp
                    val bottom = maxOf(viewport.nav, ime, viewport.keypad * padProgress)
                    val editHeight = (viewport.hero(editProgress, padProgress, ime, editor?.noteActive == true) * dp)
                        .roundToInt().coerceAtLeast(1).toFloat()
                    val surface = browse.takeIf { editor == null }
                    val browseHeight = browse?.let {
                        val height = before?.let { old -> old.p + (it.p - old.p) * amount } ?: it.p
                        (height * columnWidthPx / 393).roundToInt().toFloat()
                    } ?: editHeight
                    val maxHeroPx = if (editor == null) browseHeight else browseHeight + (editHeight-browseHeight)*editProgress
                    val fallbackPx = columnWidthPx.roundToInt().coerceAtLeast(1)
                    val dims = uprightDims ?: (fallbackPx to fallbackPx)
                    val request = PhotoDisplayRequest(
                        photoIdentity = record.id,
                        uprightWidthPx = dims.first,
                        uprightHeightPx = dims.second,
                        exifOrientation = localDims?.exifOrientation ?: ExifInterface.ORIENTATION_NORMAL,
                        stage = PhotoDisplayStage.DETAIL_A,
                        availableWidthPx = columnWidthPx,
                        maxAvailableHeightPx = maxHeroPx,
                        minHeroHeightPx = maxHeroPx,
                        protectedSubject = detailProtectedSubject,
                    )
                    val fixedPlan = if (surface != null) {
                        planCache.value?.takeIf { it.viewportWidthPx == columnWidthPx } ?: surface.project(request).also {
                            planCache.value = it
                            if (com.yujian.ai.BuildConfig.DEBUG) android.util.Log.d("B1",
                                "detail saved=${saved!=null} ${surface.level} p=${surface.p} s=${surface.s} x=${surface.x} y=${surface.y} draw=${it.imageDrawRect}")
                        }
                    } else if (editor != null && uprightDims != null) {
                        val sourcePlan = browse?.project(request) ?: acceptedComposition?.let { PhotoDisplayPlanner.solveCanonical(request,it) }
                            ?: PhotoDisplayPlanner.solve(request)
                        val target = sourcePlan.forDetail(maxHeroPx,statusPx+45*dp,dp,browse != null || acceptedComposition != null)
                        if (browse == null) target else {
                            val image = androidx.compose.ui.geometry.lerp(sourcePlan.imageDrawRect,target.imageDrawRect,editProgress)
                            target.copy(imageDrawRect = image, sourceToDisplayOffset = image.topLeft,
                                sourceToDisplayScale = image.width / target.uprightWidthPx)
                        }
                    } else null
                    val detailDisplayPlan = if (before != null && surface != null && fixedPlan != null) {
                        val image = androidx.compose.ui.geometry.lerp(before.project(request).imageDrawRect, fixedPlan.imageDrawRect, amount)
                        fixedPlan.copy(imageDrawRect = image, sourceToDisplayOffset = image.topLeft,
                            sourceToDisplayScale = image.width / fixedPlan.uprightWidthPx)
                    } else fixedPlan
                    val heroHeightDp = with(density) { maxHeroPx.toDp() }
                    val contentPlaceables = subcompose("detail_content") {
                        CompositionLocalProvider(LocalDetailLayout provides viewport, LocalKeyProgress provides padProgress, LocalEditProgress provides editProgress) {
                        // Editing and IME relayout must not evict the unchanged browsing plate.
                            val browsePlan = if (surface != null) fixedPlan else
                                planCache.value?.takeIf { it.viewportWidthPx == columnWidthPx }
                            val backWater = showingBside || pondAtBack || flipMoving
                            val sourceKey = listOf(identity05, content051 ?: original?.generationId, original != null, safeInsets, attachmentRevision)
                            val plate = rememberDetailOptics05(sourceKey, browsePlan, original,
                                master ?: directPhoto?.master?.takeIf {
                                    detailMatchesPhoto(ownerScope, currentDigest, it.spec.owner.sha)
                                }, rootH.roundToInt(), restored05, reduceMotion, backWater)
                            LaunchedEffect(plate != null, before, inFlight) {
                                if (before != null && plate != null && !inFlight) {
                                    improve.animateTo(1f, tween(160))
                                    previous = null
                                }
                            }
                            val shift = if (before != null && surface != null)
                                (before.formTop - surface.formTop) * (1f - amount) * columnWidthPx / 393f else 0f
                            val edge = rememberEdge(original,browsePlan.takeIf { sourceSession != null })
                            val blend = if (activeTransition) CatchDetailTransitionTimings.panelBlend(tProgress) else 1f
                            LaunchedEffect(edge) { if (edge != null) mark051("edge:ready") }
                            // Geometry is authoritative only after global positioning. Report it
                            // in that callback so a measured source does not wait for composition.
                            // Recheck when an unchanged layout receives a new plan or identity.
                            fun publishTarget(pose: PhotoEndpoint) {
                                if (surface != null && sourceSession != null && original != null &&
                                    transitionController?.session?.targetPose != pose && detailDisplayPlan != null && detailDisplayPlan.exifOrientation in 0..8 &&
                                    detailDisplayPlan.sourceCropRect.isFinite && !detailDisplayPlan.sourceCropRect.isEmpty &&
                                    detailDisplayPlan.imageDrawRect.overlaps(detailDisplayPlan.heroRect)) {
                                    mark051("target:measured")
                                    transitionController?.onDetailTargetMeasured(recordId = record.id,
                                        targetRectPx = pose.box, targetCornerPx = pose.top, targetPose = pose,
                                        scope = scope, token = sourceSession.token, version = record.imageUrl)
                                }
                            }
                            LaunchedEffect(measured, token051, detailDisplayPlan?.planId, surface != null, original) {
                                measured?.let { publishTarget(it) }
                            }
                            LaunchedEffect(measured, directPhoto, plate != null) {
                                val pose = measured ?: return@LaunchedEffect
                                // Keep the save source visible until the same UV preview can take it.
                                if (directPhoto != null && plate != null && !directPhoto.targetDrawn.isCompleted) {
                                    directPhoto.measured(directPhoto.key, pose, true, -1, "detail")
                                }
                            }
                            Box(Modifier.fillMaxSize().detailBounds("root")
                                .then(if (surface != null) Modifier.background(androidx.compose.ui.graphics.Brush.verticalGradient(
                                    listOf(Color(0xff527e82),Color(0xffc9f5ef),Color(0xffb3e5e5)))) else Modifier)) {
                                if (surface != null && plate != null) {
                                    // The lower plate stays mounted even if the list recycles its hero.
                                    Canvas(Modifier.align(Alignment.TopCenter).size((columnWidthPx/dp).dp,(rootH/dp).dp)) {
                                        val seam = (surface.formTop*columnWidthPx/393f + shift).roundToInt().toFloat()
                                        val offset = if (listState.firstVisibleItemIndex == 0)
                                            listState.firstVisibleItemScrollOffset.toFloat().coerceAtMost(seam) else seam
                                        val c = drawContext.canvas.nativeCanvas
                                        val mark = c.save()
                                        c.clipRect(0f,seam-offset,size.width,size.height)
                                        c.translate(0f,seam-offset)
                                        c.scale(1f,1f+offset/(rootH-seam).coerceAtLeast(1f))
                                        c.translate(0f,shift-seam)
                                        plate.draw(c,backWater,blend)
                                        c.restoreToCount(mark)
                                    }
                                }
                                if (activeTransition && sourceSession != null && transitionController != null) {
                                    if (blend < 1f) AquaGlassStaticArchiveBackdrop(Modifier.fillMaxSize().alpha(1f-blend))
                                    CatchSharedPhotoOverlay(transitionController,detailPlan=detailDisplayPlan,
                                        detailEdge=edge,localToken=sourceSession.token,localProgress=tProgress)
                                }
                                val toggleFace: () -> Unit = {
                                if (editor == null && !returningFromBside && !activeTransition && !showOriginalViewer)
                                    pond.toggle(pond.returning || !showingBside,pondAtBack && !flipMoving) { showingBside=it }
                            }
                            val openViewer: (() -> Unit)? =
                                if (editor != null || returningFromBside || activeTransition) null
                                else ({ pond.cancelTap(); showOriginalViewer = true })
                            @Composable fun heroMedia() {
                                    FishRecordHeroCard(
                                        record = record,
                                        separateMetadata = true,
                                        onDismissInput = editor?.hideInput,
                                        onQuickEdit = { if (!flipMoving) startQuick(it) },
                                        imageUrl = resolvedSourceUrl,
                                        bsideUrl = bsideUrl,
                                        showBside = showingBside && !bsideUnavailable,
                                        canFlip = bsideReady &&
                                            (master != null || !bsideUrl.isNullOrBlank()) &&
                                            !bsideUnavailable,
                                        bsideReloadToken = bsideReloadToken,
                                        accessToken = accessToken,
                                        onIntrinsicSize = { width, height ->
                                            if (width > 0 && height > 0) intrinsicSizePx = width to height
                                        },
                                        heroHeight = heroHeightDp,
                                        heroWidthDp = fullWidth,
                                        fontScale = adaptiveProfile.fontScale,
                                        suppressPhoto = suppressHeroPhoto,
                                        metaAlpha = metaAlpha,
                                        reduceMotion = reduceMotion,
                                        verification = filmVerification,
                                        master = master,
                                        cleanRealmBitmap = master?.background?.asImageBitmap() ?: cleanRealmBitmap,
                                        cleanRealmCrop = filmVerification?.record?.sceneCrop,
                                        cutoutBitmap = master?.raw?.asImageBitmap() ?: cutoutBitmap,
                                        fallbackFadeAlpha = fallbackFadeAlpha,
                                        onEdit = { if (!flipMoving) startWhole() },
                                        owner = ownerScope,
                                        original = original,
                                        detailReceipt = remoteReceipt,
                                        pond = pond,
                                        restoring = returningFromBside,
                                        onMotion = { moving, atFront ->
                                            flipMoving = moving
                                            pondAtBack = !moving && !atFront
                                            if (!moving && atFront && returningFromBside) {
                                                returningFromBside = false
                                                popTarget()
                                            }
                                        },
                                        onFlip = toggleFace,
                                        onBsideLoadResult = { loaded ->
                                            if (showingBside) {
                                                if (loaded) {
                                                    bsideImageLoaded = true
                                                } else {
                                                    bsideImageLoaded = false
                                                    bsideUnavailable = true
                                                    showingBside = false
                                                }
                                            }
                                        },
                                        onTargetPhotoRectChanged = { rectPx, cornerPx ->
                                            if (detailDisplayPlan == null) return@FishRecordHeroCard
                                            detailHeroBoundsRoot = rectPx
                                            val pose = PhotoEndpoint.fromPlan(
                                                box = rectPx,
                                                radius = cornerPx,
                                                plan = detailDisplayPlan,
                                                membraneAlpha = if (surface == null) 1f else 0f,
                                            )
                                            measured = pose
                                            if (transitionController?.phase == CatchDetailTransitionPhase.PREPARE) {
                                                publishTarget(pose)
                                            }
                                            onDirectBox(pose)
                                        },
                                        onFirstPhotoDrawnWithVersion = { version ->
                                            if (version == record.imageUrl) {
                                                onFirstPhotoDrawn?.invoke(record.id)
                                                transitionController?.onDetailFirstPhotoDrawn(record.id, version, sourceSession?.token)
                                                val box = measured
                                                if (directPhoto != null && box != null && original != null) {
                                                    directPhoto.drawn(
                                                        directPhoto.key.copy(owner = ownerScope, record = record.id, version = version, home = false),
                                                        box, true, original,
                                                    )
                                                }
                                            }
                                        },
                                        waterFrame = null,
                                        enableForegroundWaterMembrane = false,
                                        displayPlan = detailDisplayPlan,
                                        protectedSubject = detailProtectedSubject,
                                        viewportWidthPx = detailRootRect?.width ?: rootW,
                                        viewportHeightPx = detailRootRect?.height ?: rootH,
                                        exifOrientation = localDims?.exifOrientation ?: ExifInterface.ORIENTATION_NORMAL,
                                        onOpenOriginal = openViewer,
                                    )
                                }
                            LazyColumn(
                                modifier = Modifier
                                    .fillMaxHeight()
                                    .widthIn(max = (maxContentPx / dp).dp)
                                    .fillMaxWidth()
                                    .align(Alignment.TopCenter)
                                    .padding(bottom = bottom.dp)
                                    .padding(start = safeInsets.start, end = safeInsets.end),
                                state = listState,
                                contentPadding = PaddingValues(
                                    top = 0.dp,
                                    bottom = (if (editor == null) geometry.bottomContentPaddingDp else 0).dp,
                                ),

                            ) {
                                item(key = "hero") {
                                    Column(Modifier.fillMaxWidth()) {
                                        if (surface != null) {
                                            val info = FishRecordDetailPresentation.heroMetadata(record)
                                            val date = FishRecordEditTime.presentation(record.capturedAt)?.dateTime
                                                ?.replace("年","-")?.replace("月","-")?.replace("日","")
                                                ?: FishRecordDetailPresentation.capturedAt(record).orEmpty()
                                            fun open(target: CatchEditTarget) {
                                                if (!flipMoving && !activeTransition) startQuick(target)
                                            }
                                            Box(Modifier.fillMaxWidth().height(((surface.formTop*columnWidthPx/393f + shift)/dp).dp)) {
                                                heroMedia()
                                                Canvas(Modifier.fillMaxSize()) {
                                                    val c = drawContext.canvas.nativeCanvas
                                                    val mark = c.save()
                                                    c.clipRect(0f,0f,size.width,size.height)
                                                    c.translate(0f, shift)
                                                    plate?.draw(c,backWater,blend)
                                                    c.restoreToCount(mark)
                                                }
                                                ImmersiveHeading(surface,info.speciesName,
                                                    Modifier.fillMaxSize().alpha(metaAlpha)
                                                        .graphicsLayer { translationY = shift },
                                                    { open(CatchEditTarget.SPECIES) },result04=true)
                                            }
                                            DetailFacts05(record.lengthCm?.toString(),record.weightKg?.toString(),
                                                info.location.orEmpty(),date,Modifier.alpha(metaAlpha),::open)
                                        } else {
                                            if (editor == null) Box(Modifier.fillMaxWidth().alpha(0f)) { heroMedia() }
                                            else heroMedia()
                                            if (editor != null)
                                                FishRecordMetadata(
                                                    editor?.preview ?: record, fullWidth, metaAlpha, { startWhole() },
                                                    editor = editor,
                                                    onQuickEdit = { target ->
                                                        if (!flipMoving && !activeTransition) {
                                                            if (editor == null) startQuick(target) else editor.choose(target)
                                                        }
                                                    },
                                                )
                                        }
                                    }
                                }
                                item(key = "story") {
                                    Box(
                                        Modifier.padding(horizontal = ((if (editor != null) 20 else 14) * viewport.scale).dp)
                                            .graphicsLayer {
                                                alpha = noteAlpha
                                                translationY = (1f - noteAlpha) * noteRisePx
                                            },
                                    ) {
                                        if (editor != null) Column { editor.note() }
                                        else {
                                            val editStory = { if (!flipMoving) startQuick(CatchEditTarget.STORY) }
                                            GlassNote(Modifier.testTag("detail_note_edit_button"),editStory,false,result04=true) {
                                                Text(FishRecordDetailPresentation.story(record) ?: "记录这一刻的感受…",
                                                    Modifier.weight(1f).clickable(onClick = editStory).padding(vertical = 10.dp),
                                                    maxLines = 1,overflow = androidx.compose.ui.text.style.TextOverflow.Ellipsis,
                                                    color = androidx.compose.ui.graphics.Color(0xff063e45))
                                            }
                                        }
                                    }
                                }
                                if (editor == null) {
                                    item(key = memoryKey) {
                                        Box(
                                            modifier = Modifier.padding(horizontal = geometry.horizontalMarginDp.dp).graphicsLayer {
                                                alpha = galleryAlpha
                                                translationY = (1f - galleryAlpha) * galleryRisePx
                                            },
                                        ) {
                                            androidx.compose.foundation.layout.Column {
                            mediaMessage()
                        hidden.keys.toList().forEachIndexed { index, id ->
                                androidx.compose.material3.TextButton(enabled = id !in unlinking, onClick = { if (id !in unlinking) hidden.remove(id) },
                                    modifier = Modifier.testTag("memory_undo_remove_button")) {
                                    Text("待移除影像 " + (index + 1) + " · 撤回")
                                }
                            }
                            FishMediaPicker(
                            media = record.memoryMedia.filterNot { it.id in hidden },
                            onRemove = onRemoveMedia?.let { { media -> if (media.id !in hidden) hidden[media.id] = media } },
                                                onAddPhotosOrVideos = { onAddMedia(record) },
                                                onContinuePhoto = { onContinuePhoto(record) },
                                                onRecordVideo = { onRecordVideo(record) },
                                                fontScale = adaptiveProfile.fontScale,
                                            )
                        }
                                        }
                                    }
                                }
                            }
                            Box(Modifier.align(Alignment.BottomCenter).padding(start = safeInsets.start, end = safeInsets.end)) {
                                DetailKeypad(editor, if (ime > viewport.nav) 0f else padProgress)
                            }
                            PondLayer(pond,showingBside && pondAtBack && !flipMoving,
                                !showingBside && !flipMoving && !pondAtBack,
                                editor==null && !showOriginalViewer && pageResumed && !activeTransition &&
                                    !suppressHeroPhoto && !returningFromBside && heroVisible && !bsideUnavailable,
                                detailHeroBoundsRoot,detailRootRect,detailDisplayPlan,toggleFace,{ openViewer?.invoke() })
                            Box(modifier = Modifier.alpha(metaAlpha)) {
                                    if (bsideUnavailable && master == null && record.bsideStatus == BsideStatus.READY &&
                    !bsideUrl.isNullOrBlank() && editor == null && !activeTransition) {
                    RfBar(rfTitle(160),rfAction(160),{
                        bsideUnavailable = false
                        showingBside = true
                    },Modifier.align(androidx.compose.ui.Alignment.TopCenter).padding(top=88.dp,start=16.dp,end=16.dp))
                }
                FishRecordDetailTopBar(
                                    onBack = editor?.close ?: handleBack,
                                    editor = editor,
                                    onEdit = { if (!flipMoving && !activeTransition) startWhole() },
                                    onOpenFishGuide = { onOpenFishGuide(record) },
                                    onShare = { onShare(record) },
                                    recordId = record.id,
                                    backFace = showingBside,
                                    onToggle = toggleFace.takeIf { heroVisible && bsideReady && !bsideUnavailable &&
                                        (master != null || !bsideUrl.isNullOrBlank()) },
                                    onFull = openViewer,
                                )
                            }
                        }
                        }
                    }.map { it.measure(constraints) }
                    layout(constraints.maxWidth, constraints.maxHeight) {
                        contentPlaceables.forEach { it.placeRelative(0, 0) }
                    }
                }
                if (showOriginalViewer) {
                    var failures by remember(ownerScope, record.id, record.imageUrl, showingBside, bsideUrl, resolvedSourceUrl) {
                        mutableStateOf(emptySet<String>())
                    }
                    val media = detailMedia(
                        back = showingBside,
                        hasMaster = master != null,
                        bsideUrl = bsideUrl,
                        resolvedSourceUrl = resolvedSourceUrl,
                        hasLivePreview = original != null && !original.isRecycled,
                        failed = failures,
                    )
                    com.yujian.ai.ui.recognition.v3.FullScreenOriginalPhotoViewer(
                        onDismiss = { showOriginalViewer = false },
                        contentDescription = "${FishRecordDetailPresentation.heroMetadata(record).speciesName} 原照",
                        bitmap = original?.takeIf { media == DetailMedia.Preview && !it.isRecycled }?.asImageBitmap(),
                        realm = master.takeIf { media == DetailMedia.Master },
                        renderRealm = media == DetailMedia.Master,
                        customContent = if (media == DetailMedia.Missing) {
                            { modifier ->
                                Box(modifier, contentAlignment = androidx.compose.ui.Alignment.Center) {
                                    com.yujian.ai.ui.components.FishPhotoErrorPlaceholder()
                                }
                            }
                        } else if (media is DetailMedia.Url) {
                            { mediaModifier ->
                                com.yujian.ai.ui.components.RemoteImage(
                                    url = media.value,
                                    cacheIdentity = "$ownerScope:${record.id}:${record.imageUrl}:$showingBside",
                                    onLoadResult = { if (!it) failures = failures + media.value },
                                    authToken = accessToken,
                                    modifier = mediaModifier.testTag("fullscreen_original_photo_image"),
                                    contentDescription = "${FishRecordDetailPresentation.heroMetadata(record).speciesName} 原照",
                                    contentScale = androidx.compose.ui.layout.ContentScale.Fit,
                                    smartFishPhoto = false,
                                    fishPhotoSourceVersion = record.id,
                                    placeholder = { com.yujian.ai.ui.components.FishPhotoErrorPlaceholder() },
                                )
                            }
                        } else null,
                    )
                }
            }
        }
    }
}

@Composable
private fun DetailStateFrame(onBack: () -> Unit, content: @Composable () -> Unit) {
    val safeInsets = rememberSafeDrawingInsets()
    Column(modifier = Modifier.fillMaxSize()) {
        YuJianBackTitleTopBar(title = "鱼获详情", onBack = onBack)
        Box(
            modifier = Modifier
                .weight(1f)
                .fillMaxWidth()
                .padding(
                    start = safeInsets.start + YuJianSpacing.md,
                    end = safeInsets.end + YuJianSpacing.md,
                    bottom = safeInsets.bottom,
                ),
            contentAlignment = Alignment.Center,
        ) {
            content()
        }
    }
}

@Composable
private fun LoadingDetailState(heroHeight: Dp) {
    Column(
        modifier = Modifier.fillMaxWidth().verticalScroll(rememberScrollState()),
        verticalArrangement = Arrangement.spacedBy(YuJianSpacing.md),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .height(heroHeight)
                .background(YuJianColors.MistBlueGray.copy(alpha = 0.18f), YuJianRadius.heroCard),
        )
        YuJianGlassCard(modifier = Modifier.fillMaxWidth()) {
            Column(verticalArrangement = Arrangement.spacedBy(YuJianSpacing.xs)) {
                Box(
                    modifier = Modifier
                        .fillMaxWidth(0.42f)
                        .height(18.dp)
                        .background(YuJianColors.MistBlueGray.copy(alpha = 0.24f), YuJianRadius.pill),
                )
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(14.dp)
                        .background(YuJianColors.MistBlueGray.copy(alpha = 0.16f), YuJianRadius.pill),
                )
            }
        }
        Text("正在打开这条鱼获…", style = YuJianTypography.caption, color = YuJianColors.MistBlueGray)
    }
}

@Composable
private fun AboutCatchSection(story: String?, onEdit: () -> Unit) {
    Column(Modifier.fillMaxWidth()) {
        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
            Text("鱼获手记", modifier = Modifier.weight(1f), style = YuJianTypography.sectionTitle)
            YuJianIconAction(
                icon = Icons.Rounded.Edit,
                contentDescription = "编辑手记",
                onClick = onEdit,
                modifier = Modifier.testTag("detail_note_edit_button"),
                family = YuJianIconActionFamily.UTILITY, tone = YuJianIconActionTone.ON_LIGHT,
            )
        }
        Text(
            text = story ?: "记录这一刻的感受…",
            modifier = Modifier.fillMaxWidth().heightIn(min = 56.dp)
                .background(Color(0x80FFFFFF), RoundedCornerShape(10.dp))
                .clickable(onClick = onEdit).padding(horizontal = 14.dp, vertical = 10.dp),
            style = YuJianTypography.body.copy(fontSize = 14.sp, lineHeight = 22.sp),
            color = if (story == null) YuJianColors.MistBlueGray else YuJianColors.DeepInk,
        )
    }
}

@Composable
internal fun FishRecordDetailTopBar(
    onBack: () -> Unit,
    onOpenFishGuide: () -> Unit,
    onShare: () -> Unit,
    onToggle: (() -> Unit)?,
    onFull: (() -> Unit)?,
    backFace: Boolean,
    recordId: String,
    editor: RecordEditor?,
    onEdit: () -> Unit,
) {
    var menu by remember(recordId) { mutableStateOf(false) }
    val bar = if (editor == null) Modifier.semantics { paneTitle = "鱼获详情" } else Modifier
    Column(bar.fillMaxWidth().background(androidx.compose.ui.graphics.Brush.verticalGradient(
        listOf(Color(if (editor == null) 0x62092A30 else 0xCD092A30),Color.Transparent))).statusBarsPadding()
        .padding(top = 5.dp, bottom = 14.dp)) {
        BoxWithConstraints(Modifier.fillMaxWidth().heightIn(min = 56.dp).padding(start = 2.dp, end = 12.dp)) {
            val whole = editor?.whole == true
            val room = 75.dp
            val showInlineToggle = maxWidth >= 200.dp
            if (editor != null) Text(if (whole) "编辑鱼获" else "鱼获详情", color = Color.White,
                fontWeight = FontWeight.Bold, fontSize = 19.sp,
                textAlign = TextAlign.Center, maxLines = 1, overflow = TextOverflow.Ellipsis,
                modifier = Modifier.align(Alignment.Center).padding(horizontal = room).detailBounds("title"))
            if (editor != null) {
                TextButton(onClick = onBack, modifier = Modifier.align(Alignment.CenterStart).testTag("fish_record_cancel_button")) {
                    Text("取消", color = Color.White, fontSize = 17.sp)
                }
                Box(Modifier.align(Alignment.CenterEnd).size(75.dp, 48.dp)
                    .testTag("fish_record_save_button").clickable(enabled = editor.enabled, role = androidx.compose.ui.semantics.Role.Button,
                        onClick = editor.save), contentAlignment = Alignment.Center) {
                    Box(Modifier.size(69.dp, 36.dp).detailBounds("save").alpha(if (editor.enabled) 1f else .65f)
                        .background(Color(0xFFFFE9AE), RoundedCornerShape(20.dp)), contentAlignment = Alignment.Center) {
                        Text("保存", color = Color(0xFF084444), fontWeight = FontWeight.Bold, fontSize = 17.sp)
                    }
                }
            } else {
                androidx.compose.material3.IconButton(onClick = onBack, modifier = Modifier.align(Alignment.CenterStart)) {
                    Text("‹", fontSize = 32.sp, color = Color.White, modifier = Modifier.semantics { contentDescription = "返回" })
                }
                Row(Modifier.align(Alignment.CenterEnd), verticalAlignment = Alignment.CenterVertically) {
                    val pill = RoundedCornerShape(19.dp)
                    if (showInlineToggle) Box(Modifier.size(86.dp,48.dp),contentAlignment = Alignment.Center) {
                        if (onToggle != null) Box(Modifier.fillMaxSize().testTag("detail_flip_button")
                            .clickable(role = androidx.compose.ui.semantics.Role.Button,onClick = onToggle)
                            .semantics { contentDescription = if (backFace) "切回鱼获照片" else "查看水下鱼境" },
                            contentAlignment = Alignment.Center) {
                            Box(Modifier.size(78.dp,35.dp).background(Color(0x65052530),pill)
                                .border(1.dp,Color(0x7dffffff),pill),contentAlignment = Alignment.Center) {
                                Text(if (backFace) "原照 ⇄" else "鱼境 ⇄",color = Color.White,
                                    fontSize = (16f/LocalDensity.current.fontScale.coerceAtLeast(1f)).sp,maxLines=1)
                            }
                        }
                    }
                Box {
                    androidx.compose.material3.IconButton(onClick = { menu = true },
                        modifier = Modifier.testTag("detail_more_button").semantics { contentDescription = "更多" }) {
                        Canvas(Modifier.size(35.dp).background(Color(0x65052530),pill).border(1.dp,Color(0x7dffffff),pill)) {
                            for (i in -1..1) drawCircle(Color.White, 2.dp.toPx(), center + Offset(i * 7.dp.toPx(), 0f))
                        }
                    }
                    androidx.compose.material3.DropdownMenu(expanded = menu, onDismissRequest = { menu = false },
                        shape = RoundedCornerShape(15.dp), modifier = Modifier.width(136.dp).detailBounds("menu")) {
                        if (!showInlineToggle && onToggle != null) androidx.compose.material3.DropdownMenuItem(
                            text = { Text(if (backFace) "原照" else "鱼境") }, onClick = { menu = false; onToggle() })
                        androidx.compose.material3.DropdownMenuItem(
                            text = { Text("编辑") }, onClick = { menu = false; onEdit() })
                        if (onFull != null) androidx.compose.material3.DropdownMenuItem(
                            text = { Text("全屏查看") }, onClick = { menu = false; onFull() })
                        androidx.compose.material3.DropdownMenuItem(text = { Text("鱼鉴") },
                            modifier = Modifier.testTag("detail_guide_button"), onClick = { menu = false; onOpenFishGuide() })
                        androidx.compose.material3.DropdownMenuItem(text = { Text("分享") },
                            modifier = Modifier.testTag("detail_share_button"), onClick = { menu = false; onShare() })
                    androidx.compose.material3.DropdownMenuItem(enabled = false,
                        text = { Text("删除鱼获 · 暂不可用") }, onClick = {})
                    }
                }
            }
        }
        }
        editor?.error?.let { Text(it, color = Color.White,
            modifier = Modifier.background(Color(0xDC084444)).padding(10.dp)) }
    }
}

@Composable
private fun DetailMessage(
    message: String,
    actionLabel: String,
    onAction: () -> Unit,
    secondaryLabel: String? = null,
    onSecondary: (() -> Unit)? = null,
) {
    Column(
        modifier = Modifier.fillMaxWidth(),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(YuJianSpacing.sm),
    ) {
        Text(
            message,
            style = YuJianTypography.body,
            color = YuJianColors.DeepInk,
            textAlign = TextAlign.Center,
        )
        YuJianPrimaryButton(
            text = actionLabel,
            onClick = onAction,
            modifier = Modifier.padding(horizontal = YuJianSpacing.xs),
        )
        if (secondaryLabel != null && onSecondary != null) {
            YuJianTextAction(text = secondaryLabel, onClick = onSecondary)
        }
    }
}

private fun isSystemReduceMotionEnabled(context: Context): Boolean = runCatching {
    val scale = Settings.Global.getFloat(
        context.contentResolver,
        Settings.Global.ANIMATOR_DURATION_SCALE,
        1f,
    )
    scale <= 0.01f
}.getOrDefault(false)

internal fun shouldReturnFromDetail(distanceDp: Float, velocityDpPerSecond: Float): Boolean =
    distanceDp > 120f || distanceDp > 36f && velocityDpPerSecond > 870f


internal fun mayUnlink(resumed: Boolean, pending: CatchMemoryMedia?, media: CatchMemoryMedia,
                       current: List<CatchMemoryMedia>) =
    resumed && pending == media && current.any { it == media }

internal fun detailUpgrade051(old: ImmersiveWindow, next: ImmersiveWindow, flying: Boolean): Boolean =
    !flying && old.level == "L4" && next.level != "L4" && next.valid() &&
        old.width == next.width && old.height == next.height && next.primary != null && next.cover > old.cover

// RealmArchive verifies guest file bytes during resolve. Remote records also need
// the exact bytes used by this detail, even when the server reused the URL.
internal fun detailMatchesPhoto(owner: String, displayed: String?, archived: String): Boolean =
    owner.startsWith("guest:") || (owner.isNotBlank() && archived.length == 64 && displayed == archived)
