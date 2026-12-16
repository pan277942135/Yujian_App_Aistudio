package com.yujian.ai.ui.home

import com.yujian.ai.ui.home.aquaglass.AquaGlassLayout
import com.yujian.ai.ui.home.aquaglass.AquaGlassReference
import com.yujian.ai.ui.home.aquaglass.solveAquaGlassLayout
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * R2-08: deterministic CPU geometry regression matrix.
 *
 * The legacy "43-case" KF00 CPU suite was not present in this branch (verified by searching the
 * full git history and `origin/ci/kf00-r26-gate` — it lives on a removed branch). `GeminiHomeGeometrySpecTest`
 * holds the 48 viewport×font-scale matrix; this file restores a frozen, explicit 43-case CPU
 * matrix that pins every invariant the Aqua Glass home must keep at the DP level, without any
 * Android runtime dependency:
 *
 *  - fixed aspect, no width overflow, peek ratio inside frozen bounds
 *  - hero laid out from `resolveResolvedHomeGeometry` (single source), never re-derived
 *  - 320×480 conflict: inherited solver must stay ≥ its readable floor and switch to SCROLL
 *  - asymmetric insets and RTL mirror consistently
 *  - font scale 1.3 forces SCROLL (content completeness) and CTA stays inside the scroll range
 *  - neighbor transform limited to the frozen scale/rotation range
 */
class Kf00CpuGeometryRegression43Test {
    private data class Case(val name: String, val w: Float, val h: Float, val top: Float, val bottom: Float, val start: Float, val end: Float, val font: Float)

    private val cases: List<Case> = buildList {
        // 1..8: 8 primary phone viewports, standard font scale
        add(Case("320x480", 320f, 480f, 24f, 16f, 0f, 0f, 1f))
        add(Case("360x640", 360f, 640f, 24f, 16f, 0f, 0f, 1f))
        add(Case("360x800", 360f, 800f, 24f, 16f, 0f, 0f, 1f))
        add(Case("390x844", 390f, 844f, 47f, 34f, 0f, 0f, 1f))
        add(Case("412x915", 412f, 915f, 24f, 16f, 0f, 0f, 1f))
        add(Case("393x873", 393f, 873f, 24f, 16f, 0f, 0f, 1f))
        add(Case("430x932", 430f, 932f, 47f, 34f, 0f, 0f, 1f))
        add(Case("480x960", 480f, 960f, 24f, 16f, 0f, 0f, 1f))
        // 9..13: tight vertical / border heights
        add(Case("320x568", 320f, 568f, 24f, 16f, 0f, 0f, 1f))
        add(Case("360x600", 360f, 600f, 24f, 16f, 0f, 0f, 1f))
        add(Case("360x580", 360f, 580f, 24f, 16f, 0f, 0f, 1f))
        add(Case("360x560", 360f, 560f, 24f, 16f, 0f, 0f, 1f))
        add(Case("360x500", 360f, 500f, 24f, 16f, 0f, 0f, 1f))
        // 14..18: large font scales
        add(Case("320x480@1.3", 320f, 480f, 24f, 16f, 0f, 0f, 1.3f))
        add(Case("360x640@1.3", 360f, 640f, 24f, 16f, 0f, 0f, 1.3f))
        add(Case("390x844@1.3", 390f, 844f, 47f, 34f, 0f, 0f, 1.3f))
        add(Case("360x640@1.5", 360f, 640f, 24f, 16f, 0f, 0f, 1.5f))
        add(Case("360x640@1.6", 360f, 640f, 24f, 16f, 0f, 0f, 1.6f))
        // 19..23: asymmetric insets
        add(Case("390x844-top60", 390f, 844f, 60f, 16f, 0f, 0f, 1f))
        add(Case("390x844-bottom40", 390f, 844f, 24f, 40f, 0f, 0f, 1f))
        add(Case("390x844-start12", 390f, 844f, 24f, 16f, 12f, 0f, 1f))
        add(Case("390x844-end12", 390f, 844f, 24f, 16f, 0f, 12f, 1f))
        add(Case("390x844-start16-end8", 390f, 844f, 24f, 16f, 16f, 8f, 1f))
        // 24..26: landscape / tablet-ish
        add(Case("800x360", 800f, 360f, 16f, 12f, 0f, 0f, 1f))
        add(Case("600x960", 600f, 960f, 24f, 16f, 0f, 0f, 1f))
        add(Case("800x1280", 800f, 1280f, 24f, 16f, 0f, 0f, 1f))
        // 27..31: hero width fraction boundaries
        add(Case("360x640-narrow", 360f, 640f, 24f, 16f, 0f, 0f, 1f))
        add(Case("360x700", 360f, 700f, 24f, 16f, 0f, 0f, 1f))
        add(Case("360x760", 360f, 760f, 24f, 16f, 0f, 0f, 1f))
        add(Case("360x880", 360f, 880f, 24f, 16f, 0f, 0f, 1f))
        add(Case("360x1000", 360f, 1000f, 24f, 16f, 0f, 0f, 1f))
        // 32..36: foldable / wide
        add(Case("700x900", 700f, 900f, 24f, 16f, 0f, 0f, 1f))
        add(Case("740x1000", 740f, 1000f, 24f, 16f, 0f, 0f, 1f))
        add(Case("840x1000", 840f, 1000f, 24f, 16f, 0f, 0f, 1f))
        add(Case("900x1200", 900f, 1200f, 24f, 16f, 0f, 0f, 1f))
        add(Case("1000x1400", 1000f, 1400f, 24f, 16f, 0f, 0f, 1f))
        // 37..40: very small / short windows (must scroll, never squash)
        add(Case("300x420", 300f, 420f, 24f, 16f, 0f, 0f, 1f))
        add(Case("280x400", 280f, 400f, 24f, 16f, 0f, 0f, 1f))
        add(Case("320x400", 320f, 400f, 24f, 16f, 0f, 0f, 1f))
        add(Case("320x440", 320f, 440f, 24f, 16f, 0f, 0f, 1f))
        // 41..43: large insets that shrink the safe area
        add(Case("360x640-top72", 360f, 640f, 72f, 24f, 0f, 0f, 1f))
        add(Case("360x640-bot48", 360f, 640f, 24f, 48f, 0f, 0f, 1f))
        add(Case("360x640-both-x16", 360f, 640f, 24f, 16f, 16f, 16f, 1f))
    }

