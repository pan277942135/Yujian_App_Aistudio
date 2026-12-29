package com.yujian.ai.ui.home

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.tween
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.CloudDone
import androidx.compose.material.icons.rounded.CloudOff
import androidx.compose.material.icons.rounded.Sync
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.yujian.ai.ui.p1.CatchSyncStatus
import com.yujian.ai.ui.p1.CatchSyncSummary
import com.yujian.ai.ui.p1.LocalFlowR2VisualServices
import com.yujian.ai.ui.p1.LegalDocumentCatalog
import com.yujian.ai.ui.p1.P1Colors
import com.yujian.ai.ui.p1.P1Motion

/** Shows only after the centered photo is ready. The host supplies a registration action
 * only when all required services and legal documents have been confirmed. */
@Composable
fun FirstSavePromptBanner(
    visible: Boolean,
    reduceMotion: Boolean,
    onRegisterClick: (() -> Unit)?,
    onDismiss: () -> Unit,
    modifier: Modifier = Modifier,
    title: String = "第一条鱼获已保存",
    subtitle: String = "照片和记录都在这台手机上",
    actionLabel: String = "注册并同步",
    onDisplayed: (() -> Unit)? = null,
) {
    val enter = if (reduceMotion) {
        fadeIn(tween(120))
    } else {
        fadeIn(tween(P1Motion.PROMPT_ENTER_MS, easing = P1Motion.FormEase)) +
            slideInVertically(tween(P1Motion.PROMPT_ENTER_MS, easing = P1Motion.FormEase)) { 18 } +
            expandVertically(tween(P1Motion.PROMPT_ENTER_MS, easing = P1Motion.FormEase))
    }
    val exit = if (reduceMotion) {
        fadeOut(tween(100))
    } else {
        fadeOut(tween(P1Motion.PROMPT_DISMISS_MS, easing = P1Motion.FormEase)) +
            slideOutVertically(tween(P1Motion.PROMPT_DISMISS_MS, easing = P1Motion.FormEase)) { 12 } +
            shrinkVertically(tween(P1Motion.PROMPT_DISMISS_MS, easing = P1Motion.FormEase))
    }

    AnimatedVisibility(
        visible = visible,
        enter = enter,
        exit = exit,
        modifier = modifier,
    ) {
        val accessibility = androidx.compose.ui.platform.LocalAccessibilityManager.current
        val drawn = androidx.compose.runtime.remember { kotlinx.coroutines.CompletableDeferred<Unit>() }
        if (visible) androidx.compose.runtime.LaunchedEffect(drawn) {
            drawn.await()
            androidx.compose.runtime.withFrameNanos { }
            onDisplayed?.invoke()
            kotlinx.coroutines.delay(accessibility?.calculateRecommendedTimeoutMillis(
                4000L, containsText = true, containsControls = true,
            ) ?: 4000L)
            onDismiss()
        }
        val shape = RoundedCornerShape(24.dp)
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .heightIn(min = 48.dp)
                .drawWithContent {
                    drawContent()
                    if (size.width > 0f && size.height > 0f && !drawn.isCompleted) drawn.complete(Unit)
                }
                .clip(shape)
                .background(P1Colors.GlassCardFillStrong)
                .border(1.2.dp, P1Colors.SoftWhiteRim, shape)
                .padding(start = 10.dp, end = 0.dp, top = 2.dp, bottom = 2.dp)
                .testTag("first_save_prompt_banner"),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Column(
                modifier = Modifier.weight(1f),
                verticalArrangement = Arrangement.spacedBy(3.dp),
            ) {
                Text(
                    text = title,
                    color = P1Colors.InkPrimary,
                    fontSize = 14.sp, lineHeight = 18.sp,
                    fontWeight = FontWeight.SemiBold,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                Text(
                    text = subtitle,
                    color = P1Colors.InkSecondary,
                    fontSize = 11.sp, lineHeight = 14.sp,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                )
            }
            if (onRegisterClick != null &&
            LocalFlowR2VisualServices.current.registerAndSync(LegalDocumentCatalog.registrationAvailable)) Box(
                modifier = Modifier
                    .heightIn(min = 48.dp)
                    .clickable(role = Role.Button, onClick = onRegisterClick)
                    .semantics { contentDescription = actionLabel }
                    .testTag("first_save_prompt_register"),
                contentAlignment = Alignment.Center,
            ) {
                Box(
                    modifier = Modifier
                        .heightIn(min = 42.dp)
                        .clip(RoundedCornerShape(21.dp))
                        .background(P1Colors.MossPrimaryBrush)
                        .padding(horizontal = 16.dp, vertical = 10.dp),
                    contentAlignment = Alignment.Center,
                ) {
                    Text(
                        text = actionLabel,
                        color = Color.White,
                        fontSize = 14.sp,
                        fontWeight = FontWeight.SemiBold,
                        maxLines = 1,
                    )
                }
            }
            IconButton(
                onClick = onDismiss,
                modifier = Modifier
                    .size(48.dp)
                    .testTag("first_save_prompt_dismiss"),
            ) {
                Icon(
                    imageVector = Icons.Rounded.Close,
                    contentDescription = "关闭保存提示",
                    tint = P1Colors.InkMuted,
                    modifier = Modifier.size(18.dp),
                )
            }
        }
    }
}

