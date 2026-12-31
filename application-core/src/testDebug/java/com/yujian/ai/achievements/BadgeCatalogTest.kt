package com.yujian.ai.achievements

import org.json.JSONArray
import org.json.JSONObject
import org.junit.Assert.*
import org.junit.Test
import java.io.File
import java.io.IOException
import java.util.zip.ZipFile
import kotlin.io.path.createTempDirectory

class BadgeCatalogTest {
    private val root = File("..").canonicalFile
    private val input = File(root, "docs/achievements/AC_DEV_01_02")
    private fun spec(name: String) = ZipFile(File(input, "AC_V1.zip")).use { zip ->
        zip.getInputStream(zip.getEntry("spec/$name.json")).bufferedReader().use { JSONObject(it.readText()) }
    }

    @Test fun frozenArtAndReceipts() {
        val lab = createTempDirectory("badge-test").toFile()
        try {
            fun output(variant: String): File {
                val dest = File(lab, variant)
                val proc = ProcessBuilder("python3", "-I", "scripts/generate_badges.py", input.path, dest.path, variant)
                    .directory(root).inheritIO().start()
                assertEquals(0, proc.waitFor())
                return File(dest, BadgeCatalog.ROOT)
            }
            val hi = output("debug")
            val lo = output("release")
            val bytes = File(hi, "catalog.json").readBytes()
            val small = File(lo, "catalog.json").readBytes()
            val catalog = BadgeStore.packaged(bytes)
            val resolver = BadgeResolver(catalog)
            val base = BadgeResolver(BadgeStore.packaged(small))
            val species = spec("contract").getJSONObject("species").keys().asSequence().toSet()
            for (code in listOf("A02", "E05")) {
                assertEquals(species, catalog.badges.values.filter { it.code == code }.mapNotNull { it.species }.toSet())
            }
            assertEquals(setOf("10","50","100","500","1000"),
                catalog.badges.values.filter { it.code == "D01" }.map { it.variant }.toSet())
            val reference = spec("badge_asset_manifest").getJSONObject("assets")
            assertEquals(90, catalog.badges.size)
            for ((key, b) in catalog.badges) {
                val truth = reference.getJSONObject(key)
                val q = BadgeRequest("R2.2", b.code, key, b.slot, b.variant, BadgeUse.JOURNAL,
                    260, true, species, setOf("B03", "B04"))
                assertEquals(512, (resolver.resolve(q) as Resolution.Ready).choices.first().size)
                assertTrue((base.resolve(q) as Resolution.Ready).fallback)
                assertEquals(96, (resolver.resolve(q.copy(pixels = 24)) as Resolution.Ready).choices.first().size)
                assertEquals(truth.getBoolean("wear_allowed"), resolver.resolve(q.copy(use = BadgeUse.WEAR)) is Resolution.Ready)
                assertEquals(truth.getBoolean("card_allowed") || b.code == "B03+B04",
                    resolver.resolve(q.copy(use = BadgeUse.CARD)) is Resolution.Ready)
                assertTrue(resolver.resolve(q.copy(claimed = false, use = BadgeUse.WEAR)) is Resolution.Missing)
                assertTrue(resolver.resolve(q.copy(variant = "wrong")) is Resolution.Missing)
                assertTrue(resolver.resolve(q.copy(version = "R9")) is Resolution.Missing)
                if (b.code == "E05" && !b.fallback) assertTrue(resolver.resolve(q.copy(unlocked = emptySet())) is Resolution.Missing)
                if (b.code == "B03+B04") assertTrue(resolver.resolve(q.copy(sameCatchCodes = setOf("B03"))) is Resolution.Missing)
            }
            val store = BadgeStore(File(lab, "store"))
            val first = store.install(small) { File(lo, it.path).readBytes() }
            fun unchanged() = assertEquals(first.folder, store.current()?.folder)
            for (bad in listOf("R9", "../bad", "duplicate")) {
                val corrupt = String(bytes).replaceFirst("R2.2", bad).toByteArray()
                assertTrue(runCatching { store.install(corrupt) { error("no read") } }.isFailure)
                unchanged()
            }
            for (fault in 0..2) {
                assertTrue(runCatching {
                    store.install(bytes) {
                        if (it.size == 512) when (fault) {
                            0 -> throw IOException("disk full")
                            1 -> byteArrayOf()
                            else -> File(hi, "mark96/yj_mark_a01_96.png").readBytes()
                        } else File(hi, it.path).readBytes()
                    }
                }.isFailure)
                unchanged()
            }
            val next = store.install(bytes) { File(hi, it.path).readBytes() }
            assertEquals(next.folder, store.current()?.folder)
            File(next.folder, "mark96/yj_mark_a01_96.png").delete()
            unchanged()
            replay(catalog)
            routed(catalog)
        } finally { lab.deleteRecursively() }
    }

