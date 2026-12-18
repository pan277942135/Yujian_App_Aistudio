package com.yujian.ai.ui.screens

import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Check
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import com.example.waterworld.host.WaterWorldProductionOrbHostState
import com.yujian.ai.ai.FishDetectionQualityGate
import com.yujian.ai.ai.FishInputStatus
import com.yujian.ai.ai.NormalizedFishBox
import com.yujian.ai.ai.ProductionRecognitionResult
import com.yujian.ai.ai.RecognitionAttemptDeadline
import com.yujian.ai.ai.RecognitionPhase
import com.yujian.ai.ai.RecognitionProgress
import com.yujian.ai.ai.subject.FishSubjectResult
import com.yujian.ai.ai.subject.MaskGeometryMetadata
import com.yujian.ai.ai.subject.SubjectStatus
import com.yujian.ai.catches.CatchSaveDraft
import com.yujian.ai.catches.CatchSaveMetadata
import com.yujian.ai.feedback.FeedbackDraft
import com.yujian.ai.knowledge.FishGuideItem
import com.yujian.ai.magictouch.runtime.MagicTouchProductionSegmenter
import com.yujian.ai.model.RecognitionPrediction
import com.yujian.ai.model.SelectedImage
import com.yujian.ai.presentation.presentationSpeciesName
import com.yujian.ai.ui.components.RemoteImage
import com.yujian.ai.ui.designsystem.background.YuJianMorningLakeBackground
import com.yujian.ai.ui.designsystem.background.YuJianMorningLakeVariant
import com.yujian.ai.ui.designsystem.color.YuJianColors
import com.yujian.ai.ui.designsystem.components.YuJianActionButtonVariant
import com.yujian.ai.ui.designsystem.components.YuJianBackCenterTitleTopBar
import com.yujian.ai.ui.designsystem.components.YuJianGlassCard
import com.yujian.ai.ui.designsystem.components.YuJianHeroCard
import com.yujian.ai.ui.designsystem.components.YuJianHeroVariant
import com.yujian.ai.ui.designsystem.components.YuJianPrimaryButton
import com.yujian.ai.ui.designsystem.components.YuJianTextAction
import com.yujian.ai.ui.designsystem.glass.YuJianGlassLevel
import com.yujian.ai.ui.designsystem.radius.YuJianRadius
import com.yujian.ai.ui.designsystem.spacing.YuJianSpacing
import com.yujian.ai.ui.designsystem.typography.YuJianTypography
import com.yujian.ai.ui.recognition.diagnostics.RecognitionSessionEvidenceRecorder
import com.yujian.ai.ui.recognition.result.SpeciesSelectorEntryContext
import com.yujian.ai.ui.recognition.reveal.DirectResultFormReceipt
import com.yujian.ai.ui.recognition.reveal.FishPathSnapshot
import com.yujian.ai.ui.recognition.reveal.OrbOnlyReturnPathSnapshot
import com.yujian.ai.ui.recognition.reveal.ProcessingPhotoSnapshot
import com.yujian.ai.ui.recognition.reveal.RecognitionGlyphReadiness
import com.yujian.ai.ui.recognition.reveal.RecognitionResultSnapshot
import com.yujian.ai.ui.recognition.reveal.RecognitionRevealHandoff
import com.yujian.ai.ui.recognition.reveal.RecognitionRevealKey
import com.yujian.ai.ui.recognition.reveal.ResultHandoffEvent
import com.yujian.ai.ui.recognition.reveal.ResultHandoffReceipt
import com.yujian.ai.ui.waterlight.core.RecognitionPathBindingReceipt
import com.yujian.ai.ui.waterlight.core.RecognitionProgressDisplayMode
import com.yujian.ai.ui.waterlight.core.SceneMotionCoordinator
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Deferred
import kotlinx.coroutines.async
import kotlinx.coroutines.launch
import org.json.JSONObject
import kotlin.math.roundToInt

enum class RecognitionSaveDestination {
    HOME,
    MEMORY,
}