/**
 * Read-only sync status bar for F05 partial retry and F07 in-flight sync.
 * Shows honest unconfirmed counts and only retries unconfirmed items.
 */
@Composable
fun CatchSyncStatusBar(
    summary: CatchSyncSummary,
    onRetryUnconfirmed: (() -> Unit)? = null,
    modifier: Modifier = Modifier,
) {
    val shape = RoundedCornerShape(20.dp)
    val capabilities = LocalFlowR2VisualServices.current
    val (message, label) = capabilities.syncCopy(summary)
    val retry = if (capabilities.confirmedLocalOnly == summary.unconfirmedCount && summary.canRetry &&
        capabilities.sync.state == com.yujian.ai.ui.p1.FlowR2VisualState.PARTIAL) onRetryUnconfirmed
        else capabilities.checkSync
    val tint = when (summary.status) {
        CatchSyncStatus.PARTIAL_RETRY, CatchSyncStatus.UNAVAILABLE -> P1Colors.WarningCoral
        CatchSyncStatus.ALL_CONFIRMED -> P1Colors.ActionTeal
        else -> P1Colors.InkSecondary
    }
    Surface(
        modifier = modifier
            .fillMaxWidth()
            .testTag("catch_sync_status_bar"),
        shape = shape,
        color = P1Colors.GlassCardFillStrong,
        tonalElevation = 0.dp,
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .border(1.dp, P1Colors.SoftWhiteRim, shape)
                .padding(horizontal = 14.dp, vertical = 10.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            when (summary.status) {
                CatchSyncStatus.SYNCING -> CircularProgressIndicator(
                    modifier = Modifier.size(18.dp),
                    strokeWidth = 2.dp,
                    color = P1Colors.ActionTeal,
                )
                CatchSyncStatus.ALL_CONFIRMED -> Icon(
                    Icons.Rounded.CloudDone,
                    contentDescription = null,
                    tint = tint,
                    modifier = Modifier.size(18.dp),
                )
                CatchSyncStatus.PARTIAL_RETRY, CatchSyncStatus.UNAVAILABLE -> Icon(
                    Icons.Rounded.CloudOff,
                    contentDescription = null,
                    tint = tint,
                    modifier = Modifier.size(18.dp),
                )
                else -> Icon(
                    Icons.Rounded.Sync,
                    contentDescription = null,
                    tint = tint,
                    modifier = Modifier.size(18.dp),
                )
            }
            Text(
                text = message,
                color = tint,
                fontSize = 13.sp,
                lineHeight = 18.sp,
                modifier = Modifier.weight(1f),
            )
            if (label != null && retry != null) {
                TextButton(
                    onClick = retry,
                    modifier = Modifier
                        .heightIn(min = 48.dp)
                        .testTag("catch_sync_retry_button"),
                ) {
                    Text(label, color = P1Colors.ActionTeal, fontWeight = FontWeight.SemiBold)
                }
            }
        }
    }
}
