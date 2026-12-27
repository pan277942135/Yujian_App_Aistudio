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
import androidx.compose.material3.Checkbox
import androidx.compose.material3.CheckboxDefaults
import androidx.compose.material3.TextButton
import com.yujian.ai.ui.p1.AuthEntryContext
import com.yujian.ai.ui.p1.AuthMode
import com.yujian.ai.ui.p1.LegalTab
import com.yujian.ai.ui.p1.P1Colors
import com.yujian.ai.ui.p1.isValidRegisterPassword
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
    entryContext: AuthEntryContext = AuthEntryContext(initialMode = AuthMode.REGISTER),
) {
    var username by rememberSaveable { mutableStateOf("") }
    var password by remember { mutableStateOf("") }
    var nickname by rememberSaveable { mutableStateOf("") }
    var passwordVisible by remember { mutableStateOf(false) }
    var agreementAccepted by remember { mutableStateOf(false) }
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
    val formValid = isValidRegisterForm(username, password, nickname) && isValidRegisterPassword(password)
    val canSubmit = formValid && agreementAccepted
    var openLegalTab by remember { mutableStateOf<LegalTab?>(null) }
    val leaveToLogin: () -> Unit = {
        agreementAccepted = false
        passwordVisible = false
        onBackToLogin()
    }
    val submit: () -> Unit = {
        if (canSubmit && !loading) {
            keyboardController?.hide()
            focusManager.clearFocus()
            onRegister(username.trim(), password, nickname.trim())
        } else {
            submitAttempted = true
        }
    }
    // Keep the password in this composition only. Reviewing a document or cancelling
    // cannot invoke the service, and accepting never grants model training consent.
    openLegalTab?.let { tab ->
        BackHandler { openLegalTab = null }
        com.yujian.ai.ui.screens.LegalDocumentScreen(
            title = tab.label,
            isPrivacyPolicy = tab == LegalTab.PRIVACY,
            initialTab = tab,
            onBack = { openLegalTab = null },
        )
        return
    }

    BackHandler {
        if (imeVisible) {
            keyboardController?.hide()
            focusManager.clearFocus()
        } else {
            leaveToLogin()
        }
    }

    AuthV2Scaffold(
        title = entryContext.title(AuthMode.REGISTER),
        subtitle = entryContext.subtitle(AuthMode.REGISTER),
        previewPhotoRef = if (entryContext.hasLocalCatches) entryContext.previewPhotoRef else null,
        onBack = leaveToLogin,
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

        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(top = 6.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Checkbox(
                checked = agreementAccepted,
                onCheckedChange = { agreementAccepted = it },
                enabled = !loading,
                colors = CheckboxDefaults.colors(checkedColor = P1Colors.ActionTeal),
                modifier = Modifier.testTag("register_agreement_checkbox"),
            )
            Text(
                text = "已阅读并同意",
                color = P1Colors.InkSecondary,
                fontSize = 13.sp,
            )
            TextButton(
                onClick = { openLegalTab = LegalTab.TERMS },
                enabled = !loading,
                modifier = Modifier.testTag("register_terms_link"),
            ) {
                Text("用户协议", color = P1Colors.ActionTeal, fontSize = 13.sp)
            }
            Text("与", color = P1Colors.InkSecondary, fontSize = 13.sp)
            TextButton(
                onClick = { openLegalTab = LegalTab.PRIVACY },
                enabled = !loading,
                modifier = Modifier.testTag("register_privacy_link"),
            ) {
                Text("隐私政策", color = P1Colors.ActionTeal, fontSize = 13.sp)
            }
        }
        if (submitAttempted && !agreementAccepted) {
            Text(
                text = "请先阅读并勾选用户协议与隐私政策",
                color = AuthError,
                fontSize = 13.sp,
                modifier = Modifier.padding(start = 12.dp, bottom = 4.dp),
            )
        }

        AuthV2ErrorMessage(
            error = error,
            modifier = Modifier.padding(start = 4.dp, top = 4.dp, end = 4.dp, bottom = 8.dp),
        )

        YuJianPrimaryButton(
            text = entryContext.primaryCta(AuthMode.REGISTER),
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
                color = P1Colors.InkSecondary,
                fontSize = 14.sp,
            )
            YuJianTextAction(
                text = "去登录",
                onClick = leaveToLogin,
                role = YuJianTextActionRole.STRONG,
                enabled = !loading,
            )
        }
    }
}
