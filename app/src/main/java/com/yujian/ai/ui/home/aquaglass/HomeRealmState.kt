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

internal enum class Lake(val id:String,val line:Int,val end:Float,val horizon:Float,val align:Float,
                         val sunX:Float,val slope:Float) {
    Valley("r262_valley",297,.506f,.46f,.19f,346f,.54f),
    Alpine("r262_alpine",266,.352f,.26f,.69f,329f,.58f),
    Reeds("r262_reeds",318,.341f,.26f,.2f,69f,-.54f),
    Lotus("r262_lotus",312,.344f,.26f,.15f,119f,-.32f),
    Moon("r262_moon",306,.347f,.26f,.6f,338f,.30f)
}

internal class RealmArt(val lake:Lake,val sky:Bitmap,val water:Bitmap)

internal fun ownsCommittedPhoto(key: SaveDestinationKey, owner: String, r: RemoteCatch): Boolean =
    owner.startsWith("guest:") && key.owner == owner && key.record == r.id &&
        !key.client.isNullOrBlank() && key.client == r.clientRecordId && key.version == r.imageUrl

internal class RealmPage(val record:RemoteCatch,val image:Bitmap?,val version:String,
    val composition:PhotoCompositionSpec?,val body:HomeRealmBody?,val lake:Lake?,
    val sky:Bitmap?,val water:Bitmap?,val blur:Bitmap?,val mark:Bitmap?,
    val sourceDigest:String = "", val attachmentRevision:Long = -1L, val still:Bitmap? = null, val restoring:Boolean = false) {
    val art=if(lake!=null && sky!=null && water!=null) RealmArt(lake,sky,water) else null
    val style=com.yujian.ai.ui.recognition.v3.SwimStyle.of(record.schoolKey())
    val viewable get()=art!=null && image!=null && (body!=null || still?.isRecycled==false)
    val playable get()=viewable && body!=null
    var epoch=0L
    fun release()=body?.close()

    // Keep at most one verified local card, never neighbours or animation state.
    fun forReturn(): RealmPage? {
        if (!viewable || sourceDigest.isEmpty()) return null
        return lease()
    }

    fun lease(): RealmPage {
        return RealmPage(record,image,version,composition,body?.returnLease(),lake,
            sky,water,blur,mark,sourceDigest,attachmentRevision,still)
    }

    fun withVerifiedRealm(context:Context,owner:String,digest:String,master:RealmMaster):RealmPage? {
        if(image==null || viewable || !owner.startsWith("guest:") || digest.isEmpty()) return null
        val scene=Lake.entries.firstOrNull { it.id==master.spec.scene } ?: return null
        val sky=art(context,"sky${scene.ordinal}") ?: return null
        val water=art(context,"water${scene.ordinal}") ?: return null
        val display=HomeRealmBody.display(master) ?: return null
        return RealmPage(record,image,identity(owner,record,digest,master.spec,attachmentRevision),
            composition,display.body,scene,sky,water,blur,mark,digest,attachmentRevision,display.still)
    }

    class Prepared(val source: RealmMaster, val fish: HomeRealmBody, val sky: Bitmap,
                   val water: Bitmap, val mark: Bitmap?)

    companion object {
        /** Decode during the existing save transaction. Never publish before the record binds. */
        fun prepare(context:Context, master:RealmMaster): Prepared? {
            val lake = Lake.entries.firstOrNull { it.id == master.spec.scene } ?: return null
            val fish = HomeRealmBody.acquire(master) ?: return null
            val sky = art(context,"sky${lake.ordinal}") ?: return null
            val water = art(context,"water${lake.ordinal}") ?: return null
            return Prepared(master,fish,sky,water,art(context,"mark"))
        }

        // Immutable packaged art only. Pages retain strong references for their own lifetime.
        private val backgrounds=mutableMapOf<String,java.lang.ref.WeakReference<Bitmap>>()
        internal fun art(context:Context,name:String):Bitmap?=synchronized(backgrounds) {
            backgrounds[name]?.get() ?: runCatching {
                context.assets.open(if(name=="sky0") "home_realm/sky0.webp" else "welcome/$name.webp")
                    .use { BitmapFactory.decodeStream(it) }
            }.getOrNull()?.also { backgrounds[name]=java.lang.ref.WeakReference(it) }
        }

        suspend fun load(context:Context,owner:String,r:RemoteCatch,url:String?,auth:String,
                         trip:SavedPhotoFlight?=null, prepared:Prepared?=null,
                         onOriginal:(suspend (RealmPage)->Unit)?=null):RealmPage {
            val start=android.os.SystemClock.uptimeMillis()
            var digest = trip?.takeIf {
                !owner.startsWith("guest:") && it.key.owner == owner && it.key.record == r.id &&
                    it.key.version == r.imageUrl && it.key.client == r.clientRecordId
            }?.sourceDigest.orEmpty()
            val photo=trip?.bitmap ?: loadAquaGlassPlanSourceBitmap(url,auth,1080,1800){ digest=it }
            val saved=ResultPhotoCompositionStore.load(context,owner,r.id,r.clientRecordId,r.imageUrl) { verified ->
                // Direct arrivals bring a bitmap, bypassing the decoder digest.
                // Only bind the already verified bytes of this exact commit.
                if (trip != null && ownsCommittedPhoto(trip.key, owner, r)) digest = verified
            }
            val current=trip?.entry?.bound ?: trip?.memoryMaster
            val ready=prepared?.takeIf { current === it.source && trip?.key?.owner == owner &&
                trip.key.record == r.id && trip.key.version == r.imageUrl }
            // Capture the generation BEFORE reading. A concurrent publication must
            // invalidate this read, including a negative result.
            val revision=com.yujian.ai.ui.recognition.v3.RealmArchive.attachmentRevision(owner,r.id,r.clientRecordId).value
            val blur=photo?.let(::photoField)
            // The original was decoded and hashed from this record's own bytes.
            // Do not hold it behind mask verification, rig construction or lake decoding.
            if (onOriginal!=null && trip==null && photo!=null && digest.isNotEmpty()) {
                val visible=RealmPage(r,photo,identity(owner,r,digest,null,revision),saved,
                    null,null,null,null,blur,art(context,"mark"),digest,revision,restoring=true)
                onOriginal(visible)
                if(com.yujian.ai.BuildConfig.DEBUG) android.util.Log.d("HomeR21",
                    "original page=${homeAuditHash(r.id)} ms=${android.os.SystemClock.uptimeMillis()-start}")
            }
            val restored=if(photo==null || ready!=null) null else try {
                if(current!=null) HomeRealmBody.display(current) else
                    HomeRealmBody.restoreDisplay(context,owner,r.id,r.clientRecordId,r.imageUrl,digest)
            } catch (cancel:CancellationException) {
                throw cancel
            } catch (failure:Exception) {
                if(com.yujian.ai.BuildConfig.DEBUG) android.util.Log.w("HomeR21","archive rejected: "+failure.javaClass.simpleName)
                null
            }
            val spec=ready?.source?.spec ?: restored?.spec
            val lake=Lake.entries.firstOrNull { it.id==spec?.scene }
            val fish=if(lake==null) null else ready?.fish ?: restored?.body
            val version=identity(owner,r,digest,spec,revision)
            if(com.yujian.ai.BuildConfig.DEBUG) android.util.Log.d("HomeR21",
                "ready page=${homeAuditHash(r.id)} photo=${photo!=null} scene=$lake fish=${fish!=null} ms=${android.os.SystemClock.uptimeMillis()-start}")
            return RealmPage(r,photo,version,saved,fish,lake,
                ready?.sky ?: lake?.let { art(context,"sky${it.ordinal}") },
                ready?.water ?: lake?.let { art(context,"water${it.ordinal}") },
                blur,ready?.mark ?: art(context,"mark"),digest,revision,restored?.still)
        }
    }
}

