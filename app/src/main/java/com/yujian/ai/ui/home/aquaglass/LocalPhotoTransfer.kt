package com.yujian.ai.ui.home.aquaglass

import android.content.Context
import com.yujian.ai.catches.RemoteCatch
import com.yujian.ai.ui.recognition.v3.LocalPhotoDimensionsReader
import com.yujian.ai.ui.recognition.v3.PhotoCompositionSpec
import com.yujian.ai.ui.recognition.v3.RealmArchive
import com.yujian.ai.ui.recorddetail.ResultPhotoCompositionStore
import java.io.File
import kotlinx.coroutines.*

internal data class PhotoReadKey(
    val token: String, val owner: String, val id: String, val client: String?, val version: String,
    val revision: Long, val bytes: Long, val modified: Long,
)

internal class DetailPhotoRead(
    val dimensions: LocalPhotoDimensionsReader.UprightDimensions?,
    val composition: PhotoCompositionSpec?,
    val digest: String?,
) {
    companion object {
        fun read(context: Context, owner: String, record: RemoteCatch, url: String?): DetailPhotoRead {
            val dims = LocalPhotoDimensionsReader.readFromUriOrPath(url)
            val saved = ResultPhotoCompositionStore.load(context,owner,record.id,record.clientRecordId,record.imageUrl)
            val file = File(record.imageUrl.removePrefix("file://"))
            val hash = if (file.isAbsolute && file.isFile && file.length() > 0L) try {
                ResultPhotoCompositionStore.content(file)
            } catch (_: java.io.IOException) { null }
            catch (_: IllegalArgumentException) { null } else null
            return DetailPhotoRead(dims,saved,hash)
        }
    }
}

/**
 * Only spans one local shared transition. Start the same reads during the
 * source draw and reverse animation. Never wait for a speculative result or
 * use it to acknowledge a draw. Ownership changes on the main thread.
 */
internal class LocalPhotoTransfer private constructor(
    private val context: Context, private val record: RemoteCatch, private val key: PhotoReadKey,
) {
    private var detail: DetailPhotoRead? = null
    private var home: RealmPage? = null
    private var job: Job? = null

    companion object {
        private fun identity(token: String, owner: String, r: RemoteCatch): PhotoReadKey? {
            if (!owner.startsWith("guest:")) return null
            val file = File(r.imageUrl.removePrefix("file://"))
            if (!file.isAbsolute || !file.isFile) return null
            return PhotoReadKey(token,owner,r.id,r.clientRecordId,r.imageUrl,
                RealmArchive.attachmentRevision(owner,r.id,r.clientRecordId).value,file.length(),file.lastModified())
        }

        fun start(context: Context, scope: CoroutineScope, session: CatchTransitionSession,
                  record: RemoteCatch): LocalPhotoTransfer? {
            if (session.fallbackFade || session.recordId != record.id || session.sourceVersion != record.imageUrl)
                return null
            val key = identity(session.token,session.ownerScope,record) ?: return null
            val transfer = LocalPhotoTransfer(context.applicationContext,record,key)
            transfer.job = scope.launch {
                transfer.detail = withContext(Dispatchers.IO) {
                    DetailPhotoRead.read(transfer.context,key.owner,record,key.version)
                }
            }
            return transfer
        }
    }

    fun detail(token: String, owner: String, r: RemoteCatch) =
        detail?.takeIf { key == identity(token,owner,r) }

    fun returning(scope: CoroutineScope) {
        job?.cancel()
        job = scope.launch {
            home = try { withContext(Dispatchers.IO) {
                RealmPage.load(context,key.owner,record,key.version,"")
            } } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (_: Exception) {
                null // A failed prefetch must still use the normal loader.
            }
        }
    }

    fun takeHome(token: String, owner: String, r: RemoteCatch): RealmPage? {
        val ready = home ?: return null
        if (record != r || key != identity(token,owner,r) || ready.image == null) return null
        home = null
        return ready
    }

    fun close() {
        job?.cancel()
        home?.release()
        home = null
        detail = null
    }
}
