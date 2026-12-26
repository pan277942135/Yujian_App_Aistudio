package com.yujian.ai

import android.graphics.Bitmap
import android.graphics.Canvas
import android.view.View
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.requiredSize
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.scale
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.dp
import androidx.test.platform.app.InstrumentationRegistry
import com.yujian.ai.ui.recognition.v3.PageMatte
import com.yujian.ai.ui.recognition.v3.pageMatte
import java.io.File
import kotlin.math.abs
import kotlin.math.cos
import org.junit.Assume.assumeTrue
import org.junit.Rule
import org.junit.Test

/** Opt-in component probe. Uses the shipping modifier on a synthetic P=0 turn.
 * Only the test renderer injects faults. The oracle runs outside the app. */
class JointPageMatteProbeTest {
    @get:Rule val rule = createComposeRule()

    @Test fun sampleFallbackTurn() {
        val id = InstrumentationRegistry.getArguments().getString("matteRun")
        assumeTrue(PageMatte.enabled && id?.matches(Regex("[A-Za-z0-9_]{1,32}")) == true)
        val root = File(InstrumentationRegistry.getInstrumentation().targetContext.cacheDir, "matte_$id")
        check(root.mkdir())
        lateinit var view: View
        var ink = Color.Black
        var phase = 0f
        var fault = 0
        rule.setContent {
            view = LocalView.current
            CompositionLocalProvider(LocalDensity provides Density(1f)) {
                Box(Modifier.fillMaxSize()) {
                    Box(Modifier.requiredSize(360.dp, 340.dp)
                        .drawWithContent {
                            when (fault) {
                                2 -> drawRect(ink) // B bypasses feather
                                3 -> scale(1f, 1.12f) { this@drawWithContent.drawContent() } // moving mask
                                else -> {
                                    drawContent()
                                    if (fault == 1) drawRect(ink, Offset(5f, 330f), Size(2f, 14f))
                                    if (fault == 4) drawRect(ink, Offset(0f, 348f), Size(360f, 3f))
                                }
                            }
                        }
                        .pageMatte(null, 360f, 810f, { null }, { 620f * phase })
                        .drawBehind {
                            drawRect(ink)
                            scale(abs(cos(Math.PI * phase)).toFloat(), 1f) { drawRect(ink) }
                        })
                }
            }
        }
        val bitmap = Bitmap.createBitmap(360, 380, Bitmap.Config.ARGB_8888)
        for (dir in listOf("AB", "BA")) for (step in 0..40) {
            val cases = if (dir == "AB" && step == 30) listOf(1, 2, 3, 4, 0) else listOf(0)
            for (mode in cases) for (input in 0..1) {
                rule.runOnIdle {
                    fault = mode
                    phase = (if (dir == "AB") step else 40-step) / 40f
                    ink = if (input == 0) Color.Black else Color.White
                    bitmap.eraseColor(0)
                    view.draw(Canvas(bitmap))
                }
                File(root, "${dir}_${step}_${input}_$mode.png").outputStream().use {
                    check(bitmap.compress(Bitmap.CompressFormat.PNG, 100, it))
                }
            }
        }
        bitmap.recycle()
    }
}
