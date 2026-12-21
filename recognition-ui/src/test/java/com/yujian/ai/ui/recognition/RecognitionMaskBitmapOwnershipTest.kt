package com.yujian.ai.ui.recognition

import java.io.File
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class RecognitionMaskBitmapOwnershipTest {
    @Test
    fun publishedFishScanBitmapsRemainValidWhileComposeDraws() {
        val assets = sourceFile("recognition-ui/src/main/java/com/yujian/ai/ui/recognition/v3/FishScanRenderAssets.kt").readText()
        val scene = sourceFile("recognition-ui/src/main/java/com/yujian/ai/ui/recognition/v3/FishScanRevealScene.kt").readText()
        val overlay = sourceFile("recognition-ui/src/main/java/com/yujian/ai/ui/recognition/v3/FishScanRevealOverlay.kt").readText()
        val handoff = sourceFile("recognition-ui/src/main/java/com/yujian/ai/ui/recognition/v3/FishScanResultHandoff.kt").readText()

        assertTrue(assets.contains("fishCutout = cutout.asImageBitmap()"))
        assertTrue(assets.contains("softBackground = soft.asImageBitmap()"))
        assertTrue(assets.contains("flatBackground = flat.asImageBitmap()"))
        assertFalse("Published cutout must outlive the producer", assets.contains("cutout.recycle()"))
        assertFalse("Published background must outlive the producer", assets.contains("soft.recycle()") || assets.contains("flat.recycle()"))
        assertTrue(scene.contains("photo = remember(selected.bitmap) { selected.bitmap.asImageBitmap() }"))
        assertTrue(scene.contains("FishScanResultHandoff.publish("))
        assertTrue(scene.contains("maskBytes?.fill(0)"))
        assertFalse("Drawing and handoff borrow published pixels", overlay.contains(".recycle()") || handoff.contains(".recycle()"))
    }

    private fun sourceFile(vararg relativePaths: String): File {
        var directory: File? = File(".").canonicalFile
        while (directory != null) {
            relativePaths.forEach { relativePath ->
                val candidate = File(directory, relativePath)
                if (candidate.isFile) return candidate
            }
            directory = directory.parentFile
        }
        error("Could not locate source file: ${relativePaths.joinToString()}")
    }
}
