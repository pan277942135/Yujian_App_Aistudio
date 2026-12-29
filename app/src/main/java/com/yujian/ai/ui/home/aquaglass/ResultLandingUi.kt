package com.yujian.ai.ui.home.aquaglass

import androidx.compose.runtime.staticCompositionLocalOf

internal data class ResultLandingUi(val interactive: Boolean, val showSaved: Boolean)
internal val LocalResultLanding = staticCompositionLocalOf { ResultLandingUi(true, false) }

internal fun homeControlsReady(
    homeResumed: Boolean, sourceHeld: Boolean, sharedPhotoActive: Boolean, captureActive: Boolean,
) = homeResumed && !sourceHeld && !sharedPhotoActive && !captureActive

/** Same measured card, pager and CTA geometry as the current album. No change to its layout. */
internal fun AquaGlassLayout.savedNoticeBox(
    width: Float, height: Float, scroll: Float, hasPager: Boolean,
): AquaGlassBox? {
    val inset = 4f
    val cardEnd = heroTopDp + heroHeightDp
    val pagerEnd = if (hasPager) pagerCenterYDp + pagerDotSizeDp / 2 else cardEnd
    val above = maxOf(cardEnd, pagerEnd) - scroll + inset
    val below = ctaArt.centerY - maxOf(ctaTouchDp, ctaArt.height, ctaArt.width) / 2 - scroll - inset
    val safeEnd = viewportHeightDp - safeBottomDp
    fun fit(left: Float, right: Float, start: Float, end: Float): AquaGlassBox? {
        val low = maxOf(safeTopDp, start)
        val high = minOf(safeEnd, end)
        if (width > right - left || height > high - low) return null
        val x = (left + right - width) / 2
        val y = (low + high - height) / 2
        return AquaGlassBox(x, y, x + width, y + height)
    }
    return fit(0f, viewportWidthDp, above, below)
        ?: fit(maxOf(brandStroke.right, brandWordmark.right) + inset, avatar.left - 8f,
            avatar.top - scroll, minOf(statDividerTopDp - 14f, heroTopDp) - scroll)
}