@Composable
fun BgContentSurface(modifier: Modifier = Modifier) {
    YuJianMorningLakeBackground(
        variant = YuJianMorningLakeVariant.DEFAULT,
        modifier = modifier.fillMaxSize(),
    )
}

class RecognitionSubjectAttemptRunner(
    private val scope: CoroutineScope,
    private val segmenter: MagicTouchProductionSegmenter,
) {
    private var currentJob: Deferred<FishSubjectResult>? = null

    fun cancel() {
        currentJob?.cancel()
        currentJob = null
    }

    fun request(
        image: SelectedImage,
        box: NormalizedFishBox,
        confidence: Float,
        sessionId: String,
        attemptId: String,
        deadline: RecognitionAttemptDeadline,
        acceptanceInScreen: Boolean = false,
        onResolved: (FishSubjectResult, MaskGeometryMetadata?) -> Unit,
    ): Deferred<FishSubjectResult> {
        cancel()
        val deferred = scope.async {
            val result = runCatching {
                segmenter.segment(image, box, confidence, sessionId, attemptId, deadline)
            }.getOrElse {
                FishSubjectResult(SubjectStatus.FAILED, errorCode = "SUBJECT_EXCEPTION", errorMessage = it.message)
            }
            onResolved(result, result.geometry)
            result
        }
        currentJob = deferred
        return deferred
    }
}

