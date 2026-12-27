package com.yujian.ai.ui.screens

import android.Manifest
import android.content.Context
import android.view.HapticFeedbackConstants
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.platform.LocalView
import androidx.lifecycle.compose.LifecycleResumeEffect
import kotlinx.coroutines.CancellationException
import android.content.pm.PackageManager
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.net.Uri
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.activity.result.PickVisualMediaRequest
import androidx.compose.foundation.Image
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.CameraAlt
import androidx.compose.material.icons.rounded.ChevronRight
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.Info
import androidx.compose.material.icons.rounded.LocationOn
import androidx.compose.material.icons.rounded.Logout
import androidx.compose.material.icons.rounded.PhotoLibrary
import androidx.compose.material.icons.rounded.PersonOutline
import androidx.compose.material.icons.rounded.Security
import androidx.compose.material.icons.rounded.Visibility
import androidx.compose.material.icons.rounded.VisibilityOff
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import com.yujian.ai.ui.designsystem.components.WaterSheet
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.content.ContextCompat
import com.yujian.ai.R
import com.yujian.ai.auth.AccountProfile
import com.yujian.ai.auth.ApiException
import com.yujian.ai.auth.AuthRepository
import com.yujian.ai.catches.CatchStatistics
import com.yujian.ai.media.RecognitionImageStore
import com.yujian.ai.session.UserSession
import com.yujian.ai.ui.components.RemoteImage
import com.yujian.ai.ui.theme.CardWhite
import com.yujian.ai.ui.theme.DeepInk
import com.yujian.ai.ui.theme.Hairline
import com.yujian.ai.ui.theme.MutedInk
import com.yujian.ai.ui.theme.SoftWater
import com.yujian.ai.ui.theme.WaterTeal
import com.yujian.ai.ui.designsystem.color.YuJianColors
import com.yujian.ai.ui.designsystem.components.YuJianPinnedCenterTitleTopBar
import com.yujian.ai.ui.designsystem.components.YuJianIconAction
import com.yujian.ai.ui.designsystem.components.YuJianIconActionFamily
import com.yujian.ai.ui.designsystem.components.YuJianIconActionTone
import com.yujian.ai.ui.designsystem.components.YuJianPrimaryButton
import com.yujian.ai.ui.designsystem.components.YuJianTextAction
import com.yujian.ai.ui.designsystem.components.YuJianTextActionRole
import com.yujian.ai.ui.designsystem.glass.MistGlass
import com.yujian.ai.ui.designsystem.glass.YuJianGlassLevel
import kotlinx.coroutines.delay
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.material3.ScrollableTabRow
import androidx.compose.material3.Tab
import com.yujian.ai.ui.p1.LegalDocumentCatalog
import com.yujian.ai.ui.p1.LegalTab
import com.yujian.ai.ui.p1.P1BadgeHalf
import com.yujian.ai.ui.p1.P1BadgeHalfIcon
import com.yujian.ai.ui.p1.P1Colors
import com.yujian.ai.ui.p1.P1WaterBackdrop
import com.yujian.ai.ui.p1.ProfileSaveOutcome

enum class ComingSoonKind {
    FORGOT_PASSWORD,
    EXPORT_DATA,
    DELETE_ACCOUNT,
}

@Composable
internal fun AccountPrivacyPageScaffold(
    title: String,
    onBack: () -> Unit,
    backEnabled: Boolean = true,
    whiteContentTransition: Boolean = false,
    content: @Composable () -> Unit,
) {
    Box(Modifier.fillMaxSize()) {
        P1WaterBackdrop()
        if (whiteContentTransition) {
            Box(
                Modifier.fillMaxSize().background(
                    Brush.verticalGradient(
                        0f to Color.Transparent,
                        0.40f to Color.White.copy(alpha = 0.10f),
                        0.76f to Color.White.copy(alpha = 0.78f),
                        1f to Color.White,
                    ),
                ),
            )
        }
        Column(Modifier.fillMaxSize().navigationBarsPadding()) {
            YuJianPinnedCenterTitleTopBar(
                title = title,
                onBack = onBack,
                backEnabled = backEnabled,
                statusBarInset = true,
            )
            Box(Modifier.weight(1f).fillMaxWidth().imePadding()) {
                content()
            }
        }
    }
}

@Composable
private fun Avatar(
    profile: UserSession,
    modifier: Modifier = Modifier,
) {
    RemoteImage(
        url = profile.avatarUrl,
        authToken = profile.accessToken,
        contentDescription = "头像",
        modifier = modifier.clip(CircleShape),
        placeholder = {
            Image(
                painter = painterResource(R.drawable.profile_fallback_v13),
                contentDescription = null,
                modifier = Modifier.fillMaxSize(),
                contentScale = ContentScale.Crop,
            )
        },
    )
}

@Composable
private fun SettingsCard(content: @Composable () -> Unit) {
    Surface(
        modifier = Modifier.fillMaxWidth(),
        shape = RoundedCornerShape(26.dp),
        color = Color(0xDDE2F7F7),
        tonalElevation = 0.dp,
    ) { Column { content() } }
}

@Composable
private fun SettingsRow(
    title: String,
    subtitle: String? = null,
    leading: androidx.compose.ui.graphics.vector.ImageVector? = null,
    onClick: (() -> Unit)? = null,
    trailing: @Composable (() -> Unit)? = {
        Icon(Icons.Rounded.ChevronRight, contentDescription = null, tint = MutedInk)
    },
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .heightIn(min = 60.dp)
            .then(if (onClick != null) Modifier.clickable(role = Role.Button, onClick = onClick) else Modifier)
            .padding(horizontal = 18.dp, vertical = 12.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        if (leading != null) {
            Icon(leading, contentDescription = null, tint = WaterTeal, modifier = Modifier.size(22.dp))
            Spacer(Modifier.width(14.dp))
        }
        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(4.dp)) {
            Text(title, color = DeepInk, fontSize = 16.sp)
            if (!subtitle.isNullOrBlank()) Text(subtitle, color = MutedInk, fontSize = 14.sp)
        }
        trailing?.invoke()
    }
}

