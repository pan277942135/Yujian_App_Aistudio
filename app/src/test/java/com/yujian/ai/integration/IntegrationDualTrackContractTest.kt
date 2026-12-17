package com.yujian.ai.integration

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Dual-track integration regression (MagicTouch V1.5 × KF00 Aqua Glass V2.2 R2).
 *
 * Verifies the integration-only contracts that neither branch could prove alone:
 *  - unified initialization order (model readiness -> recognition prewarm -> waterworld preload)
 *  - unified low-memory release chain (lake glass -> aqua glass -> MagicTouch runtime)
 *  - unified GPU / Bitmap lifecycle ownership (Orb optical effect closed on dispose; AquaGlass
 *    frozen store released on low memory; card layer cache cleared)
 *  - both tracks' production entry points still wired on the same APK
 */
class IntegrationDualTrackContractTest {

    private fun applicationSource() = java.io.File(
        "src/main/java/com/yujian/ai/YujianApplication.kt",
    ).readText()

    @Test fun unifiedInitOrder_ModelThenRecognitionThenWaterWorldPreloader() {
        val source = applicationSource()
        val idxModel = source.indexOf("magicTouchRuntimeManager.startPreload()")
        val idxRecognition = source.indexOf("recognitionPipeline.startPrewarm(")
        val idxWaterWorld = source.indexOf("WaterWorldProductionPreloader.startPreload(")
        assertTrue("MagicTouch model preload must be started in onCreate", idxModel > 0)
        assertTrue("recognition prewarm must follow model readiness", idxRecognition > idxModel)
        // MagicTouch 9982354: Water World Orb/Glyph CPU preload runs in onCreate on its own
        // process-owned single-flight slot (ProcessPreloadSlot), independent of model readiness.
        assertTrue("WaterWorld preload must be started in onCreate", idxWaterWorld > 0)
        assertTrue("WaterWorld preload is staged in onCreate, not inside the warm-up coroutine", idxWaterWorld < idxRecognition)
        // Model preload happens outside the coroutine (immediate); the rest waits on readiness.
        assertTrue(source.contains("snapshot.readiness in setOf("))
        assertTrue(source.contains("FishRecognitionPipeline.PrewarmState.WARM_READY"))
    }

    @Test fun unifiedLowMemoryReleaseChain_AllOwnersReleasedInOrder() {
        val source = applicationSource()
        val idxLake = source.indexOf("releaseLakeGlassAssetCache()")
        val idxAqua = source.indexOf("AquaGlassFrozenStore.releaseForLowMemory()")
        val idxMt = source.indexOf("magicTouchRuntimeManager.releaseBestEffort()")
        assertTrue("lake glass release present", idxLake > 0)
        assertTrue("aqua glass release present", idxAqua > idxLake)
        assertTrue("MagicTouch runtime release present", idxMt > idxAqua)
        assertTrue(source.contains("TRIM_MEMORY_UI_HIDDEN"))
        assertTrue(source.contains("TRIM_MEMORY_COMPLETE"))
        assertTrue(source.contains("recognitionPipeline.releaseForMemoryPressure()"))
    }

    @Test fun bothTracksKeepTheirProductionEntryPointsOnTheSameApk() {
        val home = java.io.File("src/main/java/com/yujian/ai/ui/screens/HomeScreen.kt").readText()
        assertTrue("KF00 AquaGlassHomeContent must be the home entry", home.contains("AquaGlassHomeContent("))
        assertFalse("legacy GeminiNormalHomeContent must not be called", home.contains("GeminiNormalHomeContent("))
        val app = java.io.File("src/main/java/com/yujian/ai/YujianApp.kt").readText()
        assertTrue("MagicTouch recognition path must stay wired", app.contains("magicTouchRuntimeManager"))
        val manifest = java.io.File("src/main/AndroidManifest.xml").readText()
        assertTrue("API24 mediapipe override preserved", manifest.contains("uses-sdk tools:overrideLibrary"))
        assertFalse("no merge conflict markers", manifest.contains("<<<<<<<"))
    }

    @Test fun gpuAndBitmapLifecycleOwnersAreUnified() {
        val app = java.io.File("src/main/java/com/yujian/ai/YujianApp.kt").readText()
        val recognition = java.io.File(
            "../recognition-ui/src/main/java/com/yujian/ai/ui/screens/RecognizingScreen.kt",
        ).readText()
        val host = java.io.File(
            "../waterlight-renderer/src/main/java/com/example/waterworld/host/WaterWorldProductionOrb.kt",
        ).readText()
        val captureButton = java.io.File(
            "../recognition-ui/src/main/java/com/yujian/ai/ui/designsystem/components/YuJianCaptureButton.kt",
        ).readText()
        assertTrue("the app root owns the sole production visual surface", app.contains("WaterWorldProductionOrb("))
        assertTrue("recognition prepares the Tab3 host state", recognition.contains("WaterWorldProductionOrbHostState"))
        assertFalse("the old recognition Orb fallback is removed", recognition.contains("AIOrbCore("))
        assertFalse("the old Processing adapter is removed", recognition.contains("ProcessingWaterOrb"))
        val releaseOnDispose = Regex("onDispose\\s*\\{([^}]*)\\}", RegexOption.DOT_MATCHES_ALL)
            .findAll(host)
            .any { it.groupValues[1].contains("view.release()") }
        assertTrue("the Tab3 host releases GL resources on disposal", releaseOnDispose)
        assertFalse("the capture artwork is owned by the capture button", captureButton.contains("AIOrbCore"))
        assertTrue(captureButton.contains("val HOME_IDLE: Int get() = R.drawable.ai_orb_camera_activated_v1"))
        val assets = java.io.File(
            "src/main/java/com/yujian/ai/ui/home/aquaglass/AquaGlassAssets.kt",
        ).readText()
        assertTrue("AquaGlass low-memory release clears card cache + releases", assets.contains("AquaGlassCardLayerCache.clear()"))
        assertTrue("AquaGlass low-memory release drops its process reference", assets.contains("fun releaseForLowMemory()"))
        assertFalse("maps still held by Compose must not be recycled", assets.contains(".recycle()"))
        val cache = java.io.File(
            "src/main/java/com/yujian/ai/ui/home/aquaglass/AquaGlassCardLayerCache.kt",
        ).readText()
        assertFalse("cache eviction must not recycle a snapshot held by Compose", cache.contains("c1.recycle()"))
    }
}
