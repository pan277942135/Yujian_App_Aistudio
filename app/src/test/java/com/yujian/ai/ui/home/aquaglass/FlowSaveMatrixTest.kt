package com.yujian.ai.ui.home.aquaglass

import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.Size
import com.yujian.ai.catches.CatchSaveMetadataParser
import com.yujian.ai.catches.RemoteCatch
import com.yujian.ai.catches.canSubmitCatch
import com.yujian.ai.session.FirstSavePromptState
import com.yujian.ai.ui.p1.FirstSavePromptCoordinator
import com.yujian.ai.ui.p1.FirstSavePromptDecision
import com.yujian.ai.ui.p1.FirstSavePromptRequest
import com.yujian.ai.ui.p1.SaveLandingDestination
import com.yujian.ai.ui.recorddetail.FishRecordDetailPresentation
import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.RunWith
import org.junit.runners.Parameterized

@RunWith(Parameterized::class)
class FlowSaveMatrixTest(
    private val guest: Boolean,
    private val first: Boolean,
    private val home: Boolean,
    private val measured: Boolean,
) {
    companion object {
        @JvmStatic
        @Parameterized.Parameters(name = "guest={0}, first={1}, home={2}, both={3}")
        fun cases(): List<Array<Boolean>> = buildList {
            val flags = listOf(true, false)
            for (g in flags) for (f in flags) for (h in flags) for (m in flags) add(arrayOf(g, f, h, m))
        }
    }

    @Test fun submitOnceAndRequireTheSavedPhotoBeforeAnnouncing() {
        val owner = if (guest) "guest:test" else "auth:test"
        val destination = if (home) SaveLandingDestination.HOME else SaveLandingDestination.MEMORY
        val key = SaveDestinationKey("trip", owner, "new", "version", home, "attempt", "client")
        val commits = mutableListOf<RemoteCatch>()
        repeat(2) {
            if (canSubmitCatch(commits.isNotEmpty(), false, false)) {
                val data = CatchSaveMetadataParser.parse(
                    if (measured) "12" else "", if (measured) "1.1" else "", " test ", "",
                )
                commits += RemoteCatch("new", "version", "fish", "鱼", .9f, "v1",
                    "2026-10-01", "2026-10-01", data.lengthCm?.toFloat(), data.weightKg?.toFloat(),
                    data.location, clientRecordId = "client")
            }
        }
        val record = commits.single()
        assertEquals("test", FishRecordDetailPresentation.location(record))
        assertEquals(if (measured) "12 cm · 1.1 kg" else null, FishRecordDetailPresentation.measurement(record))
        val receipt = ArrivalReceipt(key)
        val stamp = CardStamp(if (home) 0 else -1, "layout")
        val end = PhotoEndpoint.fit(Rect(5f, 50f, 330f, 460f), 1.25f, 16f)
        assertTrue(receipt.receive(key, end, home, stamp, false))
        assertFalse(receipt.receive(key.copy(record = "prior"), end, home, stamp, true))
        assertFalse(receipt.ready(1f))
        val duration = SaveMotion.durationMs(first, home, owner)
        val topOnce = home && guest && first
        assertEquals(if (topOnce) 490f else 320f, duration, 0f)
        assertTrue(receipt.receive(key, end, home, stamp, true))
        assertFalse(receipt.ready(SaveMotion.elapsedProgress(duration.toLong() - 1L, duration)))
        assertTrue(receipt.ready(SaveMotion.elapsedProgress(duration.toLong(), duration)))
        val prompt = FirstSavePromptRequest("test", !guest, FirstSavePromptState.PENDING, destination,
            true, receipt.ready(1f), first, if (first) 1 else 2, false, false)
        fun shown(p: FirstSavePromptRequest) =
            FirstSavePromptCoordinator.evaluate(p) == FirstSavePromptDecision.SHOW_INLINE
        assertEquals(topOnce, shown(prompt))
        assertFalse(shown(prompt.copy(promptState = FirstSavePromptState.CONSUMED)))
        assertFalse(shown(prompt.copy(homePhotoLanded = false)))
        val start = SaveMotion.fadeStart(end.box, Size(390f, 850f), true, 1f)
        val fade = SaveMotion.fadeStart(end.box, Size(390f, 850f), true, if (home) 0f else 1f)
        assertTrue(start in .3f.. .95f)
        assertEquals(if (home) .98f else start, fade, .001f)
    }
}