@Composable
fun AccountMyScreen(
    profile: UserSession,
    statistics: CatchStatistics,
    recordDays: Int,
    onEditProfile: () -> Unit,
    onAccountSecurity: () -> Unit,
    onAbout: () -> Unit,
    onOpenFishGuide: () -> Unit,
    onOpenMyCatches: () -> Unit,
    onOpenRecordCalendar: () -> Unit,
    onDataPrivacy: () -> Unit,
    onBack: () -> Unit,
    avatarModifier: Modifier = Modifier,
) {
    AccountPrivacyPageScaffold(title = "我的", onBack = onBack) {
        LazyColumn(
            modifier = Modifier.fillMaxSize(),
            contentPadding = androidx.compose.foundation.layout.PaddingValues(
                start = 18.dp, end = 18.dp, bottom = 32.dp,
            ),
            verticalArrangement = Arrangement.spacedBy(14.dp),
        ) {
            item(key = "identity-card") {
                Column(
                    Modifier.fillMaxWidth().padding(horizontal = 20.dp, vertical = 26.dp),
                    horizontalAlignment = Alignment.CenterHorizontally,
                ) {
                    Box(
                        contentAlignment = Alignment.Center,
                        modifier = Modifier
                            .size(92.dp)
                            .clip(CircleShape)
                            .clickable(role = Role.Button, onClickLabel = "编辑个人资料", onClick = onEditProfile)
                            .border(3.dp, Color.White.copy(alpha = 0.92f), CircleShape)
                            .padding(4.dp),
                    ) {
                        Avatar(profile, Modifier.size(84.dp).then(avatarModifier))
                    }
                    Spacer(Modifier.height(12.dp))
                    Text(
                        profile.nickname.ifBlank { profile.username },
                        color = DeepInk,
                        fontSize = 24.sp,
                        fontWeight = FontWeight.Bold,
                        maxLines = 1,
                        overflow = androidx.compose.ui.text.style.TextOverflow.Ellipsis,
                    )
                    val identity = profile.username.takeIf { it.isNotBlank() && it != profile.nickname.ifBlank { profile.username } }
                    if (identity != null) {
                        Text(
                            identity,
                            color = MutedInk,
                            fontSize = 14.sp,
                            maxLines = 1,
                            overflow = androidx.compose.ui.text.style.TextOverflow.Ellipsis,
                            modifier = Modifier.padding(top = 4.dp),
                        )
                    }
                }
            }
            item(key = "fishing-summary") {
                MistGlass(level = YuJianGlassLevel.Medium, shape = RoundedCornerShape(24.dp)) {
                    Row(
                        Modifier.fillMaxWidth().padding(vertical = 14.dp),
                        horizontalArrangement = Arrangement.SpaceEvenly,
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        MyStat(statistics.speciesCount.toString(), "鱼种", "查看鱼种图鉴", onOpenFishGuide, Modifier.weight(1f))
                        StatDivider()
                        MyStat(statistics.totalCatches.toString(), "鱼获", "查看我的鱼获", onOpenMyCatches, Modifier.weight(1f))
                        StatDivider()
                        MyStat(recordDays.toString(), "记录天数", "查看记录日历", onOpenRecordCalendar, Modifier.weight(1f))
                    }
                }
            }
            item(key = "settings") {
                MistGlass(level = YuJianGlassLevel.Strong, shape = RoundedCornerShape(24.dp)) {
                    Column {
                        SettingsRow("编辑个人资料", leading = Icons.Rounded.PersonOutline, onClick = onEditProfile)
                        SettingsHairline()
                        SettingsRow("账号与安全", leading = Icons.Rounded.Security, onClick = onAccountSecurity)
                        SettingsHairline()
                        SettingsRow("数据与隐私", leading = Icons.Rounded.Visibility, onClick = onDataPrivacy)
                        SettingsHairline()
                        SettingsRow("关于渔见", leading = Icons.Rounded.Info, onClick = onAbout)
                    }
                }
            }
        }
    }
}

@Composable
private fun MyStat(
    value: String,
    label: String,
    actionDescription: String? = null,
    onClick: (() -> Unit)? = null,
    modifier: Modifier = Modifier,
) {
    Column(
        modifier = modifier
            .heightIn(min = 48.dp)
            .then(
                if (onClick != null && actionDescription != null) {
                    Modifier
                        .clip(RoundedCornerShape(12.dp))
                        .clickable(role = Role.Button, onClick = onClick)
                        .semantics { contentDescription = actionDescription }
                        .padding(vertical = 4.dp)
                } else {
                    Modifier.padding(vertical = 4.dp)
                },
            ),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(4.dp),
    ) {
        Text(value, color = DeepInk, fontSize = 24.sp, fontWeight = FontWeight.Bold)
        Text(label, color = MutedInk, fontSize = 14.sp)
    }
}

@Composable
private fun StatDivider() {
    androidx.compose.foundation.layout.Spacer(
        Modifier.width(1.dp).height(28.dp).background(Hairline),
    )
}

@Composable
private fun HairlineDivider() {
    androidx.compose.foundation.layout.Spacer(Modifier.fillMaxWidth().height(1.dp).background(Hairline))
}

