package com.yujian.ai.ui.screens

import com.yujian.ai.ui.feedback.*
import com.yujian.ai.ui.p1.visualCopy
import android.Manifest
import android.content.Context
import android.content.pm.PackageManager
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.net.Uri
import android.view.HapticFeedbackConstants
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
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
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.CameraAlt
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.PhotoLibrary
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.ScrollableTabRow
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
import androidx.compose.material3.Tab
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.content.ContextCompat
import androidx.lifecycle.compose.LifecycleResumeEffect
import com.yujian.ai.R
import com.yujian.ai.auth.AccountProfile
import com.yujian.ai.auth.ApiException
import com.yujian.ai.auth.AuthRepository
import com.yujian.ai.catches.CatchStatistics
import com.yujian.ai.media.RecognitionImageStore
import com.yujian.ai.privacy.LocationAutoFillMode
import com.yujian.ai.privacy.LocationPermissionInspector
import com.yujian.ai.privacy.LocationPermissionStatus
import com.yujian.ai.privacy.OwnerLocationPreferences
import com.yujian.ai.session.UserSession
import com.yujian.ai.visualdiagnostics.findActivity
import com.yujian.ai.ui.components.RemoteImage
import com.yujian.ai.ui.designsystem.components.WaterSheet
import com.yujian.ai.ui.designsystem.components.YuJianPrimaryButton
import com.yujian.ai.ui.designsystem.components.YuJianTextAction
import com.yujian.ai.ui.p1.CatchSyncStatus
import com.yujian.ai.ui.p1.CatchSyncSummary
import com.yujian.ai.ui.p1.LegalDocumentCatalog
import com.yujian.ai.ui.p1.LegalTab
import com.yujian.ai.ui.p1.P1Colors
import com.yujian.ai.ui.p1.PrivacyToggleState
import com.yujian.ai.ui.p1.ProfileSaveOutcome
import com.yujian.ai.ui.p1.R3Brushes
import com.yujian.ai.ui.p1.R3DefaultPicture
import com.yujian.ai.ui.p1.R3Pearl
import com.yujian.ai.ui.p1.R3Portrait
import com.yujian.ai.ui.p1.R3PrimaryButton
import com.yujian.ai.ui.p1.R3Reflection
import com.yujian.ai.ui.p1.R3TopBar
import com.yujian.ai.ui.p1.R3WaterHeader
import com.yujian.ai.ui.p1.isValidRegisterPassword
import com.yujian.ai.ui.p1.r3SettingsGroup
import com.yujian.ai.ui.p1.resolvePrivacyToggleState
import com.yujian.ai.ui.p1.showsInteractiveSwitch
import com.yujian.ai.ui.theme.DeepInk
import com.yujian.ai.ui.theme.MutedInk
import com.yujian.ai.ui.theme.SoftWater
import com.yujian.ai.ui.theme.WaterTeal
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File

private const val PREFS_LOCATION = OwnerLocationPreferences.PREFERENCES_NAME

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
    headerCenterY: Dp? = null,
    content: @Composable () -> Unit,
) {
    Box(Modifier.fillMaxSize()) {
        R3WaterHeader(centerY = headerCenterY)
        if (whiteContentTransition) {
            Box(
                Modifier
                    .fillMaxSize()
                    .background(
                        Brush.verticalGradient(
                            0f to Color.Transparent,
                            0.40f to Color.White.copy(alpha = 0.10f),
                            0.76f to Color.White.copy(alpha = 0.78f),
                            1f to Color.White,
                        ),
                    ),
            )
        }
        Column(
            Modifier
                .fillMaxSize()
                .navigationBarsPadding(),
        ) {
            R3TopBar(
                title = title,
                onBack = onBack,
                backEnabled = backEnabled,
            )
            Box(
                Modifier
                    .weight(1f)
                    .fillMaxWidth()
                    .imePadding(),
            ) {
                content()
            }
        }
    }
}

@Composable
private fun R3UserAvatarContent(
    profile: UserSession,
    resolveImageUrl: (String?) -> String?,
    modifier: Modifier = Modifier,
) {
    val resolvedUrl = remember(profile.userId, profile.avatarUrl) {
        resolveImageUrl(profile.avatarUrl)?.takeIf(String::isNotBlank)
    }
    if (resolvedUrl == null) {
        R3DefaultPicture(modifier = modifier)
    } else {
        RemoteImage(
            url = resolvedUrl,
            authToken = profile.accessToken,
            cacheIdentity = "avatar:${profile.userId}:${profile.profileVersion}",
            contentDescription = "用户头像",
            modifier = modifier.fillMaxSize(),
            contentScale = ContentScale.Crop,
            placeholder = { R3DefaultPicture() },
        )
    }
}

@Composable
private fun SettingsCard(content: @Composable () -> Unit) {
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .r3SettingsGroup(corner = 25.dp),
    ) {
        content()
    }
}

@Composable
private fun SettingsRow(
    title: String,
    subtitle: String? = null,
    iconRes: Int? = null,
    onClick: (() -> Unit)? = null,
    trailing: (@Composable () -> Unit)? = {
        Image(
            painter = painterResource(R.drawable.p1_ic_next),
            contentDescription = null,
            modifier = Modifier.size(16.dp),
        )
    },
    testTag: String? = null,
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .heightIn(min = 64.dp)
            .then(if (onClick != null) Modifier.clickable(role = Role.Button, onClick = onClick) else Modifier)
            .then(if (testTag != null) Modifier.testTag(testTag) else Modifier)
            .padding(horizontal = 16.dp, vertical = 12.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        if (iconRes != null) {
            R3Pearl(iconRes = iconRes)
            Spacer(Modifier.width(12.dp))
        }
        Column(
            modifier = Modifier.weight(1f),
            verticalArrangement = Arrangement.spacedBy(3.dp),
        ) {
            Text(
                text = title,
                color = P1Colors.InkPrimary,
                fontSize = 16.2.sp,
                fontWeight = FontWeight.Medium,
            )
            if (!subtitle.isNullOrBlank()) {
                Text(
                    text = subtitle,
                    color = P1Colors.InkSecondary,
                    fontSize = 13.sp,
                    lineHeight = 18.sp,
                )
            }
        }
        trailing?.invoke()
    }
}

