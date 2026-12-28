package com.yujian.ai.ui.recorddetail
import com.yujian.ai.ui.recognition.v3.rememberPond
import com.yujian.ai.ui.recognition.v3.PondLayer
import com.yujian.ai.ui.feedback.*
import com.yujian.ai.ui.recognition.v3.PageMatte

import com.yujian.ai.ui.recognition.v3.RealmMaster
import com.yujian.ai.ui.home.aquaglass.SavedPhotoFlight
import com.yujian.ai.ui.home.aquaglass.PhotoEndpoint
import com.yujian.ai.ui.home.aquaglass.SaveDestinationKey
import androidx.activity.compose.PredictiveBackHandler
import androidx.compose.foundation.layout.imePadding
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
import androidx.compose.foundation.layout.IntrinsicSize
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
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
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Edit
import androidx.compose.material.icons.rounded.MenuBook
import androidx.compose.material.icons.rounded.Share
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.material3.minimumInteractiveComponentSize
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
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.layout.SubcomposeLayout
import androidx.compose.ui.layout.positionInRoot
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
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
import com.yujian.ai.ui.designsystem.components.YuJianPinnedCenterTitleTopBar
import com.yujian.ai.ui.designsystem.components.YuJianPrimaryButton
import com.yujian.ai.ui.designsystem.components.YuJianTextAction
import com.yujian.ai.ui.designsystem.glass.YuJianGlassLevel
import com.yujian.ai.ui.designsystem.radius.YuJianRadius
import com.yujian.ai.ui.designsystem.spacing.YuJianSpacing
import com.yujian.ai.ui.designsystem.typography.YuJianTypography
import com.yujian.ai.ui.home.aquaglass.AquaGlassBackdrop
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
import com.yujian.ai.ui.recognition.v3.LocalPhotoDimensionsReader
import com.yujian.ai.ui.recognition.v3.PhotoDisplayPlanner
import com.yujian.ai.ui.recognition.v3.PhotoDisplayRequest
import com.yujian.ai.ui.recognition.v3.PhotoDisplayStage
import com.yujian.ai.ui.recognition.v3.ProtectedEnvelopeSource
import com.yujian.ai.ui.recognition.v3.ProtectedSubjectGeometry
import com.yujian.ai.ui.recognition.v3.ResultFormBudgetSpec
import com.yujian.ai.ui.recognition.v3.ResultSurfaceInfoPolicy
import com.yujian.ai.ui.recognition.v3.WaterFace
import com.yujian.ai.ui.recognition.v3.WaterFrame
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
    inlineEditor: (@Composable (Int) -> Unit)? = null,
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

    val detailImeBottomPx = WindowInsets.ime.getBottom(density)
    var lockedDetailSeamYPx by remember { mutableStateOf<Float?>(null) }
    val liveDetailSeamYPx = when {
        detailWaterFrame == null -> null
        !detailHeroVisible -> -1f
        else -> detailWaterFrame.seamYPx
    }
    if (detailImeBottomPx <= 0 && liveDetailSeamYPx != null) {
        lockedDetailSeamYPx = liveDetailSeamYPx
    } else if (lockedDetailSeamYPx == null && liveDetailSeamYPx != null) {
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
        // R255-06: Detail shares the exact same static r205_raised water-fold backdrop anchored
        // to the live scroll-aligned (IME-locked) Hero seam, with zero dynamic wave or membrane.
        BgContentSurface(
            modifier = Modifier.testTag("detail-aqua-backdrop"),
            seamYPx = lockedDetailSeamYPx,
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
                val acceptedComposition = remember(ownerScope, record.id, record.imageUrl) {
                    ResultPhotoCompositionStore.load(
                        context = context,
                        recordId = record.id,
                        clientRecordId = record.clientRecordId,
                        sourceVersion = record.imageUrl,
                    )
                }
                val lifecycleOwner = LocalLifecycleOwner.current
                var master by remember(ownerScope,record.id,record.clientRecordId,record.imageUrl) {
                    mutableStateOf<RealmMaster?>(null)
                }
                LaunchedEffect(ownerScope,record.id,record.clientRecordId,record.imageUrl) {
                    if (RealmMaster.enabled) master = withContext(Dispatchers.IO) {
                        runCatching {
                            RealmMaster.restore(context,ownerScope,record.id,record.clientRecordId,record.imageUrl)
                        }.onFailure { android.util.Log.w("FishScan","R14_DETAIL_UNAVAILABLE",it) }.getOrNull()
                    }
                }
                LaunchedEffect(master) { detailMasterReady = master != null }
                val bsideUrl = if (master == null) bsideUrlFor(record) else null
                val localBsideReady = bsideUrl?.startsWith("file://") == true
                val bsideReady = master != null || localBsideReady || (record.bsideStatus == BsideStatus.READY && !bsideUrl.isNullOrBlank())
                val readState = rememberLazyListState()
                val editState = rememberLazyListState()
                val listState = if (inlineEditor == null) readState else editState
    var seekMemory by androidx.compose.runtime.saveable.rememberSaveable(ownerScope, record.id) {
        mutableStateOf(initialSection == "memory")
    }
    // Keep the repository list untouched until each independent undo interval expires.
    val hidden = remember(ownerScope, record.id) { androidx.compose.runtime.mutableStateMapOf<String, CatchMemoryMedia>() }
    val unlinking = remember(ownerScope,record.id) { androidx.compose.runtime.mutableStateMapOf<String,Boolean>() }
    val latestRecord by androidx.compose.runtime.rememberUpdatedState(record)
    val latestRemove by androidx.compose.runtime.rememberUpdatedState(onRemoveMedia)
    val memoryKey = "memory:" + record.id
                var dismissRequests by remember(record.id, inlineEditor != null) { mutableStateOf(0) }
                val revealPreferences = remember(context) {
                    context.getSharedPreferences(FishRecordDetailPreferences, Context.MODE_PRIVATE)
                }
                val revealKey = remember(record.id) { "first_b_reveal_done:${record.id}" }
                var firstRevealDone by remember(record.id) {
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
                val resolvedSourceUrl = imageUrlFor(record)
                LaunchedEffect(record.id, ownerScope, resolvedSourceUrl, reduceMotion) {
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

                // Seed image aspect from active transition session bitmap if available so hero height
                // matches the aspect bucket on frame 1 without a layout jump.
                val sourceSession = transitionController?.session?.takeIf {
                    it.recordId == record.id && it.ownerScope == ownerScope && it.sourceVersion == record.imageUrl
                }
                val directPhoto = directSave?.takeIf {
                    !it.key.home && it.key.record == record.id && it.key.owner == ownerScope && it.key.version == record.imageUrl
                }
                val original = sourceSession?.bitmap?.takeUnless { it.isRecycled }
                    ?: directPhoto?.bitmap?.takeUnless { it.isRecycled }
                val request = transitionController?.session
                LaunchedEffect(request?.token, ownerScope, record.id, record.imageUrl, original) {
                    if (com.yujian.ai.BuildConfig.DEBUG && request != null) android.util.Log.i("CatchDetailTransition", "DETAIL_OBSERVE " +
                        "owner=${request.ownerScope == ownerScope} record=${request.recordId == record.id} " +
                        "version=${request.sourceVersion == record.imageUrl} source=${sourceSession != null} " +
                        "bitmap=${original != null} up=${android.os.SystemClock.uptimeMillis()}")
                }
                val localDims = remember(resolvedSourceUrl) {
                    LocalPhotoDimensionsReader.readFromUriOrPath(resolvedSourceUrl)
                }
                var intrinsicSizePx by remember(ownerScope, record.id, record.imageUrl) {
                    mutableStateOf<Pair<Int, Int>?>(null)
                }
                var detailProtectedSubject by remember(ownerScope, record.id, record.imageUrl) {
                    mutableStateOf(ProtectedSubjectGeometry())
                }
                LaunchedEffect(master, filmVerification) {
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
                val fullWidth = geometry.heroWidthDp + 2 * geometry.horizontalMarginDp
                var measured by remember(ownerScope, record.id, record.imageUrl) { mutableStateOf<PhotoEndpoint?>(null) }

                // Transition reveal channels driven by single root Animatable progress.
                val activeTransition = transitionController?.hasActiveSessionFor(record.id) == true &&
                    transitionController.session?.fallbackFade == false &&
                    transitionController.phase != CatchDetailTransitionPhase.DETAIL_A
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
                val pond = rememberPond(master,listOf(ownerScope,record.id,record.imageUrl),reduceMotion)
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
                PredictiveBackHandler(enabled = !showOriginalViewer && inlineEditor == null && (showingBside || flipMoving || returningFromBside)) { events ->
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
                        heroVisible &&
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
                        showingBside = true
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
                    inlineEditor == null && pageResumed && !showingBside && !flipMoving && !returningFromBside &&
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
    LaunchedEffect(seekMemory, listState, activeTransition, flightPending, inlineEditor == null) {
        if (!seekMemory || inlineEditor != null || activeTransition || flightPending) return@LaunchedEffect
        snapshotFlow { listState.layoutInfo.totalItemsCount }.first { it >= 3 }
        listState.scrollToItem(2)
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
                    val safeBottomPx = with(density) { safeInsets.bottom.toPx() }
                    val maxContentPx = with(density) { FishRecordDetailGeometryResolver.MAX_CONTENT_WIDTH_DP.dp.toPx() }
                    val columnWidthPx = (rootW - safeStartPx - safeEndPx).coerceIn(1f, maxContentPx)
                    val budgetConstraints = Constraints(
                        minWidth = 0,
                        maxWidth = columnWidthPx.roundToInt().coerceAtLeast(1),
                        minHeight = 0,
                        maxHeight = constraints.maxHeight,
                    )
                    val budgetPlaceables = subcompose("detail_budget") {
                        DetailFirstScreenBudgetMeasurer(
                            record = record,
                            sectionGapDp = geometry.sectionGapDp,
                            horizontalMarginDp = geometry.horizontalMarginDp,
                            fontScale = adaptiveProfile.fontScale,
                        )
                    }.map { it.measure(budgetConstraints) }
                    val reservedBelowHeroPx = (budgetPlaceables.maxOfOrNull { it.height } ?: 0).toFloat() +
                        safeBottomPx + with(density) { 8.dp.toPx() }
                    val maxHeroPx = ResultFormBudgetSpec.resolveDetailMaxHeroHeightPx(
                        viewportHeightPx = rootH,
                        reservedBelowHeroPx = reservedBelowHeroPx,
                        density = density.density,
                    )
                    val minHeroPx = ResultFormBudgetSpec.MIN_DETAIL_HERO_HEIGHT_DP * density.density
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
                        minHeroHeightPx = minHeroPx,
                        protectedSubject = detailProtectedSubject,
                    )
                    // R25.2-01: the saved Result A composition is authoritative. Detail only
                    // proportionally maps that normalized crop to its own width; it never
                    // re-selects a crop window from the Detail hero budget.
                    val detailDisplayPlan =
                        acceptedComposition?.let { PhotoDisplayPlanner.solveCanonical(request, it) }
                            ?: PhotoDisplayPlanner.solve(request)
                    val heroHeightDp = with(density) { detailDisplayPlan.heroRect.height.toDp() }
                    val contentPlaceables = subcompose("detail_content") {
                        Box(Modifier.fillMaxSize()) {
                            val toggleFace: () -> Unit = {
                                if (inlineEditor == null && !returningFromBside && !activeTransition && !showOriginalViewer)
                                    pond.toggle(!showingBside,pondAtBack && !flipMoving) { showingBside=it }
                            }
                            val openViewer: (() -> Unit)? =
                                if (inlineEditor != null || returningFromBside || activeTransition) null
                                else ({ if (!flipMoving) showOriginalViewer = true })
                            @Composable fun heroMedia() {
                                    FishRecordHeroCard(
                                        record = record,
                                        separateMetadata = inlineEditor != null,
                                        onQuickEdit = { if (!flipMoving) onQuickEdit(record, it) },
                                        imageUrl = resolvedSourceUrl,
                                        bsideUrl = bsideUrl,
                                        showBside = showingBside && !bsideUnavailable,
                                        canFlip = inlineEditor == null && bsideReady &&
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
                                        onEdit = { if (!flipMoving) onEditRecord(record) },
                                        owner = ownerScope,
                                        original = original,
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
                                            detailHeroBoundsRoot = rectPx
                                            val pose = PhotoEndpoint.fromPlan(
                                                box = rectPx,
                                                radius = cornerPx,
                                                plan = detailDisplayPlan,
                                            )
                                            measured = pose
                                            if (directSave != null) directSave.measured(
                                                directSave.key.copy(owner = ownerScope, record = record.id, version = record.imageUrl, home = false),
                                                pose, true, -1, "detail",
                                            )
                                            onDirectBox(pose)
                                            transitionController?.onDetailTargetMeasured(
                                                recordId = record.id,
                                                targetRectPx = rectPx,
                                                targetCornerPx = cornerPx,
                                                targetPose = pose,
                                                scope = scope,
                                                token = sourceSession?.token,
                                                version = record.imageUrl,
                                            )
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
                                    .widthIn(max = FishRecordDetailGeometryResolver.MAX_CONTENT_WIDTH_DP.dp)
                                    .fillMaxWidth()
                                    .align(Alignment.TopCenter)
                                    .then(if (inlineEditor != null) Modifier.imePadding() else Modifier)
                                    .padding(start = safeInsets.start, end = safeInsets.end),
                                state = listState,
                                contentPadding = PaddingValues(
                                    top = 0.dp,
                                    bottom = geometry.bottomContentPaddingDp.dp + safeInsets.bottom,
                                ),
                                verticalArrangement = Arrangement.spacedBy(geometry.sectionGapDp.dp),
                            ) {
                                // Keeping the editor with the photograph prevents its draft being recycled.
                                item {
                                    heroMedia()
                                    inlineEditor?.invoke(dismissRequests)
                                }
                                if (inlineEditor == null) {
                                    item {
                                        Box(
                                            modifier = Modifier.padding(horizontal = geometry.horizontalMarginDp.dp).graphicsLayer {
                                                alpha = noteAlpha
                                                translationY = (1f - noteAlpha) * noteRisePx
                                            },
                                        ) {
                                            AboutCatchSection(
                                                capturedAt = FishRecordDetailPresentation.capturedAt(record),
                                                story = FishRecordDetailPresentation.story(record),
                                                onEdit = { if (!flipMoving) onEditRecord(record) },
                                            )
                                        }
                                    }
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
                            PondLayer(pond,showingBside && pondAtBack && !flipMoving,
                                !showingBside && !flipMoving && !pondAtBack,
                                inlineEditor==null && !showOriginalViewer && pageResumed && !activeTransition &&
                                    !suppressHeroPhoto && !returningFromBside && heroVisible && !bsideUnavailable,
                                detailHeroBoundsRoot,detailRootRect,detailDisplayPlan,toggleFace,{ openViewer?.invoke() })
                            Box(modifier = Modifier.alpha(if (activeTransition) FishFilmMotion.smoothstep(149f, 351f, tProgress * CatchDetailTransitionTimings.OPEN_TOTAL_MS) else 1f).background(androidx.compose.ui.graphics.Brush.verticalGradient(listOf(androidx.compose.ui.graphics.Color(if (PageMatte.enabled) 0x82052D38 else 0xA6E8FFFD), androidx.compose.ui.graphics.Color.Transparent)))) {
                                if (bsideUnavailable && master == null && record.bsideStatus == BsideStatus.READY &&
                    !bsideUrl.isNullOrBlank() && inlineEditor == null && !activeTransition) {
                    RfBar(rfTitle(160),rfAction(160),{
                        bsideUnavailable = false
                        showingBside = true
                    },Modifier.align(androidx.compose.ui.Alignment.TopCenter).padding(top=88.dp,start=16.dp,end=16.dp))
                }
                FishRecordDetailTopBar(
                                    onBack = if (inlineEditor == null) handleBack else ({ dismissRequests += 1 }),
                                    editing = inlineEditor != null,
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
private fun AboutCatchSection(
    capturedAt: String?,
    story: String?,
    onEdit: () -> Unit,
) {
    var expanded by remember(story) { mutableStateOf(false) }
    var hasOverflow by remember(story) { mutableStateOf(false) }

    YuJianGlassCard(
        modifier = Modifier.fillMaxWidth().animateContentSize(),
        level = YuJianGlassLevel.Medium,
        shape = RoundedCornerShape(24.dp),
        contentPadding = PaddingValues(16.dp),
    ) {
        Column(modifier = Modifier.fillMaxWidth()) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text("鱼获手记", modifier = Modifier.weight(1f), style = YuJianTypography.sectionTitle)
                YuJianIconAction(
                    icon = Icons.Rounded.Edit,
                    contentDescription = "编辑鱼获信息",
                    onClick = onEdit,
                    modifier = Modifier.testTag("detail_note_edit_button"),
                    family = YuJianIconActionFamily.UTILITY,
                    tone = YuJianIconActionTone.ON_LIGHT,
                )
            }
            if (!PageMatte.enabled) capturedAt?.takeIf(String::isNotBlank)?.let { ts ->
                Text(
                    text = ts,
                    modifier = Modifier.fillMaxWidth().padding(top = 2.dp),
                    style = YuJianTypography.caption.copy(fontSize = 12.sp, lineHeight = 16.sp),
                    color = YuJianColors.MistBlueGray,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
            story?.takeIf(String::isNotBlank)?.let { note ->
                Text(
                    text = note,
                    modifier = Modifier.fillMaxWidth().padding(top = 8.dp),
                    style = YuJianTypography.body.copy(fontSize = 16.sp, lineHeight = 24.sp),
                    color = YuJianColors.DeepInk,
                    maxLines = if (expanded) Int.MAX_VALUE else 3,
                    overflow = TextOverflow.Ellipsis,
                    onTextLayout = { layoutResult ->
                        if (!expanded) {
                            hasOverflow = layoutResult.hasVisualOverflow
                        }
                    },
                )
                if (hasOverflow || expanded) {
                    Box(
                        modifier = Modifier
                            .minimumInteractiveComponentSize()
                            .heightIn(min = 48.dp)
                            .clip(RoundedCornerShape(8.dp))
                            .clickable(role = Role.Button) { expanded = !expanded }
                            .testTag("detail_note_expand_button"),
                        contentAlignment = Alignment.CenterStart,
                    ) {
                        Text(
                            text = if (expanded) "收起" else "展开全文",
                            style = YuJianTypography.caption.copy(
                                fontSize = 13.sp,
                                color = YuJianColors.DeepLakeBlue,
                            ),
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun FishRecordDetailTopBar(
    onBack: () -> Unit,
    onOpenFishGuide: () -> Unit,
    onShare: () -> Unit,
    onToggle: (() -> Unit)?,
    onFull: (() -> Unit)?,
    backFace: Boolean,
    recordId: String,
    editing: Boolean,
) {
    var menu by remember(recordId) { mutableStateOf(false) }
    YuJianPinnedCenterTitleTopBar(
        title = if (editing) "编辑鱼获" else "鱼获详情",
        onBack = onBack,
        titleStyle = if (PageMatte.enabled) YuJianTypography.sectionTitle.copy(color = androidx.compose.ui.graphics.Color.White)
            else YuJianTypography.sectionTitle,
        actions = {
            if (!editing) {
                if (onToggle != null) HeroFlipPill(
                    label = if (backFace) "原照" else "鱼境",
                    contentDescription = if (backFace) "切回鱼获照片" else "查看水下鱼境",
                    onClick = onToggle,
                )
                Box {
                    androidx.compose.material3.IconButton(onClick = { menu = true },
                        modifier = Modifier.testTag("detail_more_button")) {
                        Box(Modifier.size(32.dp).background(androidx.compose.ui.graphics.Color(0x74051E2C),
                            androidx.compose.foundation.shape.CircleShape), contentAlignment = Alignment.Center) {
                            Text("•••", color = androidx.compose.ui.graphics.Color.White,
                                modifier = Modifier.semantics { contentDescription = "更多" })
                        }
                    }
                    androidx.compose.material3.DropdownMenu(expanded = menu, onDismissRequest = { menu = false }) {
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
        },
    )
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

/**
 * Non-interactive, testTag-free exact height mirror of the Detail screen content below Hero
 * through the「鱼获记忆」header & action controls, ensuring `Hmax` keeps「鱼获记忆」above the fold.
 */
@Composable
private fun DetailFirstScreenBudgetMeasurer(
    record: RemoteCatch,
    sectionGapDp: Int,
    horizontalMarginDp: Int,
    fontScale: Float,
) {
    val metadata = FishRecordDetailPresentation.heroMetadata(record)
    val capturedAt = FishRecordDetailPresentation.capturedAt(record)
    val story = FishRecordDetailPresentation.story(record)
    val density = LocalDensity.current
    Column(
        modifier = Modifier.fillMaxWidth().clearAndSetSemantics { },
        verticalArrangement = Arrangement.spacedBy(sectionGapDp.dp),
    ) {
        // 1. Hero metadata column below Hero photo (matches FishRecordHeroCard lines 623-716).
        Column(Modifier.fillMaxWidth().padding(horizontal = 24.dp)) {
            Row(
                modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Box(Modifier.weight(1f).height(42.dp))
                Box(Modifier.height(48.dp))
            }
            Row(
                Modifier.fillMaxWidth().height(IntrinsicSize.Min),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Column(
                    Modifier.weight(1f).padding(end = 12.dp).heightIn(min = 56.dp).padding(vertical = 8.dp),
                    verticalArrangement = Arrangement.spacedBy(2.dp),
                ) {
                    Text("88 cm", fontSize = 24.sp, fontWeight = FontWeight.Bold, maxLines = 1)
                    Text(ResultSurfaceInfoPolicy.LABEL_LENGTH, fontSize = 12.sp, maxLines = 1)
                }
                Box(Modifier.width(1.dp).fillMaxHeight())
                Column(
                    Modifier.weight(1f).padding(start = 12.dp).heightIn(min = 56.dp).padding(vertical = 8.dp),
                    verticalArrangement = Arrangement.spacedBy(2.dp),
                ) {
                    Text("2.5 kg", fontSize = 24.sp, fontWeight = FontWeight.Bold, maxLines = 1)
                    Text(ResultSurfaceInfoPolicy.LABEL_WEIGHT, fontSize = 12.sp, maxLines = 1)
                }
            }
            Box(Modifier.fillMaxWidth().height(1.dp))
            Row(
                Modifier.fillMaxWidth().height(IntrinsicSize.Min),
                verticalAlignment = Alignment.Top,
            ) {
                Column(
                    Modifier.weight(1f).padding(end = 12.dp).heightIn(min = 56.dp).padding(vertical = 10.dp),
                    verticalArrangement = Arrangement.spacedBy(3.dp),
                ) {
                    Text(
                        text = metadata.location?.takeIf(String::isNotBlank) ?: ResultSurfaceInfoPolicy.PLACEHOLDER_EMPTY,
                        fontSize = 14.sp,
                        fontWeight = FontWeight.SemiBold,
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis,
                    )
                    Text(ResultSurfaceInfoPolicy.LABEL_LOCATION, fontSize = 12.sp, maxLines = 1)
                }
                Box(Modifier.width(1.dp).fillMaxHeight())
                Column(
                    Modifier.weight(1f).padding(start = 12.dp).heightIn(min = 56.dp).padding(vertical = 10.dp),
                    verticalArrangement = Arrangement.spacedBy(3.dp),
                ) {
                    Text(
                        text = capturedAt?.takeIf(String::isNotBlank) ?: ResultSurfaceInfoPolicy.PLACEHOLDER_EMPTY,
                        fontSize = 14.sp,
                        fontWeight = FontWeight.SemiBold,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                    Text(ResultSurfaceInfoPolicy.LABEL_TIME, fontSize = 12.sp, maxLines = 1)
                }
            }
        }

        // 2.「关于这次鱼获」card capped to initial 3-line view.
        Box(Modifier.padding(horizontal = horizontalMarginDp.dp)) {
            YuJianGlassCard(
                modifier = Modifier.fillMaxWidth(),
                level = YuJianGlassLevel.Medium,
                shape = RoundedCornerShape(20.dp),
                contentPadding = PaddingValues(16.dp),
            ) {
                Column(modifier = Modifier.fillMaxWidth()) {
                    Row(
                        modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Text("鱼获手记", modifier = Modifier.weight(1f), style = YuJianTypography.sectionTitle)
                    }
                    capturedAt?.takeIf(String::isNotBlank)?.let { ts ->
                        Text(
                            text = ts,
                            modifier = Modifier.fillMaxWidth().padding(top = 2.dp),
                            style = YuJianTypography.caption.copy(fontSize = 12.sp, lineHeight = 16.sp),
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                    }
                    story?.takeIf(String::isNotBlank)?.let { note ->
                        Text(
                            text = note,
                            modifier = Modifier.fillMaxWidth().padding(top = 8.dp),
                            style = YuJianTypography.body.copy(fontSize = 16.sp, lineHeight = 24.sp),
                            maxLines = 3,
                            overflow = TextOverflow.Ellipsis,
                        )
                    }
                }
            }
        }

        // 3.「鱼获记忆」header only (R25.2-01): the first screen must reveal the title, not reserve
// the empty media card, media list or action area. Those scroll naturally below the fold.
        Box(Modifier.padding(horizontal = horizontalMarginDp.dp)) {
            YuJianGlassCard(
                modifier = Modifier.fillMaxWidth(),
                level = YuJianGlassLevel.Medium,
                shape = RoundedCornerShape(20.dp),
                contentPadding = PaddingValues(16.dp),
            ) {
                Column(modifier = Modifier.fillMaxWidth()) {
                    Text(text = FishMemoryEmptyStateCopy.title, style = YuJianTypography.sectionTitle)
                }
            }
        }
    }
}


internal fun shouldReturnFromDetail(distanceDp: Float, velocityDpPerSecond: Float): Boolean =
    distanceDp > 120f || distanceDp > 36f && velocityDpPerSecond > 870f


internal fun mayUnlink(resumed: Boolean, pending: CatchMemoryMedia?, media: CatchMemoryMedia,
                       current: List<CatchMemoryMedia>) =
    resumed && pending == media && current.any { it == media }
