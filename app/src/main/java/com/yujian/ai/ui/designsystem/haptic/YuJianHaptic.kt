package com.yujian.ai.ui.designsystem.haptic

import android.view.HapticFeedbackConstants
import android.view.View
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.platform.LocalView

class YuJianHaptic(private val view: View?) {
    enum class Feedback {
        Light,
        Medium,
        Confirm,
    }

    fun perform(feedback: Feedback = Feedback.Light) {
        val constant = when (feedback) {
            Feedback.Light -> HapticFeedbackConstants.CLOCK_TICK
            Feedback.Medium -> HapticFeedbackConstants.KEYBOARD_TAP
            Feedback.Confirm -> HapticFeedbackConstants.CONFIRM
        }
        runCatching { view?.performHapticFeedback(constant) }
    }
}

@Composable
fun rememberYuJianHaptic(): YuJianHaptic {
    val view = LocalView.current
    return remember(view) { YuJianHaptic(view) }
}
