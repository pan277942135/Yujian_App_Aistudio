package com.yujian.ai.ui.home.aquaglass

import com.yujian.ai.visualdiagnostics.ColorMetrics
import com.yujian.ai.visualdiagnostics.EvidenceZipper
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.awt.image.BufferedImage
import java.io.File
import java.security.MessageDigest
import javax.imageio.ImageIO

class AquaGlassV6FidelityAndDiagnosticsTest {

    @get:Rule
    val tmp = TemporaryFolder()

    private fun sha256(bytes: ByteArray): String =
        MessageDigest.getInstance("SHA-256").digest(bytes).joinToString("") { "%02x".format(it) }

    private fun readArgbPixels(file: File): Triple<Int, Int, IntArray> {
        val img: BufferedImage = ImageIO.read(file)
        val w = img.width
        val h = img.height
        val pixels = IntArray(w * h)
        img.getRGB(0, 0, w, h, pixels, 0, w)
        return Triple(w, h, pixels)
    }

    @Test
    fun `frozen master reference is bundled in diagnostics assets with exact sha256`() {
        val masterFile = File("src/main/assets/diagnostics/MASTER_REFERENCE.png")
        assertTrue("MASTER_REFERENCE.png must exist at ${masterFile.path}", masterFile.isFile)
        val masterBytes = masterFile.readBytes()
        assertEquals(
            "ac952df344cb0ac7bc5f4564aa3a4124e837f5f2a19bdae5c8099e49bdaa998f",
            sha256(masterBytes),
        )
        val (w, h, _) = readArgbPixels(masterFile)
        assertEquals(841, w)
        assertEquals(1870, h)
    }

    @Test
    fun `v6 shaders, optics GPU pipeline and exporter safeguards uphold contracts`() {
        val prodShader = File("src/main/assets/${AquaGlassAssets.SHADER_BACKGROUND_V6_PATH}").readText()
        listOf("uField", "uSun", "uFlow", "uNormals", "uViewportPx", "uDensity", "uTime").forEach {
            assertTrue("prod shader missing $it", prodShader.contains(it))
        }
        val diagShader = File("src/main/assets/${AquaBackgroundDiagnosticHub.DIAG_LAYER_SHADER}").readText()
        assertTrue("diag shader missing uStage", diagShader.contains("uStage"))

        val opticsSource = File("src/main/java/com/yujian/ai/ui/home/aquaglass/AquaGlassOptics.kt").readText()
        assertFalse("b0Canvas software Canvas(Bitmap) RuntimeShader bug must remain removed", opticsSource.contains("b0Canvas"))
        assertTrue("Optics must include HardwareShaderRasterizer", opticsSource.contains("HardwareShaderRasterizer"))
        assertTrue("Optics must explicitly set FILTER_MODE_LINEAR", opticsSource.contains("FILTER_MODE_LINEAR"))

        val exporterSource = File("src/main/java/com/yujian/ai/visualdiagnostics/EvidenceExporter.kt").readText()
        assertTrue("Exporter must guard against all-transparent B0", exporterSource.contains("isAllTransparent"))
        assertTrue("Exporter must verify PNG dimensions after compress", exporterSource.contains("inJustDecodeBounds"))
        assertTrue("Exporter must guard PixelCopy timeout race", exporterSource.contains("settled.compareAndSet"))
        assertTrue("Exporter must record sha256SumsPresent = true", exporterSource.contains("writeManifest(sha256SumsPresent = true)"))
    }

