package com.yujian.ai.ui.home.aquaglass

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import kotlin.math.*

internal fun goldSmooth(value:Double):Double {
    val x=value.coerceIn(0.0,1.0)
    return x*x*(3-2*x)
}

internal data class GoldPose(val head:Double,val tail:Double,val gain:Double,val slide:Double) {
    companion object {
        fun at(t:Double):GoldPose {
            fun lift(delay:Int) = goldSmooth((t-120-delay)/122)*(1-goldSmooth((t-558-delay)/176))
            return GoldPose(lift(0),lift(36),goldSmooth((t-278)/85)*(1-goldSmooth((t-458)/100)),(t-418)/112)
        }
    }
}

internal data class GoldPage(val owner:String,val record:String,val client:String?,val version:String,val page:Int,val created:String="")
internal data class GoldStamp(val bitmap:Int,val generation:Int,val plan:String,val geometry:String,
                              val attempt:String?,val revision:Long?,val path:String?,val digest:String?)
internal data class GoldSwitch(val page:GoldPage,val serial:Long)

internal fun goldCentered(target:Int,current:Int,settled:Int,offset:Float,pressed:Boolean,scrolling:Boolean) =
    !pressed && !scrolling && target==current && current==settled && abs(offset)<.001f

/** Owned by one pager. Animation advances only on a successful, visible photo draw. */
internal class HomeGoldMotion(initial:String?) {
    private var serial=0L
    private var selected=initial
    private var last=0L
    private var started=0L
    private var stamp:GoldStamp?=null
    private var intent:GoldSwitch?=null
    var ticket by mutableStateOf<GoldSwitch?>(null)
        private set
    var elapsed=0.0
        private set
    var reason="INITIAL"
        private set

    fun cancel(why:String) {
        serial++
        intent=null
        ticket=null
        reason=why
    }

    fun request(page:GoldPage):GoldSwitch {
        cancel("MOVING")
        return GoldSwitch(page,serial).also { intent=it }
    }

    fun restored(id:String?) {
        if(intent==null && ticket==null) selected=id
    }

    fun settled(change:GoldSwitch,actual:GoldPage,allowed:Boolean) {
        if(change!=intent || change.serial!=serial) return
        intent=null
        val old=selected
        selected=actual.record
        if(!allowed || change.page!=actual || old==null || old==selected) {
            cancel("NO_SWITCH")
            return
        }
        stamp=null
        elapsed=0.0
        ticket=change
        reason="WAITING_PHOTO"
    }

    fun frame(change:GoldSwitch,source:GoldStamp,now:Long,ready:Boolean,readyAt:Long=0L):GoldPose? {
        if(change!=ticket) return null
        val old=stamp
        if(old!=null && ready && readyAt-started>120_000_000L && old==source) {
            cancel("PREPARATION_MISSED")
            return null
        }
        if(old!=null && old!=source) {
            // Only a late verification of this exact original can revise its framing in the hold.
            val verified=old.revision==null && source.revision!=null
            if(!verified || old.bitmap!=source.bitmap || old.generation!=source.generation ||
                old.geometry!=source.geometry || old.digest!=source.digest || now-started>120_000_000L) {
                cancel("STALE_RECEIPT")
                return null
            }
            stamp=source
            if(old.plan!=source.plan) stamp=null
        }
        if(stamp==null) {
            stamp=source
            started=now
            last=now
            elapsed=0.0
            reason="HOLD"
            return null
        }
        if(now<last || !ready && (now-started>=120_000_000L || elapsed>120)) {
            cancel("PREPARATION_MISSED")
            return null
        }
        val next=elapsed+(now-last)*1e-6
        last=now
        elapsed=boundaries.firstOrNull { elapsed<it && next>=it } ?: next
        if(elapsed>=770) cancel("COMPLETE")
        return if(elapsed>120 && elapsed<770 && ready) GoldPose.at(elapsed) else null
    }

    private companion object {
        // A long frame must still show an intermediate lift and settle, not jump from
        // the original to maximum depth or from maximum depth to the original.
        val boundaries=doubleArrayOf(120.0,181.0,278.0,418.0,558.0,646.0,770.0)
    }
}
