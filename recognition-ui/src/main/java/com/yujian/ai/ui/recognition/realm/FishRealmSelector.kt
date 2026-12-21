package com.yujian.ai.ui.recognition.realm

/**
 * Picks exactly one scene for one recognition attempt (V3.2 R2 §05/§09).
 *
 * Rules that make this safe to reuse everywhere:
 *  - the candidate order is the *stable id+version* order, never the JSON file order, so appending
 *    a third background can never reshuffle what an existing attempt would have drawn;
 *  - the draw is a pure function of (attempt seed, cumulative weights), so the same attempt always
 *    resolves to the same scene without keeping a Random around;
 *  - equal weights (1:1 today) allow two consecutive attempts to land on the same scene, which the
 *    contract explicitly permits.
 */
object FishRealmSelector {

    fun candidates(scenes: List<FishRealmScene>): List<FishRealmScene> =
        scenes.sortedWith(compareBy({ it.id }, { it.version }))

    /** Cumulative-weight draw. [unit] is clamped into [0,1); the last bucket absorbs the edge. */
    fun pick(candidates: List<FishRealmScene>, unit: Float): FishRealmScene? {
        if (candidates.isEmpty()) return null
        val total = candidates.sumOf { it.weight }.toFloat()
        if (total <= 0f) return null
        var target = unit.coerceIn(0f, 1f) * total
        // A unit fraction of exactly 1.0 still has to land on a real bucket.
        if (target >= total) target = total - 1e-4f
        var cumulative = 0f
        for (scene in candidates) {
            cumulative += scene.weight
            if (target < cumulative) return scene
        }
        return candidates.last()
    }

    /**
     * Attempt → scene. [attemptId] is the real recognition attempt (not the page, not the process),
     * and the same id always produces the same unit fraction.
     */
    fun pickForAttempt(candidates: List<FishRealmScene>, attemptId: String): FishRealmScene? =
        pick(candidates, unitFraction(attemptId))

    /** Stable 32-bit hash → [0,1). Avoids String.hashCode() instability across empty ids. */
    fun unitFraction(attemptId: String): Float {
        if (attemptId.isEmpty()) return 0.5f
        var hash = 0x811C9DC5.toInt()
        for (ch in attemptId) {
            hash = hash xor ch.code
            hash *= 0x01000193
        }
        val positive = hash.toLong() and 0xFFFFFFFFL
        return (positive % 1_000_003L).toFloat() / 1_000_003f
    }
}
