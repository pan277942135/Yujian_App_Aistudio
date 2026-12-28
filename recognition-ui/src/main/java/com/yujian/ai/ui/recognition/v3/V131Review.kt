package com.yujian.ai.ui.recognition.v3

import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Paint
import androidx.compose.ui.geometry.Offset

internal fun V131.review(key:String,p:BodyProfile,raw:IntArray,output:IntArray,changes:BodyRepair.Changes,
                          vote:DorsalVote.Result?) {
    if (options(key)?.inspect!=true) return
    fun bitmap(data:IntArray)=Bitmap.createBitmap(data,p.width,p.height,Bitmap.Config.ARGB_8888)
    val visible=raw.clone()
    val marks=raw.clone()
    val sampling=output.clone()
    for (i in raw.indices) {
        if(raw[i]<0 && output[i]!=raw[i]) {
            visible[i]=0
            marks[i]=0xffff872d.toInt()
        }
        if(changes.support?.get(i)==true) sampling[i]=0xff14dcda.toInt()
        if(output[i]<0 && output[i]!=raw[i]) sampling[i]=0xffff872d.toInt()
    }
    fun edge(data:IntArray,mask:IntArray,color:Int) {
        for(i in mask.indices) if(mask[i]<0 && (i<p.width || i>=mask.size-p.width ||
            i%p.width==0 || i%p.width==p.width-1 || mask[i-1]>=0 || mask[i+1]>=0 ||
            mask[i-p.width]>=0 || mask[i+p.width]>=0)) data[i]=color
    }
    edge(marks,visible,0xff28e7d1.toInt())
    layer(key,4,bitmap(marks))
    layer(key,5,bitmap(visible))
    layer(key,6,bitmap(sampling))
    layer(key,8,bitmap(output))
    val axis=Bitmap.createBitmap(p.width,p.height,Bitmap.Config.ARGB_8888)
    val c=Canvas(axis)
    c.drawBitmap(bitmap(raw),0f,0f,null)
    if(vote!=null) {
        val brush=Paint(Paint.ANTI_ALIAS_FLAG).apply { color=0xffffd46c.toInt();strokeWidth=2f }
        fun line(a:Offset?,b:Offset?) { if(a!=null && b!=null) c.drawLine(a.x,a.y,b.x,b.y,brush) }
        line(vote.nose,vote.neck)
        line(vote.back,Offset(p.width*.5f,p.height*.5f))
        listOfNotNull(vote.nose,vote.neck,vote.eye,vote.back).forEach { c.drawCircle(it.x,it.y,5f,brush) }
    }
    layer(key,7,axis)
}

internal fun V131.Snapshot.annotated(step:Int):Bitmap? {
    val src=images[if(step==2) 0 else step-1] ?: return null
    if(step!=2 && step!=3) return src
    val copy=src.copy(Bitmap.Config.ARGB_8888,true) ?: return null
    val c=Canvas(copy)
    val pen=Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style=Paint.Style.STROKE
        strokeWidth=3f
        textSize=28f
    }
    if(step==2) for(d in boxes) {
        val box=d.box
        pen.color=if(d==primary) 0xffffb331.toInt() else 0xff2adddf.toInt()
        c.drawRect(box.x1*c.width,box.y1*c.height,box.x2*c.width,box.y2*c.height,pen)
        c.drawText("%.3f".format(d.confidence),box.x1*c.width,box.y1*c.height+32,pen)
    }
    if(step==3) {
        val w=c.width
        val h=c.height
        val pixels=IntArray(w*h)
        src.getPixels(pixels,0,w,0,0,w,h)
        pen.color=-1
        for(i in pixels.indices) if(pixels[i]<0 && (i<w || i>=pixels.size-w || i%w==0 ||
            i%w==w-1 || pixels[i-1]>=0 || pixels[i+1]>=0 || pixels[i-w]>=0 || pixels[i+w]>=0))
            c.drawPoint(i%w+.5f,i/w+.5f,pen)
        val s=master?.spec
        if(primary!=null && s!=null) {
            pen.color=0xffff9556.toInt()
            com.yujian.ai.ai.subject.segmentation.MagicTouchPromptMapper.map(primary.box,primary.confidence,
                s.uprightWidth,s.uprightHeight).points.forEach {
                c.drawCircle(it.x*s.uprightWidth-s.cut.left,it.y*s.uprightHeight-s.cut.top,5f,pen)
            }
        }
    }
    return copy
}
