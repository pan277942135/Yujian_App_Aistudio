package com.yujian.ai

import android.graphics.Bitmap
import android.graphics.BitmapFactory
import androidx.activity.ComponentActivity
import androidx.compose.ui.test.hasScrollToIndexAction
import androidx.compose.ui.test.hasTestTag
import androidx.compose.ui.test.performScrollToNode
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsEnabled
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.assertTextContains
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.hasText
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performTextClearance
import androidx.compose.ui.test.performTextInput
import androidx.test.platform.app.InstrumentationRegistry
import com.yujian.ai.auth.AuthRepository
import com.yujian.ai.session.UserSession
import com.yujian.ai.ui.screens.AvatarCropSourceRect
import com.yujian.ai.ui.screens.ChangePasswordScreen
import com.yujian.ai.ui.screens.EditProfileScreen
import com.yujian.ai.ui.screens.deletePendingAvatar
import com.yujian.ai.ui.screens.writeAvatarCrop
import java.io.File
import java.io.FileOutputStream
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test

class AccountPrivacyRuntimeTest {
    private fun primaryButton(text: String) = composeRule.onNode(
        hasText(text) and SemanticsMatcher.expectValue(SemanticsProperties.Role, Role.Button),
    )

    @get:Rule
    val composeRule = createAndroidComposeRule<ComponentActivity>()

    private val profile = UserSession(
        accessToken = "runtime-test-token",
        userId = "account-1",
        username = "angler_2025",
        nickname = "渔见",
        avatarUrl = null,
    )

    @Test
    fun editProfileShowsReadOnlyAccountAndValidatesUnicodeNickname() {
        composeRule.setContent {
            EditProfileScreen(
                profile = profile,
                authRepository = AuthRepository(),
                onProfileUpdated = {},
                onAuthenticationExpired = {},
                onBack = {},
            )
        }

        val form = composeRule.onNode(hasScrollToIndexAction())
        fun save() = form.performScrollToNode(hasTestTag("edit_profile_save")).let {
            primaryButton("保存修改").assertIsDisplayed()
        }
        composeRule.onNodeWithText("编辑个人资料").assertIsDisplayed()
        saveScreenshot("account_profile_idle.png")
        composeRule.onNodeWithText("账号").performScrollTo().assertIsDisplayed()
        composeRule.onNodeWithText("angler_2025").performScrollTo().assertIsDisplayed()
        composeRule.onNodeWithText("账号无法修改").performScrollTo().assertIsDisplayed()
        save().assertIsNotEnabled()

        composeRule.onNodeWithTag("edit_profile_nickname").performTextClearance()
        composeRule.onNodeWithTag("edit_profile_nickname").performTextInput("🙂".repeat(21))
        composeRule.onNodeWithText("21 / 20").assertExists()
        composeRule.onNodeWithText("昵称不能超过 20 个字符").assertExists()
        save().assertIsNotEnabled()
        saveScreenshot("account_profile_invalid_nickname.png")

        composeRule.onNodeWithTag("edit_profile_nickname").performTextClearance()
        composeRule.onNodeWithTag("edit_profile_nickname").performTextInput("新昵称")
        save().assertIsEnabled()
        form.performScrollToNode(hasText("更换头像"))
        composeRule.onNodeWithText("更换头像").performClick()
        composeRule.onNodeWithText("拍照").assertIsDisplayed()
        composeRule.onNodeWithText("从相册选择").assertIsDisplayed()
        composeRule.onNodeWithText("取消").assertIsDisplayed()
        saveScreenshot("account_avatar_source_sheet.png")
        composeRule.onNodeWithText("取消").performClick()
        assertTrue(
            composeRule.onAllNodesWithText("头像预览已暂存，尚未上传")
                .fetchSemanticsNodes()
                .isEmpty(),
        )
    }

    @Test
    fun changePasswordVisibilityIsExplicitAndAccessible() {
        composeRule.setContent {
            ChangePasswordScreen(
                authRepository = AuthRepository(),
                accessToken = profile.accessToken,
                onAuthenticationExpired = {},
                onBack = {},
            )
        }
        composeRule.onNodeWithTag("change_password_current").performTextInput("secret123")
        composeRule.onNodeWithContentDescription("显示当前密码").performClick()
        composeRule.onNodeWithTag("change_password_current").assertTextContains("secret123")
        saveScreenshot("account_change_password_visible.png")
    }

    @Test
    fun avatarCropOutputIsSquareAndNoLargerThan1024Pixels() {
        val context = InstrumentationRegistry.getInstrumentation().targetContext
        val source = Bitmap.createBitmap(1400, 1200, Bitmap.Config.ARGB_8888)
        val uri = writeAvatarCrop(context, source, AvatarCropSourceRect(left = 100, top = 50, side = 1100))
        try {
            val output = BitmapFactory.decodeFile(requireNotNull(uri.path))
            try {
                assertEquals(1024, output.width)
                assertEquals(output.width, output.height)
            } finally {
                output.recycle()
            }
        } finally {
            source.recycle()
            deletePendingAvatar(uri)
        }
    }

    private fun saveScreenshot(name: String) {
        composeRule.waitForIdle()
        val instrumentation = InstrumentationRegistry.getInstrumentation()
        val bitmap = instrumentation.uiAutomation.takeScreenshot()
        val root = File(instrumentation.targetContext.getExternalFilesDir(null), "login_v2")
        check(root.exists() || root.mkdirs())
        FileOutputStream(File(root, name)).use { output ->
            check(bitmap.compress(Bitmap.CompressFormat.PNG, 100, output))
        }
        // The secondary Android user cannot export via the owner's shared storage.
        val local = File(instrumentation.targetContext.filesDir, "qa_login_v2")
        check(local.exists() || local.mkdirs())
        File(root, name).copyTo(File(local, name), overwrite = true)
        bitmap.recycle()
    }
}
