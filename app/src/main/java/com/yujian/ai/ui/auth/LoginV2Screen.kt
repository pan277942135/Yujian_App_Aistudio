package com.yujian.ai.ui.auth

import com.yujian.ai.ui.feedback.*
import androidx.activity.compose.BackHandler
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
import com.yujian.ai.ui.p1.P1Colors
import com.yujian.ai.ui.p1.R3PrimaryButton
import com.yujian.ai.ui.screens.isValidAuthUsername

@Composable
@OptIn(ExperimentalComposeUiApi::class)
fun LoginV2Screen(
    loading: Boolean,
    error: String?,
    onLogin: (username: String, password: String) -> Unit,
    onRegister: () -> Unit,
    onForgotPassword: () -> Unit,
    onBack: () -> Unit,
    onFieldEdited: () -> Unit = {},
    draft: EntryDraft = remember { EntryDraft() },
    entryContext: AuthEntryContext = AuthEntryContext(initialMode = AuthMode.LOGIN),
) {
    var username by draft.account
    var password by draft.password
    var passwordVisible by remember { mutableStateOf(false) }
    LifecycleResumeEffect(Unit) {
        onPauseOrDispose { passwordVisible = false }
    }
    var usernameTouched by remember { mutableStateOf(false) }
    var passwordTouched by remember { mutableStateOf(false) }
    var submitAttempted by remember { mutableStateOf(false) }
    val usernameFocus = remember { FocusRequester() }
    val passwordFocus = remember { FocusRequester() }
    val keyboardController = LocalSoftwareKeyboardController.current
    val focusManager = LocalFocusManager.current
    val imeVisible = WindowInsets.ime.getBottom(LocalDensity.current) > 0
    val canSubmit = isValidAuthUsername(username) && password.isNotBlank()
    val submit: () -> Unit = {
        if (canSubmit && !loading) {
            keyboardController?.hide()
            focusManager.clearFocus()
            onLogin(username.trim(), password)
        } else {
            submitAttempted = true
            when {
                !isValidAuthUsername(username) -> usernameFocus.requestFocus()
                password.isBlank() -> passwordFocus.requestFocus()
            }
        }
    }

    BackHandler {
        if (imeVisible) {
            keyboardController?.hide()
            focusManager.clearFocus()
        } else {
            onBack()
        }
    }

    val banner = entryContext.sessionExpiredNotice
        ?: if (entryContext.autoLoginFailedUsername != null) {
            rfTitle(84) + " · " + rfBody(84)
        } else {
            null
        }

    AuthV2Scaffold(
        title = entryContext.title(AuthMode.LOGIN),
        subtitle = entryContext.subtitle(AuthMode.LOGIN),
        previewPhotoRef = if (entryContext.hasLocalCatches) entryContext.previewPhotoRef else null,
        statusBanner = banner,
        onBack = onBack,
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
            autofillType = AutofillType.Username,
            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Text, imeAction = ImeAction.Next),
            keyboardActions = KeyboardActions(onNext = { passwordFocus.requestFocus() }),
            errorText = if ((usernameTouched || submitAttempted) && !isValidAuthUsername(username)) {
                if (username.isBlank()) rfTitle(77) else com.yujian.ai.ui.screens.ACCOUNT_FORMAT_HINT
            } else null,
            modifier = Modifier.testTag("login_username"),
        )

        Spacer(Modifier.height(12.dp))

        AuthV2Field(
            label = "密码",
            value = password,
            onValueChange = { password = it; passwordTouched = true; onFieldEdited() },
            placeholder = "输入密码",
            iconRes = R.drawable.p1_ic_lock,
            enabled = !loading,
            onBlur = { passwordTouched = true },
            focusRequester = passwordFocus,
            autofillType = AutofillType.Password,
            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Password, imeAction = ImeAction.Done),
            keyboardActions = KeyboardActions(onDone = { submit() }),
            errorText = if ((passwordTouched || submitAttempted) && password.isBlank()) rfTitle(79) else null,
            visualTransformation = if (passwordVisible) {
                VisualTransformation.None
            } else {
                PasswordVisualTransformation()
            },
            passwordVisible = passwordVisible,
            onTogglePasswordVisibility = { passwordVisible = !passwordVisible },
            modifier = Modifier.testTag("login_password"),
        )

        Spacer(Modifier.height(if (androidx.compose.ui.platform.LocalConfiguration.current.screenHeightDp < 640) 12.dp else 16.dp))
        AuthV2ErrorMessage(
            error = error,
            modifier = Modifier.padding(start = 4.dp, end = 4.dp, bottom = 8.dp),
        )

        R3PrimaryButton(
            text = entryContext.primaryCta(AuthMode.LOGIN),
            onClick = submit,
            enabled = canSubmit,
            loading = loading,
            dimWhenDisabled = false,
            modifier = Modifier
                .fillMaxWidth()
                .then(authSubmitBounds())
                .testTag("login_submit"),
        )

        val services = com.yujian.ai.ui.p1.LocalFlowR2VisualServices.current
        if (!services.register(com.yujian.ai.ui.p1.LegalDocumentCatalog.registrationAvailable)) {
            Text(if (!com.yujian.ai.ui.p1.LegalDocumentCatalog.registrationAvailable ||
                services.registration.state == com.yujian.ai.ui.p1.FlowR2VisualState.UNAVAILABLE)
                "暂未开放注册" else "暂时无法确认注册状态", color = P1Colors.InkSecondary, fontSize = 13.sp,
                modifier = Modifier.align(Alignment.CenterHorizontally).padding(top = 12.dp))
        } else Row(
            modifier = Modifier
                .fillMaxWidth()
                .heightIn(min = 48.dp)
                .padding(top = 4.dp),
            horizontalArrangement = Arrangement.Center,
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text(
                text = "还没有账号？",
                color = P1Colors.InkSecondary,
                fontSize = 13.8.sp,
            )
            Text(
                text = "去注册",
                color = P1Colors.ActionTeal,
                fontSize = 13.8.sp,
                fontWeight = FontWeight.SemiBold,
                modifier = Modifier
                    .clip(RoundedCornerShape(8.dp))
                    .heightIn(min = 48.dp).clickable(enabled = !loading, role = Role.Button, onClick = onRegister)
                    .padding(horizontal = 6.dp, vertical = 12.dp)
                    .testTag("login_go_register"),
            )
        }
    }
}
