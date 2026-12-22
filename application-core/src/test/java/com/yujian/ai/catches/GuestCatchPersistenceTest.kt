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
    private fun archive(directory: File): GuestCatchRepository {
        val records = File(directory, "records.json")
        val editorType = SharedPreferences.Editor::class.java
        val prefsType = SharedPreferences::class.java
        var next = ""
        val editor = Proxy.newProxyInstance(editorType.classLoader, arrayOf(editorType)) { proxy, method, args ->
            when (method.name) {
                "putString" -> { next = args!![1] as String; proxy }
                "commit" -> { records.writeText(next); true }
                else -> error(method.name)
            }
        }
        val prefs = Proxy.newProxyInstance(prefsType.classLoader, arrayOf(prefsType)) { _, method, args ->
            when (method.name) {
                "getString" -> if (records.isFile) records.readText() else args!![1]
                "edit" -> editor
                else -> error(method.name)
            }
        } as SharedPreferences
        return GuestCatchRepository(prefs, directory)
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
}
