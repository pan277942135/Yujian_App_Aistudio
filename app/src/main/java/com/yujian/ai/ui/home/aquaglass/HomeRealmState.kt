package com.yujian.ai.ui.home.aquaglass

import android.content.Context
import android.graphics.*
import androidx.compose.runtime.*
import com.yujian.ai.catches.RemoteCatch
import com.yujian.ai.ui.components.loadAquaGlassPlanSourceBitmap
import com.yujian.ai.ui.recognition.v3.HomeRealmBody
import com.yujian.ai.ui.recognition.v3.PhotoCompositionSpec
import com.yujian.ai.ui.recognition.v3.RealmMaster
import com.yujian.ai.ui.recorddetail.ResultPhotoCompositionStore
import kotlinx.coroutines.*
import kotlin.math.*

internal enum class RealmMode { Idle, Drag, Settle, Flip, Sheet, Viewer, Entry }

internal object RealmPaging {
    fun index(ids:List<String>,focus:String?,fallback:Int)=
        ids.indexOf(focus).takeIf { it>=0 } ?: fallback.coerceIn(0,ids.lastIndex.coerceAtLeast(0))
    fun advance(dx:Float,elapsed:Long)=abs(dx)>393*.21f || abs(dx)>24 && abs(dx)/max(1L,elapsed)>.38f
    fun duration(from:Float,to:Float,back:Boolean)=180+abs(to-from)*if(back)420 else 590
    fun next(index:Int,dir:Int,count:Int)=(index+dir+count)%count
}

internal enum class Lake(val id:String,val line:Int,val end:Float,val horizon:Float,val align:Float) {
    Valley("r262_valley",297,.506f,.46f,.19f),
    Alpine("r262_alpine",266,.352f,.26f,.69f),
    Reeds("r262_reeds",318,.341f,.26f,.2f),
    Lotus("r262_lotus",312,.344f,.26f,.15f),
    Moon("r262_moon",306,.347f,.26f,.6f)
}

internal class RealmPage(val record:RemoteCatch,val image:Bitmap?,val version:String,
    val composition:PhotoCompositionSpec?,val body:HomeRealmBody?,val lake:Lake?,
    val sky:Bitmap?,val water:Bitmap?,val blur:Bitmap?,val mark:Bitmap?) {
    val playable get()=body!=null && lake!=null && sky!=null && water!=null && image!=null
    var epoch=0L
    fun release()=body?.close()

    companion object {
        suspend fun load(context:Context,owner:String,r:RemoteCatch,url:String?,auth:String,
                         trip:SavedPhotoFlight?=null):RealmPage {
            var digest=""
            val photo=trip?.bitmap ?: loadAquaGlassPlanSourceBitmap(url,auth,1080,1800){ digest=it }
            val saved=ResultPhotoCompositionStore.load(context,owner,r.id,r.clientRecordId,r.imageUrl)
            val current=trip?.entry?.bound
            val restored=if(photo==null || current!=null) null else runCatching {
                HomeRealmBody.restore(context,owner,r.id,r.clientRecordId,r.imageUrl,digest)
            }.getOrNull()
            val spec=current?.spec ?: restored?.first
            val lake=Lake.entries.firstOrNull { it.id==spec?.scene }
            val fish=if(lake==null) null else restored?.second ?: current?.let { HomeRealmBody.acquire(it) }
            fun art(name:String)=runCatching {
                context.assets.open(if(name=="sky0") "home_realm/sky0.webp" else "welcome/$name.webp")
                    .use { BitmapFactory.decodeStream(it) }
            }.getOrNull()
            val blur=photo?.let {
                Bitmap.createScaledBitmap(it,10,10,true)
            }
            val version=listOf(owner,r.id,r.clientRecordId,r.imageUrl,digest,spec?.sceneSha,spec?.maskSha).joinToString("|")
            if(com.yujian.ai.BuildConfig.DEBUG) android.util.Log.d("HomeR21",
                "ready page=${homeAuditHash(r.id)} photo=${photo!=null} scene=$lake fish=${fish!=null}")
            return RealmPage(r,photo,version,saved,fish,lake,
                fish?.let { art("sky${lake!!.ordinal}") },fish?.let { art("water${lake!!.ordinal}") },blur,art("mark"))
        }
    }
}

/** A terminal receipt belongs exclusively to this committed navigation, never to a copied home key. */
internal class RealmEntry(val record:RemoteCatch,val bound:RealmMaster?,val button:androidx.compose.ui.geometry.Rect?) {
    val first=CompletableDeferred<Unit>()
    val landed=CompletableDeferred<Boolean>()
    var started=0L
    var prepared:RealmPage?=null
    var layer:androidx.compose.ui.graphics.layer.GraphicsLayer?=null
    var overlay by mutableStateOf(true)
    var stopped by mutableStateOf(false)
    var frame by mutableFloatStateOf(0f)
    fun stop(){
        stopped=true
        overlay=false
        first.complete(Unit)
        landed.complete(false)
    }
    suspend fun play():Boolean {
        if(withTimeoutOrNull(600){ first.await() }==null){ stop();return false }
        if(stopped) return false
        // A target receipt can only be issued by the first paint at/after the join.
        return withTimeoutOrNull(5400){ landed.await() } ?: run { stop();false }
    }
}
