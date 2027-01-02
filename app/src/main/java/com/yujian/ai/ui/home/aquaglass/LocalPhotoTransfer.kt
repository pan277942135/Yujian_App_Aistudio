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
            var verified: String? = null
            val saved = ResultPhotoCompositionStore.load(context,owner,record.id,record.clientRecordId,record.imageUrl) {
                verified = it
            }
            val file = File(record.imageUrl.removePrefix("file://"))
            val hash = verified ?: if (file.isAbsolute && file.isFile && file.length() > 0L) try {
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

    fun retain(page: RealmPage) {
        if (page.record != record || key.revision != page.attachmentRevision || home != null) return
        home = page.forReturn()
    }

    // Check the bytes while contracting. If the check is still in flight the
    // receiving card joins it instead of launching another decode of the same file.
    private var verification: Deferred<Boolean>? = null

    fun returning(scope: CoroutineScope) {
        val page = home ?: return
        verification = scope.async(Dispatchers.IO) {
            try {
                val file = File(key.version.removePrefix("file://"))
                var verified: String? = null
                val current = ResultPhotoCompositionStore.load(context,key.owner,key.id,key.client,key.version) {
                    verified = it
                }
                page.composition == current &&
                    page.sourceDigest == (verified ?: ResultPhotoCompositionStore.content(file))
            } catch (_: java.io.IOException) { false }
            catch (_: IllegalArgumentException) { false }
        }
    }

    suspend fun takeHome(token: String, owner: String, r: RemoteCatch): RealmPage? {
        val ready = home ?: return null
        if (record != r || key != identity(token,owner,r)) return null
        val valid = try { verification?.await() == true } catch (_: CancellationException) {
            currentCoroutineContext().ensureActive()
            false
        }
        if (!valid || home !== ready || ready.image?.isRecycled != false ||
            key != identity(token,owner,r)) return null
        home = null
        if (com.yujian.ai.BuildConfig.DEBUG) android.util.Log.d("Detail051","card:verified")
        return ready
    }

    fun close() {
        verification?.cancel()
        job?.cancel()
        home?.release()
        home = null
        detail = null
    }
}
