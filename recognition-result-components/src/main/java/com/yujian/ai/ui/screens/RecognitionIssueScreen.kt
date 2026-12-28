package com.yujian.ai.ui.screens

import com.yujian.ai.ui.feedback.*
import androidx.compose.runtime.remember
import com.yujian.ai.ui.recognition.v3.ResultFaceState
import com.yujian.ai.ui.recognition.v3.ResultFields
import com.yujian.ai.ui.recognition.v3.ResultSurface
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.size
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.CameraAlt
import androidx.compose.material.icons.rounded.PhotoLibrary
import androidx.compose.material3.Icon
import com.yujian.ai.ai.ProductionRecognitionResult
import com.yujian.ai.model.SelectedImage
import com.yujian.ai.ui.designsystem.components.YuJianActionButtonVariant
import com.yujian.ai.ui.designsystem.components.YuJianBackCenterTitleTopBar
import com.yujian.ai.ui.designsystem.components.YuJianPrimaryButton
import com.yujian.ai.ui.identify.RecognitionUiState
import com.yujian.ai.ui.identify.resolveRecognitionUiState
import com.yujian.ai.ui.adaptive.rememberAdaptiveLayoutProfile
import com.yujian.ai.ui.adaptive.rememberSafeDrawingInsets
import com.yujian.ai.ui.recognition.result.RecognitionResultGeometryResolver
import com.yujian.ai.ui.recognition.result.RecognitionResultVisualState
import com.yujian.ai.ui.theme.DeepInk
import com.yujian.ai.ui.theme.MutedInk

@Composable
fun RecognitionIssueScreen(
    image: SelectedImage?,
    result: ProductionRecognitionResult?,
    technicalFailure: Boolean = false,
    diagnostics: String = "NOT_AVAILABLE",
    diagnosticsEnabled: Boolean = false,
    onCopyDiagnostics: () -> Unit = {},
    onExportDiagnostics: () -> Unit = {},
    onBack: () -> Unit,
    onChooseAnother: () -> Unit,
    onChooseGallery: () -> Unit,
) {
    RecognitionIssueContent(
        state = result?.let(::resolveRecognitionUiState), image = image, technicalFailure = technicalFailure,
        diagnostics = diagnostics, diagnosticsEnabled = diagnosticsEnabled, onCopyDiagnostics = onCopyDiagnostics,
        onExportDiagnostics = onExportDiagnostics, onBack = onBack, onChooseAnother = onChooseAnother,
        onChooseGallery = onChooseGallery,
    )
}