/** A03 / A15 Mine & Settings screen (Account R3). */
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
    resolveImageUrl: (String?) -> String? = { it },
    syncSummary: CatchSyncSummary? = null,
    onRetryUnconfirmed: (() -> Unit)? = null,
) {
    AccountPrivacyPageScaffold(
        title = "我的设置",
        headerCenterY = 157.dp,
        onBack = onBack,
    ) {
        LazyColumn(
            modifier = Modifier
                .fillMaxSize()
                .testTag("account_mine_screen"),
            contentPadding = PaddingValues(start = 19.dp, end = 19.dp, top = 8.dp, bottom = 32.dp),
            verticalArrangement = Arrangement.spacedBy(16.dp),
        ) {
            item(key = "identity-card") {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(top = 8.dp, bottom = 6.dp),
                    horizontalAlignment = Alignment.CenterHorizontally,
                ) {
                    Box(contentAlignment = Alignment.BottomCenter) {
                        R3Reflection(
                            factor = 0.94f,
                            modifier = Modifier.offset(y = 14.dp),
                        )
                        Box(
                            contentAlignment = Alignment.Center,
                            modifier = Modifier
                                .clip(CircleShape)
                                .clickable(
                                    role = Role.Button,
                                    onClickLabel = "编辑个人资料",
                                    onClick = onEditProfile,
                                )
                                .testTag("mine_avatar_button"),
                        ) {
                            R3Portrait(
                                radius = 51.dp,
                                modifier = avatarModifier,
                            ) {
                                R3UserAvatarContent(
                                    profile = profile,
                                    resolveImageUrl = resolveImageUrl,
                                )
                            }
                        }
                    }
                    Spacer(Modifier.height(14.dp))
                    Text(
                        text = profile.nickname.ifBlank { profile.username },
                        color = P1Colors.InkPrimary,
                        fontSize = 22.sp,
                        fontWeight = FontWeight.SemiBold,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                    val identity = profile.username.takeIf {
                        it.isNotBlank() && it != profile.nickname.ifBlank { profile.username }
                    }
                    if (identity != null) {
                        Text(
                            text = identity,
                            color = P1Colors.InkSecondary,
                            fontSize = 13.5.sp,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                            modifier = Modifier.padding(top = 3.dp),
                        )
                    }
                }
            }

            item(key = "fishing-summary") {
                SettingsCard {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(vertical = 18.dp),
                        horizontalArrangement = Arrangement.SpaceEvenly,
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        MyStat(
                            value = statistics.speciesCount.toString(),
                            label = "鱼种",
                            actionDescription = "查看鱼种图鉴",
                            onClick = onOpenFishGuide,
                            modifier = Modifier.weight(1f),
                        )
                        StatDivider()
                        MyStat(
                            value = statistics.totalCatches.toString(),
                            label = "鱼获",
                            actionDescription = "查看我的鱼获",
                            onClick = onOpenMyCatches,
                            modifier = Modifier.weight(1f),
                        )
                        StatDivider()
                        MyStat(
                            value = recordDays.toString(),
                            label = "记录天数",
                            actionDescription = "查看记录日历",
                            onClick = onOpenRecordCalendar,
                            modifier = Modifier.weight(1f),
                        )
                    }
                    HairlineDivider(horizontalPadding = 18.dp)
                    val resolvedSummary = syncSummary ?: CatchSyncSummary(
                        status = CatchSyncStatus.SIGNED_IN_UNVERIFIED,
                    )
                    val statusIconRes = when (resolvedSummary.status) {
                        CatchSyncStatus.ALL_CONFIRMED -> R.drawable.p1_ic_cloudok
                        CatchSyncStatus.SYNCING -> R.drawable.p1_ic_queue
                        CatchSyncStatus.PARTIAL_RETRY -> R.drawable.p1_ic_retry
                        CatchSyncStatus.GUEST_LOCAL,
                        CatchSyncStatus.SIGNED_IN_UNVERIFIED,
                        CatchSyncStatus.UNAVAILABLE -> R.drawable.p1_ic_cloud
                    }
                    val statusColor = when (resolvedSummary.status) {
                        CatchSyncStatus.PARTIAL_RETRY,
                        CatchSyncStatus.UNAVAILABLE -> P1Colors.WarningCoral
                        CatchSyncStatus.ALL_CONFIRMED -> P1Colors.ActionTeal
                        else -> P1Colors.InkSecondary
                    }
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .heightIn(min = 50.dp)
                            .then(
                                if (resolvedSummary.canRetry && onRetryUnconfirmed != null) {
                                    Modifier.clickable(role = Role.Button, onClick = onRetryUnconfirmed)
                                } else {
                                    Modifier
                                },
                            )
                            .padding(horizontal = 18.dp, vertical = 10.dp)
                            .testTag("mine_sync_status_row"),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.Center,
                    ) {
                        Image(
                            painter = painterResource(statusIconRes),
                            contentDescription = null,
                            modifier = Modifier.size(16.dp),
                        )
                        Spacer(Modifier.width(7.dp))
                        Text(
                            text = resolvedSummary.label(),
                            color = statusColor,
                            fontSize = 13.sp,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                            modifier = Modifier.weight(1f, fill = false),
                        )
                        if (resolvedSummary.canRetry && onRetryUnconfirmed != null) {
                            Spacer(Modifier.width(8.dp))
                            Text(
                                text = "重试",
                                color = P1Colors.ActionTeal,
                                fontSize = 13.sp,
                                fontWeight = FontWeight.SemiBold,
                            )
                        }
                    }
                }
            }

            item(key = "settings") {
                SettingsCard {
                    SettingsRow(
                        title = "编辑个人资料",
                        iconRes = R.drawable.p1_ic_personedit,
                        onClick = onEditProfile,
                        testTag = "mine_row_edit_profile",
                    )
                    SettingsHairline()
                    SettingsRow(
                        title = "账号与安全",
                        iconRes = R.drawable.p1_ic_shield,
                        onClick = onAccountSecurity,
                        testTag = "mine_row_security",
                    )
                    SettingsHairline()
                    SettingsRow(
                        title = "数据与隐私",
                        iconRes = R.drawable.p1_ic_water,
                        onClick = onDataPrivacy,
                        testTag = "mine_row_privacy",
                    )
                    SettingsHairline()
                    SettingsRow(
                        title = "关于渔见",
                        iconRes = R.drawable.p1_ic_info,
                        onClick = onAbout,
                        testTag = "mine_row_about",
                    )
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
            .heightIn(min = 52.dp)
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
        verticalArrangement = Arrangement.spacedBy(3.dp),
    ) {
        Text(value, color = P1Colors.InkPrimary, fontSize = 24.sp, fontWeight = FontWeight.Bold)
        Text(label, color = P1Colors.InkSecondary, fontSize = 13.5.sp)
    }
}

@Composable
private fun StatDivider() {
    Spacer(
        Modifier
            .width(1.dp)
            .height(28.dp)
            .background(R3Brushes.dividerHairline),
    )
}

@Composable
private fun HairlineDivider(horizontalPadding: Dp = 0.dp) {
    Spacer(
        Modifier
            .fillMaxWidth()
            .padding(horizontal = horizontalPadding)
            .height(1.dp)
            .background(R3Brushes.dividerHairline),
    )
}

/** Settings-row hairline aligned past the R3Pearl badge (x=80..351 ref). */
@Composable
private fun SettingsHairline(insetStart: Dp = 66.dp) {
    Spacer(
        Modifier
            .fillMaxWidth()
            .padding(start = insetStart, end = 22.dp)
            .height(1.dp)
            .background(R3Brushes.dividerHairline),
    )
}

// Private process memory only, isolated by account, consumed on next visit after reauthentication.
private val interruptedDrafts = mutableMapOf<String, Pair<String, Uri?>>()

/** A09 Edit Profile screen (Account R3). Preserves camera, gallery, crop, draft & partial-failure recovery. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun EditProfileScreen(
    profile: UserSession,
    authRepository: AuthRepository,
    onProfileUpdated: (UserSession) -> Unit,
    onAuthenticationExpired: () -> Unit,
    onBack: () -> Unit,
    avatarModifier: Modifier = Modifier,
    resolveImageUrl: (String?) -> String? = { it },
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val view = LocalView.current
    var confirmDiscard by remember(profile.userId) { mutableStateOf(false) }
    val keyboard = LocalSoftwareKeyboardController.current
    val manager = remember(context) { com.yujian.ai.session.UserSessionManager(context) }
    val generation = remember(profile.accessToken) { manager.currentGeneration() }
    val recovered = remember(profile.userId) { interruptedDrafts.remove(profile.userId) }
    var nickname by rememberSaveable(profile.userId) { mutableStateOf(recovered?.first ?: profile.nickname) }
    var nicknameTouched by remember { mutableStateOf(false) }
    var selectedAvatarUri by rememberSaveable(profile.userId) { mutableStateOf(recovered?.second) }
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
        if (!saveEnabled || saving || !manager.matches(profile, generation)) return
        val order = manager.beginProfileRequest(profile, generation)
        val submittedName = nickname
        val pending = selectedAvatarUri
        val checkOnly = lastOutcome?.uncertain == true
        saving = true
        scope.launch {
            error = null
            saved = false
            try {
                var conflict = false
                val outcome = saveProfileFields(
                    owner = profile.userId,
                    nickname = nicknameValidation.normalized.takeIf { nicknameChanged },
                    avatar = pending != null,
                    checkOnly = checkOnly,
                    current = { manager.matches(profile, generation) },
                    sendNickname = {
                        try {
                            authRepository.updateProfile(profile.accessToken, nicknameValidation.normalized, profile.profileVersion)
                        } catch (e: com.yujian.ai.auth.ApiException) {
                            conflict = e.statusCode == 409
                            throw e
                        }
                    },
                    sendAvatar = { authRepository.updateAvatar(context, profile.accessToken, requireNotNull(pending)) },
                    read = { authRepository.getProfile(profile.accessToken) },
                    avatarMatches = { avatarReadback(context, profile.accessToken, requireNotNull(pending), it) },
                    publish = { fresh ->
                        val updated = manager.updateProfile(profile, generation, order, fresh)
                        if (updated != null) onProfileUpdated(updated)
                        updated != null
                    },
                )
                if (conflict) {
                    error = "资料已在其他设备更新，请核对后重新保存。"
                    return@launch
                }
                if (outcome.authExpired) {
                    interruptedDrafts[profile.userId] = nickname to selectedAvatarUri
                    android.widget.Toast.makeText(context, "请重新登录。", android.widget.Toast.LENGTH_SHORT).show()
                    onAuthenticationExpired()
                    return@launch
                }
                if (nickname != submittedName || pending != selectedAvatarUri) return@launch
                if (outcome.avatarSaved && !outcome.uncertain) {
                    deletePendingAvatar(pending)
                    selectedAvatarUri = null
                }
                lastOutcome = outcome
                if (outcome.hasAnyFailure || outcome.uncertain) {
                    error = outcome.visualCopy().first
                } else {
                    view.performHapticFeedback(HapticFeedbackConstants.CLOCK_TICK)
                    saved = true
                    delay(1700)
                    saved = false
                }
            } finally {
                saving = false
            }
        }
    }

    fun clearCameraTarget() {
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
            error = context.rfTitle(100)
        }
    }

    val cameraPermissionLauncher = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { granted ->
        if (granted) openCamera() else error = context.rfTitle(99)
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
                cropError = context.rfTitle(102)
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
        RfConfirm(Risk.Profile, { confirmDiscard = false }) {
            confirmDiscard = false
            deletePendingAvatar(selectedAvatarUri)
            selectedAvatarUri = null
            nickname = profile.nickname
            onBack()
        }
    }

    AccountPrivacyPageScaffold(
        title = "编辑个人资料",
        headerCenterY = 189.dp,
        onBack = ::requestExit,
        backEnabled = !saving && !cropProcessing,
    ) {
        LazyColumn(
            modifier = Modifier
                .fillMaxSize()
                .testTag("edit_profile_screen"),
            contentPadding = PaddingValues(start = 19.dp, end = 19.dp, top = 8.dp, bottom = 32.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp),
        ) {
            item(key = "edit_avatar") {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(top = 18.dp, bottom = 6.dp),
                    horizontalAlignment = Alignment.CenterHorizontally,
                ) {
                    Box(contentAlignment = Alignment.BottomCenter) {
                        R3Reflection(
                            factor = 1.0f,
                            modifier = Modifier.offset(y = 14.dp),
                        )
                        Box(modifier = Modifier.size(134.dp)) {
                            Box(
                                modifier = Modifier
                                    .align(Alignment.Center)
                                    .clip(CircleShape)
                                    .clickable(
                                        enabled = !saving,
                                        role = Role.Button,
                                        onClickLabel = "更换头像",
                                    ) { run { keyboard?.hide(); showAvatarSheet = true } },
                            ) {
                                R3Portrait(
                                    radius = 61.dp,
                                    modifier = avatarModifier,
                                ) {
                                    if (selectedAvatarUri == null) {
                                        R3UserAvatarContent(
                                            profile = profile,
                                            resolveImageUrl = resolveImageUrl,
                                        )
                                    } else {
                                        AvatarPreview(selectedAvatarUri, Modifier.fillMaxSize())
                                    }
                                }
                            }
                            // Compact R3 camera badge visual (32dp) inside a 48dp accessible touch target.
                            Box(
                                modifier = Modifier
                                    .size(48.dp)
                                    .align(Alignment.BottomEnd)
                                    .offset(x = 2.dp, y = (-2).dp)
                                    .clip(CircleShape)
                                    .clickable(
                                        enabled = !saving,
                                        role = Role.Button,
                                    ) { if (!saving) run { keyboard?.hide(); showAvatarSheet = true } }
                                    .semantics { contentDescription = "更换头像" },
                                contentAlignment = Alignment.Center,
                            ) {
                                Box(
                                    modifier = Modifier
                                        .size(32.dp)
                                        .shadow(
                                            elevation = 5.dp,
                                            shape = CircleShape,
                                            ambientColor = R3Brushes.shadowTint.copy(alpha = 0.25f),
                                            spotColor = R3Brushes.shadowTint.copy(alpha = 0.28f),
                                        )
                                        .clip(CircleShape)
                                        .background(R3Brushes.moss)
                                        .border(1.5.dp, Color.White, CircleShape),
                                    contentAlignment = Alignment.Center,
                                ) {
                                    Image(
                                        painter = painterResource(R.drawable.p1_ic_camera),
                                        contentDescription = null,
                                        colorFilter = androidx.compose.ui.graphics.ColorFilter.tint(Color.White),
                                        modifier = Modifier.size(16.dp),
                                    )
                                }
                            }
                        }
                    }
                    Spacer(Modifier.height(6.dp))
                    Text(
                        text = "更换头像",
                        color = P1Colors.ActionTeal,
                        fontSize = 14.5.sp,
                        fontWeight = FontWeight.Medium,
                        modifier = Modifier
                            .clip(RoundedCornerShape(8.dp))
                            .clickable(enabled = !saving, role = Role.Button) { run { keyboard?.hide(); showAvatarSheet = true } }
                            .padding(horizontal = 12.dp, vertical = 10.dp),
                    )
                }
            }

            // R3 order: Nickname + count FIRST, read-only Account BELOW inside one aurora group card.
            item(key = "edit_fields_card") {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    SettingsCard {
                        Column(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(horizontal = 18.dp, vertical = 14.dp),
                            verticalArrangement = Arrangement.spacedBy(4.dp),
                        ) {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.SpaceBetween,
                            ) {
                                Text(
                                    text = "昵称",
                                    color = P1Colors.InkSecondary,
                                    fontSize = 13.5.sp,
                                    fontWeight = FontWeight.Medium,
                                )
                                Text(
                                    text = "${nicknameValidation.codePointCount} / 20",
                                    color = if (nicknameValidation.codePointCount > 20) P1Colors.WarningCoral else P1Colors.InkMuted,
                                    fontSize = 13.sp,
                                )
                            }
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .heightIn(min = 44.dp),
                                verticalAlignment = Alignment.CenterVertically,
                            ) {
                                Box(modifier = Modifier.weight(1f), contentAlignment = Alignment.CenterStart) {
                                    if (nickname.isEmpty()) {
                                        Text(
                                            text = "输入昵称",
                                            color = P1Colors.InkMuted.copy(alpha = 0.6f),
                                            fontSize = 16.sp,
                                        )
                                    }
                                    BasicTextField(
                                        value = nickname,
                                        onValueChange = {
                                            nickname = it
                                            lastOutcome = null
                                            nicknameTouched = true
                                            saved = false
                                            error = null
                                        },
                                        enabled = !saving,
                                        singleLine = true,
                                        textStyle = TextStyle(
                                            color = if (saving) P1Colors.InkMuted else P1Colors.InkPrimary,
                                            fontSize = 16.5.sp,
                                            fontWeight = FontWeight.Medium,
                                        ),
                                        cursorBrush = SolidColor(P1Colors.ActionTeal),
                                        keyboardOptions = KeyboardOptions(imeAction = ImeAction.Done),
                                        keyboardActions = KeyboardActions(onDone = {
                                            keyboard?.hide()
                                            saveProfile()
                                        }),
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .testTag("edit_profile_nickname"),
                                    )
                                }
                                if (nickname.isNotEmpty() && !saving) {
                                    IconButton(
                                        onClick = {
                                            nickname = ""
                                            nicknameTouched = true
                                            error = null
                                            saved = false
                                        },
                                    ) {
                                        Icon(
                                            imageVector = Icons.Rounded.Close,
                                            contentDescription = "清空昵称",
                                            tint = P1Colors.InkMuted,
                                            modifier = Modifier.size(18.dp),
                                        )
                                    }
                                }
                            }
                            if (nicknameTouched && !nicknameValidation.isValid) {
                                Text(
                                    text = rfTitle(if (nicknameValidation.normalized.isBlank()) 92 else 93),
                                    color = P1Colors.WarningCoral,
                                    fontSize = 12.5.sp,
                                )
                            }
                        }

                        HairlineDivider(horizontalPadding = 18.dp)

                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .heightIn(min = 64.dp)
                                .padding(horizontal = 18.dp, vertical = 12.dp),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Column(
                                modifier = Modifier.weight(1f),
                                verticalArrangement = Arrangement.spacedBy(3.dp),
                            ) {
                                Text("账号", color = P1Colors.InkSecondary, fontSize = 13.5.sp)
                                Text(
                                    text = profile.username,
                                    color = P1Colors.InkPrimary.copy(alpha = 0.72f),
                                    fontSize = 16.sp,
                                    fontWeight = FontWeight.Medium,
                                )
                            }
                            Image(
                                painter = painterResource(R.drawable.p1_ic_lock),
                                contentDescription = "账号不可修改",
                                modifier = Modifier.size(18.dp),
                            )
                        }
                    }
                    Text(
                        text = "账号无法修改",
                        color = P1Colors.InkMuted,
                        fontSize = 13.sp,
                        modifier = Modifier.padding(start = 6.dp),
                    )
                }
            }

            if (selectedAvatarUri != null && error == null) {
                item(key = "pending_avatar_hint") {
                    Text(
                        text = "点保存后，头像才会更新。",
                        color = P1Colors.InkSecondary,
                        fontSize = 13.5.sp,
                        modifier = Modifier
                            .padding(horizontal = 6.dp)
                            .semantics { contentDescription = "头像预览已暂存，尚未上传" },
                    )
                }
            }

            if (!error.isNullOrBlank()) {
                item(key = "edit_error") { ErrorMessage(error!!) }
            }
            if (saved) {
                item(key = "edit_saved") {
                    Text(
                        text = lastOutcome?.visualCopy()?.first ?: rfTitle(94),
                        color = P1Colors.ActionTeal,
                        fontSize = 14.sp,
                        fontWeight = FontWeight.Medium,
                        modifier = Modifier
                            .padding(horizontal = 6.dp)
                            .semantics { stateDescription = context.rfTitle(94) },
                    )
                }
            }

            item(key = "edit_save_btn") {
                val primaryLabel = when {
                    saving -> "正在保存"
                    else -> lastOutcome?.visualCopy()?.second ?: "保存修改"
                }
                R3PrimaryButton(
                    text = primaryLabel,
                    onClick = { if (saveEnabled) saveProfile() },
                    enabled = saveEnabled,
                    loading = saving,
                    dimWhenDisabled = true,
                    height = 54.dp,
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(top = 6.dp, start = 4.dp, end = 4.dp)
                        .testTag("edit_profile_save")
                        .semantics { if (saving) stateDescription = "正在保存" },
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
                    run { keyboard?.hide(); showAvatarSheet = true }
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
                        lastOutcome = null
                        error = null
                        releaseCropSource()
                        view.performHapticFeedback(HapticFeedbackConstants.CLOCK_TICK)
                    } catch (failure: Throwable) {
                        if (failure is CancellationException) throw failure
                        cropError = context.rfTitle(103)
                        cropProcessing = false
                    }
                }
            },
        )
    }

    if (showAvatarSheet && cropSourceUri == null) {
        WaterSheet(onDismissRequest = { showAvatarSheet = false }) {
            Column(
                Modifier
                    .fillMaxWidth()
                    .navigationBarsPadding()
                    .verticalScroll(rememberScrollState())
                    .padding(20.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                Text("更换头像", color = DeepInk, fontSize = 19.sp, fontWeight = FontWeight.Bold,
                    modifier = Modifier.align(Alignment.CenterHorizontally))
                val camera = {
                    showAvatarSheet = false
                    if (ContextCompat.checkSelfPermission(context, Manifest.permission.CAMERA) == PackageManager.PERMISSION_GRANTED)
                        openCamera() else cameraPermissionLauncher.launch(Manifest.permission.CAMERA)
                }
                val gallery: () -> Unit = {
                    showAvatarSheet = false
                    runCatching { galleryLauncher.launch(PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly)) }
                        .onFailure { error = context.rfTitle(101) }
                }
                BoxWithConstraints(Modifier.fillMaxWidth()) {
                    @Composable
                    fun choice(modifier: Modifier, photo: Boolean) {
                        TextButton(onClick = if (photo) camera else gallery,
                            modifier = modifier.heightIn(min = 84.dp)
                                .background(Color(0xFFE5F6F5), RoundedCornerShape(18.dp))) {
                            Column(horizontalAlignment = Alignment.CenterHorizontally) {
                                Icon(if (photo) Icons.Rounded.CameraAlt else Icons.Rounded.PhotoLibrary, null)
                                Spacer(Modifier.height(6.dp))
                                Text(if (photo) "拍照" else "从相册选择")
                            }
                        }
                    }
                    if (maxWidth < 230.dp * androidx.compose.ui.platform.LocalDensity.current.fontScale) {
                        Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                            choice(Modifier.fillMaxWidth(), true)
                            choice(Modifier.fillMaxWidth(), false)
                        }
                    } else Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                        choice(Modifier.weight(1f), true)
                        choice(Modifier.weight(1f), false)
                    }
                }
                TextButton(
                    onClick = { showAvatarSheet = false },
                    modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp),
                ) { Text("取消") }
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
                runCatching {
                    context.contentResolver.openInputStream(selected)?.use { input ->
                        BitmapFactory.decodeStream(input)
                    }
                }.getOrNull()
            }
        }
    }
    if (bitmap != null) {
        Image(
            bitmap = bitmap!!.asImageBitmap(),
            contentDescription = "头像预览",
            modifier = modifier.semantics { contentDescription = "头像预览" },
            contentScale = ContentScale.Crop,
        )
    } else {
        Box(
            modifier = modifier.background(SoftWater, CircleShape),
            contentAlignment = Alignment.Center,
        ) {
            Text("预览", color = WaterTeal, fontSize = 14.sp)
        }
    }
}

/** A11 Account & Security screen (Account R3). Uses user avatar orb instead of SECURITY_SHIELD badge. */
@Composable
fun AccountLoginScreen(
    profile: UserSession,
    onChangePassword: () -> Unit,
    onDataPrivacy: () -> Unit,
    onLogout: () -> Unit,
    onBack: () -> Unit,
    resolveImageUrl: (String?) -> String? = { it },
) {
    var confirmExit by remember(profile.userId) { mutableStateOf(false) }
    if (confirmExit) {
        RfConfirm(Risk.Logout, { confirmExit = false }) {
            confirmExit = false
            onLogout()
        }
    }
    AccountPrivacyPageScaffold(
        title = "账号与安全",
        headerCenterY = 165.dp,
        onBack = onBack,
    ) {
        BoxWithConstraints(Modifier.fillMaxSize()) {
            val minContentHeight = maxHeight
            Column(
                modifier = Modifier
                    .fillMaxSize()
                    .verticalScroll(rememberScrollState())
                    .heightIn(min = minContentHeight)
                    .padding(horizontal = 19.dp)
                    .padding(top = 14.dp, bottom = 24.dp)
                    .testTag("account_security_screen"),
                verticalArrangement = Arrangement.spacedBy(16.dp),
            ) {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(top = 10.dp, bottom = 10.dp),
                    horizontalAlignment = Alignment.CenterHorizontally,
                ) {
                    Box(contentAlignment = Alignment.BottomCenter) {
                        R3Reflection(
                            factor = 0.88f,
                            modifier = Modifier.offset(y = 13.dp),
                        )
                        R3Portrait(radius = 47.dp) {
                            R3UserAvatarContent(
                                profile = profile,
                                resolveImageUrl = resolveImageUrl,
                            )
                        }
                    }
                    Spacer(Modifier.height(14.dp))
                    Text(
                        text = profile.username,
                        color = P1Colors.InkPrimary,
                        fontSize = 21.sp,
                        fontWeight = FontWeight.SemiBold,
                    )
                    Spacer(Modifier.height(3.dp))
                    Text(
                        text = "当前登录账号",
                        color = P1Colors.InkSecondary,
                        fontSize = 13.5.sp,
                    )
                }

                SettingsCard {
                    SettingsRow(
                        title = "修改密码",
                        iconRes = R.drawable.p1_ic_key,
                        onClick = onChangePassword,
                        testTag = "security_row_change_password",
                    )
                    SettingsHairline()
                    SettingsRow(
                        title = "数据与隐私",
                        iconRes = R.drawable.p1_ic_water,
                        onClick = onDataPrivacy,
                        testTag = "security_row_privacy",
                    )
                }

                Spacer(Modifier.weight(1f))

                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .heightIn(min = 60.dp)
                        .r3SettingsGroup(corner = 25.dp)
                        .clickable(role = Role.Button) { confirmExit = true }
                        .testTag("security_logout_button"),
                    contentAlignment = Alignment.Center,
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        Image(
                            painter = painterResource(R.drawable.p1_ic_logout),
                            contentDescription = null,
                            colorFilter = androidx.compose.ui.graphics.ColorFilter.tint(P1Colors.WarningCoral),
                            modifier = Modifier.size(19.dp),
                        )
                        Text(
                            text = "退出当前账号",
                            color = P1Colors.WarningCoral,
                            fontSize = 16.sp,
                            fontWeight = FontWeight.Medium,
                        )
                    }
                }
            }
        }
    }
}

