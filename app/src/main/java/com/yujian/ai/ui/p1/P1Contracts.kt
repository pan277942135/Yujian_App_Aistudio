package com.yujian.ai.ui.p1

import com.yujian.ai.session.FirstSavePromptState

/**
 * P1 Account R3, First-Save R2, Settings & Privacy pure-Kotlin contracts.
 * Kept free of Android/Compose imports for fast deterministic JVM testing.
 */

enum class CatchSyncStatus {
    GUEST_LOCAL,
    SIGNED_IN_UNVERIFIED,
    SYNCING,
    PARTIAL_RETRY,
    ALL_CONFIRMED,
    UNAVAILABLE,
}

data class CatchSyncSummary(
    val status: CatchSyncStatus,
    val confirmedCount: Int = 0,
    val pendingCount: Int = 0,
    val failedCount: Int = 0,
    val lastError: String? = null,
) {
    val unconfirmedCount: Int get() = (pendingCount + failedCount).coerceAtLeast(0)
    val canRetry: Boolean get() = status == CatchSyncStatus.PARTIAL_RETRY && unconfirmedCount > 0

    fun label(): String = when (status) {
        CatchSyncStatus.GUEST_LOCAL -> if (pendingCount > 0) "仅保存在本机 · $pendingCount 条待同步" else "仅保存在本机"
        CatchSyncStatus.SIGNED_IN_UNVERIFIED -> "已登录 · 尚未核对云端记录"
        CatchSyncStatus.SYNCING -> if (pendingCount > 0) "正在同步 · 剩余 $pendingCount 条" else "正在同步"
        CatchSyncStatus.PARTIAL_RETRY -> "$unconfirmedCount 条尚未确认，仅重试未确认记录"
        CatchSyncStatus.ALL_CONFIRMED -> if (confirmedCount > 0) "已核对 $confirmedCount 条记录" else "已全部确认"
        CatchSyncStatus.UNAVAILABLE -> lastError?.takeIf(String::isNotBlank) ?: "暂无法核对同步状态"
    }
}

enum class SaveLandingDestination {
    HOME,
    MEMORY,
}

data class FirstSavePromptRequest(
    val guestId: String,
    val isLoggedIn: Boolean,
    val promptState: FirstSavePromptState,
    val destination: SaveLandingDestination,
    val isForeground: Boolean,
    val homePhotoLanded: Boolean,
    val hasVerifiedHomeCard: Boolean,
    val localCatchCount: Int,
    val correctionPromptVisible: Boolean,
    val otherModalVisible: Boolean,
)

enum class FirstSavePromptDecision {
    SHOW_INLINE,
    DEFER,
    SUPPRESS,
}

/**
 * Pure arbitration logic for the non-modal first-save inline prompt (F01).
 * Never interrupts MEMORY ("保存并补充"), never overlays S30 correction sheet,
 * and never triggers before real card/photo landing completes.
 */
object FirstSavePromptCoordinator {
    fun evaluate(request: FirstSavePromptRequest): FirstSavePromptDecision {
        if (request.isLoggedIn) return FirstSavePromptDecision.SUPPRESS
        if (request.promptState == FirstSavePromptState.CONSUMED ||
            request.promptState == FirstSavePromptState.EXPIRED
        ) {
            return FirstSavePromptDecision.SUPPRESS
        }
        if (request.destination == SaveLandingDestination.MEMORY) {
            return FirstSavePromptDecision.SUPPRESS
        }
        if (request.localCatchCount <= 0 || !request.hasVerifiedHomeCard) {
            return FirstSavePromptDecision.DEFER
        }
        if (!request.isForeground || !request.homePhotoLanded) {
            return FirstSavePromptDecision.DEFER
        }
        if (request.correctionPromptVisible || request.otherModalVisible) {
            return FirstSavePromptDecision.DEFER
        }
        return FirstSavePromptDecision.SHOW_INLINE
    }
}

enum class AuthMode {
    LOGIN,
    REGISTER,
}

enum class AuthOrigin {
    EMPTY_HOME,
    GUEST_MINE,
    FIRST_SAVE_PROMPT,
    SESSION_EXPIRED,
    SETTINGS,
}

