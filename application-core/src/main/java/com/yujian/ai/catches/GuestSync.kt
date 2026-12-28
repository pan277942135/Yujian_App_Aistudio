package com.yujian.ai.catches

enum class SyncStage { CLAIM, CAPABILITY, SOURCE, LOOKUP, UPLOAD, SAVE, DETAIL, MEDIA, ATTACHMENTS, MAPPING, DONE }
enum class SyncAction { CHECK, RETRY, DETAILS, VIEW }

data class GuestSyncResult(
    val confirmed: Int = 0,
    val missing: Int = 0,
    val damaged: Int = 0,
    val failure: SyncStage? = null,
    val status: Int? = null,
) {
    val action get() = when {
        failure != null -> SyncAction.CHECK
        missing > 0 -> SyncAction.RETRY
        damaged > 0 -> SyncAction.DETAILS
        else -> SyncAction.VIEW
    }
    val message get() = when (action) {
        SyncAction.CHECK -> "暂时查不到同步结果"
        SyncAction.DETAILS -> "有 $damaged 条鱼获的照片暂时打不开"
        SyncAction.RETRY -> if (confirmed == 0) "$missing 条鱼获还没同步，鱼获还在这台手机上。"
            else "已同步 $confirmed 条，还有 ${missing + damaged} 条"
        SyncAction.VIEW -> "$confirmed 条鱼获已同步"
    }
    val button get() = when (action) {
        SyncAction.CHECK -> "重新检查"
        SyncAction.RETRY -> if (confirmed > 0) "只重试未同步项" else "重试同步"
        SyncAction.DETAILS -> "查看详情"
        SyncAction.VIEW -> "查看鱼获"
    }
}

/** Tests replace the transport only. Source validation, journal, retry and reconciliation stay live. */
internal interface GuestSyncApi {
    suspend fun capabilities()
    suspend fun lookup(id: String): RemoteCatch?
    suspend fun upload(record: RemoteCatch): UploadedCatchImage
    suspend fun save(record: RemoteCatch, upload: UploadedCatchImage): RemoteCatch
    suspend fun detail(id: String): RemoteCatch
    suspend fun media(record: RemoteCatch)
}
