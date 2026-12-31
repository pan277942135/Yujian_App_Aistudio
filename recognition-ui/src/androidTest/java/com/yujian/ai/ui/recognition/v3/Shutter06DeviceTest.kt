package com.yujian.ai.ui.recognition.v3

import android.graphics.*
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.graphics.asAndroidBitmap
import androidx.test.platform.app.InstrumentationRegistry
import org.junit.Assert.*
import org.junit.Test
import java.io.File

class Shutter06DeviceTest {
    private val context=InstrumentationRegistry.getInstrumentation().targetContext
    @Test fun bothInputsRedrawAndOcclusion() {
        val orb=requireNotNull(SharedShutterAsset.load(context)).asAndroidBitmap()
        val out=File(context.cacheDir,"shutter06").apply { mkdirs() }
        for ((i,name) in listOf("mandarin","grass").withIndex()) {
            val input=File(context.cacheDir,"light03/$name.webp")
            if(!input.exists()) continue
            val photo=BitmapFactory.decodeFile(input.path)
            val w=if(i==0) 720 else 630
            val view=ScanViewport(w.toFloat(),700f,Offset(w*.5f,506f),160f)
            val art=Shutter06Draw()
            val bitmap=Bitmap.createBitmap(w,700,Bitmap.Config.ARGB_8888)
            val c=Canvas(bitmap)
            val ink=requireNotNull(InkRankBuilder.prepare(if(i==0) "鳜" else "长江草鱼", Typeface.DEFAULT_BOLD))
            val rect=Rect(w/2f-119,450f,w/2f+119,562f)
            assertEquals(0f,art.inkTime(ink,5216f,true),0f)
            assertTrue(art.inkTime(ink,5250f,true)>114f)
            assertTrue(art.inkTime(ink,5312f,true)<art.inkTime(ink,5380f,true))
            assertEquals(360f,art.inkTime(ink,5430f,true),0f)
            assertEquals(360f,art.inkTime(ink,5300f,false),0f)
            fun draw(f: Int,visible: Float=1f) {
                c.drawBitmap(photo,null,android.graphics.Rect(0,0,w,700),null)
                art.draw(c,view,f+3150f,f.toFloat(),orb,ink,rect,238f,112f,visible,false)
            }
            for(f in intArrayOf(0,310,760,1200,1960,2400,3160,4360,4409,4410,4411,4515,4590,4720,
                4926,5050,5145,5216,5430,5580,5680,5760,5950,6140,6200)) {
                draw(f)
                File(out,"$name-$f.png").outputStream().use { bitmap.compress(Bitmap.CompressFormat.PNG,100,it) }
                if(f==5145) {
                    val first=bitmap.copy(bitmap.config!!,false)
                    draw(f)
                    assertTrue(first.sameAs(bitmap))
                    assertTrue(art.festival.drawn[0]>0 && art.festival.drawn[1]>0)
                }
                if(f>=6140) assertEquals(0,art.festival.drawn.sum())
            }
            draw(5760,0f)
            assertEquals(0,art.festival.drawn.sum())
            assertFalse(art.water.crystal(c,null,0f,4090f))
        }
    }

    /** Compile and sample the real effect on a hardware recording canvas, not the software fallback. */
    @Test fun hardwareWaterOnBothBeds() {
        org.junit.Assume.assumeTrue(android.os.Build.VERSION.SDK_INT>=33)
        val out=File(context.cacheDir,"shutter06").apply { mkdirs() }
        val water=Shutter06Water()
        val width=680
        val height=212
        val reader=android.media.ImageReader.newInstance(width,height,PixelFormat.RGBA_8888,2,
            android.hardware.HardwareBuffer.USAGE_GPU_SAMPLED_IMAGE or android.hardware.HardwareBuffer.USAGE_GPU_COLOR_OUTPUT)
        val node=RenderNode("shutter06")
        val renderer=HardwareRenderer()
        node.setPosition(0,0,width,height)
        renderer.setSurface(reader.surface)
        renderer.setContentRoot(node)
        try {
            for(dark in listOf(false,true)) {
                val bed=Bitmap.createBitmap(width,height,Bitmap.Config.ARGB_8888)
                val ink=Paint()
                val src=Canvas(bed)
                for(i in 0 until width step 8) {
                    val gray=(if(dark) 24 else 130)+(i%16)*9
                    ink.color=Color.rgb(gray,gray+12,gray+20)
                    src.drawRect(i.toFloat(),0f,i+8f,height.toFloat(),ink)
                }
                for(age in listOf(0f,310f,760f,1200f,1960f,2400f)) {
                    val c=node.beginRecording()
                    c.drawBitmap(bed,0f,0f,null)
                    val sampled=water.refract(c,Offset(340f,26f),1f,age,-1f,bed,1f,1f,0f,0f,!dark)
                    node.endRecording()
                    assertTrue("RuntimeShader must be drawn",sampled)
                    renderer.createRenderRequest().setWaitForPresent(true).syncAndDraw()
                    requireNotNull(reader.acquireNextImage()).use { im ->
                        val buffer=requireNotNull(im.hardwareBuffer)
                        val pixels=buffer.use {
                            requireNotNull(Bitmap.wrapHardwareBuffer(it,ColorSpace.get(ColorSpace.Named.SRGB)))
                                .copy(Bitmap.Config.ARGB_8888,false)
                        }
                        assertEquals(bed.getPixel(8,8),pixels.getPixel(8,8))
                        var differences=0
                        for(i in 10 until width-10) {
                            if(pixels.getPixel(i,106)!=bed.getPixel(i,106)) differences++
                        }
                        assertTrue("expected a local crest",differences in 4..270)
                        File(out,"wave-$dark-$age.png").outputStream().use {
                            pixels.compress(Bitmap.CompressFormat.PNG,100,it)
                        }
                    }
                }
            }
        } finally {
            renderer.destroy()
            reader.close()
        }
    }
}
