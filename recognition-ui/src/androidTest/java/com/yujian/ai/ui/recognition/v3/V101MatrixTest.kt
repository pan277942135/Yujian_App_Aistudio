package com.yujian.ai.ui.recognition.v3

import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.PorterDuff
import android.graphics.PorterDuffColorFilter
import android.os.SystemClock
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.graphics.asAndroidBitmap
import androidx.test.platform.app.InstrumentationRegistry
import com.yujian.ai.recognition.ui.BuildConfig
import com.yujian.ai.ui.recognition.realm.FishRealmAssetLoader
import com.yujian.ai.ui.recognition.realm.FishRealmAssetResult
import com.yujian.ai.ui.recognition.realm.FishRealmCropRect
import com.yujian.ai.ui.recognition.realm.FishRealmScene
import com.yujian.ai.ui.recognition.realm.RealmPairs
import java.io.DataOutputStream
import java.io.File
import java.util.zip.Deflater
import java.util.zip.DeflaterOutputStream
import kotlin.math.*
import kotlinx.coroutines.runBlocking
import org.json.JSONObject
import org.junit.Assume.assumeTrue
import org.junit.Test

/**
 * Opt-in, synthetic component replays. No user files, navigation, model overrides or success flags.
 * Install the matching v101Qa app and recognition-ui debug androidTest APK on the QA device.
 * Run this class via com.yujian.ai.recognition.ui.test/androidx.test.runner.AndroidJUnitRunner
 * with -e v101_matrix <uniqueId>. Pull cache/matrix_<uniqueId> from the test package.
 */
class V101MatrixTest {
    // Only the synthetic fixture constructor and private state require reflection.
    private val prepare = RealmMaster.Companion::class.java.getDeclaredMethod(
        "prepare", RealmSpec::class.java, Bitmap::class.java, Bitmap::class.java,
        Boolean::class.javaPrimitiveType, FishRealmAssetResult.Ready::class.java
    ).apply { isAccessible = true }
    private fun field(name: String) = RealmMaster::class.java.getDeclaredField(name).apply { isAccessible = true }
    private fun bitmap(w:Int,h:Int)=Bitmap.createBitmap(w,h,Bitmap.Config.ARGB_8888)
    private lateinit var dir:File
    private lateinit var front:FishRealmAssetResult.Ready
    private lateinit var back:FishRealmAssetResult.Ready
    private val sourceW=420f
    private val sourceH=935f
    private fun crop(a:FishRealmScene,w:Float,h:Float):FishRealmCropRect =
        RealmPairs.crop(a, a.width, a.height, w, h)

    private fun geometry() {
        val log=File(dir,"geometry.csv")
        val sizes=listOf(720 to 1592,841 to 1870,1080 to 2400,694 to 649,364 to 275,366 to 346,
            420 to 420,320 to 310,960 to 480)
        for ((idx,wh) in sizes.withIndex()) {
            val scene=if (idx<3) front else back
            val w=wh.first.toFloat()
            val h=wh.second.toFloat()
            val c=crop(scene.scene,w,h)
            val k=w/c.width
            val target=bitmap(wh.first,wh.second)
            val canvas=Canvas(target)
            val pixels=scene.image.asAndroidBitmap()
            canvas.drawBitmap(pixels,null,android.graphics.RectF(-c.left*k,-c.top*k,
                (scene.scene.width-c.left)*k,(scene.scene.height-c.top)*k),Paint(Paint.FILTER_BITMAP_FLAG))
            for ((kind,fw,fh) in listOf(Triple("vertical",110f,300f),Triple("horizontal",320f,100f))) {
                val corners=listOf(0,wh.first-1).flatMap { x -> listOf(0,wh.second-1).map { y ->
                    Color.alpha(target.getPixel(x,y)) } }.min()
                val box=Rect(0f,0f,fw,fh)
                val seed=seed(box,box,"A")
                val plan=if(idx<3) seed.immersed(w,h) else seed.card(w,h)
                val rect=plan.map(box)
                log.appendText(listOf(scene.scene.id,wh.first,wh.second,kind,k,-c.left*k,-c.top*k,
                    corners,rect.left,rect.top,rect.right,rect.bottom).joinToString(",")+"\n")
            }
            target.recycle()
        }
    }

    private fun seed(box:Rect,cut:Rect,material:String):RealmSpec {
        val a=front.scene
        val src=front.image.asAndroidBitmap()
        val c=crop(a,sourceW,sourceH)
        val scale=src.width.toFloat()/a.width
        val owner=ScanOwner("synthetic","deterministic","shape","0".repeat(64),1L)
        return RealmSpec(owner,"0".repeat(64),a.id,a.version,a.sha256,sourceW,sourceH,
            Rect(c.left*scale,c.top*scale,c.right*scale,c.bottom*scale),box,
            cut.width.toInt(),cut.height.toInt(),cut,box,box.center,1,material,back.scene.sha256)
    }

