package com.yujian.ai.ui.home.aquaglass

/**
 * F05b — text fitting by *real measurement*, with the frozen 0.85 floor restored.
 *
 * R3-13f replaced measurement with an em-count estimate because the Compose measurer under-reported
 * the advance width of CJK runs with the bundled font. That estimate is gone: [solveFit] receives a
 * genuine measuring function (the same `TextMeasurer` the layout uses, with the real font family,
 * weight, letter spacing and `fontScale`) and walks the fit down only as far as [FLOOR].
 *
 * The function is pure so the rule is unit-testable without Android: no text, no density and no
 * device is hard-coded, and nothing here knows any species name, address or fixture string.
 */
internal object AquaGlassTextFit {
    /** Frozen lower bound from the acceptance contract. Never go below this. */
    const val FLOOR = 0.85f

    /** Fit step while searching downwards. */
    const val STEP = 0.02f

    /** Keep a hair of slack so a rounding difference cannot push the last glyph out of the slot. */
    const val SAFETY = 0.97f

    /**
     * Largest fit in [FLOOR]..1.0 whose measured width still fits [slotPx] × [SAFETY].
     *
     * @param measure width in px of the string rendered at a given fit factor; must use the real
     *   style (font, weight, letter spacing, font scale).
     */
    fun solveFit(slotPx: Float, measure: (Float) -> Float): Float {
        if (slotPx <= 0f) return FLOOR
        val target = slotPx * SAFETY
        var fit = 1f
        while (fit > FLOOR) {
            if (measure(fit) <= target) return fit
            fit -= STEP
        }
        return FLOOR
    }

    /** The fit solver clamps at FLOOR. Measure at that floor before deciding to stack. */
    fun needsStack(slotPx: Float, lengthPx: Float?, weightPx: Float?): Boolean =
        lengthPx != null && weightPx != null && maxOf(lengthPx, weightPx) > slotPx * SAFETY

    /** True when [fit] is the floor, i.e. the string may be clipped by the layout (contract-allowed). */
    fun atFloor(fit: Float): Boolean = fit <= FLOOR + 1e-4f
}
