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
import androidx.compose.runtime.*
import androidx.compose.ui.graphics.graphicsLayer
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
    val capabilities = LocalFlowR2VisualServices.current
    val registration = capabilities.registerAndSync(LegalDocumentCatalog.registrationAvailable)
    val reduced = com.yujian.ai.ui.designsystem.motion.rememberYuJianReduceMotion()
    val entrance = remember { androidx.compose.animation.core.Animatable(if (reduced) 1f else 0f) }
    val wave = remember { androidx.compose.animation.core.Animatable(0f) }
    var active by remember { mutableStateOf(false) }
    androidx.lifecycle.compose.LifecycleResumeEffect(Unit) {
        active = true
        onPauseOrDispose { active = false }
    }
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
                        LaunchedEffect(active, reduced) {
                            if (active && !reduced) {
                                if (entrance.value < 1f) entrance.animateTo(1f,
                                    androidx.compose.animation.core.tween(370, delayMillis = if (entrance.value == 0f) 158 else 0))
                                while (true) {
                                    wave.animateTo(1f, androidx.compose.animation.core.tween(
                                        ((1f - wave.value) * 4100).toInt().coerceAtLeast(1),
                                        easing = androidx.compose.animation.core.LinearEasing))
                                    wave.snapTo(0f)
                                }
                            }
                        }
                        R3Reflection(factor = .94f, modifier = Modifier.offset(y = 14.dp).graphicsLayer {
                            val t = if (reduced) 1f else entrance.value
                            alpha = t
                            scaleX = .45f + t * .55f
                            scaleY = .52f + t * .48f
                        })
                        if (!reduced) R3Reflection(factor = .94f, modifier = Modifier.offset(y = 14.dp).graphicsLayer {
                            val t = wave.value
                            scaleX = .74f + t * .55f
                            scaleY = .74f + t * .85f
                            alpha = entrance.value * t * (1f - t) * 1.3f
                        })
                        R3Portrait(radius = 51.dp)
                    }
                    Spacer(Modifier.height(14.dp))
                    Text(
                        text = "游客模式",
                        color = P1Colors.InkPrimary,
                        fontSize = 22.sp,
                        fontWeight = FontWeight.SemiBold,
                    )
                }
            }

            if (localCatchCount == 0) {
                item(key = "guest_login") {
                    R3PrimaryButton(text = "登录已有账号", onClick = onLoginAndSync, highlightArc = false,
                        modifier = Modifier.fillMaxWidth().testTag("guest_mine_login"))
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
                                    text = "这台手机上有 $localCatchCount 条鱼获",
                                    color = P1Colors.InkPrimary,
                                    fontSize = 16.sp,
                                    fontWeight = FontWeight.SemiBold,
                                )
                                if (capabilities.sync.ready) Text(
                                    text = "同步后，换手机也能查看",
                                    color = P1Colors.InkSecondary,
                                    fontSize = 13.sp,
                                    lineHeight = 18.sp,
                                )
                            }
                        }
                        R3PrimaryButton(
                            text = if (registration) "注册并同步" else "登录已有账号",
                            onClick = if (registration) onRegisterAndSync else onLoginAndSync,
                            highlightArc = false,
                            modifier = Modifier
                                .fillMaxWidth()
                                .testTag(if (registration) "guest_mine_register" else "guest_mine_login"),
                        )
                        if (!LegalDocumentCatalog.registrationAvailable || capabilities.registration.state == FlowR2VisualState.UNAVAILABLE) Text("暂未开放注册", color = P1Colors.InkSecondary,
                            modifier = Modifier.align(Alignment.CenterHorizontally))
                        if (registration) Box(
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
                        title = "手机定位权限",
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
