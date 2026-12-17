package com.yujian.ai.ui.home.aquaglass

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * R3-03 — the frozen 0.80 coverage switch, tested at its exact boundary.
 *
 * The contract requires 0.799 / 0.800 / 0.801 to be tested separately and states that `>= 0.80`
 * attempts a full bleed. These cases drive the production predicate [aquaGlassFillGate] directly, so
 * the assertion cannot drift away from the shipped decision.
 */
class AquaGlassR3PhotoGateTest {

    private fun gate(
        coverage: Float,
        trusted: Boolean = true,
        occlusionOk: Boolean = true,
        retentionOk: Boolean = true,
        safePlanned: Boolean = true,
    ) = aquaGlassFillGate(
        coverageCard = coverage,
        coverageThreshold = AquaGlassReference.COVERAGE_FILL_THRESHOLD,
        hasTrustedSubject = trusted,
        occlusionOk = occlusionOk,
        retentionOk = retentionOk,
        safeFillPlanned = safePlanned,
    )

    @Test
    fun `R3-P-01 coverage 0_799 does not fill`() {
        assertEquals(AquaGlassPhotoMode.FIT_WITH_FROSTED_BANDS, gate(0.799f))
    }

    @Test
    fun `R3-P-02 coverage 0_800 fills because the comparison includes equality`() {
        assertEquals(AquaGlassPhotoMode.FULL_BLEED, gate(0.800f))
    }

    @Test
    fun `R3-P-03 coverage 0_801 fills`() {
        assertEquals(AquaGlassPhotoMode.FULL_BLEED, gate(0.801f))
    }

    @Test
    fun `R3-P-04 coverage above the switch still refuses without a trusted subject`() {
        assertEquals(AquaGlassPhotoMode.FIT_WITH_FROSTED_BANDS, gate(0.95f, trusted = false))
    }

    @Test
    fun `R3-P-05 coverage above the switch still refuses when key parts sit under the panel`() {
        assertEquals(AquaGlassPhotoMode.FIT_WITH_FROSTED_BANDS, gate(0.95f, occlusionOk = false))
    }

    @Test
    fun `R3-P-06 coverage above the switch still refuses when the subject does not survive`() {
        assertEquals(AquaGlassPhotoMode.FIT_WITH_FROSTED_BANDS, gate(0.95f, retentionOk = false))
    }

    @Test
    fun `R3-P-07 coverage above the switch still refuses when no safe fill was planned`() {
        assertEquals(AquaGlassPhotoMode.FIT_WITH_FROSTED_BANDS, gate(0.95f, safePlanned = false))
    }

    @Test
    fun `R3-P-08 frozen constants keep the contract values`() {
        assertEquals(0.80f, AquaGlassReference.COVERAGE_FILL_THRESHOLD, 0f)
        assertEquals(0.12f, AquaGlassReference.PANEL_OCCLUSION_LIMIT, 0f)
        assertEquals(0.80f, AquaGlassReference.SUBJECT_RETENTION_THRESHOLD, 0f)
        // FIX2 P0-02: translate-first / scale-second avoidance tuning stays bounded.
        assertEquals(6f, PANEL_SUBJECT_GAP_DP, 0f)
        assertTrue(AVOIDANCE_MIN_SCALE_FACTOR in 0.3f..0.9f)
    }

    @Test
    fun `R3-P-09 the center-inset heuristics are removed from production code`() {
        // FIX2 P0-02 supersedes the old "inset 20% per side / central 60% core" judge: the full
        // trusted BBox/Mask participates in occlusion and avoidance.
        val policy = java.io.File(
            "src/main/java/com/yujian/ai/ui/home/aquaglass/AquaGlassPhotoPolicy.kt",
        ).readText()
        assertFalse(policy.contains("KEY_PART_TIP_INSET_FRACTION"))
        assertFalse(policy.contains("1f - 2f *"))
        assertTrue(policy.contains("coreFraction = 1f"))
        assertTrue(policy.contains("aquaGlassContainAvoidance("))
    }
}
