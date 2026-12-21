package com.yujian.ai.ui.recognition.v3

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Pins the K10 → K11 handoff table against 《DB_K10_K11_Handoff_V1》 §3–§5.
 *
 * The numbers below are what actually decides the visual: the 440ms window, the per-channel
 * windows copied from `dev/tracks.json`, the ink landing box of the frozen Result layout, and the
 * rule that the painted name travels once and lands exactly where the page prints it.
 */
class FishScanHandoffTrackTest {

    private val w = 1080f
    private val h = 2400f

    /** Same inputs the overlay computes for a three-glyph name. */
    private val baseHeight = minOf(h * 0.18f, w * 0.72f / 1.08f)
    private val baseWidth = baseHeight * 1.08f

    private fun poseAt(hMs: Float) = FishScanHandoffTrack.inkPose(
        hMs = hMs,
        startCenterX = w * 0.5f,
        startCenterY = h * 0.65f,
        endCenterX = w * 0.072f + w * 0.24f * 0.5f,
        endCenterY = h * 0.421f,
        endScale = w * 0.24f / baseWidth,
    )

    @Test
    fun handoff_window_is_440ms_and_lands_before_it_ends() {
        assertEquals(440f, FishScanHandoffTrack.HANDOFF_MS, 0f)
        // The photo is seated at H+340, so the last 100ms are pure gaze, not movement.
        assertEquals(340f, FishScanHandoffTrack.PHOTO_SETTLED_MS, 0f)
        assertTrue(FishScanHandoffTrack.PHOTO_SETTLED_MS < FishScanHandoffTrack.HANDOFF_MS)
        assertTrue(FishScanHandoffTrack.HANDOFF_MS - FishScanHandoffTrack.PHOTO_SETTLED_MS >= 100f)
    }

    @Test
    fun every_track_settles_inside_the_window() {
        val windows = listOf(
            FishScanHandoffTrack.fish,
            FishScanHandoffTrack.fishUnwind,
            FishScanHandoffTrack.waterOut,
            FishScanHandoffTrack.glass,
            FishScanHandoffTrack.inkGlowOut,
            FishScanHandoffTrack.inkScale,
            FishScanHandoffTrack.inkCenter,
            FishScanHandoffTrack.corner,
            FishScanHandoffTrack.photo,
            FishScanHandoffTrack.header,
            FishScanHandoffTrack.edit,
            FishScanHandoffTrack.metrics,
            FishScanHandoffTrack.location,
            FishScanHandoffTrack.note,
            FishScanHandoffTrack.buttons,
            FishScanHandoffTrack.flip,
        )
        assertEquals(16, windows.size)
        windows.forEach { (a, b) ->
            assertTrue("window ($a,$b) must be ordered", a < b)
            assertTrue("window ($a,$b) must end inside the handoff", b <= FishScanHandoffTrack.HANDOFF_MS)
            assertEquals(0f, FishScanHandoffTrack.ease(a, b, a), 1e-4f)
            assertEquals(1f, FishScanHandoffTrack.ease(a, b, b), 1e-4f)
        }
    }

    @Test
    fun water_leaves_before_the_photo_arrives() {
        // §3: the membrane clears at H+120 while the photo is still fully on screen (it starts at
        // H+120), so no frame shows a card sitting on a crest.
        assertEquals(120f, FishScanHandoffTrack.waterOut.second, 0f)
        assertEquals(120f, FishScanHandoffTrack.photo.first, 0f)
        assertEquals(0f, FishScanHandoffTrack.ease(FishScanHandoffTrack.photo, 120f), 1e-4f)
        assertEquals(1f, FishScanHandoffTrack.ease(FishScanHandoffTrack.waterOut, 120f), 1e-4f)
    }

    @Test
    fun photo_is_half_restored_at_h_plus_220_and_settled_at_h_plus_340() {
        val mid = FishScanHandoffTrack.ease(FishScanHandoffTrack.photo, 220f)
        assertEquals(0.4327f, mid, 0.01f)
        val settled = FishScanHandoffTrack.ease(FishScanHandoffTrack.photo, 340f)
        assertEquals(1f, settled, 1e-4f)
    }

