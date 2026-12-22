package com.yujian.ai.ui.recognition.v3

import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import java.io.*
import java.security.MessageDigest

/** Private immutable lossless cutout + reconstruction parameters, keyed by account and real record ID.
 * A prepared write survives process death between server commit and the verified ID mapping.
 */
class RealmArchive(private val root:File) {
    data class Entry(val owner:String,val id:String,val client:String,val imageVersion:String,
                     val spec:RealmSpec,val png:ByteArray)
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
            o.writeUTF(RealmSpec.VERSION)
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
            check(tmp.renameTo(file))
        } finally { if(tmp.exists()) tmp.delete() }
    }

    private fun read(file:File):Entry? {
        if(!file.isFile) return null
        require(file.length() in 33L..MAX+262144L)
        val digest=MessageDigest.getInstance("SHA-256")
        return file.inputStream().buffered().use { input ->
            val expected=ByteArray(32)
            DataInputStream(input).readFully(expected)
            val d=DataInputStream(java.security.DigestInputStream(input,digest))
            require(d.readUTF()==RealmSpec.VERSION)
            val owner=d.readUTF();val id=d.readUTF();val client=d.readUTF();val image=d.readUTF()
            val session=d.readUTF();val attempt=d.readUTF();val key=d.readUTF();val sha=d.readUTF()
            val mask=d.readUTF();val scene=d.readUTF();val version=d.readUTF()
            fun rect()=Rect(d.readFloat(),d.readFloat(),d.readFloat(),d.readFloat())
            val identity=ScanOwner(session,attempt,key,sha,d.readLong())
            val revision=d.readInt()
            val w=d.readFloat();val h=d.readFloat()
            val uw=d.readInt();val uh=d.readInt()
            val spec=RealmSpec(identity,mask,scene,revision,version,w,h,rect(),rect(),uw,uh,rect(),rect(),
                Offset(d.readFloat(),d.readFloat()),d.readInt())
            val size=d.readInt()
            require(size in 1..MAX && size<file.length())
            val png=ByteArray(size)
            d.readFully(png)
            check(d.read()==-1 && MessageDigest.isEqual(expected,digest.digest()))
            Entry(owner,id,client,image,spec,png)
        }
    }

    fun prepare(owner:String,client:String,source:ScanOwner,spec:RealmSpec,png:ByteArray,preparedVersion:String="") = synchronized(lock) {
        require(spec.owner==source)
        val file=path(owner,client,true)
        val existing=read(file)
        if (existing==null) write(file,Entry(owner,"",client,preparedVersion,spec,png))
        else require(existing.spec==spec && existing.imageVersion==preparedVersion && existing.client==client && existing.owner==owner)
    }

    fun resolve(owner:String,record:String,client:String?,image:String):Entry? = synchronized(lock) {
        val file=path(owner,record,false)
        if (!file.isFile && (client.isNullOrBlank() || !path(owner,client,true).isFile)) return@synchronized null
        val version=mediaVersion(owner,image)
        val existing=read(file)
        if (existing!=null) {
            require(existing.owner==owner && existing.id==record && existing.imageVersion==version &&
                (client.isNullOrBlank() || existing.client==client))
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
        staged.delete()
        result
    }

    fun migrate(from:String,oldId:String,oldVersion:String,to:String,newId:String,newVersion:String,client:String,newClient:String=client) =
        synchronized(lock) {
            require(from!=to)
            val saved=resolve(from,oldId,client,oldVersion) ?: return@synchronized
            val target=path(to,newId,false)
            val existing=read(target)
            if(existing==null) write(target,saved.copy(owner=to,id=newId,imageVersion=newVersion,client=newClient))
            val verified=checkNotNull(resolve(to,newId,newClient,newVersion))
            check(verified.spec==saved.spec && verified.png.contentEquals(saved.png))
            remove(from,oldId,client)
        }

    fun remove(owner:String,id:String,client:String?) = synchronized(lock) {
        path(owner,id,false).delete()
        if (!client.isNullOrBlank()) path(owner,client,true).delete()
    }
    fun discard(owner:String,client:String) = synchronized(lock) { path(owner,client,true).delete() }
    companion object {
        private val lock=Any()
        private const val MAX=32*1024*1024
    }
}
