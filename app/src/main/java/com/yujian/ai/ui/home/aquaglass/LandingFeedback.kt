package com.yujian.ai.ui.home.aquaglass

import android.graphics.Paint
import android.graphics.Path
import android.graphics.PathMeasure
import android.os.SystemClock
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.graphics.nativeCanvas
import com.yujian.ai.catches.CatchStatistics
import kotlin.math.*

internal data class StatTriple(val species:Int,val catches:Int,val days:Int) {
    operator fun get(i:Int) = when (i) { 0 -> species; 1 -> catches; else -> days }
    companion object {
        fun of(stats: CatchStatistics) = StatTriple(stats.speciesCount, stats.totalCatches, stats.recordDays)
    }
}
internal data class StatChange(val prior:StatTriple,val updated:StatTriple) {
    companion object {
        fun verified(before: CatchStatistics?, after: CatchStatistics?, confirmed:Boolean): StatChange? {
            if (before == null || after == null) return null
            val a = StatTriple.of(before)
            val b = StatTriple.of(after)
            if (a.catches+1 != b.catches || b.days-a.days !in 0..1 || b.species-a.species !in 0..1 ||
                (!confirmed && b.species != a.species) || b.days < 1) return null
            return StatChange(a,b)
        }
    }
    fun value(i:Int,d:Long) = (if (d < 220) prior else updated)[i]
    fun scale(i:Int,d:Long) = if (prior[i]==updated[i]) 1f else
        1+.2f*ArrivalMotion.ease(20,220,d)*(1-ArrivalMotion.ease(350,720,d))
}

internal object ArrivalMotion {
    const val WATER_EDGE_DURATION_MS = 580L
    const val LANDING_LOOP_DURATION_MS = 720L
    fun ease(a:Int,b:Int,t:Long):Float {
        val x = ((t-a).toFloat()/(b-a)).coerceIn(0f,1f)
        return x*x*(3-2*x)
    }
    fun light(d:Long) = ease(0,140,d)*(1-ease(320,580,d))
    fun offset(d:Long) = -(d/580f).coerceIn(0f,1f)
}

internal data class CardStamp(val page: Int, val layout: String)
internal class Landing(
    val key: SaveDestinationKey,
    val stamp: CardStamp?,
    val stats: StatChange? = null,
    createdAtMs: Long = SystemClock.uptimeMillis(),
) {
    val start = createdAtMs
    var startedAtMs by mutableStateOf<Long?>(null)
        private set
    var boundStamp by mutableStateOf<CardStamp?>(stamp)
        private set
    var boundCardInstance by mutableStateOf<Int?>(null)
        private set
    val started: Boolean get() = startedAtMs != null
    var elapsed by mutableLongStateOf(0)
    var cancelled by mutableStateOf(false)
    var completed by mutableStateOf(false)
        private set

    fun ensureStarted(
        nowMs: Long = SystemClock.uptimeMillis(),
        actualStamp: CardStamp? = null,
        cardInstanceId: Int? = null,
    ): Boolean {
        if (cancelled || completed) return false
        val lockedStamp = boundStamp
        if (lockedStamp != null && actualStamp != null && actualStamp != lockedStamp) return false
        val lockedInst = boundCardInstance
        if (lockedInst != null && cardInstanceId != null && cardInstanceId != lockedInst) return false
        if (boundStamp == null && actualStamp != null) boundStamp = actualStamp
        if (boundCardInstance == null && cardInstanceId != null) boundCardInstance = cardInstanceId
        if (startedAtMs == null) {
            startedAtMs = nowMs
            elapsed = 0L
        }
        return true
    }

    fun tick(nowMs: Long = SystemClock.uptimeMillis()): Boolean {
        if (cancelled || completed) return false
        val origin = startedAtMs ?: return false
        elapsed = (nowMs - origin).coerceAtLeast(0L)
        return true
    }

    fun complete() {
        completed = true
    }

    /**
     * RC-04 strict identity check: requires exact owner, record, photo version, destination page
     * side (`home`), optional transition token, exact bound `CardStamp` (physical page + layout
     * geometry version), and optional card instance identity.
     *
     * When a non-flight fallback return created the Landing with `stamp == null`, it can bind
     * ONLY to the single first matching visible card draw and immediately locks [boundStamp].
     * Once locked, no other page, layout, or card instance can match it.
     */
    fun matches(
        owner: String,
        id: String,
        version: String,
        home: Boolean,
        current: CardStamp?,
        transitionToken: String? = null,
        cardInstanceId: Int? = null,
    ): Boolean {
        if (cancelled || completed || current == null) return false
        if (key.owner != owner || key.record != id || key.version != version || key.home != home) {
            return false
        }
        if (transitionToken != null && key.token != transitionToken) return false
        val expectedStamp = boundStamp ?: stamp
        if (expectedStamp != null && expectedStamp != current) return false
        val lockedInst = boundCardInstance
        if (lockedInst != null && cardInstanceId != null && lockedInst != cardInstanceId) return false
        return true
    }
}
internal val LocalLanding = staticCompositionLocalOf<Landing?> { null }

