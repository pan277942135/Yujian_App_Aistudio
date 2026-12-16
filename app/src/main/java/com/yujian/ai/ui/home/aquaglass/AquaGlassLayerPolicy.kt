package com.yujian.ai.ui.home.aquaglass

/**
 * KF00 R2-03: the B0→B3 layer contract for the Aqua Glass backdrop.
 *
 * The backdrop is split into four layers so nothing is recomputed per bubble:
 *  - **B0** base materialisation — the full-viewport water background, materialised ONCE per
 *    valid render cycle into a reused Bitmap ([AquaGlassBackgroundProgram.b0RenderPasses]).
 *  - **B1** water motion — the time-varying field is already part of B0's shader pass; no
 *    additional pass runs per frame.
 *  - **B2** light & depth — the sun/depth gradient, also carried by B0.
 *  - **B3** bubble foreground — seven bubbles that SAMPLE B0's shader ([AquaGlassBackgroundProgram.draw]
 *    returns it) instead of executing the background program again.
 *
 * [bubbleSamplesMaterialisedBase] is the single decision the production backdrop uses: when a
 * materialised B0 shader exists for this frame, the bubble pass must sample it (no full
 * background shader re-run). Only when B0 is absent does the legacy direct-background path run,
 * and that is an explicit, testable fallback — never silently mixed with the sampled path.
 */
internal object AquaGlassLayerPolicy {
    const val B0_LAYER = "B0"
    const val B1_LAYER = "B1"
    const val B2_LAYER = "B2"
    const val B3_LAYER = "B3"

    /**
     * @param hasBackgroundShader true when the RuntimeShader background program compiled and
     *   configured for this frame
     * @param hasMaterialisedB0 true when [AquaGlassBackgroundProgram.draw] returned B0's shader
     *   for this frame (B0 was materialised once and can be sampled)
     * @return true when the bubble must sample B0 (no background re-run); false only when B0 is
     *   absent and the bubble falls back to its RGBA map / direct path
     */
    fun bubbleSamplesMaterialisedBase(hasBackgroundShader: Boolean, hasMaterialisedB0: Boolean): Boolean =
        hasBackgroundShader && hasMaterialisedB0

    /**
     * True when the bubble is allowed to run the background shader directly (legacy path). This
     * is the ONLY case where the background program would be re-evaluated per bubble, and the
     * production backdrop never selects it while a materialised B0 exists.
     */
    fun bubbleMayReRunBackground(hasBackgroundShader: Boolean, hasMaterialisedB0: Boolean): Boolean =
        hasBackgroundShader && !hasMaterialisedB0

    /** B0 must be materialised exactly once per valid render cycle. */
    fun materialisesOncePerRenderCycle(renderPassesInoneCycle: Long): Boolean =
        renderPassesInoneCycle == 1L
}
