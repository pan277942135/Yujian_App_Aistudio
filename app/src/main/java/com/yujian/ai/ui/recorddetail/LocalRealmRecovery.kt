package com.yujian.ai.ui.recorddetail

import android.content.Context
import android.net.Uri
import android.os.SystemClock
import com.yujian.ai.YujianApplication
import com.yujian.ai.ai.RecognitionAttemptDeadline
import com.yujian.ai.ai.RecognitionModelIdentity
import com.yujian.ai.catches.GuestCatchRepository
import com.yujian.ai.catches.RemoteCatch
import com.yujian.ai.magictouch.runtime.MagicTouchProductionSegmenter
import com.yujian.ai.media.RecognitionImageStore
import com.yujian.ai.session.UserSessionManager
import com.yujian.ai.ui.recognition.v3.RealmMaster
import com.yujian.ai.ui.recognition.v3.RealmRecovery
import com.yujian.ai.ui.screens.RecognitionSubjectAttemptRunner
import java.io.File
import java.util.UUID
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.withContext

/** A user-requested, device-only operation. Never enters saveCatch or modifies the A plan. */
internal suspend fun recoverLocalRealm(context: Context, owner: String, record: RemoteCatch,
                                       width: Int, height: Int): String = withContext(Dispatchers.IO) {
    val app = context.applicationContext as YujianApplication
    val session = UserSessionManager(app)
    val generation = session.currentGeneration()
    val client = requireNotNull(record.clientRecordId)
    val db = RealmMaster.archive(app)
    val repo = GuestCatchRepository(app)
    suspend fun verified(): File {
        currentCoroutineContext().ensureActive()
        check(session.current() == null && owner == "guest:" + session.guestId() && session.isGenerationCurrent(generation))
        return repo.verifiedPhoto(record)
    }
    val source = verified()
    val digest = ResultPhotoCompositionStore.content(source)
    if (db.resolve(owner,record.id,client,record.imageUrl) != null) {
        return@withContext "已找到存档，正在重新读取"
    }
    val image = RecognitionImageStore.normalize(app,Uri.fromFile(source),"gallery")
    try {
        val sid = "local-rebuild-v1-" + UUID.randomUUID()
        val attempt = UUID.randomUUID().toString()
        val deadline = RecognitionAttemptDeadline(SystemClock.uptimeMillis())
        val identity = RecognitionModelIdentity(sessionId=sid,attemptId=attempt,imageId=image.imageId,
            photoSha256=image.photoSha256,photoIdentity=image.photoIdentity,attemptDeadline=deadline)
        val result = app.recognitionPipeline.recognize(image.bitmap,{},identity)
        val primary = result.assessment.primary ?: return@withContext "没有找到可独立展示的鱼体，已保留原照"
        val runner = RecognitionSubjectAttemptRunner(this,MagicTouchProductionSegmenter(app,app.magicTouchRuntimeManager))
        val subject = runner.request(image,primary.box,primary.confidence,sid,attempt,deadline) { _,_ -> }.await()
        val master = try {
            RealmRecovery.prepare(app,image,sid,attempt,primary,result.detectorRun.detections,subject,width,height)
        } catch (_: IllegalArgumentException) {
            return@withContext "鱼体或场景未通过复核，已保留原照"
        }
        check(ResultPhotoCompositionStore.content(verified()) == digest)
        master.stage(app,owner,client,master.spec.owner,source)
        check(ResultPhotoCompositionStore.content(verified()) == digest)
        checkNotNull(db.resolve(owner,record.id,client,record.imageUrl))
        "已从本机原照重建鱼境"
    } finally {
        val temporary = File(image.filePath)
        if (temporary.canonicalPath.startsWith(app.cacheDir.canonicalPath + File.separator)) temporary.delete()
    }
}
