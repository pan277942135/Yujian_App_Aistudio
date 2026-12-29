package com.yujian.ai.ui.recognition.v3

import android.os.Handler
import android.os.Looper
import android.os.SystemClock
import android.view.View
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.delay
import kotlinx.coroutines.async
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.withTimeoutOrNull
import java.util.concurrent.atomic.AtomicBoolean

/** Timers are attributed to actual invocations only. All timestamps are uptime ms.
 * The clock passed to foregroundBudget must be read on the presentation dispatcher. */
internal class RevealTimers(private val key:String) {
    private val attempts=mutableMapOf<String,Int>()

    // One inherited deadline, even when a viewport change discards this computation.
    suspend fun <T> foregroundBudget(caller:String,remaining:()->Long,block:suspend ()->T):T? =
        coroutineScope {
            val start=SystemClock.uptimeMillis()
            val budget=remaining()
            val work=async { block() }
            var outcome="CANCELLED"
            try {
                while (!work.isCompleted && remaining()>0) {
                    // Completion wakes immediately. A paused interval may leave budget.
                    withTimeoutOrNull(remaining()) { work.join() }
                }
                if (remaining()<=0L) {
                    outcome="FIRED"
                    work.cancel()
                    null
                } else work.await().also { outcome="COMPLETED" }
            } finally {
                V131.note(key,"timer.$caller" to "$start..${SystemClock.uptimeMillis()} remainingMs=$budget $outcome")
            }
        }

    suspend fun <T:Any> guard(caller:String,ms:Long,block:suspend ()->T):T? {
        val index=(attempts[caller] ?: 0)+1
        attempts[caller]=index
        val start=SystemClock.uptimeMillis()
        var outcome="ERROR"
        return try {
            val value=withTimeoutOrNull(ms) { block() }
            outcome=if (value==null) "FIRED" else "COMPLETED"
            value
        } catch (e:CancellationException) {
            outcome="CANCELLED"
            throw e
        } finally {
            if (index==1 || outcome!="COMPLETED")
                V131.note(key,"timer.$caller.$index" to "$start..${SystemClock.uptimeMillis()} limitMs=$ms $outcome")
        }
    }
}

/** The observer never runs recognition or mutates Compose state. A single posted
 * ping distinguishes a blocked main looper from a missing Choreographer callback. */
internal class RevealWatch(private val key:String) {
    private val main=Handler(Looper.getMainLooper())
    private val queued=AtomicBoolean()
    @Volatile private var active=false
    @Volatile private var callback=0L
    @Volatile private var submission=0L
    @Volatile private var ping=0L
    @Volatile private var recovered=false
    @Volatile private var drawing=false
    @Volatile private var closed=false
    private val probe=Runnable { ping=SystemClock.uptimeMillis(); queued.set(false) }
    fun resume(value:Boolean) {
        active=false
        if (!value || closed) return
        val now=SystemClock.uptimeMillis()
        callback=now
        submission=now
        ping=now
        active=true
    }
    fun play() {
        submission=SystemClock.uptimeMillis()
        drawing=true
    }
    fun frame() { callback=SystemClock.uptimeMillis() }
    fun draw() { submission=SystemClock.uptimeMillis() }
    fun close() {
        closed=true
        active=false
        main.removeCallbacks(probe)
    }
    suspend fun observe(host:View) {
        while (!closed) {
            delay(160L)
            if (!active || closed) continue
            val now=SystemClock.uptimeMillis()
            if (queued.compareAndSet(false,true)) main.post(probe)
            val reason=when {
                now-ping>=480L -> "MAIN_STALLED"
                now-callback>=480L -> "NO_CALLBACK"
                drawing && now-submission>=480L -> "NO_SUBMISSION"
                else -> continue
            }
            V131.note(key,"stall.$reason" to "uptimeMs=$now callbackMs=$callback submittedMs=$submission")
            if (!recovered && drawing) {
                recovered=true
                main.post {
                    if (!closed && active && host.isAttachedToWindow) host.postInvalidateOnAnimation()
                }
            }
        }
    }
}
