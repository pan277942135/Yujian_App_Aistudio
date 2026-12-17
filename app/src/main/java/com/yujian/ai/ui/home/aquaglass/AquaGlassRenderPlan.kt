package com.yujian.ai.ui.home.aquaglass

import java.security.MessageDigest

/**
 * R2-06A: immutable production render plan for the hero photo. One object is produced by
 * [decideAquaGlassPhoto] and consumed as-is by the card; UI and renderer never plan separately.
 * [planHash] is a deterministic SHA-256 over the canonical field serialisation.
 */
internal data class AquaGlassRenderPlan(
    val sourceKey: String,
    val sourceVersion: String,
    val exifRotationDeg: Int,
    val sourceWidthPx: Int,
    val sourceHeightPx: Int,
    val subjectBox: AquaGlassBox?,
    val subjectShareOfCard: Float?,
    val cardWidthDp: Float,
    val cardHeightDp: Float,
    val cardCornerRadiusDp: Float,
    val mediaLeftDp: Float,
    val mediaTopDp: Float,
    val mediaWidthDp: Float,
    val mediaHeightDp: Float,
    val cropLeftPx: Float,
    val cropTopPx: Float,
    val cropWidthPx: Float,
    val cropHeightPx: Float,
    val fillMode: String,
    val scale: Float,
    val offsetXDp: Float,
    val offsetYDp: Float,
    /**
     * R3 FINAL FIX2 P0-02: extra contain-scale multiplier (<= 1) used by the subject-avoidance
     * solver when translation alone cannot keep the full fish box above the wave panel. Only
     * consumed on the FIT path; FULL_BLEED always uses 1.
     */
    val fitScaleFactor: Float = 1f,
    val photoInsetDp: Float,
    val density: Float,
    val panelLeftDp: Float,
    val panelTopDp: Float,
    val panelWidthDp: Float,
    val panelHeightDp: Float,
    val assetVersion: String,
    val planVersion: String = PLAN_VERSION,
    val reason: String,
) {
    val canonical: String = buildString {
        append("src=").append(sourceKey).append('|').append(sourceVersion)
        append("|exif=").append(exifRotationDeg)
        append("|srcPx=").append(sourceWidthPx).append('x').append(sourceHeightPx)
        append("|box=").append(subjectBox?.let { "${f(it.left)},${f(it.top)},${f(it.right)},${f(it.bottom)}" } ?: "none")
        append("|share=").append(subjectShareOfCard?.let { f(it) } ?: "none")
        append("|card=").append(f(cardWidthDp)).append('x').append(f(cardHeightDp)).append("@").append(f(cardCornerRadiusDp))
        append("|media=").append(f(mediaLeftDp)).append(',').append(f(mediaTopDp)).append(',').append(f(mediaWidthDp)).append('x').append(f(mediaHeightDp))
        append("|crop=").append(f(cropLeftPx)).append(',').append(f(cropTopPx)).append(',').append(f(cropWidthPx)).append('x').append(f(cropHeightPx))
        append("|mode=").append(fillMode).append("|scale=").append(f(scale))
        append("|fitK=").append(f(fitScaleFactor))
        append("|off=").append(f(offsetXDp)).append(',').append(f(offsetYDp))
        append("|inset=").append(f(photoInsetDp)).append("|density=").append(f(density))
        append("|panel=").append(f(panelLeftDp)).append(',').append(f(panelTopDp)).append(',').append(f(panelWidthDp)).append('x').append(f(panelHeightDp))
        append("|asset=").append(assetVersion).append("|plan=").append(planVersion).append("|reason=").append(reason)
    }

    val planHash: String = sha256Hex(canonical)

    private fun f(v: Float): String = "%.4f".format(java.util.Locale.US, v)

    companion object {
        const val PLAN_VERSION = "aqua-glass-render-plan-v1"
        private fun sha256Hex(text: String): String {
            val d = MessageDigest.getInstance("SHA-256").digest(text.toByteArray(Charsets.UTF_8))
            return d.joinToString("") { "%02x".format(it) }
        }
    }
}