fun validateChangePassword(current: String, newPassword: String, confirmation: String): String? = when {
    current.isBlank() -> "请输入当前密码"
    newPassword.isNotEmpty() && newPassword.isBlank() -> "新密码不能全部为空白字符"
    !isValidRegisterPassword(newPassword) -> if (newPassword.length > 72) "新密码不能超过 72 位" else "新密码至少 6 位"
    newPassword != confirmation -> "两次新密码不一致"
    current == newPassword -> "新密码不能与当前密码相同"
    else -> null
}

/** A13 Change Password screen (Account R3). Pure water backdrop, single aurora card, 3 independent visibility toggles. */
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
    AccountPrivacyPageScaffold(
        title = "修改密码",
        headerCenterY = null,
        onBack = onBack,
        backEnabled = !saving,
    ) {
        LazyColumn(
            modifier = Modifier
                .fillMaxSize()
                .testTag("change_password_screen"),
            contentPadding = PaddingValues(start = 19.dp, end = 19.dp, top = 16.dp, bottom = 32.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp),
        ) {
            item(key = "pw_rule_hint") {
                Text(
                    text = "新密码需为 6–72 位，不能全部为空白字符，且不可与当前密码相同。",
                    color = P1Colors.InkSecondary,
                    fontSize = 13.5.sp,
                    lineHeight = 19.sp,
                    modifier = Modifier.padding(horizontal = 4.dp),
                )
            }
            item(key = "pw_card") {
                SettingsCard {
                    R3PasswordRow(
                        label = "当前密码",
                        placeholder = "输入当前密码",
                        testTag = "change_password_current",
                        value = current,
                        visible = currentVisible,
                        imeAction = ImeAction.Next,
                        enabled = !saving,
                        onVisibleChange = { currentVisible = it },
                    ) { current = it; error = null; message = null }
                    HairlineDivider(horizontalPadding = 18.dp)
                    R3PasswordRow(
                        label = "新密码",
                        placeholder = "6–72 位",
                        testTag = "change_password_new",
                        value = newPassword,
                        visible = newVisible,
                        imeAction = ImeAction.Next,
                        enabled = !saving,
                        onVisibleChange = { newVisible = it },
                    ) { newPassword = it; error = null; message = null }
                    HairlineDivider(horizontalPadding = 18.dp)
                    R3PasswordRow(
                        label = "确认密码",
                        placeholder = "再次输入新密码",
                        testTag = "change_password_confirmation",
                        value = confirmation,
                        visible = confirmationVisible,
                        imeAction = ImeAction.Done,
                        enabled = !saving,
                        onVisibleChange = { confirmationVisible = it },
                    ) { confirmation = it; error = null; message = null }
                }
            }
            val validation = validateChangePassword(current, newPassword, confirmation)
            if (confirmation.isNotEmpty() && validation != null && !saving) {
                item(key = "pw_validation") { ErrorMessage(when {
                    current.isEmpty() -> rfTitle(106)
                    newPassword.length !in 6..72 -> rfTitle(108)
                    confirmation != newPassword -> rfTitle(109)
                    newPassword == current -> rfTitle(110)
                    else -> validation
                }) }
            }
            if (!error.isNullOrBlank()) {
                item(key = "pw_error") { ErrorMessage(error!!) }
            }
            if (!message.isNullOrBlank()) {
                item(key = "pw_success") {
                    Text(
                        text = message!!,
                        color = P1Colors.ActionTeal,
                        fontSize = 14.sp,
                        fontWeight = FontWeight.Medium,
                        modifier = Modifier.padding(horizontal = 6.dp),
                    )
                }
            }
            item(key = "pw_save") {
                R3PrimaryButton(
                    text = if (saving) "正在保存" else "保存",
                    onClick = {
                        if (saving || validation != null) return@R3PrimaryButton
                        saving = true
                        scope.launch {
                            error = null
                            try {
                                authRepository.changePassword(accessToken, current, newPassword)
                                view.performHapticFeedback(HapticFeedbackConstants.CLOCK_TICK)
                                message = view.context.rfTitle(111)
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
                                    403 -> view.context.rfTitle(107)
                                    401 -> "登录状态已失效，请重新登录"
                                    400, 422 -> "新密码不符合要求"
                                    else -> view.context.rfTitle(112)
                                }
                            } finally {
                                saving = false
                            }
                        }
                    },
                    enabled = validation == null && !saving,
                    loading = saving,
                    dimWhenDisabled = true,
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(top = 8.dp),
                )
            }
        }
    }
}

