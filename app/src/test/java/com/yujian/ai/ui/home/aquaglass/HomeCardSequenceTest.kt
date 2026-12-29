package com.yujian.ai.ui.home.aquaglass

import com.yujian.ai.catches.RemoteCatch
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * R3 FINAL FIX2 P0-01: the home album must contain one card per real record. These cases encode
 * the exact acceptance matrix from the device bug "3 catches, 2 cards, 2 dots".
 */
class HomeCardSequenceTest {

    private fun catch(
        id: String,
        species: String = "草鱼",
        weight: Float? = 1f,
        length: Float? = 40f,
        photo: String = "https://example.com/$id.jpg",
        time: Long = id.removePrefix("c").toLongOrNull() ?: 0L,
    ) = RemoteCatch(
        id = id,
        imageUrl = photo,
        speciesId = species,
        speciesName = species,
        confidence = 0.9f,
        modelVersion = "test",
        capturedAt = time.toString(),
        createdAt = time.toString(),
        lengthCm = length,
        weightKg = weight,
    )

    private fun build(
        catches: List<RemoteCatch>,
        coverage: AchievementCoverage = AchievementCoverage.FULL_VERIFIED,
        limit: Int = ACHIEVEMENT_MAX_CARDS,
    ) = buildHomeCardSelection(
        catches = catches,
        coverage = coverage,
        limit = limit,
        timestampOf = { it.capturedAt.toLongOrNull() },
    )

    private fun ids(n: Int) = (1..n).map { "c$it" }

    @Test fun coldEntryUsesSortedNewestEvenWhenTheRepositoryFeedsOldestFirst() {
        val anchor = HomeAnchor()
        val rows = ids(9).map { catch(it) }
        for (order in listOf(rows, rows.reversed(), rows.drop(2) + rows.take(2))) {
            val focus = anchor.resolve(order.map { it.id }, complete = true)
            val cards = buildHomeCardSelection(order, AchievementCoverage.FULL_VERIFIED,
                limit = 8, focusRecordId = focus, timestampOf = { it.capturedAt.toLong() })
            assertEquals(ids(9).reversed().take(8), cards.selection.items.map { it.recordId })
            assertEquals("c9", focus ?: cards.selection.items.first().recordId)
        }
    }

    @Test fun oldRecordInLongArchiveGetsItsActualOrderedWindow() {
        val rows = ids(136).map { catch(it,photo="same",time=it.drop(1).toLong()/2) }
        fun select(id:String) = buildHomeCardSelection(rows.reversed(),AchievementCoverage.FULL_VERIFIED,
            limit=8, focusRecordId=id,timestampOf={it.capturedAt.toLong()}).selection.items.map { it.recordId }
        val all=rows.sortedWith(compareByDescending<RemoteCatch> { it.capturedAt.toLong() }.thenBy {it.id}).map {it.id}
        for(id in all) {
            val page=select(id)
            assertTrue(id in page)
            assertEquals(all.subList(all.indexOf(page.first()),all.indexOf(page.first())+8),page)
        }
    }

    @Test fun acceptanceMatrix_cardCountsMatchRecordCounts() {
        assertEquals(1, build(ids(1).map { catch(it) }).selection.items.size)
        assertEquals(2, build(ids(2).map { catch(it) }).selection.items.size)

        // 3 records, 2 species — the original device failure shape.
        val twoSpecies = listOf(catch("c1", "草鱼"), catch("c2", "鳜鱼"), catch("c3", "草鱼"))
        assertEquals(3, build(twoSpecies).selection.items.size)

        // Same species must not collapse via per-species achievement winners.
        assertEquals(3, build(ids(3).map { catch(it, species = "草鱼") }).selection.items.size)

        // Identical weights must not collapse via the heaviest achievement.
        assertEquals(3, build(ids(3).map { catch(it, weight = 3.86f) }).selection.items.size)

        // Missing measurement stays a card with a null metric.
        val missingWeight = listOf(catch("c1"), catch("c2", weight = null), catch("c3"))
        val r1 = build(missingWeight)
        assertEquals(3, r1.selection.items.size)
        assertNull(r1.selection.items.single { it.recordId == "c2" }.primaryMetric)

        // Missing photo stays a card (image fallback applies), never filtered.
        val missingPhoto = listOf(catch("c1"), catch("c2", photo = ""), catch("c3"))
        assertEquals(3, build(missingPhoto).selection.items.size)

        assertEquals(5, build(ids(5).map { catch(it) }).selection.items.size)
    }