@Composable
fun RecognizingScreen(
    image: SelectedImage?,
    onBack: () -> Unit,
    recognize: suspend (onProgress: (RecognitionProgress) -> Unit) -> ProductionRecognitionResult,
    generateSubjectWithConfidence: suspend (SelectedImage, NormalizedFishBox, Float) -> FishSubjectResult,
    prepareSubject: suspend () -> Boolean = { false },
    onMagicTouchTiming: (com.yujian.ai.ui.recognition.diagnostics.RecognitionEvidenceIdentity, String, String, Long, Long, String) -> Unit = { _, _, _, _, _, _ -> },
    onPhotoFrameRequested: () -> Unit = {},
    onPhotoFrameCommitted: (Long) -> Unit = {},
    onSubjectGeometry: (FishSubjectResult, MaskGeometryMetadata?) -> Unit = { _, _ -> },
    onProcessingPhotoSnapshot: (ProcessingPhotoSnapshot) -> Unit = {},
    onFishPathSnapshot: (
        FishPathSnapshot,
        () -> Boolean,
        (RecognitionPathBindingReceipt) -> Boolean,
    ) -> Boolean = { _, _, _ -> false },
    onOrbOnlyReturnPathSnapshot: (OrbOnlyReturnPathSnapshot) -> Unit = {},
    recognitionSessionId: String? = null,
    recognitionAttemptId: String? = null,
    recognitionEvidenceRecorder: RecognitionSessionEvidenceRecorder? = null,
    recognitionAttemptDeadline: RecognitionAttemptDeadline? = null,
    diagnosticPlaybackController: SceneMotionCoordinator? = null,
    diagnosticDisplayMode: RecognitionProgressDisplayMode = RecognitionProgressDisplayMode.NORMAL_PROGRESS,
    diagnosticReturnRevision: Int = 0,
    onDiagnosticDisplayModeChange: (RecognitionProgressDisplayMode) -> Unit = {},
    onDiagnosticRevealRequested: (ProductionRecognitionResult) -> String? = { null },
    onFinished: (ProductionRecognitionResult) -> Unit,
    onFinishedAccepted: (ProductionRecognitionResult) -> Boolean = { true },
    onProductionGlyphReadinessAccepted: (RecognitionGlyphReadiness) -> Boolean = { true },
    onWaterWorldOrbHostUpdate: (WaterWorldProductionOrbHostState) -> Unit = {},
    onVisualGateFallback: (ProductionRecognitionResult, String) -> Boolean = { _, _ -> false },
    onFailure: (Throwable) -> Unit,
) {
    if (image == null) {
        LaunchedEffect(Unit) { onBack() }
        return
    }
    var phaseText by remember(image.imageId) { mutableStateOf("正在定位鱼体轮廓...") }

    LaunchedEffect(image.imageId, recognitionAttemptId) {
        onPhotoFrameRequested()
        onPhotoFrameCommitted(System.currentTimeMillis())
        onProcessingPhotoSnapshot(ProcessingPhotoSnapshot())
        try {
            val result = recognize { progress ->
                phaseText = when (progress.phase) {
                    RecognitionPhase.CAPTURED -> "正在准备照片..."
                    RecognitionPhase.DETECTING -> "正在检测照片中的鱼体..."
                    RecognitionPhase.OUTLINE -> "正在提取鱼体识别区域..."
                    RecognitionPhase.CLASSIFYING -> "正在识别鱼种特征..."
                    RecognitionPhase.RESULT -> "识别完成，正在整理结果..."
                    RecognitionPhase.FAILURE -> "识别未能完成..."
                }
            }
            if (result.ready) {
                onOrbOnlyReturnPathSnapshot(
                    OrbOnlyReturnPathSnapshot(
                        imageId = image.imageId,
                        photoSha256 = image.photoSha256,
                    ),
                )
            }
            onFinished(result)
        } catch (cancelled: CancellationException) {
            throw cancelled
        } catch (t: Throwable) {
            onFailure(t)
        }
    }

    Box(Modifier.fillMaxSize()) {
        BgContentSurface()
        Column(
            modifier = Modifier
                .fillMaxSize()
                .navigationBarsPadding(),
        ) {
            YuJianBackCenterTitleTopBar(
                title = "正在识鱼",
                onBack = onBack,
            )
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .weight(1f)
                    .padding(horizontal = YuJianSpacing.lg),
                contentAlignment = Alignment.Center,
            ) {
                Column(
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.spacedBy(YuJianSpacing.lg),
                ) {
                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(340.dp)
                            .clip(YuJianRadius.heroCard)
                            .border(1.dp, YuJianColors.GlassBorder, YuJianRadius.heroCard),
                    ) {
                        Image(
                            bitmap = image.bitmap.asImageBitmap(),
                            contentDescription = "待识别鱼获照片",
                            contentScale = ContentScale.Crop,
                            modifier = Modifier.fillMaxSize(),
                        )
                    }
                    YuJianGlassCard(
                        level = YuJianGlassLevel.Medium,
                        modifier = Modifier.fillMaxWidth(),
                    ) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(YuJianSpacing.md),
                        ) {
                            CircularProgressIndicator(
                                color = YuJianColors.LakeBlue,
                                modifier = Modifier.size(24.dp),
                                strokeWidth = 2.5.dp,
                            )
                            Text(
                                text = phaseText,
                                style = YuJianTypography.sectionTitle,
                            )
                        }
                    }
                }
            }
        }
    }
}

