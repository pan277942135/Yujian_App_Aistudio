package com.yujian.ai.ui.auth

import com.yujian.ai.ui.feedback.*
import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.MutableTransitionState
import androidx.compose.animation.core.tween
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.ime
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.ExperimentalComposeUiApi
import androidx.compose.ui.Modifier
import androidx.compose.ui.autofill.AutofillType
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.LifecycleResumeEffect
import com.yujian.ai.R
import com.yujian.ai.ui.p1.AuthEntryContext
import com.yujian.ai.ui.p1.AuthMode
import com.yujian.ai.ui.p1.LegalTab
import com.yujian.ai.ui.p1.P1Colors
import com.yujian.ai.ui.p1.P1Motion
import com.yujian.ai.ui.p1.R3PrimaryButton
import com.yujian.ai.ui.p1.isValidRegisterPassword
import com.yujian.ai.ui.screens.isValidAuthUsername
import com.yujian.ai.ui.screens.isValidRegisterForm
import com.yujian.ai.ui.screens.validateNicknameDraft

@Composable
@OptIn(ExperimentalComposeUiApi::class)
fun RegisterV2Screen(
    loading: Boolean,
    error: String?,
    onRegister: (username: String, password: String, nickname: String) -> Unit,
    onBackToLogin: () -> Unit,
    onFieldEdited: () -> Unit = {},
    draft: EntryDraft = remember { EntryDraft() },
    entryContext: AuthEntryContext = AuthEntryContext(initialMode = AuthMode.REGISTER),
    onExit: () -> Unit = onBackToLogin,
) {
    var username by draft.account
    var password by draft.password
    var nickname by remember { mutableStateOf("") }
    var passwordVisible by remember { mutableStateOf(false) }
    val documents = listOf(LegalTab.TERMS, LegalTab.PRIVACY).map(com.yujian.ai.ui.p1.LegalDocumentCatalog::documentFor)
    val published = documents.all { it.status == com.yujian.ai.ui.p1.LegalCopyStatus.PUBLISHED }
    var agreementAccepted by remember(documents) { mutableStateOf(false) }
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
    val available = com.yujian.ai.ui.p1.LocalFlowR2VisualServices.current.register(published)
    val canSubmit = draft.canRegister(username, formValid, agreementAccepted, available)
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
            when {
                !isValidAuthUsername(username) -> usernameFocus.requestFocus()
                !isValidRegisterPassword(password) -> passwordFocus.requestFocus()
                !validateNicknameDraft(nickname).isValid -> nicknameFocus.requestFocus()
            }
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
            onExit()
        }
    }

    AuthV2Scaffold(
        title = entryContext.title(AuthMode.REGISTER),
        subtitle = entryContext.subtitle(AuthMode.REGISTER),
        previewPhotoRef = if (entryContext.hasLocalCatches) entryContext.previewPhotoRef else null,
        onBack = onExit,
    ) {
        AuthV2Field(
            label = "账号",
            value = username,
            onValueChange = { username = it; usernameTouched = true; onFieldEdited() },
            placeholder = "输入账号",
            iconRes = R.drawable.p1_ic_person,
            enabled = !loading,
            onBlur = { usernameTouched = true },
            focusRequester = usernameFocus,
            autofillType = AutofillType.NewUsername,
            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Text, imeAction = ImeAction.Next),
            keyboardActions = KeyboardActions(onNext = { passwordFocus.requestFocus() }),
            errorText = if ((usernameTouched || submitAttempted) && !isValidAuthUsername(username)) {
                if (username.isBlank()) rfTitle(77) else com.yujian.ai.ui.screens.ACCOUNT_FORMAT_HINT
            } else null,
            modifier = Modifier.testTag("register_username"),
        )

        Spacer(Modifier.height(12.dp))

        AuthV2Field(
            label = "密码",
            value = password,
            onValueChange = { password = it; passwordTouched = true; onFieldEdited() },
            placeholder = "6–72 位",
            iconRes = R.drawable.p1_ic_lock,
            enabled = !loading,
            onBlur = { passwordTouched = true },
            focusRequester = passwordFocus,
            autofillType = AutofillType.NewPassword,
            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Password, imeAction = ImeAction.Next),
            keyboardActions = KeyboardActions(onNext = { nicknameFocus.requestFocus() }),
            errorText = if ((passwordTouched || submitAttempted) && !isValidRegisterPassword(password)) {
                if (password.isNotEmpty() && password.isBlank()) "密码不能全部为空白字符"
                else rfTitle(81)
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

        Spacer(Modifier.height(12.dp))

        AnimatedVisibility(
            visibleState = remember { MutableTransitionState(false).apply { targetState = true } },
            enter = expandVertically(
                animationSpec = tween(P1Motion.FORM_SWITCH_MS - 135, easing = P1Motion.FormEase),
                expandFrom = Alignment.Top,
            ) + fadeIn(tween(195, delayMillis = 95)),
        ) {
            AuthV2Field(
                label = "昵称",
                value = nickname,
                onValueChange = { nickname = it; nicknameTouched = true; onFieldEdited() },
                placeholder = "输入昵称",
                iconRes = R.drawable.p1_ic_nametag,
                enabled = !loading,
                onBlur = { nicknameTouched = true },
            focusRequester = nicknameFocus,
                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Text, imeAction = ImeAction.Done),
                keyboardActions = KeyboardActions(onDone = { submit() }),
                errorText = if ((nicknameTouched || submitAttempted) && !validateNicknameDraft(nickname).isValid) {
                    rfTitle(82)
                } else null,
                modifier = Modifier.testTag("register_nickname"),
            )
        }

        AuthSegmentedAgreement(
            checked = agreementAccepted,
            enabled = !loading && published,
            onCheckedChange = { agreementAccepted = it },
            onOpenTerms = { openLegalTab = LegalTab.TERMS },
            onOpenPrivacy = { openLegalTab = LegalTab.PRIVACY },
            modifier = Modifier.padding(top = 6.dp),
        )

        if (!published) {
            Text("正式用户协议和隐私政策尚未发布，暂不能注册。已有账号可登录。", color = AuthError, fontSize = 13.sp)
        } else if (!available) {
            Text("暂时无法注册，已有账号可登录。", color = AuthError, fontSize = 13.sp)
        } else if (draft.created != null && username.trim().equals(draft.created, true)) {
            Text(rfTitle(84) + " · " + rfBody(84), color = AuthError)
        } else if (submitAttempted && !agreementAccepted) {
            Text(
                text = rfTitle(83),
                color = AuthError,
                fontSize = 12.5.sp,
                lineHeight = 16.sp,
                modifier = Modifier.padding(start = 12.dp, bottom = 6.dp),
            )
        }

        AuthV2ErrorMessage(
            error = error,
            modifier = Modifier.padding(start = 4.dp, top = 2.dp, end = 4.dp, bottom = 6.dp),
        )

        R3PrimaryButton(
            text = entryContext.primaryCta(AuthMode.REGISTER),
            onClick = submit,
            enabled = canSubmit,
            loading = loading,
            dimWhenDisabled = false,
            modifier = Modifier
                .fillMaxWidth()
                .padding(top = 4.dp)
                .then(authSubmitBounds())
                .testTag("register_submit"),
        )

        Row(
            modifier = Modifier
                .fillMaxWidth()
                .heightIn(min = 48.dp)
                .padding(top = 4.dp),
            horizontalArrangement = Arrangement.Center,
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text(
                text = "已有账号？",
                color = P1Colors.InkSecondary,
                fontSize = 13.8.sp,
            )
            Text(
                text = "去登录",
                color = P1Colors.ActionTeal,
                fontSize = 13.8.sp,
                fontWeight = FontWeight.SemiBold,
                modifier = Modifier
                    .clip(RoundedCornerShape(8.dp))
                    .heightIn(min = 48.dp).clickable(enabled = !loading, role = Role.Button, onClick = leaveToLogin)
                    .padding(horizontal = 6.dp, vertical = 12.dp)
                    .testTag("register_go_login"),
            )
        }
    }
}
