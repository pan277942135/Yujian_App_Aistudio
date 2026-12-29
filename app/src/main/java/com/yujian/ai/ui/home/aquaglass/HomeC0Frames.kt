package com.yujian.ai.ui.home.aquaglass

// Include the full immutable plan: its canonical hash rounds some float values.
internal data class HomeC0Key<P>(
    val owner: String, val record: String, val digest: String,
    val sourceWidth: Int, val sourceHeight: Int, val width: Int, val height: Int,
    val density: Float, val plan: P, val generation: Long, val session: Long,
)

// Main-thread only, owned by a single pager. Eviction never frees pixels still in use by a shader.
internal class HomeC0Frames<P,V> {
    private val entries = LinkedHashMap<HomeC0Key<P>, V>(4, .75f, true)

    operator fun get(key: HomeC0Key<P>): V? = entries[key]

    fun store(key: HomeC0Key<P>, value: V, allocatedBytes: Int) {
        if (allocatedBytes !in 1..(2 * 1024 * 1024)) return
        entries[key] = value
        if (entries.size > 4) entries.remove(entries.keys.first())
    }
}