@Composable
fun RecognitionResultScreen(
    directStaticResult: Boolean = false,
    externalGlyphRuntimeOwnsName: Boolean = false,
    onDirectResultFormDrawn: (DirectResultFormReceipt) -> Boolean = { true },
    image: SelectedImage,
    prediction: RecognitionPrediction,
    productionResult: ProductionRecognitionResult,
    subjectResult: FishSubjectResult,
    onGenerateSubject: () -> Unit = {},
    onBack: () -> Unit,
    onRetry: () -> Unit,
    saving: Boolean = false,
    saveError: String? = null,
    saveRequiresLogin: Boolean = false,
    onLoginRequired: () -> Unit = {},
    availableSpecies: List<FishGuideItem> = emptyList(),
    speciesCoverUrlFor: (String?) -> String? = { it },
    revealHandoff: RecognitionRevealHandoff? = null,
    recognitionEvidenceRecorder: RecognitionSessionEvidenceRecorder? = null,
    onResultGeometryNamespace: (String, Long) -> Unit = { _, _ -> },
    resultSnapshot: RecognitionResultSnapshot? = null,
    initialResultHandoffEventSequence: Long = 0L,
    initialResultHandoffEventTimestampMs: Long = 0L,
    onResultHandoffEvent: (ResultHandoffEvent) -> ResultHandoffReceipt = { ResultHandoffReceipt(true, null) },
    onResultHostGeometryState: (Boolean, String?) -> Unit = { _, _ -> },
    diagnosticPlaybackController: SceneMotionCoordinator? = null,
    diagnosticDisplayMode: RecognitionProgressDisplayMode = RecognitionProgressDisplayMode.NORMAL_PROGRESS,
    onDiagnosticDisplayModeChange: (RecognitionProgressDisplayMode) -> Unit = {},
    onDiagnosticReturnToProcessing: () -> Unit = {},
    revealAlreadyPlayed: Boolean = true,
    onClaimReveal: (RecognitionRevealKey) -> Boolean = { true },
    onPlaybackStart: (RecognitionRevealKey) -> Unit = {},
    onPlaybackProgress: (RecognitionRevealKey, Float) -> Unit = { _, _ -> },
    onPlaybackInterrupted: (RecognitionRevealKey) -> Unit = {},
    onRevealFinished: (RecognitionRevealKey) -> Unit = {},
    onSave: (CatchSaveDraft, FeedbackDraft, RecognitionSaveDestination) -> Unit,
) {
    var selectedSpeciesId by remember(image.imageId) { mutableStateOf(prediction.top1.speciesKey) }
    var selectedSpeciesName by remember(image.imageId) {
        mutableStateOf(presentationSpeciesName(prediction.top1.speciesName))
    }
    var lengthInput by remember(image.imageId) { mutableStateOf("") }
    var weightInput by remember(image.imageId) { mutableStateOf("") }
    var locationInput by remember(image.imageId) { mutableStateOf("") }
    var storyInput by remember(image.imageId) { mutableStateOf("") }
    var selectorVisible by remember { mutableStateOf(false) }

    val confidencePercent = (prediction.top1.confidence * 100f).roundToInt().coerceIn(0, 100)
    val speciesCorrected = !selectedSpeciesId.equals(prediction.top1.speciesKey, ignoreCase = true)

    fun submitSave(destination: RecognitionSaveDestination) {
        val detectorJson = productionResult.assessment.primary?.let { primary ->
            JSONObject().apply {
                put("confidence", primary.confidence.toDouble())
                put("x1", primary.box.x1.toDouble())
                put("y1", primary.box.y1.toDouble())
                put("x2", primary.box.x2.toDouble())
                put("y2", primary.box.y2.toDouble())
            }
        }
        val classifierJson = JSONObject().apply {
            put("model_version", prediction.modelVersion)
            put("species_key", selectedSpeciesId)
            put("species_name", selectedSpeciesName)
            put("confidence", prediction.top1.confidence.toDouble())
        }
        val draft = CatchSaveDraft(
            speciesId = selectedSpeciesId,
            speciesName = selectedSpeciesName,
            confidence = prediction.top1.confidence,
            modelVersion = prediction.modelVersion,
            detectorResult = detectorJson,
            classifierResult = classifierJson,
            metadata = CatchSaveMetadata(
                lengthCm = lengthInput.toDoubleOrNull(),
                weightKg = weightInput.toDoubleOrNull(),
                location = locationInput.trim().takeIf { it.isNotEmpty() },
                story = storyInput.trim().takeIf { it.isNotEmpty() },
            ),
        )
        val feedback = FeedbackDraft(
            sourceEventId = image.imageId,
            feedbackType = if (speciesCorrected) "CORRECTION" else "CONFIRMATION",
            modelVersion = prediction.modelVersion,
            predictedSpecies = prediction.top1.speciesName,
            confidence = prediction.top1.confidence,
            correctedSpecies = if (speciesCorrected) selectedSpeciesName else null,
            imageId = image.imageId,
        )
        onSave(draft, feedback, destination)
    }

    Box(Modifier.fillMaxSize()) {
        BgContentSurface()
        Column(
            modifier = Modifier
                .fillMaxSize()
                .navigationBarsPadding(),
        ) {
            YuJianBackCenterTitleTopBar(
                title = "识鱼结果",
                onBack = onBack,
            )
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .weight(1f)
                    .verticalScroll(rememberScrollState())
                    .padding(horizontal = YuJianSpacing.md, vertical = YuJianSpacing.sm),
                verticalArrangement = Arrangement.spacedBy(YuJianSpacing.md),
            ) {
                YuJianHeroCard(
                    title = selectedSpeciesName,
                    metadata = listOf(
                        if (speciesCorrected) "已手动改选鱼种" else "识别置信度 $confidencePercent%",
                        if (prediction.lowConfidence) "建议结合候选特征确认" else "特征匹配明确",
                    ),
                    variant = YuJianHeroVariant.DETAIL,
                    modifier = Modifier.fillMaxWidth(),
                    heightOverride = 280.dp,
                    media = {
                        Image(
                            bitmap = image.bitmap.asImageBitmap(),
                            contentDescription = "$selectedSpeciesName 识别照片",
                            contentScale = ContentScale.Crop,
                            modifier = Modifier.fillMaxSize(),
                        )
                    },
                )

                YuJianGlassCard(level = YuJianGlassLevel.Medium) {
                    Column(verticalArrangement = Arrangement.spacedBy(YuJianSpacing.sm)) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Text("鱼种判断", style = YuJianTypography.sectionTitle)
                            YuJianTextAction(
                                text = "不是这种鱼？改选",
                                onClick = { selectorVisible = true },
                            )
                        }
                        if (prediction.candidates.isNotEmpty()) {
                            Text(
                                text = "候选结果：" + prediction.candidates.take(3).joinToString(" · ") {
                                    "${presentationSpeciesName(it.speciesName)} ${(it.confidence * 100f).roundToInt()}%"
                                },
                                style = YuJianTypography.caption,
                            )
                        }
                    }
                }

                YuJianGlassCard(level = YuJianGlassLevel.Medium) {
                    Column(verticalArrangement = Arrangement.spacedBy(YuJianSpacing.sm)) {
                        Text("补充鱼获记录（可选）", style = YuJianTypography.sectionTitle)
                        Row(horizontalArrangement = Arrangement.spacedBy(YuJianSpacing.sm)) {
                            OutlinedTextField(
                                value = lengthInput,
                                onValueChange = { lengthInput = it },
                                label = { Text("体长 (cm)") },
                                singleLine = true,
                                modifier = Modifier.weight(1f),
                            )
                            OutlinedTextField(
                                value = weightInput,
                                onValueChange = { weightInput = it },
                                label = { Text("体重 (kg)") },
                                singleLine = true,
                                modifier = Modifier.weight(1f),
                            )
                        }
                        OutlinedTextField(
                            value = locationInput,
                            onValueChange = { locationInput = it },
                            label = { Text("钓点") },
                            singleLine = true,
                            modifier = Modifier.fillMaxWidth(),
                        )
                        OutlinedTextField(
                            value = storyInput,
                            onValueChange = { storyInput = it },
                            label = { Text("心得或备注") },
                            modifier = Modifier.fillMaxWidth(),
                        )
                    }
                }

                if (!saveError.isNullOrBlank()) {
                    YuJianGlassCard(level = YuJianGlassLevel.Light) {
                        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                            Text(saveError, style = YuJianTypography.body.copy(color = Color(0xFFB3261E)))
                            if (saveRequiresLogin) {
                                YuJianTextAction(text = "去登录", onClick = onLoginRequired)
                            }
                        }
                    }
                }

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(YuJianSpacing.sm),
                ) {
                    YuJianPrimaryButton(
                        text = "重拍",
                        variant = YuJianActionButtonVariant.SECONDARY,
                        enabled = !saving,
                        onClick = onRetry,
                        modifier = Modifier.weight(1f),
                    )
                    YuJianPrimaryButton(
                        text = "保存记录",
                        loading = saving,
                        onClick = { submitSave(RecognitionSaveDestination.HOME) },
                        modifier = Modifier.weight(2f).testTag("recognition_save_button"),
                    )
                }
                Spacer(Modifier.height(YuJianSpacing.md))
            }
        }
    }

    if (selectorVisible) {
        RecognitionSpeciesSelectorScreen(
            species = availableSpecies,
            resolveCoverUrl = speciesCoverUrlFor,
            selectedSpeciesId = selectedSpeciesId,
            entryContext = SpeciesSelectorEntryContext.RECOGNITION_RESULT,
            onBack = { selectorVisible = false },
            onSelect = { picked ->
                selectedSpeciesId = picked.id
                selectedSpeciesName = picked.nameCn
                selectorVisible = false
            },
            onUnconfirmed = { selectorVisible = false },
        )
    }
}

