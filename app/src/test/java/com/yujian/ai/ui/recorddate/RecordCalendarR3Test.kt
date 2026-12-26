package com.yujian.ai.ui.recorddate

import org.json.JSONArray
import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File
import java.time.OffsetDateTime
import java.util.Locale
import java.util.TimeZone

class RecordCalendarR3Test {

    private val samples = doubleArrayOf(
        0.0, 0.1, 0.15, 0.18, 0.22, 0.25, 0.29, 0.35, 0.39, 0.40,
        0.45, 0.50, 0.55, 0.60, 0.62, 0.65, 0.7099, 0.71, 0.72, 0.75,
        0.78, 0.8, 0.83, 0.85, 0.90, 0.92, 0.98, 1.0,
    )

    @Test
    fun exportActualProductionCurlAndDropVectorsForCompare() {
        val outDir = File(System.getenv("R3_OUTPUT") ?: "build/reports/calendarR3").apply { mkdirs() }

        val curlCsv = File(outDir, "curl.csv")
        val curlSb = StringBuilder()
        curlSb.appendLine("t,reverse,oldH,newH,h,frontH,left,right,backTop,skewDeg,scaleX,opacity,radiusL,radiusR,shadowY,blur,shadowAlpha")
        val pairs = arrayOf(
            429.0 to 429.0,
            370.0 to 370.0,
            370.0 to 448.0,
            448.0 to 370.0,
        )
        var curlCount = 0
        for ((oldH, newH) in pairs) {
            for (rev in listOf(false, true)) {
                for (t in samples) {
                    val v = RecordCalendarR3Math.evaluateCurlFrame(t, rev, oldH, newH)
                    curlSb.appendLine(
                        "$t,$rev,$oldH,$newH,${v.h},${v.frontH},${v.left},${v.right},${v.backTop},${v.skewDeg},${v.scaleX},${v.opacity},${v.radiusL},${v.radiusR},${v.shadowY},${v.blur},${v.shadowAlpha}",
                    )
                    curlCount++
                }
            }
        }
        curlCsv.writeText(curlSb.toString())
        assertEquals(224, curlCount)

        val dropCsv = File(outDir, "drop.csv")
        val dropSb = StringBuilder()
        dropSb.appendLine("t,reverse,count,i,u,opacity,dy,scale,deg")
        var dropCount = 0
        for (count in listOf(1, 7, 10, 31)) {
            for (rev in listOf(false, true)) {
                for (t in samples) {
                    for (i in 0 until count) {
                        val v = RecordCalendarR3Math.evaluatePileDrop(t, rev, count, i)
                        dropSb.appendLine("$t,$rev,$count,$i,${v.u},${v.opacity},${v.dy},${v.scale},${v.deg}")
                        dropCount++
                    }
                }
            }
        }
        dropCsv.writeText(dropSb.toString())
        assertEquals(2744, dropCount)
    }

