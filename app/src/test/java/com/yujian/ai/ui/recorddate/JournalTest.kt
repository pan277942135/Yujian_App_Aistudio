package com.yujian.ai.ui.recorddate

import androidx.compose.ui.geometry.Rect
import com.yujian.ai.catches.RemoteCatch
import com.yujian.ai.ui.mycatches.formatCatchMeasurements
import com.yujian.ai.ui.recorddate.journal.*
import org.json.JSONArray
import org.json.JSONObject
import org.junit.Assert.*
import org.junit.Test
import java.io.File
import java.util.TimeZone
import kotlin.math.*

class JournalTest {
    private val zone = TimeZone.getTimeZone("Asia/Shanghai")
    private fun row(id: String, time: String, url: String = "file", species: String = "鲤鱼") =
        RemoteCatch(id, url, species, species, 1f, "test", time, "")
    private fun build(rows: List<RemoteCatch>, scope: Set<String>? = null) =
        buildR3CalendarDataset(rows, scope, "guest:a", "scope", 1, zone)

    @Test fun emptyAndNullScopesDatesAndOrdering() {
        val time = "2024-02-29T15:59:59Z"
        val rows = listOf(row("c", time), row("b", time), row("a", time, "", "pending"),
            row("a", time), row("d", "2024-02-29T16:00:00Z"), row("e",""), row("f","2023-12-29T12:00:00Z"))
        assertEquals(0, build(rows, emptySet()).totalUniqueRecords)
        assertEquals(2, build(rows, setOf("b","d")).totalUniqueRecords)
        val data = build(rows)
        assertEquals(5, data.totalUniqueRecords)
        assertEquals(1, data.unknownDateCount)
        val day = JournalDay(data, "2024-02-29")
        assertEquals(setOf("2024-02-29", "2024-03-01"), day.peaks)
        assertEquals(listOf("a","b","c"), day.rows.map { it.id })
        assertEquals(1, day.species)
        assertEquals("b", day.front?.id)
        assertEquals("c", day.fan?.id)
        assertEquals("2024-03-01", day.following)
        assertEquals("2023-12-29", day.previousWeek)
        assertEquals(2, day.rail.size)
        assertNull(day.nextWeek)
        assertEquals(day.key, day.peak)
        val state = JournalState("a")
        state.select(day, true)
        assertEquals("c", state.originId)
        state.settle()
        state.select(JournalDay(data, day.following!!), false, day)
        assertSame(day, state.previous)
        state.scene = Scene.Close
        state.settle()
        assertFalse(state.active)
    }

    @Test fun b08FullFrameB10LeadAndLongDay() {
        val destination = androidx.compose.ui.geometry.Size(51f, 70f)
        for (width in listOf(1f, 4f)) for (height in listOf(1f, 4f)) {
            val source = androidx.compose.ui.geometry.Size(width, height)
            val scale = paperPhotoScale.computeScaleFactor(source, destination)
            assertEquals(scale.scaleX, scale.scaleY, 0f)
            // Includes either post-EXIF axis order and both reflected edges.
            for (x in listOf(0f, width)) for (y in listOf(0f, height)) {
                assertTrue(x * scale.scaleX <= destination.width)
                assertTrue(y * scale.scaleY <= destination.height)
            }
        }
        val day = JournalDay(build(List(8) { row("r$it", "2024-02-29T15:59:59Z") }), "2024-02-29")
        assertEquals("r7", day.rows[7].id)
        assertEquals(listOf(332,408,484,560,618,618), listOf(3,0,1,2,4,5).map { Timeline(Scene.Open,3).start(it) })
    }

    @Test fun b09OnlyActiveCurlCanReleaseOrCommit() {
        val gate = CurlGesture()
        val first = gate.begin()
        assertTrue(gate.blocked(90_000L))
        gate.cancel()
        assertFalse(gate.blocked(90_001L))
        val second = gate.begin()
        assertFalse(gate.release(first, 0L))
        assertTrue(gate.blocked(90_002L))
        assertTrue(gate.release(second, 90_003L))
        assertTrue(gate.blocked(90_152L))
        assertFalse(gate.blocked(90_153L))
        assertFalse(gate.release(second, 90_154L))
        assertTrue(RecordCalendarR3Math.shouldCommitCurl(.331, 280L, false))
        assertFalse(RecordCalendarR3Math.shouldCommitCurl(.10, 279L, false))
        assertFalse(RecordCalendarR3Math.shouldCommitCurl(.101, 280L, false))
    }

    @Test fun validMeasurementsOnly() {
        for (bad in listOf(0f,-1f,Float.NaN,Float.POSITIVE_INFINITY,Float.NEGATIVE_INFINITY,null)) {
            assertNull(formatCatchMeasurements(bad, bad))
            assertEquals("8 cm", formatCatchMeasurements(8f, bad))
            assertEquals("2 kg", formatCatchMeasurements(bad, 2f))
        }
    }