@Composable
private fun R3PasswordRow(
    label: String,
    placeholder: String,
    testTag: String,
    value: String,
    visible: Boolean,
    imeAction: ImeAction,
    enabled: Boolean,
    onVisibleChange: (Boolean) -> Unit,
    onValueChange: (String) -> Unit,
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .heightIn(min = 70.dp)
            .padding(start = 18.dp, end = 6.dp, top = 8.dp, bottom = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(
            text = label,
            color = P1Colors.InkSecondary,
            fontSize = 14.5.sp,
            fontWeight = FontWeight.Medium,
            modifier = Modifier.width(74.dp),
        )
        Box(modifier = Modifier.weight(1f), contentAlignment = Alignment.CenterStart) {
            if (value.isEmpty()) {
                Text(
                    text = placeholder,
                    color = P1Colors.InkMuted.copy(alpha = 0.58f),
                    fontSize = 15.sp,
                )
            }
            BasicTextField(
                value = value,
                onValueChange = onValueChange,
                enabled = enabled,
                singleLine = true,
                textStyle = TextStyle(
                    color = if (enabled) P1Colors.InkPrimary else P1Colors.InkMuted,
                    fontSize = 15.5.sp,
                ),
                cursorBrush = SolidColor(P1Colors.ActionTeal),
                keyboardOptions = KeyboardOptions(
                    keyboardType = KeyboardType.Password,
                    imeAction = imeAction,
                ),
                visualTransformation = if (visible) VisualTransformation.None else PasswordVisualTransformation(),
                modifier = Modifier
                    .fillMaxWidth()
                    .heightIn(min = 44.dp)
                    .padding(vertical = 10.dp)
                    .testTag(testTag),
            )
        }
        Box(
            modifier = Modifier
                .size(48.dp)
                .clip(CircleShape)
                .clickable(enabled = enabled, role = Role.Button) { onVisibleChange(!visible) }
                .semantics { contentDescription = if (visible) "隐藏$label" else "显示$label" },
            contentAlignment = Alignment.Center,
        ) {
            Image(
                painter = painterResource(if (visible) R.drawable.p1_ic_eye else R.drawable.p1_ic_hide),
                contentDescription = null,
                modifier = Modifier.size(19.dp),
            )
        }
    }
}