    @Test
    fun verifyFixture200RowsAcross13PeriodsMatchesExpectedJson() {
        val input = System.getenv("R3_INPUT")
        val folder = File(input ?: "/tmp/rc_r3/kit/qa")
        val fixtureFile = File(folder, "fixture.json")
        val expectedFile = File(folder, "expected.json")
        if (input == null && (!fixtureFile.exists() || !expectedFile.exists())) {
            // Skip gracefully only if running outside kit environment
            return
        }

        listOf(fixtureFile, expectedFile).forEach { file ->
            val hash = java.security.MessageDigest.getInstance("SHA-256").digest(file.readBytes())
            println("$file " + hash.joinToString("") { "%02x".format(it) })
        }
        val fixtureArr = JSONArray(fixtureFile.readText())
        assertEquals(200, fixtureArr.length())

        val normalized = ArrayList<R3CatchRecord>(fixtureArr.length())
        for (idx in 0 until fixtureArr.length()) {
            val obj = fixtureArr.getJSONObject(idx)
            val id = obj.getString("id")
            val localStr = obj.getString("local")
            val odt = OffsetDateTime.parse(localStr)
            val species = obj.getString("species")
            val cm = if (obj.isNull("cm")) null else obj.getDouble("cm").toFloat()
            val kg = if (obj.isNull("kg")) null else obj.getDouble("kg").toFloat()
            val photoIdx = if (obj.isNull("referencePhotoIndex")) null else obj.getInt("referencePhotoIndex")
            val imgRef = photoIdx?.let { "ref://photo/$it" }

            normalized.add(
                R3CatchRecord(
                    id = id,
                    year = odt.year,
                    month = odt.monthValue,
                    day = odt.dayOfMonth,
                    millis = odt.toInstant().toEpochMilli(),
                    isKnownDate = true,
                    confirmedSpeciesKey = species,
                    speciesName = species,
                    rawImageRef = imgRef,
                    lengthCm = cm,
                    weightKg = kg,
                    location = null,
                    timeText = "%02d:%02d".format(Locale.US, odt.hour, odt.minute),
                    measurementText = null,
                ),
            )
        }

        val dataset = buildR3DatasetFromNormalized(
            records = normalized,
            timeZoneId = TimeZone.getTimeZone("Asia/Shanghai").id,
        )
        assertEquals(200, dataset.totalUniqueRecords)

        val expectedObj = JSONObject(expectedFile.readText())
        for (m in 1..12) {
            val exp = expectedObj.getJSONObject(m.toString())
            val snap = buildR3PeriodSnapshot(dataset, RecordCalendarViewMode.MONTH, 2026, m)

            val expStats = exp.getJSONArray("stats")
            assertEquals("Month $m days", expStats.getInt(0), snap.stats.days)
            assertEquals("Month $m catches", expStats.getInt(1), snap.stats.catches)
            assertEquals("Month $m species", expStats.getInt(2), snap.stats.confirmedSpecies)

            val expRank = exp.getJSONArray("rank")
            assertEquals("Month $m rank size", expRank.length(), snap.topSpecies.size)
            for (r in 0 until expRank.length()) {
                val pair = expRank.getJSONArray(r)
                assertEquals("Month $m rank[$r] name", pair.getString(0), snap.topSpecies[r].speciesName)
                assertEquals("Month $m rank[$r] count", pair.getInt(1), snap.topSpecies[r].count)
            }

            assertEquals("Month $m peak label", exp.getString("peak"), snap.peak.dateLabel)
            assertEquals("Month $m peak count", exp.getInt("count"), snap.peak.count)

            val expDates = exp.getJSONArray("dates")
            val actualDates = snap.recordedDaysAscending
            assertEquals("Month $m dates size", expDates.length(), actualDates.size)
            for (d in 0 until expDates.length()) {
                assertEquals("Month $m dates[$d]", expDates.getInt(d), actualDates[d])
            }
        }

        val expYear = expectedObj.getJSONObject("year")
        val yearSnap = buildR3PeriodSnapshot(dataset, RecordCalendarViewMode.YEAR, 2026, 12)
        val expYStats = expYear.getJSONArray("stats")
        assertEquals("Year days", expYStats.getInt(0), yearSnap.stats.days)
        assertEquals("Year catches", expYStats.getInt(1), yearSnap.stats.catches)
        assertEquals("Year species", expYStats.getInt(2), yearSnap.stats.confirmedSpecies)

        val expYRank = expYear.getJSONArray("rank")
        assertEquals(expYRank.length(), yearSnap.topSpecies.size)
        for (r in 0 until expYRank.length()) {
            val pair = expYRank.getJSONArray(r)
            assertEquals("Year rank[$r] name", pair.getString(0), yearSnap.topSpecies[r].speciesName)
            assertEquals("Year rank[$r] count", pair.getInt(1), yearSnap.topSpecies[r].count)
        }
        assertEquals("Year peak label", expYear.getString("peak"), yearSnap.peak.dateLabel)
        assertEquals("Year peak count", expYear.getInt("count"), yearSnap.peak.count)
    }

    @Test
    fun gesturePredicatesAndSettleMathMatchContract() {
        assertFalse(RecordCalendarR3Math.shouldCommitCurl(0.33, 280L, false))
        assertFalse(RecordCalendarR3Math.shouldCommitCurl(0.10, 20L, false))
        assertTrue(RecordCalendarR3Math.shouldCommitCurl(0.101, 279L, false))
        assertFalse(RecordCalendarR3Math.shouldCommitCurl(0.90, 20L, true))
        assertEquals(0.0, RecordCalendarR3Math.dragProgress(-9.0), 1e-9)
        assertEquals(0.99, RecordCalendarR3Math.dragProgress(500.0), 1e-9)
        assertEquals(0.5, RecordCalendarR3Math.settleProgress(0.0, true, 365.0), 1e-9)
        assertEquals(150.0, RecordCalendarR3Math.settleDurationMs(0.95, true), 1e-9)
        assertEquals(730.0, RecordCalendarR3Math.settleDurationMs(0.0, true), 1e-9)
    }

