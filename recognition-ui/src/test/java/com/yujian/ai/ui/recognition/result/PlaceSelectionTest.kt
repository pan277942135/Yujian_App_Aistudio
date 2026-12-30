package com.yujian.ai.ui.recognition.result

import org.junit.Assert.*
import org.junit.Test

class PlaceSelectionTest {
    private val a = PlacePoint(30.0,110.0,PointSource.MAP,PlaceCrs.GCJ02)
    private val b = a.copy(longitude = 111.0)
    private val first = RecognitionPlace("同名", "A", a, "A")
    private val second = RecognitionPlace("同名", "B", b, "B")

    @Test fun differentPoiIdentityAndNoFirstHitForOldText() {
        val picker = PlaceSelection(RecognitionPlace("同名"))
        assertNull(picker.confirmed())
        assertFalse(picker.preview(RecognitionPlace("无坐标")))
        assertTrue(picker.preview(second))
        assertEquals(second,picker.confirmed())
        assertNotEquals(first,picker.confirmed())
    }

    @Test fun newerPointInvalidatesOldReplyEvenWhenReturningToSameCoordinate() {
        val picker = PlaceSelection(first)
        picker.moving()
        assertNull(picker.confirmed())
        val old = picker.idle(a)
        val mid = picker.idle(b)
        val latest = picker.idle(a)
        assertFalse(picker.acceptAddress(mid,second))
        assertFalse(picker.acceptAddress(old,first))
        assertTrue(picker.acceptAddress(latest,first))
        assertEquals(first,picker.confirmed())
        assertFalse(picker.acceptAddress(picker.idle(a),second))
        assertNull(picker.confirmed())
        assertFalse(picker.acceptAddress(picker.idle(b),null))
        assertNull(picker.confirmed())
    }

    @Test fun searchGenerationClearAndDismissInvalidate() {
        val picker = PlaceSelection(null)
        val address = picker.idle(a)
        val one = picker.search("甲")
        val two = picker.search("乙")
        assertFalse(picker.acceptAddress(address,first))
        assertFalse(picker.acceptSearch(one,"甲"))
        assertFalse(picker.acceptSearch(two,"甲"))
        assertTrue(picker.acceptSearch(two,"乙"))
        val closed = picker.search("乙")
        picker.invalidate()
        assertFalse(picker.acceptSearch(closed,"乙"))
    }

    @Test fun failedCoordinatesAndLongLabelsCannotCommit() {
        assertNull(PlacePoint.valid(90.01,0.0,PointSource.SEARCH))
        assertNull(PlacePoint.valid(0.0,181.0,PointSource.SEARCH))
        assertNull(PlacePoint.valid(Double.NaN,1.0,PointSource.DEVICE))
        val picker = PlaceSelection(first.copy(name="🐟".repeat(41)))
        assertNull(picker.confirmed())
        assertTrue(picker.preview(second.copy(name="🐟".repeat(40))))
        assertNotNull(picker.confirmed())
    }
}