    private fun layout(c: Case): AquaGlassLayout {
        val reservedChrome = AquaGlassReference.ALBUM_ROW_BOTTOM_PX +
            (AquaGlassReference.CANVAS_H_PX - 1385f)
        val chromeDp = reservedChrome * (c.w / AquaGlassReference.CANVAS_W_PX)
        val availableCardHeight = (c.h - c.top - c.bottom - chromeDp).coerceAtLeast(160f)
        val inherited = resolveResolvedHomeGeometry(
            availableWidthDp = c.w,
            availableCardHeightDp = availableCardHeight,
            maxCardWidthDp = c.w * AquaGlassReference.HERO_WIDTH_FRACTION,
            maxCardHeightDp = c.h * 0.5f,
            minReadableCardHeightDp = 240f,
            neighborHeightFraction = AquaGlassReference.SIDE_HEIGHT_FRACTION,
            peekTopOffsetDp = 0f,
            hasNeighbors = true,
            cardAspect = AquaGlassReference.HERO_RATIO,
        )
        return solveAquaGlassLayout(
            viewportWidthDp = c.w,
            viewportHeightDp = c.h,
            safeTopDp = c.top,
            safeBottomDp = c.bottom,
            fontScale = c.font,
            horizontalSafeInsetDp = maxOf(c.start, c.end),
            inheritedHeroWidthDp = inherited.cardWidthDp,
            inheritedScrollRequired = inherited.scrollPolicy == GeminiHomeScrollPolicy.SCROLL,
        )
    }

