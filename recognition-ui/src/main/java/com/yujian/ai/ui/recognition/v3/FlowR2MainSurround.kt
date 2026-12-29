package com.yujian.ai.ui.recognition.v3

import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.LinearGradient
import android.graphics.Paint
import android.graphics.RadialGradient
import android.graphics.RectF
import android.graphics.Shader

/** The photo and the existing Aqua Glass water are never baked into this small optical layer. */
internal class FlowR2MainSurround(source: Bitmap, view: ScanViewport) {
    private val layer=Bitmap.createBitmap(174,384,Bitmap.Config.ARGB_8888)
    private val paint=Paint(Paint.FILTER_BITMAP_FLAG)
    private val window=RectF(0f,0f,view.width,view.height)

    init {
        val c=Canvas(layer)
        c.scale(layer.width/694f,layer.height/1536f)
        val p=Paint(Paint.ANTI_ALIAS_FLAG)
        val clamp=Shader.TileMode.CLAMP
        p.shader=LinearGradient(0f,0f,0f,1270f,intArrayOf(0xff021a25.toInt(),0xff052e35.toInt(),
            0xff164750.toInt(),0xff2a6570.toInt(),0xff70c9c7.toInt(),0xffa2e5e0.toInt()),
            floatArrayOf(0f,.39f,.79f,.86f,.96f,1f),clamp)
        c.drawRect(0f,0f,694f,1536f,p)
        val tiny=Bitmap.createScaledBitmap(source,9,9,true)
        fun halo(x:Float,y:Float,r:Float,rgb:Int,alpha:Int) {
            p.shader=RadialGradient(x,y,r,(alpha shl 24) or (rgb and 0xffffff),Color.TRANSPARENT,clamp)
            c.drawCircle(x,y,r,p)
        }
        halo(103f,295f,825f,tiny.getPixel(2,1),54)
        halo(694f,660f,680f,tiny.getPixel(7,4),41)
        if(tiny!==source) tiny.recycle()
        halo(40f,895f,580f,0x3aada9,41)
        repeat(5) { j ->
            val save=c.save()
            c.translate(460+j*49f,-47f)
            c.rotate(Math.toDegrees(.51+j*.02).toFloat())
            c.scale(.047f+j*.006f,1f)
            halo(0f,156f,846f,0x95eced,12)
            c.restoreToCount(save)
        }
        p.shader=LinearGradient(0f,980f,0f,1240f,intArrayOf(Color.BLACK,0xee000000.toInt(),0x11000000,0),
            floatArrayOf(0f,.27f,.79f,1f),clamp)
        p.xfermode=android.graphics.PorterDuffXfermode(android.graphics.PorterDuff.Mode.DST_IN)
        c.drawRect(0f,0f,694f,1536f,p)
        p.xfermode=null
        halo(126f,1262f,303f,0x7bfff2,48)
        layer.prepareToDraw()
    }
    fun draw(c:Canvas)=c.drawBitmap(layer,null,window,paint)
}
