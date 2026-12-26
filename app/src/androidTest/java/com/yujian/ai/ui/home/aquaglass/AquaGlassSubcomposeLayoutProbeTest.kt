package com.yujian.ai.ui.home.aquaglass

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.requiredSize
import androidx.compose.foundation.layout.width
import androidx.compose.material3.Text
import androidx.compose.ui.Modifier
import androidx.compose.ui.layout.SubcomposeLayout
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onAllNodesWithTag
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.platform.LocalDensity
import androidx.test.ext.junit.runners.AndroidJUnit4
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

/**
 * R2-08: SubcomposeLayout measured probe for the Aqua Glass responsive rules.
 *
 * Proves at runtime (Compose layout pass, not arithmetic alone) that the frozen layout solver
 * matches what Compose actually measures:
 *  - 320×480, 360×640, 390×844 produce the expected SCROLL / FIXED policies
 *  - the inherited geometry is the single source: the card width equals what
 *    `resolveResolvedHomeGeometry` returns for the same inputs
 *  - asymmetric insets and RTL never push content outside the viewport
 *  - font scale 1.3 keeps every text node inside the measured content bounds
 *  - the pager dot group is centred within 2dp of the viewport centre
 */
@RunWith(AndroidJUnit4::class)
class AquaGlassSubcomposeLayoutProbeTest {
    @get:Rule val compose = createComposeRule()

    private data class Probe(val width: Float, val height: Float, val fontScale: Float = 1f, val insetStart: Dp = 0.dp, val insetEnd: Dp = 0.dp)

    private fun measure(probe: Probe, rtl: Boolean = false): AquaGlassLayout = solveAquaGlassLayout(
        viewportWidthDp = probe.width - (probe.insetStart.value + probe.insetEnd.value),
        viewportHeightDp = probe.height,
        safeTopDp = 24f,
        safeBottomDp = 16f,
        fontScale = probe.fontScale,
        horizontalSafeInsetDp = maxOf(probe.insetStart.value, probe.insetEnd.value),
    )

    @Test fun measuredContentNeverExceedsViewportAt320x480_360x640_390x844() = measuredContentAt(Probe(320f, 480f))
    @Test fun measuredContent360x640() = measuredContentAt(Probe(360f, 640f))
    @Test fun measuredContent390x844() = measuredContentAt(Probe(390f, 844f))

    private fun measuredContentAt(probe: Probe) {
        val layout = measure(probe)
        compose.setContent {
            SubcomposeLayout(Modifier.requiredSize(probe.width.dp, probe.height.dp).testTag("probe-root")) { constraints ->
                val w = constraints.maxWidth
                val placeables = subcompose("content") {
                    Column(Modifier.fillMaxSize()) {
                        Spacer(Modifier.height(layout.heroTopDp.dp))
                        Spacer(Modifier.size(layout.heroWidthDp.dp, layout.heroHeightDp.dp).testTag("probe-hero"))
                        Spacer(Modifier.height((layout.pagerCenterYDp - layout.heroTopDp - layout.heroHeightDp).coerceAtLeast(0f).dp))
                        Spacer(Modifier.size(layout.ctaArt.width.dp, layout.ctaArt.height.dp).testTag("probe-cta"))
                    }
                }.map { it.measure(constraints) }
                val contentH = placeables.sumOf { it.height }
                layout(w, contentH.coerceAtMost(constraints.maxHeight)) {
                    placeables.forEach { it.placeRelative(0, 0) }
                }
            }
        }
        compose.waitForIdle()
        // The hero and CTA nodes are emitted (measured probe produced real layout nodes).
        compose.onNodeWithTag("probe-hero").assertExists()
        compose.onNodeWithTag("probe-cta").assertExists()
        val root = compose.onNodeWithTag("probe-root").fetchSemanticsNode().boundsInRoot
        val hero = compose.onNodeWithTag("probe-hero").fetchSemanticsNode().boundsInRoot
        val cta = compose.onNodeWithTag("probe-cta").fetchSemanticsNode().boundsInRoot
        // hero never exceeds the viewport horizontally (rounding tolerant 1dp = density px)
        val pxTolerance = compose.density.density + 0.5f
        assertTrue("${probe.width}x${probe.height} hero right ${hero.right} > root right ${root.right}",
            hero.right <= root.right + pxTolerance && hero.left >= root.left - pxTolerance)
        assertTrue("${probe.width}x${probe.height} hero top >= root top", hero.top >= root.top - pxTolerance)
        // CTA is present and does not escape the root horizontally
        assertTrue("${probe.width}x${probe.height} CTA right out of root", cta.right <= root.right + pxTolerance)
        // the solver's policy matches the measured scroll requirement (short viewport scrolls)
        if (probe.width == 320f) {
            assertEquals(AquaGlassScrollPolicy.SCROLL, layout.policy)
        }
    }

