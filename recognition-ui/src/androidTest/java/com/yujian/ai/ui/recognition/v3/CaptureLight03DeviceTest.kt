package com.yujian.ai.ui.recognition.v3

import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Canvas
import android.graphics.Color
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.PathMeasure
import androidx.test.platform.app.InstrumentationRegistry
import org.junit.Assert.*
import org.junit.Test
import java.io.File
import kotlin.math.*

/** Real Android raster output. Optional private fixture files never enter either APK. */
class CaptureLight03DeviceTest {
    private val context=InstrumentationRegistry.getInstrumentation().targetContext
    private val folder=File(context.cacheDir,"light03").apply { mkdirs() }
    private val owner=ScanOwner("fixture","1","photo","digest",1)
    private val view=ScanViewport(720f,1600f,safeTop=42f)
    private fun save(image:Bitmap,name:String) {
        File(folder,"$name.png").outputStream().use { image.compress(Bitmap.CompressFormat.PNG,100,it) }
    }

    @Test fun rasterAndInverse() {
        val src=Bitmap.createBitmap(12,12,Bitmap.Config.ARGB_8888).apply { eraseColor(Color.MAGENTA) }
        val views=listOf(ScanViewport(694f,1536f), ScanViewport(720f,1280f),
            ScanViewport(720f,1600f,safeTop=42f,safeLeft=9f,safeRight=13f))
        for (view in views) {
            val out=Bitmap.createBitmap(view.width.toInt(),view.height.toInt(),Bitmap.Config.ARGB_8888)
            val canvas=Canvas(out)
            val w=view.protection.width.toInt()
            val h=view.protection.height.toInt()
            for ((pw,ph) in listOf(696 to 928,928 to 696,1080 to 1080,240 to 320,1080 to 1920,
                1920 to 1080,3000 to 120,60 to 1800,696 to 928,1440 to 1920,941 to 1672,w to h,w to (h+2))) {
                val stage=ScanProjection.flow(owner,view,pw,ph)
                val bound=ScanProjection.bind(owner,pw,ph,stage.plane)
                val b=stage.photo
                val r=stage.radius
                assertEquals(b,bound.photo)
                assertEquals(b,stage.plane.outer)
                canvas.drawColor(Color.GREEN)
                ScanPlate.prepare(stage,src).draw(canvas,src)
                for (i in 0..64) {
                    val k=i/64f
                    val theta=k*PI/2
                    val sample=Offset(k*pw,(1f-k)*ph)
                    val back=bound.windowToSource.map(stage.sourceToWindow.map(sample))
                    assertTrue((back-sample).getDistance()<.01f)
                    for (sx in listOf(-1,1)) for (sy in listOf(-1,1)) {
                        val x=b.center.x+sx*(b.width*.5f-r)
                        val y=b.center.y+sy*(b.height*.5f-r)
                        fun pixel(dx:Float,dy:Float):Boolean {
                            val px=out.getPixel(dx.toInt(),dy.toInt())
                            return Color.red(px)>230 && Color.blue(px)>230 && Color.green(px)<30
                        }
                        fun onArc(dist:Float)=pixel(x+sx*dist*cos(theta).toFloat(),y+sy*dist*sin(theta).toFloat())
                        if (stage.framed && r>4f) {
                            assertFalse(onArc(r+3f))
                            assertTrue(onArc(r-3f))
                            assertTrue(pixel(b.center.x+(x-b.center.x)*k,y+sy*(r-3f)))
                            assertTrue(pixel(x+sx*(r-3f),b.center.y+(y-b.center.y)*k))
                            assertFalse(pixel(b.center.x+(x-b.center.x)*k,y+sy*(r+3f)))
                            assertFalse(pixel(x+sx*(r+3f),b.center.y+(y-b.center.y)*k))
                        }
                    }
                }
                android.util.Log.i("Edge27","matrix=$pw/$ph view=$view photo=$b radius=$r scale=${stage.sourceToWindow.scale}")
            }
        }
    }

    @Test fun cornersAndMask() {
        val photo=Bitmap.createBitmap(240,320,Bitmap.Config.ARGB_8888).apply { eraseColor(Color.MAGENTA) }
        val stage=ScanProjection.flow(owner,view,240,320)
        val plate=ScanPlate.prepare(stage,photo)
        val out=Bitmap.createBitmap(720,1600,Bitmap.Config.ARGB_8888)
        val c=Canvas(out)
        c.drawColor(Color.BLUE)
        plate.draw(c,photo)
        val b=stage.photo
        for (x in listOf(b.left+3,b.right-3)) for(y in listOf(b.top+3,b.bottom-3)) {
            assertNotEquals(Color.MAGENTA,out.getPixel(x.toInt(),y.toInt()))
        }
        val cut=Bitmap.createBitmap(20,20,Bitmap.Config.ARGB_8888)
        val corner=Rect(0f,0f,20f,20f)
        assertSame(plate,plate.protect(photo,cut,corner))
        cut.setPixel(0,0,Color.WHITE)
        val restored=plate.protect(photo,cut,corner)
        assertEquals(0f,restored.stage.radius,0f)
        assertTrue(restored.stage.framed)
        assertSame(plate.display,restored.display)
        assertEquals(stage.photo,restored.stage.photo)
        restored.draw(c,photo)
        assertEquals(Color.MAGENTA,out.getPixel((b.left+3).toInt(),(b.top+3).toInt()))
        WaitGlowRenderer(restored){GlowStrips.cached}.drawOutside(c,1500,1f)
        val v=ScanViewport(420f,935f)
        val full=ScanProjection.flow(owner,v.copy(promptHalfHeight=v.promptY-704f),420,704)
        assertFalse(full.framed)
        assertTrue(FlowBeams(full,PathMeasure()).rays.isEmpty())
        assertTrue(FlowBeams(stage,PathMeasure()).rays.isEmpty())
    }

