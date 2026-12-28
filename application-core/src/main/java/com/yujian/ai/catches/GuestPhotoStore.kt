package com.yujian.ai.catches

import android.graphics.BitmapFactory
import android.system.Os
import android.system.OsConstants
import java.io.File
import java.io.FileOutputStream
import java.io.IOException
import java.security.MessageDigest

internal data class PhotoIdentity(val bytes: Long, val hash: String)

internal open class GuestPhotoStore {
    open fun syncDirectory(directory: File) {
        val fd = Os.open(directory.path, OsConstants.O_RDONLY, 0)
        try { Os.fsync(fd) } finally { Os.close(fd) }
    }

    open fun writeChunk(out: FileOutputStream, data: ByteArray, size: Int) = out.write(data, 0, size)

    open fun syncFile(out: FileOutputStream) = out.fd.sync()

    // All writers share the archive lock. Check the leaf without following even
    // a dangling link, then rename inside the same private directory.
    open fun publish(temp: File, destination: File) {
        try {
            Os.lstat(destination.path)
            throw IOException("照片归档已存在")
        } catch (error: android.system.ErrnoException) {
            if (error.errno != OsConstants.ENOENT) throw error
        }
        Os.rename(temp.path, destination.path)
    }

    open fun decode(file: File) {
        val bitmap = BitmapFactory.decodeFile(file.path, BitmapFactory.Options().apply { inSampleSize = 4 })
            ?: throw IOException("照片无法解码")
        bitmap.recycle()
    }

    private fun transfer(file: File, out: FileOutputStream?): PhotoIdentity {
        val md = MessageDigest.getInstance("SHA-256")
        val size = file.length()
        if (!file.isFile || size <= 0) throw IOException("照片不可用")
        var total = 0L
        file.inputStream().buffered().use { input ->
            val buffer = ByteArray(32768)
            while (true) {
                val n = input.read(buffer)
                if (n < 0) break
                if (out != null) writeChunk(out, buffer, n)
                md.update(buffer, 0, n)
                total += n
            }
        }
        if (size != total || file.length() != total) throw IOException("照片写入不完整")
        return PhotoIdentity(total, md.digest().joinToString("") { "%02x".format(it.toInt() and 255) })
    }

    fun identity(file: File) = transfer(file, null)

    fun verify(file: File, expected: PhotoIdentity) {
        // Android may resolve /data/user/0 to /data/data in the app process.
        // Canonicalize the trusted parent separately so a symlink leaf still fails.
        val parent = requireNotNull(file.parentFile).canonicalFile
        if (File(parent, file.name) != file.canonicalFile) throw IOException("照片路径不一致")
        if (identity(file) != expected)
            throw IOException("照片内容不一致")
        decode(file)
    }

    // Called under the archive lock. Remove only our abandoned staging files.
    fun recover(directory: File) {
        val pattern = Regex("""[.]guest_[0-9a-f]{32}-[0-9-]+[.]part""")
        directory.listFiles()?.filter { it.isFile && pattern.matches(it.name) }?.forEach {
            if (!it.delete()) throw IOException("照片暂存清理失败")
        }
    }

    fun stage(source: File, target: File, expected: PhotoIdentity) {
        val directory = requireNotNull(target.parentFile)
        val temp = File.createTempFile(".${target.nameWithoutExtension}-", ".part", directory)
        try {
            temp.outputStream().use { out ->
                if (transfer(source, out) != expected) throw IOException("原照已变化")
                syncFile(out)
            }
            verify(temp, expected)
            publish(temp, target)
        } finally {
            temp.delete()
        }
        syncDirectory(directory)
    }
}
