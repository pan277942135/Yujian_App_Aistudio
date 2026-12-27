package com.yujian.ai

import android.os.SystemClock
import androidx.test.platform.app.InstrumentationRegistry
import com.yujian.ai.ai.RecognitionAttemptDeadline
import com.yujian.ai.ai.RecognitionModelIdentity
import com.yujian.ai.magictouch.runtime.MagicTouchProductionSegmenter
import com.yujian.ai.media.RecognitionImageStore
import java.io.File
import java.util.UUID
import kotlinx.coroutines.runBlocking
import org.junit.Assume.assumeTrue
import org.junit.Test

/** Private OFF annotations only. No UI result, no synthetic prompt, no bypass of production inference. */
class V101MaskInventoryTest {
    @Test fun rawInventory() = runBlocking {
        val job = InstrumentationRegistry.getArguments().getString("v101_inventory")
        assumeTrue(BuildConfig.V101_QA && job?.matches(Regex("[a-z0-9]{3,18}")) == true)
        val test = InstrumentationRegistry.getInstrumentation()
        val ctx = test.targetContext
        val app = ctx.applicationContext as YujianApplication
        val segmenter = MagicTouchProductionSegmenter(ctx,app.magicTouchRuntimeManager)
        val dir=File(ctx.cacheDir,"m0_$job")
        check(dir.mkdir())
        val index = File(dir,"index.tsv")
        val paths = listOf(
            "detector_case_b_night_flash.jpg", "", "kf00/f02_landscape.jpg", "kf00/v06_low_coverage.jpg",
            "performance/fishmask-demo/fish_crop.jpg", "performance/fishmask-demo/preset_catfish.jpg",
            "performance/fishmask-demo/preset_fish.jpg", "performance/fishmask-demo/preset_snakehead.jpg",
            "recognition_real_catch_fixture.jpg","test_catches/test_fish_01_catfish.jpg",
            "test_catches/test_fish_02_yellow_catfish.jpg","test_catches/test_fish_03_mandarin_fish.jpg",
            "test_catches/test_fish_04_mandarin_perch.jpg","yellow_catfish_cc_by_3_0.jpg")
        for (n in listOf(12,4,10,11,13,9,1,3,5,6,7,8,14)) {
            val id="Q"+n.toString().padStart(3,'0')
            try {
                val img=RecognitionImageStore.normalizeAsset(test.context,ctx,paths[n-1])
                val uid=UUID.randomUUID().toString()
                val start=SystemClock.uptimeMillis()
                val clock=RecognitionAttemptDeadline(startedAtUptimeMs=start,
                    timeoutMs=RecognitionAttemptDeadline.DEFAULT_TIMEOUT_MS)
                val result=app.recognitionPipeline.recognize(img.bitmap,onProgress={},modelIdentity=RecognitionModelIdentity(
                    sessionId=uid,attemptId=uid,imageId=img.imageId,photoSha256=img.photoSha256,
                    photoIdentity=img.photoIdentity,attemptDeadline=clock))
                val primary=result.assessment.primary
                val mask=if (primary != null && result.ready) segmenter.generate(img,primary.box,primary.confidence,
                    uid,uid,clock.remainingMs(SystemClock.uptimeMillis())) else null
                mask?.maskPngBytes?.copyToByteArray()?.let { File(dir,"$id.png").writeBytes(it) }
                index.appendText(listOf(id,img.photoIdentity?.sourceBytesSha256,img.photoSha256,result.status,
                    result.prediction?.top1?.speciesName,primary?.confidence,result.detectorRun.detections.size,
                    mask?.status,mask?.maskSha256,mask?.errorCode,SystemClock.uptimeMillis()-start).joinToString("\t")+"\n")
            } catch (e: Exception) {
                index.appendText("$id\tERROR\t${e.javaClass.simpleName}\n")
            }
        }
    }
}
