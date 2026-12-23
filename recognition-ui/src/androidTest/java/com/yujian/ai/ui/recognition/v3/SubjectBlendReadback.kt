package com.yujian.ai.ui.recognition.v3

import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.RectF
import java.io.File
import kotlin.math.abs
import kotlin.math.roundToInt

/** Independent oracle for the retained R14 compositor. Interpolate two fully rasterized
 * endpoints on the same opaque backing, including coverage at the silhouette boundary. */
internal fun checkSubjectBlend(master: RealmMaster, output: File, scaleAt: (Int) -> Float) {
    val wet = RealmMaster::class.java.getDeclaredField("wet").run {
        isAccessible = true
        get(master) as Bitmap
    }
    val spec = master.spec
    val w = spec.width.roundToInt()
    val h = spec.height.roundToInt()
    val surface = Bitmap.createBitmap(w,h,Bitmap.Config.ARGB_8888)
    val canvas = Canvas(surface)
    val pen = Paint(Paint.FILTER_BITMAP_FLAG or Paint.ANTI_ALIAS_FLAG)
    val summary = File(output, "blend.csv")
    summary.writeText("ms,weight,pixels,mae,max,x,y,rawAlpha,negativeMax\n")
    var passed = true
    for (ms in listOf(2500,2537,2750,3050,3320,3599,3600,5900)) {
        val plan = master.world(spec.width).bounce(spec.centroid, scaleAt(ms))
        val box = plan.map(spec.fish)
        val dst = RectF(box.left,box.top,box.right,box.bottom)
        val weight = RealmSpec.wet(ms.toFloat())
        fun read(bitmap: Bitmap?): IntArray {
            surface.eraseColor(0xff204060.toInt())
            if (bitmap == null) master.subject(canvas,plan,weight)
            else canvas.drawBitmap(bitmap,null,dst,pen)
            return IntArray(w*h).also { surface.getPixels(it,0,w,0,0,w,h) }
        }
        val rawPixels = read(master.raw)
        val wetPixels = read(wet)
        val actual = read(null)
        var count = 0
        var total = 0L
        var peak = -1
        var at = 0
        var negative = 0
        for (i in actual.indices) {
            val x = i%w
            val y = i/w
            if (x < box.left-1 || x > box.right+1 || y < box.top-1 || y > box.bottom+1) {
                actual[i] = 0
                continue
            }
            count++
            var error = 0
            for (shift in 0..16 step 8) {
                val a = rawPixels[i] ushr shift and 255
                val b = wetPixels[i] ushr shift and 255
                val expected = (a+(b-a)*weight).roundToInt()
                val delta = abs((actual[i] ushr shift and 255)-expected)
                total += delta
                error = maxOf(error,delta)
                // A deliberately swapped endpoint must be detectable.
                negative = maxOf(negative,abs((if (weight < .5f) b else a)-expected))
            }
            if (error > peak) { peak = error; at = i }
            actual[i] = android.graphics.Color.rgb(minOf(255,error*32),0,0)
        }
        val mean = total/(3.0*count)
        val x = at%w
        val y = at/w
        val u = ((x+.5f-dst.left)*master.raw.width/dst.width()).toInt().coerceIn(0,master.raw.width-1)
        val v = ((y+.5f-dst.top)*master.raw.height/dst.height()).toInt().coerceIn(0,master.raw.height-1)
        val alpha = master.raw.getPixel(u,v) ushr 24
        summary.appendText("$ms,$weight,$count,$mean,$peak,$x,$y,$alpha,$negative\n")
        surface.setPixels(actual,0,w,0,0,w,h)
        File(output,"difference-$ms.png").outputStream().use { check(surface.compress(Bitmap.CompressFormat.PNG,100,it)) }
        if (mean >= 2 || peak > 6 || ((weight == 0f || weight == 1f) && peak != 0)) passed = false
        if (weight == 0f && negative <= 6) passed = false
    }
    surface.recycle()
    check(passed) { "Inspect blend.csv and independent endpoint heat maps" }
}
