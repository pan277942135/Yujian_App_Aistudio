package com.yujian.ai.ai.subject

import java.util.concurrent.CopyOnWriteArrayList

/** The existing runtime event stream, with snapshot replay for Attempt owners that attach later. */
class SlimSamRuntimeEventJournal(
    private val maxRetainedEvents: Int = 50_000,
) {
    private val lock = Any()
    private val events = CopyOnWriteArrayList<SlimSamRuntimeEvent>()
    private val observers = CopyOnWriteArrayList<(SlimSamRuntimeEvent) -> Unit>()

    init { require(maxRetainedEvents > 0) }

    fun record(event: SlimSamRuntimeEvent) {
        val listeners = synchronized(lock) {
            events += event
            while (events.size > maxRetainedEvents) events.removeAt(0)
            observers.toList()
        }
        listeners.forEach { listener -> runCatching { listener(event) } }
    }

    fun snapshot(): List<SlimSamRuntimeEvent> = synchronized(lock) { events.toList() }

    /** Registers first, then replays the retained snapshot; downstream Attempt stores deduplicate. */
    fun observe(observer: (SlimSamRuntimeEvent) -> Unit): AutoCloseable {
        val existing = synchronized(lock) {
            observers += observer
            events.toList()
        }
        existing.forEach { event -> runCatching { observer(event) } }
        return AutoCloseable { observers -= observer }
    }
}
