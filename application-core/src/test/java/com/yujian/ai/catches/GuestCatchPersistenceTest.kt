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

    private fun archive(directory: File, store: Disk = Disk(), owner: String = "one", failCommit: Boolean = false, failMapping: Boolean = false): GuestCatchRepository {
        fun entry(k: Any?) = File(directory, "$k.json")
        val editorType = SharedPreferences.Editor::class.java
        val prefsType = SharedPreferences::class.java
        val next = mutableMapOf<Any?, String?>()
        val editor = Proxy.newProxyInstance(editorType.classLoader, arrayOf(editorType)) { proxy, method, args ->
            when (method.name) {
                "putString" -> { next[args!![0]] = args[1] as String; proxy }
                "remove" -> { next[args!![0]] = null; proxy }
                "commit" -> {
                    if ((failCommit && "records" in next) ||
                        (failMapping && next["record_migrations"]?.contains("DONE") == true)) false else {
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
    private class Server : GuestSyncApi {
        val saved = mutableMapOf<String, RemoteCatch>()
        var uploads = 0
        var writes = 0
        var loseSecond = false
        var readable = true
        var beforeUpload: () -> Unit = {}
        override suspend fun capabilities() {}
        override suspend fun lookup(id: String) = saved[id]
        override suspend fun upload(record: RemoteCatch): UploadedCatchImage {
            beforeUpload()
            return UploadedCatchImage((++uploads).toString(), "")
        }
        override suspend fun save(record: RemoteCatch, upload: UploadedCatchImage): RemoteCatch {
            val id = "remote_" + (++writes)
            val result = record.copy(id = id, clientRecordId = record.id, imageUrl = "/api/v1/catches/$id/media")
            saved[record.id] = result
            if (loseSecond && writes == 2) throw java.net.SocketTimeoutException()
            return result
        }
        override suspend fun detail(id: String) = saved.values.single { it.id == id }
        override suspend fun media(record: RemoteCatch) { check(readable) }
    }

    private suspend fun seed(dir: File, count: Int): List<RemoteCatch> {
        val repo = archive(dir)
        val source = folder.newFile().apply { writeBytes(byteArrayOf(1, 2, 3)) }
        return List(count) { index ->
            repo.saveCatch(source, CatchSaveDraft("species", "鱼", .9f, "m", clientRecordId = "intent$index"))
        }
    }

    @Test fun readOnlyRestartThenRetryKeepsThreeUniqueRecordsAndNoCrossAccountWrites() = runBlocking {
        val dir = folder.newFolder()
        val sources = seed(dir, 3)
        val api = Server().apply { loseSecond = true }
        val lost = archive(dir).reconcile("A", false, { true }, api)
        assertEquals(SyncStage.SAVE, lost.failure)
        assertEquals(1, lost.confirmed)
        assertEquals(2, api.writes)
        assertEquals(GuestSyncResult(), archive(dir).reconcile("B", false, { true }, api))
        val checked = archive(dir).reconcile("A", true, { true }, api)
        assertEquals(GuestSyncResult(confirmed = 2, missing = 1), checked)
        assertEquals(2, api.uploads)
        assertEquals(2, api.writes)
        assertEquals(GuestSyncResult(confirmed = 3), archive(dir).reconcile("A", false, { true }, api))
        archive(dir).reconcile("A", false, { true }, api)
        assertEquals(3, api.writes)
        assertEquals(3, api.uploads)
        assertEquals(sources.map { it.id }.toSet(), api.saved.keys)
        assertTrue(sources.all { File(it.imageUrl).length() == 3L })
        assertTrue(archive(dir).listCatches().isEmpty())
    }

    @Test fun damagedPhotoUnreadableRemoteAndMappingFaultNeverDeleteSource() = runBlocking {
        val dir = folder.newFolder()
        val sources = seed(dir, 2)
        File(sources.first().imageUrl).writeBytes(byteArrayOf())
        val api = Server().apply { readable = false }
        val media = archive(dir).reconcile("A", false, { true }, api)
        assertEquals(1, media.damaged)
        assertEquals(SyncStage.MEDIA, media.failure)
        api.readable = true
        val attachment = archive(dir).reconcile("A", true, { true }, api) { _, _ -> error("deferred") }
        assertEquals(SyncStage.ATTACHMENTS, attachment.failure)
        val mapping = archive(dir, failMapping = true).reconcile("A", true, { true }, api)
        assertNotNull(mapping.failure)
        assertEquals(2, archive(dir).listCatches().size)
        assertEquals(1, api.writes)
        assertTrue(sources.all { File(it.imageUrl).exists() })
        val complete = archive(dir).reconcile("A", true, { true }, api)
        assertEquals(SyncAction.DETAILS, complete.action)
        assertEquals(1, complete.confirmed)
        assertEquals(1, api.writes)
    }

    @Test fun profileRefreshAndReauthenticationHaveDistinctOrderingFences() = runBlocking {
        val dir = folder.newFolder()
        seed(dir, 1)
        val manager = com.yujian.ai.session.UserSessionManager(com.yujian.ai.InMemorySharedPreferences())
        val active = com.yujian.ai.session.UserSession("fixture", "A", "test", "old")
        val generation = manager.saveCommitted(active)
        val profile = com.yujian.ai.auth.AccountProfile("A", "test", "new", null)
        val refresh = manager.beginProfileRequest(active, generation)
        val edit = manager.beginProfileRequest(active, generation)
        val api = Server().apply {
            beforeUpload = {
                assertNotNull(manager.updateProfile(active, generation, edit, profile))
                assertNull(manager.updateProfile(active, generation, refresh, profile.copy(nickname = "stale")))
            }
        }
        val result = archive(dir).reconcile("A", false, { manager.matches(active, generation) }, api)
        assertEquals(1, result.confirmed)
        assertEquals("new", manager.current()?.nickname)
        assertEquals(generation, manager.currentGeneration())
        val other = folder.newFolder()
        seed(other, 1)
        api.saved.clear()
        api.beforeUpload = { manager.clearCommitted(); manager.saveCommitted(active) }
        val stale = runCatching { archive(other).reconcile("A", false, { manager.matches(active, generation) }, api) }
        assertTrue(stale.exceptionOrNull() is kotlinx.coroutines.CancellationException)
        assertEquals(1, api.writes)
        assertNull(manager.updateProfile(active, generation, edit, profile))
        manager.saveCommitted(active.copy(userId = "B"))
        assertNull(manager.updateProfile(active, generation, edit, profile))
        assertEquals("B", manager.current()?.userId)
    }
}
