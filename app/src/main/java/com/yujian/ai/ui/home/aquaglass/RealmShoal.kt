package com.yujian.ai.ui.home.aquaglass

import android.content.Context
import androidx.compose.runtime.*
import com.yujian.ai.catches.RemoteCatch
import com.yujian.ai.catches.confirmedSpecies
import com.yujian.ai.ui.components.loadAquaGlassPlanSourceBitmap
import com.yujian.ai.ui.recognition.v3.HomeRealmBody
import com.yujian.ai.ui.recognition.v3.RealmArchive
import com.yujian.ai.ui.recognition.v3.RealmMaster
import com.yujian.ai.ui.recognition.v3.RealmSpec
import com.yujian.ai.ui.recognition.v3.SwimStyle
import com.yujian.ai.ui.screens.SpeciesR2
import kotlinx.coroutines.*
import kotlinx.coroutines.flow.StateFlow

internal fun speciesKey(id:String,name:String):String? {
    val raw=id.trim().lowercase()
    val known=SpeciesR2.standard(raw)?.id ?: SpeciesR2.exact(raw)?.id
    val label=SpeciesR2.exact(name)?.id
    if(known!=null && label!=null && known!=label) return null
    return known ?: label.takeIf { raw.isBlank() || raw.startsWith("manual_") }
}

internal fun RemoteCatch.schoolKey():String? =
    if(speciesId.isNotBlank() && confirmedSpecies==null) null else speciesKey(speciesId,speciesName)

/** Never mark a species used until its first valid attachment has been acquired. */
internal class SchoolSlots(primary:RemoteCatch) {
    private val ids=hashSetOf(primary.id)
    private val kinds=mutableSetOf(primary.schoolKey())
    val full get()=kinds.size>=5
    fun candidate(record:RemoteCatch):String? {
        if(full || record.id.isBlank() || record.imageUrl.isBlank() || !ids.add(record.id)) return null
        return record.schoolKey()?.takeUnless { it in kinds }
    }
    fun accept(kind:String){ kinds.add(kind) }
}

internal fun identity(owner:String,r:RemoteCatch,digest:String,spec:RealmSpec?,revision:Long)=
    listOf(owner,r.id,r.clientRecordId,r.imageUrl,digest,revision,spec?.owner?.sha,spec?.sceneSha,
        spec?.maskSha,spec?.revision,spec?.cut,spec?.uprightWidth,spec?.uprightHeight,
        spec?.material).joinToString("|")

internal class SchoolFish(val record:RemoteCatch,val version:String,val body:HomeRealmBody,
                          val changes:StateFlow<Long>,val revision:Long) {
    val style=SwimStyle.of(record.schoolKey())
}

@OptIn(ExperimentalCoroutinesApi::class)
private val schoolDecoder=Dispatchers.IO.limitedParallelism(1)
private suspend fun smallFish(context:Context,owner:String,r:RemoteCatch,url:String?,token:String):SchoolFish? {
    val changes=RealmArchive.attachmentRevision(owner,r.id,r.clientRecordId)
    val rev=changes.value
    if(!RealmMaster.archive(context).hasCandidate(owner,r.id,r.clientRecordId)) return null
    var digest=""
    if(loadAquaGlassPlanSourceBitmap(url,token,96,96){digest=it}==null) return null
    val (spec,body)=HomeRealmBody.restore(context,owner,r.id,r.clientRecordId,r.imageUrl,digest,true) ?: return null
    if(changes.value!=rev || Lake.entries.none { it.id==spec.scene }) {
        body.close()
        return null
    }
    return SchoolFish(r,identity(owner,r,digest,spec,rev),body,changes,rev)
}

/** One serial job, at most four live companions plus a retained leader on handover.
 * Existing page leases are never closed by the school. No full-page load for a slot. */
@Composable
internal fun rememberSchool(context:Context,owner:String,records:List<RemoteCatch>,page:RealmPage?,
                            pages:Map<Int,RealmPage?>,resolve:(String?)->String?,token:String):List<SchoolFish>{
    val pool=remember(owner,records,token){ mutableStateMapOf<String,SchoolFish>() }
    DisposableEffect(pool){ onDispose { pool.values.forEach { it.body.close() } } }
    val stale=pool.values.filter { it.changes.collectAsState().value!=it.revision }
    val ready=pages.values.filterNotNull()
    val current=page?.takeIf { it.playable && it.record.schoolKey()!=null }
    val slots=remember(pool,current,stale,ready,pool.values.toList()) {
        if(current==null) emptyList() else buildList {
            val used=SchoolSlots(current.record)
            for(r in records) {
                if(used.full) break
                val key=used.candidate(r) ?: continue
                val fish=pool[r.id] ?: continue
                if(fish !in stale) { add(fish);used.accept(key) }
            }
        }
    }
    LaunchedEffect(pool,current,stale,ready) {
        stale.forEach { pool.remove(it.record.id)?.body?.close() }
        if(current==null) return@LaunchedEffect
        // Keep an independent small mesh ready for the outgoing leader. A selection
        // outside the three pager slots can then demote it without a second decode.
        val lead=current.record
        if(pool[lead.id]?.version!=current.version){
            val flow=RealmArchive.attachmentRevision(owner,lead.id,lead.clientRecordId)
            pool.put(lead.id,SchoolFish(lead,current.version,current.body!!.companionLease(),flow,flow.value))?.body?.close()
        }
        val used=SchoolSlots(current.record)
        val keep=mutableSetOf(current.record.id)
        for((index,r) in records.withIndex()) {
            if(used.full) break
            val key=used.candidate(r) ?: continue
            ensureActive()
            val visible=pages[index]
            if(index in pages && visible==null && pool[r.id]==null) continue
            val cached=pool[r.id]
            val fish=when {
                visible!=null && !visible.playable -> null
                cached!=null && (visible==null || cached.version==visible.version) -> cached
                visible!=null -> {
                    val flow=RealmArchive.attachmentRevision(owner,r.id,r.clientRecordId)
                    SchoolFish(r,visible.version,visible.body!!.companionLease(),flow,flow.value)
                }
                else -> {
                    val url=resolve(r.imageUrl)
                    withContext(schoolDecoder) {
                        try { smallFish(context,owner,r,url,token) }
                        catch(e:CancellationException){ throw e }
                        catch(_:Exception){ null }
                    }
                }
            } ?: continue
            if(fish.changes.value!=fish.revision) { fish.body.close();continue }
            if(fish!==cached) { pool.put(r.id,fish)?.body?.close() }
            used.accept(key)
            keep.add(r.id)
        }
        for(id in pool.keys.toList()) if(id !in keep) pool.remove(id)?.body?.close()
    }
    return slots
}
