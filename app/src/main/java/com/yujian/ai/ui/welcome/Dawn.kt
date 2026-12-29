package com.yujian.ai.ui.welcome

import android.content.Context
import android.graphics.*
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.nativeCanvas
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.positionInWindow
import androidx.compose.ui.platform.LocalContext
import androidx.lifecycle.compose.LocalLifecycleOwner
import com.yujian.ai.R
import com.yujian.ai.ui.designsystem.motion.rememberYuJianReduceMotion
import com.yujian.ai.ui.home.HomeState
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlin.math.*

internal val LocalShutter = compositionLocalOf<((Offset,Float)->Unit)?> { null }
internal val LocalDemoCapture = compositionLocalOf<Welcome?> { null }
internal val LocalDawn = compositionLocalOf<Welcome?> { null }
internal class Shutter {
    var center by mutableStateOf(Offset.Unspecified)
    var diameter by mutableFloatStateOf(0f)
    val report: (Offset,Float)->Unit = { c,d -> center=c; diameter=d }
}

internal fun Context.texture(name: String) = assets.open("welcome/$name").use {
    requireNotNull(BitmapFactory.decodeStream(it))
}
internal open class Brush {
    val paint = Paint(Paint.ANTI_ALIAS_FLAG or Paint.FILTER_BITMAP_FLAG)
    val path = Path()
    val box = RectF()
    fun ink(color: Int,alpha: Double=1.0,width: Double=0.0): Paint = paint.apply {
        this.color = color
        this.alpha = (cl(alpha)*Color.alpha(color)).toInt()
        style = if (width>0) Paint.Style.STROKE else Paint.Style.FILL
        strokeWidth = width.toFloat()
    }
    fun Canvas.image(b: Bitmap,x: Double=0.0,y: Double=0.0,w: Double=393.0,h: Double=872.0,a: Double=1.0) {
        if (a<=0) return
        box.set(x.toFloat(),y.toFloat(),(x+w).toFloat(),(y+h).toFloat())
        drawBitmap(b,null,box,ink(Color.WHITE,a))
    }
    fun Canvas.dot(x: Double,y: Double,r: Double,a: Double=1.0,color: Int=gold,width: Double=0.0) {
        drawCircle(x.toFloat(),y.toFloat(),r.toFloat(),ink(color,a,width))
    }
    fun Canvas.star(x: Double,y: Double,r: Double,a: Double) {
        dot(x,y,3*r,a*0.1)
        dot(x,y,r,a)
        drawLine((x-2*r).toFloat(),y.toFloat(),(x+2*r).toFloat(),y.toFloat(),ink(Color.WHITE,a,0.8))
        drawLine(x.toFloat(),(y-2*r).toFloat(),x.toFloat(),(y+2*r).toFloat(),paint)
    }
    val gold = 0xffffe7a4.toInt()
}

private class Sky(context: Context,normal: Boolean): Brush() {
    val night = context.texture("lake.webp")
    val day = context.assets.open("r212_dawn/r212_lake.png").use { requireNotNull(BitmapFactory.decodeStream(it)) }
    val haze = Bitmap.createBitmap(day,707,584,26,62)
    val body = context.texture("fish.png")
    val eye = context.texture("moon.png")
    val title = context.texture("title.png")
    val water = if(normal) BitmapFactory.decodeResource(context.resources,R.drawable.r205_calm) else null
    val stars = intArrayOf(184,231,268,298,326,368)
    val depths = intArrayOf(113,42,153,68,102,25)
    val dust = DoubleArray(400) { val v=sin(82.77*it+6.75)*45713.457; v-floor(v) }

