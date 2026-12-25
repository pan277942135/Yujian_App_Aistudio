package com.yujian.ai.ui.recognition.v3

import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.lerp
import java.io.File
import java.util.zip.ZipFile
import kotlin.math.*
import org.junit.Assert.*
import org.junit.Test

/** Isolated R8-25 measurement. No sample path or photo is packaged into the app. */
class A01ProjectionTest {
    private fun curve(): List<Offset> {
        val file = generateSequence(File(".").canonicalFile) { it.parentFile }
            .map { File(it,"docs/design/Yujian_R8_Codex_Cloud.zip") }.first(File::isFile)
        val data = ZipFile(file).use { zip ->
            zip.getInputStream(zip.getEntry("qa/A01_curve.json")).bufferedReader().readText()
        }
        val commands = Regex("""\[([0-9, -]+)]""").findAll(data.substringAfter("moveToThenCubicTo"))
            .map { match -> match.groupValues[1].split(',').map { it.trim().toFloat() } }.toList()
        fun point(px: Float, py: Float) = Offset(px/960,(py+800)/960*941/1672)
        val pts = mutableListOf(point(commands.first()[0],commands.first()[1]))
        val lengths = mutableListOf(0f)
        for (command in commands.drop(1)) {
            val start = pts.last()
            val (a,b,c) = command.chunked(2).map { point(it[0],it[1]) }
            for (i in 1..40) {
                val t = i / 40f
                val v = 1-t
                val q = start*(v*v*v) + a*(3*v*v*t) + b*(3*v*t*t) + c*(t*t*t)
                val delta = q-pts.last()
                lengths.add(lengths.last()+hypot(delta.x*941,delta.y*1672))
                pts.add(q)
            }
        }
        var j=1
        return (0..1000).map { i ->
            val d = i * lengths.last() / 1000
            while (j < lengths.lastIndex && lengths[j] < d) j++
            lerp(pts[j-1],pts[j],(d-lengths[j-1])/(lengths[j]-lengths[j-1]))
        }
    }

    private data class Record(val photo: Rect, val bounds: Rect, val centroid: Offset, val peak: Float) {
        fun matches(expected: Record) =
            (photo.topLeft-expected.photo.topLeft).getDistance() <= 1 &&
            (photo.bottomRight-expected.photo.bottomRight).getDistance() <= 1 &&
            (bounds.topLeft-expected.bounds.topLeft).getDistance() <= 1 &&
            (bounds.bottomRight-expected.bounds.bottomRight).getDistance() <= 1 &&
            (centroid-expected.centroid).getDistance() <= 1 && abs(peak-expected.peak) <= .003f
    }

    private fun measure(photo: Rect, pts: List<Offset>): Record {
        val bounds = Rect(pts.minOf { it.x },pts.minOf { it.y },pts.maxOf { it.x },pts.maxOf { it.y })
        var count = 0
        var sx = 0L
        var sy = 0L
        for (y in bounds.top.toInt()..bounds.bottom.toInt()) {
            val line = y+.5f
            val crossings = pts.zipWithNext { a,b ->
                if ((a.y>line)==(b.y>line)) null else a.x+(line-a.y)*(b.x-a.x)/(b.y-a.y)
            }.filterNotNull().sorted()
            for ((lo,hi) in crossings.chunked(2)) for (x in ceil(lo-.5f).toInt() until ceil(hi-.5f).toInt()) {
                count++
                sx+=x
                sy+=y
            }
        }
        val center = Offset(sx.toFloat()/count,sy.toFloat()/count)
        return Record(photo,bounds,center,R4WaveMath.safeBouncePeak(bounds,center,420f,935f,1f))
    }

    @Test fun f03AndF05ProjectTheReferenceCurveAndRejectWrongOriginsEvenAtEqualPeak() {
        val points = curve()
        val screen = ScanViewport(420f,935f)
        val historical = Rect(12f,0f,408f,396f*1672/941)
        val old = measure(historical,points.map { historical.topLeft+Offset(it.x*historical.width,it.y*historical.height) })
        assertEquals(1.06f,old.peak,.003f)
        for (entry in listOf("camera","gallery")) {
            val key = ScanOwner("session",entry,"A01","test",1)
            val proof = ScanProtection(key,screen,Rect(.01f,.45f,.99f,.69f),-14f)
            for (known in listOf(true,false)) {
                val stage = ScanProjection.create(key,screen,941,1672,if (known) proof else null)
                val unknownPhoto = Rect(16.397f,0f,403.603f,688f)
                val expected = if (known)
                    Record(Rect(0f,-14f,420f,-14f+746.27f),Rect(6.116f,341.533f,414.621f,486.047f),
                        Offset(208.167f,401.616f),1.02121f)
                else measure(unknownPhoto, points.map {
                    unknownPhoto.topLeft + Offset(it.x*unknownPhoto.width,it.y*unknownPhoto.height)
                })
                val measured = measure(stage.photo,points.map { stage.map(it) })
                assertTrue(measured.toString(),measured.matches(expected))
                if (!known) {
                    assertEquals(16.397f,stage.photo.left,.01f)
                    assertEquals(0f,stage.photo.top,.01f)
                    assertEquals(387.206f,stage.photo.width,.02f)
                    assertEquals(688f,stage.photo.height,.01f)
                }
                assertFalse(old.matches(expected))
                assertFalse(measured.copy(peak=1f).matches(expected))
                assertEquals(if (known) 640f else 688f,stage.fadeStart,.01f)
            }
        }
    }
}