@Composable
fun RecognitionIssueScreen(
    image: SelectedImage?,
    result: ProductionRecognitionResult?,
    technicalFailure: Boolean,
    diagnostics: String,
    onCopyDiagnostics: () -> Unit,
    onExportDiagnostics: () -> Unit,
    onBack: () -> Unit,
    onChooseAnother: () -> Unit,
    onChooseGallery: () -> Unit,
) {
    val status = result?.status
    val reasonTitle = when {
        technicalFailure -> "识别服务处理异常"
        status == FishInputStatus.NO_FISH -> "没有在画面中找到鱼"
        status == FishInputStatus.FISH_TOO_SMALL ||
            status == FishInputStatus.INCOMPLETE_FISH ||
            status == FishInputStatus.UNCERTAIN -> "照片清晰度或构图不足"
        else -> "暂未识别出鱼种"
    }
    val reasonDetail = when {
        technicalFailure -> "本次识别流程遇到技术异常，你可以更换照片重试。"
        status == FishInputStatus.NO_FISH -> "请尽量让整条鱼位于画面中央并保持光线充足。"
        status == FishInputStatus.FISH_TOO_SMALL -> "请靠近一些拍摄，让鱼体占据画面的主要区域。"
        status == FishInputStatus.INCOMPLETE_FISH -> "鱼体边缘有遮挡或超出画面，请尽量拍全整条鱼。"
        status == FishInputStatus.MULTIPLE_FISH -> "画面中出现多条鱼，建议单条清晰拍摄以获得更准确的结果。"
        status == FishInputStatus.UNCERTAIN -> "画面主体不够清晰，请保持对焦清晰并避开强反光。"
        else -> result?.assessment?.qualityReason?.takeIf { it.isNotBlank() } ?: "请更换清晰、正面完整的鱼体照片重试。"
    }

    Box(Modifier.fillMaxSize()) {
        BgContentSurface()
        Column(
            modifier = Modifier
                .fillMaxSize()
                .navigationBarsPadding(),
        ) {
            YuJianBackCenterTitleTopBar(
                title = "识别提示",
                onBack = onBack,
            )
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .weight(1f)
                    .verticalScroll(rememberScrollState())
                    .padding(horizontal = YuJianSpacing.md, vertical = YuJianSpacing.md),
                verticalArrangement = Arrangement.spacedBy(YuJianSpacing.md),
            ) {
                image?.let { selected ->
                    Image(
                        bitmap = selected.bitmap.asImageBitmap(),
                        contentDescription = "未识别成功的照片",
                        contentScale = ContentScale.Crop,
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(240.dp)
                            .clip(YuJianRadius.heroCard),
                    )
                }
                YuJianGlassCard(level = YuJianGlassLevel.Medium) {
                    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        Text(reasonTitle, style = YuJianTypography.sectionTitle)
                        Text(reasonDetail, style = YuJianTypography.body)
                    }
                }
                YuJianPrimaryButton(
                    text = "重新拍照",
                    onClick = onChooseAnother,
                    modifier = Modifier.fillMaxWidth(),
                )
                YuJianPrimaryButton(
                    text = "从相册选择照片",
                    variant = YuJianActionButtonVariant.SECONDARY,
                    onClick = onChooseGallery,
                    modifier = Modifier.fillMaxWidth(),
                )
                if (diagnostics.isNotBlank()) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceEvenly,
                    ) {
                        YuJianTextAction(text = "复制诊断信息", onClick = onCopyDiagnostics)
                        YuJianTextAction(text = "导出诊断包", onClick = onExportDiagnostics)
                    }
                }
            }
        }
    }
}

