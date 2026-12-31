package com.yujian.ai.achievements

import java.io.File

/** Local-only snapshots. Neither mutable account state nor a URL belongs in this store. */
class BadgeStore(private val root: File) {
    data class Snapshot(val catalog: BadgeCatalog, val folder: File)

    private val index get() = File(root, "current")
    private fun ids() = if (index.isFile) index.readLines().filter { it in trusted }.take(2) else emptyList()
    private fun open(dir: File, id: String): Snapshot {
        val raw = File(dir, "catalog.json").readBytes()
        val catalog = BadgeCatalog.read(raw, setOf(id))
        catalog.badges.values.forEach { badge ->
            badge.files.forEach { f ->
                val file = File(dir, f.path)
                require(file.canonicalFile == file.absoluteFile && file.length() == f.bytes.toLong())
                require(f.verify(file.readBytes()))
            }
        }
        return Snapshot(catalog, dir)
    }

    @Synchronized fun current(): Snapshot? = ids().firstNotNullOfOrNull {
        runCatching { open(File(root, it), it) }.getOrNull()
    }

    /** Call on an I/O worker. Only catalog revisions pinned in this binary can be activated. */
    @Synchronized fun install(indexBytes: ByteArray, read: (BadgeFile) -> ByteArray): Snapshot {
        val catalog = BadgeCatalog.read(indexBytes, trusted)
        val id = indexBytes.digest()
        require(root.isDirectory || root.mkdirs())
        val target = File(root, id)
        if (!target.exists()) {
            val staging = File(root, "stage-" + java.util.UUID.randomUUID()).also { check(it.mkdir()) }
            try {
                File(staging, "catalog.json").writeBytes(indexBytes)
                catalog.badges.values.forEach { b ->
                    b.files.forEach { f ->
                        val bytes = read(f)
                        require(f.verify(bytes))
                        File(staging, f.path).apply { parentFile!!.mkdirs(); writeBytes(bytes) }
                    }
                }
                open(staging, id)
                check(staging.renameTo(target))
            } finally {
                staging.deleteRecursively()
            }
        }
        val next = open(target, id)
        val tmp = File.createTempFile("pointer-", null, root)
        try {
            tmp.writeText((listOf(id) + ids()).distinct().take(2).joinToString("\n"))
            check(tmp.renameTo(index))
        } finally {
            tmp.delete()
        }
        return next
    }

    companion object {
        internal val trusted = setOf(
            "59e4ad432089f4d189007bab806a2d525d426f5ac7bef2d35f2557727fddf613",
            "b374e78b5998bb825d3eb138ad92fc1f51826a271705c24a16c17cd00f6fd32a",
        )
        fun packaged(bytes: ByteArray): BadgeCatalog = BadgeCatalog.read(bytes, trusted)
    }
}
