package com.yujian.ai.auth

import org.json.JSONObject
import java.io.IOException

class ApiException(
    val statusCode: Int,
    message: String,
    val businessCode: String? = null,
    val field: String? = null,
    val targetMissing: Boolean = false,
) : IOException(message)

class ProfileReadFailure(cause: Exception) : IOException("暂时无法加载账号信息，请重试。", cause)

/** Only a resource-specific miss is evidence that a POST may be needed. */
internal fun apiFailure(status: Int, raw: String): ApiException {
    val json = runCatching { JSONObject(raw) }.getOrNull()
    val code = json?.optString("code")?.takeIf { it.matches(Regex("[a-zA-Z0-9_]{1,48}")) }
    val detail = json?.optString("detail")
    val field = json?.optString("field")?.takeIf { it in setOf("username","password","nickname") }
        ?: json?.optJSONArray("detail")?.optJSONObject(0)?.optJSONArray("loc")?.optString(1)
            ?.takeIf { it in setOf("username","password","nickname") }
    val missing = status == 404 && (code == "CATCH_NOT_FOUND" ||
        (code == null && detail?.lowercase() in setOf("catch not found", "鱼获不存在", "鱼获记录不存在", "未找到鱼获")))
    return ApiException(status, "请求失败 ($status)", code, field, missing)
}

internal fun checkedPayload(body: JSONObject, status: Int = 200): Any {
    if (status !in 200..299 || (body.has("code") && body.optString("code") !in setOf("00000", "0")) ||
        body.opt("success") == false || body.opt("ok") == false || !body.isNull("error")) {
        throw apiFailure(status, body.toString())
    }
    if (!body.has("data")) return body
    return body.opt("data")?.takeUnless { it == JSONObject.NULL } ?: throw IOException("响应缺少数据")
}
