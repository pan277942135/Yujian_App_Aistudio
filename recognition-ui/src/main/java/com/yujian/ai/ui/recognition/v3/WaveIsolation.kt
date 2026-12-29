package com.yujian.ai.ui.recognition.v3

import java.util.BitSet
import kotlin.math.ceil
import kotlin.math.floor

/** Project complete excluded source footprints, not just field sample centres. */
internal object WaveIsolation {
    fun project(excluded:BitSet,rawWidth:Int,rawHeight:Int,w:Int,h:Int,
                left:Float,top:Float,right:Float,bottom:Float):BooleanArray? {
        if (excluded.isEmpty) return null
        require(rawWidth>0 && rawHeight>0 && w>0 && h>0 && right>left && bottom>top)
        require(excluded.length().toLong()<=rawWidth.toLong()*rawHeight)
        val dx=(right-left)/rawWidth
        val dy=(bottom-top)/rawHeight
        val mask=BooleanArray(w*h)
        // Source runs preserve thin filaments even on a very coarse field. Expand
        // the projection for the filter footprint in the frozen photograph.
        var i=excluded.nextSetBit(0)
        while (i>=0) {
            val row=i/rawWidth
            val end=minOf(excluded.nextClearBit(i),(row+1)*rawWidth)
            val x0=floor(left+(i%rawWidth)*dx).toInt()-1
            val x1=ceil(left+(end-row*rawWidth)*dx).toInt()+1
            val y0=floor(top+row*dy).toInt()-1
            val y1=ceil(top+(row+1)*dy).toInt()+1
            val start=x0.coerceIn(0,w)
            val stop=x1.coerceIn(0,w)
            for (y in maxOf(0,y0) until minOf(h,y1)) mask.fill(true,y*w+start,y*w+stop)
            i=excluded.nextSetBit(end)
        }
        return mask
    }

    fun source(mask:BooleanArray?,dst:Int,refracted:Int) =
        if (mask!=null && (mask[dst] || mask[refracted])) dst else refracted
}
