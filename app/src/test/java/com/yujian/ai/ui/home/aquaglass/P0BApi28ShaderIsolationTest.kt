package com.yujian.ai.ui.home.aquaglass

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

class P0BApi28ShaderIsolationTest {
    @Test
    fun api24LoadableFilesDoNotReferenceRuntimeShaderDirectly() {
        val checkedFiles = listOf(
            "src/main/java/com/yujian/ai/ui/home/aquaglass/AquaGlassUnifiedMaterial.kt",
            "src/main/java/com/yujian/ai/ui/home/aquaglass/FishFilmShader.kt",
            "src/main/java/com/yujian/ai/ui/home/aquaglass/AquaBackgroundDiagnostics.kt",
        )
        for (path in checkedFiles) {
            val content = File(path).readText()
            assertFalse(
                "$path must not import android.graphics.RuntimeShader directly",
                content.contains("import android.graphics.RuntimeShader"),
            )
            assertFalse(
                "$path must not instantiate RuntimeShader outside an isolated @RequiresApi(33) class",
                content.contains("RuntimeShader("),
            )
            assertFalse(
                "$path must not expose RuntimeShader in method signatures",
                Regex(":\\s*RuntimeShader\\??").containsMatchIn(content),
            )
        }
    }

    @Test
    fun isolatedApi33HelpersExistAndAreAnnotated() {
        val helpers = listOf(
            "src/main/java/com/yujian/ai/ui/home/aquaglass/AquaGlassUnifiedMaterialShader33.kt",
            "src/main/java/com/yujian/ai/ui/home/aquaglass/FishFilmShader33.kt",
            "src/main/java/com/yujian/ai/ui/home/aquaglass/AquaDiagnosticShader33.kt",
        )
        for (path in helpers) {
            val content = File(path).readText()
            assertTrue(
                "$path must be annotated @RequiresApi",
                content.contains("@RequiresApi("),
            )
        }
    }
}
