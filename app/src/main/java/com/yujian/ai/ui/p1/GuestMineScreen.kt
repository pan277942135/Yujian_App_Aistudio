package com.yujian.ai.ui.p1

import com.yujian.ai.ui.feedback.*
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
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
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.rotate
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.graphics.Color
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
import com.yujian.ai.ui.screens.AccountPrivacyPageScaffold

/**
 * A04 Guest Mine screen (Account R3).
 *
 * Shown when a guest has local catches and taps the Home avatar. Never displays
 * any previous signed-in account's profile or catches. Aligns visually with A03
 * (blended lake header at 157dp, R3Portrait NH07 + R3Reflection, aurora settings group + R3Pearl).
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
    AccountPrivacyPageScaffold(
        title = "我的设置",
        headerCenterY = 157.dp,
        onBack = onBack,
    ) {
        LazyColumn(
            modifier = Modifier
                .fillMaxSize()
                .testTag("guest_mine_screen"),
            contentPadding = PaddingValues(start = 19.dp, end = 19.dp, top = 12.dp, bottom = 32.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp),
        ) {
            item(key = "guest_identity") {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(top = 6.dp, bottom = 8.dp),
                    horizontalAlignment = Alignment.CenterHorizontally,
                ) {
                    Box(contentAlignment = Alignment.BottomCenter) {
                        R3Reflection(
                            factor = 0.94f,
                            modifier = Modifier.offset(y = 14.dp),
                        )
                        R3Portrait(radius = 51.dp)
                    }
                    Spacer(Modifier.height(14.dp))
                    Text(
                        text = "游客模式",
                        color = P1Colors.InkPrimary,
                        fontSize = 22.sp,
                        fontWeight = FontWeight.SemiBold,
                    )
                    Spacer(Modifier.height(4.dp))
                    Text(
                        text = if (localCatchCount > 0) {
                            androidx.compose.ui.platform.LocalContext.current.rfTitle(70,localCatchCount) + " · " + rfBody(70)
                        } else {
                            "登录后可将鱼获同步到云端"
                        },
                        color = P1Colors.InkSecondary,
                        fontSize = 13.5.sp,
                    )
                }
            }

            if (localCatchCount > 0) {
                item(key = "guest_sync_card") {
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .r3SettingsGroup(corner = 25.dp)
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
                                        .size(width = 80.dp, height = 83.dp)
                                        .rotate(5f)
                                        .shadow(
                                            elevation = 8.dp,
                                            shape = RoundedCornerShape(14.dp),
                                            ambientColor = R3Brushes.shadowTint.copy(alpha = 0.2f),
                                            spotColor = R3Brushes.shadowTint.copy(alpha = 0.22f),
                                        )
                                        .clip(RoundedCornerShape(14.dp))
                                        .background(Color.White)
                                        .padding(3.dp),
                                ) {
                                    RemoteImage(
                                        url = latestLocalPhotoUrl,
                                        authToken = "",
                                        contentDescription = "最近一条本机鱼获照片",
                                        modifier = Modifier
                                            .fillMaxSize()
                                            .clip(RoundedCornerShape(11.dp)),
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
                        R3PrimaryButton(
                            text = "注册并同步",
                            onClick = onRegisterAndSync,
                            modifier = Modifier
                                .fillMaxWidth()
                                .testTag("guest_mine_register"),
                        )
                        Box(
                            modifier = Modifier
                                .fillMaxWidth()
                                .heightIn(min = 48.dp)
                                .clip(RoundedCornerShape(16.dp))
                                .clickable(role = Role.Button, onClick = onLoginAndSync)
                                .testTag("guest_mine_login"),
                            contentAlignment = Alignment.Center,
                        ) {
                            Text(
                                text = "已有账号？去登录",
                                color = P1Colors.ActionTeal,
                                fontSize = 14.5.sp,
                                fontWeight = FontWeight.SemiBold,
                            )
                        }
                    }
                }
            }

            item(key = "guest_settings") {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .r3SettingsGroup(corner = 25.dp),
                ) {
                    GuestSettingsRow(
                        title = "位置权限",
                        subtitle = locationPermissionLabel,
                        iconRes = R.drawable.p1_ic_water,
                        onClick = onOpenLocationInfo,
                        testTag = "guest_mine_location",
                    )
                    Spacer(
                        Modifier
                            .fillMaxWidth()
                            .padding(start = 62.dp, end = 22.dp)
                            .height(1.dp)
                            .background(R3Brushes.dividerHairline),
                    )
                    GuestSettingsRow(
                        title = "数据与隐私",
                        subtitle = "隐私政策与权限说明",
                        iconRes = R.drawable.p1_ic_shield,
                        onClick = onOpenPrivacyPolicy,
                        testTag = "guest_mine_privacy",
                    )
                    Spacer(
                        Modifier
                            .fillMaxWidth()
                            .padding(start = 62.dp, end = 22.dp)
                            .height(1.dp)
                            .background(R3Brushes.dividerHairline),
                    )
                    GuestSettingsRow(
                        title = "关于渔见",
                        iconRes = R.drawable.p1_ic_info,
                        onClick = onOpenAbout,
                        testTag = "guest_mine_about",
                    )
                }
            }
        }
    }
}

@Composable
private fun GuestSettingsRow(
    title: String,
    iconRes: Int,
    onClick: () -> Unit,
    testTag: String,
    subtitle: String? = null,
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .heightIn(min = 63.dp)
            .clickable(role = Role.Button, onClick = onClick)
            .padding(horizontal = 16.dp, vertical = 10.dp)
            .testTag(testTag),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        R3Pearl(iconRes = iconRes)
        Spacer(Modifier.width(12.dp))
        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
            Text(
                text = title,
                color = P1Colors.InkPrimary,
                fontSize = 16.sp,
                fontWeight = FontWeight.Medium,
            )
            if (!subtitle.isNullOrBlank()) {
                Text(
                    text = subtitle,
                    color = P1Colors.InkSecondary,
                    fontSize = 13.sp,
                )
            }
        }
        Image(
            painter = painterResource(R.drawable.p1_ic_next),
            contentDescription = null,
            modifier = Modifier.size(16.dp),
        )
    }
}
