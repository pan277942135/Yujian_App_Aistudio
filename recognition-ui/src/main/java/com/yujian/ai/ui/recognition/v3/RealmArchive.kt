package com.yujian.ai.ui.recognition.v3

import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import java.io.*
import java.lang.ref.WeakReference
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import java.security.MessageDigest

/** Private immutable lossless cutout + reconstruction parameters, keyed by account and real record ID.
 * A prepared write survives process death between server commit and the verified ID mapping.
 */
class RealmArchive(private val root:File) {
    data class Entry(val owner:String,val id:String,val client:String,val imageVersion:String,
                     val spec:RealmSpec,val png:ByteArray, val proof:ByteArray?=null)
    private fun digest(bytes:ByteArray)=MessageDigest.getInstance("SHA-256").digest(bytes)
    // A guest media path can be reused. Bind its bytes as well as the path, before ID promotion.
    internal fun mediaVersion(owner:String, image:String):String {
        require(image.isNotBlank())
        if (!owner.startsWith("guest:")) return image
        val file = File(image.removePrefix("file://"))
        require(file.isAbsolute && file.isFile && file.length()>0)
        val hash = MessageDigest.getInstance("SHA-256")
        file.inputStream().buffered().use { stream ->
            val bytes = ByteArray(32768)
            while (true) {
                val n = stream.read(bytes)
                if (n < 0) break
                hash.update(bytes,0,n)
            }
        }
        return image+"#"+hash.digest().joinToString("") { "%02x".format(it) }
    }
    private fun path(account:String,key:String,staged:Boolean):File {
        require(account.isNotBlank() && key.isNotBlank())
        val id=digest((account.length.toString()+":"+account+key).toByteArray()).joinToString("") { "%02x".format(it) }
        return File(root,(if(staged) "pending-" else "record-")+id)
    }
    private fun write(file:File, entry:Entry) {
        val s=entry.spec
        val buffer=ByteArrayOutputStream()
        DataOutputStream(buffer).use { o ->
            val paired = s.cardHash.isNotEmpty()
            o.writeUTF(when {
                entry.proof != null -> RealmSpec.VERSION + "/base29"
                paired -> RealmSpec.VERSION + "/pair1"
                else -> RealmSpec.VERSION
            })
            entry.proof?.let {
                require(paired && V131Options.parse(s.material) != null)
                RealmBase.decode(it)
                o.writeInt(it.size)
                o.write(it)
            }
            if (paired) {
                o.writeUTF(s.material)
                o.writeUTF(s.cardHash)
            }
            for(text in listOf(entry.owner,entry.id,entry.client,entry.imageVersion,s.owner.session,s.owner.attempt,
                    s.owner.image,s.owner.sha,s.maskSha,s.scene,s.sceneSha)) o.writeUTF(text)
            o.writeLong(s.owner.version)
            o.writeInt(s.revision)
            o.writeFloat(s.width)
            o.writeFloat(s.height)
            o.writeInt(s.uprightWidth)
            o.writeInt(s.uprightHeight)
            for(r in listOf(s.crop,s.photo,s.cut,s.bounds)) {
                o.writeFloat(r.left);o.writeFloat(r.top);o.writeFloat(r.right);o.writeFloat(r.bottom)
            }
            o.writeFloat(s.centroid.x);o.writeFloat(s.centroid.y)
            o.writeInt(s.side)
            require(entry.png.size in 1..MAX)
            o.writeInt(entry.png.size)
        }
        val header=buffer.toByteArray()
        val md=MessageDigest.getInstance("SHA-256")
        md.update(header)
        md.update(entry.png)
        check(root.isDirectory || root.mkdirs())
        val tmp=File.createTempFile("realm-",".part",root)
        try {
            FileOutputStream(tmp).use { out ->
                out.write(md.digest()); out.write(header); out.write(entry.png)
                out.fd.sync()
            }
            if (V131Options.parse(s.material)!=null) {
                require(read(tmp)?.let { it.spec==s && it.owner==entry.owner &&
                    it.client==entry.client && it.id==entry.id && it.imageVersion==entry.imageVersion }==true)
                validateDisplay(entry.png,s,entry.proof)
            }
            check(tmp.renameTo(file))
            syncDirectory()
        } finally { if(tmp.exists()) tmp.delete() }
    }

