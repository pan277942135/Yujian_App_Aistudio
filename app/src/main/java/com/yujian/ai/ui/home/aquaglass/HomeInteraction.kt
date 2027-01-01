package com.yujian.ai.ui.home.aquaglass

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue

/** One controller per active owner. A save invalidates outstanding gestures, never vice versa.
 * Page offsets belong only to a live detail flight. Back stack state stores no pager index. */
internal class HomeAnchor {
    private var settled: String? = null
    private var neighbours = emptyList<String>()
    private var pending: String? = null
    val pendingId: String? get() = pending
    var request by mutableStateOf<String?>(null)
        private set
    private var generation = 0L

    fun save(token: String, id: String) {
        if (token == request || id.isBlank()) return
        generation++
        request = token
        pending = id
    }

    fun resolve(ids: List<String>, complete: Boolean): String? {
        val wanted = pending ?: settled
        if (wanted in ids) return wanted
        if (!complete || pending != null) return settled?.takeIf { it in ids }
        // Repository iteration order is not chronological. With no prior position,
        // let buildHomeCardSelection apply its timestamp ordering and recent window.
        return neighbours.firstOrNull { it in ids }
    }

    fun begin(): Long = ++generation

    fun publish(version: Long, ids: List<String>, id: String, user: Boolean): Boolean {
        if (version != generation || id !in ids || (!user && pending != null && pending != id)) return false
        val index = ids.indexOf(id)
        settled = id
        neighbours = ids.filter { it != id }.sortedBy { kotlin.math.abs(ids.indexOf(it) - index) }
        pending = null
        return true
    }
}

/** Initial-pass arbiter, including a coalesced UP. A cancelled tap stays cancelled on reversal. */
internal class HomeTouch {
    var tap = false
        private set
    var horizontal = false
        private set
    var maxSquared = 0f
        private set

    fun down() {
        tap = true
        horizontal = false
        maxSquared = 0f
    }

    fun cancel() { tap = false }

    fun sample(dx: Float, dy: Float, slop: Float, elapsed: Long, longPress: Long) {
        maxSquared = maxOf(maxSquared, dx * dx + dy * dy)
        if (tap && elapsed >= longPress) cancel()
        if (tap && maxSquared > slop * slop) {
            horizontal = kotlin.math.abs(dx) > kotlin.math.abs(dy)
            cancel()
        }
    }
}
