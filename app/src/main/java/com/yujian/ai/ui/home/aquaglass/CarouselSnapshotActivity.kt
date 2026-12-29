package com.yujian.ai.ui.home.aquaglass

/** One populated home, UI thread only. Drawing reads the live pager state. */
internal class CarouselSnapshotActivity {
    private var scrolling: (() -> Boolean)? = null

    fun attach(reader: () -> Boolean) {
        scrolling = reader
    }

    fun detach(reader: () -> Boolean) {
        if (scrolling === reader) scrolling = null
    }

    // Only the extra GPU copy for refraction can be reused. Water, glints and bubbles stay live.
    fun refresh(hasViewportSnapshot: Boolean): Boolean =
        !hasViewportSnapshot || scrolling?.invoke() != true
}
