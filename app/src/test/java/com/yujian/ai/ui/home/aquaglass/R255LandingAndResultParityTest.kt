package com.yujian.ai.ui.home.aquaglass

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

class R255LandingAndResultParityTest {

    private fun readRepoFile(path: String): String {
        val candidates = listOf(File(path), File("..", path))
        val target = candidates.firstOrNull { it.isFile }
            ?: error("Missing file: $path (cwd=${File(".").absolutePath})")
        return target.readText()
    }

    @Test
    fun nonFlightLandingMatchesVisibleCardForExactOwnerRecordVersionOnly() {
        val key = SaveDestinationKey("tok", "user:1", "rec1", "v1", home = true)
        val landing = Landing(key, stamp = null, createdAtMs = 1_000L)
        val visibleStamp = CardStamp(0, "geom1")

        assertFalse("Unmeasured card (null stamp) must never trigger waterlight", landing.matches("user:1", "rec1", "v1", true, null))
        assertTrue("Non-flight landing must match exact visible card", landing.matches("user:1", "rec1", "v1", true, visibleStamp))
        assertFalse("Wrong owner must be rejected", landing.matches("user:2", "rec1", "v1", true, visibleStamp))
        assertFalse("Wrong record must be rejected", landing.matches("user:1", "rec2", "v1", true, visibleStamp))
        assertFalse("Wrong version must be rejected", landing.matches("user:1", "rec1", "v2", true, visibleStamp))
        assertFalse("Detail surface must not consume home landing", landing.matches("user:1", "rec1", "v1", false, visibleStamp))

        // Wait longer than old 500ms premature timeout: landing must still start once visible.
        assertFalse(landing.started)
        assertTrue(landing.ensureStarted(2_800L))
        assertTrue(landing.tick(2_940L))
        assertEquals(140L, landing.elapsed)
    }

    @Test
    fun flightLandingStillRequiresExactCardStampMatch() {
        val key = SaveDestinationKey("tok", "user:1", "rec1", "v1", home = true)
        val expected = CardStamp(0, "geom1")
        val other = CardStamp(1, "geom1")
        val landing = Landing(key, stamp = expected, createdAtMs = 1_000L)

        assertTrue(landing.matches("user:1", "rec1", "v1", true, expected))
        assertFalse(landing.matches("user:1", "rec1", "v1", true, other))
        assertFalse(landing.matches("user:1", "rec1", "v1", true, null))
    }

    @Test
    fun yujianAppRemovesFixed500msTimeoutAndSupportsNonFlightSaveLanding() {
        val app = readRepoFile("app/src/main/java/com/yujian/ai/YujianApp.kt")
        assertFalse("Premature 500ms landing wait timeout must be removed", app.contains("val waitDeadline = SystemClock.uptimeMillis() + 500L"))
        assertTrue("Non-flight save-to-home must create Landing(stamp = null)", app.contains("if (trip == null && !isReduceMotion)"))
    }

    @Test
    fun identifyScreenGatesAllChromeBehindSingleVisibilityFlag() {
        val identify = readRepoFile("app/src/main/java/com/yujian/ai/ui/screens/IdentifyScreen.kt")
        assertTrue(identify.contains("val cameraControlsVisible = handoffImage == null &&"))
        assertTrue(identify.contains("!captureHandoffActive &&"))
        assertTrue(identify.contains("captureState != RecognitionCameraCaptureState.SUCCESS"))
    }

    @Test
    fun resultAndDetailWireImeLockedSeamAndFullscreenOriginalViewer() {
        val result = readRepoFile("recognition-result-ui/src/main/java/com/yujian/ai/ui/screens/RecognitionResultScreen.kt")
        assertTrue(result.contains("BgContentSurface(seamYPx = lockedResultSeamYPx)"))
        assertTrue(result.contains("FullScreenOriginalPhotoViewer("))

        val detail = readRepoFile("app/src/main/java/com/yujian/ai/ui/recorddetail/FishRecordDetailScreen.kt")
        assertTrue(detail.contains("seamYPx = lockedDetailSeamYPx"))
        assertTrue(detail.contains("FullScreenOriginalPhotoViewer("))

        val heroCard = readRepoFile("app/src/main/java/com/yujian/ai/ui/recorddetail/FishRecordHeroCard.kt")
        assertTrue(heroCard.contains("detail_open_original_photo_button"))
        assertTrue(heroCard.contains("detail_flip_button"))

        val fallbackHero = readRepoFile("recognition-result-components/src/main/java/com/yujian/ai/ui/screens/RecognitionResultComponents.kt")
        assertFalse("R255-11: no dark #16242C flash box", fallbackHero.contains("Color(0xFF16242C)"))
    }
}
