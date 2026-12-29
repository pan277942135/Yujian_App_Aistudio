package com.yujian.ai.ui.home.aquaglass

import androidx.compose.ui.geometry.Rect
import com.yujian.ai.catches.CatchSaveMetadataParser
import com.yujian.ai.catches.RemoteCatch
import org.junit.Assert.*
import org.junit.Test

class ResultLandingUiTest {
    @Test fun debugControlsOnlyAfterSourceReleaseAndResumedHome() {
        for (flags in 0..15) {
            assertEquals(flags == 1, homeControlsReady(flags and 1 != 0, flags and 2 != 0,
                flags and 4 != 0, flags and 8 != 0))
        }
    }

    @Test fun noticeStaysOutsideTheCardPagerAndShutter() {
        val layout = solveAquaGlassLayout(412f, 915f, 28f, 22f, 1f).homeComposition(1f)
        for (h in listOf(28f, 46f)) {
            val box = requireNotNull(layout.savedNoticeBox(108f, h, 0f, true))
            assertTrue(box.top >= layout.safeTopDp)
            assertTrue(box.bottom <= layout.viewportHeightDp - layout.safeBottomDp)
            assertTrue(box.bottom < layout.heroTopDp || box.top > layout.pagerCenterYDp + layout.pagerDotSizeDp / 2)
            assertTrue(box.bottom < layout.ctaArt.top)
        }
        assertNull(layout.savedNoticeBox(108f, 950f, 0f, true))
    }

    @Test fun committedFieldsAndVersionBindToOneRealTarget() {
        val address = "测试区示例湖东岸水生植物观景台第二段外侧示例钓位"
        val data = CatchSaveMetadataParser.parse("12", "0.9", address, "末行")
        val time = "2026-12-29T09:30:00+08:00"
        val record = RemoteCatch("record", "photo-v7", "fish", "鱼", .92f, "model", time, "created",
            data.lengthCm?.toFloat(), data.weightKg?.toFloat(), data.location, story = data.story, clientRecordId = "once")
        assertEquals(12f, record.lengthCm)
        assertEquals(.9f, record.weightKg)
        assertEquals(time, record.capturedAt)
        assertEquals(address, record.location)
        assertEquals("末行", record.story)
        val key = SaveDestinationKey("ticket", "guest", record.id, record.imageUrl, true, "attempt", record.clientRecordId)
        val receipt = ArrivalReceipt(key)
        val end = PhotoEndpoint.fit(Rect(20f, 80f, 360f, 290f), 1.8f, 16f)
        val stamp = CardStamp(0, "layout")
        assertFalse(receipt.receive(key.copy(version="photo-v6"), end, true, stamp, true))
        assertFalse(receipt.receive(key.copy(record="old"), end, true, stamp, true))
        assertTrue(receipt.receive(key, end, true, stamp, false))
        assertFalse(receipt.ready(1f))
        assertTrue(receipt.receive(key, end, true, stamp, true))
        assertTrue(receipt.ready(1f))
    }
}