data class AuthEntryContext(
    val initialMode: AuthMode = AuthMode.LOGIN,
    val origin: AuthOrigin = AuthOrigin.EMPTY_HOME,
    val localCatchCount: Int = 0,
    val previewPhotoRef: String? = null,
    val autoLoginFailedUsername: String? = null,
    val sessionExpiredNotice: String? = null,
) {
    val hasLocalCatches: Boolean get() = localCatchCount > 0

    fun title(mode: AuthMode): String = when (mode) {
        AuthMode.LOGIN -> "欢迎回来"
        AuthMode.REGISTER -> "创建账号"
    }

    fun subtitle(mode: AuthMode): String = when {
        autoLoginFailedUsername != null && mode == AuthMode.LOGIN ->
            "账号已创建，自动登录未完成，请使用刚才设置的密码登录"
        !hasLocalCatches && mode == AuthMode.LOGIN -> "登录后，随时查看你的鱼获"
        !hasLocalCatches && mode == AuthMode.REGISTER -> "用一个账号，留住你的钓鱼轨迹"
        localCatchCount == 1 && mode == AuthMode.LOGIN -> "将这条鱼获同步到已有账号"
        localCatchCount == 1 && mode == AuthMode.REGISTER -> "将这条鱼获同步到新账号"
        mode == AuthMode.LOGIN -> "将本机 $localCatchCount 条鱼获同步到已有账号"
        else -> "将本机 $localCatchCount 条鱼获同步到新账号"
    }

    fun primaryCta(mode: AuthMode): String = when {
        !hasLocalCatches && mode == AuthMode.LOGIN -> "登录"
        !hasLocalCatches && mode == AuthMode.REGISTER -> "注册并登录"
        mode == AuthMode.LOGIN -> "登录并同步"
        else -> "注册并同步"
    }
}

/** Handles both directions of partial profile save failure (S07). */
data class ProfileSaveOutcome(
    val nicknameAttempted: Boolean = false,
    val nicknameSaved: Boolean = false,
    val avatarAttempted: Boolean = false,
    val avatarSaved: Boolean = false,
    val authExpired: Boolean = false,
    val uncertain: Boolean = false,
    val nicknameError: String? = null,
    val avatarError: String? = null,
) {
    val hasAnySuccess: Boolean get() = nicknameSaved || avatarSaved
    val hasAnyFailure: Boolean get() = (nicknameAttempted && !nicknameSaved) || (avatarAttempted && !avatarSaved)
    val isNicknameSavedAvatarFailed: Boolean get() = nicknameSaved && avatarAttempted && !avatarSaved
    val isAvatarSavedNicknameFailed: Boolean get() = avatarSaved && nicknameAttempted && !nicknameSaved

    fun summaryMessage(): String? = when {
        authExpired -> "请重新登录。"
        uncertain -> "暂时查不到保存结果。"
        nicknameAttempted && avatarAttempted && !hasAnySuccess -> "头像和昵称都没保存成功。"
        isNicknameSavedAvatarFailed -> "昵称已保存，头像没更新。"
        isAvatarSavedNicknameFailed -> "头像已更新，昵称没保存。"
        avatarAttempted && !avatarSaved -> avatarError ?: "头像没更新。"
        nicknameAttempted && !nicknameSaved -> nicknameError ?: "昵称没保存。"
        nicknameSaved && avatarSaved -> "头像和昵称已更新。"
        else -> null
    }

    fun retryActionLabel(): String? = when {
        authExpired -> null
        uncertain -> "重新检查"
        nicknameAttempted && avatarAttempted && !hasAnySuccess -> "重新保存"
        avatarAttempted && !avatarSaved -> "重新上传头像"
        nicknameAttempted && !nicknameSaved -> "重新保存昵称"
        else -> null
    }
}

/**
 * Strict auth password policy aligned with P1.1 §2.2:
 * raw length 6..72 (no silent trim), rejecting whitespace-only passwords.
 */
fun isValidRegisterPassword(raw: String): Boolean = raw.length in 6..72 && raw.isNotBlank()

/** R3 portrait geometry rules: only NH07 gets transparent-margin zoom (120/88). */
object R3PortraitDefaults {
    const val NH07_INNER_SCALE = 120f / 88f
    const val USER_PHOTO_SCALE = 1f
    const val AUTH_SUCCESS_TOAST_MS = 1490L
    const val LOGIN_PLATE_TOP_REF_DP = 415f
    const val REGISTER_PLATE_TOP_REF_DP = 347f
    const val PLATE_BOTTOM_REF_DP = 831f
    const val EMPTY_AVATAR_TO_LOGIN_MS = 480
    const val FORM_SWITCH_MS = 330
    const val MINE_TRANSITION_MS = 380
    const val PHOTO_TO_AUTH_MS = 480
    const val PHOTO_RETURN_MS = 460
}

/** Honest privacy toggle representation: unknown/loading/error MUST NOT render as an OFF Switch. */
enum class PrivacyToggleState {
    LOADING,
    UNAVAILABLE,
    AUTH_EXPIRED,
    ERROR,
    ENABLED,
    DISABLED,
}