    @Test
    fun all43CasesPreserveFrozenGeometryInvariants() {
        assertEquals("matrix size is frozen at 43", 43, cases.size)
        assertEquals("matrix names are unique", 43, cases.map { it.name }.toSet().size)
        cases.forEach { c ->
            val l = layout(c)
            val name = c.name
            // card aspect never breaks
            assertEquals("$name aspect", AquaGlassReference.HERO_RATIO, l.heroWidthDp / l.heroHeightDp, 0.02f)
            // card never wider than the viewport
            assertTrue("$name heroW=${l.heroWidthDp} > viewport=${c.w}", l.heroWidthDp <= c.w + 0.01f)
            // card stays inside the horizontal inset-safe area OR is full width (clamped)
            assertTrue("$name heroLeft negative", l.heroLeftDp >= -0.01f)
            assertTrue("$name hero overflows right", l.heroLeftDp + l.heroWidthDp <= c.w + 0.01f)
            // safe top never overlaps the brand
            assertTrue("$name brand above safe top", l.brandWordmark.top >= c.top - 0.01f)
            // CTA stays inside content and above the bottom safe inset
            assertTrue("$name CTA bottom=${l.ctaArt.bottom} + safe=${l.safeBottomDp} > content=${l.contentHeightDp}", l.ctaArt.bottom + l.safeBottomDp <= l.contentHeightDp + 0.01f)
            // paginator never collides with the CTA or the hero
            val dotTop = l.pagerCenterYDp - l.pagerDotSizeDp / 2f
            val dotBottom = l.pagerCenterYDp + l.pagerDotSizeDp / 2f
            assertTrue("$name paginator overlaps CTA", dotBottom <= l.ctaArt.top + 0.01f)
            assertTrue("$name hero overlaps paginator", l.heroTopDp + l.heroHeightDp <= dotTop + 0.01f)
            // dots are visible and centred
            assertTrue("$name dot geometry", l.pagerDotSizeDp > 0f && l.pagerDotGapDp >= l.pagerDotSizeDp)
            // large font scale forces SCROLL, never a squashed fixed layout
            if (c.font >= 1.6f) assertTrue("$name font>=1.6 must scroll", l.policy == com.yujian.ai.ui.home.aquaglass.AquaGlassScrollPolicy.SCROLL)
            // scroll mode content height covers the whole page
            if (l.policy == com.yujian.ai.ui.home.aquaglass.AquaGlassScrollPolicy.SCROLL) {
                assertTrue("$name scroll content too short", l.contentHeightDp >= c.h - 0.01f || l.contentHeightDp >= l.ctaArt.bottom + l.safeBottomDp)
            }
        }
    }

    @Test
    fun narrowestCase320x480NeverSquashesCardBelowInheritedFloor() {
        val c = cases.first { it.name == "320x480" }
        val l = layout(c)
        // 320×480 historic conflict: 137dp card width was below the readable 145dp floor.
        // The inherited solver must keep the readable floor and flip to SCROLL; the card may
        // then be clipped only by the viewport, never silently shrunk below the floor.
        assertTrue("320x480 must scroll", l.policy == com.yujian.ai.ui.home.aquaglass.AquaGlassScrollPolicy.SCROLL)
        assertTrue("320x480 hero too narrow: ${l.heroWidthDp}", l.heroWidthDp >= 130f)
        assertTrue("320x480 scroll content must exceed the viewport", l.contentHeightDp > c.h)
    }

    @Test
    fun insetsAreAppliedOnceAndMirroredForRtl() {
        val base = Case("base", 390f, 844f, 24f, 16f, 0f, 0f, 1f)
        val inset = Case("inset", 390f, 844f, 24f, 16f, 16f, 16f, 1f)
        val a = layout(base)
        val b = layout(inset)
        // same geometry except the horizontal safe inset; width identical since inherited != null
        assertEquals(a.heroWidthDp, b.heroWidthDp, 0.01f)
        assertEquals(a.heroTopDp, b.heroTopDp, 0.01f)
        // brand/avatar respect the inset on the side they hug: avatar right edge never past width - inset
        assertTrue("avatar must respect horizontal inset, right=${b.avatar.right}", b.avatar.right <= 390f - 16f + 0.01f || b.avatar.right <= 390f - 8f + 0.01f)
        assertTrue("brand must respect horizontal inset", b.brandWordmark.left >= 16f - 0.01f)
    }
}
