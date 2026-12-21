package com.example.waterworld.host

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

class ProductionOrbOwnershipSourceTest {
    private val repositoryRoot: File by lazy {
        var directory = File(System.getProperty("user.dir")).canonicalFile
        while (directory.parentFile != null &&
            !File(directory, "settings.gradle.kts").isFile &&
            !File(directory, "settings.gradle").isFile
        ) {
            directory = directory.parentFile
        }
        check(File(directory, "settings.gradle.kts").isFile || File(directory, "settings.gradle").isFile) {
            "Could not locate the repository root from ${System.getProperty("user.dir")}"
        }
        directory
    }

    private fun source(path: String): String = File(repositoryRoot, path).readText()

    @Test
    fun recognitionRoutesDirectlyThroughFishScan() {
        val app = source("app/src/main/java/com/yujian/ai/YujianApp.kt")
        val recognition = source("recognition-ui/src/main/java/com/yujian/ai/ui/screens/RecognizingScreen.kt")
        val entry = recognition.substringAfter("fun RecognizingScreen(")
            .substringBefore("/** Presentation-only shell")
        assertFalse(app.contains("WaterWorldProductionOrb("))
        assertTrue(entry.contains("FishScanRevealScene("))
        assertFalse(entry.contains("RecognitionProcessingScene("))
        assertFalse(entry.contains("RecognitionV3Flags"))
    }

    @Test
    fun resultPhotoContinuationCannotRestoreAnOrbOrGenericGlyphDissolve() {
        val overlay = source(
            "recognition-ui/src/main/java/com/yujian/ai/ui/recognition/reveal/RecognitionResultPhotoEnergyOverlay.kt",
        )
        val resultComponents = source(
            "recognition-result-components/src/main/java/com/yujian/ai/ui/screens/RecognitionResultComponents.kt",
        )

        assertTrue(resultComponents.contains("RecognitionResultPhotoEnergyOverlay("))
        assertFalse(resultComponents.contains("RecognitionRevealOpticalOverlay"))
        assertFalse(overlay.contains("AIOrbCore"))
        assertFalse(overlay.contains("AIOrbVisualState"))
        assertFalse(overlay.contains("orbToGlyph"))
        assertFalse(overlay.contains("ORB_TO_NAME"))
        assertTrue(overlay.contains("onOrbReturnRenderComplete"))
        assertTrue(overlay.contains("onResidueRenderComplete"))
    }

    @Test
    fun oneProductionSceneOwnsTheThirteenRecognitionStages() {
        val source = source("recognition-runtime/src/main/java/com/yujian/ai/ui/waterlight/core/RecognitionSceneFrame.kt")
        val block = source.substringAfter("enum class RecognitionSceneStage").substringBefore("\n}\n")
        val stages = Regex("^\\s{4}([A-Z][A-Z0-9_]*)\\(", RegexOption.MULTILINE)
            .findAll(block).map { it.groupValues[1] }.toList()

        assertEquals(
            listOf(
                "PHOTO_STABLE", "ORB_WAKE", "ORB_RELEASE", "PERIMETER_ARRIVAL", "PATH_TO_FISH",
                "CONTOUR_A", "CONTOUR_B", "CONTOUR_C", "FISH_GOLD_PEAK", "ORB_RETURN",
                "ORB_TO_NAME", "SPECIES_NAME_REVEAL", "RESIDUE_SETTLE",
            ),
            stages,
        )
    }

    @Test
    fun captureArtworkRemainsOwnedByTheBusinessCaptureControl() {
        val button = source("recognition-ui/src/main/java/com/yujian/ai/ui/designsystem/components/YuJianCaptureButton.kt")
        val home = source("app/src/main/java/com/yujian/ai/ui/home/HomeCameraButton.kt")
        assertTrue(button.contains("val HOME_IDLE: Int get() = R.drawable.ai_orb_camera_activated_v1"))
        assertTrue(home.contains("frozenVisualResource = YuJianCaptureButtonAssets.HOME_IDLE"))
        assertFalse(button.contains("AIOrbCore"))
    }
}