    @Test
    fun `v6 background layer decomposition achieves deltaE00 parity and frosted texture preservation vs frozen master`() {
        val (mw, mh, masterPx) = readArgbPixels(File("src/main/assets/diagnostics/MASTER_REFERENCE.png"))
        val (fw, fh, fPx) = readArgbPixels(File("src/main/res/drawable-nodpi/kf00_agv6_field.png"))
        val (sw, sh, sPx) = readArgbPixels(File("src/main/res/drawable-nodpi/kf00_agv6_sun.png"))
        val (flw, flh, flPx) = readArgbPixels(File("src/main/res/drawable-nodpi/kf00_agv6_flow.png"))
        val (cpw, cph, cleanPx) = readArgbPixels(File("src/main/res/drawable-nodpi/kf00_agv6_clean_plate.png"))

        assertEquals(841, mw); assertEquals(1870, mh)
        assertEquals(mw, fw); assertEquals(mh, fh)
        assertEquals(mw, sw); assertEquals(mh, sh)
        assertEquals(mw, flw); assertEquals(mh, flh)
        assertEquals(mw, cpw); assertEquals(mh, cph)

        // Exact evaluation of aqua_glass_v6.agsl RGB math at uTime = 0
        val recon = IntArray(mw * mh)
        var maxCleanPlateDiff = 0
        for (i in recon.indices) {
            val r = (((fPx[i] shr 16) and 0xFF) + ((sPx[i] shr 16) and 0xFF) + (((flPx[i] shr 16) and 0xFF) - 128)).coerceIn(0, 255)
            val g = (((fPx[i] shr 8) and 0xFF) + ((sPx[i] shr 8) and 0xFF) + (((flPx[i] shr 8) and 0xFF) - 128)).coerceIn(0, 255)
            val b = ((fPx[i] and 0xFF) + (sPx[i] and 0xFF) + ((flPx[i] and 0xFF) - 128)).coerceIn(0, 255)
            recon[i] = (0xFF shl 24) or (r shl 16) or (g shl 8) or b

            val cr = (cleanPx[i] shr 16) and 0xFF
            val cg = (cleanPx[i] shr 8) and 0xFF
            val cb = cleanPx[i] and 0xFF
            maxCleanPlateDiff = maxOf(
                maxCleanPlateDiff,
                kotlin.math.abs(r - cr),
                kotlin.math.abs(g - cg),
                kotlin.math.abs(b - cb),
            )
        }
        assertEquals("Field+Sun+Flow must reconstruct cleanPlate losslessly", 0, maxCleanPlateDiff)

        // 1. Direct native 841x1870 parity vs frozen MASTER_REFERENCE
        val nativeComparison = ColorMetrics.compare(masterPx, recon, mw, mh)
        assertTrue("Native deltaE median=${nativeComparison.deltaEMedian} must be <= 1.0", nativeComparison.deltaEMedian <= 1.0)
        assertTrue("Native deltaE p95=${nativeComparison.deltaEP95} must be <= 2.5", nativeComparison.deltaEP95 <= 2.5)
        assertTrue(
            "Native frosted texture must be preserved (ratio=${nativeComparison.centerTextureGradRatio})",
            nativeComparison.frostedTexturePreserved && nativeComparison.centerTextureGradRatio >= 0.90,
        )

        // 2. Responsive scaling parity at HUAWEI CMS-AL20 resolution (1280x2832)
        val deviceScaled = ColorMetrics.centerCropScale(recon, mw, mh, 1280, 2832)
        val alignedBack = ColorMetrics.centerCropScale(deviceScaled, 1280, 2832, mw, mh)
        val responsiveComparison = ColorMetrics.compare(masterPx, alignedBack, mw, mh)
        assertTrue("1280x2832 deltaE median=${responsiveComparison.deltaEMedian} must be <= 3.0", responsiveComparison.deltaEMedian <= 3.0)
        assertTrue("1280x2832 deltaE p95=${responsiveComparison.deltaEP95} must be <= 6.0", responsiveComparison.deltaEP95 <= 6.0)
        assertTrue(
            "1280x2832 frosted texture must be preserved (ratio=${responsiveComparison.centerTextureGradRatio})",
            responsiveComparison.frostedTexturePreserved && responsiveComparison.centerTextureGradRatio >= 0.45,
        )
    }

    @Test
    fun `frosted texture metric detects smooth flat gradient degeneration`() {
        val (mw, mh, masterPx) = readArgbPixels(File("src/main/assets/diagnostics/MASTER_REFERENCE.png"))
        val smoothCenter = masterPx.copyOf()
        // Flatten center area to a solid constant tint — mimics broken frosted-glass loss.
        for (y in (mh * 0.25).toInt() until (mh * 0.70).toInt()) {
            for (x in 0 until mw) {
                smoothCenter[y * mw + x] = 0xFFC5ECEF.toInt()
            }
        }
        val comparison = ColorMetrics.compare(masterPx, smoothCenter, mw, mh)
        assertFalse(
            "Smooth flat center must fail frostedTexturePreserved gate (ratio=${comparison.centerTextureGradRatio})",
            comparison.frostedTexturePreserved,
        )
    }

    @Test
    fun `zip packaging checksums remain self-consistent`() {
        val root = tmp.newFolder("YUJIAN_AGSL_EVIDENCE_V6")
        File(root, "00_MANIFEST").mkdirs()
        File(root, "04_RENDER_LAYERS").mkdirs()
        File(root, "00_MANIFEST/manifest.json").writeText("""{"sha256sums_present":true}""")
        File(root, "04_RENDER_LAYERS/B0_OUTPUT.png").writeBytes(ByteArray(256) { 42 })

        EvidenceZipper.writeShaSums(root)
        val zipFile = File(tmp.root, "v6_check.zip")
        val count = EvidenceZipper.zip(root, zipFile)
        val verify = EvidenceZipper.verify(zipFile, count)
        assertTrue(verify.errors.joinToString(), verify.valid)
        assertEquals(3, verify.entryCount)
    }

