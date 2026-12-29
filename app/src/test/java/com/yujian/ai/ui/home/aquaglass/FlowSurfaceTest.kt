package com.yujian.ai.ui.home.aquaglass

import com.yujian.ai.catches.CatchSaveMetadataParser
import com.yujian.ai.privacy.DraftLocationRequests
import com.yujian.ai.privacy.LocationAutoFillMode
import com.yujian.ai.privacy.LocationPermissionInspector
import org.junit.Assert.*
import org.junit.Test

class FlowSurfaceTest {
    @Test fun flightNeedsIntermediateDrawsEvenIfTheDestinationStalls() {
        val clock = FlightClock(50)
        assertEquals(0L, clock.step(500, false))
        assertEquals(48L, clock.step(1150, true))
        assertEquals(48L, clock.step(1200, false))
        assertEquals(64L, clock.step(1216, true))
        for (i in 1L..5L) assertTrue(clock.step(1216 + 500*i, true) < 320)
    }

    @Test fun explicitPermissionNeverEnablesFutureDraftsAndManualEditsCancelPendingFixes() {
        for (api in listOf(28, 34)) for (grant in listOf(true, false)) for (service in listOf(true, false)) {
            val permission = LocationPermissionInspector.evaluateStatus(false, grant, service, true, false, api)
            for (mode in LocationAutoFillMode.values()) {
                val draft = DraftLocationRequests("owner", "1")
                val ticket = draft.begin(true, mode, permission)
                assertEquals(mode == LocationAutoFillMode.ENABLED && grant && service, ticket != null)
                val manual = draft.begin(false, mode, permission)
                assertEquals(grant && service, manual != null)
                if (ticket != null) assertFalse(draft.accept(ticket, "owner", "1", mode, permission, ""))
                if (manual != null) {
                    draft.cancel()
                    assertFalse(draft.accept(manual, "owner", "1", mode, permission, ""))
                    val newer = requireNotNull(draft.begin(false, mode, permission))
                    assertFalse(draft.accept(newer, "owner", "2", mode, permission, ""))
                    assertFalse(draft.accept(newer, "other", "1", mode, permission, ""))
                    assertTrue(draft.accept(newer, "owner", "1", mode, permission, ""))
                    assertFalse(draft.accept(newer, "owner", "1", mode, permission, ""))
                }
                val first = CatchSaveMetadataParser.parse("12", "", " A ", "")
                val second = CatchSaveMetadataParser.parse("", "1.1", "", "")
                assertEquals("A", first.location)
                assertNull(first.weightKg)
                assertNull(second.location)
                assertNull(second.lengthCm)
            }
        }
    }

    @Test fun panelGrowsForWrappingAndStackedTextWithoutChangingTheShutter() {
        val layout = solveAquaGlassLayout(366f, 810f, 36f, 24f).homeComposition(1f)
        val scale = layout.heroWidthDp / 620f
        val height = layout.heroHeightDp - 18f
        assertEquals(.76f, layout.heroWidthDp / 366f, .01f)
        assertEquals(.47f, height / 810f, .01f)
        assertEquals(.15f, homePanelHeight(height, scale, 22f, null, false) / height, .01f)
        for (font in listOf(1f, 1.15f, 1.3f, 2f)) {
            val title = 26f * font
            val metric = 21f * font
            val plain = homePanelHeight(height, scale, title, metric, false)
            val wrapped = homePanelHeight(height, scale, title * 2f, metric, false)
            val stacked = homePanelHeight(height, scale, title * 2f, metric, true)
            assertTrue(wrapped > plain)
            assertTrue(stacked >= wrapped + metric)
            assertTrue(stacked >= title * 2f + 2 * metric + 12f)
            assertTrue(layout.heroTopDp + layout.heroHeightDp < layout.ctaArt.top)
        }
    }
}
