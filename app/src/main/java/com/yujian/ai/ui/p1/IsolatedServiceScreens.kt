package com.yujian.ai.ui.p1

import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Checkbox
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.yujian.ai.ui.designsystem.components.YuJianPrimaryButton
import com.yujian.ai.ui.screens.AccountPrivacyPageScaffold

/**
 * Isolated composable UI for backend-unverified P1 capabilities (S20–S25 & S27–S29).
 *
 * Production writes remain strictly disabled whenever [P1CapabilityAvailability.UNVERIFIED_OFFLINE]
 * is active, preventing fake email verification, OTP reset, or account-deletion success.
 */
@Composable
fun EmailBindingIsolatedScreen(
    state: EmailBindingState,
    onEmailChange: (String) -> Unit,
    onCodeChange: (String) -> Unit,
    onRequestCode: () -> Unit,
    onConfirmCode: () -> Unit,
    onBack: () -> Unit,
) {
    AccountPrivacyPageScaffold(title = "绑定邮箱", onBack = onBack) {
        LazyColumn(
            modifier = Modifier.fillMaxSize().testTag("isolated_email_binding_screen"),
            contentPadding = PaddingValues(18.dp, 8.dp, 18.dp, 32.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp),
        ) {
            if (state.availability != P1CapabilityAvailability.LIVE_VERIFIED) {
                item {
                    UnverifiedNoticeCard("邮箱绑定与验证码服务尚未完成线上联调，当前暂不发起真实发送请求。")
                }
            }
            item {
                val shape = RoundedCornerShape(24.dp)
                Surface(shape = shape, color = P1Colors.GlassCardFillStrong) {
                    Column(
                        modifier = Modifier.fillMaxWidth().border(1.dp, P1Colors.SoftWhiteRim, shape).padding(18.dp),
                        verticalArrangement = Arrangement.spacedBy(12.dp),
                    ) {
                        Text("邮箱地址", color = P1Colors.InkPrimary, fontSize = 15.sp, fontWeight = FontWeight.SemiBold)
                        OutlinedTextField(
                            value = state.email,
                            onValueChange = onEmailChange,
                            modifier = Modifier.fillMaxWidth().testTag("email_bind_input"),
                            enabled = state.availability == P1CapabilityAvailability.LIVE_VERIFIED && !state.submitting,
                            singleLine = true,
                            placeholder = { Text("name@example.com") },
                            shape = RoundedCornerShape(16.dp),
                        )
                        if (state.step == EmailFlowStep.VERIFY_CODE) {
                            OutlinedTextField(
                                value = state.code,
                                onValueChange = onCodeChange,
                                modifier = Modifier.fillMaxWidth().testTag("email_bind_code"),
                                enabled = state.availability == P1CapabilityAvailability.LIVE_VERIFIED && !state.submitting,
                                singleLine = true,
                                placeholder = { Text("6 位验证码") },
                                shape = RoundedCornerShape(16.dp),
                            )
                        }
                        state.error?.let { Text(it, color = P1Colors.WarningCoral, fontSize = 13.sp) }
                        YuJianPrimaryButton(
                            text = when {
                                state.availability != P1CapabilityAvailability.LIVE_VERIFIED -> "服务核验后开放"
                                state.step == EmailFlowStep.VERIFY_CODE -> "确认绑定"
                                state.cooldownSeconds > 0 -> "重新发送 (${state.cooldownSeconds}s)"
                                else -> "发送验证码"
                            },
                            onClick = if (state.step == EmailFlowStep.VERIFY_CODE) onConfirmCode else onRequestCode,
                            enabled = if (state.step == EmailFlowStep.VERIFY_CODE) state.canConfirmCode else state.canRequestCode,
                            modifier = Modifier.fillMaxWidth().testTag("email_bind_submit"),
                        )
                    }
                }
            }
        }
    }
}

