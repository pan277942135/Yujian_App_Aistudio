package com.yujian.ai.ui.p1

import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.ChevronRight
import androidx.compose.material.icons.rounded.Info
import androidx.compose.material.icons.rounded.LocationOn
import androidx.compose.material.icons.rounded.Shield
import androidx.compose.material3.Icon
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.rotate
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.yujian.ai.R
import com.yujian.ai.ui.components.RemoteImage
import com.yujian.ai.ui.designsystem.components.YuJianPrimaryButton
import com.yujian.ai.ui.screens.AccountPrivacyPageScaffold

/**
 * A04 Guest Mine screen (P1 Account R3).
 *
 * Shown when a guest has local catches and taps the Home avatar. Never displays
 * any previous signed-in account's profile or catches. Exposes direct Register/Login
 * CTAs plus guest-accessible Privacy, Location, and About entries.
 */
@Composable
fun GuestMineScreen(
    localCatchCount: Int,
    latestLocalPhotoUrl: String?,
    locationPermissionLabel: String,
    onRegisterAndSync: () -> Unit,
    onLoginAndSync: () -> Unit,
    onOpenPrivacyPolicy: () -> Unit,
    onOpenLocationInfo: () -> Unit,
    onOpenAbout: () -> Unit,
    onBack: () -> Unit,
) {
    AccountPrivacyPageScaffold(title = "我的", onBack = onBack) {
        LazyColumn(
            modifier = Modifier.fillMaxSize().testTag("guest_mine_screen"),
            contentPadding = PaddingValues(start = 18.dp, end = 18.dp, top = 8.dp, bottom = 32.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp),
        ) {
            item(key = "guest_identity") {
                Column(
                    modifier = Modifier.fillMaxWidth().padding(vertical = 18.dp),
                    horizontalAlignment = Alignment.CenterHorizontally,
                ) {
                    Box(
                        modifier = Modifier
                            .size(104.dp)
                            .clip(CircleShape)
                            .background(P1Colors.GlassCardFillStrong)
                            .border(3.dp, P1Colors.SoftWhiteRim, CircleShape)
                            .padding(5.dp),
                        contentAlignment = Alignment.Center,
                    ) {
                        Image(
                            painter = painterResource(R.drawable.nh07_default_avatar_3x_192),
                            contentDescription = "游客头像",
                            modifier = Modifier.fillMaxSize().clip(CircleShape),
                            contentScale = ContentScale.Crop,
                        )
                    }
                    Spacer(Modifier.height(12.dp))
                    Text(
                        text = "游客模式",
                        color = P1Colors.InkPrimary,
                        fontSize = 24.sp,
                        fontWeight = FontWeight.Bold,
                    )
                    Spacer(Modifier.height(4.dp))
                    Text(
                        text = if (localCatchCount > 0) {
                            "本机已存 $localCatchCount 条鱼获 · 尚未登录同步"
                        } else {
                            "登录后可将鱼获同步到云端"
                        },
                        color = P1Colors.InkSecondary,
                        fontSize = 14.sp,
                    )
                }
            }

            if (localCatchCount > 0) {
                item(key = "guest_sync_card") {
                    val shape = RoundedCornerShape(26.dp)
                    Surface(
                        modifier = Modifier.fillMaxWidth(),
                        shape = shape,
                        color = P1Colors.GlassCardFillStrong,
                        tonalElevation = 0.dp,
                    ) {
                        Column(
                            modifier = Modifier
                                .fillMaxWidth()
                                .border(1.2.dp, P1Colors.SoftWhiteRim, shape)
                                .padding(18.dp),
                            verticalArrangement = Arrangement.spacedBy(14.dp),
                        ) {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(14.dp),
                            ) {
                                if (!latestLocalPhotoUrl.isNullOrBlank()) {
                                    Box(
                                        modifier = Modifier
                                            .size(width = 76.dp, height = 80.dp)
                                            .rotate(5f)
                                            .clip(RoundedCornerShape(14.dp))
                                            .background(Color.White)
                                            .padding(3.dp),
                                    ) {
                                        RemoteImage(
                                            url = latestLocalPhotoUrl,
                                            authToken = "",
                                            contentDescription = "最近一条本机鱼获照片",
                                            modifier = Modifier.fillMaxSize().clip(RoundedCornerShape(11.dp)),
                                            contentScale = ContentScale.Crop,
                                        )
                                    }
                                }
                                Column(
                                    modifier = Modifier.weight(1f),
                                    verticalArrangement = Arrangement.spacedBy(4.dp),
                                ) {
                                    Text(
                                        text = if (localCatchCount == 1) {
                                            "将这条鱼获同步到账号"
                                        } else {
                                            "将本机 $localCatchCount 条鱼获同步到账号"
                                        },
                                        color = P1Colors.InkPrimary,
                                        fontSize = 16.sp,
                                        fontWeight = FontWeight.SemiBold,
                                        maxLines = 2,
                                        overflow = TextOverflow.Ellipsis,
                                    )
                                    Text(
                                        text = "注册或登录后自动核对并同步，换手机也能查看",
                                        color = P1Colors.InkSecondary,
                                        fontSize = 13.sp,
                                        lineHeight = 18.sp,
                                    )
                                }
                            }
                            YuJianPrimaryButton(
                                text = "注册并同步",
                                onClick = onRegisterAndSync,
                                modifier = Modifier.fillMaxWidth().testTag("guest_mine_register"),
                            )
                            TextButton(
                                onClick = onLoginAndSync,
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .heightIn(min = 48.dp)
                                    .testTag("guest_mine_login"),
                            ) {
                                Text(
                                    text = "已有账号？去登录",
                                    color = P1Colors.ActionTeal,
                                    fontSize = 15.sp,
                                    fontWeight = FontWeight.Medium,
                                )
                            }
                        }
                    }
                }
            }

            item(key = "guest_settings") {
                val shape = RoundedCornerShape(24.dp)
                Surface(
                    modifier = Modifier.fillMaxWidth(),
                    shape = shape,
                    color = P1Colors.GlassCardFill,
                    tonalElevation = 0.dp,
                ) {
                    Column(Modifier.border(1.dp, P1Colors.SoftWhiteRim, shape)) {
                        GuestSettingsRow(
                            title = "位置权限",
                            subtitle = locationPermissionLabel,
                            icon = Icons.Rounded.LocationOn,
                            onClick = onOpenLocationInfo,
                            testTag = "guest_mine_location",
                        )
                        Spacer(
                            Modifier.fillMaxWidth().padding(start = 54.dp).height(1.dp)
                                .background(Color(0x22073C42)),
                        )
                        GuestSettingsRow(
                            title = "隐私政策与数据说明",
                            icon = Icons.Rounded.Shield,
                            onClick = onOpenPrivacyPolicy,
                            testTag = "guest_mine_privacy",
                        )
                        Spacer(
                            Modifier.fillMaxWidth().padding(start = 54.dp).height(1.dp)
                                .background(Color(0x22073C42)),
                        )
                        GuestSettingsRow(
                            title = "关于渔见",
                            icon = Icons.Rounded.Info,
                            onClick = onOpenAbout,
                            testTag = "guest_mine_about",
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun GuestSettingsRow(
    title: String,
    icon: ImageVector,
    onClick: () -> Unit,
    testTag: String,
    subtitle: String? = null,
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .heightIn(min = 58.dp)
            .clickable(role = Role.Button, onClick = onClick)
            .padding(horizontal = 18.dp, vertical = 12.dp)
            .testTag(testTag),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Icon(icon, contentDescription = null, tint = P1Colors.ActionTeal, modifier = Modifier.size(22.dp))
        Spacer(Modifier.width(14.dp))
        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
            Text(title, color = P1Colors.InkPrimary, fontSize = 16.sp)
            if (!subtitle.isNullOrBlank()) {
                Text(subtitle, color = P1Colors.InkSecondary, fontSize = 13.sp)
            }
        }
        Icon(Icons.Rounded.ChevronRight, contentDescription = null, tint = P1Colors.InkMuted)
    }
}