/** A terminal receipt belongs exclusively to this committed navigation, never to a copied home key. */
// A submitted frame can cross the ownership boundary by tens of ms. Use
// the exact source pose on that draw and converge within the existing join.
// A late frame past the join must never rewind a completed transfer.
internal class EntryHandoff {
    private var first: Float? = null
    fun time(t: Float): Float {
        if (t < .36f || t >= 1.68f) return t
        val at = first ?: t.also { first = it }
        return .36f + (t - at) * (1.68f - .36f) / (1.68f - at)
    }
}

internal class RealmEntry(val record:RemoteCatch,val bound:RealmMaster?,val button:androidx.compose.ui.geometry.Rect?) {
    val first=CompletableDeferred<Unit>()
    val landed=CompletableDeferred<Boolean>()
    val run=Any()
    val handoff = EntryHandoff()
    var started=0L
    var prepared:RealmPage?=null
    var layer:androidx.compose.ui.graphics.layer.GraphicsLayer?=null
    var hero: DepartureHero? = null
    var departure: com.yujian.ai.ui.recognition.v3.PondDeparture? = null
    var heading:com.yujian.ai.ui.recognition.v3.BackHeading?=null
    var overlay by mutableStateOf(true)
    var stopped by mutableStateOf(false)
    var frame by mutableFloatStateOf(0f)
    fun stop(){
        hero=null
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