/** A12 Data & Privacy screen (Account R3). Pure water backdrop, no drop hero, honest unknown state, no fake OFF switch. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun DataPrivacyScreen(
    authRepository: AuthRepository,
    accessToken: String?,
    onAuthenticationExpired: () -> Unit,
    onPrivacyPolicy: () -> Unit,
    onComingSoon: (ComingSoonKind) -> Unit,
    onManualWithdrawal: () -> Unit = {},
    onConsentPending: (Boolean) -> Unit = {},
    onBack: () -> Unit,
) {
    val context = LocalContext.current
    val view = LocalView.current
    val scope = rememberCoroutineScope()
    val isLoggedIn = !accessToken.isNullOrBlank()
    val ownerLocationPrefs = remember(context) { OwnerLocationPreferences(context) }
    val ownerKey = ownerLocationPrefs.currentOwnerKey()
    val manager = remember(context) { com.yujian.ai.session.UserSessionManager(context) }
    val generation = remember(accessToken) { manager.currentGeneration() }
    fun sameSession() = manager.isGenerationCurrent(generation) && manager.current()?.accessToken == accessToken
    var autoFillMode by remember(ownerKey) {
        mutableStateOf(ownerLocationPrefs.getAutoFillMode(ownerKey))
    }
    var locationSnap by remember(context, ownerKey) {
        mutableStateOf(
            LocationPermissionInspector.resolve(
                context = context,
                activity = context.findActivity(),
                ownerPrefs = ownerLocationPrefs,
            ),
        )
    }
    var locationInfo by remember(ownerKey) { mutableStateOf(false) }
    var pendingLocationAction by remember(ownerKey, generation) {
        mutableStateOf<com.yujian.ai.privacy.LocationIntent?>(null)
    }
    val locationPermissionLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.RequestMultiplePermissions(),
    ) { _ ->
        val updatedSnap = LocationPermissionInspector.resolve(
            context = context,
            activity = context.findActivity(),
            ownerPrefs = ownerLocationPrefs,
        )
        locationSnap = updatedSnap
        val requested = pendingLocationAction
        pendingLocationAction = null
        // A runtime grant by itself never enables future access. Require a separate
        // switch action in Settings, especially when the grant duration is unknown.
        if (requested == com.yujian.ai.privacy.LocationIntent.SETTINGS && sameSession() &&
            ownerLocationPrefs.currentOwnerKey() == ownerKey && !updatedSnap.canLocateNow) locationInfo = true
    }

    var unavailable by remember(accessToken) { mutableStateOf(false) }
    var settings by remember(accessToken) {
        mutableStateOf<com.yujian.ai.auth.AiModelImprovementSettings?>(null)
    }
    var loading by remember(accessToken) { mutableStateOf(isLoggedIn) }
    var saving by remember(accessToken) { mutableStateOf(false) }
    var readStatusCode by remember(accessToken) { mutableStateOf<Int?>(null) }
    var error by remember(accessToken) { mutableStateOf<String?>(null) }
    var saveError by remember(accessToken) { mutableStateOf<String?>(null) }
    var consentSheet by remember(accessToken) { mutableStateOf<Boolean?>(null) }
    var reload by remember(accessToken) { mutableStateOf(0) }
    LaunchedEffect(accessToken, reload) {
        if (accessToken.isNullOrBlank()) {
            settings = null
            readStatusCode = null
            error = null
            loading = false
            return@LaunchedEffect
        }
        loading = true
        error = null
        readStatusCode = null
        settings = null
        unavailable = false
        val request = reload
        runCatching { authRepository.getPrivacySettings(accessToken) }
            .onSuccess {
                if (!sameSession() || request != reload) return@LaunchedEffect
                settings = it
                readStatusCode = null
            }
            .onFailure {
                if (it is CancellationException) throw it
                val status = (it as? ApiException)?.statusCode
                if (!sameSession() || request != reload) return@LaunchedEffect
                unavailable = (it as? ApiException)?.businessCode == "FEATURE_UNAVAILABLE"
                readStatusCode = status
                if (status == 401 && sameSession()) onAuthenticationExpired()
                error = when (status) {
                    401 -> "登录状态已失效，请重新登录"
                    else -> if (unavailable) null else "暂时无法查看"
                }
            }
        loading = false
    }
    val busy = loading || saving
    LifecycleResumeEffect(context, ownerKey) {
        autoFillMode = ownerLocationPrefs.getAutoFillMode(ownerKey)
        locationSnap = LocationPermissionInspector.resolve(
            context = context,
            activity = context.findActivity(),
            ownerPrefs = ownerLocationPrefs,
        )
        onPauseOrDispose {}
    }
    val toggleState = resolvePrivacyToggleState(
        loading = loading,
        enabledValue = settings?.enabled,
        readStatusCode = readStatusCode,
        unavailable = unavailable,
    )

    AccountPrivacyPageScaffold(
        title = "数据与隐私",
        headerCenterY = null,
        onBack = onBack,
        backEnabled = !busy,
    ) {
        LazyColumn(
            modifier = Modifier
                .fillMaxSize()
                .testTag("data_privacy_screen"),
            contentPadding = PaddingValues(start = 19.dp, end = 19.dp, top = 12.dp, bottom = 32.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            if (isLoggedIn) {
                item(key = "section_usage") {
                    Text(
                        text = "数据使用",
                        color = P1Colors.InkSecondary,
                        fontSize = 13.5.sp,
                        fontWeight = FontWeight.Medium,
                        modifier = Modifier.padding(horizontal = 6.dp),
                    )
                }
                item(key = "card_model_consent") {
                    SettingsCard {
                        SettingsRow(
                            title = "帮助提高识鱼准确率",
                            subtitle = when {
                                saving -> "正在保存…"
                                else -> null
                            },
                            onClick = if (!busy && toggleState.showsInteractiveSwitch()) {
                                { saveError = null; consentSheet = toggleState != PrivacyToggleState.ENABLED }
                            } else null,
                            trailing = {
                                if (toggleState.showsInteractiveSwitch()) {
                                    Switch(
                                        checked = toggleState == PrivacyToggleState.ENABLED,
                                        onCheckedChange = {
                                            if (!busy) {
                                                saveError = null
                                                consentSheet = it
                                            }
                                        },
                                        enabled = !busy,
                                        colors = SwitchDefaults.colors(
                                            checkedThumbColor = Color.White,
                                            checkedTrackColor = P1Colors.ActionTeal,
                                        ),
                                        modifier = Modifier.testTag("privacy_model_consent_switch"),
                                    )
                                } else {
                                    // Never display unknown/loading/error state as an OFF switch.
                                    val chipLabel = when (toggleState) {
                                        PrivacyToggleState.LOADING -> "读取中"
                                        PrivacyToggleState.UNAVAILABLE -> "暂未开放"
                                        PrivacyToggleState.AUTH_EXPIRED -> "已失效"
                                PrivacyToggleState.ERROR -> "读取失败"
                                        else -> ""
                                    }
                                    if (chipLabel.isNotEmpty()) Text(
                                        text = chipLabel,
                                        color = if (toggleState == PrivacyToggleState.ERROR || toggleState == PrivacyToggleState.AUTH_EXPIRED) {
                                            P1Colors.WarningCoral
                                        } else {
                                            P1Colors.InkMuted
                                        },
                                        fontSize = 13.sp,
                                        fontWeight = FontWeight.Medium,
                                        modifier = Modifier
                                            .clip(RoundedCornerShape(10.dp))
                                            .background(Color(0x18073C42))
                                            .padding(horizontal = 10.dp, vertical = 5.dp)
                                            .testTag("privacy_model_consent_unknown"),
                                    )
                                }
                            },
                        )
                        Text(
                            text = "允许使用我纠正鱼种时提交的照片和鱼种信息，帮助改进识别。不开启也能识鱼、保存鱼获。",
                            color = P1Colors.InkMuted,
                            fontSize = 13.sp,
                            lineHeight = 18.sp,
                            modifier = Modifier.padding(start = 16.dp, end = 16.dp, bottom = 14.dp),
                        )
                    }
                }

                if (!error.isNullOrBlank() && consentSheet == null) {
                    item(key = "privacy_read_error") {
                        Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                            ErrorMessage(error!!)
                            if (settings == null && readStatusCode != 401 && !unavailable) {
                                TextButton(
                                    onClick = { if (!busy) reload++ },
                                    enabled = !busy,
                                    modifier = Modifier.heightIn(min = 48.dp),
                                ) {
                                    Text(
                                        text = if (loading) "正在重试…" else "重试",
                                        color = P1Colors.ActionTeal,
                                    )
                                }
                            }
                        }
                    }
                }
            }

            item(key = "section_location") {
                Text(
                    text = "钓获地点",
                    color = P1Colors.InkSecondary,
                    fontSize = 13.5.sp,
                    fontWeight = FontWeight.Medium,
                    modifier = Modifier.padding(start = 6.dp, top = 6.dp),
                )
            }
            item(key = "card_location") {
                SettingsCard {
                    val autoFillSubtitle = locationSnap.autoFillExplanation(autoFillMode)
                    SettingsRow(
                        title = "自动填写钓获地点",
                        subtitle = autoFillSubtitle,
                        trailing = {
                            Switch(
                                checked = autoFillMode == LocationAutoFillMode.ENABLED,
                                onCheckedChange = { checked ->
                                    if (!sameSession() || ownerLocationPrefs.currentOwnerKey() != ownerKey) return@Switch
                                    if (!checked) {
                                        pendingLocationAction = null
                                        ownerLocationPrefs.setAutoFillMode(LocationAutoFillMode.DISABLED, ownerKey)
                                        autoFillMode = LocationAutoFillMode.DISABLED
                                    } else {
                                        val latest = LocationPermissionInspector.resolve(
                                            context = context,
                                            activity = context.findActivity(),
                                            ownerPrefs = ownerLocationPrefs,
                                        )
                                        locationSnap = latest
                                        if (latest.canLocateNow) {
                                            ownerLocationPrefs.setAutoFillMode(LocationAutoFillMode.ENABLED, ownerKey)
                                            autoFillMode = LocationAutoFillMode.ENABLED
                                        } else if (latest.hasAnyGrant || latest.permanentlyDenied) {
                                            locationInfo = true
                                        } else {
                                            pendingLocationAction = com.yujian.ai.privacy.LocationIntent.SETTINGS
                                            ownerLocationPrefs.markPermissionAsked(ownerKey)
                                            locationPermissionLauncher.launch(
                                                arrayOf(
                                                    Manifest.permission.ACCESS_FINE_LOCATION,
                                                    Manifest.permission.ACCESS_COARSE_LOCATION,
                                                ),
                                            )
                                        }
                                    }
                                },
                                colors = SwitchDefaults.colors(
                                    checkedThumbColor = Color.White,
                                    checkedTrackColor = P1Colors.ActionTeal,
                                ),
                                modifier = Modifier.testTag("privacy_location_autofill_switch"),
                            )
                        },
                    )
                    HairlineDivider(horizontalPadding = 16.dp)
                    SettingsRow(
                        title = "手机定位权限",
                        subtitle = if (locationSnap.hasAnyGrant) "已允许定位" else locationSnap.settingsLabel,
                        onClick = { locationInfo = true },
                        trailing = {
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(6.dp),
                            ) {
                                Image(
                                    painter = painterResource(R.drawable.p1_ic_water),
                                    contentDescription = null,
                                    modifier = Modifier.size(16.dp),
                                )
                                Image(
                                    painter = painterResource(R.drawable.p1_ic_next),
                                    contentDescription = null,
                                    modifier = Modifier.size(15.dp),
                                )
                            }
                        },
                        testTag = "privacy_location_permission_row",
                    )
                }
            }

            item(key = "section_rights") {
                Text(
                    text = "账号数据",
                    color = P1Colors.InkSecondary,
                    fontSize = 13.5.sp,
                    fontWeight = FontWeight.Medium,
                    modifier = Modifier.padding(start = 6.dp, top = 6.dp),
                )
            }
            item(key = "card_rights") {
                SettingsCard {
                    // Coming-soon items MUST NOT show navigation arrows or trigger empty clicks.
                    SettingsRow(
                        title = "导出我的数据",
                        iconRes = R.drawable.p1_ic_savefile,
                        onClick = null,
                        trailing = {
                            Text(
                                text = "即将推出",
                                color = P1Colors.InkMuted,
                                fontSize = 13.5.sp,
                            )
                        },
                        testTag = "privacy_row_export_soon",
                    )
                }
            }

            item(key = "card_policy") {
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .heightIn(min = 48.dp)
                        .clip(RoundedCornerShape(14.dp))
                        .clickable(role = Role.Button, onClick = onPrivacyPolicy)
                        .padding(horizontal = 6.dp, vertical = 12.dp)
                        .testTag("privacy_policy_link"),
                    contentAlignment = Alignment.Center,
                ) {
                    Text(
                        text = "查看《隐私政策》",
                        color = P1Colors.ActionTeal,
                        fontSize = 14.5.sp,
                        fontWeight = FontWeight.Medium,
                    )
                }
            }
        }
    }

    if (consentSheet != null && !accessToken.isNullOrBlank()) {
        val enabling = consentSheet == true
        WaterSheet(busy = saving, onDismissRequest = { if (!saving) { saveError = null; consentSheet = null } }) {
            Column(
                Modifier
                    .fillMaxWidth()
                    .navigationBarsPadding()
                    .verticalScroll(rememberScrollState())
                    .padding(22.dp),
                verticalArrangement = Arrangement.spacedBy(14.dp),
            ) {
                Text(
                    rfTitle(if (enabling) 120 else 121),
                    color = DeepInk,
                    fontSize = 20.sp,
                    fontWeight = FontWeight.Bold,
                )
                Text(
                    rfBody(if (enabling) 120 else 121),
                    color = MutedInk,
                    fontSize = 14.sp,
                )
                saveError?.let { ErrorMessage(it) }
                YuJianPrimaryButton(
                    text = if (saving) "正在保存" else if (saveError != null) "重试保存" else rfAction(if (enabling) 120 else 121),
                    onClick = {
                        if (settings != null && !saving) {
                            saving = true
                            saveError = null
                            scope.launch {
                                try {
                                    if (!sameSession()) return@launch
                                if (!enabling) onConsentPending(true)
                                val failure = runCatching {
                                    authRepository.setAiModelImprovementConsent(accessToken, enabling, "settings")
                                }.exceptionOrNull()
                                if (failure is CancellationException || (failure as? ApiException)?.statusCode == 401) throw requireNotNull(failure)
                                if (!sameSession()) return@launch
                                settings = null
                                val actual = authRepository.getPrivacySettings(accessToken)
                                if (!sameSession()) return@launch
                                settings = actual
                                if (actual.enabled != enabling) {
                                    error = context.rfTitle(124)
                                    consentSheet = null
                                    return@launch
                                }
                                onConsentPending(false)
                                view.performHapticFeedback(HapticFeedbackConstants.CLOCK_TICK)
                                    if (!enabling) onManualWithdrawal()
                                    consentSheet = null
                                    saveError = null
                                } catch (failure: Throwable) {
                                    if (failure is CancellationException) throw failure
                                    val status = (failure as? ApiException)?.statusCode
                                    if (!sameSession()) return@launch
                                    if (status == 401) onAuthenticationExpired()
                                    saveError = when (status) {
                                        401 -> "登录状态已失效，请重新登录"
                                        404, 501 -> {
                                            settings = null
                                            consentSheet = null
                                            unavailable = (failure as? ApiException)?.businessCode == "FEATURE_UNAVAILABLE"
                                            error = if (unavailable) null else "暂时无法查看"
                                            null
                                        }
                                        else -> { consentSheet = null; error = context.rfTitle(125); error }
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
                YuJianPrimaryButton(
                    text = rfAction(if (enabling) 120 else 121,true),
                    onClick = { if (!saving) { saveError = null; consentSheet = null } },
                    modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp),
                    enabled = !saving,
                )
            }
        }
    }

    if (locationInfo) {
        fun openSettings() {
            locationInfo = false
            val intent = if (locationSnap.hasAnyGrant && !locationSnap.servicesEnabled)
                android.content.Intent(android.provider.Settings.ACTION_LOCATION_SOURCE_SETTINGS)
            else android.content.Intent(android.provider.Settings.ACTION_APPLICATION_DETAILS_SETTINGS,
                Uri.fromParts("package", context.packageName, null))
            runCatching { context.startActivity(intent) }.onFailure { error = context.rfTitle(118) }
        }
        val allowed = locationSnap.canLocateNow
        WaterSheet(onDismissRequest = { locationInfo = false }) {
            Column(Modifier.fillMaxWidth().navigationBarsPadding().verticalScroll(rememberScrollState()).padding(22.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp)) {
                Text(when {
                    allowed -> "已允许定位"
                    locationSnap.hasAnyGrant -> "系统定位服务已关闭"
                    else -> "尚未允许定位"
                }, color = DeepInk, fontSize = 20.sp, fontWeight = FontWeight.Bold)
                Text(if (allowed) "填写钓获地点时，可以用当前位置。如果上次只允许了一次，下次可能还会询问。" else "暂时无法定位，请手动填写钓点。", color = MutedInk)
                YuJianPrimaryButton(text = if (allowed) "知道了" else "去手机设置",
                    onClick = { if (allowed) locationInfo = false else openSettings() })
                TextButton(onClick = { if (allowed) openSettings() else locationInfo = false },
                    modifier = Modifier.fillMaxWidth()) {
                    Text(if (allowed) "去手机设置" else "返回手动填写")
                }
            }
        }
    }
}

fun locationPermissionLabel(context: Context): String =
    LocationPermissionInspector.resolve(context = context, activity = null).settingsLabel

/**
 * A14 About screen (Account R3).
 * Blended morning-lake header (165dp), separate brand wordmark + stroke (ContentScale.Fit),
 * fixed slogan "拍照，收藏每次鱼获", clean book/shield legal rows, and no raw internal version string on hero.
 */