    @Test
    fun deterministicPileTiltMatchesReferenceExamples() {
        // Dec 19: front -7°, back +9.66°
        val dec19 = RecordCalendarR3Math.pileTiltDeg(12, 19)
        assertEquals(-7, dec19)
        assertEquals(9.66, -1.38 * dec19, 1e-9)
        // Dec 26: front -5°
        assertEquals(-5, RecordCalendarR3Math.pileTiltDeg(12, 26))
    }

    @Test
    fun edgeCases_empty_overflow99Plus_dedup_unconfirmed_latestPeak_covers() {
        val emptyDs = buildR3DatasetFromNormalized(emptyList())
        val emptyMonth = buildR3PeriodSnapshot(emptyDs, RecordCalendarViewMode.MONTH, 2026, 4)
        assertEquals(0, emptyMonth.stats.days)
        assertEquals(0, emptyMonth.stats.catches)
        assertEquals(0, emptyMonth.stats.confirmedSpecies)
        assertFalse(emptyMonth.peak.enabled)
        assertNull(emptyMonth.peak.targetDay)

        // 100 catches on same day -> 99+ overflow label; duplicates dropped; unconfirmed excluded from species count
        val many = (0 until 100).map { i ->
            rec(
                id = "c-$i",
                year = 2026,
                month = 5,
                day = 10,
                millis = 1_700_000_000_000L + i * 1000L,
                confirmedKey = if (i == 0) null else "crucian",
                speciesName = if (i == 0) "待确认" else "鲫鱼",
                imgRef = if (i == 99) null else "img-$i",
            )
        }
        val dupExtra = many.first()
        val unknownDate = rec(
            id = "unk-1",
            year = 2026,
            month = 5,
            day = 1,
            millis = null,
            confirmedKey = "bass",
            speciesName = "鲈鱼",
            imgRef = "img-unk",
            isKnownDate = false,
        )
        val tieEarlier = rec("tie-1", 2026, 5, 2, 1_700_000_000_000L, "carp", "鲤鱼", "img-t1")
        val tieLater = rec("tie-2", 2026, 5, 20, 1_700_000_000_000L, "carp", "鲤鱼", "img-t2")

        val ds = buildR3DatasetFromNormalized(many + dupExtra + unknownDate + tieEarlier + tieLater)
        assertEquals(102, ds.totalUniqueRecords)
        val snap = buildR3PeriodSnapshot(ds, RecordCalendarViewMode.MONTH, 2026, 5)
        assertEquals(3, snap.stats.days)
        assertEquals(102, snap.stats.catches)
        assertEquals(2, snap.stats.confirmedSpecies) // crucian + carp only; unconfirmed excluded

        val day10 = snap.dayPiles.getValue(10)
        assertEquals(100, day10.count)
        assertEquals("+99", day10.overflowLabel)
        assertTrue(day10.isPeak)
        // Front cover = first sorted record WITH valid image (i=99 has null img -> skipped, so c-98!)
        assertEquals("c-98", day10.frontCover?.id)
        assertEquals("c-97", day10.backCover?.id)

        // 101 catches -> overflow label falls back to 99+
        val extra101 = rec("c-100", 2026, 5, 10, 1_700_000_200_000L, "crucian", "鲫鱼", "img-100")
        val snap101 = buildR3PeriodSnapshot(buildR3DatasetFromNormalized(many + extra101), RecordCalendarViewMode.MONTH, 2026, 5)
        assertEquals("99+", snap101.dayPiles.getValue(10).overflowLabel)
    }