fun resolvePrivacyToggleState(
    loading: Boolean,
    enabledValue: Boolean?,
    readStatusCode: Int?,
    unavailable: Boolean = false,
): PrivacyToggleState = when {
    loading && enabledValue == null -> PrivacyToggleState.LOADING
    enabledValue == true -> PrivacyToggleState.ENABLED
    enabledValue == false -> PrivacyToggleState.DISABLED
    readStatusCode == 401 -> PrivacyToggleState.AUTH_EXPIRED
    unavailable -> PrivacyToggleState.UNAVAILABLE
    else -> PrivacyToggleState.ERROR
}

fun PrivacyToggleState.showsInteractiveSwitch(): Boolean =
    this == PrivacyToggleState.ENABLED || this == PrivacyToggleState.DISABLED

/** Guest empty-home avatar display rule (A16): never fake isLoggedIn, never show login pill. */
enum class EmptyHomeAvatarMode {
    HIDDEN_RESOLVING,
    GUEST_NH07,
    MEMBER_PROFILE,
}

fun resolveEmptyHomeAvatarMode(
    isLoggedIn: Boolean,
    isResolving: Boolean,
    allowGuestEntry: Boolean,
): EmptyHomeAvatarMode = when {
    isLoggedIn -> EmptyHomeAvatarMode.MEMBER_PROFILE
    isResolving -> EmptyHomeAvatarMode.HIDDEN_RESOLVING
    allowGuestEntry -> EmptyHomeAvatarMode.GUEST_NH07
    else -> EmptyHomeAvatarMode.HIDDEN_RESOLVING
}

/** One-shot auth success receipt displayed on the target screen (~1490ms), separate from sync status. */
data class AuthSuccessReceipt(
    val eventId: Long,
    val message: String,
    val durationMs: Long = R3PortraitDefaults.AUTH_SUCCESS_TOAST_MS,
) {
    companion object {
        fun loggedIn(eventId: Long) = AuthSuccessReceipt(eventId = eventId, message = "已登录")
        fun registered(eventId: Long) = AuthSuccessReceipt(eventId = eventId, message = "账号已创建")
    }
}

/** Scoped migration unlock guard so stale callbacks cannot unlock a different owner or session generation. */
data class MigrationLockToken(
    val ownerScope: String,
    val sessionGeneration: Long,
    val requestId: Long,
) {
    fun matches(otherOwnerScope: String, otherGeneration: Long, otherRequestId: Long): Boolean =
        ownerScope == otherOwnerScope &&
            sessionGeneration == otherGeneration &&
            requestId == otherRequestId
}

/** Legal copy registry — never renders LEGAL COPY REVIEW REQUIRED to end users. */
enum class LegalTab(val label: String) {
    TERMS("用户协议"),
    PRIVACY("隐私政策"),
    RIGHTS("隐私说明与权益"),
}

enum class LegalCopyStatus {
    REVIEW_PENDING,
    PUBLISHED,
}

data class LegalDocumentContent(
    val tab: LegalTab,
    val status: LegalCopyStatus,
    val title: String,
    val notice: String,
    val paragraphs: List<String>,
)

object LegalDocumentCatalog {
    val registrationAvailable: Boolean get() = listOf(LegalTab.TERMS, LegalTab.PRIVACY).all {
        documentFor(it).status == LegalCopyStatus.PUBLISHED
    }

    fun documentFor(tab: LegalTab): LegalDocumentContent = when (tab) {
        LegalTab.TERMS -> LegalDocumentContent(
            tab = tab,
            status = LegalCopyStatus.REVIEW_PENDING,
            title = "用户协议",
            notice = "正式协议文本正在法务复核中，当前展示为说明摘要，不影响本机记录使用。",
            paragraphs = listOf(
                "渔见提供拍照识鱼、本机鱼获记录及可选的账号同步服务。你可以不登录先在本机保存鱼获。",
                "使用账号功能时，请妥善保管账号和密码，并确保上传内容合法、真实。",
                "如需查阅完整生效版本，请在正式文本发布后返回本页查看。",
            ),
        )
        LegalTab.PRIVACY -> LegalDocumentContent(
            tab = tab,
            status = LegalCopyStatus.REVIEW_PENDING,
            title = "隐私政策",
            notice = "正式隐私政策正在法务复核中，以下仅列明当前已核实的权限与数据处理边界。",
            paragraphs = listOf(
                "拍照与相册：仅在你主动发起识鱼或更换头像时读取所选图片，不使用宽泛存储权限。",
                "位置权限：仅在你主动选择“使用当前位置”时请求系统位置权限，拒绝不影响识鱼和保存。",
                "AI 模型改进：默认关闭。仅在你明确开启并确认后，才会在纠错时提交鱼体局部裁切和确认鱼种；你可随时在“数据与隐私”中撤回。",
            ),
        )
        LegalTab.RIGHTS -> LegalDocumentContent(
            tab = tab,
            status = LegalCopyStatus.REVIEW_PENDING,
            title = "隐私说明与权益",
            notice = "账号注销与数据导出等在线办理能力将在后端接口核验后开放。",
            paragraphs = listOf(
                "知情与撤回：你可以在“数据与隐私”中查看 AI 模型改进开关状态并随时关闭，关闭后不再提交新的纠错样本。",
                "权限管理：位置与相机权限可随时通过系统应用设置撤回。",
                "本机记录：退出账号不会删除本机游客记录，已确认同步的云端记录仍保留在对应账号中。",
            ),
        )
    }
}

