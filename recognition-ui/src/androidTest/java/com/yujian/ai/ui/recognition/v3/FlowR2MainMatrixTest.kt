package com.yujian.ai.ui.recognition.v3

import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.RectF
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.drawscope.CanvasDrawScope
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.LayoutDirection
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.yujian.ai.ui.recognition.realm.RealmPairs
import java.io.File
import java.security.MessageDigest
import org.json.JSONArray
import org.json.JSONObject
import org.junit.Assume.assumeTrue
import org.junit.Test
import org.junit.runner.RunWith

/** Force capability inputs only. Real local fixture, production grid, stars, beam and pixel readback.
 * This component test neither calls the classifier nor registers a successful capture. */
@RunWith(AndroidJUnit4::class)
class FlowR2MainMatrixTest {
    @Test fun projection() {
        val context=InstrumentationRegistry.getInstrumentation().targetContext
        val pin=InstrumentationRegistry.getArguments().getString("maskSHA")
        assumeTrue(pin!=null)
        val data=File(context.filesDir,"input.png").readBytes()
        check(MessageDigest.getInstance("SHA-256").digest(data).joinToString("") { "%02x".format(it) }==pin)
        val image=BitmapFactory.decodeByteArray(data,0,data.size)
        val grid=requireNotNull(FishWorkGrid.choose(image.width,image.height,0f))
        val mask=grid.sample(image)
        val raw=FlowR2MainLight.from(mask,grid.width,grid.height)
        val blocked=BooleanArray(mask.size) { it%grid.width in grid.width/3..grid.width/2 }
        val fence=BooleanArray(mask.size)
        val components=SupportRows.inspect(image,grid,fence)
        val body=VisibleSupport.inspect(mask,grid.width,grid.height,blocked,fence,components)
        val tip=requireNotNull(raw.tip)
        val axis=Offset(0f,if(tip.y>.5f) -1f else 1f)
        val w=420
        val h=935
        val view=ScanViewport(w.toFloat(),h.toFloat())
        val center=view.shutter
        val radius=view.diameter/2
        val inputs=BitmapFactory.decodeFile(File(context.filesDir,"photo.webp").path)
        val args=InstrumentationRegistry.getArguments()
        // Keep the original 160 measurements independent of the extra component sets.
        val suite=args.getString("natural") ?: "matrix"
        val fill=suite=="fill"
        val mixed=suite=="mixed"
        val frame=if (!fill) view else view.copy(promptHalfHeight=view.promptY-w.toFloat()*inputs.height/inputs.width)
        val stage=ScanProjection.flow(ScanOwner("matrix","local","photo","private",1),frame,inputs.width,inputs.height)
        check((stage.radius==0f)==fill)
        val origin=Offset(requireNotNull(args.getString("cropX")).toFloat(),requireNotNull(args.getString("cropY")).toFloat())
        val box=Rect(stage.sourceToWindow.map(origin),
            stage.sourceToWindow.map(origin+Offset(image.width.toFloat(),image.height.toFloat())))
        val cruise=requireNotNull(Swim.orient(box,420f,715f,"center",7280f,axis,5f,
            if(axis.y<0f) 1.5707964f else -1.5707964f).first)
        val drift=requireNotNull(Swim.drift(box,420f,715f,7280f,axis,5f))
        val hold=requireNotNull(Swim.inPlace(box,420f,715f,7280f,body.axis,frame.protection))
        val canvasBitmap=Bitmap.createBitmap(w,h,Bitmap.Config.ARGB_8888)
        val canvas=Canvas(canvasBitmap)
        val brush=Paint(Paint.FILTER_BITMAP_FLAG)
        val target=RectF(box.left,box.top,box.right,box.bottom)
        val dst=RectF(0f,0f,w.toFloat(),h.toFloat())
        canvas.drawBitmap(image,null,target,brush)
        val base=IntArray(w*h)
        val pixels=IntArray(w*h)
        canvasBitmap.getPixels(base,0,w,0,0,w,h)
        val d=FishContourDistanceField.computeExactDistanceTransform(BooleanArray(w*h) { base[it]<0 },w,h)
        val nx=FloatArray(w*h)
        val ny=FloatArray(w*h)
        for(i in d.indices) {
            val normal=TailWater.normal(d,i,w,1f,1f)
            nx[i]=normal.x
            ny[i]=normal.y
        }
        val stars=TailStars(w,h,1f,1f,d,nx,ny,1f)
        val result=JSONArray()
        val folder=File(context.filesDir,suite).apply { mkdirs() }
        fun pair(p:Offset?)=if(p==null) JSONObject.NULL else JSONArray().put(p.x.toDouble()).put(p.y.toDouble())
        val packaged=context.createPackageContext("com.yujian.ai.uiv2",0)
        val plate=ScanPlate.prepare(stage,inputs)
        val edge=if (fill) null else WaitGlowRenderer(plate) { GlowStrips.cached }
        for((index,water) in RealmPairs.current.withIndex()) {
            val bg=packaged.assets.open("fish_realm/r24/"+water.id.removePrefix("r262_")+".png").use { BitmapFactory.decodeStream(it) }
            for(c in (if (mixed) "CFG" else "ABCDEFGH")) {
                val label=if(!mixed) c.toString() else when(c) {
                    'C' -> "C_BBOX"
                    'F' -> "F_LOCAL"
                    else -> "G_BBOX"
                }
                val flex=if (c=='D' || label=="F_LOCAL") requireNotNull(PhotoFlex.plan(body)) else null
                val path=when(c) {
                    'A','E','G'->cruise
                    'C'->drift
                    'B','F'->if (flex==null) hold else null
                    else->null
                }
                var priorBody:IntArray?=null
                val light=FlowR2MainLight(if(c=='H') FloatArray(0) else raw.outline,
                    tip.takeUnless { mixed || c in "BEFH" },axis.takeIf { path!=null && path!==hold })
                val mode=light.motion(c !in "DH" && label!="F_LOCAL",path?.route,flex!=null)
                val optics=TailLight()
                val mesh=path?.Grid(0f,0f)
                val vertices=FloatArray(49*49*2)
                for(time in listOf(4810,5048,5450,5613)) {
                    val s=time.toFloat()
                    val lost=c=='G' && s>5048
                    if(mode==CaptureMotion.PHOTO || mode==CaptureMotion.PHOTO_FLEX) {
                        canvas.drawColor(0xff06373c.toInt())
                        plate.draw(canvas,inputs)
                        flex?.draw(canvas,image,box,s)
                    } else {
                        canvas.drawBitmap(bg,null,dst,brush)
                        if(path==null) canvas.drawBitmap(image,null,target,brush)
                        else {
                            requireNotNull(mesh).write(path.frame(box,s,0f),vertices)
                            canvas.drawBitmapMesh(image,path.columns,path.rows,vertices,0,null,0,brush)
                        }
                    }
                    fun point(p:Offset)=if (flex!=null) flex.project(p) else if(path==null) box.topLeft+Offset(box.width*p.x,box.height*p.y)
                        else TailWater.project(vertices,path.columns,path.rows,p)
                    val source=if(lost) null else light.resolve(s,5048f,w.toFloat(),h.toFloat(),light.tip?.let(::point),::point)
                    canvasBitmap.getPixels(base,0,w,0,0,w,h)
                    // Sample before any star, beam or ink can produce a false change.
                    val bodyDelta=priorBody?.let { old -> base.indices.count { old[it]!=base[it] } }
                    if (bodyDelta!=null && (flex!=null || path===hold)) check(bodyDelta>0)
                    if (flex!=null) {
                        // The excluded strip and everything outside the cutout stay fixed.
                        priorBody?.let { old ->
                            for (i in base.indices) {
                                val u=(i%w+.5f-box.left)/box.width
                                val v=(i/w+.5f-box.top)/box.height
                                if (u !in 0f..1f || v !in 0f..1f || u in .35f.. .48f) check(old[i]==base[i])
                            }
                        }
                    }
                    priorBody=base.clone()
                    var pulse:Offset?=null
                    if(light.source==LightSource.NONE) {
                        edge?.drawOutside(canvas,FlowR2MainLight.edgeClock(s),FlowR2MainLight.edgeAlpha(s))
                    } else {
                        if(s<=5110f) pulse=stars.draw(canvas,box,s,1100f,index==4,w.toFloat(),h.toFloat(),
                            source,light.heading,null,::point)
                        CanvasDrawScope().draw(Density(1f),LayoutDirection.Ltr,androidx.compose.ui.graphics.Canvas(canvas),
                            Size(w.toFloat(),h.toFloat())) {
                            optics.draw(this,null,s-1600f,s,center,radius,false,light){ source }
                        }
                    }
                    canvasBitmap.getPixels(pixels,0,w,0,0,w,h)
                    val changed=pixels.indices.count { pixels[it]!=base[it] }
                    val visible=if(c=='H' && (fill || s>=5450f)) pixels.contentEquals(base) && pixels.any { it<0 }
                        else changed>0
                    check(visible) { "$label $suite $index $time" }
                    if (mixed) {
                        check(light.source==LightSource.BBOX)
                        check(mode==when(c) {
                            'C' -> CaptureMotion.DRIFT
                            'F' -> CaptureMotion.PHOTO_FLEX
                            else -> CaptureMotion.SWIM
                        })
                        if (s>=5048) check(light.locks==1 && optics.launches==1)
                    }
                    val name="$label-$index-$time.png"
                    File(folder,name).outputStream().use { canvasBitmap.compress(Bitmap.CompressFormat.PNG,100,it) }
                    val r=JSONObject().put("case",label).put("water",index).put("s",time)
                        .put("beforeLightsChanged",bodyDelta ?: JSONObject.NULL)
                        .put("localBend",flex?.relativePx ?: JSONObject.NULL)
                        .put("motion",mode.name).put("source",if(label=="G") "LOCKED_TAIL" else light.source.name)
                        .put("visible",visible).put("changed",changed).put("artifact",name)
                        .put("lost",lost).put("starTip",pair(pulse)).put("origin",pair(optics.lastRay?.origin))
                        .put("beam",pair(optics.lastHead)).put("end",pair(optics.lastRay?.goal))
                        .put("lockCount",light.locks).put("launchCount",optics.launches)
                    if((mixed || c in "BEF") && time<=5048) {
                        val outline=JSONArray()
                        for(i in raw.outline.indices step 2) outline.put(pair(point(Offset(raw.outline[i],raw.outline[i+1]))))
                        r.put("outline",outline)
                    }
                    result.put(r)
                }
            }
            bg.recycle()
        }
        File(folder,"measured.json").writeText(result.toString())
    }
}
