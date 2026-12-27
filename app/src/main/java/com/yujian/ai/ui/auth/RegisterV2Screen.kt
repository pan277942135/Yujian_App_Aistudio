package com.yujian.ai.ui.auth

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.rememberScrollState
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.MutableTransitionState
import androidx.compose.animation.core.tween
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import com.yujian.ai.ui.screens.validateNicknameDraft
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.ime
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Badge
import androidx.compose.material.icons.rounded.Lock
import androidx.compose.material.icons.rounded.PersonOutline
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.lifecycle.compose.LifecycleResumeEffect
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.ExperimentalComposeUiApi
import androidx.compose.ui.autofill.AutofillType
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.yujian.ai.ui.designsystem.color.YuJianColors
import com.yujian.ai.ui.designsystem.components.YuJianActionButtonVariant
import com.yujian.ai.ui.designsystem.components.YuJianPrimaryButton
import com.yujian.ai.ui.designsystem.components.YuJianTextAction
import com.yujian.ai.ui.designsystem.components.YuJianTextActionRole
import com.yujian.ai.ui.screens.isValidRegisterForm
import com.yujian.ai.ui.screens.isValidAuthUsername

@Composable
@OptIn(ExperimentalComposeUiApi::class)
fun RegisterV2Screen(
    loading: Boolean,
    error: String?,
    onRegister: (username: String, password: String, nickname: String) -> Unit,
    onBackToLogin: () -> Unit,
    onFieldEdited: () -> Unit = {},
) {
    var username by rememberSaveable { mutableStateOf("") }
    var password by remember { mutableStateOf("") }
    var nickname by rememberSaveable { mutableStateOf("") }
    var passwordVisible by remember { mutableStateOf(false) }
    LifecycleResumeEffect(Unit) {
        onPauseOrDispose { passwordVisible = false }
    }
    var usernameTouched by remember { mutableStateOf(false) }
    var passwordTouched by remember { mutableStateOf(false) }
    var nicknameTouched by remember { mutableStateOf(false) }
    var submitAttempted by remember { mutableStateOf(false) }
    val usernameFocus = remember { FocusRequester() }
    val passwordFocus = remember { FocusRequester() }
    val nicknameFocus = remember { FocusRequester() }
    val keyboardController = LocalSoftwareKeyboardController.current
    val focusManager = LocalFocusManager.current
    val imeVisible = WindowInsets.ime.getBottom(LocalDensity.current) > 0
    val canSubmit = isValidRegisterForm(username, password, nickname)
    var awaitingConsent by remember { mutableStateOf(false) }
    var document by remember { mutableStateOf<String?>(null) }
    val submit: () -> Unit = {
        if (canSubmit && !loading) {
            keyboardController?.hide()
            focusManager.clearFocus()
            awaitingConsent = true
        } else submitAttempted = true
    }
    // Keep the password in this composition only. Reviewing a document or cancelling
    // cannot invoke the service, and accepting never grants model training consent.
    document?.let { title ->
        BackHandler { document = null }
        com.yujian.ai.ui.screens.LegalDocumentScreen(title, title == "隐私政策") { document = null }
        return
    }
    if (awaitingConsent) {
        com.yujian.ai.ui.designsystem.components.WaterSheet(onDismissRequest = { awaitingConsent = false }) {
            androidx.compose.foundation.layout.Column(
                modifier = Modifier.fillMaxWidth().padding(horizontal = 22.dp, vertical = 12.dp)
                    .verticalScroll(rememberScrollState()),
                horizontalAlignment = Alignment.CenterHorizontally,
            ) {
                Text("注册前请阅读并同意", fontSize = 18.sp, color = YuJianColors.DeepLakeBlue)
                Row {
                    for (title in listOf("用户协议", "隐私政策")) {
                        androidx.compose.material3.TextButton(onClick = { document = title }) { Text(title) }
                    }
                }
                YuJianPrimaryButton(
                    text = "同意并注册",
                    enabled = canSubmit && !loading,
                    onClick = {
                        if (awaitingConsent && canSubmit && !loading) {
                            awaitingConsent = false
                            onRegister(username.trim(), password, nickname.trim())
                        }
                    },
                    modifier = Modifier.fillMaxWidth(),
                )
                androidx.compose.material3.TextButton(onClick = { awaitingConsent = false }) { Text("暂不注册") }
            }
        }
    }

    BackHandler {
        if (imeVisible) {
            keyboardController?.hide()
            focusManager.clearFocus()
        } else {
            onBackToLogin()
        }
    }

    AuthV2Scaffold(
        title = "创建账号",
        subtitle = "用一个账号，留住你的钓鱼轨迹",
        onBack = onBackToLogin,
    ) {
        AuthV2Field(
            label = "账号",
            value = username,
            onValueChange = { username = it; usernameTouched = true; onFieldEdited() },
            placeholder = "3–32 位字母、数字、_ 或 -",
            enabled = !loading,
            leadingIcon = Icons.Rounded.PersonOutline,
            focusRequester = usernameFocus,
            autofillType = AutofillType.NewUsername,
            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Text, imeAction = ImeAction.Next),
            keyboardActions = KeyboardActions(onNext = { passwordFocus.requestFocus() }),
            errorText = if ((usernameTouched || submitAttempted) && !isValidAuthUsername(username)) {
                "请输入 3–32 位字母、数字、_ 或 - 组成的账号"
            } else null,
            modifier = Modifier.testTag("register_username"),
        )

        Spacer(Modifier.height(14.dp))

        AuthV2Field(
            label = "密码",
            value = password,
            onValueChange = { password = it; passwordTouched = true; onFieldEdited() },
            placeholder = "至少 6 位",
            enabled = !loading,
            leadingIcon = Icons.Rounded.Lock,
            focusRequester = passwordFocus,
            autofillType = AutofillType.NewPassword,
            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Password, imeAction = ImeAction.Next),
            keyboardActions = KeyboardActions(onNext = { nicknameFocus.requestFocus() }),
            errorText = if ((passwordTouched || submitAttempted) && password.length !in 6..72) {
                "密码长度需要为 6–72 位"
            } else null,
            visualTransformation = if (passwordVisible) {
                VisualTransformation.None
            } else {
                PasswordVisualTransformation()
            },
            passwordVisible = passwordVisible,
            onTogglePasswordVisibility = { passwordVisible = !passwordVisible },
            modifier = Modifier.testTag("register_password"),
        )

        Spacer(Modifier.height(7.dp))

        AnimatedVisibility(
            visibleState = remember { MutableTransitionState(false).apply { targetState = true } },
            enter = expandVertically(tween(320), expandFrom = Alignment.Top) + fadeIn(tween(225)),
        ) {
            AuthV2Field(
                label = "昵称",
                value = nickname,
                onValueChange = { nickname = it; nicknameTouched = true; onFieldEdited() },
                placeholder = "请输入昵称",
                enabled = !loading,
                leadingIcon = Icons.Rounded.Badge,
                focusRequester = nicknameFocus,
                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Text, imeAction = ImeAction.Done),
                keyboardActions = KeyboardActions(onDone = {
                    keyboardController?.hide()
                    focusManager.clearFocus()
                    submit()
                }),
                errorText = if ((nicknameTouched || submitAttempted) && !validateNicknameDraft(nickname).isValid) {
                    "请输入 1–20 个字符的昵称"
                } else null,
                modifier = Modifier.testTag("register_nickname"),
            )
        }

        AuthV2ErrorMessage(
            error = error,
            modifier = Modifier.padding(start = 4.dp, top = 8.dp, end = 4.dp, bottom = 8.dp),
        )

        YuJianPrimaryButton(
            text = "注册并登录",
            onClick = { submit() },
            modifier = Modifier
                .fillMaxWidth()
                .testTag("register_submit"),
            variant = YuJianActionButtonVariant.PRIMARY,
            enabled = canSubmit,
            loading = loading,
        )

        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(top = 5.dp),
            horizontalArrangement = Arrangement.Center,
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text(
                text = "已有账号？",
                color = YuJianColors.MistBlueGray,
                fontSize = 14.sp,
            )
            YuJianTextAction(
                text = "去登录",
                onClick = onBackToLogin,
                role = YuJianTextActionRole.STRONG,
                enabled = !loading,
            )
        }
    }
}