    fun draw(c: android.graphics.Canvas,t: Double,target: Point,diameter: Double) = with(c) {
        val shore = 495-91*sm(250.0,588.0,t)
        val fit = (872-shore)/377
        val fade = 1-if(water==null) sm(1010.0,1360.0,t) else sm(1050.0,1310.0,t)
        saveLayerAlpha(0f,0f,393f,872f,(255*fade).toInt())
        image(night,0.0,872-872*fit,393.0,872*fit)
        val rise = sm(296.0,816.0,t)
        image(day,0.0,0.0,393.0,872*shore/404,rise)
        image(haze,sun.x-14,(sun.y-14)*shore/404,28.0,28*shore/404,rise*(1-sm(545.0,588.0,t)))
        val m = moon(t)
        for(i in 0 until 96) {
            val d = dust[i+90].pow(2.35)
            val a = (0.5+0.5*cos(t*0.001*(3+7*dust[i+301])+tau*dust[i+191])).pow(4)
            val x = m.x+(dust[i]-0.5)*(126-68*d)
            val y = shore+1+178*d
            drawLine(x.toFloat(),y.toFloat(),(x+4*dust[i]).toFloat(),y.toFloat(),ink(gold,a*(1-rise),1.0))
        }
        for(i in 0..25) {
            val s = sm(250.0+i%6*13,588.0,t)
            val x = if(i<6) stars[i].toDouble() else 161+222*dust[i]
            val y = shore+if(i<6) depths[i].toDouble() else 171*dust[i+120]
            star(mix(x,sun.x,s),mix(y,sun.y,s)-44*sin(PI*s),if(i<6) 2.5 else 1.0,
                sm(i*7.0,250.0,t)*(1-sm(633.0,690.0,t)))
        }
        val w = 379*(1+0.012*sm(0.0,420.0,t))
        image(body,198-w/2,296+8*sm(275.0,592.0,t)-w*0.436,w,w,1-sm(295.0,539.0,t))
        image(title,141.5,399.0,110.0,53.0,1-sm(248.0,442.0,t))
        val r = mix(w*56/1254,5.72,sm(310.0,588.0,t))
        image(eye,m.x-r,m.y-r,2*r,2*r,1-sm(600.0,760.0,t))
        for(i in 1..9) dot(m.x,m.y,r+i*3,0.05*sm(310.0,588.0,t)*(1-sm(633.0,760.0,t)))
        if(water!=null && t>808) {
            val h = 900*(1-sm(808.0,1190.0,t))
            path.rewind()
            path.moveTo(0f,872f)
            for(x in 0..396 step 3) path.lineTo(x.toFloat(),(h+14*sin(0.024*x+t/70)).toFloat())
            path.lineTo(396f,872f)
            save()
            clipPath(path)
            image(water)
            repeat(8) { drawLine(it*55f,h.toFloat(),it*70f,872f,ink(Color.WHITE,0.08,23.0)) }
            repeat(19) { dot(393*dust[it],h+800*dust[it+77],1+4*dust[it+90],0.53,Color.WHITE,0.8) }
            restore()
        }
        restore()
        if(t in 633.0..1150.0) for(i in 0..44) {
            val p = beam(max(633.0,t-i*3.4),target)
            val a = (1-i/45.0)*(1-sm(1020.0,1150.0,t))
            dot(p.x,p.y,4.5,a*0.45)
            if(p.y>404) star(p.x+sin(i*4.3)*i*0.62,p.y,1.3,a)
        }
        for(i in 0..1) {
            val p = wave(t,i==1)
            if(p>0 && p<1) {
                val scale = diameter/86
                val radius = (43+171*p)*scale
                val plate = water ?: day
                save()
                path.rewind()
                path.fillType=Path.FillType.EVEN_ODD
                path.addCircle(target.x.toFloat(),target.y.toFloat(),(radius+3*scale).toFloat(),Path.Direction.CW)
                path.addCircle(target.x.toFloat(),target.y.toFloat(),(radius-3*scale).toFloat(),Path.Direction.CW)
                clipPath(path)
                scale(1.035f,1.035f,target.x.toFloat(),target.y.toFloat())
                image(plate,a=(1-p)*0.68)
                restore()
                dot(target.x,target.y,radius,(1-p)*0.45,Color.WHITE,6*scale)
                dot(target.x,target.y,radius-3*scale,(1-p)*0.8,gold,scale)
            }
        }
    }
}

@Composable
internal fun Dawn(w: Welcome,anchor: Shutter,target: HomeState?,interrupt: Boolean) {
    val context = LocalContext.current
    val lifecycle = LocalLifecycleOwner.current.lifecycle
    val reduced = rememberYuJianReduceMotion()
    var origin by remember { mutableStateOf(Offset.Zero) }
    var sky by remember(target) { mutableStateOf<Sky?>(null) }
    val initial = remember { anchor }
    val ready = anchor.diameter>0 && target!=null
    LaunchedEffect(ready,interrupt,target,reduced,anchor) {
        if (interrupt || initial!==anchor) { w.release(); return@LaunchedEffect }
        if (!ready) return@LaunchedEffect
        if (!reduced) sky = withContext(Dispatchers.IO) {
            runCatching { Sky(context,target==HomeState.NORMAL) }.getOrNull()
        }
        lifecycle.frames { dt ->
            w.dawnTime += dt*1000
            val done = w.dawnTime >= (if (sky==null) 180 else 1450)
            if (done) w.release()
            !done
        }
    }
    val surface = Modifier.fillMaxSize().onGloballyPositioned { origin=it.positionInWindow() }
        .pointerInput(Unit) { awaitPointerEventScope { while(true) awaitPointerEvent().changes.forEach { it.consume() } } }
    val plate = sky
    if(plate==null || !ready) {
        androidx.compose.foundation.layout.Box(surface.then(Modifier.graphicsLayer {
            alpha = if (ready && reduced) 1f-cl(w.dawnTime/180).toFloat() else 1f
        })) { FirstFrame() }
    } else Canvas(surface) {
        val c = drawContext.canvas.nativeCanvas
        val sx = size.width/393
        val sy = size.height/872
        c.save()
        c.scale(sx,sy)
        val pos = anchor.center-origin
        plate.draw(c,w.dawnTime,Point((pos.x/sx).toDouble(),(pos.y/sy).toDouble()),(anchor.diameter/sx).toDouble())
        c.restore()
    }
}