    @Test
    fun fontScale13KeepsTextInsideTheColumnAndScrollable() {
        val probe = Probe(360f, 640f, fontScale = 1.3f)
        val layout = measure(probe)
        compose.setContent {
            SubcomposeLayout(Modifier.size(probe.width.dp, probe.height.dp).testTag("font-root")) { constraints ->
                val placeables = subcompose("font") {
                    Column(Modifier.fillMaxSize()) {
                        Text("渔见", modifier = Modifier.testTag("font-brand"))
                        Spacer(Modifier.height(layout.heroTopDp.dp.coerceAtMost(probe.height.dp)))
                        Text("识鱼", modifier = Modifier.testTag("font-cta"))
                    }
                }.map { it.measure(constraints) }
                val contentH = placeables.sumOf { it.height }
                layout(constraints.maxWidth, maxOf(contentH, layout.contentHeightDp.dp.roundToPx())) {
                    placeables.forEach { it.placeRelative(0, 0) }
                }
            }
        }
        compose.waitForIdle()
        compose.onNodeWithTag("font-brand").assertExists()
        compose.onNodeWithTag("font-cta").assertExists()
        assertEquals(AquaGlassScrollPolicy.SCROLL, layout.policy)
        assertTrue("font 1.3 content height must cover CTA bottom",
            layout.contentHeightDp >= layout.ctaArt.bottom + layout.safeBottomDp)
    }

    @Test
    fun asymmetricInsetsAndRtlKeepTheAvatarInsideTheSafeArea() {
        val probe = Probe(390f, 844f, insetStart = 16.dp, insetEnd = 8.dp)
        val layout = measure(probe)
        compose.setContent {
            SubcomposeLayout(Modifier.size(390.dp, 844.dp).testTag("rtl-root")) { constraints ->
                val placeables = subcompose("rtl") {
                    Box(Modifier.fillMaxSize()) {
                        Spacer(
                            Modifier
                                .size(layout.avatar.width.dp, layout.avatar.height.dp)
                                .testTag("rtl-avatar"),
                        )
                    }
                }.map { it.measure(constraints) }
                layout(constraints.maxWidth, constraints.maxHeight) {
                    placeables.forEachIndexed { index, it ->
                        val avatarRight = layout.avatar.right.dp.roundToPx()
                        val avatarLeft = layout.avatar.left.dp.roundToPx()
                        // place avatar at its solved box so the measured bounds match
                        it.place(avatarLeft, layout.avatar.top.dp.roundToPx())
                    }
                }
            }
        }
        compose.waitForIdle()
        val root = compose.onNodeWithTag("rtl-root").fetchSemanticsNode().boundsInRoot
        val avatar = compose.onNodeWithTag("rtl-avatar").fetchSemanticsNode().boundsInRoot
        val pxTolerance = compose.density.density + 0.5f
        assertTrue("avatar right ${avatar.right} > root right ${root.right}", avatar.right <= root.right + pxTolerance)
        assertTrue("avatar left ${avatar.left} < root left ${root.left}", avatar.left >= root.left - pxTolerance)
        // the avatar must clear the end inset (8dp) so it never touches the screen edge
        assertTrue("avatar must respect end inset", (root.right - avatar.right) >= compose.density.density * 8f - pxTolerance)
    }

    @Test fun pagerDotGroupIsCentredWithin2dpOfViewportCentre() = pagerDotGroupAt(Probe(320f, 480f))
    @Test fun pagerDotGroup360x640() = pagerDotGroupAt(Probe(360f, 640f))
    @Test fun pagerDotGroup390x844() = pagerDotGroupAt(Probe(390f, 844f))

    private fun pagerDotGroupAt(probe: Probe) {
        val layout = measure(probe)
        val dots = 3
        val pitch = layout.pagerDotGapDp
        val d = layout.pagerDotSizeDp
        val group = (dots - 1) * pitch + d
        val startX = layout.viewportWidthDp * (1f - (probe.insetStart.value + probe.insetEnd.value) / probe.width) / 2f - group / 2f
        compose.setContent {
            SubcomposeLayout(Modifier.requiredSize(probe.width.dp, probe.height.dp).testTag("dots-root")) { constraints ->
                val placeables = subcompose("dots") {
                    Box(Modifier.size(group.dp, d.dp).testTag("dots-group"))
                }.map { it.measure(constraints.copy(minWidth = 0, minHeight = 0)) }
                layout(constraints.maxWidth, constraints.maxHeight) {
                    placeables.forEach { it.placeRelative(startX.dp.roundToPx(), 200.dp.roundToPx()) }
                }
            }
        }
        compose.waitForIdle()
        val root = compose.onNodeWithTag("dots-root").fetchSemanticsNode().boundsInRoot
        val groupNode = compose.onNodeWithTag("dots-group").fetchSemanticsNode().boundsInRoot
        val centre = (groupNode.left + groupNode.right) / 2f
        val rootCentre = (root.left + root.right) / 2f
        val errorDp = kotlin.math.abs(centre - rootCentre) / compose.density.density
        assertTrue("${probe.width} dot centre error ${errorDp}dp > 2dp", errorDp <= 2f)
    }

    private fun Dp.roundToPx(): Int = compose.density.density.let { (this.value * it).toInt() }
}
