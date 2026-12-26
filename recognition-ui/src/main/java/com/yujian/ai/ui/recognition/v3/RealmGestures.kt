package com.yujian.ai.ui.recognition.v3

import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.CustomAccessibilityAction
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.customActions
import androidx.compose.ui.semantics.semantics

/** Let Compose arbitrate the system double-tap timeout and scroll cancellation before turning. */
@OptIn(androidx.compose.foundation.ExperimentalFoundationApi::class)
@Composable
fun Modifier.realmGestures(enabled: Boolean, back: Boolean, turn: () -> Unit, expand: () -> Unit): Modifier =
    combinedClickable(
        interactionSource = remember { MutableInteractionSource() },
        indication = null,
        enabled = enabled,
        role = Role.Image,
        onClickLabel = if (back) "切回原照" else "查看鱼境",
        onDoubleClick = expand,
        onClick = turn,
    ).semantics {
        contentDescription = if (back) "鱼境" else "鱼获原照"
        if (enabled) customActions = listOf(CustomAccessibilityAction("全屏查看") { expand(); true })
    }