    private suspend fun replay(angle:Double, material:String,route:String="center",total:Int=6200):RealmMaster {
        val w=if(angle==0.0) 216 else if(angle>1.5) 72 else 200
        val h=if(angle==0.0) 72 else if(angle>1.5) 216 else 184
        val raw=bitmap(w,h)
        val c=cos(angle)
        val s=sin(angle)
        val colors=IntArray(w*h) { i ->
            val x=i%w-w/2
            val y=i/w-h/2
            val u=x*c+y*s
            val v=y*c-x*s
            val half=when {
                u < -76 -> 22.0
                u < -73 -> 10.0
                u < -57 -> 10.0+(u+73)*1.375
                else -> 32.0
            }
            when {
                abs(u)>102 || abs(v)>half -> 0
                (u-78)*(u-78)+(v-12)*(v-12)<6.25 -> Color.BLACK
                else -> -0x444445
            }
        }
        raw.setPixels(colors,0,w,0,0,w,h)
        val photo=bitmap(w,h)
        photo.eraseColor(0xff163244.toInt())
        Canvas(photo).drawBitmap(raw,0f,0f,null)
        val box=Rect(210f-w/2,340f-h/2,210f+w/2,340f+h/2)
        val spec=seed(box,Rect(0f,0f,w.toFloat(),h.toFloat()),material)
        val master=prepare.invoke(RealmMaster.Companion,spec,front.image.asAndroidBitmap(),raw,false,back) as RealmMaster
        field("route").set(master,route)
        field("handoffMs").setFloat(master,total-520f)
        field("ceiling").setFloat(master,680f)
        master.markEligibility("PREPARING")
        master.enhance(photo, SystemClock.elapsedRealtimeNanos()) { false }
        master.lockPresentation(total)
        return master
    }

    private suspend fun motion(material:String,route:String,total:Int) {
        val master=replay(PI/2,material,route,total)
        val stamp=SystemClock.elapsedRealtimeNanos()
        val bitmap=bitmap(210,468)
        val c=Canvas(bitmap)
        c.scale(.5f,.5f)
        val plan=master.world(sourceW)
        val h=total-520f
        val path = field("swim").get(master) as Swim?
        val samples=StringBuilder()
        for (i in 0..128) {
            val t=if (i<=120) 3860f+(h-3860f)*i/120 else h+(i-120)*65f
            val register=max(0f,(t-h)*440/520)
            bitmap.eraseColor(Color.TRANSPARENT)
            master.revealShadow(c, plan, t, register)
            master.revealSubject(c, plan, t, register)
            if (path != null) {
                val frame = path.frame(master.spec.fish, t, register)
                samples.append(listOf(t, frame.center.x, frame.center.y, frame.angle, frame.scale,
                    path.tailResidual(frame)).joinToString(",")).append('\n')
            }
        }
        val id="${front.scene.id}_${material}_${route}_$total"
        if (samples.isNotEmpty()) File(dir,"$id.csv").writeText(samples.toString())
        File(dir,"motion.csv").appendText(listOf(front.scene.id,material,route,total,
            field("refusal").get(master),field("trim").get(master)!=null,field("samples").get(master),
            field("displacement").get(master),field("tailHi").get(master),field("tailLo").get(master),
            SystemClock.elapsedRealtimeNanos()-stamp).joinToString(",")+"\n")
    }

    private val samples = ((0..120).map { 620f*it/120 }+
        listOf(0,2,10,45,72,108,160,247,279,280,281,282,283,448,490,497,619,620).map { it.toFloat() })
        .distinct().sorted()

