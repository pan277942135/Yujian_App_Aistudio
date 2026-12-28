package com.yujian.ai

import androidx.compose.material3.MaterialTheme
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import com.yujian.ai.ui.identify.RecognitionUiState
import com.yujian.ai.ui.screens.RecognitionIssueContent
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test

class R1BlurRecoveryTest {
    @get:Rule val compose = createComposeRule()

    @Test fun imageQualityShowsNoDiagnosticsAndGalleryIsReachable() {
        var galleryCount = 0
        compose.setContent {
            MaterialTheme {
                RecognitionIssueContent(
                    state = RecognitionUiState.ERROR_IMAGE_QUALITY, image = null,
                    diagnostics = "R1 fixture", diagnosticsEnabled = false,
                    onBack = { error("Unexpected back") }, onChooseAnother = { error("Unexpected retake") },
                    onChooseGallery = { galleryCount++ },
                )
            }
        }
        compose.onNodeWithText("照片不够清晰，无法识别").assertIsDisplayed()
        for (label in listOf("没有找到可识别的鱼", "查看诊断", "识别诊断", "复制完整诊断日志", "导出诊断 ZIP", "R1 fixture", "保存鱼获")) {
            compose.onNodeWithText(label).assertDoesNotExist()
        }
        compose.onNodeWithText("从相册选择").performScrollTo().performClick()
        compose.runOnIdle { assertEquals(1, galleryCount) }
    }
}
