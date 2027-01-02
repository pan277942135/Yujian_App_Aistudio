package com.yujian.ai.auth

import android.content.Context
import android.net.Uri
import com.yujian.ai.core.BuildConfig
import com.yujian.ai.network.normalizeHttpBaseUrl
import com.yujian.ai.session.UserSession
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.json.JSONObject
import java.io.IOException
import java.net.HttpURLConnection
import java.net.URL
import java.util.UUID



data class AccountProfile(
    val id: String,
    val username: String,
    val nickname: String,
    val avatarUrl: String?,
    val profileVersion: Long? = null,
)

data class AiModelImprovementSettings(
    val enabled: Boolean,
    val updatedAt: String?,
    val consentVersion: String?,
)

class AuthRepository(
    private val baseUrl: String = BuildConfig.USER_API_BASE_URL,
) {
    suspend fun register(username: String, password: String, nickname: String) = withContext(Dispatchers.IO) {
        val displayName = nickname.trim()
        require(username.matches(Regex("[A-Za-z0-9_-]{3,32}"))) { "用户名须为 3–32 位字母、数字、下划线或短横线" }
        require(password.codePointCount(0, password.length) in 6..72 && password.toByteArray().size <= 72) { "密码至少 6 个字符且不能超过 72 字节" }
        require(displayName.codePointCount(0, displayName.length) in 1..20) { "昵称须为 1–20 个字符" }
        request(
            path = "/api/v1/auth/register",
            body = JSONObject().put("username", username).put("password", password).put("nickname", displayName),
        ).also {
            check(it.getString("username") == username && !it.has("access_token"))
            check(it.getString("user_id").isNotBlank())
        }
    }

    suspend fun login(username: String, password: String): UserSession = withContext(Dispatchers.IO) {
        val response = request(
            path = "/api/v1/auth/login",
            body = JSONObject().put("username", username).put("password", password),
        )
        val accessToken = response.optNonNullString("access_token")
            ?: response.optNonNullString("accessToken")
            ?: throw IOException("登录响应缺少 access token")
        val profile = try { getProfile(accessToken) }
        catch (cancelled: kotlinx.coroutines.CancellationException) { throw cancelled }
        catch (error: Exception) { throw ProfileReadFailure(error) }
        UserSession(
            accessToken = accessToken,
            userId = profile.id,
            username = profile.username,
            nickname = profile.nickname,
            avatarUrl = profile.avatarUrl,
            profileVersion = profile.profileVersion,
        )
    }

    suspend fun getProfile(accessToken: String): AccountProfile = withContext(Dispatchers.IO) {
        val response = try {
            request("/api/v1/me", "GET", accessToken)
        } catch (error: ApiException) {
            if (error.statusCode != 404 || error.businessCode != null) throw error
            request("/api/v1/users/me", "GET", accessToken)
        }
        profileFrom(response)
    }

    suspend fun updateProfile(accessToken: String, nickname: String, version: Long? = null): AccountProfile = withContext(Dispatchers.IO) {
        val expected = version ?: if (com.yujian.ai.network.MobileOrigin.enabled) {
            getProfile(accessToken).profileVersion ?: throw IOException("缺少资料版本，请重新登录")
        } else null
        profileFrom(request(
            path = "/api/v1/me/profile",
            method = "PATCH",
            accessToken = accessToken,
            body = JSONObject().put("nickname", nickname).apply { expected?.let { put("profile_version", it) } },
        ))
    }

    suspend fun changePassword(accessToken: String, currentPassword: String, newPassword: String) = withContext(Dispatchers.IO) {
        request(
            path = "/api/v1/auth/change-password",
            method = "POST",
            accessToken = accessToken,
            body = JSONObject().put("current_password", currentPassword).put("new_password", newPassword),
        )
    }

    suspend fun getPrivacySettings(accessToken: String): AiModelImprovementSettings = withContext(Dispatchers.IO) {
        privacyFrom(request(path = "/api/v1/me/privacy", method = "GET", accessToken = accessToken))
    }

    suspend fun setAiModelImprovementConsent(
        accessToken: String,
        enabled: Boolean,
        source: String,
    ): AiModelImprovementSettings = withContext(Dispatchers.IO) {
        privacyFrom(request(
            path = "/api/v1/me/privacy/ai-model-improvement",
            method = "PUT",
            accessToken = accessToken,
            body = JSONObject()
                .put("enabled", enabled)
                .put("consent_version", "AI_MODEL_IMPROVEMENT_V1")
                .put("source", source),
        ))
    }

    suspend fun updateAvatar(context: Context, accessToken: String, uri: Uri): AccountProfile = withContext(Dispatchers.IO) {
        val root = requireBaseUrl()
        val resolver = context.contentResolver
        val bytes = resolver.openInputStream(uri)?.use { input ->
            val output = java.io.ByteArrayOutputStream()
            val chunk = ByteArray(16384)
            while (true) {
                val n = input.read(chunk)
                if (n < 0) break
                require(output.size() + n <= 5 * 1024 * 1024)
                output.write(chunk, 0, n)
            }
            output.toByteArray()
        }
            ?: throw IOException("无法读取选择的头像")
        val bounds = android.graphics.BitmapFactory.Options().apply { inJustDecodeBounds = true }
        android.graphics.BitmapFactory.decodeByteArray(bytes, 0, bytes.size, bounds)
        val mime = bounds.outMimeType
        require(mime in setOf("image/jpeg", "image/png", "image/webp"))
        require(resolver.getType(uri)?.let { it == mime } != false)
        require(bounds.outWidth > 0 && bounds.outHeight > 0 && bounds.outWidth.toLong() * bounds.outHeight <= 12_000_000)
        requireNotNull(android.graphics.BitmapFactory.decodeByteArray(bytes, 0, bytes.size,
            android.graphics.BitmapFactory.Options().apply { inSampleSize = 4 })).recycle()
        val filename = "avatar-${UUID.randomUUID()}.${if (mime == "image/png") "png" else if (mime == "image/webp") "webp" else "jpg"}"
        val boundary = "YuJian-${UUID.randomUUID()}"
        val connection = (URL(root + "/api/v1/me/avatar").openConnection() as HttpURLConnection).apply {
            com.yujian.ai.network.MobileOrigin.stamp(this)
            requestMethod = "POST"
            instanceFollowRedirects = false
            connectTimeout = 12_000
            readTimeout = 30_000
            doOutput = true
            setRequestProperty("Authorization", "Bearer $accessToken")
            setRequestProperty("Accept", "application/json")
            setRequestProperty("Content-Type", "multipart/form-data; boundary=$boundary")
        }
        try {
            connection.outputStream.use { output ->
                output.write("--$boundary\r\n".toByteArray())
                output.write("Content-Disposition: form-data; name=\"file\"; filename=\"$filename\"\r\n".toByteArray())
                output.write("Content-Type: $mime\r\n\r\n".toByteArray())
                output.write(bytes)
                output.write("\r\n--$boundary--\r\n".toByteArray())
            }
            val code = connection.responseCode
            traceResponse("avatar", connection, code)
            val text = (if (code in 200..299) connection.inputStream else connection.errorStream)
                ?.use { it.readBytes().toString(Charsets.UTF_8) }.orEmpty()
            if (code !in 200..299) throw apiFailure(code, text)
            profileFrom(unwrapEnvelope(JSONObject(text), code))
        } finally {
            connection.disconnect()
        }
    }

    private fun request(
        path: String,
        method: String = "POST",
        accessToken: String? = null,
        body: JSONObject? = null,
    ): JSONObject {
        val root = requireBaseUrl()
        val connection = (URL(root + path).openConnection() as HttpURLConnection).apply {
            com.yujian.ai.network.MobileOrigin.stamp(this)
            requestMethod = method
            instanceFollowRedirects = false
            connectTimeout = 12_000
            readTimeout = 20_000
            doOutput = body != null
            if (body != null) setRequestProperty("Content-Type", "application/json; charset=utf-8")
            if (!accessToken.isNullOrBlank()) setRequestProperty("Authorization", "Bearer $accessToken")
            setRequestProperty("Accept", "application/json")
        }
        return try {
            if (body != null) connection.outputStream.use { it.write(body.toString().toByteArray(Charsets.UTF_8)) }
            val code = connection.responseCode
            traceResponse(when (path) {
                "/api/v1/me/profile" -> "nickname"
                "/api/v1/me/privacy" -> "privacy"
                "/api/v1/me" -> "profile"
                "/api/v1/users/me" -> "legacyRead"
                else -> "account"
            }, connection, code)
            val text = (if (code in 200..299) connection.inputStream else connection.errorStream)
                ?.use { it.readBytes().toString(Charsets.UTF_8) }.orEmpty()
            if (code !in 200..299) throw apiFailure(code, text)
            if (path == "/api/v1/auth/register" && code != 201) throw IOException("注册结果待确认，请尝试登录")
            unwrapEnvelope(JSONObject(text), code)
        } finally {
            connection.disconnect()
        }
    }

    // Never log the URL, account, token, payload or server error body.
    private fun traceResponse(stage: String, connection: HttpURLConnection, code: Int) {
        if (BuildConfig.DEBUG) runCatching {
            val json = connection.contentType?.contains("json", ignoreCase = true) == true
            android.util.Log.d("FlowAccount", "stage=$stage method=${connection.requestMethod} status=$code json=$json")
        }
    }

    private fun requireBaseUrl(): String = normalizeHttpBaseUrl(baseUrl)
        ?: throw IOException("用户服务未配置或地址格式无效")

    private fun profileFrom(response: JSONObject): AccountProfile = AccountProfile(
        id = response.optNonNullString("id")
            ?: response.optNonNullString("userId")
            ?: throw IOException("用户响应缺少 ID"),
        username = response.optNonNullString("username").orEmpty(),
        nickname = response.optNonNullString("nickname").orEmpty(),
        profileVersion = response.optLong("profile_version").takeIf { it > 0 },
        avatarUrl = (response.optNonNullString("avatar_url")
            ?: response.optNonNullString("avatar"))?.takeIf { path ->
                val root = URL(requireBaseUrl())
                val target = URL(root, path)
                target.protocol == root.protocol && target.authority == root.authority
            },
    )

    internal companion object {
        fun unwrapEnvelope(body: JSONObject, httpCode: Int = 200): JSONObject {
            return checkedPayload(body, httpCode) as? JSONObject ?: throw IOException("响应数据格式不正确")
        }

        fun privacyFrom(response: JSONObject): AiModelImprovementSettings {
            val value = response.optJSONObject("ai_model_improvement")
                ?: throw IOException("隐私响应缺少授权状态")
            if (value.opt("available") == false) throw ApiException(501, "暂未开放", "FEATURE_UNAVAILABLE")
            if (!value.has("enabled") || value.isNull("enabled")) {
                throw IOException("隐私响应缺少授权开关状态")
            }
            val enabled = value.opt("enabled") as? Boolean
                ?: throw IOException("隐私响应授权开关状态无效")
            return AiModelImprovementSettings(
                enabled = enabled,
                updatedAt = value.optNonNullString("updated_at"),
                consentVersion = value.optNonNullString("consent_version"),
            )
        }

        private fun JSONObject.optNonNullString(key: String): String? {
            if (!has(key) || isNull(key)) return null
            if (opt(key) !is String && !(key in setOf("id", "userId") && opt(key) is Number)) return null
            return optString(key).takeIf(String::isNotBlank)
        }
    }

}