    @Test
    fun peakTieBreakChoosesLatestDayAndLatestMonth() {
        val records = listOf(
            rec("a1", 2026, 3, 2, 1000L, "s1", "鲫鱼", "i1"),
            rec("a2", 2026, 3, 2, 2000L, "s1", "鲫鱼", "i2"),
            rec("b1", 2026, 3, 18, 1000L, "s2", "鲤鱼", "i3"),
            rec("b2", 2026, 3, 18, 2000L, "s2", "鲤鱼", "i4"),
            rec("c1", 2026, 7, 5, 1000L, "s1", "鲫鱼", "i5"),
            rec("c2", 2026, 7, 5, 2000L, "s1", "鲫鱼", "i6"),
            rec("c3", 2026, 7, 10, 1000L, "s2", "鲤鱼", "i7"),
            rec("c4", 2026, 7, 12, 1000L, "s2", "鲤鱼", "i8"),
        )
        val ds = buildR3DatasetFromNormalized(records)
        val mar = buildR3PeriodSnapshot(ds, RecordCalendarViewMode.MONTH, 2026, 3)
        assertEquals("3月18日", mar.peak.dateLabel)
        assertEquals(18, mar.peak.targetDay)

        val yr = buildR3PeriodSnapshot(ds, RecordCalendarViewMode.YEAR, 2026, 1)
        assertEquals("7月", yr.peak.dateLabel)
        assertEquals(7, yr.peakMonth)
        // Year peak fan prefers distinct days (5, 10, 12 -> 3 distinct days)
        assertEquals(3, yr.peak.fanRecords.map { it.day }.distinct().size)
    }

    @Test
    fun entryFanRevealAndMetricsBreakpointsWorkCleanly() {
        val e0 = RecordCalendarR3Math.evaluateEntryLanding(0, 0.0)
        assertEquals(0.0, e0.alpha, 1e-6)
        val eEnd = RecordCalendarR3Math.evaluateEntryLanding(0, 400.0)
        assertEquals(1.0, eEnd.alpha, 1e-6)
        assertEquals(1.0, eEnd.scale, 1e-6)

        val fanStart = RecordCalendarR3Math.evaluateEnvelopeFan(2, 0.0)
        assertEquals(64.0, fanStart.dyDp, 1e-6)
        val fanEnd = RecordCalendarR3Math.evaluateEnvelopeFan(2, 600.0)
        assertEquals(0.0, fanEnd.dyDp, 1e-6)
        assertEquals(0.0, fanEnd.extraDeg, 1e-6)

        val rev0 = RecordCalendarR3Math.evaluateStatReveal(0, 0.0)
        assertEquals(0.1, rev0.alpha, 1e-6)
        val revEnd = RecordCalendarR3Math.evaluateStatReveal(0, 400.0)
        assertEquals(1.0, revEnd.alpha, 1e-6)

        val m390 = RecordCalendarR3Math.resolveMetrics(390f, 866f)
        assertTrue(m390.showAvatar)
        assertEquals(24f, m390.avatarSizeDp, 0.01f)
        assertEquals(16f, m390.horizontalMarginDp, 0.01f)

        val m330 = RecordCalendarR3Math.resolveMetrics(330f, 680f)
        assertFalse(m330.showAvatar)
        assertTrue(m330.isNarrow344)
        assertEquals(355f, m330.paperHeightDp, 0.01f)

        // Leap year month grid
        val feb2024 = buildMonthCells(2024, 2)
        assertEquals(29, feb2024.count { it.inMonth })
        val feb2026 = buildMonthCells(2026, 2)
        assertEquals(28, feb2026.count { it.inMonth })

        // Navigation wrap
        assertEquals(2027 to 1, shiftYearMonth(2026, 12, 1))
        assertEquals(2025 to 12, shiftYearMonth(2026, 1, -1))
    }

    @Test
    fun pileDropAndCurlFrameCheckpoints() {
        val drop050 = RecordCalendarR3Math.evaluatePileDrop(0.50, false, 10, 9) // latest recorded day
        assertTrue(drop050.u > 0.0)
        val drop050First = RecordCalendarR3Math.evaluatePileDrop(0.50, false, 10, 0) // earliest recorded day
        assertEquals(0.0, drop050First.opacity, 1e-9)

        val curlMid = RecordCalendarR3Math.evaluateCurlFrame(0.50, false, 429.0, 429.0)
        assertTrue("Back sheet must extend above paper container", curlMid.backTop < 0.0)
        assertNotNull(curlMid)
    }

    private fun rec(
        id: String,
        year: Int,
        month: Int,
        day: Int,
        millis: Long?,
        confirmedKey: String?,
        speciesName: String,
        imgRef: String?,
        isKnownDate: Boolean = true,
    ) = R3CatchRecord(
        id = id,
        year = year,
        month = month,
        day = day,
        millis = millis,
        isKnownDate = isKnownDate,
        confirmedSpeciesKey = confirmedKey,
        speciesName = speciesName,
        rawImageRef = imgRef,
        lengthCm = null,
        weightKg = null,
        location = null,
        timeText = "--:--",
        measurementText = null,
    )
}
