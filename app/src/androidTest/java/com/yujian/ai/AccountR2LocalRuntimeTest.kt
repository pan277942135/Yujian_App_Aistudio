package com.yujian.ai

import androidx.activity.ComponentActivity
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.size
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.mutableStateOf
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.text.TextLayoutResult
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.dp
import com.yujian.ai.auth.AuthRepository
import com.yujian.ai.catches.CatchStatistics
import com.yujian.ai.session.UserSession
import com.yujian.ai.ui.screens.AboutYujianScreen
import com.yujian.ai.ui.screens.AccountLoginScreen
import com.yujian.ai.ui.screens.AccountMyScreen
import com.yujian.ai.ui.screens.CorrectionConsentPromptSheet
import com.yujian.ai.ui.screens.EditProfileScreen
import com.yujian.ai.ui.screens.LegalDocumentScreen
import com.yujian.ai.ui.theme.YujianTheme
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test

/** Local component boundaries only. No production session, navigation graph or service calls. */
class AccountR2LocalRuntimeTest {
    @get:Rule val rule = createAndroidComposeRule<ComponentActivity>()

    private val profile = UserSession(
        accessToken = "runtime-test-token",
        userId = "account-1",
        username = "angler_2025",
        nickname = "渔见",
        avatarUrl = null,
    )
    private val events = mutableListOf<String>()
    private fun expect(vararg expected: String) {
        rule.runOnIdle { assertEquals(expected.toList(), events.toList()) }
    }

    private fun listItem(match: SemanticsMatcher): SemanticsNodeInteraction {
        rule.onNode(hasScrollToIndexAction()).performScrollToNode(match)
        return rule.onNode(match).performScrollTo().assertIsDisplayed()
    }

    private fun SemanticsNodeInteraction.tap() {
        assertIsDisplayed().assertHasClickAction().assertIsEnabled().performTouchInput { click(center) }
    }

    private fun back() = rule.onNodeWithContentDescription("返回").tap()
    private fun row(label: String) = listItem(hasText(label) and hasClickAction()).tap()

    // NAV13 / AC05 / AC09. A null avatar uses the shipped fallback with a labelled parent action.
    @Test fun profileBothEditTargetsStatsAndSettings() {
        val stats = CatchStatistics(totalCatches = 12, speciesCount = 3, recordDays = 5)
        rule.setContent {
            YujianTheme {
                AccountMyScreen(
                    profile = profile, statistics = stats, recordDays = stats.recordDays,
                    onEditProfile = { events += "edit" }, onAccountSecurity = { events += "security" },
                    onAbout = { events += "about" }, onOpenFishGuide = { events += "guide" },
                    onOpenMyCatches = { events += "catches" }, onOpenRecordCalendar = { events += "calendar" },
                    onDataPrivacy = { events += "privacy" }, onBack = { events += "back" },
                )
            }
        }
        rule.onNodeWithText("我的设置").assertIsDisplayed()
        rule.onNodeWithText(profile.nickname).assertIsDisplayed()
        rule.onNodeWithText(profile.username).assertIsDisplayed()
        val avatar = SemanticsMatcher("avatar edit action") { node ->
            node.config.contains(SemanticsActions.OnClick) &&
                node.config[SemanticsActions.OnClick].label == "编辑个人资料"
        }
        rule.onNode(avatar).tap()
        expect("edit")
        fun stat(action: String, value: String, label: String) {
            listItem(hasContentDescription(action)).assertTextContains(value).assertTextContains(label).tap()
        }
        stat("查看鱼种图鉴", "3", "鱼种")
        stat("查看我的鱼获", "12", "鱼获")
        stat("查看记录日历", "5", "记录天数")
        expect("edit", "guide", "catches", "calendar")
        row("编辑个人资料")
        row("账号与安全")
        row("数据与隐私")
        row("关于渔见")
        back()
        expect("edit", "guide", "catches", "calendar", "edit", "security", "privacy", "about", "back")
    }

