package com.yujian.ai.ui.designsystem

import org.junit.Assert.assertEquals
import org.junit.Test

class Kf00Kf01FrozenGlobalBackgroundTest {
    @Test
    fun requiredViewportsUseTheNearestRegisteredFrozenAspectVariant() {
        val cases = listOf(
            Triple(320f, 568f, Kf00Kf01BackgroundVariant.NINE_BY_SIXTEEN),
            Triple(360f, 640f, Kf00Kf01BackgroundVariant.NINE_BY_SIXTEEN),
            Triple(360f, 720f, Kf00Kf01BackgroundVariant.NINE_BY_EIGHTEEN),
            Triple(400f, 867f, Kf00Kf01BackgroundVariant.NINE_BY_NINETEEN_HALF),
            Triple(360f, 800f, Kf00Kf01BackgroundVariant.NINE_BY_TWENTY),
            Triple(393f, 873f, Kf00Kf01BackgroundVariant.NINE_BY_TWENTY),
            Triple(412f, 915f, Kf00Kf01BackgroundVariant.NINE_BY_TWENTY),
            Triple(480f, 960f, Kf00Kf01BackgroundVariant.NINE_BY_EIGHTEEN),
            Triple(420f, 980f, Kf00Kf01BackgroundVariant.NINE_BY_TWENTY_ONE),
            Triple(600f, 960f, Kf00Kf01BackgroundVariant.NINE_BY_SIXTEEN),
        )

        cases.forEach { (width, height, expected) ->
            assertEquals(
                "${width.toInt()}x${height.toInt()}dp",
                expected,
                resolveKf00Kf01BackgroundVariant(width, height),
            )
        }
    }
}
