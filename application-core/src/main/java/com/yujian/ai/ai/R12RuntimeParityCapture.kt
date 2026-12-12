package com.yujian.ai.ai

/**
 * Isolated R1.2 tensor observation hook. The production path does no work unless
 * an instrumentation test explicitly installs an observer.
 */
object R12RuntimeParityCapture {
    fun interface Observer {
        fun onTensor(name: String, shape: IntArray, values: FloatArray)
    }

    @Volatile
    private var observer: Observer? = null

    fun installObserver(value: Observer?) {
        observer = value
    }

    fun isEnabled(): Boolean = observer != null

    internal fun capture(name: String, shape: IntArray, values: FloatArray) {
        observer?.onTensor(name, shape.copyOf(), values.copyOf())
    }
}
