package com.yujian.ai.ui.home.aquaglass

import com.yujian.ai.ai.NormalizedFishBox
import com.yujian.ai.ui.imagery.FishPhotoBoundingBox
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

/**
 * Evidence dump: runs the **production** solver and photo policy and writes their real outputs to
 * `app/build/evidence/`. Nothing here re-implements layout or cropping — if these values differ from
 * the screen, the screen is wrong, which is exactly what the evidence is for.
 */
class AquaGlassEvidenceDumpTest {

    private val outDir = File("build/evidence").apply { mkdirs() }

    private val devices = listOf(
        Triple(320f, 480f, 1f),
        Triple(320f, 640f, 1f),
        Triple(360f, 640f, 1f),
        Triple(360f, 800f, 1f),
        Triple(393f, 852f, 1f),
        Triple(412f, 915f, 1f),
        Triple(600f, 960f, 1f),
        Triple(800f, 360f, 1f),
        Triple(360f, 800f, 1.15f),
        Triple(360f, 800f, 1.3f),
        Triple(360f, 800f, 1.5f),
        Triple(360f, 800f, 2f),
        Triple(412f, 915f, 0f), // 0 survives as "unknown", must not crash
    )

    @Test
    fun `dump solver cases from the production solver`() {
        val sb = StringBuilder()
        sb.append("{\n  \"generated_by\": \"AquaGlassEvidenceDumpTest\",\n  \"solver\": \"solveAquaGlassLayout\",\n")
        sb.append("  \"reference\": {\"width_dp\": 360, \"hero_ratio\": ${AquaGlassReference.HERO_RATIO}},\n")
        sb.append("  \"cases\": [\n")
        val rows = devices.mapIndexed { index, (w, h, fs) ->
            val l = solveAquaGlassLayout(
                viewportWidthDp = w,
                viewportHeightDp = h,
                safeTopDp = if (h > w) 30f else 0f,
                safeBottomDp = 16f,
                fontScale = fs,
            )
            assertTrue("hero must stay inside the viewport at ${w}x$h", l.heroWidthDp <= w + 0.5f)
            """    {"id": $index, "viewport_dp": [$w, $h], "font_scale": $fs,
      "policy": "${l.policy}", "hero": {"w": ${f(l.heroWidthDp)}, "h": ${f(l.heroHeightDp)}, "left": ${f(l.heroLeftDp)}, "top": ${f(l.heroTopDp)}, "w_fraction": ${f(l.heroWidthDp / w)}, "ratio": ${f(l.heroWidthDp / l.heroHeightDp)}},
      "cta": {"optical": ${f(l.ctaOpticalDp)}, "art": [${f(l.ctaArt.left)}, ${f(l.ctaArt.top)}, ${f(l.ctaArt.right)}, ${f(l.ctaArt.bottom)}], "touch": ${f(l.ctaTouchDp)}, "label_baseline": ${f(l.ctaLabelBaselineYDp)}},
      "pager": {"center_y": ${f(l.pagerCenterYDp)}, "step": ${f(l.pagerStepDp)}, "page_spacing": ${f(l.pagerPageSpacingDp)}, "side_visible_dp": ${f(l.sideVisibleDp)}},
      "stats": {"centers": [${l.statCentersXDp.joinToString(", ") { f(it) }}], "number_baseline": ${f(l.statNumberBaselineYDp)}, "label_baseline": ${f(l.statLabelBaselineYDp)}},
      "panel": {"rect": [${f(l.panelOffsetXDp)}, ${f(l.panelOffsetYDp)}, ${f(l.panelWidthDp)}, ${f(l.panelHeightDp)}], "text_safe": [${f(l.panelTextLeftDp)}, ${f(l.panelTextTopDp)}, ${f(l.panelTextRightDp)}, ${f(l.panelTextBottomDp)}]},
      "content_height": ${f(l.contentHeightDp)}}"""
        }
        sb.append(rows.joinToString(",\n"))
        sb.append("\n  ]\n}\n")
        File(outDir, "solver_cases.json").writeText(sb.toString())
        assertTrue(rows.isNotEmpty())
    }

