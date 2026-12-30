package com.yujian.ai.ui.recognition.v3

import android.graphics.*
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import kotlin.math.*

/** A low-frequency environment sampled once from the true four edges, never a mirrored image. */
class EdgePlate internal constructor(val backdrop: Bitmap?, val feathers: List<Pair<RectF,Paint>>) {
    val paint = Paint(Paint.FILTER_BITMAP_FLAG)
}

@Composable
fun rememberEdge(bitmap: Bitmap?, plan: PhotoDisplayPlan?): EdgePlate? =
    remember(bitmap,plan?.planId) {
        if (bitmap == null || bitmap.isRecycled || plan?.immersive == null) return@remember null
        val image = plan.imageDrawRect
        val w = plan.heroRect.width
        val h = plan.heroRect.height
        val k = w/393
        val guard = plan.immersive.protection.reduceOrNull(FishBox::union)
        if (image.left <= .01 && image.top <= .01 && image.right >= w-.01 && image.bottom >= h-.01)
            return@remember EdgePlate(null,emptyList())
        val edge = Bitmap.createBitmap(84,84,Bitmap.Config.ARGB_8888)
        Canvas(edge).drawBitmap(bitmap,null,RectF(0f,0f,84f,84f),Paint(Paint.FILTER_BITMAP_FLAG))
        // An integral image lets the filter widen smoothly away from the original.
        val sums = Array(3) { IntArray(85*85) }
        for (y in 1..84) for (x in 1..84) {
            val rgb = edge.getPixel(x-1,y-1)
            val index = y*85+x
            for (channel in 0..2) {
                val sum = sums[channel]
                sum[index] = ((rgb ushr (16-channel*8)) and 255) +
                    sum[index-1] + sum[index-85] - sum[index-86]
            }
        }
        fun average(sum: IntArray,x: Int,y: Int,r: Int): Float {
            val l = max(x-r,0)
            val t = max(y-r,0)
            val b = min(y+1+r,84)
            val right = min(x+1+r,84)
            return (sum[b*85+right]-sum[t*85+right]-sum[b*85+l]+sum[t*85+l]).toFloat()/((b-t)*(right-l))
        }
        val colors = IntArray(142*142)
        for (i in colors.indices) {
            val x = (i%142+.5f)*w/142
            val y = (i/142+.5f)*h/142
            val sx = ((x-image.left)*84/image.width).toInt().coerceIn(0,83)
            val sy = ((y-image.top)*84/image.height).toInt().coerceIn(0,83)
            val distance = hypot(x-x.coerceIn(image.left,image.right),y-y.coerceIn(image.top,image.bottom))
            val a = (distance/(k*102)).coerceIn(0f,1f)
            val r = (2+distance/(k*3)).toInt().coerceAtMost(20)
            colors[i] = Color.rgb((average(sums[0],sx,sy,r)*(1-a)+131*a).toInt(),
                (average(sums[1],sx,sy,r)*(1-a)+215*a).toInt(),
                (average(sums[2],sx,sy,r)*(1-a)+214*a).toInt())
        }
        val plate = Bitmap.createBitmap(colors,142,142,Bitmap.Config.ARGB_8888)
        val fade = mutableListOf<Pair<RectF,Paint>>()
        fun band(x: Float,y: Float,dx: Float,dy: Float) {
            if (max(abs(dx),abs(dy)) < 1) return
            val box = if (dy == 0f) RectF(min(x,x+dx),0f,max(x,x+dx),h) else RectF(0f,min(y,y+dy),w,max(y,y+dy))
            fade += box to Paint().apply {
                shader = LinearGradient(x,y,x+dx,y+dy,Color.BLACK,Color.TRANSPARENT,Shader.TileMode.CLAMP)
                xfermode = PorterDuffXfermode(PorterDuff.Mode.DST_OUT)
            }
        }
        val left = guard?.left?.toFloat()?.times(k) ?: w
        val right = guard?.right?.toFloat()?.times(k) ?: 0f
        val top = guard?.top?.toFloat()?.times(k) ?: h
        val bottom = guard?.bottom?.toFloat()?.times(k) ?: 0f
        if (image.left > 0) band(image.left,0f,(left-image.left).coerceIn(0f,k*17),0f)
        if (image.right < w) band(image.right,0f,-(image.right-right).coerceIn(0f,k*17),0f)
        if (image.top > 0) band(0f,image.top,0f,(top-image.top).coerceIn(0f,k*22))
        if (image.bottom < h) band(0f,image.bottom,0f,-(image.bottom-bottom).coerceIn(0f,k*38))
        EdgePlate(plate,fade)
    }

fun drawImmersiveOriginal(canvas: Canvas, photo: Bitmap, plan: PhotoDisplayPlan, edge: EdgePlate?) {
    val box = plan.imageDrawRect
    val to = RectF(box.left,box.top,box.right,box.bottom)
    val paint = edge?.paint ?: Paint(Paint.FILTER_BITMAP_FLAG)
    val bounds = RectF(0f,0f,plan.heroRect.width,plan.heroRect.height)
    edge?.backdrop?.let { canvas.drawBitmap(it,null,bounds,paint) }
    val layer = if (!edge?.feathers.isNullOrEmpty()) canvas.saveLayer(bounds,null) else null
    canvas.drawBitmap(photo,null,to,paint)
    edge?.feathers?.forEach { (rect,gradient) -> canvas.drawRect(rect,gradient) }
    if (layer != null) canvas.restoreToCount(layer)
}