    // Optional sidecar bound to the digest of the complete verified R14 record. It is
    // never required to read the original and cannot be transplanted across owners.
    private fun syncDirectory() {
        if (android.os.Build.VERSION.SDK_INT >= 21) {
            val fd = android.system.Os.open(root.absolutePath, android.system.OsConstants.O_RDONLY, 0)
            try { android.system.Os.fsync(fd) } finally { android.system.Os.close(fd) }
        }
    }

    private fun attachment(file:File)=File(root,file.name+".wet")
    private fun binding(file:File):ByteArray = file.inputStream().use {
        ByteArray(32).also { bytes -> DataInputStream(it).readFully(bytes) }
    }

    private fun validateDisplay(bytes:ByteArray,s:RealmSpec,proof:ByteArray?=null,original:Boolean=true) {
        val w=s.cut.width.toInt()
        val h=s.cut.height.toInt()
        require(w.toLong()*h in 1L..FishWorkGrid.MAX_SOURCE && FishWorkGrid.forSpec(s)!=null)
        val bounds=android.graphics.BitmapFactory.Options().apply { inJustDecodeBounds=true }
        android.graphics.BitmapFactory.decodeByteArray(bytes,0,bytes.size,bounds)
        require(bounds.outWidth==w && bounds.outHeight==h)
        val decoded=checkNotNull(android.graphics.BitmapFactory.decodeByteArray(bytes,0,bytes.size))
        try {
            require(decoded.width==w && decoded.height==h)
            proof?.let { RealmBase.decode(it).validate(decoded,s,original) }
        } finally { decoded.recycle() }
    }

    internal fun attachBound(entry:Entry,png:ByteArray) = synchronized(lock) {
        val file=path(entry.owner,entry.id,false)
        val current=checkNotNull(read(file)) { "MISSING_BINDING" }
        require(V131Options.parse(entry.spec.material)!=null && current.spec==entry.spec &&
            current.owner==entry.owner && current.client==entry.client && current.id==entry.id &&
            current.imageVersion==entry.imageVersion && current.proof.contentEquals(entry.proof))
        saveLayer(file,DISPLAY_VERSION,png)
        changed(current)
    }

    private fun saveLayer(file:File, variant:Int, png:ByteArray) {
        require(png.size in 1..MAX_LAYER)
        val tmp=File.createTempFile("wet-",".part",root)
        try {
            FileOutputStream(tmp).use { output ->
                val data=DataOutputStream(output.buffered())
                data.writeInt(variant)
                data.write(binding(file))
                data.write(digest(png))
                data.write(png)
                data.flush()
                output.fd.sync()
            }
            if (variant==DISPLAY_VERSION) {
                val payload=loadLayer(file,tmp)
                require(payload!=null && payload.first==variant && png.contentEquals(payload.second))
                val current = checkNotNull(read(file))
                validateDisplay(payload.second,current.spec,current.proof,false)
            }
            check(tmp.renameTo(attachment(file)))
            syncDirectory()
        } finally { tmp.delete() }
    }

    private fun loadLayer(file:File,layer:File=attachment(file)):Pair<Int,ByteArray>? {
        if (!layer.isFile || layer.length() !in 69L..MAX_LAYER+68L) return null
        return DataInputStream(layer.inputStream().buffered()).use {
            val variant=it.readInt()
            val key=ByteArray(32)
            val sha=ByteArray(32)
            it.readFully(key)
            it.readFully(sha)
            val png=ByteArray(layer.length().toInt()-68)
            it.readFully(png)
            if (key.contentEquals(binding(file)) && sha.contentEquals(digest(png))) variant to png else null
        }
    }

    internal fun attach(owner:String, client:String, spec:RealmSpec, variant:Int, png:ByteArray) =
        synchronized(lock) {
            val file=path(owner,client,true)
            val entry=read(file) ?: return@synchronized
            if (entry.spec==spec && entry.owner==owner && entry.client==client) saveLayer(file,variant,png)
        }

    internal fun layer(entry:Entry,variant:Int):ByteArray? = synchronized(lock) {
        val file=path(entry.owner,entry.id,false)
        val pair=loadLayer(file) ?: return@synchronized null
        val current=read(file) ?: return@synchronized null
        if (pair.first==variant && current.spec==entry.spec && current.owner==entry.owner &&
            current.id==entry.id && current.client==entry.client && current.imageVersion==entry.imageVersion && current.proof.contentEquals(entry.proof))
            pair.second else null
    }

