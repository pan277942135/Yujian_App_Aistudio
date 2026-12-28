package com.yujian.ai.ui.screens

import com.yujian.ai.auth.AccountProfile
import com.yujian.ai.auth.ApiException
import com.yujian.ai.auth.ProfileReadFailure
import kotlinx.coroutines.runBlocking
import org.junit.Assert.*
import org.junit.Test

class ProfileReceiptTest {
    private val actual = AccountProfile("A", "fixture", "updated", "/avatar")

    @Test fun onlyFailedFieldsAreRetriedAndSummaryMatches() = runBlocking {
        for (nameOk in listOf(true, false)) for (photoOk in listOf(true, false)) {
            var names = 0
            var photos = 0
            var reads = 0
            suspend fun attempt(name: Boolean, photo: Boolean) = saveProfileFields(
                "A", actual.nickname.takeIf { name }, photo, false, { true },
                { if (++names == 1 && !nameOk) throw ApiException(422, "fixture") else actual },
                { if (++photos == 1 && !photoOk) throw ApiException(400, "fixture") else actual },
                { reads++; actual }, { true }, { true },
            )
            val first = attempt(true, true)
            assertEquals(if (nameOk || photoOk) 1 else 0, reads)
            assertEquals(nameOk, first.nicknameSaved)
            assertEquals(photoOk, first.avatarSaved)
            val (summary, action) = when {
                nameOk && photoOk -> "头像和昵称已更新。" to null
                nameOk -> "昵称已保存，头像没更新。" to "重新上传头像"
                photoOk -> "头像已更新，昵称没保存。" to "重新保存昵称"
                else -> "头像和昵称都没保存成功。" to "重新保存"
            }
            assertEquals(summary, first.summaryMessage())
            assertEquals(action, first.retryActionLabel())
            if (first.hasAnyFailure) assertFalse(attempt(!nameOk, !photoOk).hasAnyFailure)
            assertEquals(if (nameOk) 1 else 2, names)
            assertEquals(if (photoOk) 1 else 2, photos)
        }
    }

    @Test fun lostReceiptChecksWithoutSecondWriteAndRequiresMedia() = runBlocking {
        var writes = 0
        var reads = 0
        var published: AccountProfile? = null
        suspend fun run(check: Boolean, matches: Boolean) = saveProfileFields(
            "A", null, true, check, { true }, { error("unexpected nickname") },
            { writes++; throw java.net.SocketTimeoutException() },
            { if (++reads == 1) throw java.io.IOException() else actual },
            { matches }, { published = it; true },
        )
        val lost = run(false, false)
        assertEquals("重新检查", lost.retryActionLabel())
        assertEquals("暂时查不到保存结果。", lost.summaryMessage())
        assertNull(published)
        assertFalse(run(true, false).avatarSaved)
        assertTrue(run(true, true).avatarSaved)
        assertNotEquals(actual.avatarUrl, published?.avatarUrl)
        assertEquals(1, writes)
        assertEquals(3, reads)
    }

    @Test fun expiredOrStaleSessionCannotStartSecondWrite() = runBlocking {
        var active = true
        suspend fun attempt(expire: Boolean) = saveProfileFields(
            "A", "updated", true, false, { active },
            { if (expire) throw ApiException(401, "") else { active = false; actual } },
            { error("unexpected upload") }, { error("unexpected read") },
            { error("unexpected media") }, { error("unexpected publish") },
        )
        assertEquals("请重新登录。", attempt(true).summaryMessage())
        assertTrue(runCatching { attempt(false) }.exceptionOrNull() is kotlinx.coroutines.CancellationException)
    }

    @Test fun validationAndProfileErrorsStaySeparateFromCredentialRejection() {
        val expired = ApiException(401, "")
        assertEquals("暂时无法加载账号信息，请重试。", authStageError(ProfileReadFailure(expired)))
        assertEquals("账号或密码不正确，请重新输入。", authStageError(expired))
        for (status in listOf(400,422)) {
            assertNull(authStageError(ApiException(status, "")))
            assertEquals(ACCOUNT_FORMAT_HINT, authStageError(ApiException(status, "", field = "username")))
            assertEquals("请检查密码格式。", authStageError(ApiException(status, "", field = "password")))
        }
    }
}
