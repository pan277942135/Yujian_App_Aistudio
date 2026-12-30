package com.yujian.ai.ui.recognition.v3

import android.content.Context
import android.os.SystemClock
import androidx.compose.ui.geometry.Rect
import com.yujian.ai.ai.FishDetection
import com.yujian.ai.ai.subject.FishSubjectResult
import com.yujian.ai.model.SelectedImage
import com.yujian.ai.ui.recognition.realm.FishRealmRuntime
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.isActive

/** Explicit rebuild of a missing local asset only. No replay, fake receipt or result-page claim. */
object RealmRecovery {
    suspend fun prepare(context: Context, selected: SelectedImage, session: String, attempt: String,
                        primary: FishDetection, detections: List<FishDetection>,
                        subject: FishSubjectResult, width: Int, height: Int): RealmMaster {
        val owner = selected.scanOwner(session,attempt)
        val photo = selected.bitmap
        val geometry = requireNotNull(subject.geometry)
        val contour = requireNotNull(subject.trustedContourGeometry)
        val binary = requireNotNull(subject.immutableBinaryMask)
        val png = subject.maskPngBytes?.copyToByteArray()
        val roi = geometry.normalizedRoi()
        require(contour.isComplete() && geometry.photoIdentity == selected.photoIdentity &&
            geometry.maskSha256 == subject.maskSha256 && geometry.runtimeGeneration == subject.runtimeGeneration &&
            Rect(roi.x1,roi.y1,roi.x2,roi.y2) == Rect(0f,0f,1f,1f))
        require(ScanAssetLink.firstFailure(geometry,png,owner,photo.width,photo.height,contour) == null)
        val asset = requireNotNull(FishScanRenderAssetFactory.prepare(photo,png,contour,Rect(0f,0f,1f,1f),
            binary,samplerPath=selected.filePath,samplerRotationDegrees=selected.sourceOrientationDegrees))
        val bytes = binary.copyToByteArray()
        val decision = try {
            NaturalCapture.evaluate(asset,primary,detections,subject.productionEvidence?.detectorBbox,bytes)
        } finally { bytes.fill(0) }
        val job = currentCoroutineContext()
        val input = requireNotNull(MotionInput.prepare(owner,photo,asset,geometry.maskSha256,primary,
            detections,decision) { !job.isActive })
        require(input.support.independent)
        job.ensureActive()
        val scene = requireNotNull(FishRealmRuntime.recoveryScene(context,attempt,SystemClock.uptimeMillis(),
            width,height))
        val projection = ScanProjection.flow(owner,ScanViewport(width.toFloat(),height.toFloat()),photo.width,photo.height)
        return requireNotNull(RealmMaster.build(projection,asset,scene,input.maskSha,input)).also {
            require(it.canArchive && it.proof != null)
            it.encodeBase()
        }
    }
}