    @Test fun pagerDotsAndAuditUseTheSameCardSet() {
        val result = build(ids(3).map { catch(it) })
        val items = result.selection.items
        assertEquals(items.size, result.audit.homeCardCount)
        assertEquals(items.size, result.audit.pagerPageCount)
        assertEquals(items.map { it.recordId }, result.audit.recordIds)
        assertTrue(result.audit.excludedReasons.isEmpty())
        val line = result.audit.toLogLine()
        assertTrue(line.startsWith("HOME_CARD_AUDIT"))
        assertTrue(line.contains("sourceRecordCount=3"))
        assertTrue(line.contains("distinctRecordCount=3"))
        assertTrue(line.contains("homeCardCount=3"))
        assertTrue(line.contains("pagerPageCount=3"))
        assertTrue(line.contains("excludedReasons=none"))
    }

    @Test fun debugAuditDistinguishesMissingInvalidAndValidWithoutRawIdentity() {
        val records = listOf(
            catch("private-record-1", weight = null, length = 12f, photo = "private-image-1"),
            catch("private-record-2", weight = Float.NaN, length = 0f, photo = "private-image-2"),
        )
        val line = homeCardFieldAudit(records, loggedIn = false)
        assertTrue(line.contains("weight=missing length=valid"))
        assertTrue(line.contains("weight=nonfinite length=nonpositive"))
        assertFalse(line.contains("private-record"))
        assertFalse(line.contains("private-image"))
        assertEquals(2, Regex(" detail=").findAll(line).count())
    }

    @Test fun dedupesOnlyByRecordIdAndCountsDuplicates() {
        // c2 has the later derived timestamp, so time-desc order is [c2, c1] after dedupe.
        val records = listOf(catch("c1"), catch("c1"), catch("c2"))
        val result = build(records)
        assertEquals(listOf("c2", "c1"), result.selection.items.map { it.recordId })
        assertEquals(3, result.audit.sourceRecordCount)
        assertEquals(2, result.audit.distinctRecordCount)
        assertEquals(1, result.audit.excludedReasons["DUPLICATE_ID"])
    }

    @Test fun blankIdsAreCountedAndNeverBecomePagerKeys() {
        val records = listOf(catch(""), catch("c1"))
        val result = build(records)
        assertEquals(listOf("c1"), result.selection.items.map { it.recordId })
        assertEquals(1, result.audit.excludedReasons["BLANK_ID"])
    }

    @Test fun newestFirstWithStableIdTieBreak() {
        val records = listOf(
            catch("a", time = 100L),
            catch("b", time = 300L),
            catch("c", time = 200L),
            catch("d", time = 300L),
        )
        // Equal timestamp 300 -> stable ascending id order (b before d).
        assertEquals(listOf("b", "d", "c", "a"), build(records).selection.items.map { it.recordId })
    }

    @Test fun missingSpeciesUsesDisplayFallbackWhileKeepingRawRecord() {
        val result = build(listOf(catch("c1", species = "")))
        val item = result.selection.items.single()
        assertEquals("未识别", item.title)
        assertEquals("", item.catch.speciesName)
        assertEquals("c1", item.recordId)
    }

    @Test fun noAchievementLabelsOrLocationAreMapped() {
        val item = build(listOf(catch("c1", species = "草鱼"))).selection.items.single()
        assertFalse(item.title.contains("最大"))
        assertFalse(item.title.contains("纪录"))
        assertNull(item.locationText)
        assertNull(item.secondaryLine)
        // Raw business data is untouched on the item for detail navigation.
        assertEquals("草鱼", item.catch.speciesName)
    }

    @Test fun metricPrecisionIsPreserved() {
        // P0-03: 1.28 kg must not be rounded to 1.3 kg.
        assertEquals("1.28", formatMetric(1.28))
        assertEquals("3.86", formatMetric(3.86))
        assertEquals("82", formatMetric(82.0, maxDecimals = 1))
        assertEquals("42.5", formatMetric(42.5, maxDecimals = 1))
        assertEquals("—", formatMetric(0.0))
        assertEquals("—", formatMetric(Float.NaN.toDouble()))
    }

    @Test fun existingAlbumCapIsKeptAndCounted() {
        val result = build(ids(10).map { catch(it) }, limit = 8)
        assertEquals(8, result.selection.items.size)
        assertTrue(result.selection.cappedAtLimit)
        assertEquals(2, result.audit.excludedReasons["CAPPED"])
    }
}
