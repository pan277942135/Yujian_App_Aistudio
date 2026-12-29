package com.yujian.ai.ui.recognition.v3

import android.os.Handler
import android.os.Looper
import android.view.Choreographer
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import java.io.File
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith

/** Real VSYNC cadence with controlled gaps. This is clock evidence, not a visible-frame receipt. */
@RunWith(AndroidJUnit4::class)
class NaturalCadenceTest {
    private class Trial(val anchor:Long,val mode:String,val gap:Long) {
        val clock=FlowClock(0,7800)
        val foreground=ForegroundClock()
        val points=mutableListOf<String>()
        var seeded=0L
        var paused=false
        init {
            while(clock.position<anchor) {
                seeded+=16
                clock.advance(seeded,true)
            }
            check(clock.position==anchor)
        }
        fun callback(elapsed:Long) {
            val now=seeded+elapsed
            if (elapsed<gap) {
                if (mode=="NO_COMMIT") clock.advance(now,false)
                if (mode=="BACKGROUND" && !paused) {
                    foreground.visibility(false,seeded)
                    paused=true
                }
                return
            }
            if (points.size==11) return
            if (paused) {
                foreground.visibility(true,now)
                paused=false
            }
            val before=clock.position
            val p=clock.advance(foreground.time(now),true)
            points.add("$mode,$gap,$anchor,${points.size},$elapsed,$before,$p")
        }
    }

    @Test fun movingWaterFadesOnTheActualPhotoLayerOnly() {
        val image=android.graphics.Bitmap.createBitmap(420,935,android.graphics.Bitmap.Config.ARGB_8888)
        val canvas=android.graphics.Canvas(image)
        val transfer=PageTransfer(420f,510f,420f,935f)
        for (bottom in listOf(720,650,550,510)) {
            canvas.drawColor(android.graphics.Color.BLACK)
            val saved=canvas.saveLayer(0f,0f,420f,935f,null)
            canvas.drawColor(android.graphics.Color.WHITE)
            transfer.softenExit(canvas,420f,935f,bottom.toFloat(),if (bottom>550) .5f else 1f)
            canvas.restoreToCount(saved)
            fun light(y:Int) = android.graphics.Color.red(image.getPixel(200,y))
            assertTrue(light(bottom-100)==255)
            assertTrue(light(bottom-24) in 1..254)
            assertTrue(light(bottom-1)<10)
            assertTrue(light(bottom+1)==0)
        }
        image.recycle()
    }

    @Test fun realCallbacksAfterGap() {
        val trials=buildList {
            for (s in listOf(2300L,4080L,4810L,5613L,6010L,7030L)) {
                for (gap in listOf(500L,1800L)) {
                    add(Trial(s,"NO_COMMIT",gap))
                    add(Trial(s,"NO_CALLBACK",gap))
                }
                add(Trial(s,"BACKGROUND",25000L))
            }
        }
        val finished=CountDownLatch(1)
        Handler(Looper.getMainLooper()).post {
            val vsync=Choreographer.getInstance()
            vsync.postFrameCallback(object:Choreographer.FrameCallback {
                var start=0L
                override fun doFrame(frameTimeNanos:Long) {
                    if(start==0L) start=frameTimeNanos
                    val elapsed=(frameTimeNanos-start)/1000000
                    trials.forEach { it.callback(elapsed) }
                    when {
                        trials.all { it.points.size==11 } -> finished.countDown()
                        elapsed<45000 -> vsync.postFrameCallback(this)
                    }
                }
            })
        }
        assertTrue(finished.await(50,TimeUnit.SECONDS))
        val lines=trials.flatMap { it.points }
        File(InstrumentationRegistry.getInstrumentation().targetContext.filesDir,"cadence.csv")
            .writeText("mode,gap,anchor,index,elapsed,previousS,S\n"+lines.joinToString("\n")+"\n")
        for (line in lines) {
            val r=line.split(',')
            val before=r[5].toLong()
            val after=r[6].toLong()
            if (r[3]=="0") assertTrue(line,before==r[2].toLong())
            assertTrue(line,after-before in 0L..48L)
        }
    }
}