@Composable
fun RecognitionIssueContent(
    state: RecognitionUiState?,
    image: SelectedImage?,
    technicalFailure: Boolean = false,
    diagnostics: String = "NOT_AVAILABLE",
    diagnosticsEnabled: Boolean = false,
    onCopyDiagnostics: () -> Unit = {},
    onExportDiagnostics: () -> Unit = {},
    onBack: () -> Unit,
    onChooseAnother: () -> Unit,
    onChooseGallery: () -> Unit,
) {
    var showDiagnostics by rememberSaveable(state) { mutableStateOf(false) }
    val configuration = LocalConfiguration.current
    val safeInsets = rememberSafeDrawingInsets()
    val adaptiveProfile = rememberAdaptiveLayoutProfile(
        configuration.screenWidthDp.dp,
        configuration.screenHeightDp.dp,
    )
    BackHandler(onBack = onBack)
    val valid = image != null && !image.bitmap.isRecycled && image.bitmap.width > 0
    val scene = Issue.resolve(valid, image?.source == "gallery",
        technicalFailure || state == RecognitionUiState.TECHNICAL_FAILURE,
        state == RecognitionUiState.ERROR_NO_FISH, state == RecognitionUiState.ERROR_IMAGE_QUALITY).scene
    if (image != null && scene in 25..26) {
        val photo = remember(image) { image.bitmap.asImageBitmap() }
        val face = remember(image) { ResultFaceState() }
        Box(Modifier.fillMaxSize()) {
            BgContentSurface()
            ResultSurface(
                fields = ResultFields("",false,uprightWidthPx=photo.width,uprightHeightPx=photo.height,
                    photoIdentity=image.imageId, photoVersion=image.photoIdentity?.photoContentVersion ?: 0L,
                    exifOrientation=image.sourceExifOrientation ?: 1),
                actions=null, h=440f, fixedPhoto=true, pendingBack=onBack,
                hero = { modifier ->
                    ResultHeroABFace(photo,null,face,modifier,choiceEdge=true,onBounds={})
                },
                pending = { ResultChoices(scene,true,primary=onChooseAnother,secondary=onChooseGallery) },
            )
        }
        return
    }
    val geometry = RecognitionResultGeometryResolver.resolve(adaptiveProfile, RecognitionResultVisualState.TECHNICAL)
    val copy = rfTitle(scene) to rfBody(scene)
    Box(Modifier.fillMaxSize()) {
        BgContentSurface()
        Column(Modifier.fillMaxSize(), horizontalAlignment = Alignment.CenterHorizontally) {
            YuJianBackCenterTitleTopBar(title = "识别结果", onBack = onBack)
            Column(
                Modifier.weight(1f)
                    .widthIn(max = RecognitionResultGeometryResolver.MAX_CONTENT_WIDTH_DP.dp)
                    .fillMaxWidth()
                    .padding(start = safeInsets.start, end = safeInsets.end)
                    .verticalScroll(rememberScrollState())
                    .padding(bottom = 20.dp + safeInsets.bottom),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.Top,
            ) {
                Spacer(Modifier.height(8.dp))
                image?.takeIf { valid }?.let {
                    ResultHeroViewport(
                        bitmap = it.bitmap.asImageBitmap(), bbox = null,
                        widthDp = geometry.heroWidthDp, heightDp = geometry.heroHeightDp,
                        evidenceFirst = true,
                    )
                }
                Spacer(Modifier.height(16.dp))
                ResultRecoverySurface(
                    modifier = Modifier.fillMaxWidth().padding(horizontal = geometry.horizontalMarginDp.dp),
                    fillAlpha = 0.91f,
                    borderAlpha = 0.84f,
                ) {
                    Column(
                        Modifier.fillMaxWidth().padding(16.dp),
                        verticalArrangement = Arrangement.spacedBy(10.dp),
                        horizontalAlignment = Alignment.CenterHorizontally,
                    ) {
                        Text(
                            copy.first,
                            modifier = Modifier.fillMaxWidth(),
                            textAlign = TextAlign.Center,
                            color = DeepInk,
                            fontSize = 21.sp,
                            lineHeight = 30.sp,
                            fontWeight = FontWeight.SemiBold,
                        )
                        Text(
                            copy.second,
                            modifier = Modifier.fillMaxWidth(),
                            textAlign = TextAlign.Center,
                            color = MutedInk,
                            fontSize = 16.sp,
                            lineHeight = 23.sp,
                        )
                        if (diagnosticsEnabled) TextButton(onClick = { showDiagnostics = !showDiagnostics }) {
                            Text(if (showDiagnostics) "收起诊断" else "查看诊断")
                        }
                        androidx.compose.animation.AnimatedVisibility(visible = diagnosticsEnabled && showDiagnostics) {
                            Column {
                            Text("识别诊断", color = DeepInk, fontWeight = FontWeight.SemiBold)
                            Text(
                                diagnostics.take(12_000),
                                modifier = Modifier.fillMaxWidth(), color = MutedInk,
                                fontSize = 14.sp, lineHeight = 20.sp,
                            )
                            TextButton(onClick = onCopyDiagnostics) { Text("复制完整诊断日志") }
                            TextButton(onClick = onExportDiagnostics) { Text("导出诊断 ZIP") }
                            }
                        }
                        Spacer(Modifier.height(4.dp))
                        // RR04 draws these actions directly on its Result surface, avoiding the shared Material button's extra surface/elevation layer.
                        YuJianPrimaryButton(
                                text = if (scene == 24) rfAction(23) else rfAction(19), onClick = onChooseAnother,
                                modifier = Modifier.fillMaxWidth(),
                                variant = YuJianActionButtonVariant.PRIMARY,
                                leadingIcon = {
                                    Icon(
                                        imageVector = Icons.Rounded.CameraAlt,
                                        contentDescription = null,
                                        modifier = Modifier.size(18.dp),
                                    )
                                },
                            )
                        YuJianPrimaryButton(
                                text = if (scene == 20) rfAction(20) else rfAction(25,true), onClick = onChooseGallery,
                                modifier = Modifier.fillMaxWidth(),
                                variant = YuJianActionButtonVariant.SECONDARY_STRONG,
                                leadingIcon = {
                                    Icon(
                                        imageVector = Icons.Rounded.PhotoLibrary,
                                        contentDescription = null,
                                        modifier = Modifier.size(18.dp),
                                    )
                                },
                            )
                    }
                }
            }
        }
    }
}