    @Test
    fun `dump photo plan traces`() {
        val cardW = 237.6f
        val cardH = cardW / AquaGlassReference.HERO_RATIO
        val inset = cardW * 10f / 555f
        val panel = AquaGlassBox(cardW * 11f / 555f, cardH * 534f / 744f, cardW * 545f / 555f, cardH * 733f / 744f)
        data class Case(val name: String, val w: Int, val h: Int, val box: FishPhotoBoundingBox?, val ambiguous: Boolean = false)
        fun box(a: Float, b: Float, c: Float, d: Float) =
            FishPhotoBoundingBox(NormalizedFishBox(a, b, c, d), 0.9f)

        val cases = listOf(
            Case("portrait_3x4_full_fish", 3000, 4000, box(0.08f, 0.06f, 0.92f, 0.94f)),
            Case("portrait_3x4_compact_fish", 3000, 4000, box(0.25f, 0.35f, 0.75f, 0.65f)),
            Case("landscape_4x3", 4000, 3000, box(0.05f, 0.2f, 0.95f, 0.8f)),
            Case("tall_9x16_touching_ends", 1080, 1920, box(0.10f, 0.01f, 0.90f, 0.99f)),
            Case("tall_9x16_bottom_fish", 1080, 1920, box(0.2f, 0.90f, 0.8f, 0.99f)),
            Case("no_subject", 3000, 4000, null),
            Case("ambiguous_multi_fish", 3000, 4000, box(0.1f, 0.2f, 0.9f, 0.8f), ambiguous = true),
        )
        val sb = StringBuilder()
        sb.append("{\n  \"card_dp\": [${f(cardW)}, ${f(cardH)}],\n  \"inset_dp\": ${f(inset)},\n")
        sb.append("  \"thresholds\": {\"coverage\": ${AquaGlassReference.COVERAGE_FILL_THRESHOLD}, \"subject_retention\": ${AquaGlassReference.SUBJECT_RETENTION_THRESHOLD}, \"panel_subject_occlusion\": ${AquaGlassReference.PANEL_OCCLUSION_LIMIT}},\n")
        sb.append("  \"cases\": [\n")
        sb.append(cases.joinToString(",\n") { c ->
            val d = decideAquaGlassPhoto(
                cardWidthDp = cardW,
                cardHeightDp = cardH,
                photoInsetDp = inset,
                panelRectCardDp = panel,
                sourceWidthPx = c.w,
                sourceHeightPx = c.h,
                boundingBox = c.box,
                subjectAmbiguous = c.ambiguous,
            )
            """    {"case": "${c.name}", "source": [${c.w}, ${c.h}], "mode": "${d.mode}", "coverage_card": ${f(d.coverageCard)}, "coverage_media": ${f(d.coverageMedia)}, "subject_retention": ${d.subjectRetention?.let { f(it) } ?: "null"}, "panel_occlusion": ${d.panelOcclusion?.let { f(it) } ?: "null"}, "panel_occlusion_after_avoidance": ${d.panelOcclusionAfterAvoidance?.let { f(it) } ?: "null"}, "plan_id": "${d.planId}", "reason": "${d.reason}"}"""
        })
        sb.append("\n  ]\n}\n")
        File(outDir, "plan_trace.json").writeText(sb.toString())
    }

    @Test
    fun `dump bubble trajectory at the acceptance instants`() {
        val sb = StringBuilder()
        sb.append("{\n  \"note\": \"CPU trajectory from the production motion model; NOT a device recording\",\n")
        sb.append("  \"visible_gate\": $VISIBLE_ALPHA_GATE,\n  \"samples\": [\n")
        val samples = listOf(0f, 3f, 6f, 10f).map { t ->
            val frames = AquaGlassBubbles.map { bubbleFrameAt(it, t, 2.75f, 1f) }
            val visible = frames.count { it.visible }
            """    {"t": $t, "visible": $visible, "targets": [${frames.filter { it.visible }.joinToString(", ") { "{\"id\": \"${it.id}\", \"fade\": ${f(it.fade)}}" }}]}"""
        }
        sb.append(samples.joinToString(",\n"))
        sb.append("\n  ]\n}\n")
        File(outDir, "trajectory_cpu.json").writeText(sb.toString())
        assertTrue(samples.isNotEmpty())
    }