    private fun promoteLayer(staged:File,target:File,entry:Entry,retainSource:Boolean=false) {
        val display=V131Options.parse(entry.spec.material)!=null
        if (!display && !com.yujian.ai.recognition.ui.BuildConfig.R22) return
        val (variant,png)=runCatching { loadLayer(staged) }.getOrNull() ?: return
        if(display) require(variant==DISPLAY_VERSION)
        // Migration is a rebind. Verify the destination before removing the guest copy.
        if (entry.proof != null) {
            // An attachment failure must not invalidate the already committed safe record.
            if (runCatching { saveLayer(target,variant,png) }.isFailure) return
        } else saveLayer(target,variant,png)
        val bound=checkNotNull(loadLayer(target))
        check(bound.first==variant && bound.second.contentEquals(png))
        if(!retainSource) attachment(staged).delete()
        changed(entry)
    }

    private fun read(file:File):Entry? {
        if(!file.isFile) return null
        require(file.length() in 33L..MAX+262144L+RealmBase.MAX_PROOF)
        val digest=MessageDigest.getInstance("SHA-256")
        return file.inputStream().buffered().use { input ->
            val expected=ByteArray(32)
            DataInputStream(input).readFully(expected)
            val d=DataInputStream(java.security.DigestInputStream(input,digest))
            val format = d.readUTF()
            val proof = if (format == RealmSpec.VERSION + "/base29") {
                val count = d.readInt()
                require(count in 1..RealmBase.MAX_PROOF)
                ByteArray(count).also { d.readFully(it); RealmBase.decode(it) }
            } else null
            val paired = proof != null || format == RealmSpec.VERSION + "/pair1"
            require(paired || format == RealmSpec.VERSION)
            val material = if (paired) d.readUTF() else "A"
            val cardHash = if (paired) d.readUTF() else ""
            if (paired) require(cardHash.isNotEmpty())
            val owner=d.readUTF();val id=d.readUTF();val client=d.readUTF();val image=d.readUTF()
            val session=d.readUTF();val attempt=d.readUTF();val key=d.readUTF();val sha=d.readUTF()
            val mask=d.readUTF();val scene=d.readUTF();val version=d.readUTF()
            fun rect()=Rect(d.readFloat(),d.readFloat(),d.readFloat(),d.readFloat())
            val identity=ScanOwner(session,attempt,key,sha,d.readLong())
            val revision=d.readInt()
            val w=d.readFloat();val h=d.readFloat()
            val uw=d.readInt();val uh=d.readInt()
            val spec=RealmSpec(identity,mask,scene,revision,version,w,h,rect(),rect(),uw,uh,rect(),rect(),
                Offset(d.readFloat(),d.readFloat()),d.readInt(),material,cardHash)
            val size=d.readInt()
            require(size in 1..MAX && size<file.length())
            val png=ByteArray(size)
            d.readFully(png)
            check(d.read()==-1 && MessageDigest.isEqual(expected,digest.digest()))
            Entry(owner,id,client,image,spec,png,proof)
        }
    }

    fun prepare(owner:String,client:String,source:ScanOwner,spec:RealmSpec,png:ByteArray,
                preparedVersion:String="",display:ByteArray?=null,proof:ByteArray?=null) = synchronized(lock) {
        require(spec.owner==source)
        val file=path(owner,client,true)
        require(!tombstone(owner,client).exists()) { "REVOKED" }
        val existing=read(file)
        if (existing==null) write(file,Entry(owner,"",client,preparedVersion,spec,png,proof))
        else require(existing.spec==spec && existing.imageVersion==preparedVersion && existing.client==client &&
            existing.owner==owner && existing.png.contentEquals(png) && existing.proof.contentEquals(proof))
        if (display!=null) {
            require(V131Options.parse(spec.material)!=null)
            saveLayer(file,DISPLAY_VERSION,display)
        }
    }

    /** Cheap negative filter. A positive result still needs full resolve and proof validation. */
    fun hasCandidate(owner:String,record:String,client:String?):Boolean =
        path(owner,record,false).isFile || (!client.isNullOrBlank() && path(owner,client,true).isFile)

