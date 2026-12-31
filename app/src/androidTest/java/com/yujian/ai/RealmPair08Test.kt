package com.yujian.ai

import android.graphics.Bitmap
import android.net.Uri
import android.os.SystemClock
import androidx.test.platform.app.InstrumentationRegistry
import com.yujian.ai.ai.RecognitionAttemptDeadline
import com.yujian.ai.ai.RecognitionModelIdentity
import com.yujian.ai.magictouch.runtime.MagicTouchProductionSegmenter
import com.yujian.ai.media.RecognitionImageStore
import com.yujian.ai.ui.recognition.v3.RealmRecovery
import com.yujian.ai.ui.screens.RecognitionSubjectAttemptRunner
import java.io.File
import java.util.UUID
import kotlinx.coroutines.runBlocking
import org.junit.Assume.assumeTrue
import org.junit.Test

/** Isolated, opt-in production detector and segmentation replay. Never stage a business record. */
class RealmPair08Test {
    @Test fun bothInstances() = runBlocking {
        val app=InstrumentationRegistry.getInstrumentation().targetContext.applicationContext as YujianApplication
        val dir=File(app.cacheDir,"pair08")
        val file=File(dir,"input.jpg")
        assumeTrue(BuildConfig.DEBUG && file.isFile && InstrumentationRegistry.getArguments().getString("pair08")=="yes")
        val selected=RecognitionImageStore.normalize(app,Uri.fromFile(file),"gallery")
        val sid=UUID.randomUUID().toString()
        val identity=RecognitionModelIdentity(sessionId=sid,attemptId=sid,imageId=selected.imageId,
            photoSha256=selected.photoSha256,photoIdentity=selected.photoIdentity,
            attemptDeadline=RecognitionAttemptDeadline(SystemClock.uptimeMillis()))
        val result=app.recognitionPipeline.recognize(selected.bitmap,{},identity)
        val boxes=result.detectorRun.detections
        check(boxes.size==2)
        val segmenter=MagicTouchProductionSegmenter(app,app.magicTouchRuntimeManager)
        val failures=mutableListOf<String>()
        for((i,target) in boxes.sortedBy{it.box.x1}.withIndex()){
            val id=UUID.randomUUID().toString()
            val name=if(i==0) "left" else "right"
            val clock=RecognitionAttemptDeadline(SystemClock.uptimeMillis())
            val runner=RecognitionSubjectAttemptRunner(this,segmenter)
            val subject=runner.request(selected,target.box,target.confidence,sid,id,clock){_,_->}.await()
            subject.maskPngBytes?.copyToByteArray()?.let { File(dir,"$name-m0.png").writeBytes(it) }
            File(dir,"$name-box").writeText(boxes.toString())
            try {
                val master=RealmRecovery.prepare(app,selected,sid,id,target,
                    if(i==0) boxes.reversed() else boxes,subject,720,1600)
                val s=master.spec
                File(dir,"$name-meta").writeText(listOf(s.uprightWidth,s.uprightHeight,s.cut.left,s.cut.top).joinToString(" "))
                File(dir,"$name.png").outputStream().use{ check(master.raw.compress(Bitmap.CompressFormat.PNG,100,it)) }
                check(s.owner.attempt==id && s.maskSha==subject.maskSha256)
            } catch(e:IllegalArgumentException) {
                failures.add(name+" "+e.javaClass.simpleName)
            }
        }
        check(failures.isEmpty()){failures.toString()}
    }
}
