package com.yujian.ai.ui.home

/** Geometry in units of the measured idle crystal radius. No clock and no input handling. */
internal object R3ShutterPulse {
    enum class Owner { NONE, NAVIGATION, CAMERA }

    fun legacyAllowed(owner: Owner, elapsed: Long, waiting: Boolean) =
        owner == Owner.NONE || (owner == Owner.CAMERA && (waiting || elapsed !in 1L..539L))

    fun resolve(
        enabled: Boolean,
        navigationActive: Boolean,
        fromEmpty: Boolean,
        cameraPress: Boolean,
        validAnchor: Boolean,
    ): Owner = when {
        !enabled || !validAnchor -> Owner.NONE
        navigationActive -> Owner.NAVIGATION
        cameraPress -> Owner.CAMERA
        else -> Owner.NONE
    }

    data class Geometry(val x: Float, val y: Float, val radius: Float)

    fun geometry(
        anchorX: Float, anchorY: Float, originX: Float, originY: Float,
        idleDiameterDp: Float, density: Float,
    ): Geometry? {
        val x = anchorX - originX
        val y = anchorY - originY
        val radius = idleDiameterDp * density * .5f
        if (!x.isFinite() || !y.isFinite() || !radius.isFinite() ||
            density <= 0f || radius <= .5f
        ) return null
        return Geometry(x, y, radius)
    }

    data class Fronts(
        val first: Float,
        val firstGain: Float,
        val echo: Float,
        val echoGain: Float,
    )

    private fun smooth(lo: Float, hi: Float, t: Float): Float {
        val x = ((t - lo) / (hi - lo)).coerceIn(0f, 1f)
        return x * x * (3f - 2f * x)
    }

    fun sample(elapsedMs: Long, camera: Boolean): Fronts {
        val t = elapsedMs.coerceIn(0L, 540L).toFloat()
        val p = (t / 440f).coerceAtMost(1f)
        val q = ((t - 160f) / 380f).coerceIn(0f, 1f)
        val gain = if (camera) .94f else 1f
        return Fronts(
            1.01f + 4.05f * p * (1.16f - .16f * p),
            gain * smooth(0f, 42f, t) * (1f - smooth(187f, 440f, t)),
            (if (camera) 1.04f else 1.19f) + 3.12f * q * (1.14f - .14f * q),
            gain * .77f * smooth(160f, 209f, t) * (1f - smooth(292f, 540f, t)),
        )
    }
}