    @Test
    fun the_fish_is_exactly_registered_when_the_photo_lands() {
        assertEquals(1f, FishScanHandoffTrack.fishHeroDecay(0f), 1e-4f)
        assertEquals(0f, FishScanHandoffTrack.fishHeroDecay(1f), 1e-4f)
        assertTrue(FishScanHandoffTrack.fishHeroDecay(0.55f) < 0.5f)
    }

    @Test
    fun the_portrait_zoom_is_spent_before_the_card_starts_to_form() {
        // Contract §4.2: the starting crop must fully contain the fish. The K07 enlargement is
        // therefore unwound inside H+0…120 and the frame clip only engages once it is gone.
        assertTrue(FishScanHandoffTrack.fishUnwind.second <= FishScanHandoffTrack.photo.first)
        assertEquals(1f, FishScanHandoffTrack.ease(FishScanHandoffTrack.fishUnwind, 120f), 1e-4f)
        assertEquals(0f, FishScanHandoffTrack.ease(FishScanHandoffTrack.fishUnwind, 0f), 1e-4f)
        assertEquals(0.5f, FishScanHandoffTrack.ease(FishScanHandoffTrack.fishUnwind, 60f), 0.01f)
    }

    @Test
    fun the_name_starts_on_the_ink_centre_and_lands_on_the_result_title_box() {
        val start = poseAt(0f)
        assertEquals(w * 0.5f, start.centerX, 0.5f)
        assertEquals(h * 0.65f, start.centerY, 0.5f)
        assertEquals(1f, start.scale, 1e-4f)

        val end = poseAt(FishScanHandoffTrack.HANDOFF_MS)
        val inkLeft = end.centerX - w * 0.24f * 0.5f
        // Contract §5: ink left edge ≈ 7% of the width; measured Result title left is 7.2%.
        assertEquals(w * 0.072f, inkLeft, 1.0f)
        assertEquals(h * 0.421f, end.centerY, 1.0f)
        assertEquals(w * 0.24f / baseWidth, end.scale, 1e-4f)
    }

    @Test
    fun the_name_only_moves_left_and_only_gets_smaller() {
        var lastX = Float.MAX_VALUE
        var lastScale = Float.MAX_VALUE
        var hMs = 0f
        while (hMs <= FishScanHandoffTrack.HANDOFF_MS) {
            val p = poseAt(hMs)
            assertTrue("x must not bounce at $hMs", p.centerX <= lastX + 1e-3f)
            assertTrue("scale must not bounce at $hMs", p.scale <= lastScale + 1e-4f)
            lastX = p.centerX
            lastScale = p.scale
            hMs += 2f
        }
    }

    @Test
    fun the_travel_carries_a_shallow_upward_arc() {
        val straightMid = h * 0.65f + (h * 0.421f - h * 0.65f) * 0.5f
        val midPose = poseAt(220f)
        // The sag lifts the midpoint by 0.07122 * (startY-endY) * b(1-b), so the ink arcs up and
        // comes back down instead of sliding on a rail.
        assertTrue("ink centre must arc above the straight line", midPose.centerY < straightMid)
        val sag = FishScanHandoffTrack.inkSag(h * 0.65f, h * 0.421f, 0.5f)
        assertEquals(0.07122f * (h * 0.65f - h * 0.421f) * 0.25f, sag, 0.01f)
        // Bounded: a quarter of 0.07122 of the travel, ≈ 4px on a 2400px stage.
        assertTrue(sag < 12f)
    }

    @Test
    fun the_whole_channel_table_is_settled_at_o() {
        assertTrue(FishScanHandoffTrack.settled(440f))
        assertTrue(!FishScanHandoffTrack.settled(439f))
    }

    @Test
    fun r4_real_520ms_maps_once_to_canonical_440ms_track() {
        assertEquals(520f, FishScanHandoffTrack.REAL_HANDOFF_MS, 0f)
        assertEquals(0f, FishScanHandoffTrack.toTrackMs(-10f), 1e-4f)
        assertEquals(0f, FishScanHandoffTrack.toTrackMs(0f), 1e-4f)
        assertEquals(220f, FishScanHandoffTrack.toTrackMs(260f), 1e-3f)
        assertEquals(440f, FishScanHandoffTrack.toTrackMs(520f), 1e-4f)
        assertEquals(440f, FishScanHandoffTrack.toTrackMs(700f), 1e-4f)
    }
}