    @Test
    fun `v6 background center grain, 3d bubble shader, and duplicate-free band fit contracts hold`() {
        val prodShader = File("src/main/assets/${AquaGlassAssets.SHADER_BACKGROUND_V6_PATH}").readText()
        assertTrue("prod shader must contain centerFrostGrain", prodShader.contains("centerFrostGrain"))

        val bubbleShaderFile = File("src/main/assets/${AquaGlassAssets.SHADER_BUBBLE_V6_PATH}")
        assertTrue("bubble_refraction_v6.agsl must exist", bubbleShaderFile.isFile)
        val bubbleShader = bubbleShaderFile.readText()
        listOf(
            "uBackground", "uNormal", "uMaterial", "uTransmissionDark",
            "uCenterPx", "uRadiusPx", "uRefractPx", "uFade",
        ).forEach { uniform ->
            assertTrue("bubble_refraction_v6 missing uniform $uniform", bubbleShader.contains(uniform))
        }

        val executorSource = File("src/main/java/com/yujian/ai/ui/home/aquaglass/AquaGlassRenderPlanExecutor.kt").readText()
        assertFalse(
            "FIT_WITH_FROSTED_BANDS must not draw blurry duplicate fish copy via AquaGlassBandBlurCache",
            executorSource.contains("AquaGlassBandBlurCache"),
        )
        assertTrue(
            "FIT_WITH_FROSTED_BANDS must render clean frosted perimeter wash",
            executorSource.contains("samplePerimeterFrostColors"),
        )
    }

    @Test
    fun `centered portrait placement never asymmetrically shoves fish to wall to dodge wave trough`() {
        val panel = AquaGlassBox(0f, 220f, 237.6f, 318.5f)
        // Tall portrait subject centered horizontally inside card.
        val portraitFish = com.yujian.ai.ui.imagery.PhotoCropRect(180f, 40f, 820f, 1460f)
        val placement = aquaGlassMaximumSafePlacement(
            sourceW = 1000,
            sourceH = 1500,
            mediaLeft = 0f,
            mediaTop = 0f,
            mediaW = 237.6f,
            mediaH = 318.5f,
            subject = portraitFish,
            panel = panel,
        )
        assertTrue("Expected non-null safe placement", placement != null)
        assertEquals("Centered portrait must stay horizontally centered (dx == 0)", 0f, placement!!.offsetX, 0.001f)
    }

    @Test
    fun `responsive solver adapts cleanly across 9_16, 9_20, tablets, and landscape without bloat`() {
        val viewports = listOf(
            Triple(360f, 640f, "9:16 phone"),
            Triple(360f, 800f, "9:20 phone"),
            Triple(412f, 915f, "tall phone"),
            Triple(465f, 1030f, "hi-res tall phone"),
            Triple(600f, 960f, "small tablet"),
            Triple(800f, 1280f, "tablet"),
            Triple(800f, 360f, "landscape"),
        )
        for ((w, h, label) in viewports) {
            val l = solveAquaGlassLayout(viewportWidthDp = w, viewportHeightDp = h, safeTopDp = 24f, safeBottomDp = 24f)
            val e = requireNotNull(l.geometryEvidence) { label }
            assertTrue("$label CTA optical (${l.ctaOpticalDp}) must stay <= 130dp", l.ctaOpticalDp <= 130f)
            assertTrue("$label heroPagerGap=${e.heroPagerGapDp}", e.heroPagerGapDp >= HERO_PAGER_MIN_GAP_DP - 0.5f)
            assertTrue("$label pagerCtaGap=${e.pagerCtaGapDp}", e.pagerCtaGapDp >= PAGER_CTA_MIN_GAP_DP - 0.5f)
            assertTrue("$label albumHeroGap=${e.albumHeroGapDp}", e.albumHeroGapDp >= ALBUM_HERO_MIN_GAP_DP - 0.5f)
            if (w >= 600f && h >= 960f) {
                assertEquals("$label tablet must stay single-screen FIXED", AquaGlassScrollPolicy.FIXED, l.policy)
            }
        }

        // Collapse behavior: missing metric row shrinks panel cleanly while preserving card bounds.
        val twoRow = AquaGlassCardGeometryPx.solve(237.6f, 318.5f, 2.75f, 1f, 52, 84)
        val oneRow = AquaGlassCardGeometryPx.solve(237.6f, 318.5f, 2.75f, 1f, 52, null)
        assertTrue("Collapsing metrics must free photo space above panel", oneRow.panelTop > twoRow.panelTop)
        assertEquals(twoRow.width, oneRow.width)
        assertEquals(twoRow.height, oneRow.height)
    }