    /**
     * R3-02: dumps the *measured-metric* matrix (8 viewports x 5 font scales) exactly as the
     * production solver returns it: one geometryVersion per cell plus real bounds, baselines, gaps,
     * overflows, insets and scroll range. The metric source is labelled `synthetic-cpu` on purpose —
     * this is a CPU derivation, not a Compose measurement.
     */
    @Test
    fun `dump r3 measured geometry matrix`() {
        val sizes = listOf(
            320f to 480f, 320f to 640f, 360f to 640f, 360f to 800f,
            393f to 852f, 412f to 915f, 600f to 960f, 800f to 360f,
        )
        val scales = listOf(1.0f, 1.15f, 1.3f, 1.5f, 2.0f)
        fun metrics(fontScale: Float): AquaGlassTextMetrics {
            fun a(sp: Float) = sp * 0.912f * fontScale
            fun d(sp: Float) = sp * 0.2645f * fontScale
            return AquaGlassTextMetrics(
                ctaLabelAscentDp = a(AquaGlassReference.CTA_LABEL_SP),
                ctaLabelDescentDp = d(AquaGlassReference.CTA_LABEL_SP),
                statNumberAscentDp = a(AquaGlassReference.STAT_NUMBER_SP),
                statNumberDescentDp = d(AquaGlassReference.STAT_NUMBER_SP),
                statLabelAscentDp = a(AquaGlassReference.STAT_LABEL_SP),
                statLabelDescentDp = d(AquaGlassReference.STAT_LABEL_SP),
                albumTitleAscentDp = a(AquaGlassReference.ALBUM_TITLE_SP),
                albumTitleDescentDp = d(AquaGlassReference.ALBUM_TITLE_SP),
                allEntryAscentDp = a(AquaGlassReference.ALBUM_ALL_SP),
                allEntryDescentDp = d(AquaGlassReference.ALBUM_ALL_SP),
                panelTextHeightsDp = emptyList(),
                source = "synthetic-cpu:fs$fontScale",
            )
        }
        val sb = StringBuilder()
        sb.append("{\n  \"generated_by\": \"AquaGlassEvidenceDumpTest.dump r3 measured geometry matrix\",\n")
        sb.append("  \"solver\": \"solveAquaGlassLayout\",\n")
        sb.append("  \"layer\": \"CPU_DERIVATION\",\n")
        sb.append("  \"note\": \"text metrics are the Noto line fractions applied to the frozen sp sizes; a Compose measurement is DEVICE_PENDING\",\n")
        sb.append("  \"matrix\": [\n")
        val rows = ArrayList<String>()
        for ((w, h) in sizes) {
            for (fs in scales) {
                val l = solveAquaGlassLayout(
                    viewportWidthDp = w,
                    viewportHeightDp = h,
                    safeTopDp = 30f,
                    safeBottomDp = 16f,
                    fontScale = fs,
                    textMetrics = metrics(fs),
                )
                val e = requireNotNull(l.geometryEvidence) { "no evidence for ${w}x$h fs$fs" }
                rows.add(AquaGlassEvidenceLog.geometryJson(e))
            }
        }
        sb.append(rows.joinToString(",\n"))
        sb.append("\n  ]\n}\n")
        File(outDir, "geometry_r3.json").writeText(sb.toString())
        assertTrue("the matrix must produce 40 cells", rows.size == 40)
    }

    /** R3-03: dumps the 0.799 / 0.800 / 0.801 boundary through the production gate. */
    @Test
    fun `dump r3 photo gate boundary`() {
        val values = listOf(0.799f, 0.800f, 0.801f)
        val sb = StringBuilder()
        sb.append("{\n  \"generated_by\": \"AquaGlassEvidenceDumpTest.dump r3 photo gate boundary\",\n")
        sb.append("  \"layer\": \"CPU_DERIVATION\",\n")
        sb.append("  \"coverage_threshold\": ${AquaGlassReference.COVERAGE_FILL_THRESHOLD},\n")
        sb.append("  \"panel_occlusion_limit\": ${AquaGlassReference.PANEL_OCCLUSION_LIMIT},\n")
        sb.append("  \"cases\": [\n")
        sb.append(
            values.joinToString(",\n") { coverage ->
                val mode = aquaGlassFillGate(
                    coverageCard = coverage,
                    coverageThreshold = AquaGlassReference.COVERAGE_FILL_THRESHOLD,
                    hasTrustedSubject = true,
                    occlusionOk = true,
                    retentionOk = true,
                    safeFillPlanned = true,
                )
                "    {\"coverage_card\": $coverage, \"mode\": \"$mode\"}"
            },
        )
        sb.append("\n  ]\n}\n")
        File(outDir, "photo_gate_r3.json").writeText(sb.toString())
    }

    private fun f(value: Float): String = String.format(java.util.Locale.US, "%.4f", value)

}