    private fun replay(catalog: BadgeCatalog) {
        val preview = BadgePreview(catalog)
        for ((tx, lead) in mapOf("TX3" to "T04", "TX4" to "E08")) {
            val raw = File("src/testDebug/resources/achievements/$tx.json").readText()
            val msg = JSONObject(raw)
            val owner = BadgeOwner("test", msg.getString("epoch"), 1)
            val save = VerifiedSave(owner, "record", msg.getString("catch_id"), true, msg.getString("generation"))
            val session = BadgeSession(owner)
            for (wrong in listOf(save.copy(owner = owner.copy(session = 2)), save.copy(confirmed = false),
                save.copy(clientRecordId = "other"), save.copy(catchId = "other"))) {
                assertNull(preview.replay(session, save, wrong, raw))
            }
            assertNull(preview.replay(session, save, save, "{}"))
            assertNull(preview.replay(session, save, save, raw.replace(BadgeCatalog.RULES, "future")))
            val result = requireNotNull(preview.replay(session, save, save, raw))
            assertEquals(lead, result.primary)
            assertEquals(lead, result.card)
            assertEquals(if (tx == "TX3") setOf("A02","A05","T04") else setOf("A02","T01","T08","E08"),
                result.badges.map { it.code }.toSet())
            assertNull(preview.replay(session, save, save, raw))
            assertNull(session.read(owner.copy(owner = "another")))
            assertNull(session.read(owner.copy(epoch = "new")))
            session.close()
            assertNull(session.read(owner))
            assertNull(preview.replay(session, save, save, raw))
        }
    }

    @Test fun handoff() {
        for (mask in 0..31) {
            fun bit(n: Int) = mask and (1 shl n) != 0
            val anchor = BadgeAnchor(bit(0), bit(1), bit(2), bit(3), bit(4))
            assertEquals(mask == 31, anchor.handoff)
            assertEquals(850 to 210, anchor.timing(false))
            assertEquals(200 to 160, anchor.timing(true))
        }
    }
    private fun routed(catalog: BadgeCatalog) {
        // Already filtered server choices. This checks display eligibility, not award selection.
        val cases = spec("entry").getJSONArray("cases")
        assertEquals(9, cases.length())
        for (i in 0 until cases.length()) {
            val row = cases.getJSONArray(i)
            val events = JSONArray()
            for (code in row.getString(0).split(" ")) {
                val b = catalog.badges.values.first { it.code == code && !it.fallback }
                events.put(JSONObject().put("event_id", code).put("revision", 1).put("state", "ACTIVE")
                    .put("scope", b.species ?: code).put("slot", b.slot).put("variant", b.variant)
                    .put("group_id", "g").put("catch_id", "c").put("code", code).put("asset_key", b.key))
            }
            val body = JSONObject().put("events", events).put("mode", "LIVE").put("rules", BadgeCatalog.RULES)
                .put("group_id", "g").put("catch_id", "c").put("epoch", "e").put("generation", "v")
                .put("state", "READY").put("commit_seq", 1).put("computed_seq", 1)
                .put("primary", row.get(1)).put("card", row.get(2))
            val owner = BadgeOwner("test", "e", 1)
            val save = VerifiedSave(owner, "r", "c", true, "v")
            val replay = requireNotNull(BadgePreview(catalog).replay(BadgeSession(owner), save, save, body.toString()))
            assertEquals(row.optString(1, ""), replay.primary.orEmpty())
            assertEquals(row.optString(2, ""), replay.card.orEmpty())
        }
    }
}
