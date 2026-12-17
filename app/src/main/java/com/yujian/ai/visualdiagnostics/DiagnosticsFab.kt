package com.yujian.ai.visualdiagnostics

import android.app.Activity
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp

private val DiagDeepCyan = Color(0xFF0B4E5C)
private val DiagGlass = Color(0xCCEAF7F8)
private val DiagError = Color(0xFFB3261E)
private val DiagSuccess = Color(0xFF0E6B4F)

private enum class FabUiState { IDLE, RUNNING, SUCCESS, ERROR }

/**
 * Bottom-end floating entry. Overlay-only: it does not participate in the home layout and is
 * rendered only when [VisualDiagnostics.enabled] (debug/internal builds). Positioned above the
 * central capture orb with end padding so it does not cover cards or the CTA.
 */
@Composable
fun VisualDiagnosticsFab(
    activity: Activity,
    modifier: Modifier = Modifier,
) {
    if (!VisualDiagnostics.enabled) return
    var state by remember { mutableStateOf(FabUiState.IDLE) }
    var message by remember {
        mutableStateOf(if (VisualDiagnostics.armed) "Visual Diagnostics" else "诊断未开启 · 点击开始采集")
    }
    val context = LocalContext.current

    Box(modifier = modifier) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            modifier = Modifier
                .clip(RoundedCornerShape(22.dp))
                .background(DiagGlass)
                .border(1.dp, Color(0x66FFFFFF), RoundedCornerShape(22.dp))
                .clickable(enabled = state != FabUiState.RUNNING) {
                    if (!VisualDiagnostics.armed) {
                        val started = VisualDiagnostics.arm(context, reason = "FAB_TAP")
                        message = if (started) "采集已开启 · 再次点击导出证据" else "此构建不可用诊断"
                        if (started) VisualDiagnostics.onHomeFirstDisplay()
                        return@clickable
                    }
                    state = FabUiState.RUNNING
                    message = "正在采集并打包 Evidence…"
                    VisualDiagnostics.export(activity) { result ->
                        when (result) {
                            is VisualDiagnostics.ExportResult.Success -> {
                                state = FabUiState.SUCCESS
                                message = "已生成 ZIP，打开分享面板"
                                runCatching {
                                    context.startActivity(
                                        VisualDiagnostics.shareIntent(context, result.uri),
                                    )
                                }
                            }
                            is VisualDiagnostics.ExportResult.Error -> {
                                state = FabUiState.ERROR
                                message = "导出失败：${result.message?.take(40) ?: "unknown"}"
                            }
                        }
                    }
                }
                .padding(horizontal = 12.dp, vertical = 8.dp),
        ) {
            when (state) {
                FabUiState.RUNNING -> CircularProgressIndicator(
                    modifier = Modifier.size(14.dp),
                    strokeWidth = 2.dp,
                    color = DiagDeepCyan,
                )
                FabUiState.SUCCESS -> Text("✓", color = DiagSuccess, fontWeight = FontWeight.Bold)
                FabUiState.ERROR -> Text("!", color = DiagError, fontWeight = FontWeight.Bold)
                FabUiState.IDLE -> Box(
                    modifier = Modifier
                        .size(8.dp)
                        .clip(RoundedCornerShape(4.dp))
                        .background(DiagDeepCyan),
                )
            }
            AnimatedVisibility(visible = true) {
                Text(
                    text = message,
                    color = when (state) {
                        FabUiState.ERROR -> DiagError
                        FabUiState.SUCCESS -> DiagSuccess
                        else -> DiagDeepCyan
                    },
                    fontSize = 11.sp,
                    fontWeight = FontWeight.Medium,
                    modifier = Modifier.padding(start = 8.dp),
                )
            }
        }
    }
}
