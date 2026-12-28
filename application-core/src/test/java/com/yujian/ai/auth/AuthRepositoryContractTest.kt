package com.yujian.ai.auth

import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.IOException

class AuthRepositoryContractTest {
    @Test
    fun unwrapEnvelopeReturnsDataOnSuccessCode() {
        val envelope = JSONObject()
            .put("code", "00000")
            .put("msg", "ok")
            .put("data", JSONObject().put("id", "u-1").put("username", "angler"))

        val result = AuthRepository.unwrapEnvelope(envelope, 200)
        assertEquals("u-1", result.getString("id"))
    }

    @Test(expected = ApiException::class)
    fun unwrapEnvelopeRejectsBusinessFailureWithNullData() {
        val envelope = JSONObject()
            .put("code", "A0201")
            .put("msg", "账号或密码错误")
            .put("data", JSONObject.NULL)

        AuthRepository.unwrapEnvelope(envelope, 200)
    }

    @Test(expected = ApiException::class)
    fun unwrapEnvelopeRejectsBusinessFailureWithoutDataField() {
        val envelope = JSONObject()
            .put("code", "E5001")
            .put("msg", "服务异常")

        AuthRepository.unwrapEnvelope(envelope, 200)
    }

    @Test
    fun unwrapEnvelopePassesThroughPlainJsonObject() {
        val plain = JSONObject().put("access_token", "tok-123")
        assertEquals("tok-123", AuthRepository.unwrapEnvelope(plain, 200).getString("access_token"))
    }

    @Test
    fun privacyFromParsesExplicitBooleanAndNullOptionalFields() {
        val enabledJson = JSONObject().put(
            "ai_model_improvement",
            JSONObject()
                .put("enabled", true)
                .put("updated_at", JSONObject.NULL)
                .put("consent_version", "AI_MODEL_IMPROVEMENT_V1"),
        )
        val enabled = AuthRepository.privacyFrom(enabledJson)
        assertTrue(enabled.enabled)
        assertNull(enabled.updatedAt)
        assertEquals("AI_MODEL_IMPROVEMENT_V1", enabled.consentVersion)

        val disabledJson = JSONObject().put(
            "ai_model_improvement",
            JSONObject().put("enabled", false),
        )
        assertFalse(AuthRepository.privacyFrom(disabledJson).enabled)
    }

    @Test(expected = IOException::class)
    fun privacyFromRejectsMissingEnabledFlag() {
        AuthRepository.privacyFrom(
            JSONObject().put("ai_model_improvement", JSONObject().put("consent_version", "V1")),
        )
    }

    @Test(expected = IOException::class)
    fun privacyFromRejectsNullEnabledFlag() {
        AuthRepository.privacyFrom(
            JSONObject().put("ai_model_improvement", JSONObject().put("enabled", JSONObject.NULL)),
        )
    }

    @Test(expected = IOException::class)
    fun privacyFromRejectsNonBooleanEnabledFlag() {
        AuthRepository.privacyFrom(
            JSONObject().put("ai_model_improvement", JSONObject().put("enabled", "true")),
        )
    }
}