/** Settings-row hairline aligned with the row text, inset past the leading icon. */
@Composable
private fun SettingsHairline() {
    androidx.compose.foundation.layout.Spacer(
        Modifier.fillMaxWidth().padding(start = 54.dp).height(1.dp).background(Hairline),
    )
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun EditProfileScreen(
    profile: UserSession,
    authRepository: AuthRepository,
    onProfileUpdated: (AccountProfile) -> Unit,
    onAuthenticationExpired: () -> Unit,
    onBack: () -> Unit,
    avatarModifier: Modifier = Modifier,
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val view = LocalView.current
    var confirmDiscard by remember(profile.userId) { mutableStateOf(false) }
    val keyboard = LocalSoftwareKeyboardController.current
    var nickname by rememberSaveable(profile.userId, profile.nickname) { mutableStateOf(profile.nickname) }
    var nicknameTouched by remember { mutableStateOf(false) }
    var selectedAvatarUri by rememberSaveable(profile.userId) { mutableStateOf<Uri?>(null) }
    var cameraUri by rememberSaveable(profile.userId) { mutableStateOf<Uri?>(null) }
    var cameraFileName by rememberSaveable(profile.userId) { mutableStateOf<String?>(null) }
    var showAvatarSheet by remember { mutableStateOf(false) }
    var cropSourceUri by rememberSaveable(profile.userId) { mutableStateOf<Uri?>(null) }
    var cropBitmap by remember { mutableStateOf<Bitmap?>(null) }
    var cropLoading by remember { mutableStateOf(false) }
    var cropProcessing by remember { mutableStateOf(false) }
    var cropError by remember { mutableStateOf<String?>(null) }
    var saving by remember { mutableStateOf(false) }
    var error by remember { mutableStateOf<String?>(null) }
    var saved by remember { mutableStateOf(false) }
    var lastOutcome by remember(profile.userId) { mutableStateOf<ProfileSaveOutcome?>(null) }
    val nicknameValidation = validateNicknameDraft(nickname)
    val nicknameChanged = nicknameValidation.normalized != profile.nickname.trim()
    val saveEnabled = isProfileSaveEnabled(
        serverNickname = profile.nickname,
        draft = nicknameValidation,
        hasPendingAvatar = selectedAvatarUri != null,
        saving = saving || cropSourceUri != null,
    )

    fun saveProfile() {
        if (!saveEnabled || saving) return
        saving = true
        scope.launch {
            error = null
            saved = false
            var serverProfile: AccountProfile? = null
            var nickSaved = false
            var nickErr: String? = null
            var avatarSaved = false
            var avatarErr: String? = null
            var authExpired = false
            val attemptedNick = nicknameChanged
            val pendingAvatar = selectedAvatarUri
            val attemptedAvatar = pendingAvatar != null
            try {
                if (attemptedNick) {
                    try {
                        serverProfile = authRepository.updateProfile(profile.accessToken, nicknameValidation.normalized)
                        nickSaved = true
                    } catch (failure: Throwable) {
                        if (failure is CancellationException) throw failure
                        if ((failure as? ApiException)?.statusCode == 401) {
                            authExpired = true
                            onAuthenticationExpired()
                        } else {
                            nickErr = failure.userMessage("昵称保存失败，请重试")
                        }
                    }
                }
                if (pendingAvatar != null && !authExpired) {
                    try {
                        val avatarProfile = authRepository.updateAvatar(context, profile.accessToken, pendingAvatar)
                        serverProfile = avatarProfile
                        avatarSaved = true
                        deletePendingAvatar(pendingAvatar)
                        selectedAvatarUri = null
                    } catch (failure: Throwable) {
                        if (failure is CancellationException) throw failure
                        if ((failure as? ApiException)?.statusCode == 401) {
                            authExpired = true
                            onAuthenticationExpired()
                        } else {
                            avatarErr = failure.userMessage("头像上传失败，请重试")
                        }
                    }
                }
                serverProfile?.let(onProfileUpdated)
                val outcome = ProfileSaveOutcome(
                    nicknameAttempted = attemptedNick,
                    nicknameSaved = nickSaved,
                    avatarAttempted = attemptedAvatar,
                    avatarSaved = avatarSaved,
                    authExpired = authExpired,
                    nicknameError = nickErr,
                    avatarError = avatarErr,
                )
                lastOutcome = outcome
                if (outcome.hasAnyFailure || authExpired) {
                    error = outcome.summaryMessage()
                } else {
                    view.performHapticFeedback(HapticFeedbackConstants.CLOCK_TICK)
                    saved = true
                    lastOutcome = null
                    scope.launch { delay(1_700); saved = false }
                }
            } finally {
                saving = false
            }
        }
    }

    fun clearCameraTarget() {
        // The picker owns its input. Only release our own temporary camera capture.
        cameraFileName?.takeIf { it.matches(Regex("capture_[a-fA-F0-9-]{36}[.]jpg")) }?.let { name ->
            File(context.cacheDir, "camera/$name").delete()
        }
        cameraFileName = null
        cameraUri = null
    }

    fun releaseCropSource() {
        cropBitmap = null
        clearCameraTarget()
        cropSourceUri = null
        cropLoading = false
        cropProcessing = false
        cropError = null
    }

    fun beginCrop(uri: Uri) {
        cropBitmap = null
        cropError = null
        cropSourceUri = uri
        cropLoading = true
        saved = false
        error = null
    }

    val galleryLauncher = rememberLauncherForActivityResult(ActivityResultContracts.PickVisualMedia()) { uri ->
        if (uri != null) {
            clearCameraTarget()
            beginCrop(uri)
        }
    }
    val takePictureLauncher = rememberLauncherForActivityResult(ActivityResultContracts.TakePicture()) { success ->
        if (success) cameraUri?.let(::beginCrop) else clearCameraTarget()
    }

    fun openCamera() {
        runCatching {
            val target = RecognitionImageStore.createCameraTarget(context)
            cameraUri = target.uri
            cameraFileName = target.file.name
            takePictureLauncher.launch(target.uri)
        }.onFailure {
            clearCameraTarget()
            error = "暂时无法打开相机，请重试或从相册选择"
        }
    }

    val cameraPermissionLauncher = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { granted ->
        if (granted) openCamera() else error = "需要相机权限才能拍照更换头像"
    }
    LaunchedEffect(cropSourceUri) {
        val uri = cropSourceUri ?: return@LaunchedEffect
        cropLoading = true
        cropError = null
        try {
            val result = decodeAvatarCropSource(context, uri)
            if (cropSourceUri == uri) cropBitmap = result
        } catch (cancelled: CancellationException) {
            throw cancelled
        } catch (failure: Exception) {
            if (cropSourceUri == uri) {
                cropError = (failure as? AvatarImageException)?.message ?: "无法读取这张图片，请重新选择"
            }
        } finally {
            if (cropSourceUri == uri) cropLoading = false
        }
    }

    fun requestExit() {
        when {
            saving || cropProcessing -> return
            cropSourceUri != null -> releaseCropSource()
            nicknameChanged || selectedAvatarUri != null -> {
                keyboard?.hide()
                confirmDiscard = true
            }
            else -> onBack()
        }
    }
    BackHandler(onBack = ::requestExit)
    if (confirmDiscard) {
        AlertDialog(
            onDismissRequest = { confirmDiscard = false },
            title = { Text("放弃本次修改？") },
            text = { Text("头像预览和昵称都将恢复到上次保存的状态。") },
            confirmButton = {
                TextButton(onClick = {
                    confirmDiscard = false
                    deletePendingAvatar(selectedAvatarUri)
                    selectedAvatarUri = null
                    nickname = profile.nickname
                    onBack()
                }) { Text("放弃修改") }
            },
            dismissButton = { TextButton(onClick = { confirmDiscard = false }) { Text("继续编辑") } },
        )
    }

    AccountPrivacyPageScaffold(
        title = "编辑资料",
        onBack = ::requestExit,
        backEnabled = !saving && !cropProcessing,
    ) {
        LazyColumn(
            modifier = Modifier.fillMaxSize(),
            contentPadding = androidx.compose.foundation.layout.PaddingValues(18.dp, 4.dp, 18.dp, 32.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp),
        ) {
            item {
                Column(
                    modifier = Modifier.fillMaxWidth().padding(top = 18.dp, bottom = 6.dp),
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.spacedBy(12.dp),
                ) {
                    Box(Modifier.size(116.dp)) {
                        val portrait = Modifier.size(108.dp).align(Alignment.TopStart).clip(CircleShape)
                            .clickable(enabled = !saving, role = Role.Button, onClickLabel = "更换头像") { showAvatarSheet = true }
                        if (selectedAvatarUri == null) Avatar(profile, portrait.then(avatarModifier))
                        else AvatarPreview(selectedAvatarUri, portrait)
                        Box(
                            Modifier
                                .size(48.dp)
                                .align(Alignment.BottomEnd)
                                .offset(x = 2.dp, y = 2.dp)
                                .background(YuJianColors.ActionPrimary, CircleShape),
                            contentAlignment = Alignment.Center,
                        ) {
                            YuJianIconAction(
                                icon = Icons.Rounded.CameraAlt,
                                contentDescription = "更换头像",
                                onClick = { if (!saving) showAvatarSheet = true },
                                family = YuJianIconActionFamily.UTILITY,
                                tone = YuJianIconActionTone.ON_MEDIA,
                                enabled = !saving,
                            )
                        }
                    }
                    YuJianTextAction(
                        text = "更换头像",
                        onClick = { if (!saving) showAvatarSheet = true },
                        role = YuJianTextActionRole.NORMAL,
                        enabled = !saving,
                    )
                }
            }
            item {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text("账号", color = DeepInk, fontSize = 16.sp, fontWeight = FontWeight.SemiBold)
                    Surface(
                        modifier = Modifier.fillMaxWidth(),
                        shape = RoundedCornerShape(12.dp),
                        color = Color(0xDDE2F7F7),
                        border = BorderStroke(1.dp, Hairline),
                    ) {
                    Row(
                        Modifier.fillMaxWidth().heightIn(min = 72.dp).padding(horizontal = 18.dp, vertical = 14.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Icon(Icons.Rounded.PersonOutline, contentDescription = null, tint = MutedInk)
                        Spacer(Modifier.width(12.dp))
                        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(5.dp)) {
                            Text(profile.username, color = MutedInk, fontSize = 14.sp)
                        }
                        Text("不可修改", color = MutedInk, fontSize = 14.sp)
                    }
                }
                }
            }
            item {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text("昵称", color = DeepInk, fontSize = 16.sp, fontWeight = FontWeight.SemiBold)
                    OutlinedTextField(
                            value = nickname,
                            onValueChange = { nickname = it; nicknameTouched = true; saved = false; error = null },
                            modifier = Modifier.fillMaxWidth().testTag("edit_profile_nickname"),
                            singleLine = true,
                            shape = RoundedCornerShape(16.dp),
                            enabled = !saving,
                            isError = nicknameTouched && !nicknameValidation.isValid,
                            keyboardOptions = KeyboardOptions(imeAction = ImeAction.Done),
                            keyboardActions = KeyboardActions(onDone = { keyboard?.hide(); saveProfile() }),
                            supportingText = {
                                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                                    if (nicknameTouched && !nicknameValidation.isValid) {
                                        Text(nicknameValidation.error.orEmpty(), color = Color(0xFFB24A3A))
                                    } else {
                                        Spacer(Modifier.width(1.dp))
                                    }
                                    Text("${nicknameValidation.codePointCount}/20")
                                }
                            },
                            trailingIcon = {
                                if (nickname.isNotEmpty() && !saving) IconButton(onClick = { nickname = ""; nicknameTouched = true; error = null; saved = false }) {
                                    Icon(Icons.Rounded.Close, contentDescription = "清空昵称")
                                }
                            },
                            leadingIcon = { Icon(Icons.Rounded.PersonOutline, contentDescription = null, tint = MutedInk) },
                    )
                }
            }
            if (selectedAvatarUri != null) {
                item {
                    Text(
                        "头像预览已暂存，点击保存修改后才会上传",
                        color = MutedInk,
                        fontSize = 14.sp,
                        modifier = Modifier.padding(horizontal = 4.dp).semantics { contentDescription = "头像预览已暂存，尚未上传" },
                    )
                }
            }
            if (!error.isNullOrBlank()) item { ErrorMessage(error!!) }
            if (saved) item {
                Text("已保存", color = WaterTeal, fontSize = 14.sp, modifier = Modifier.padding(horizontal = 4.dp).semantics { stateDescription = "已保存" })
            }
            item {
                val primaryLabel = when {
                    saving -> "正在保存"
                    else -> lastOutcome?.retryActionLabel() ?: "保存修改"
                }
                YuJianPrimaryButton(
                    text = primaryLabel,
                    onClick = ::saveProfile,
                    enabled = saveEnabled,
                    loading = saving,
                    modifier = Modifier.fillMaxWidth().testTag("edit_profile_save").semantics { if (saving) stateDescription = "正在保存" },
                )
            }
        }
    }
    if (cropSourceUri != null) {
        AvatarCropScreen(
            bitmap = cropBitmap,
            loading = cropLoading,
            error = cropError,
            processing = cropProcessing,
            onBack = { if (!cropProcessing) releaseCropSource() },
            onReselect = {
                if (!cropProcessing) {
                    releaseCropSource()
                    showAvatarSheet = true
                }
            },
            onUseAvatar = { crop ->
                if (cropProcessing) return@AvatarCropScreen
                val source = cropBitmap ?: return@AvatarCropScreen
                cropProcessing = true
                scope.launch {
                    try {
                        val output = withContext(Dispatchers.IO) { writeAvatarCrop(context, source, crop) }
                        deletePendingAvatar(selectedAvatarUri)
                        selectedAvatarUri = output
                        releaseCropSource()
                        view.performHapticFeedback(HapticFeedbackConstants.CLOCK_TICK)
                    } catch (failure: Throwable) {
                        if (failure is CancellationException) throw failure
                        cropError = (failure as? AvatarImageException)?.message ?: "无法保存这张图片，请重新选择"
                        cropProcessing = false
                    }
                }
            },
        )
    }
    if (showAvatarSheet && cropSourceUri == null) {
        WaterSheet(onDismissRequest = { showAvatarSheet = false }) {
            Column(Modifier.fillMaxWidth().navigationBarsPadding().verticalScroll(rememberScrollState()).padding(20.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text("更换头像", color = DeepInk, fontSize = 19.sp, fontWeight = FontWeight.Bold)
                TextButton(
                    onClick = {
                        showAvatarSheet = false
                        if (ContextCompat.checkSelfPermission(context, Manifest.permission.CAMERA) == PackageManager.PERMISSION_GRANTED) {
                            openCamera()
                        } else cameraPermissionLauncher.launch(Manifest.permission.CAMERA)
                    },
                    modifier = Modifier.fillMaxWidth(),
                ) { Row(verticalAlignment = Alignment.CenterVertically) { Icon(Icons.Rounded.CameraAlt, null); Spacer(Modifier.size(12.dp)); Text("拍照") } }
                TextButton(onClick = {
                    showAvatarSheet = false
                    runCatching {
                        galleryLauncher.launch(PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly))
                    }.onFailure { error = "暂时无法打开相册，请重试" }
                }, modifier = Modifier.fillMaxWidth()) {
                    Row(verticalAlignment = Alignment.CenterVertically) { Icon(Icons.Rounded.PhotoLibrary, null); Spacer(Modifier.size(12.dp)); Text("从相册选择") }
                }
                TextButton(onClick = { showAvatarSheet = false }, modifier = Modifier.fillMaxWidth()) { Text("取消") }
            }
        }
    }
}