/** Draw outside the photo clip. One group alpha for the rim, the short crest and their diffuse light. */
internal fun Modifier.waterEdge(
    event: Landing?,
    designWidth: Float,
    cornerRadiusPx: Float? = null,
    actualStamp: CardStamp? = null,
    cardInstanceId: Int? = null,
    isVisible: () -> Boolean = { true },
): Modifier {
    if (event == null) return this
    return drawWithCache {
        val unit = size.width / designWidth
        val inset = 2 * unit
        val requestedRadius = cornerRadiusPx ?: 21 * unit
        val radius = minOf(requestedRadius, size.minDimension / 2 - inset).coerceAtLeast(0f)
        val path = Path().apply {
            addRoundRect(inset, inset, size.width - inset, size.height - inset, radius, radius, Path.Direction.CW)
        }
        val measure = PathMeasure(path, true)
        val crest = Path()
        val pen = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            style = Paint.Style.STROKE
            strokeCap = Paint.Cap.ROUND
            strokeJoin = Paint.Join.ROUND
        }
        onDrawWithContent {
            drawContent()
            if (event.cancelled || event.completed || !isVisible()) return@onDrawWithContent
            if (!event.ensureStarted(SystemClock.uptimeMillis(), actualStamp, cardInstanceId)) return@onDrawWithContent
            val d = event.elapsed
            val a = ArrivalMotion.light(d)
            if (a > 0f && measure.length>0f) {
                val canvas = drawContext.canvas.nativeCanvas
                val pad = 6*unit
                canvas.saveLayerAlpha(-pad,-pad,size.width+pad,size.height+pad,(255*a).roundToInt())
                fun stroke(p: Path,w:Float,rgb:Int,alpha:Float) {
                    pen.color = rgb
                    pen.strokeWidth = w*unit
                    pen.alpha = (alpha*255).roundToInt()
                    canvas.drawPath(p,pen)
                }
                val length = measure.length
                val start = -ArrivalMotion.offset(d)*length
                val end = start+.17f*length
                crest.rewind()
                measure.getSegment(start,min(end,length),crest,true)
                if (end>length) measure.getSegment(0f,end-length,crest,true)
                for (step in 6 downTo 1) {
                    val opacity = .12f*exp(-step*step/12f)
                    stroke(path,3f+step,0xff20c7ba.toInt(),.8f*opacity)
                    stroke(crest,3.7f+step,0xffd6fff9.toInt(),opacity)
                }
                stroke(path,2.4f,0xff119d9a.toInt(),.72f)
                stroke(path,3f,0xffd8fff6.toInt(),.86f)
                stroke(crest,3.7f,0xffffffff.toInt(),1f)
                canvas.restore()
            }
        }
    }
}
