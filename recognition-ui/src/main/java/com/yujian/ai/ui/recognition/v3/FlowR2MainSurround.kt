package com.yujian.ai.ui.recognition.v3

import android.graphics.*

/** The existing Aqua Glass layer remains untouched. Apply the fade only to the
 * chosen artwork, in stage UV space, never to the photo or shared canvas. */
internal class FlowR2MainSurround(source:Bitmap, view:ScanViewport, art:Bitmap?=null) {
    private val window=RectF(0f,0f,view.width,view.height)
    private val layer=art?.let {
        val clamp=Shader.TileMode.CLAMP
        val texture=BitmapShader(it,clamp,clamp).apply {
            setLocalMatrix(Matrix().apply { setScale(view.width/art.width,view.height/art.height) })
        }
        val fade=LinearGradient(0f,0f,0f,view.height,
            intArrayOf(Color.BLACK,0xee000000.toInt(),0x11000000,Color.TRANSPARENT),
            floatArrayOf(980f/1536,1050.2f/1536,1185.4f/1536,1240f/1536),clamp)
        val ambient=Bitmap.createScaledBitmap(source,9,9,true)
        val color=ambient.getPixel(2,1)
        if (ambient!==source) ambient.recycle()
        val reflection=RadialGradient(view.width*.17f,view.height*.22f,view.width,
            (color and 0xffffff) or 0x0c000000, color and 0xffffff,clamp)
        val field=ComposeShader(texture,reflection,PorterDuff.Mode.SRC_ATOP)
        Paint(Paint.FILTER_BITMAP_FLAG or Paint.DITHER_FLAG).apply {
            shader=ComposeShader(field,fade,PorterDuff.Mode.DST_IN)
        }
    }
    fun draw(c:Canvas) { layer?.let { c.drawRect(window,it) } }
}