    // NAV18. Both logout decisions only reach test callbacks.
    @Test fun securityLogoutRequiresExplicitConfirmation() {
        rule.setContent {
            YujianTheme {
                AccountLoginScreen(
                    profile = profile,
                    onChangePassword = { events += "password" }, onDataPrivacy = { events += "privacy" },
                    onLogout = { events += "logout" }, onBack = { events += "back" },
                )
            }
        }
        rule.onNodeWithText("账号与安全").assertIsDisplayed()
        rule.onNodeWithText("当前账号").assertIsDisplayed()
        rule.onNodeWithText(profile.username).assertIsDisplayed()
        row("修改密码")
        row("数据与隐私")
        row("退出当前账号")
        rule.onNodeWithText("退出当前账号？").assertIsDisplayed()
        rule.onNodeWithText("下次查看账号中的鱼获时需要重新登录。").assertIsDisplayed()
        rule.onNodeWithText("取消").tap()
        rule.onNodeWithText("退出当前账号？").assertDoesNotExist()
        expect("password", "privacy")
        row("退出当前账号")
        rule.onNodeWithText("退出账号").tap()
        rule.onNodeWithText("退出当前账号？").assertDoesNotExist()
        expect("password", "privacy", "logout")
        back()
        expect("password", "privacy", "logout", "back")
    }

    // NAV21 / NAV22 / NAV23. Constrain height so even the shorter agreement overflows.
    @Test fun aboutShowsInstalledVersionAndBothLargeTypeDocumentsReturnToAbout() {
        val context = rule.activity
        val version = context.packageManager.getPackageInfo(context.packageName, 0).versionName.orEmpty()
        assertTrue(version.isNotBlank())
        val document = mutableStateOf<String?>(null)
        rule.setContent {
            YujianTheme {
                val title = document.value
                if (title == null) {
                    AboutYujianScreen(
                        onPrivacyPolicy = { document.value = "隐私政策" },
                        onUserAgreement = { document.value = "用户协议" },
                        onBack = { events += "about-back" },
                    )
                } else {
                    val density = LocalDensity.current.density
                    CompositionLocalProvider(LocalDensity provides Density(density, fontScale = 1.7f)) {
                        Box(Modifier.size(360.dp, 410.dp)) {
                            LegalDocumentScreen(
                                title = title, isPrivacyPolicy = title == "隐私政策",
                                onBack = { events += title; document.value = null },
                            )
                        }
                    }
                }
            }
        }
        fun verifyDocument(title: String, opening: String, ending: String) {
            rule.onNodeWithText("关于渔见").assertIsDisplayed()
            listItem(hasText("Version $version"))
            row(title)
            rule.onNodeWithText(title).assertIsDisplayed()
            val body = rule.onNodeWithText(opening, substring = true, useUnmergedTree = true).assertIsDisplayed()
            val text = body.fetchSemanticsNode()
            val layouts = mutableListOf<TextLayoutResult>()
            val read = checkNotNull(text.config[SemanticsActions.GetTextLayoutResult].action)
            rule.runOnIdle { assertTrue(read(layouts)) }
            val layout = layouts.single()
            assertEquals(1.7f, layout.layoutInput.density.fontScale, .01f)
            assertTrue(layout.layoutInput.text.text.contains(ending))
            assertFalse(layout.hasVisualOverflow)
            val list = rule.onNode(hasScrollToIndexAction()).assertIsDisplayed()
            val before = body.getUnclippedBoundsInRoot()
            val viewport = list.getUnclippedBoundsInRoot()
            assertTrue(before.bottom > viewport.bottom)
            list.performSemanticsAction(SemanticsActions.ScrollBy) { scroll -> scroll(0f, 10_000f) }
            rule.waitForIdle()
            val after = body.getUnclippedBoundsInRoot()
            assertTrue(after.top < before.top)
            assertTrue(after.bottom <= viewport.bottom + 1.dp && after.bottom > viewport.top)
            back()
            rule.onNodeWithText("关于渔见").assertIsDisplayed()
        }
        verifyDocument("隐私政策", "渔见用于帮助你拍照识鱼", "查看并修改 AI 模型改进授权")
        verifyDocument("用户协议", "欢迎使用渔见", "上传内容和填写信息合法、真实")
        back()
        expect("隐私政策", "用户协议", "about-back")
    }

