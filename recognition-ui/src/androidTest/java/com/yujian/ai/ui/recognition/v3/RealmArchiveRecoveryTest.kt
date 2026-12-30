package com.yujian.ai.ui.recognition.v3

import androidx.test.platform.app.InstrumentationRegistry
import java.io.File
import java.security.MessageDigest
import java.util.concurrent.Executors
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Assume.assumeTrue
import org.junit.Test

/** Only a hash-pinned copy of a newly saved, ordinary guest record. Never open the app archive. */
class RealmArchiveRecoveryTest {
    @Test fun verifiedReplayAndInterruptedWrites() {
        val pin = InstrumentationRegistry.getArguments().getString("realmSHA").orEmpty()
        assumeTrue(pin.matches(Regex("[0-9a-f]{64}")))
        val cache = InstrumentationRegistry.getInstrumentation().targetContext.cacheDir
        val fixture = File(cache,"guest-base29")
        val bytes = fixture.readBytes()
        fun sha(b: ByteArray) = MessageDigest.getInstance("SHA-256").digest(b).joinToString("") { "%02x".format(it) }
        assertEquals(pin,sha(bytes))
        val root = java.nio.file.Files.createTempDirectory(cache.toPath(),"realm-test").toFile()
        try {
            val store = RealmArchive(root)
            val reader = RealmArchive::class.java.getDeclaredMethod("read", File::class.java).apply { isAccessible=true }
            val source = reader.invoke(store,fixture) as RealmArchive.Entry
            val spec = source.spec
            val proof = requireNotNull(source.proof)
            val png = source.png
            val file = File(root,"media").apply { writeBytes(bytes) }
            val account = "guest:isolated"
            val client = "client"
            fun prepare() = store.prepare(account,client,spec.owner,spec,png,sha(bytes),proof=proof)
            fun open(owner: String=account, id: String="record", key: String?=client) =
                RealmArchive(root).resolve(owner,id,key,file.absolutePath)
            fun rejected(block: () -> Any?) = assertTrue(runCatching(block).getOrNull() == null)
            rejected { store.prepare(account,client,spec.owner.copy(attempt="other"),spec,png,proof=proof) }
            prepare()
            prepare()
            assertNull(open("guest:other"))
            assertNull(open(key="different"))
            file.writeBytes(bytes + 0)
            rejected { open() }
            file.writeBytes(bytes)
            val pending = root.listFiles()!!.single { it.name.startsWith("pending-") }
            val pendingBytes = pending.readBytes()
            File(root,"unfinished.part").writeBytes(pendingBytes.take(24).toByteArray())
            val bound = requireNotNull(open())
            assertArrayEquals(png,bound.png)
            assertArrayEquals(proof,bound.proof)
            assertNull(open(id="other"))
            rejected { open(key=null) }
            rejected { open(key="other") }
            file.writeBytes(bytes + 1)
            rejected { open() }
            file.writeBytes(bytes)
            pending.writeBytes(pendingBytes)
            val pool = Executors.newFixedThreadPool(2)
            try {
                val reads = List(3) { pool.submit<RealmArchive.Entry?> { open() } }
                reads.forEach { assertArrayEquals(png,it.get()!!.png) }
            } finally { pool.shutdownNow() }
            assertTrue(!pending.exists())
            val record = root.listFiles()!!.single { it.name.startsWith("record-") }
            val prior = record.readBytes()
            val variant = RealmArchive.DISPLAY_VERSION
            store.attachBound(bound,png.copyOf())
            assertArrayEquals(png,store.layer(bound,variant))
            rejected { store.attachBound(bound,byteArrayOf(3,4)) }
            assertArrayEquals(png,store.layer(bound,variant))
            val wet = File(root,record.name+".wet")
            wet.writeBytes(wet.readBytes().dropLast(1).toByteArray())
            assertNull(store.layer(bound,variant))
            assertArrayEquals(png,open()!!.png)
            assertTrue(wet.delete())
            assertArrayEquals(png,open()!!.png)
            record.writeBytes(prior.copyOf(40))
            rejected { open() }
            record.writeBytes(prior)
            repeat(2) {
                store.migrate(account,"record",file.path,"auth:test","remote","url-v1",client,"next",true)
            }
            assertArrayEquals(png,store.resolve("auth:test","remote","next","url-v1")!!.png)
            rejected { store.resolve("auth:test","remote","next","url-v2") }
            store.remove(account,"record",client)
            rejected { prepare() }
            rejected { store.attachBound(bound,png) }
            assertNull(open())
            val legacy = RealmArchive(File(root,"legacy"))
            legacy.prepare(account,client,spec.owner,spec,png,sha(bytes))
            val old = requireNotNull(legacy.resolve(account,"old",client,file.path))
            assertNull(old.proof)
            assertNull(legacy.layer(old,variant))
            legacy.attachBound(old,png)
            assertArrayEquals(png,legacy.layer(old,variant))
            rejected { RealmArchive(file).prepare(account,client,spec.owner,spec,png,proof=proof) }
            assertArrayEquals(bytes,file.readBytes())
        } finally {
            root.deleteRecursively()
        }
    }
}
