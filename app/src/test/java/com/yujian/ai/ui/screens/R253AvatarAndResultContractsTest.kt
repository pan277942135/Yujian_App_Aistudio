package com.yujian.ai.ui.screens

import java.io.File
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/** R25.3-01/03/04 source-level ownership and interaction contracts for the JVM unit suite. */
class R253AvatarAndResultContractsTest {
    private fun source(moduleRelativePath: String): String {
        val direct = File("../$moduleRelativePath")
        return (if (direct.exists()) direct else File(moduleRelativePath)).readText()
    }

    private val accountScreens by lazy {
        File("src/main/java/com/yujian/ai/ui/screens/AccountPrivacyScreens.kt").readText()
    }
    private val cropScreen by lazy {
        File("src/main/java/com/yujian/ai/ui/screens/AvatarCropScreen.kt").readText()
    }
    private val resultSurface by lazy {
        source("recognition-ui/src/main/java/com/yujian/ai/ui/recognition/v3/ResultSurface.kt")
    }
    private val resultHero by lazy {
        source("recognition-result-components/src/main/java/com/yujian/ai/ui/screens/RecognitionResultHeroABFlip.kt")
    }

    @Test
    fun avatarPreviewAndCropScreenNeverRecycleComposeOwnedBitmaps() {
        assertFalse(accountScreens.contains("DisposableEffect(bitmap)"))
        assertFalse(accountScreens.contains("bitmap?.recycle()"))
        assertFalse(accountScreens.contains("cropBitmap?.recycle()"))
        assertTrue(accountScreens.contains("cropBitmap = null"))
    }

    @Test
    fun avatarCropOwnershipOnlyRecyclesFreshlyCreatedTemporaryBitmaps() {
        assertTrue(cropScreen.contains("if (normalized !== decoded) decoded.recycle()"))
        assertTrue(cropScreen.contains(".filter { it !== source }"))
        assertTrue(cropScreen.contains("if (!bitmap.isRecycled) bitmap.recycle()"))
        assertFalse(cropScreen.contains("output.recycle()"))
    }

    @Test
    fun resultHasNoFishRealmToggleAndUsesFullTextFieldValueEditingState() {
        assertFalse(resultSurface.contains("看鱼境"))
        assertFalse(resultSurface.contains("看原图"))
        assertTrue(resultSurface.contains("TextFieldValue.Saver"))
        assertTrue(resultSurface.contains("TextFieldValue(value)"))
        assertFalse(resultHero.contains("onFlip"))
        assertFalse(resultHero.contains("看鱼境"))
        assertFalse(resultHero.contains("看原图"))
        assertTrue(resultHero.contains("onTapOriginal"))
    }
}