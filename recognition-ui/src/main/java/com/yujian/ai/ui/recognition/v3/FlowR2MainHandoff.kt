package com.yujian.ai.ui.recognition.v3

import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import kotlin.math.min

/** One measured destination for both the native ink painter and the form's exclusion region. */
internal fun inkDestination(unit:Float,aspect:Float,shutter:Offset,target:Offset,width:Float,h:Float):Rect {
    val w=min(249f*unit,117f*unit*aspect)
    val pose=FishScanHandoffTrack.inkPose((h*390f/465f).coerceAtMost(390f),shutter.x,shutter.y,
        target.x,target.y,width/w.coerceAtLeast(1f))
    val half=w*pose.scale*.5f
    return Rect(pose.centerX-half,pose.centerY-half/aspect,pose.centerX+half,pose.centerY+half/aspect)
}

internal fun inkBounds(pixels:IntArray,width:Int):Rect {
    var left=width
    var right=0
    var top=pixels.size/width
    var bottom=0
    for(i in pixels.indices) if(pixels[i] ushr 24>0) {
        left=minOf(left,i%width)
        right=maxOf(right,i%width+1)
        top=minOf(top,i/width)
        bottom=maxOf(bottom,i/width+1)
    }
    return if(left>=right) Rect.Zero else Rect(left.toFloat(),top.toFloat(),right.toFloat(),bottom.toFloat())
}

/** No Compose state changes from draw callbacks. Each viewport has its own receipt. */
internal class FlowR2MainMeasurements {
    val epoch=android.os.SystemClock.elapsedRealtimeNanos()
    var last:FlowR2VisualFrame?=null
    val fields=mutableMapOf<String,FlowR2VisualField>()
    fun field(value:FlowR2VisualField) {
        if(value.epoch==epoch) fields[value.id]=value
    }
}
