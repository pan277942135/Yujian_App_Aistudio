package com.yujian.ai.ui.recognition.v3

import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.util.Log
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import java.io.File
import kotlin.math.*
import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.RunWith

/** Differential pixel readback on the real Android path, with a uniform private test source. */
@RunWith(AndroidJUnit4::class)
class FlowR2MainEdgeTest {
    @Test fun outsideOnly() {
        val folder=File(InstrumentationRegistry.getInstrumentation().targetContext.filesDir,"edge27")
        folder.mkdirs()
        val owner=ScanOwner("edge","projection","test","fixture",1)
        val source=Bitmap.createBitmap(240,320,Bitmap.Config.ARGB_8888).apply { eraseColor(0xff396e82.toInt()) }
        for((w,h) in listOf(694 to 1536,720 to 1280)) {
            val view=ScanViewport(w.toFloat(),h.toFloat())
            for((pw,ph) in listOf(696 to 928,928 to 696,1080 to 1080,240 to 320,1080 to 1920)) {
                val stage=ScanProjection.flow(owner,view,pw,ph)
                val plate=ScanPlate.prepare(stage,source)
                val renderer=if(stage.framed) WaitGlowRenderer(plate){ GlowStrips.cached } else null
                val image=Bitmap.createBitmap(w,h,Bitmap.Config.ARGB_8888)
                val canvas=Canvas(image)
                val old=IntArray(w*h)
                val now=IntArray(w*h)
                val peaks=mutableListOf<Int>()
                val r=stage.plane.clipRadius
                val box=stage.photo
                val prefix="$w-$pw-$ph"
                val inner=BooleanArray(w*h) { i ->
                    val dx=max(0f,abs(i%w+.5f-box.center.x)-box.width/2+r)
                    val dy=max(0f,abs(i/w+.5f-box.center.y)-box.height/2+r)
                    if (r<=2f) box.contains(androidx.compose.ui.geometry.Offset(i%w+.5f,i/w+.5f)) else dx*dx+dy*dy<(r-2f)*(r-2f)
                }
                for(s in listOf(0,1720,4810,5450)) {
                    canvas.drawColor(0xff06373c.toInt())
                    plate.draw(canvas,source)
                    image.getPixels(old,0,w,0,0,w,h)
                    renderer?.drawOutside(canvas,FlowR2MainLight.edgeClock(s.toFloat()),FlowR2MainLight.edgeAlpha(s.toFloat()))
                    image.getPixels(now,0,w,0,0,w,h)
                    var inside=0
                    var outside=0
                    var peak=-1
                    var maximum=0
                    for(i in now.indices) if(now[i]!=old[i]) {
                        if(inner[i]) inside++ else outside++
                        // Compare the emitted light, not the brightness of the static glass lip.
                        val intensity=Color.red(now[i])+Color.green(now[i])+Color.blue(now[i]) -
                            Color.red(old[i])-Color.green(old[i])-Color.blue(old[i])
                        if(intensity>maximum) { maximum=intensity; peak=i }
                    }
                    if(peak>=0) peaks+=peak
                    Log.i("Edge27","$prefix S=$s radius=$r inside=$inside outside=$outside peak=$peak")
                    File(folder,"$prefix-$s.png").outputStream().use {
                        image.compress(Bitmap.CompressFormat.PNG,100,it)
                    }
                    assertEquals(0,inside)
                    assertEquals(renderer!=null && s<5450,outside>0)
                }
                if(renderer!=null) assertEquals(3,peaks.distinct().size)
                image.recycle()
            }
        }
    }
}
