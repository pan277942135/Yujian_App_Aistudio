package com.yujian.ai.ui.screens

private val USERNAME_PATTERN = Regex("^[A-Za-z0-9_-]{3,32}$")

fun isValidAuthUsername(value: String): Boolean = USERNAME_PATTERN.matches(value.trim())

fun isValidRegisterForm(username: String, password: String, nickname: String): Boolean =
    isValidAuthUsername(username) && password.length in 6..72 && validateNicknameDraft(nickname).isValid

const val ACCOUNT_FORMAT_HINT = "账号需为 3–32 位，可用字母、数字、下划线或短横线。"

fun authStageError(error: Throwable): String? {
    if (error is com.yujian.ai.auth.ProfileReadFailure) return "暂时无法加载账号信息，请重试。"
    val response = error as? com.yujian.ai.auth.ApiException ?: return null
    return when {
        response.statusCode == 401 -> "账号或密码不正确，请重新输入。"
        response.businessCode == "INVALID_CREDENTIALS" -> "账号或密码不正确，请重新输入。"
        response.businessCode == "INVALID_USERNAME_FORMAT" ||
            (response.statusCode in setOf(400,422) && response.field == "username") -> ACCOUNT_FORMAT_HINT
        response.statusCode in setOf(400,422) && response.field == "password" -> "请检查密码格式。"
        response.statusCode in setOf(400,422) && response.field == "nickname" -> "请检查昵称格式。"
        else -> null
    }
}
