package com.yujian.ai.ui.recognition.v3

import android.graphics.*
import androidx.activity.ComponentActivity
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.graphics.asAndroidBitmap
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.dp
import androidx.test.platform.app.InstrumentationRegistry
import org.junit.Assert.*
import org.junit.Rule
import org.junit.Test
import java.io.File

class ResultImmersive04DeviceTest {
    @get:Rule val rule=createAndroidComposeRule<ComponentActivity>()
    private val ctx=InstrumentationRegistry.getInstrumentation().targetContext
    private val dir=File(ctx.cacheDir,"result04").apply { mkdirs() }

    private fun save(image: Bitmap, key: String) {
        File(dir,"$key.png").outputStream().use { image.compress(Bitmap.CompressFormat.PNG,100,it) }
    }

    @Test fun controlledOriginalAndOpticalLayer() {
        for (name in listOf("mandarin","grass")) {
            val args=File(dir,"$name.txt")
            if (!args.exists()) continue // Private samples are never packaged.
            val photo=requireNotNull(BitmapFactory.decodeFile(File(dir,"$name.webp").path))
            val mask=requireNotNull(BitmapFactory.decodeFile(File(dir,"$name.png").path))
            val a=args.readText().trim().split(" ").map(String::toDouble)
            val w=ImmersiveWindow(photo.width,photo.height,FishBox(a[4],a[5],a[6],a[7]),
                FishBox(a[8],a[9],a[10],a[11]),"L3",a[0],a[1],a[2],a[3])
            val plan=w.project(PhotoDisplayRequest("fixture",1,photo.width,photo.height,1,
                PhotoDisplayStage.RESULT_A,720f,1600f))
            val roi=Rect(a[12].toFloat(),a[13].toFloat(),a[14].toFloat(),a[15].toFloat())
            val image=Bitmap.createBitmap(720,1600,Bitmap.Config.ARGB_8888)
            val canvas=Canvas(image)
            canvas.clipRect(0,0,720,1600)
            val sheet=WaterSheet04.create(ctx.assets,plan,photo,mask,roi,1600)
            assertTrue(sheet.precise)
            sheet.draw(canvas)
            save(image,name+"Water")
            image.eraseColor(Color.TRANSPARENT)
            val dest=RectF(roi.left,roi.top,roi.right,roi.bottom)
            canvas.drawBitmap(mask,null,dest,Paint(Paint.FILTER_BITMAP_FLAG))
            save(image,name+"Mask")
            image.eraseColor(0xff8be5e4.toInt())
            val clip=canvas.save()
            canvas.clipRect(0f,0f,720f,plan.heroRect.bottom)
            drawImmersiveOriginal(canvas,photo,plan,null)
            canvas.restoreToCount(clip)
            save(image,name+"Source")
            val copy=image.copy(Bitmap.Config.ARGB_8888,true)
            sheet.draw(canvas,1f)
            save(image,name+"Final")
            sheet.draw(Canvas(copy))
            assertTrue(image.sameAs(copy))
        }
    }

    @Test fun darkAndLightWithoutMaskKeepTexturedDepth() {
        for (color in listOf(Color.WHITE, Color.BLACK)) {
            val src=Bitmap.createBitmap(80,80,Bitmap.Config.ARGB_8888).apply { eraseColor(color) }
            val win=ImmersiveWindow.auto(80,80,null)
            val plan=win.project(PhotoDisplayRequest("empty",1,80,80,1,
                PhotoDisplayStage.RESULT_A,393f,872f))
            val sheet=WaterSheet04.create(ctx.assets,plan,src,null,null,872)
            assertFalse(sheet.precise)
            val image=Bitmap.createBitmap(393,872,Bitmap.Config.ARGB_8888)
            sheet.draw(Canvas(image))
            assertEquals(0,image.getPixel(100,150))
            assertNotEquals(image.getPixel(60,750),image.getPixel(60,862))
            assertNotEquals(image.getPixel(55,800),image.getPixel(339,800))
        }
    }

    @Test fun productionFormOnShortLongAndLargeType() {
        val cases=listOf(Triple(393,872,1f),Triple(360,680,1f),Triple(393,980,1f),Triple(360,760,1.4f))
        var index by mutableIntStateOf(0)
        val photo=Bitmap.createBitmap(96,128,Bitmap.Config.ARGB_8888).apply { eraseColor(0xff347276.toInt()) }
        rule.setContent {
            val (w,h,font)=cases[index]
            key(index) {
                CompositionLocalProvider(LocalDensity provides Density(1.45f,font)) {
                    Box(Modifier.requiredSize(w.dp,h.dp).testTag("viewport04")) {
                        ResultSurface(
                            fields=ResultFields(time="2026-12-31 10:09",galleryDefault=true,length="68.5",
                                weight=if(index==1) "1.287" else "4.20",place="长地点名称示例用于验证尾部省略",
                                immersive=true,uprightWidthPx=96,uprightHeightPx=128),
                            actions=ResultEdits(back={},species={},place={},date={},length={},weight={},
                                story={},voice={},save={},error=null),
                            h=440f,frontPhoto=photo,hero={ Box(it.background(androidx.compose.ui.graphics.Color.DarkGray)) },
                            speciesName="长名称鱼种用于验证",
                            name={ ResultInkTitle("长名称鱼种用于验证",null,it,white=true) })
                        ResultControls04(Modifier,26.dp,true,true,{},{},{})
                    }
                }
            }
        }
        cases.indices.forEach { idx ->
            rule.runOnIdle { index=idx }
            rule.waitForIdle()
            val footer=rule.onNodeWithTag("result-save-home",true)
            if (idx!=3) footer.assertIsDisplayed()
            save(rule.onNodeWithTag("viewport04",true).captureToImage().asAndroidBitmap(),"layout$idx")
        }
    }
}
