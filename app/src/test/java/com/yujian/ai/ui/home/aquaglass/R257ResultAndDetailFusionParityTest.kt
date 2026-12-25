package com.yujian.ai.ui.home.aquaglass

import java.io.File
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * R25.7 source & wiring parity gate:
 * - Result A (`RecognitionResultHeroABFlip`) and ALL 4 Detail A paths (`FishRecordHeroCard`:
 *   original Canvas + RemoteImage in both layered and fallback modes) share `HeroEdgeBlendBand` +
 *   `HeroSubjectProtection` + `heroBottomEdgeBlend`.
 * - Release builds without `RealmMaster` still carry real MagicTouch contour paths (`visualSnapshot.pathBytes`,
 *   `trustedContourGeometry`, `verification.pathBytes`).
 * - Both Result and Detail stay strictly static (`enableForegroundWaterMembrane = false`, `BgContentSurface`,
 *   no `WaterTextureFlow`), and Detail FullScreenOriginalPhotoViewer stays un-blended.
 */
class R257ResultAndDetailFusionParityTest {

    private fun readRepoFile(path: String): String {
        val candidates = listOf(File(path), File("..", path))
        val target = candidates.firstOrNull { it.isFile }
            ?: error("Missing file: $path (cwd=${File(".").absolutePath})")
        return target.readText()
    }

    @Test
    fun resultA_and_detailA_unifyStaticFusionPipelineAndCoverAllRenderPaths() {
        val resultHero = readRepoFile("recognition-result-components/src/main/java/com/yujian/ai/ui/screens/RecognitionResultHeroABFlip.kt")
        val resultScreen = readRepoFile("recognition-result-ui/src/main/java/com/yujian/ai/ui/screens/RecognitionResultScreen.kt")
        val detailHero = readRepoFile("app/src/main/java/com/yujian/ai/ui/recorddetail/FishRecordHeroCard.kt")
        val detailScreen = readRepoFile("app/src/main/java/com/yujian/ai/ui/recorddetail/FishRecordDetailScreen.kt")
        val blendFile = readRepoFile("recognition-ui/src/main/java/com/yujian/ai/ui/recognition/v3/HeroBottomEdgeBlend.kt")

        // 1. HeroBottomEdgeBlend must NOT compress horizontal band via subjectBottomNorm.
        assertFalse(blendFile.contains("subjectBottomNorm"))
        assertTrue(blendFile.contains("WaterTextureAnchor.RAISED_FEATHER_START"))
        assertTrue(blendFile.contains("WaterTextureAnchor.RAISED_SEAM_ROW"))
        assertTrue(blendFile.contains("WaterTextureAnchor.SAFE_FALLBACK_FEATHER_FRACTION"))
        assertTrue(blendFile.contains("HeroSubjectProtection.MasterMaskBitmap"))
        assertTrue(blendFile.contains("HeroSubjectProtection.ContourMaskPath"))
        assertTrue(blendFile.contains("HeroSubjectProtection.TrustedBBoxes"))
        assertTrue(blendFile.contains("fun Modifier.heroBottomEdgeBlend("))

        // 2. Result A passes real viewport & contour geometry (works in Release when master == null).
        assertTrue(resultHero.contains("HeroSubjectProtection.resolve("))
        assertTrue(resultHero.contains("handoff?.visualSnapshot?.pathBytes"))
        assertTrue(resultHero.contains("contour = trustedContour"))
        assertTrue(resultHero.contains("viewportWidthPx = viewportWidthPx"))
        assertTrue(resultHero.contains("viewportHeightPx = viewportHeightPx"))
        assertTrue(resultScreen.contains("viewportWidthPx = rootViewportRect?.width"))
        assertTrue(resultScreen.contains("trustedContour = subjectResult.trustedContourGeometry"))
        assertTrue(resultScreen.contains("enableForegroundWaterMembrane = false"))

        // 3. Detail A covers ALL 4 paths (2 Canvas original paths + 2 RemoteImage archived/network paths).
        assertTrue(detailHero.contains("resolveDetailFusionInputs("))
        assertEqualsCount(2, detailHero, "HeroEdgeBlendBand.drawWithBottomFade(")
        assertEqualsCount(2, detailHero, ".heroBottomEdgeBlend(")
        assertTrue(detailHero.contains("!renderSimpleBside && !heroFlipRunning && !showBside"))
        assertTrue(detailScreen.contains("enableForegroundWaterMembrane = false"))
        assertTrue(detailScreen.contains("viewportWidthPx = detailRootRect?.width ?: rootW"))
        assertTrue(detailScreen.contains("FullScreenOriginalPhotoViewer("))

        // 4. FullScreenOriginalPhotoViewer in Detail stays completely un-blended.
        val viewerBlock = detailScreen.substringAfter("FullScreenOriginalPhotoViewer(")
        assertFalse(viewerBlock.contains("heroBottomEdgeBlend"))
        assertFalse(viewerBlock.contains("HeroEdgeBlendBand"))
    }

    private fun assertEqualsCount(expected: Int, text: String, needle: String) {
        var idx = 0
        var count = 0
        while (true) {
            val found = text.indexOf(needle, idx)
            if (found < 0) break
            count++
            idx = found + needle.length
        }
        org.junit.Assert.assertEquals("Expected $expected occurrences of `$needle`", expected, count)
    }
}