    @Test fun actualArtworkFadeAndRealmIndependence() {
        val src=Bitmap.createBitmap(16,16,Bitmap.Config.ARGB_8888).apply { eraseColor(Color.BLACK) }
        val target=Bitmap.createBitmap(694,1536,Bitmap.Config.ARGB_8888)
        val mark=Bitmap.createBitmap(8,8,Bitmap.Config.ARGB_8888).apply { eraseColor(Color.WHITE) }
        val c=Canvas(target)
        c.drawColor(Color.BLACK)
        FlowR2MainSurround(src,ScanViewport(694f,1536f),mark).draw(c)
        for ((y,alpha) in listOf(980 to 1f,1050 to 14f/15,1185 to 1f/15,1240 to 0f))
            assertEquals(alpha,Color.red(target.getPixel(347,y))/255f,.02f)
        val scenes=com.yujian.ai.ui.recognition.realm.RealmPairs.current
        val picker=com.yujian.ai.ui.recognition.realm.FishRealmSelector
        val before=List(5) { picker.pick(scenes,(it+.5f)/5) }
        assertEquals(5,before.distinct().size)
        for (key in WaterLight.entries) {
            val ticket=CaptureBackdrop(key)
            val bitmap=requireNotNull(ticket.prepare(context.assets,true))
            assertEquals(key,ticket.effective)
            assertEquals(key.width,bitmap.width)
            assertEquals(key.height,bitmap.height)
            val field=FlowR2MainSurround(src,ScanViewport(694f,1536f),bitmap)
            c.drawColor(Color.CYAN)
            field.draw(c)
            save(target,"bg$key")
            assertEquals(before,List(5) { picker.pick(scenes,(it+.5f)/5) })
            val strip=IntArray(694*(1536-1240))
            target.getPixels(strip,0,694,0,1240,694,296)
            assertTrue(strip.all { it==Color.CYAN })
        }
    }

    @Test fun opticalContinuity() {
        for (name in listOf("mandarin","grass")) {
            val path=Path()
            val file=File(folder,"$name.webp")
            val input=if(file.exists()) BitmapFactory.decodeFile(file.path) else
                Bitmap.createBitmap(240,320,Bitmap.Config.ARGB_8888).apply { eraseColor(0xff7898aa.toInt()) }
            val stage=ScanProjection.flow(owner,view,input.width,input.height)
            val contour=File(folder,"$name.txt")
            if (contour.exists()) contour.readLines().forEachIndexed { i,line ->
                val (x,y)=line.split(" ").map(String::toFloat)
                val p=stage.map(Offset(x,y))
                if (i==0) path.moveTo(p.x,p.y) else path.lineTo(p.x,p.y)
            } else path.addOval(stage.photo.deflate(80f))
            path.close()
            val arc=PathMeasure().apply { setPath(path,true) }
            val img=Bitmap.createBitmap(720,1600,Bitmap.Config.ARGB_8888)
            val c=Canvas(img)
            val plain=ImageBase(input,stage)
            for (key in WaterLight.entries) {
                val display=CaptureBackdrop(key)
                plain.draw(c,requireNotNull(display.prepare(context.assets,true)))
                save(img,"$name$key")
            }
            val plate=ScanPlate.prepare(stage,input)
            val beams=FlowBeams(stage,arc,plate.lightField)
            val plan=beams.rays
            assertEquals(46,plan.size)
            assertEquals(listOf(20,16,10),List(3) { j -> plan.count { it.hue==j } })
            assertEquals(2,plan.count { it.anchor })
            // At 1470 on both portrait originals the mesh heads are on the two verticals.
            val edge=GlowPerimeter(stage.photo,stage.radius)
            val phase=edge.track.lightAt(1470)
            val scale=edge.track.scale
            val top=edge.track.top
            val arcLen=edge.track.arc
            val leftY=stage.photo.top+stage.radius+(WaitGlow.LENGTH-arcLen-phase.hot*.5)*scale
            val rightY=stage.photo.top+stage.radius+(phase.cold*.5-top-arcLen)*scale
            assertEquals(stage.photo.left,plan[0].start.x,.01f)
            assertEquals(leftY.toFloat(),plan[0].start.y,.01f)
            assertEquals(stage.photo.right,plan[1].start.x,.01f)
            assertEquals(rightY.toFloat(),plan[1].start.y,.01f)
            File(folder,"$name-rays.csv").writeText(plan.joinToString("\n") {
                "${it.start.x},${it.start.y},${it.end.x},${it.end.y},${it.hue},${it.delay},${it.duration}"
            })
            for (ray in plan) {
                assertEquals(ray.end.x,ray.x(1f),.001f)
                assertEquals(ray.end.y,ray.y(1f),.001f)
            }
            val base=img.copy(Bitmap.Config.ARGB_8888,false)
            val painter=android.graphics.Paint()
            for (t in listOf(1200,1350,1500,1650,1800,1879,1880,1881,1990,2100,2225,2250)) {
                c.drawBitmap(base,0f,0f,painter)
                val count=beams.draw(c,t.toLong())
                if (t<=1350 || t>=2225) assertTrue(count==0 && base.sameAs(img))
                if (t in 1879..1881) assertTrue(count>0)
                save(img,"$name-$t")
            }
        }
    }
    private class ImageBase(val photo:Bitmap,val stage:ScanProjection) {
        fun draw(c:Canvas,art:Bitmap) {
            c.drawColor(0xff137891.toInt())
            ScanGlass(stage.plane).draw(c,photo,FlowR2MainSurround(photo,stage.viewport,art),stage.photo)
        }
    }
}