    @Test fun schedules() {
        assertEquals(1050, Timeline(Scene.Open).duration(4))
        assertEquals(1108, Timeline(Scene.Open, 2).duration(8))
        assertEquals(805, Timeline(Scene.Switch).duration(1))
        assertEquals(0f, Timeline(Scene.Detail).hero(297))
        assertEquals(1f, Timeline(Scene.Back).page(468))
        assertEquals(1f, Timeline(Scene.Close).page(390))
        assertEquals(332, Timeline(Scene.Open, 1).start(1))
    }

    private fun scene(label: String) = when (label.first()) {
        'A','F' -> Scene.Open
        'B','G','J' -> Scene.Detail
        'C','H' -> Scene.Back
        'D','I' -> Scene.Switch
        'E' -> Scene.Close
        else -> error(label)
    }

    private fun Timeline.channel(name: String): Track = when (name) {
        "floatPic","flight" -> flight
        "calendar" -> calendar
        "journal","detail" -> page
        "calendarPrint" -> press
        "jTop" -> title
        "rail" -> rail
        "when" -> date
        "seven" -> week
        "railDot" -> dot
        "outPage" -> outgoing
        "inPage" -> incoming
        "bigView" -> hero
        "dText" -> info
        "dTop" -> top
        else -> {
            val i = name.substringBefore('.').removePrefix("row").toInt()
            when {
                scene == Scene.Back -> press
                name.endsWith(".note") -> note(i)
                else -> landing(i, scene == Scene.Switch && ".sticker" in name, name.endsWith(".shadow"))
            }
        }
    }

    @Test fun exportFrozenInputsWhenProvided() {
        val input = File(System.getenv("JOURNAL_INPUT") ?: return)
        val output = File(requireNotNull(System.getenv("JOURNAL_OUTPUT"))).apply { mkdirs() }
        fun read(name: String) = File(input,name).readText().also { println("$name ${it.length}") }
        val fixture = JSONArray(read("fixture.json"))
        assertEquals(200, fixture.length())
        val data = build(List(fixture.length()) {
            val r = fixture.getJSONObject(it)
            row(r.getString("id"), r.getString("local"), if (r.isNull("media") || r.optString("media") == "noShot") ""
                else "ref://${r.optString("media")}", r.getString("name"))
        })
        assertEquals(92, data.recordsByDayKey.size)
        val dec = buildR3PeriodSnapshot(data, RecordCalendarViewMode.MONTH, 2026, 12)
        assertEquals(R3PeriodStats(10,34,7), dec.stats)
        assertEquals(8, dec.peak.count)
        val days = JSONArray()
        data.recordsByDayKey.keys.sorted().forEach { key ->
            val d = JournalDay(data, key)
            days.put(JSONObject().apply {
                put("day", key)
                put("species", d.species)
                put("ids", JSONArray(d.rows.map { it.id }))
                put("layout", d.layout)
                put("front", d.front?.id ?: JSONObject.NULL)
                put("rail", JSONArray(d.rail))
                put("peak", d.peak)
                put("previous", d.previous ?: JSONObject.NULL)
                put("following", d.following ?: JSONObject.NULL)
                put("previousWeek", d.previousWeek ?: JSONObject.NULL)
                put("nextWeek", d.nextWeek ?: JSONObject.NULL)
            })
        }
        File(output, "days.json").writeText(days.toString(1))
        val peak = JournalDay(data, "2026-12-19")
        assertEquals(1, peak.index(peak.fan?.id))
        val demoLead = peak.index(peak.rows[2].id)
        File(output, "clock.csv").printWriter().use { out ->
            out.println("sequence,layer,ms,u")
            read("clock_queries.csv").lines().drop(1).filter(String::isNotBlank).forEach { line ->
                val (label, name, ms) = line.split(',')
                val motion = Timeline(scene(label), if (label.startsWith('F')) demoLead else 0)
                out.println("$line,${motion.channel(name)(ms.toInt())}")
            }
        }
        val inputs = JSONObject(read("flight_inputs.json"))
        File(output, "flight.csv").printWriter().use { out ->
            out.println("sequence,ms,cx,cy,w,h,alpha")
            read("flight_queries.csv").lines().drop(1).filter(String::isNotBlank).forEach { line ->
                val (label, ms) = line.split(',')
                val obj = inputs.getJSONObject(label)
                fun pose(key: String, angle: String): Pose {
                    val r = obj.getJSONArray(key)
                    fun n(i: Int) = r.getDouble(i).toFloat()
                    return Pose(Rect(n(0),n(1),n(0)+n(2),n(1)+n(3)), obj.getDouble(angle).toFloat())
                }
                val timeline = Timeline(scene(label))
                assertEquals(obj.getInt("ms"), timeline.flight.duration)
                assertEquals(obj.getBoolean("reverse"), timeline.reverse)
                val p = timeline.pose(pose("source","rotation"),pose("target","turn"),obj.getBoolean("peak"),ms.toInt(),1f)
                val angle = Math.toRadians(p.angle.toDouble())
                val c = abs(cos(angle))
                val s = abs(sin(angle))
                with(p.box) { out.println("$line,${center.x},${center.y},${width*c+height*s},${width*s+height*c},${p.alpha}") }
            }
        }
    }
}
