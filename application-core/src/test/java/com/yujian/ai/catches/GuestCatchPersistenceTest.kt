package com.yujian.ai.catches

import android.content.SharedPreferences
import kotlinx.coroutines.runBlocking
import org.junit.Assert.*
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.io.File
import java.lang.reflect.Proxy

class GuestCatchPersistenceTest {
    @get:Rule val folder = TemporaryFolder()

    // Exercise the production repository, JSON codec, commit, reread and file copy on the JVM.
    private open class Disk : GuestPhotoStore() {
        override fun syncDirectory(directory: File) {
            java.nio.channels.FileChannel.open(directory.toPath()).use { it.force(true) }
        }
        override fun publish(temp: File, destination: File) {
            java.nio.file.Files.move(temp.toPath(), destination.toPath())
        }
        override fun decode(file: File) { require(file.length() > 0) }
    }

    private fun archive(directory: File, store: Disk = Disk(), owner: String = "one", failCommit: Boolean = false): GuestCatchRepository {
        fun entry(k: Any?) = File(directory, "$k.json")
        val editorType = SharedPreferences.Editor::class.java
        val prefsType = SharedPreferences::class.java
        val next = mutableMapOf<Any?, String?>()
        val editor = Proxy.newProxyInstance(editorType.classLoader, arrayOf(editorType)) { proxy, method, args ->
            when (method.name) {
                "putString" -> { next[args!![0]] = args[1] as String; proxy }
                "remove" -> { next[args!![0]] = null; proxy }
                "commit" -> {
                    if (failCommit && "records" in next) false else {
                        next.forEach { (key, value) ->
                            if (value == null) entry(key).delete() else entry(key).writeText(value)
                        }
                        next.clear()
                        true
                    }
                }
                else -> error(method.name)
            }
        }
        val prefs = Proxy.newProxyInstance(prefsType.classLoader, arrayOf(prefsType)) { _, method, args ->
            when (method.name) {
                "getString" -> entry(args!![0]).takeIf { it.isFile }?.readText() ?: args[1]
                "edit" -> editor
                else -> error(method.name)
            }
        } as SharedPreferences
        return GuestCatchRepository(prefs, directory, store, owner)
    }

    @Test fun historicalTimePrecisionAndIdempotencySurviveReopening() = runBlocking {
        val file = folder.newFile("original.jpg").apply { writeBytes(ByteArray(4096) { it.toByte() }) }
        val dir = folder.newFolder("gallery")
        val repo = archive(dir)
        val draft = CatchSaveDraft("one","鲤鱼",.92f,"m1", clientRecordId="intent",
            metadata=CatchSaveMetadata(36.125,1.287,"湖边","晴"), capturedAt="2024-03-01T00:01:00+08:00")
        val first = repo.saveCatch(file, draft)
        assertNotEquals(first.capturedAt, first.createdAt)
        assertArrayEquals(file.readBytes(),File(first.imageUrl).readBytes())
        val fresh = archive(dir)
        assertEquals(first, fresh.saveCatch(file,draft))
        assertTrue(runCatching { fresh.saveCatch(file,draft.copy(speciesName="异名")) }.isFailure)
        val one = fresh.listCatches().single()
        assertEquals(36.125f,one.lengthCm)
        assertEquals(1.287f,one.weightKg)
        assertEquals("晴",one.story)
        assertEquals(draft.capturedAt,one.capturedAt)
        val newer = one.copy(id="2",clientRecordId="other",speciesId="two",speciesName="鲫鱼",capturedAt="2025-01-01T00:00:00Z")
        val stats = fresh.statistics(listOf(newer,one,newer.copy(id="3",clientRecordId="three"),one))
        assertEquals(2,stats.recordDays)
        assertEquals(3,stats.totalCatches)
        assertEquals(2,stats.speciesCount)
        assertEquals("鲫鱼",stats.recentSpecies)
    }
    @Test fun sameSizeConflictAndDamagedReplayCannotSucceed() = runBlocking {
        val dir = folder.newFolder("isolation")
        val repo = archive(dir)
        val source = folder.newFile("a.jpg").apply { writeBytes(byteArrayOf(1, 2, 3)) }
        val draft = CatchSaveDraft("one", "鱼", .9f, "m", clientRecordId = "retry")
        val saved = File(repo.saveCatch(source, draft).imageUrl)
        source.writeBytes(byteArrayOf(3, 2, 1))
        assertTrue(runCatching { repo.saveCatch(source, draft) }.isFailure)
        assertArrayEquals(byteArrayOf(1, 2, 3), saved.readBytes())
        saved.writeBytes(source.readBytes())
        assertTrue(runCatching { repo.saveCatch(source, draft) }.isFailure)
        assertEquals(1, repo.listCatchesDirect().size)
    }

