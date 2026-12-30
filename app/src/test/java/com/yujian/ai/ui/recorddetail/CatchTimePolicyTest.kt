package com.yujian.ai.ui.recorddetail

import com.yujian.ai.ui.screens.*
import java.util.TimeZone
import org.junit.Assert.*
import org.junit.Test

class CatchTimePolicyTest {
    private fun t(y: Int, m: Int, d: Int, h: Int, min: Int) = CatchMinute(y, m, d, h, min)
    private val now = t(2026,12,30,14,21)
    private val photo = t(2026,12,23,10,10)

    @Test fun monthCase1() = assertEquals(t(2024,2,29,10,10), t(2024,1,31,10,10).move(TimeAxis.MONTH, 1, now))
    @Test fun yearCase2() = assertEquals(t(2025,2,28,10,10), t(2024,2,29,10,10).move(TimeAxis.YEAR, 1, now))
    @Test fun monthCase3() = assertEquals(t(2025,2,28,10,10), t(2025,3,31,10,10).move(TimeAxis.MONTH, -1, now))
    @Test fun monthCase4() = assertEquals(t(2026,1,31,10,10), t(2025,12,31,10,10).move(TimeAxis.MONTH, 1, now))
    @Test fun dayCase5() = assertEquals(t(2025,12,31,0,0), t(2026,1,1,0,0).move(TimeAxis.DAY, -1, now))
    @Test fun minuteCase6() = assertEquals(t(2026,12,23,10,12), t(2026,12,23,10,10).move(TimeAxis.MINUTE, 2, now))
    @Test fun yearCase7() = assertEquals(t(2025,12,23,10,12), t(2026,12,23,10,12).move(TimeAxis.YEAR, -1, now))
    @Test fun monthCase8() = assertEquals(t(2025,11,23,10,12), t(2025,12,23,10,12).move(TimeAxis.MONTH, -1, now))
    @Test fun dayCase9() = assertEquals(t(2025,11,18,10,12), t(2025,11,23,10,12).move(TimeAxis.DAY, -5, now))
    @Test fun minuteCase10() = assertEquals(t(2025,12,31,23,0), t(2025,12,31,23,59).move(TimeAxis.MINUTE, 1, now))
    @Test fun hourCase11() = assertEquals(t(2025,12,31,0,59), t(2025,12,31,23,59).move(TimeAxis.HOUR, 1, now))
    @Test fun minuteCase12() = assertEquals(t(2026,12,30,14,21), t(2026,12,30,14,20).move(TimeAxis.MINUTE, 4, now))
    @Test fun dayCase13() = assertEquals(t(2026,12,30,14,21), t(2026,12,30,14,21).move(TimeAxis.DAY, 2, now))
    @Test fun dayCase14() = assertEquals(t(2026,12,30,14,21), t(2026,12,29,18,48).move(TimeAxis.DAY, 1, now))
    @Test fun dayCase15() = assertEquals(t(1900,1,1,0,0), t(1900,1,1,0,0).move(TimeAxis.DAY, -1, now))
    @Test fun yesterdayCase16() = assertEquals(t(2026,12,29,10,10), t(2026,12,23,10,10).quick(TimeQuick.YESTERDAY, now, photo))
    @Test fun photoCase17() = assertEquals(t(2026,12,23,10,10), t(2025,11,18,10,12).quick(TimeQuick.PHOTO, now, photo))
    @Test fun nowCase18() = assertEquals(t(2026,12,30,14,21), t(2024,2,29,11,10).quick(TimeQuick.NOW, now, photo))
    @Test fun offset0() {
        val value = t(2026,10,8,15,6)
        assertEquals("2026-10-08T15:06:56.789+08:00", FishRecordEditTime.withDateAndTime("2026-10-07T12:34:56.789+08:00",
            value.year, value.month - 1, value.day, value.hour, value.minute))
    }
    @Test fun offset1() {
        val value = t(2026,10,7,10,5)
        assertEquals("2026-10-07T10:05:56Z", FishRecordEditTime.withDateAndTime("2026-10-07T12:34:56Z",
            value.year, value.month - 1, value.day, value.hour, value.minute))
    }
    @Test fun offset2() {
        val value = t(2026,3,5,2,1)
        assertEquals("2026-03-05T02:01:28.019875-03:30", FishRecordEditTime.withDateAndTime("2026-03-04T13:40:28.019875-03:30",
            value.year, value.month - 1, value.day, value.hour, value.minute))
    }
    @Test fun gapsAndOverlaps() {
        val zone = TimeZone.getTimeZone("America/New_York")
        assertNull(t(2026,3,8,2,30).instant(zone))
        val repeat = t(2026,11,1,1,30)
        assertEquals(3600000L, repeat.instant(zone,-18000000)!! - repeat.instant(zone,-14400000)!!)
    }

    @Test fun mondayAndSixRows() {
        assertEquals(0, t(2026,6,1,0,0).firstColumn)
        assertEquals(6, t(2026,3,1,0,0).weeks)
        assertEquals(4, t(2021,2,1,0,0).weeks)
    }

    @Test fun clockRollbackInvalidatesChoice() {
        assertFalse(now.allowed(t(2026,12,30,14,20)))
        assertFalse(t(2026,2,29,11,0).allowed(now))
        assertFalse(t(1899,12,31,23,59).allowed(now))
        assertEquals(t(2025,12,31,14,21), now.quick(TimeQuick.YESTERDAY,t(2026,1,1,0,0),null))
    }

    @Test fun overlappingTimeKeepsItsOriginalOffset() {
        val original = "2026-11-01T01:05:40.00670-04:00"
        val calendar = FishRecordEditTime.calendar(original)
        assertEquals(CatchMinute.from(calendar.timeInMillis, calendar.timeZone), t(2026,11,1,1,5))
        assertFalse(FishRecordEditTime.isValid("2026-02-30T10:12:40Z"))
    }

    @Test fun browsingIsNotSelection() {
        val step = TimeDraft(photo).browse(-1, now)
        assertEquals(photo, step.value)
        assertFalse(step.canConfirm)
        assertEquals(t(2026,11,23,10,10), step.enterYears(now).value)
    }

    @Test fun snapCannotWriteAnOldSession() {
        val wheel = WheelTicket()
        val first = wheel.start()
        val next = wheel.start()
        assertFalse(wheel.claim(first))
        assertTrue(wheel.claim(next))
        assertFalse(wheel.claim(next))
        assertEquals(9, projectedSteps(1.2f, 1f, 5))
        assertEquals(-2, projectedSteps(-1.6f, 1f, 90))
    }

    @Test fun ingestionNeverBecomesPhotoTime() {
        assertNull(trustedPhotoTime("SYSTEM_INGESTION", 100L))
        assertEquals(100L, trustedPhotoTime("EXIF_DATETIME_ORIGINAL_OFFSET", 100L))
        assertNull(trustedPhotoTime("CAMERA_CAPTURE_CALLBACK", 0L))
    }
}