    @Test
    fun `album header alignment, stat touch target, hero symmetry, and panel alpha fixes stay intact`() {
        val screen = File("src/main/java/com/yujian/ai/ui/home/aquaglass/AquaGlassHomeScreen.kt").readText()
        assertFalse(
            "全部 and chevron must not use decoupled albumRowTopDp + 1f offset",
            screen.contains("albumRowTopDp + 1f"),
        )
        assertTrue(
            "全部 and chevron must share one vertically centered Row",
            screen.contains("verticalAlignment = Alignment.CenterVertically") &&
                screen.contains("R.drawable.all_chevron_v12"),
        )
        assertFalse(
            "Stat touch target must not compute inverted negative height",
            screen.contains("STAT_NUMBER_BASELINE_PX - AquaGlassReference.STAT_LABEL_BASELINE_PX"),
        )

        val material = File("src/main/java/com/yujian/ai/ui/home/aquaglass/AquaGlassUnifiedMaterial.kt").readText()
        assertFalse(
            "Unified material shader must not double-premultiply c1.rgb",
            material.contains("mix(c1.rgb, glassBezel"),
        )
        assertTrue(
            "Unified material shader must mix unpremultiplied panelRgb with glassBezel",
            material.contains("mix(panelRgb, glassBezel"),
        )

        val hero = File("src/main/java/com/yujian/ai/ui/home/aquaglass/AquaGlassHeroCard.kt").readText()
        assertTrue(
            "Hero row 1 must clear the dual-harmonic wave crest",
            hero.contains("geometry.waveAmplitude / density.density"),
        )
        assertTrue(
            "Hero panel must use symmetric margins and center divider on w / 2f",
            hero.contains("val safeRight = w - safePad") && hero.contains("val columnSplit = w / 2f"),
        )
    }

    @Test
    fun `statistics labels and album header keep positive gaps across 1_0x, 1_5x, and 2_0x font scales`() {
        for (fontScale in listOf(1.0f, 1.5f, 2.0f)) {
            val metrics = AquaGlassTextMetrics(
                ctaLabelAscentDp = AquaGlassReference.CTA_LABEL_SP * 0.912f * fontScale,
                ctaLabelDescentDp = AquaGlassReference.CTA_LABEL_SP * 0.2645f * fontScale,
                statNumberAscentDp = AquaGlassReference.STAT_NUMBER_SP * 0.912f * fontScale,
                statNumberDescentDp = AquaGlassReference.STAT_NUMBER_SP * 0.2645f * fontScale,
                statLabelAscentDp = AquaGlassReference.STAT_LABEL_SP * 0.912f * fontScale,
                statLabelDescentDp = AquaGlassReference.STAT_LABEL_SP * 0.2645f * fontScale,
                albumTitleAscentDp = AquaGlassReference.ALBUM_TITLE_SP * 0.912f * fontScale,
                albumTitleDescentDp = AquaGlassReference.ALBUM_TITLE_SP * 0.2645f * fontScale,
                allEntryAscentDp = AquaGlassReference.ALBUM_ALL_SP * 0.912f * fontScale,
                allEntryDescentDp = AquaGlassReference.ALBUM_ALL_SP * 0.2645f * fontScale,
            )
            val layout = solveAquaGlassLayout(
                viewportWidthDp = 360f,
                viewportHeightDp = 800f,
                safeTopDp = 24f,
                safeBottomDp = 24f,
                fontScale = fontScale,
                textMetrics = metrics,
            )
            val statNumBottom = layout.statNumberBaselineYDp + metrics.statNumberDescentDp
            val statLblTop = layout.statLabelBaselineYDp - metrics.statLabelAscentDp
            val statLblBottom = layout.statLabelBaselineYDp + metrics.statLabelDescentDp
            assertTrue(
                "fontScale=$fontScale statLabel top ($statLblTop) must clear statNumber bottom ($statNumBottom)",
                statLblTop >= statNumBottom + 1.0f,
            )
            assertTrue(
                "fontScale=$fontScale albumRowTop (${layout.albumRowTopDp}) must clear statLabel bottom ($statLblBottom)",
                layout.albumRowTopDp >= statLblBottom + 8.0f,
            )
            val statVisualCenter = (layout.statNumberBaselineYDp - metrics.statNumberAscentDp + statLblBottom) / 2f
            val dividerCenter = (layout.statDividerTopDp + layout.statDividerBottomDp) / 2f
            assertEquals("fontScale=$fontScale divider must be vertically centered", statVisualCenter, dividerCenter, 0.5f)
        }
    }
}


