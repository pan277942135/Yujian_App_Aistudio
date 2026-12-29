package com.yujian.ai.ui.recognition.v3

import androidx.compose.ui.geometry.Offset

/** Bounded draw observations, never a claim of screen visibility. Track the
 * same star on each side, to avoid comparing two unrelated distances. */
internal class StarReceipts {
    private class Side {
        var id=-1
        var frames=0
        var first=Float.NaN
        var last=Float.NaN
        var closer=0
        var stamp=-1f
        var lastAlpha=0f
        fun observe(index:Int,s:Float,d:Float,alpha:Float) {
            if (id<0) id=index
            if (id!=index || stamp==s) return
            if (frames++==0) first=d else if (last>d) closer++
            last=d
            stamp=s
            lastAlpha=alpha
        }
        override fun toString()="$id/$frames/$closer/${first}..${last}px/$lastAlpha"
    }
    private val sides=Array(2) { Side() }
    fun draw(index:Int,s:Float,side:Int,at:Offset,goal:Offset?,alpha:Float,width:Float,height:Float) {
        if (goal==null || !alpha.isFinite() || alpha<=.017f || s<4170f ||
            at.x !in 0f..width || at.y !in 0f..height) return
        sides[if(side<0) 0 else 1].observe(index,s,(at-goal).getDistance(),alpha)
    }
    fun summary()="canvas id/frames/closer/range/alpha ${sides[0]} ${sides[1]} screen=unknown"
}