    private fun flip(m:RealmMaster,screen:String,direction:String,kind:String,trigger:String) {
        val w=160
        val h=150
        val width=w.toFloat()
        val height=h.toFloat()
        val key=listOf(front.scene.id,screen,direction,kind,m.spec.material,trigger).joinToString("_")
        val group=bitmap(w,h+2)
        val c=Canvas(group)
        val compose=PageTransfer(width,height,width,356f)
        val photo=bitmap(m.raw.width,m.raw.height)
        photo.eraseColor(0xff426d88.toInt())
        Canvas(photo).drawBitmap(m.raw,0f,0f,null)
        val probes=listOf(Color.BLACK,Color.WHITE).map { tone ->
            Paint().apply { colorFilter=PorterDuffColorFilter(tone,PorterDuff.Mode.SRC_IN) }
        }
        val result=bitmap(w,h+2)
        val final=Canvas(result)
        val row=IntArray(w*(h+2))
        val bytes=ByteArray(row.size)
        var bad=-1
        var frames=0
        val start=m.spec.immersed(width,height)
        val end=m.spec.card(width,height)
        val stop=if(trigger=="normal") 620f else
            listOf(0f,6.2f,280f,282f,613.8f)[(key.hashCode() and Int.MAX_VALUE)%5]
        val times=if(trigger=="normal") samples else (samples.filter { it<stop }+stop+0f)
        val stream=if (trigger=="normal") DataOutputStream(DeflaterOutputStream(
            File(dir,"$key.bin").outputStream().buffered(),Deflater(1))) else null
        stream.use { out ->
            for ((index,ms) in times.withIndex()) {
                val t=if(direction=="AB") ms else 620f-ms
                group.eraseColor(Color.TRANSPARENT)
                compose.draw(c,m,{null},{t}) {
                    if (screen=="Result") m.resultTurn(c,photo,width,height,t/620f,start)
                    else {
                        m.cardBackdrop(c,end,width,height)
                        m.flip(c,width,height,0f,t,start)
                    }
                }
                group.getPixels(row,0,w,0,0,w,h+2)
                if ((w*(h-1) until row.size).any { Color.alpha(row[it])!=0 } && bad<0) bad=index
                out?.writeFloat(ms)
                if (out!=null) {
                    for (i in row.indices) bytes[i]=(row[i] ushr 24).toByte()
                    out.write(bytes)
                    for (paint in probes) {
                        result.eraseColor(Color.GRAY)
                        final.drawBitmap(group,0f,0f,paint)
                        result.getPixels(row,0,w,0,0,w,h+2)
                        for (i in row.indices) bytes[i]=row[i].toByte()
                        out.write(bytes)
                    }
                }
                frames++
            }
        }
        File(dir,"flip.csv").appendText(listOf(front.scene.id,screen,direction,kind,m.spec.material,
            trigger,frames,bad,stop,field("trim").get(m)!=null,start.scale,end.scale,
            start.map(m.spec.fish.center).y,end.map(m.spec.fish.center).y).joinToString(",")+"\n")
    }

    @Test fun scan() = runBlocking {
        val args=InstrumentationRegistry.getArguments()
        val job=args.getString("v101_matrix")
        assumeTrue(BuildConfig.V101_QA && job?.matches(Regex("[a-z0-9]{3,18}"))==true)
        val ctx=InstrumentationRegistry.getInstrumentation().targetContext
        dir=File(ctx.cacheDir,"matrix_$job")
        check(dir.mkdir())
        val smoke=args.getString("smoke")=="true"
        // The library instrumentation owns the cache. Read only the QA APK's packaged assets.
        val qaPackage = "com.yujian.ai.uiv2.v101qa"
        val qa = ctx.createPackageContext(qaPackage, 0)
        val receipt = qa.assets.open("v101/receipt.json").bufferedReader().use { JSONObject(it.readText()) }
        check(receipt.getString("applicationId") == qaPackage && receipt.getBoolean("V101_QA"))
        check(receipt.getString("source") == BuildConfig.SOURCE_REVISION)
        val flags = receipt.getJSONObject("flags")
        val required = mapOf(
            "R14_REALM" to BuildConfig.R14_REALM, "R161_REVEAL" to BuildConfig.R161_REVEAL,
            "R22" to BuildConfig.R22, "R22_OBSERVE" to BuildConfig.R22_OBSERVE,
            "R22_RIM" to BuildConfig.R22_RIM, "R22_TEXTURE" to BuildConfig.R22_TEXTURE,
            "R22_GLINT" to BuildConfig.R22_GLINT, "R262" to BuildConfig.R262,
            "R262_SCENES" to BuildConfig.R262_SCENES
        )
        check(required.all { (key, enabled) -> enabled && flags.getBoolean(key) })
        check(RealmPairs.scenes.size == 5)
        for ((a,b) in RealmPairs.scenes) {
            val loader=FishRealmAssetLoader(qa,1254)
            front=loader.load(a) as FishRealmAssetResult.Ready
            back=loader.load(b) as FishRealmAssetResult.Ready
            check(front.shaVerified && back.shaVerified)
            geometry()
            for (material in listOf("A","B","C")) {
                for (route in listOf("left","center","right")) for (ms in listOf(6200,7000,7800,8600)) {
                    motion(material,route,ms)
                    if (smoke) break
                }
                for ((kind,angle) in listOf("vertical" to PI/2,"horizontal" to 0.0,"oblique" to .72)) {
                    val m=replay(angle,material)
                    for (page in listOf("Result","Detail")) for (direction in listOf("AB","BA")) {
                        flip(m,page,direction,kind,"normal")
                        flip(m,page,direction,kind,"interrupt")
                        if (smoke) return@runBlocking
                    }
                }
            }
        }
        check(File(dir, "flip.csv").readLines().size == 360)
        check(File(dir, "motion.csv").readLines().size == 180)
        check(File(dir, "geometry.csv").readLines().size == 90)
    }
}
