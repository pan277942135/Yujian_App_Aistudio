package com.yujian.ai.achievements

/** Account data has a shorter lifetime than the shared, immutable art. */
data class BadgeOwner(val owner: String, val epoch: String, val session: Long) {
    init { require(owner.isNotBlank() && epoch.isNotBlank() && session >= 0) }
}
data class BadgeState(
    val revision: Long, val groups: Set<String>, val unlocked: Set<String>,
    val representative: String?, val cursor: String?,
)

/** Create per authenticated session. The handle is invalidated before changing accounts. */
class BadgeSession(val owner: BadgeOwner) {
    private var closed = false
    private var state: BadgeState? = null
    @Synchronized fun close() { closed = true; state = null }
    @Synchronized fun read(who: BadgeOwner): BadgeState? = state?.takeIf { who == owner }
    @Synchronized fun accept(who: BadgeOwner, next: BadgeState): Boolean {
        if (closed || who != owner || next.revision <= (state?.revision ?: -1)) return false
        if (next.representative != null && next.representative !in next.unlocked) return false
        state = next.copy(groups = next.groups.toSet(), unlocked = next.unlocked.toSet())
        return true
    }
}

data class BadgeAnchor(
    val sameCatch: Boolean, val visible: Boolean, val valid: Boolean,
    val eligible: Boolean, val laidOut: Boolean,
) {
    val handoff get() = sameCatch && visible && valid && eligible && laidOut
    fun timing(reduced: Boolean) = if (reduced) 200 to 160 else 850 to 210
}