@Composable
fun PasswordRecoveryIsolatedScreen(
    state: PasswordRecoveryState,
    onEmailChange: (String) -> Unit,
    onCodeChange: (String) -> Unit,
    onSubmitStep: () -> Unit,
    onBack: () -> Unit,
) {
    AccountPrivacyPageScaffold(title = "找回密码", onBack = onBack) {
        LazyColumn(
            modifier = Modifier.fillMaxSize().testTag("isolated_password_recovery_screen"),
            contentPadding = PaddingValues(18.dp, 8.dp, 18.dp, 32.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp),
        ) {
            if (state.availability != P1CapabilityAvailability.LIVE_VERIFIED) {
                item {
                    UnverifiedNoticeCard("邮箱找回密码与验证码重置接口尚未完成线上核验，暂不提交修改。")
                }
            }
            item {
                val shape = RoundedCornerShape(24.dp)
                Surface(shape = shape, color = P1Colors.GlassCardFillStrong) {
                    Column(
                        modifier = Modifier.fillMaxWidth().border(1.dp, P1Colors.SoftWhiteRim, shape).padding(18.dp),
                        verticalArrangement = Arrangement.spacedBy(12.dp),
                    ) {
                        Text(
                            text = when (state.step) {
                                RecoveryStep.ENTER_EMAIL -> "输入绑定邮箱"
                                RecoveryStep.VERIFY_CODE -> "输入 6 位验证码"
                                RecoveryStep.RESET_PASSWORD -> "设置新密码"
                                RecoveryStep.DONE -> "密码已重置"
                            },
                            color = P1Colors.InkPrimary,
                            fontSize = 16.sp,
                            fontWeight = FontWeight.SemiBold,
                        )
                        OutlinedTextField(
                            value = state.email,
                            onValueChange = onEmailChange,
                            modifier = Modifier.fillMaxWidth().testTag("recovery_email_input"),
                            enabled = state.availability == P1CapabilityAvailability.LIVE_VERIFIED && !state.submitting,
                            singleLine = true,
                            placeholder = { Text("已绑定邮箱") },
                            shape = RoundedCornerShape(16.dp),
                        )
                        if (state.step == RecoveryStep.VERIFY_CODE) {
                            OutlinedTextField(
                                value = state.code,
                                onValueChange = onCodeChange,
                                modifier = Modifier.fillMaxWidth().testTag("recovery_code_input"),
                                enabled = state.availability == P1CapabilityAvailability.LIVE_VERIFIED && !state.submitting,
                                singleLine = true,
                                placeholder = { Text("6 位验证码") },
                                shape = RoundedCornerShape(16.dp),
                            )
                        }
                        state.error?.let { Text(it, color = P1Colors.WarningCoral, fontSize = 13.sp) }
                        YuJianPrimaryButton(
                            text = if (state.availability != P1CapabilityAvailability.LIVE_VERIFIED) {
                                "服务核验后开放"
                            } else {
                                "下一步"
                            },
                            onClick = onSubmitStep,
                            enabled = state.canAdvance,
                            modifier = Modifier.fillMaxWidth().testTag("recovery_submit"),
                        )
                    }
                }
            }
        }
    }
}

@Composable
fun AccountDeletionIsolatedScreen(
    state: AccountDeletionState,
    onAcknowledgeImpact: (Boolean) -> Unit,
    onConfirmationInputChange: (String) -> Unit,
    onSubmitDeletion: () -> Unit,
    onBack: () -> Unit,
) {
    var localConfirm by remember(state.confirmationInput) { mutableStateOf(state.confirmationInput) }
    AccountPrivacyPageScaffold(title = "注销账号", onBack = onBack) {
        LazyColumn(
            modifier = Modifier.fillMaxSize().testTag("isolated_account_deletion_screen"),
            contentPadding = PaddingValues(18.dp, 8.dp, 18.dp, 32.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp),
        ) {
            if (state.availability != P1CapabilityAvailability.LIVE_VERIFIED) {
                item {
                    UnverifiedNoticeCard("账号注销属于不可逆高危操作，后端注销接口核验完成前保持只读保护，不会伪造注销成功。")
                }
            }
            item {
                val shape = RoundedCornerShape(24.dp)
                Surface(shape = shape, color = P1Colors.GlassCardFillStrong) {
                    Column(
                        modifier = Modifier.fillMaxWidth().border(1.dp, P1Colors.SoftWhiteRim, shape).padding(18.dp),
                        verticalArrangement = Arrangement.spacedBy(10.dp),
                    ) {
                        Text("注销影响说明", color = P1Colors.WarningCoral, fontSize = 16.sp, fontWeight = FontWeight.SemiBold)
                        Text(
                            "• 账号资料与登录态将被清除且不可恢复。\n• 请确认已自行保存重要记录。\n• 退出账号与注销账号是完全独立的操作；如仅想更换设备或暂时离开，请在“账号与安全”中选择退出登录。",
                            color = P1Colors.InkSecondary,
                            fontSize = 14.sp,
                            lineHeight = 22.sp,
                        )
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Checkbox(
                                checked = state.acknowledgedImpact,
                                onCheckedChange = onAcknowledgeImpact,
                                enabled = state.availability == P1CapabilityAvailability.LIVE_VERIFIED,
                            )
                            Text("我已阅读并了解以上影响", color = P1Colors.InkPrimary, fontSize = 14.sp)
                        }
                        if (state.availability == P1CapabilityAvailability.LIVE_VERIFIED) {
                            OutlinedTextField(
                                value = localConfirm,
                                onValueChange = {
                                    localConfirm = it
                                    onConfirmationInputChange(it)
                                },
                                modifier = Modifier.fillMaxWidth().testTag("deletion_confirm_input"),
                                singleLine = true,
                                placeholder = { Text("输入“注销”以确认") },
                                shape = RoundedCornerShape(16.dp),
                            )
                        }
                        Spacer(Modifier.height(4.dp))
                        YuJianPrimaryButton(
                            text = if (state.availability != P1CapabilityAvailability.LIVE_VERIFIED) {
                                "服务核验后开放"
                            } else {
                                "确认注销账号"
                            },
                            onClick = onSubmitDeletion,
                            enabled = state.canSubmitDeletion,
                            modifier = Modifier.fillMaxWidth().testTag("deletion_submit"),
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun UnverifiedNoticeCard(message: String) {
    val shape = RoundedCornerShape(20.dp)
    Surface(shape = shape, color = P1Colors.GlassCardFill) {
        Text(
            text = message,
            color = P1Colors.WarningCoral,
            fontSize = 13.sp,
            lineHeight = 20.sp,
            modifier = Modifier
                .fillMaxWidth()
                .border(1.dp, P1Colors.SoftWhiteRim, shape)
                .padding(horizontal = 16.dp, vertical = 12.dp),
        )
    }
}