/** Backend capability availability gate for unverified P1 services (S20–S25, S27–S29). */
enum class P1CapabilityAvailability {
    LIVE_VERIFIED,
    UNVERIFIED_OFFLINE,
}

enum class EmailFlowStep {
    ENTER_EMAIL,
    VERIFY_CODE,
    COMPLETE,
}

data class EmailBindingState(
    val availability: P1CapabilityAvailability = P1CapabilityAvailability.UNVERIFIED_OFFLINE,
    val step: EmailFlowStep = EmailFlowStep.ENTER_EMAIL,
    val email: String = "",
    val code: String = "",
    val cooldownSeconds: Int = 0,
    val submitting: Boolean = false,
    val error: String? = null,
) {
    val canRequestCode: Boolean
        get() = availability == P1CapabilityAvailability.LIVE_VERIFIED &&
            !submitting && cooldownSeconds == 0 && isValidEmailFormat(email)

    val canConfirmCode: Boolean
        get() = availability == P1CapabilityAvailability.LIVE_VERIFIED &&
            !submitting && isValidOtpCode(code)
}

enum class RecoveryStep {
    ENTER_EMAIL,
    VERIFY_CODE,
    RESET_PASSWORD,
    DONE,
}

data class PasswordRecoveryState(
    val availability: P1CapabilityAvailability = P1CapabilityAvailability.UNVERIFIED_OFFLINE,
    val step: RecoveryStep = RecoveryStep.ENTER_EMAIL,
    val email: String = "",
    val code: String = "",
    val cooldownSeconds: Int = 0,
    val submitting: Boolean = false,
    val error: String? = null,
) {
    val canAdvance: Boolean
        get() = availability == P1CapabilityAvailability.LIVE_VERIFIED && !submitting && when (step) {
            RecoveryStep.ENTER_EMAIL -> isValidEmailFormat(email) && cooldownSeconds == 0
            RecoveryStep.VERIFY_CODE -> isValidOtpCode(code)
            RecoveryStep.RESET_PASSWORD -> true
            RecoveryStep.DONE -> false
        }
}

enum class DeletionStep {
    IMPACT_SUMMARY,
    VERIFY_IDENTITY,
    FINAL_CONFIRM,
    PROCESSING,
    COMPLETED,
}

data class AccountDeletionState(
    val availability: P1CapabilityAvailability = P1CapabilityAvailability.UNVERIFIED_OFFLINE,
    val step: DeletionStep = DeletionStep.IMPACT_SUMMARY,
    val acknowledgedImpact: Boolean = false,
    val confirmationInput: String = "",
    val reauthVerified: Boolean = false,
    val error: String? = null,
) {
    val canProceedToVerify: Boolean get() = acknowledgedImpact
    val canSubmitDeletion: Boolean
        get() = availability == P1CapabilityAvailability.LIVE_VERIFIED &&
            acknowledgedImpact &&
            reauthVerified &&
            confirmationInput.trim() == "注销"
}

interface EmailVerificationAdapter {
    val availability: P1CapabilityAvailability
    suspend fun requestCode(email: String, purpose: String): Result<Int>
    suspend fun verifyCode(email: String, code: String, purpose: String): Result<Unit>
}

interface AccountDeletionAdapter {
    val availability: P1CapabilityAvailability
    suspend fun submitDeletion(reauthToken: String): Result<Unit>
}

private val EMAIL_REGEX = Regex("^[^\\s@]+@[^\\s@]+\\.[^\\s@]+$")
private val OTP_REGEX = Regex("^[0-9]{6}$")

fun isValidEmailFormat(raw: String): Boolean = EMAIL_REGEX.matches(raw.trim())
fun isValidOtpCode(raw: String): Boolean = OTP_REGEX.matches(raw.trim())