@Composable
private fun AvatarPreview(uri: Uri?, modifier: Modifier) {
    val context = LocalContext.current
    var bitmap by remember(uri) { mutableStateOf<Bitmap?>(null) }
    LaunchedEffect(uri) {
        bitmap = withContext(Dispatchers.IO) {
            uri?.let { selected ->
                runCatching { context.contentResolver.openInputStream(selected)?.use { input -> BitmapFactory.decodeStream(input) } }.getOrNull()
            }
        }
    }
    if (bitmap != null) Image(
        bitmap = bitmap!!.asImageBitmap(),
        contentDescription = "头像预览",
        modifier = modifier.semantics { contentDescription = "头像预览" },
        contentScale = ContentScale.Crop,
    )
    else Box(modifier = modifier.background(SoftWater, CircleShape), contentAlignment = Alignment.Center) { Text("预览", color = WaterTeal, fontSize = 14.sp) }
}

@Composable
fun AccountLoginScreen(
    profile: UserSession,
    onChangePassword: () -> Unit,
    onDataPrivacy: () -> Unit,
    onLogout: () -> Unit,
    onBack: () -> Unit,
) {
    var confirmExit by remember(profile.userId) { mutableStateOf(false) }
    if (confirmExit) {
        AlertDialog(
            onDismissRequest = { confirmExit = false },
            title = { Text("退出当前账号？") },
            text = { Text("下次查看账号中的鱼获时需要重新登录；本机游客记录会继续保留。") },
            dismissButton = { TextButton(onClick = { confirmExit = false }) { Text("取消") } },
            confirmButton = {
                TextButton(onClick = {
                    if (confirmExit) {
                        confirmExit = false
                        onLogout()
                    }
                }) { Text("退出账号", color = Color(0xFFB24A3A)) }
            },
        )
    }
    AccountPrivacyPageScaffold(title = "账号与安全", onBack = onBack) {
        LazyColumn(
            modifier = Modifier.fillMaxSize(),
            contentPadding = androidx.compose.foundation.layout.PaddingValues(18.dp, 4.dp, 18.dp, 32.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp),
        ) {
            item {
                Column(
                    Modifier.fillMaxWidth().padding(vertical = 32.dp),
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    P1BadgeHalfIcon(
                        half = P1BadgeHalf.SECURITY_SHIELD,
                        contentDescription = "账号安全徽章",
                        size = 92.dp,
                    )
                    Text(profile.username, color = DeepInk, fontSize = 22.sp, fontWeight = FontWeight.SemiBold)
                    Text("当前账号", color = MutedInk, fontSize = 14.sp)
                }
            }
            item {
                SettingsCard {
                    SettingsRow("修改密码", leading = Icons.Rounded.Security, onClick = onChangePassword)
                    HairlineDivider()
                    SettingsRow("数据与隐私", leading = Icons.Rounded.Visibility, onClick = onDataPrivacy)
                }
            }
            item {
                TextButton(
                    onClick = { confirmExit = true },
                    modifier = Modifier.fillMaxWidth().heightIn(min = 54.dp)
                        .background(Color(0xDDE2F7F7), RoundedCornerShape(24.dp)),
                ) {
                    Icon(Icons.Rounded.Logout, contentDescription = null, tint = Color(0xFFB24A3A))
                    Spacer(Modifier.size(8.dp))
                    Text("退出当前账号", color = Color(0xFFB24A3A))
                }
            }
        }
    }
}

