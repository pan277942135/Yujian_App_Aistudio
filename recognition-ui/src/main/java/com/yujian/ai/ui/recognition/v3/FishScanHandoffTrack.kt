package com.yujian.ai.ui.recognition.v3

/**
 * K10 → K11 handoff track table (《DB_K10_K11_Handoff_V1》§3).
 *
 * Every channel is an absolute function of `hMs` (ms after H), sampled from one monotonic clock:
 * no channel waits for another, and a dropped frame simply samples the table at its own time.
 * Windows, easing and the ink sag are copied from `dev/tracks.json` + `dev/timeline.js` so the
 * production overlay and the offline lab cannot drift apart.
 */
internal object FishScanHandoffTrack {

    /** Authoring track length (《DB_K10_K11_Handoff_V1》). R4 scales real 520ms once onto this. */
    const val HANDOFF_MS: Float = 440f

    /** R4 real K11 handoff duration H → O (ms). */
    const val REAL_HANDOFF_MS: Float = 520f

    /** Single clock conversion (R33Track.handoffClock): real H-elapsed ms → 440ms track ms. */
    fun toTrackMs(realElapsedFromHMs: Float): Float =
        (HANDOFF_MS * realElapsedFromHMs / REAL_HANDOFF_MS).coerceIn(0f, HANDOFF_MS)

    /** Length of the effective gaze on the finished card before the swap (contract §2). */
    const val HOLD_MS: Float = 440f - 340f

    /** H + 220 (authoring track): the original photo is half restored (checkpoint). */
    const val PHOTO_MID_MS: Float = 220f

    /** H + 340 (authoring track): photo fully back inside the card, fish registered (checkpoint). */
    const val PHOTO_SETTLED_MS: Float = 340f

    // ——— windows, ms relative to H ———
    val fish = 0f to 340f

    /**
     * The K07 portrait enlargement is spent before the photo starts forming (H+0…120), so at
     * H+120 the cut-out is back on the exact pixels it was cut from and can be clipped by the card
     * without its tail sticking out of the frame (contract §4.2 "起始裁切必须完整包住鱼").
     * The fish still travels with the photo until H+340 — this window only unwinds its zoom.
     */
    val fishUnwind = 0f to 120f
    val waterOut = 0f to 120f
    val glass = 18f to 330f
    val inkGlowOut = 38f to 284f
    val inkScale = 16f to 344f
    val inkCenter = 22f to 390f
    val corner = 90f to 340f
    val photo = 120f to 340f
    val header = 148f to 300f
    val edit = 294f to 388f
    val metrics = 300f to 387f
    val location = 306f to 400f
    val note = 312f to 414f
    val buttons = 318f to 428f
    val flip = 336f to 410f

    /**
     * The one easing of the whole handoff: p²(3−2p) over [a, b]. At p=0 and p=1 the derivative is
     * zero, which is what keeps the card from snapping when it lands on the frozen Result layout.
     */
    fun ease(a: Float, b: Float, tMs: Float): Float {
        if (b <= a) return if (tMs >= b) 1f else 0f
        val p = ((tMs - a) / (b - a)).coerceIn(0f, 1f)
        return p * p * (3f - 2f * p)
    }

    fun ease(window: Pair<Float, Float>, tMs: Float): Float = ease(window.first, window.second, tMs)

    /**
     * The name does not travel on a straight line: `b` drives a shallow upward arc so the ink
     * reads as one stroke being carried down-left, not as a text box being tweened.
     * Coefficient authored in `dev/timeline.js` (`0.07122`).
     */
    fun inkSag(startY: Float, endY: Float, b: Float): Float =
        0.07122f * (startY - endY) * b * (1f - b)

    data class InkPose(
        val centerX: Float,
        val centerY: Float,
        /** Multiply the K10 glyph height by this; 1 → unchanged, end → the Result title size. */
        val scale: Float,
        /** Centre progress, exposed for receipts. */
        val centerProgress: Float,
    )

    /**
     * Same glyphs, same run, same ink: only the box moves and shrinks. Nothing here re-typesets
     * the name, so there can be exactly one painted name from K10 to O.
     */
    fun inkPose(
        hMs: Float,
        startCenterX: Float,
        startCenterY: Float,
        endCenterX: Float,
        endCenterY: Float,
        endScale: Float,
    ): InkPose {
        val s = ease(inkScale, hMs)
        val b = ease(inkCenter, hMs)
        val scale = 1f + (endScale - 1f) * s
        val cx = startCenterX + (endCenterX - startCenterX) * b
        val cy = startCenterY + (endCenterY - startCenterY) * b - inkSag(startCenterY, endCenterY, b)
        return InkPose(cx, cy, scale, b)
    }

    /**
     * Fish registration decays as the photo takes over: at H+340 the cut-out sits on exactly the
     * pixels it was cut from, so the composite is the original photo again (no second fish).
     */
    fun fishHeroDecay(photoEase: Float): Float = (1f - photoEase).coerceIn(0f, 1f)

    /** Receipt flag: every channel that had to reach 1 has done so (used for diagnostics only). */
    fun settled(hMs: Float): Boolean = hMs >= HANDOFF_MS
}