@Composable
fun RecognitionSpeciesSelectorScreen(
    species: List<FishGuideItem>,
    resolveCoverUrl: (String?) -> String?,
    selectedSpeciesId: String?,
    entryContext: SpeciesSelectorEntryContext = SpeciesSelectorEntryContext.RECOGNITION_RESULT,
    onBack: () -> Unit,
    onSelect: (FishGuideItem) -> Unit,
    onUnconfirmed: () -> Unit = onBack,
) {
    var query by remember { mutableStateOf("") }
    val filtered = remember(species, query) {
        val q = query.trim()
        if (q.isEmpty()) species
        else species.filter {
            it.nameCn.contains(q, ignoreCase = true) ||
                it.aliases.any { alias -> alias.contains(q, ignoreCase = true) } ||
                it.category.contains(q, ignoreCase = true)
        }
    }

    Dialog(
        onDismissRequest = onBack,
        properties = DialogProperties(usePlatformDefaultWidth = false),
    ) {
        Box(Modifier.fillMaxSize().background(YuJianColors.LakeWhite)) {
            BgContentSurface()
            Column(
                modifier = Modifier
                    .fillMaxSize()
                    .navigationBarsPadding(),
            ) {
                YuJianBackCenterTitleTopBar(
                    title = if (entryContext == SpeciesSelectorEntryContext.EDIT_CONFIRMED) "改选鱼种" else "选择鱼种",
                    onBack = onBack,
                )
                OutlinedTextField(
                    value = query,
                    onValueChange = { query = it },
                    placeholder = { Text("搜索鱼种名称或别名") },
                    singleLine = true,
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = YuJianSpacing.md, vertical = YuJianSpacing.xs),
                )
                LazyColumn(
                    modifier = Modifier.fillMaxWidth().weight(1f),
                    contentPadding = PaddingValues(horizontal = YuJianSpacing.md, vertical = YuJianSpacing.sm),
                    verticalArrangement = Arrangement.spacedBy(YuJianSpacing.xs),
                ) {
                    items(filtered, key = { it.id }) { item ->
                        val isSelected = item.id == selectedSpeciesId
                        Surface(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clip(YuJianRadius.glassCard)
                                .clickable(role = Role.Button) { onSelect(item) },
                            shape = YuJianRadius.glassCard,
                            color = if (isSelected) YuJianColors.SoftGold.copy(alpha = 0.65f) else YuJianColors.GlassWhite,
                        ) {
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(horizontal = 14.dp, vertical = 12.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(12.dp),
                            ) {
                                RemoteImage(
                                    url = resolveCoverUrl(item.coverHeroImage ?: item.coverImage ?: item.catalogImage),
                                    contentDescription = item.nameCn,
                                    modifier = Modifier
                                        .size(48.dp)
                                        .clip(RoundedCornerShape(10.dp)),
                                )
                                Column(modifier = Modifier.weight(1f)) {
                                    Text(
                                        text = item.nameCn,
                                        style = YuJianTypography.sectionTitle,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis,
                                    )
                                    if (item.category.isNotBlank()) {
                                        Text(
                                            text = item.category,
                                            style = YuJianTypography.caption,
                                            maxLines = 1,
                                            overflow = TextOverflow.Ellipsis,
                                        )
                                    }
                                }
                                if (isSelected) {
                                    Icon(
                                        imageVector = Icons.Default.Check,
                                        contentDescription = "已选中",
                                        tint = YuJianColors.LakeBlue,
                                    )
                                }
                            }
                        }
                    }
                }
            }
        }
    }
}