fun validateChangePassword(current: String, newPassword: String, confirmation: String): String? = when {
    current.isBlank() -> "请输入当前密码"
    newPassword.length < 6 -> "新密码至少 6 位"
    newPassword.length > 72 -> "新密码不能超过 72 位"
    newPassword != confirmation -> "两次新密码不一致"
    current == newPassword -> "新密码不能与当前密码相同"
    else -> null
}

@Composable
fun ChangePasswordScreen(
    authRepository: AuthRepository,
    accessToken: String,
    onAuthenticationExpired: () -> Unit,
    onBack: () -> Unit,
) {
    val scope = rememberCoroutineScope()
    val view = LocalView.current
    var current by remember(accessToken) { mutableStateOf("") }
    var newPassword by remember(accessToken) { mutableStateOf("") }
    var confirmation by remember(accessToken) { mutableStateOf("") }
    var currentVisible by remember { mutableStateOf(false) }
    var newVisible by remember { mutableStateOf(false) }
    var confirmationVisible by remember { mutableStateOf(false) }
    var saving by remember { mutableStateOf(false) }
    var message by remember { mutableStateOf<String?>(null) }
    var error by remember { mutableStateOf<String?>(null) }
    LifecycleResumeEffect(accessToken) {
        onPauseOrDispose {
            currentVisible = false
            newVisible = false
            confirmationVisible = false
        }
    }
    BackHandler(enabled = saving) {}
    AccountPrivacyPageScaffold(title = "修改密码", onBack = onBack, backEnabled = !saving) {
        LazyColumn(
            modifier = Modifier.fillMaxSize(),
            contentPadding = androidx.compose.foundation.layout.PaddingValues(18.dp, 4.dp, 18.dp, 32.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp),
        ) {
            item {
                SettingsCard {
                    Column(Modifier.padding(18.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                        PasswordField("当前密码", "change_password_current", current, currentVisible, ImeAction.Next, enabled = !saving, onVisibleChange = { currentVisible = it }) { current = it; error = null; message = null }
                        PasswordField("新密码", "change_password_new", newPassword, newVisible, ImeAction.Next, enabled = !saving, onVisibleChange = { newVisible = it }) { newPassword = it; error = null; message = null }
                        PasswordField("确认新密码", "change_password_confirmation", confirmation, confirmationVisible, ImeAction.Done, enabled = !saving, onVisibleChange = { confirmationVisible = it }) { confirmation = it; error = null; message = null }
                        Text("新密码至少 6 位", color = MutedInk, fontSize = 14.sp)
                    }
                }
            }
            if (!error.isNullOrBlank()) item { ErrorMessage(error!!) }
            if (!message.isNullOrBlank()) item { Text(message!!, color = WaterTeal, fontSize = 14.sp) }
            item {
                val validation = validateChangePassword(current, newPassword, confirmation)
                if (confirmation.isNotEmpty() && validation != null && !saving) ErrorMessage(validation)
                YuJianPrimaryButton(
                    text = if (saving) "正在保存" else "保存",
                    onClick = {
                        if (saving || validation != null) return@YuJianPrimaryButton
                        saving = true
                        scope.launch {
                            error = null
                            try {
                                authRepository.changePassword(accessToken, current, newPassword)
                                view.performHapticFeedback(HapticFeedbackConstants.CLOCK_TICK)
                                message = "密码已修改"
                                current = ""
                                newPassword = ""
                                confirmation = ""
                                currentVisible = false
                                newVisible = false
                                confirmationVisible = false
                                scope.launch { delay(1_700); message = null }
                            } catch (failure: Throwable) {
                                if (failure is CancellationException) throw failure
                                val status = (failure as? ApiException)?.statusCode
                                if (status == 401) onAuthenticationExpired()
                                error = when (status) {
                                    403 -> "当前密码错误"
                                    401 -> "登录状态已失效，请重新登录"
                                    400, 422 -> "新密码不符合要求"
                                    else -> failure.userMessage("修改密码失败，请重试")
                                }
                            } finally {
                                saving = false
                            }
                        }
                    },
                    enabled = validation == null && !saving,
                    loading = saving,
                    modifier = Modifier.fillMaxWidth(),
                )
            }
        }
    }
}

@Composable
private fun PasswordField(
    label: String,
    testTag: String,
    value: String,
    visible: Boolean,
    imeAction: ImeAction,
    enabled: Boolean,
    onVisibleChange: (Boolean) -> Unit,
    onValueChange: (String) -> Unit,
) {
    OutlinedTextField(
        value = value,
        onValueChange = onValueChange,
        modifier = Modifier.fillMaxWidth().testTag(testTag),
        enabled = enabled,
        shape = RoundedCornerShape(16.dp),
        singleLine = true,
        label = { Text(label) },
        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Password, imeAction = imeAction),
        visualTransformation = if (visible) VisualTransformation.None else PasswordVisualTransformation(),
        trailingIcon = {
            IconButton(enabled = enabled, onClick = { onVisibleChange(!visible) }) {
                Icon(
                    imageVector = if (visible) Icons.Rounded.VisibilityOff else Icons.Rounded.Visibility,
                    contentDescription = if (visible) "隐藏$label" else "显示$label",
                )
            }
        },
    )
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun DataPrivacyScreen(
    authRepository: AuthRepository,
    accessToken: String,
    onAuthenticationExpired: () -> Unit,
    onPrivacyPolicy: () -> Unit,
    onComingSoon: (ComingSoonKind) -> Unit,
    onManualWithdrawal: () -> Unit = {},
    onBack: () -> Unit,
) {
    val context = LocalContext.current
    val view = LocalView.current
    val scope = rememberCoroutineScope()
    var settings by remember(accessToken) { mutableStateOf<com.yujian.ai.auth.AiModelImprovementSettings?>(null) }
    var loading by remember(accessToken) { mutableStateOf(true) }
    var saving by remember(accessToken) { mutableStateOf(false) }
    var readStatusCode by remember(accessToken) { mutableStateOf<Int?>(null) }
    var error by remember(accessToken) { mutableStateOf<String?>(null) }
    var saveError by remember(accessToken) { mutableStateOf<String?>(null) }
    var consentSheet by remember(accessToken) { mutableStateOf<Boolean?>(null) }
    var locationInfo by remember(accessToken) { mutableStateOf(false) }
    var reload by remember(accessToken) { mutableStateOf(0) }
    LaunchedEffect(accessToken, reload) {
        loading = true
        error = null
        readStatusCode = null
        runCatching { authRepository.getPrivacySettings(accessToken) }
            .onSuccess {
                settings = it
                readStatusCode = null
            }
            .onFailure {
                if (it is CancellationException) throw it
                val status = (it as? ApiException)?.statusCode
                readStatusCode = status
                if (status == 401) onAuthenticationExpired()
                error = when (status) {
                    401 -> "登录状态已失效，请重新登录"
                    404, 501 -> "当前服务暂未开放隐私授权设置"
                    else -> it.userMessage("隐私设置加载失败，请重试")
                }
            }
        loading = false
    }
    val busy = loading || saving
    var locationLabel by remember(context) { mutableStateOf(locationPermissionLabel(context)) }
    LifecycleResumeEffect(context) {
        locationLabel = locationPermissionLabel(context)
        onPauseOrDispose {}
    }
    AccountPrivacyPageScaffold(title = "数据与隐私", onBack = onBack, backEnabled = !busy) {
        LazyColumn(
            modifier = Modifier.fillMaxSize(),
            contentPadding = androidx.compose.foundation.layout.PaddingValues(18.dp, 4.dp, 18.dp, 32.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            item {
                Column(
                    Modifier.fillMaxWidth().padding(top = 12.dp, bottom = 4.dp),
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.spacedBy(6.dp),
                ) {
                    P1BadgeHalfIcon(
                        half = P1BadgeHalf.PRIVACY_DROP,
                        contentDescription = "数据与隐私徽章",
                        size = 86.dp,
                    )
                    Text("数据使用由你掌控", color = P1Colors.InkSecondary, fontSize = 14.sp)
                }
            }
            item { Text("数据使用", color = MutedInk, fontSize = 14.sp, modifier = Modifier.padding(horizontal = 4.dp)) }
            item {
                SettingsCard {
                    SettingsRow(
                        "AI 模型改进",
                        subtitle = when {
                            loading && settings == null -> "读取中…"
                            saving -> "正在保存…"
                            settings == null && readStatusCode == 401 -> "登录状态已失效"
                            settings == null && (readStatusCode == 404 || readStatusCode == 501) -> "当前服务暂不可用"
                            settings == null -> "读取失败，请重试"
                            settings?.enabled == true -> "已开启"
                            else -> "已关闭"
                        },
                        onClick = if (!busy && settings != null) ({ saveError = null; consentSheet = settings?.enabled != true }) else null,
                        trailing = {
                            Switch(
                                checked = settings?.enabled == true,
                                onCheckedChange = { if (!busy && settings != null) { saveError = null; consentSheet = it } },
                                enabled = !busy && settings != null,
                            )
                        },
                    )
                    Text(
                        "由你决定是否允许使用纠错时的鱼体图片和鱼种信息。",
                        color = MutedInk, fontSize = 14.sp,
                        modifier = Modifier.padding(start = 18.dp, end = 18.dp, bottom = 16.dp),
                    )
                }
            }
            item { Text("位置与数据", color = MutedInk, fontSize = 14.sp, modifier = Modifier.padding(horizontal = 4.dp)) }
            item {
                SettingsCard {
                    SettingsRow(
                        "位置权限",
                        subtitle = locationLabel,
                        onClick = { locationInfo = true },
                        trailing = { Icon(Icons.Rounded.LocationOn, contentDescription = null, tint = MutedInk) },
                    )
                    HairlineDivider()
                    SettingsRow("导出我的数据", subtitle = "即将推出", onClick = { onComingSoon(ComingSoonKind.EXPORT_DATA) })
                }
            }
            item { Text("账号数据", color = MutedInk, fontSize = 14.sp, modifier = Modifier.padding(horizontal = 4.dp)) }
            item {
                SettingsCard {
                    SettingsRow("注销账号", subtitle = "即将推出", onClick = { onComingSoon(ComingSoonKind.DELETE_ACCOUNT) })
                }
            }
            item {
                SettingsCard { SettingsRow("查看《隐私政策》", onClick = onPrivacyPolicy) }
            }
            if (!error.isNullOrBlank() && consentSheet == null) item {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    ErrorMessage(error!!)
                    if (settings == null && readStatusCode != 401 && readStatusCode != 404 && readStatusCode != 501) {
                        TextButton(onClick = { if (!busy) reload++ }, enabled = !busy) {
                            Text(if (loading) "正在重试…" else "重试读取隐私设置", color = YuJianColors.ActionPrimary)
                        }
                    }
                }
            }
        }
    }
    if (consentSheet != null) {
        val enabling = consentSheet == true
        WaterSheet(busy = saving, onDismissRequest = { if (!saving) { saveError = null; consentSheet = null } }) {
            Column(Modifier.fillMaxWidth().navigationBarsPadding().verticalScroll(rememberScrollState()).padding(22.dp), verticalArrangement = Arrangement.spacedBy(14.dp)) {
                Text(if (enabling) "帮助改善鱼种识别" else "关闭模型改进？", color = DeepInk, fontSize = 20.sp, fontWeight = FontWeight.Bold)
                Text(
                    if (enabling) "仅会使用照片中框选出的鱼体部分和你确认的鱼种，用于训练和改进鱼种识别模型。"
                    else "关闭后，新的纠错鱼体和你确认的鱼种将不再用于训练鱼种识别模型。\n\n不会影响：\n拍照识鱼\n保存鱼获\n修改识别结果",
                    color = MutedInk,
                    fontSize = 14.sp,
                )
                saveError?.let { ErrorMessage(it) }
                YuJianPrimaryButton(
                    text = if (saving) "正在保存" else if (saveError != null) "重试保存" else if (enabling) "允许用于模型改进" else "关闭",
                    onClick = {
                        if (settings != null && !saving) {
                            saving = true
                            saveError = null
                            scope.launch {
                                try {
                                    val confirmed = authRepository.setAiModelImprovementConsent(accessToken, enabling, "settings")
                                    check(confirmed.enabled == enabling)
                                    settings = confirmed
                                    view.performHapticFeedback(HapticFeedbackConstants.CLOCK_TICK)
                                    if (!enabling) onManualWithdrawal()
                                    consentSheet = null
                                    saveError = null
                                } catch (failure: Throwable) {
                                    if (failure is CancellationException) throw failure
                                    val status = (failure as? ApiException)?.statusCode
                                    if (status == 401) onAuthenticationExpired()
                                    saveError = when (status) {
                                        401 -> "登录状态已失效，请重新登录"
                                        404, 501 -> "当前服务暂不支持修改此设置"
                                        else -> failure.userMessage("隐私设置保存失败，请重试")
                                    }
                                } finally {
                                    saving = false
                                }
                            }
                        }
                    },
                    modifier = Modifier.fillMaxWidth(),
                    enabled = settings != null && !saving,
                    loading = saving,
                )
                TextButton(onClick = { if (!saving) { saveError = null; consentSheet = null } }, modifier = Modifier.fillMaxWidth(), enabled = !saving) {
                    Text(if (enabling) "暂不开启" else "保持开启", color = WaterTeal)
                }
            }
        }
    }
    if (locationInfo) {
        AlertDialog(
            onDismissRequest = { locationInfo = false },
            title = { Text("位置权限") },
            text = { Text("只有当你主动选择“使用当前位置”时，渔见才会获取你的位置，用于为当前鱼获添加地点。\n\n拒绝不会影响拍照识鱼和保存鱼获。\n\n当前状态：$locationLabel") },
            confirmButton = {
                TextButton(onClick = {
                    val intent = android.content.Intent(
                        android.provider.Settings.ACTION_APPLICATION_DETAILS_SETTINGS,
                        Uri.fromParts("package", context.packageName, null),
                    )
                    locationInfo = false
                    runCatching { context.startActivity(intent) }
                        .onFailure { error = "无法打开设置，请从系统设置查看位置权限" }
                }) { Text("打开设置") }
            },
            dismissButton = { TextButton(onClick = { locationInfo = false }) { Text("知道了") } },
        )
    }
}

fun locationPermissionLabel(context: Context): String {
    val fine = ContextCompat.checkSelfPermission(context, Manifest.permission.ACCESS_FINE_LOCATION) == PackageManager.PERMISSION_GRANTED
    val coarse = ContextCompat.checkSelfPermission(context, Manifest.permission.ACCESS_COARSE_LOCATION) == PackageManager.PERMISSION_GRANTED
    if (fine || coarse) return "使用期间"
    val asked = context.getSharedPreferences("yujian_location_permission", Context.MODE_PRIVATE).getBoolean("asked", false)
    return if (asked) "已拒绝" else "未授权"
}

@Composable
fun AboutYujianScreen(onUserAgreement: () -> Unit, onPrivacyPolicy: () -> Unit, onBack: () -> Unit) {
    val context = LocalContext.current
    val version = remember {
        runCatching { context.packageManager.getPackageInfo(context.packageName, 0).versionName.orEmpty() }.getOrDefault("")
    }
    AccountPrivacyPageScaffold(title = "关于渔见", onBack = onBack) {
        LazyColumn(
            modifier = Modifier.fillMaxSize(),
            contentPadding = androidx.compose.foundation.layout.PaddingValues(18.dp, 4.dp, 18.dp, 32.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp),
        ) {
            item {
                Surface(shape = RoundedCornerShape(26.dp), color = CardWhite, tonalElevation = 1.dp) {
                    Column(Modifier.fillMaxWidth().padding(24.dp), horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(6.dp)) {
                        Text("渔见", color = DeepInk, fontSize = 28.sp, fontWeight = FontWeight.Bold)
                        Text("拍照收藏每次渔获", color = MutedInk, fontSize = 14.sp)
                        Text("Version $version", color = MutedInk, fontSize = 14.sp, modifier = Modifier.padding(top = 8.dp))
                    }
                }
            }
            item {
                SettingsCard {
                    SettingsRow("用户协议", onClick = onUserAgreement)
                    HairlineDivider()
                    SettingsRow("隐私政策", onClick = onPrivacyPolicy)
                }
            }
        }
    }
}

const val LEGAL_COPY_REVIEW_REQUIRED = "LEGAL COPY REVIEW REQUIRED"

@Composable
fun LegalDocumentScreen(
    title: String,
    isPrivacyPolicy: Boolean,
    onBack: () -> Unit,
    initialTab: LegalTab = if (isPrivacyPolicy) LegalTab.PRIVACY else LegalTab.TERMS,
) {
    var selectedTab by remember(initialTab) { mutableStateOf(initialTab) }
    val termsScroll = rememberLazyListState()
    val privacyScroll = rememberLazyListState()
    val rightsScroll = rememberLazyListState()
    val activeDoc = LegalDocumentCatalog.documentFor(selectedTab)
    val activeListState = when (selectedTab) {
        LegalTab.TERMS -> termsScroll
        LegalTab.PRIVACY -> privacyScroll
        LegalTab.RIGHTS -> rightsScroll
    }
    AccountPrivacyPageScaffold(title = activeDoc.title, onBack = onBack) {
        Column(Modifier.fillMaxSize()) {
            ScrollableTabRow(
                selectedTabIndex = LegalTab.entries.indexOf(selectedTab),
                containerColor = Color.Transparent,
                contentColor = P1Colors.ActionTeal,
                edgePadding = 16.dp,
            ) {
                LegalTab.entries.forEach { tab ->
                    Tab(
                        selected = tab == selectedTab,
                        onClick = { selectedTab = tab },
                        text = {
                            Text(
                                text = tab.label,
                                color = if (tab == selectedTab) P1Colors.ActionTeal else P1Colors.InkSecondary,
                                fontWeight = if (tab == selectedTab) FontWeight.SemiBold else FontWeight.Normal,
                            )
                        },
                        modifier = Modifier.heightIn(min = 48.dp).testTag("legal_tab_${tab.name.lowercase()}"),
                    )
                }
            }
            LazyColumn(
                state = activeListState,
                modifier = Modifier.fillMaxSize().testTag("legal_document_list"),
                contentPadding = androidx.compose.foundation.layout.PaddingValues(18.dp, 12.dp, 18.dp, 32.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                item(key = "notice_${selectedTab.name}") {
                    Surface(
                        shape = RoundedCornerShape(18.dp),
                        color = P1Colors.GlassCardFill,
                        tonalElevation = 0.dp,
                    ) {
                        Text(
                            text = activeDoc.notice,
                            color = P1Colors.InkSecondary,
                            fontSize = 13.sp,
                            lineHeight = 20.sp,
                            modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 12.dp),
                        )
                    }
                }
                item(key = "body_${selectedTab.name}") {
                    Surface(shape = RoundedCornerShape(22.dp), color = P1Colors.GlassCardFillStrong, tonalElevation = 0.dp) {
                        Column(
                            modifier = Modifier.fillMaxWidth().padding(20.dp),
                            verticalArrangement = Arrangement.spacedBy(14.dp),
                        ) {
                            activeDoc.paragraphs.forEach { paragraph ->
                                Text(
                                    text = paragraph,
                                    color = P1Colors.InkPrimary,
                                    fontSize = 15.sp,
                                    lineHeight = 25.sp,
                                )
                            }
                        }
                    }
                }
            }
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ComingSoonSheet(kind: ComingSoonKind, onDismiss: () -> Unit) {
    val body = when (kind) {
        ComingSoonKind.FORGOT_PASSWORD -> "找回密码功能正在完善中。"
        ComingSoonKind.EXPORT_DATA -> "数据导出功能将在后续版本开放，敬请期待。"
        ComingSoonKind.DELETE_ACCOUNT -> "账号注销功能将在后续版本开放，敬请期待。"
    }
    WaterSheet(onDismissRequest = onDismiss) {
        Column(Modifier.fillMaxWidth().navigationBarsPadding().verticalScroll(rememberScrollState()).padding(22.dp), verticalArrangement = Arrangement.spacedBy(14.dp)) {
            Text(
                if (kind == ComingSoonKind.FORGOT_PASSWORD) "忘记密码" else "功能正在准备中",
                color = DeepInk,
                fontSize = 20.sp,
                fontWeight = FontWeight.Bold,
            )
            Text(body, color = MutedInk, fontSize = 14.sp)
            YuJianPrimaryButton(text = "知道了", onClick = onDismiss)
            Spacer(Modifier.height(8.dp))
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun CorrectionConsentPromptSheet(
    onEnable: () -> Unit,
    onDismiss: () -> Unit,
    loading: Boolean = false,
    error: String? = null,
) {
    WaterSheet(busy = loading, onDismissRequest = { if (!loading) onDismiss() }) {
        Column(Modifier.fillMaxWidth().navigationBarsPadding().verticalScroll(rememberScrollState()).padding(22.dp), verticalArrangement = Arrangement.spacedBy(14.dp)) {
            Text("帮助改善鱼种识别", color = DeepInk, fontSize = 20.sp, fontWeight = FontWeight.Bold)
            Text("仅会使用照片中框选出的鱼体部分和你确认的鱼种，用于训练和改进鱼种识别模型。", color = MutedInk, fontSize = 14.sp)
            error?.let { ErrorMessage(it) }
            YuJianPrimaryButton(
                text = if (loading) "正在保存" else if (error == null) "允许用于模型改进" else "重试授权",
                onClick = onEnable,
                loading = loading,
                enabled = !loading,
            )
            YuJianTextAction(text = "暂不开启", enabled = !loading, onClick = onDismiss, modifier = Modifier.fillMaxWidth())
            Spacer(Modifier.height(8.dp))
        }
    }
}

@Composable
private fun ErrorMessage(message: String) {
    Text(message, color = Color(0xFFB24A3A), fontSize = 14.sp, modifier = Modifier.fillMaxWidth().background(SoftWater, RoundedCornerShape(12.dp)).padding(12.dp))
}

private fun Throwable.userMessage(fallback: String): String = when (this) {
    is ApiException -> message ?: fallback
    else -> message?.takeIf(String::isNotBlank) ?: fallback
}