@Composable
fun AboutYujianScreen(onUserAgreement: () -> Unit, onPrivacyPolicy: () -> Unit, onBack: () -> Unit) {
    val context = LocalContext.current
    val rawVersion = remember {
        runCatching { context.packageManager.getPackageInfo(context.packageName, 0).versionName.orEmpty() }.getOrDefault("")
    }
    var showVersionDetails by remember { mutableStateOf(false) }

    if (showVersionDetails && rawVersion.isNotBlank()) {
        AlertDialog(
            onDismissRequest = { showVersionDetails = false },
            title = { Text("版本信息") },
            text = { Text("当前构建：$rawVersion") },
            confirmButton = { TextButton(onClick = { showVersionDetails = false }) { Text("知道了") } },
        )
    }

    AccountPrivacyPageScaffold(
        title = "关于渔见",
        headerCenterY = 165.dp,
        onBack = onBack,
    ) {
        LazyColumn(
            modifier = Modifier
                .fillMaxSize()
                .testTag("about_yujian_screen"),
            contentPadding = PaddingValues(start = 19.dp, end = 19.dp, top = 40.dp, bottom = 32.dp),
            verticalArrangement = Arrangement.spacedBy(28.dp),
        ) {
            item(key = "about_brand_hero") {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clickable(enabled = rawVersion.isNotBlank()) { showVersionDetails = true }
                        .padding(vertical = 8.dp),
                    horizontalAlignment = Alignment.CenterHorizontally,
                ) {
                    Image(
                        painter = painterResource(R.drawable.kf00_ag22_brand_wordmark),
                        contentDescription = "渔见",
                        modifier = Modifier.size(width = 115.dp, height = 52.dp),
                        contentScale = ContentScale.Fit,
                    )
                    Image(
                        painter = painterResource(R.drawable.kf00_ag22_brand_stroke),
                        contentDescription = null,
                        modifier = Modifier
                            .offset(y = (-4).dp)
                            .size(width = 122.dp, height = 16.dp),
                        contentScale = ContentScale.Fit,
                    )
                    Spacer(Modifier.height(20.dp))
                    Text(
                        text = "拍照，收藏每次鱼获",
                        color = P1Colors.InkSecondary,
                        fontSize = 15.sp,
                        fontWeight = FontWeight.Normal,
                    )
                }
            }
            item(key = "about_legal_group") {
                SettingsCard {
                    SettingsRow(
                        title = "用户协议",
                        iconRes = R.drawable.p1_ic_book,
                        onClick = onUserAgreement,
                        testTag = "about_row_terms",
                    )
                    SettingsHairline()
                    SettingsRow(
                        title = "隐私政策",
                        iconRes = R.drawable.p1_ic_shield,
                        onClick = onPrivacyPolicy,
                        testTag = "about_row_privacy",
                    )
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
    AccountPrivacyPageScaffold(
        title = activeDoc.title,
        headerCenterY = null,
        onBack = onBack,
    ) {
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
                        modifier = Modifier
                            .heightIn(min = 48.dp)
                            .testTag("legal_tab_${tab.name.lowercase()}"),
                    )
                }
            }
            LazyColumn(
                state = activeListState,
                modifier = Modifier
                    .fillMaxSize()
                    .testTag("legal_document_list"),
                contentPadding = PaddingValues(19.dp, 12.dp, 19.dp, 32.dp),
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
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(horizontal = 16.dp, vertical = 12.dp),
                        )
                    }
                }
                item(key = "body_${selectedTab.name}") {
                    SettingsCard {
                        Column(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(20.dp),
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
        Column(
            Modifier
                .fillMaxWidth()
                .navigationBarsPadding()
                .verticalScroll(rememberScrollState())
                .padding(22.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp),
        ) {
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
        Column(
            Modifier
                .fillMaxWidth()
                .navigationBarsPadding()
                .verticalScroll(rememberScrollState())
                .padding(22.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp),
        ) {
            Text(rfTitle(119), color = DeepInk, fontSize = 20.sp, fontWeight = FontWeight.Bold)
            Text(rfBody(119), color = MutedInk, fontSize = 14.sp)
            error?.let { ErrorMessage(it) }
            YuJianPrimaryButton(
                text = if (loading) "正在保存" else if (error == null) rfAction(119) else rfAction(126),
                onClick = onEnable,
                loading = loading,
                enabled = !loading,
            )
            YuJianPrimaryButton(
                text = rfAction(119,true),
                enabled = !loading,
                onClick = onDismiss,
                modifier = Modifier.fillMaxWidth(),
            )
            Spacer(Modifier.height(8.dp))
        }
    }
}

@Composable
private fun ErrorMessage(message: String) {
    Text(
        text = message,
        color = P1Colors.WarningCoral,
        fontSize = 13.5.sp,
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(14.dp))
            .background(Color(0x189E432D))
            .padding(12.dp),
    )
}
