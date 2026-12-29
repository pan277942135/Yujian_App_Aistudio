package com.yujian.ai.ui.p1

import androidx.compose.runtime.staticCompositionLocalOf

enum class FlowR2VisualState { UNKNOWN, UNAVAILABLE, FAILED, PARTIAL, VERIFIED }

data class FlowR2VisualService(
    val state: FlowR2VisualState = FlowR2VisualState.UNKNOWN,
    val actionable: Boolean = false,
) {
    val ready get() = state == FlowR2VisualState.VERIFIED && actionable
}

/** Supplied per session. The read-only reconciliation action is deliberately separate from retry. */
data class FlowR2VisualServices(
    val registration: FlowR2VisualService = FlowR2VisualService(),
    val sync: FlowR2VisualService = FlowR2VisualService(),
    val confirmedLocalOnly: Int? = null,
    val checkSync: (() -> Unit)? = null,
) {
    fun register(published: Boolean) = published && registration.ready
    fun registerAndSync(published: Boolean) = register(published) && sync.ready

    fun syncCopy(summary: CatchSyncSummary): Pair<String, String?> {
        if (summary.status == CatchSyncStatus.SYNCING || summary.status == CatchSyncStatus.GUEST_LOCAL ||
            summary.status == CatchSyncStatus.ALL_CONFIRMED) return summary.label() to null
        if (sync.state == FlowR2VisualState.UNAVAILABLE) return "同步暂未开放" to null
        if (sync.state == FlowR2VisualState.PARTIAL && summary.canRetry && confirmedLocalOnly != null &&
            confirmedLocalOnly > 0 && confirmedLocalOnly == summary.unconfirmedCount) {
            return "这台手机上还有 $confirmedLocalOnly 条鱼获未同步" to if (sync.actionable) "重试同步" else null
        }
        return "暂时查不到同步结果" to if (checkSync != null) "重新检查" else null
    }
}

val LocalFlowR2VisualServices = staticCompositionLocalOf { FlowR2VisualServices() }

internal fun ProfileSaveOutcome.visualCopy(): Pair<String?, String?> = when {
    authExpired -> "请重新登录" to null
    uncertain -> "暂时查不到保存结果" to "重新检查"
    isNicknameSavedAvatarFailed -> "昵称已保存，头像上传失败" to "重试上传头像"
    isAvatarSavedNicknameFailed -> "头像已保存，昵称修改失败" to "重试保存昵称"
    nicknameAttempted && avatarAttempted && !hasAnySuccess -> "修改还没保存" to "重试保存"
    avatarAttempted && !avatarSaved -> "头像上传失败" to "重试上传头像"
    nicknameAttempted && !nicknameSaved -> "昵称修改失败" to "重试保存昵称"
    nicknameSaved && avatarSaved -> "昵称和头像已保存" to null
    nicknameSaved -> "昵称已保存" to null
    avatarSaved -> "头像已保存" to null
    else -> null to null
}
