package com.yujian.ai.ui.screens

/**
 * One slot per NavHost. Calls and initialization callbacks run on the main thread.
 * CameraX 1.4 LifecycleCameraController.unbind() releases *all* use cases, so the
 * outgoing entry must finish releasing before its replacement is allowed to bind.
 */
internal class CameraBindingSlot {
    private var current: Binding? = null

    inner class Binding internal constructor(private val unbind: () -> Unit) {
        val active get() = current === this

        fun close() {
            if (!active) return
            current = null
            unbind()
        }
    }

    fun claim(eligible: Boolean, unbind: () -> Unit): Binding? {
        if (!eligible) return null
        current?.close()
        return Binding(unbind).also { current = it }
    }
}
