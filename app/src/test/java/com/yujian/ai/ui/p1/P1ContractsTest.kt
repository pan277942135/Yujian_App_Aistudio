package com.yujian.ai.ui.p1

import com.yujian.ai.session.FirstSavePromptState
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class P1ContractsTest {

    private fun baseRequest() = FirstSavePromptRequest(
        guestId = "guest_a",
        isLoggedIn = false,
        promptState = FirstSavePromptState.PENDING,
        destination = SaveLandingDestination.HOME,
        isForeground = true,
        homePhotoLanded = true,
        hasVerifiedHomeCard = true,
        localCatchCount = 1,
        correctionPromptVisible = false,
        otherModalVisible = false,
    )

    @Test
    fun firstSavePrompt_showsInlineWhenHomeLandedForPendingGuest() {
        assertEquals(FirstSavePromptDecision.SHOW_INLINE, FirstSavePromptCoordinator.evaluate(baseRequest()))
    }

    @Test
    fun firstSavePrompt_suppressesOnMemoryDestinationAndLoggedInAndConsumed() {
        assertEquals(
            FirstSavePromptDecision.SUPPRESS,
            FirstSavePromptCoordinator.evaluate(baseRequest().copy(destination = SaveLandingDestination.MEMORY)),
        )
        assertEquals(
            FirstSavePromptDecision.SUPPRESS,
            FirstSavePromptCoordinator.evaluate(baseRequest().copy(isLoggedIn = true)),
        )
        assertEquals(
            FirstSavePromptDecision.SUPPRESS,
            FirstSavePromptCoordinator.evaluate(baseRequest().copy(promptState = FirstSavePromptState.CONSUMED)),
        )
        assertEquals(
            FirstSavePromptDecision.SUPPRESS,
            FirstSavePromptCoordinator.evaluate(baseRequest().copy(promptState = FirstSavePromptState.EXPIRED)),
        )
    }

    @Test
    fun firstSavePrompt_defersWhenUnlandedOrCorrectionSheetVisible() {
        assertEquals(
            FirstSavePromptDecision.DEFER,
            FirstSavePromptCoordinator.evaluate(baseRequest().copy(homePhotoLanded = false)),
        )
        assertEquals(
            FirstSavePromptDecision.DEFER,
            FirstSavePromptCoordinator.evaluate(baseRequest().copy(correctionPromptVisible = true)),
        )
        assertEquals(
            FirstSavePromptDecision.DEFER,
            FirstSavePromptCoordinator.evaluate(baseRequest().copy(isForeground = false)),
        )
        assertEquals(
            FirstSavePromptDecision.DEFER,
            FirstSavePromptCoordinator.evaluate(baseRequest().copy(localCatchCount = 0)),
        )
    }

    @Test
    fun authEntryContext_omitsSyncCopyWhenNoLocalCatchesAndReflectsSingularVsPlural() {
        val empty = AuthEntryContext(localCatchCount = 0)
        assertFalse(empty.subtitle(AuthMode.LOGIN).contains("同步"))
        assertFalse(empty.subtitle(AuthMode.REGISTER).contains("同步"))
        assertEquals("登录", empty.primaryCta(AuthMode.LOGIN))
        assertEquals("注册并登录", empty.primaryCta(AuthMode.REGISTER))

        val one = AuthEntryContext(localCatchCount = 1)
        assertTrue(one.subtitle(AuthMode.REGISTER).contains("这条鱼获"))
        assertEquals("注册并同步", one.primaryCta(AuthMode.REGISTER))
        assertEquals("登录并同步", one.primaryCta(AuthMode.LOGIN))

        val many = AuthEntryContext(localCatchCount = 3)
        assertTrue(many.subtitle(AuthMode.REGISTER).contains("3 条鱼获"))

        val f08 = AuthEntryContext(autoLoginFailedUsername = "fisher01")
        assertTrue(f08.subtitle(AuthMode.LOGIN).contains("自动登录未完成"))
    }

    @Test
    fun syncSummary_reportsExactUnconfirmedCountAndGatesRetry() {
        val partial = CatchSyncSummary(
            status = CatchSyncStatus.PARTIAL_RETRY,
            confirmedCount = 2,
            pendingCount = 1,
            failedCount = 1,
        )
        assertEquals(2, partial.unconfirmedCount)
        assertTrue(partial.canRetry)
        assertTrue(partial.label().contains("2 条尚未确认"))

        val ok = CatchSyncSummary(status = CatchSyncStatus.ALL_CONFIRMED, confirmedCount = 4)
        assertFalse(ok.canRetry)
        assertTrue(ok.label().contains("4"))
    }

    @Test
    fun profileSaveOutcome_handlesBothPartialFailureDirections() {
        val nickOnly = ProfileSaveOutcome(
            nicknameAttempted = true,
            nicknameSaved = true,
            avatarAttempted = true,
            avatarSaved = false,
        )
        assertEquals("昵称已保存，头像没更新。", nickOnly.summaryMessage())
        assertEquals("重新上传头像", nickOnly.retryActionLabel())

        val avatarOnly = ProfileSaveOutcome(
            nicknameAttempted = true,
            nicknameSaved = false,
            avatarAttempted = true,
            avatarSaved = true,
        )
        assertEquals("头像已更新，昵称没保存。", avatarOnly.summaryMessage())
        assertEquals("重新保存昵称", avatarOnly.retryActionLabel())

        val clean = ProfileSaveOutcome(nicknameAttempted = true, nicknameSaved = true)
        assertNull(clean.summaryMessage())
        assertNull(clean.retryActionLabel())
    }

    @Test
    fun legalDocumentCatalog_neverExposesReviewRequiredPlaceholder() {
        LegalTab.entries.forEach { tab ->
            val doc = LegalDocumentCatalog.documentFor(tab)
            val combined = buildString {
                append(doc.title)
                append(doc.notice)
                doc.paragraphs.forEach(::append)
            }
            assertFalse(combined.contains("LEGAL COPY REVIEW REQUIRED"))
        }
    }

    @Test
    fun passwordPolicy_andUnverifiedCapabilityGates() {
        assertFalse(isValidRegisterPassword("12345"))
        assertTrue(isValidRegisterPassword("123456"))
        assertFalse(isValidRegisterPassword("      ")) // R3 §2.2: reject whitespace-only passwords
        assertTrue(isValidRegisterPassword(" a123 ")) // raw length 6, no silent trim
        assertFalse(isValidRegisterPassword("a".repeat(73)))

        val email = EmailBindingState(email = "user@example.com")
        assertFalse(email.canRequestCode)
        val recovery = PasswordRecoveryState(email = "user@example.com")
        assertFalse(recovery.canAdvance)
        val deletion = AccountDeletionState(
            acknowledgedImpact = true,
            confirmationInput = "注销",
            reauthVerified = true,
        )
        assertFalse(deletion.canSubmitDeletion)
    }
}