    // AC07 and the local discard branch of AC08. Never submit, even for valid drafts.
    @Test fun nicknameUnicodeBoundariesAndDiscard() {
        val offline = AuthRepository(baseUrl = "")
        rule.setContent {
            YujianTheme {
                EditProfileScreen(
                    profile = profile, authRepository = offline,
                    onProfileUpdated = { events += "unexpected-update" },
                    onAuthenticationExpired = { events += "unexpected-expiry" },
                    onBack = { events += "back" },
                )
            }
        }
        fun save(): SemanticsNodeInteraction {
            listItem(hasTestTag("edit_profile_save"))
            return rule.onNode(hasText("保存修改") and
                SemanticsMatcher.expectValue(SemanticsProperties.Role, Role.Button)).assertIsDisplayed()
        }
        fun draft(value: String, count: Int, enabled: Boolean, error: String? = null) {
            val field = listItem(hasTestTag("edit_profile_nickname"))
            if (value.isEmpty()) field.performTextClearance() else field.performTextReplacement(value)
            rule.onNodeWithText("$count/20", useUnmergedTree = true).performScrollTo().assertIsDisplayed()
            if (error != null) {
                rule.onNodeWithText(error, useUnmergedTree = true).performScrollTo().assertIsDisplayed()
            }
            if (enabled) save().assertIsEnabled() else save().assertIsNotEnabled()
        }
        save().assertIsNotEnabled()
        draft("  渔见  ", 2, false)
        draft("", 0, false, "昵称不能为空")
        draft("   ", 0, false, "昵称不能为空")
        draft("  鱼  ", 1, true)
        draft("🙂", 1, true)
        draft("  鱼A🙂  ", 3, true)
        draft("鱼🙂".repeat(10), 20, true)
        draft("鱼🙂".repeat(10) + "鱼", 21, false, "昵称不能超过 20 个字符")
        draft("新昵称", 3, true)
        back()
        rule.onNodeWithText("放弃本次修改？").assertIsDisplayed()
        rule.onNodeWithText("继续编辑").tap()
        listItem(hasTestTag("edit_profile_nickname")).assertTextContains("新昵称")
        expect()
        back()
        rule.onNodeWithText("放弃修改").tap()
        expect("back")
        listItem(hasTestTag("edit_profile_nickname")).assertTextContains(profile.nickname)
        save().assertIsNotEnabled()
    }

    // SUB02. Local state models the parent receiving a choice, a failure and a retry.
    @Test fun correctionConsentDeclineDismissBusyRetryAndReopen() {
        val visible = mutableStateOf(true)
        val loading = mutableStateOf(false)
        val failure = mutableStateOf<String?>(null)
        rule.setContent {
            YujianTheme {
                if (visible.value) {
                    CorrectionConsentPromptSheet(
                        onEnable = { events += "enable"; loading.value = true; failure.value = null },
                        onDismiss = { events += "dismiss"; visible.value = false },
                        loading = loading.value, error = failure.value,
                    )
                }
            }
        }
        fun panel() {
            rule.mainClock.advanceTimeBy(450L)
            rule.waitForIdle()
            rule.onNodeWithText("帮助改善鱼种识别").assertIsDisplayed()
            rule.onNodeWithText("允许用于模型改进").performScrollTo().assertIsDisplayed().assertIsEnabled()
        }
        fun reopen() {
            rule.onNodeWithText("帮助改善鱼种识别").assertDoesNotExist()
            rule.runOnIdle { visible.value = true }
            panel()
        }
        panel()
        rule.onNodeWithText("暂不开启").performScrollTo().tap()
        expect("dismiss")
        reopen()
        rule.onNodeWithContentDescription("下拉关闭").performSemanticsAction(SemanticsActions.Dismiss)
        rule.mainClock.advanceTimeBy(350L)
        expect("dismiss", "dismiss")
        reopen()
        rule.onNodeWithText("允许用于模型改进").tap()
        rule.onNodeWithText("暂不开启").assertIsNotEnabled()
        rule.onNodeWithContentDescription("关闭面板").assertIsNotEnabled()
        val handle = rule.onNodeWithContentDescription("下拉关闭").fetchSemanticsNode()
        assertFalse(handle.config.contains(SemanticsActions.Dismiss))
        rule.onNode(SemanticsMatcher.expectValue(SemanticsProperties.StateDescription, "正在加载"))
            .assertIsDisplayed().assertIsNotEnabled()
        expect("dismiss", "dismiss", "enable")
        rule.runOnIdle { loading.value = false; failure.value = "未能确认授权状态，请重试" }
        rule.onNodeWithText("未能确认授权状态，请重试").performScrollTo().assertIsDisplayed()
        rule.onNodeWithText("重试授权").performScrollTo().tap()
        expect("dismiss", "dismiss", "enable", "enable")
        rule.runOnIdle { visible.value = false; loading.value = false }
        reopen()
        rule.onNodeWithText("未能确认授权状态，请重试").assertDoesNotExist()
        rule.onNodeWithText("重试授权").assertDoesNotExist()
        expect("dismiss", "dismiss", "enable", "enable")
    }
}