    @Test fun interruptedPublicationAndCommitResumeOnlyWithExactIntent() = runBlocking {
        val src = folder.newFile("input.jpg").apply { writeBytes(byteArrayOf(1,2,3)) }
        val draft = CatchSaveDraft("one","鱼",.9f,"m",clientRecordId="X")
        for (fault in listOf("write", "full", "sync", "publish", "directory", "metadata")) {
            val dir = folder.newFolder(fault)
            val disk = object : Disk() {
                override fun writeChunk(out: java.io.FileOutputStream, data: ByteArray, size: Int) {
                    if (fault == "full") java.io.FileOutputStream("/dev/full").use { it.write(data, 0, size) }
                    if (fault == "write") throw java.io.IOException("write")
                    super.writeChunk(out, data, size)
                }
                override fun syncFile(out: java.io.FileOutputStream) {
                    if (fault == "sync") throw java.io.IOException("sync")
                    super.syncFile(out)
                }
                override fun publish(temp: File, destination: File) {
                    if (fault == "publish") throw java.io.IOException("publish")
                    super.publish(temp, destination)
                }
                override fun syncDirectory(directory: File) {
                    if (directory == dir && fault == "directory") throw java.io.IOException("dir")
                    super.syncDirectory(directory)
                }
            }
            val repo = archive(dir,disk,failCommit=fault=="metadata")
            assertTrue(runCatching { repo.saveCatch(src,draft) }.isFailure)
            assertTrue(repo.listCatchesDirect().isEmpty())
            assertTrue(dir.listFiles()!!.none { it.extension=="part" })
            assertTrue(runCatching { archive(dir,owner="other").saveCatch(src,draft) }.isFailure)
            assertTrue(runCatching { archive(dir).saveCatch(src,draft.copy(speciesName="草鱼")) }.isFailure)
            repeat(2) { archive(dir).saveCatch(src,draft) }
            assertEquals(1,archive(dir).listCatchesDirect().size)
            assertTrue(archive(dir,owner="other").listCatchesDirect().isEmpty())
        }
    }

    @Test fun legacyRecordAndUnknownOrphanAreNeverReplaced() = runBlocking {
        val dir = folder.newFolder("legacy")
        val input = folder.newFile("old.jpg").apply { writeBytes(byteArrayOf(1, 2, 3)) }
        val draft = CatchSaveDraft("one", "鱼", .9f, "m", clientRecordId = "old")
        val original = archive(dir).saveCatch(input, draft)
        val file = File(dir, "records.json")
        val array = org.json.JSONArray(file.readText())
        val item = array.getJSONObject(0)
        listOf("archive_owner", "photo_bytes", "photo_sha256").forEach { item.remove(it) }
        file.writeText(array.toString())
        val stray = File(dir, ".${original.id}-12345.part").apply { writeText("unfinished") }
        assertEquals(original, archive(dir).saveCatch(input, draft))
        assertFalse(stray.exists())
        val orphan = File(dir, guestCatchIdForClientRecord("other") + ".jpg").apply { writeBytes(input.readBytes()) }
        repeat(2) {
            assertTrue(runCatching { archive(dir).saveCatch(input, draft.copy(clientRecordId="other")) }.isFailure)
            assertArrayEquals(input.readBytes(), orphan.readBytes())
        }
        assertTrue(File(original.imageUrl).delete())
        repeat(2) {
            assertTrue(runCatching { archive(dir).saveCatch(input, draft) }.isFailure)
            assertEquals(original, archive(dir).listCatchesDirect().single())
        }
    }

    @Test fun canonicalParentAliasIsSafeButRedirectedLeafIsNot() {
        val dir = folder.newFolder("real")
        val alias = java.nio.file.Files.createSymbolicLink(File(folder.root,"alias").toPath(), dir.toPath()).toFile()
        val photo = File(dir,"original.jpg").apply { writeBytes(byteArrayOf(4, 5)) }
        val disk = Disk()
        val expected = disk.identity(photo)
        disk.verify(File(alias,photo.name), expected)
        val leaf = java.nio.file.Files.createSymbolicLink(File(dir,"redirect.jpg").toPath(), photo.toPath())
        assertTrue(runCatching { disk.verify(leaf.toFile(), expected) }.isFailure)
    }
}
