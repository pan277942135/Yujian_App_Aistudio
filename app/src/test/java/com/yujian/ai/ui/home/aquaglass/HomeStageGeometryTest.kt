package com.yujian.ai.ui.home.aquaglass

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class HomeStageGeometryTest {
    @Test fun aTallStatusBarOnlyMovesTheHeader() {
        for (inset in listOf(0f, 32f, 65f, 68f)) {
            val layout = solveAquaGlassLayout(366f, 810f, inset, 24f).homeComposition(1f)
            with(layout) {
                assertTrue(brandWordmark.top >= inset && avatar.top >= inset)
                assertTrue(brandStroke.bottom < statDividerTopDp)
                assertEquals(218f, heroTopDp, .001f)
                assertEquals(270f, heroWidthDp, .001f)
                assertEquals(398f, heroHeightDp, .001f)
                assertEquals(183f, ctaArt.centerX, .001f)
                assertEquals(707f, ctaArt.centerY, .001f)
                assertEquals(86f, ctaArt.width, .001f)
                assertTrue(ctaTouchDp >= ctaArt.width)
                assertTrue(ctaLabelBaselineYDp < viewportHeightDp - safeBottomDp)
            }
        }
    }

    @Test fun compactAndLargeTextKeepAdaptiveLayout() {
        for ((height, font) in listOf(552f to 1f, 810f to 1.4f)) {
            val adaptive = solveAquaGlassLayout(366f, height, 65f, 24f, font)
            assertEquals(adaptive.heroTopDp, adaptive.homeComposition(font).heroTopDp, .001f)
        }
    }
}