    fun resolve(owner:String,record:String,client:String?,image:String):Entry? = synchronized(lock) {
        val file=path(owner,record,false)
        if (!client.isNullOrBlank() && tombstone(owner,client).exists()) return@synchronized null
        if (!file.isFile && (client.isNullOrBlank() || !path(owner,client,true).isFile)) return@synchronized null
        val version=mediaVersion(owner,image)
        val existing=read(file)
        if (existing!=null) {
            require(existing.owner==owner && existing.id==record && existing.imageVersion==version &&
                (existing.client==client || (existing.proof==null && client.isNullOrBlank())))
            // Process death between binding the record and promoting the sidecar.
            // Recover from the verified pending write without saving the business record again.
            if(V131Options.parse(existing.spec.material)!=null && !client.isNullOrBlank()) {
                val pending=path(owner,client,true)
                val data=runCatching { read(pending) }.getOrNull()
                if(data!=null && data.owner==owner && data.client==client && data.id.isEmpty() &&
                    data.spec==existing.spec && data.proof.contentEquals(existing.proof) && data.png.contentEquals(existing.png) &&
                    (data.imageVersion.isEmpty() || data.imageVersion==version.substringAfterLast("#"))) {
                    promoteLayer(pending,file,existing)
                    if (!attachment(pending).exists()) pending.delete()
                }
            }
            return@synchronized existing
        }
        if(client.isNullOrBlank()) return@synchronized null
        val staged=path(owner,client,true)
        val data=read(staged) ?: return@synchronized null
        require(data.owner==owner && data.client==client && data.id.isEmpty())
        require(data.imageVersion.isEmpty() || data.imageVersion==version.substringAfterLast("#"))
        write(file,data.copy(id=record,imageVersion=version))
        val result=checkNotNull(read(file))
        require(result.spec==data.spec && result.id==record && result.imageVersion==version)
        promoteLayer(staged,file,result)
        if(result.proof!=null || V131Options.parse(result.spec.material)==null) changed(result)
        staged.delete()
        result
    }

    fun migrate(from:String,oldId:String,oldVersion:String,to:String,newId:String,newVersion:String,client:String,newClient:String=client,retainSource:Boolean=false) =
        synchronized(lock) {
            require(from!=to)
            val saved=resolve(from,oldId,client,oldVersion) ?: return@synchronized
            val target=path(to,newId,false)
            require(!tombstone(to,newClient).exists())
            val existing=read(target)
            if(existing==null) write(target,saved.copy(owner=to,id=newId,imageVersion=newVersion,client=newClient))
            val verified=checkNotNull(resolve(to,newId,newClient,newVersion))
            check(verified.spec==saved.spec && verified.png.contentEquals(saved.png))
            promoteLayer(path(from,oldId,false),target,verified,retainSource)
            if(!retainSource) remove(from,oldId,client)
        }

    private fun tombstone(owner:String,client:String) = File(root,path(owner,client,true).name+".revoked")

    fun remove(owner:String,id:String,client:String?) = synchronized(lock) {
        if (!client.isNullOrBlank()) {
            check(root.isDirectory || root.mkdirs())
            val marker = tombstone(owner,client)
            check(marker.createNewFile() || marker.exists())
            syncDirectory()
        }
        attachment(path(owner,id,false)).delete()
        path(owner,id,false).delete()
        if (!client.isNullOrBlank()) discard(owner,client)
    }
    fun discard(owner:String,client:String) = synchronized(lock) {
        attachment(path(owner,client,true)).delete()
        path(owner,client,true).delete()
    }
    companion object {
        internal const val DISPLAY_VERSION=13101
        private val lock=Any()
        // Keep subscriptions weak. A detail page never waits for the disk-write lock.
        private data class RecordKey(val account:String,val id:String,val client:String?)
        private val revisions=mutableMapOf<RecordKey,WeakReference<MutableStateFlow<Long>>>()
        fun attachmentRevision(account:String,id:String,client:String?):StateFlow<Long> = synchronized(revisions) {
            val key=RecordKey(account,id,client?.takeIf { it.isNotBlank() })
            revisions.entries.removeAll { it.value.get()==null }
            revisions[key]?.get() ?: MutableStateFlow(0L).also { revisions[key]=WeakReference(it) }
        }
        private fun changed(entry:Entry)=synchronized(revisions) {
            for ((key,ref) in revisions) {
                if (key.account!=entry.owner || key.id!=entry.id || key.client!=null && key.client!=entry.client) continue
                ref.get()?.let { it.value=it.value+1 }
            }
        }
        private const val MAX_LAYER=32*1024*1024
        private const val MAX=32*1024*1024
    }
}
