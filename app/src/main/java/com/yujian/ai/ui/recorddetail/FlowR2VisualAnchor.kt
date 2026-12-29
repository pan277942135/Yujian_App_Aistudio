package com.yujian.ai.ui.recorddetail

/** One per owner/record/photo. Switching numeric fields must not replace the browsing anchor. */
internal class FlowR2VisualAnchor {
    private var saved: Pair<Int, Int>? = null
    private var key: Any? = null
    val active get() = saved != null

    fun capture(index: Int, offset: Int, itemKey: Any? = null) {
        if (!active) { saved = index to offset; key = itemKey }
    }

    fun take(count: Int, keys: List<Any> = emptyList()): Pair<Int, Int>? {
        val (index, offset) = saved ?: return null
        if (count <= 0) return null
        saved = null
        val stable = keys.indexOf(key)
        key = null
        if (stable in 0 until count) return stable to offset
        return if (index in 0 until count) index to offset else count - 1 to 0
    }

    companion object {
        fun imeScale(bottom: Int, source: Int, target: Int): Float {
            if (bottom <= 0) return 1f
            val full = maxOf(bottom, source, target)
            return 1f - .32f * (bottom.toFloat() / full)
        }
    }
}
