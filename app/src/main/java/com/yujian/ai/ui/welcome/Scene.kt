package com.yujian.ai.ui.welcome

import android.content.Context
import android.graphics.*
import kotlin.math.*

internal class Kit(ctx: Context) {
    val fish = listOf("bass","mandarin","grass").map { ctx.texture("$it.webp") }
    val edges = fish.map { bitmap ->
        val top = mutableListOf<Point>()
        val bottom = mutableListOf<Point>()
        for(i in 0..56) {
            val u = i/56.0
            val x = min(bitmap.width-1,(u*bitmap.width).roundToInt())
            fun opaque(y: Int) = Color.alpha(bitmap.getPixel(x,y))>157
            val y = (0 until bitmap.height).firstOrNull(::opaque) ?: continue
            top.add(Point(u,y.toDouble()/bitmap.height))
            bottom.add(Point(u,(bitmap.height-1 downTo y).first(::opaque).toDouble()/bitmap.height))
        }
        top+bottom.reversed()
    }
    val aqua = ctx.texture("aqua.webp")
    val sheet = ctx.texture("water.webp")
    val mark = ctx.texture("mark.webp")
    val lens = ctx.texture("lens.webp")
    val first = BitmapFactory.decodeResource(ctx.resources,com.yujian.ai.R.drawable.startup_lake)
}
internal class World(ctx: Context,i: Int) {
    val sky = ctx.texture("sky$i.webp")
    val water = ctx.texture("water$i.webp")
    val coat = ctx.texture("coat"+listOf("00","01","10","00","01")[i]+".png")
    val tint = Color.parseColor(listOf("#0e7869","#126989","#51612e","#21786a","#22477a")[i])
    val scale = 631.0/(1440-listOf(297,266,318,312,306)[i])
    val offset = (393-960*scale)*listOf(0.19,0.69,0.20,0.15,0.60)[i]
    val surface = 1440*scale-631
    val place = listOf("溪谷天光","雪峰蓝湖","芦湾落金","荷塘听雨","月照石潭")[i]
}

internal class Photo(kit: Kit,lake: World,val id: Shot,reduced: Boolean) {
    val image = Bitmap.createBitmap(786,1744,Bitmap.Config.ARGB_8888)
    val mask = Bitmap.createBitmap(786,1744,Bitmap.Config.ARGB_8888)
    val rim: List<Point>
    val tail: Point
    init {
        val renderer = Scene(kit,id.fish)
        val pose = if(reduced) swimming(id.chosen,4.55,1.22) else swimming(id.chosen,id.hit,id.exposure)
        renderer.render(Canvas(image).apply { scale(2f,2f) },lake,pose,if(reduced) 1.22 else id.exposure,reduced,id.seed)
        renderer.body(Canvas(mask).apply { scale(2f,2f) })
        rim = kit.edges[id.fish].map { renderer.mesh.point(it.x,it.y) }
        tail = renderer.mesh.point(0.95,if(id.fish==1) 0.707 else 0.46)
    }
}

internal class Scene(private val kit: Kit,private val fish: Int): Brush() {
    val mesh = FishMesh(fish)
    private val pearl = RadialGradient(0f,0f,1f,0xfffffaed.toInt(),0x00fffaed,Shader.TileMode.CLAMP)
    private fun Canvas.intro(t: Double,reduced: Boolean) {
        val out = 1-sm(0.84,1.18,t)
        image(kit.first,a=out)
        if(reduced) return
        for(i in 0 until 73) {
            val r = (i*47%73)/73.0
            val k = sm(0.29,0.81+0.13*r,t)
            val x = mix(266+(r-0.5)*115,286.0,k)
            val y = mix(512.0+i*31%87,234.0,k)
            val a = (0.58+0.42*sin(1.3*i+5*t))*out
            if(i%6==1) star(x,y,1+r*2.9,a) else dot(x,y,0.84,a)
        }
        val q = sq(sm(0.48,1.15,t))
        val peak = sm(0.53,0.967,t)*(1-sm(0.91,1.39,t))
        save()
        translate(286f,233f)
        scale((16+1270*q).toFloat(),(19+1460*q).toFloat())
        ink(Color.WHITE,peak*1.61)
        paint.shader=pearl
        drawCircle(0f,0f,1f,paint)
        paint.shader=null
        restore()
    }

    private fun Canvas.sheet(t: Double,a: Double) {
        image(kit.sheet,-33.0,332.0,465.0,224.0,0.57*a)
        repeat(3) { i ->
            val k=(i/3.0+t*0.24)%1
            ring(196.5,465.0,36+170*k,0.82*sin(PI*k)*a)
        }
    }

    private val navy = 0xff043c40.toInt()
    private val waterPath = Path()
    private val segment = Path()
    private val measure = PathMeasure()
    private val shine = PorterDuffXfermode(PorterDuff.Mode.SRC_ATOP)
    private val bounds = Rect()
    private val ripple = RectF()
    private fun Canvas.label(s: String,x: Double,y: Double,size: Double,color: Int=navy,a: Double=1.0) {
        ink(color,a)
        paint.textAlign=Paint.Align.CENTER
        paint.textSize=size.toFloat()
        drawText(s,x.toFloat(),(y+size*0.34).toFloat(),paint)
    }
    private fun Canvas.panel(x: Double,y: Double,w: Double,h: Double,r: Double,a: Double,color: Int=Color.WHITE) {
        box.set(x.toFloat(),y.toFloat(),(x+w).toFloat(),(y+h).toFloat())
        drawRoundRect(box,r.toFloat(),r.toFloat(),ink(color,a))
    }
    fun body(c: Canvas,a: Double=1.0) {
        for(i in 0..1) {
            val side = if(i==0) 1-mesh.near else mesh.near
            c.drawBitmapMesh(kit.fish[fish],56,30,mesh.skins[side],0,mesh.colors[side],0,ink(Color.WHITE,a))
        }
    }
    private fun Canvas.ring(x: Double,y: Double,r: Double,a: Double) {
        ripple.set((x-r).toFloat(),(y-r*0.16).toFloat(),(x+r).toFloat(),(y+r*0.16).toFloat())
        drawOval(ripple,ink(Color.WHITE,a,1.1))
        drawArc(ripple,15f,97f,false,ink(gold,a,1.6))
    }
    private fun Canvas.line(a: Point,b: Point,bow: Double,wet: Boolean,t: Double) {
        val length = max(1.0,hypot(a.x-b.x,a.y-b.y))
        val x = (a.x+b.x)/2+2*bow*(a.y-b.y)/length
        val y = (a.y+b.y)/2+2*bow*(b.x-a.x)/length
        path.rewind()
        path.moveTo(a.x.toFloat(),a.y.toFloat())
        path.quadTo(x.toFloat(),y.toFloat(),b.x.toFloat(),b.y.toFloat())
        drawPath(path,ink(navy,0.58,1.06))
        drawPath(path,ink(Color.WHITE,if(wet) 0.44 else 0.65,0.53))
        measure.setPath(path,false)
        val k = ((0.5+0.45*sin(t*3))*measure.length).toFloat()
        segment.rewind()
        measure.getSegment(k,k+5f,segment,true)
        drawPath(segment,ink(Color.WHITE,0.91,0.8))
    }
    private fun Canvas.gear(lake: World,t: Double,e: Double,h: Double) {
        val q = tackle(t,e,mesh.mouth,h)
        val f = q.foot
        if(f.y>q.entry.y && q.source.y<q.entry.y) {
            line(q.source,q.entry,q.bend,false,t)
            line(q.entry,f,q.bow,true,t)
        } else line(q.source,f,q.bend,false,t)
        line(f,q.bait,q.bow,true,t)
        dot(q.bait.x,q.bait.y,2.5,1.0,0xffcd6227.toInt())
        var depth = f.y-h
        repeat(3) { depth=f.y-h-waver(f.x+tan(q.tilt)*depth,t) }
        val x=f.x+tan(q.tilt)*depth
        val y=f.y-depth
        val touches = depth in 0.0..(108*cos(q.tilt))
        if(touches) ring(x,y,11+3*sin(t*4),0.42)
        for(wet in 0..1) {
            save()
            if(wet==1) clipPath(waterPath) else {
                @Suppress("DEPRECATION")
                clipPath(waterPath,Region.Op.DIFFERENCE)
            }
            translate(f.x.toFloat()+wet*0.62f,f.y.toFloat())
            rotate(Math.toDegrees(q.tilt).toFloat())
            image(lake.coat,-7.0,-109.0,14.0,112.0,if(wet==1) 0.76 else 1.0)
            drawLine(-0.4f,-97f,-0.4f,-18f,ink(Color.WHITE,0.26+0.15*sin(t*4),0.49))
            restore()
        }
        dot(f.x,f.y,1.55,1.0,navy,0.67)
        if(touches) {
            ring(x,y,4.0,0.84)
            for(at in listOf(1.632,1.768,4.216,4.439)) {
                val p=cl((t-at)/0.74)
                if(p>0 && p<1) ring(x,y,5+p*43,1-p)
            }
        }
    }
    fun render(c: Canvas,lake: World,p: Pose,e: Double,reduced: Boolean,seed: Int=0) = with(c) {
        val t=p.t
        val h=waterLevel(t,e)
        mesh.pose(p)
        image(lake.sky)
        waterPath.rewind()
        waterPath.moveTo(-2f,940f)
        for(i in -2..396 step 3) waterPath.lineTo(i.toFloat(),(h+waver(i.toDouble(),t)).toFloat())
        waterPath.lineTo(396f,940f)
        waterPath.close()
        save()
        clipPath(waterPath)
        val left=lake.offset+3*sin(t*0.68)
        image(lake.water,left,h-lake.surface,960*lake.scale,1440*lake.scale)
        if(!reduced) {
            repeat(10) { i ->
                val y=h+i*3.6
                save()
                clipRect(0f,y.toFloat(),393f,y.toFloat()+4)
                image(lake.water,left+1.9*sin(i*0.7+t*2),h-lake.surface,960*lake.scale,1440*lake.scale)
                restore()
            }
            repeat(72) { i ->
                val y=h+(i*47+seed.and(127)+872-t*13%872)%872
                dot(i*109%393+4*sin(i+t),y,0.8+0.5*sin(i*4.0),0.36,Color.WHITE)
            }
        }
        restore()
        drawPath(waterPath,ink(navy,0.46,4.0))
        drawPath(waterPath,ink(Color.WHITE,0.86,1.3))
        if(t<0.92) {
            val background = 1-sm(0.18,0.92,t)
            image(kit.aqua,a=background)
            sheet(t,background)
        }
        if(!reduced && t<1.42) ring(196.5,461.0,189*sm(0.08,1.42,t),1-t/1.42)
        for(pass in 0..1) {
            if(pass==1) {
                if(!reduced && e==0.0 && t>0.51) {
                    val tail=mesh.tail
                    repeat(21) { i ->
                        val k=(t*1.17+i*0.419)%1
                        dot(tail.x+cos(p.yaw)*(k*51+5)+sin(i*9.0)*14,tail.y-k*60+cos(i*3.0)*12,
                            if(i%6==1) 2.1 else 0.86,sm(0.12,0.24,k)*(1-k)*0.64,Color.WHITE)
                    }
                }
                body(c)
                if(e in 0.01..0.84) drawPath(waterPath,ink(lake.tint,0.21))
                if(t>=1.322) gear(lake,t,e,h)
            }
            if(!reduced && e in 0.36..1.95) {
                val base=waterLevel(t,0.54)
                repeat(70) { i ->
                    val dt=e-0.39-(i%11)*0.018
                    val y=base+475*dt*dt-(165+i*127%382)*dt
                    if(dt>0 && y<base) dot(196.5+(i*37%419-209)*dt+sin(i+pass.toDouble())*37,y,
                        0.6+i%5*0.37,0.73,Color.WHITE)
                }
                ring(p.x,h,35+85*e,0.64)
            }
        }
    }
    private fun Canvas.button(y: Double,t: Double,lift: Boolean,reduced: Boolean) {
        val period = if(lift) 1.65 else 1.81
        val phase = max(0.0,t-if(lift) 4.55 else 1.12)/period
        val gain = (if(lift) 0.118 else 0.096)*(if(phase>1.9) 0.5 else 1.0)
        val r = 48*(1+if(reduced) 0.0 else gain*(0.5-0.5*cos(tau*phase)).pow(1.4))
        val lens = if(lift) 0.0 else sm(0.49,1.125,t)
        val a = if(lift) sm(4.32,4.55,t) else 1.0
        dot(196.5,y,r,0.52*a,Color.WHITE)
        dot(196.5,y,r-2,0.93*a,gold,1.7)
        label("↑",196.5,y,51.0,navy,a*(1-lens))
        image(kit.lens,196.5-r,y-r,r*2,r*2,lens)
    }

    private fun Canvas.highlight(photo: Photo,p: Double,pop: Double=1.0) {
        save()
        scale(pop.toFloat(),pop.toFloat(),196.5f,368f)
        saveLayer(0f,0f,393f,872f,null)
        image(photo.mask)
        if(p>0 && p<1) {
            val pen=ink(gold,0.62,24.0)
            pen.xfermode=shine
            val x=(p*590-98).toFloat()
            drawLine(x+145,0f,x-150,872f,pen)
            pen.xfermode=null
        }
        restore()
        restore()
    }

    private fun Canvas.recognition(photo: Photo,t: Double,l: Layout,reduced: Boolean) {
        if(!reduced) {
            dot(196.5,l.by,490*cl(t/0.47),1-cl(t/0.47),Color.WHITE,5.0)
            dot(196.5,l.by,380*cl((t-0.06)/0.41),1-cl(t/0.47),gold,3.0)
            panel(0.0,0.0,393.0,872.0,0.0,0.28*(1-sm(0.0,0.14,t)))
            val points=photo.rim
            if(t in 0.519..1.67) highlight(photo,sm(0.519,1.67,t))
            repeat(2) { k ->
                val p=sm(if(k==0) 0.14 else 0.21,if(k==0) 1.77 else 1.83,t)
                path.rewind()
                for(i in 0..(p*(points.size-1)).toInt()) {
                    val q=points[if(k==0) i else points.lastIndex-i]
                    if(i==0) path.moveTo(q.x.toFloat(),q.y.toFloat()) else path.lineTo(q.x.toFloat(),q.y.toFloat())
                }
                drawPath(path,ink(if(k==0) gold else Color.WHITE,1-sm(1.47,1.83,t),1.4))
            }
            repeat(72) { i ->
                val from=points[i*points.size/72]
                val q=from.to(photo.tail,sm(0.74+i*0.008,1.69,t))
                    .to(Point(151.0+i%15*6, l.by-130+i%9*4),sm(1.69,2.08+i*0.003,t))
                star(q.x,q.y,0.85+i%3*0.46,sm(0.51,1.36,t)*(1-sm(2.08,2.33,t)))
            }
        }
        label(names[fish],196.5,l.by-114,49.0,gold,sm(1.69,2.33,t)*(1-sm(2.94,3.17,t)))
    }

    private fun Canvas.album(d: Demo,l: Layout,photo: Photo,lake: World,reduced: Boolean) {
        val t=d.time
        val age=if(d.stage==Stage.LAND) t-1.04 else 3.0
        val p=when(d.stage) {
            Stage.FULL -> 0.0
            Stage.CLOSE -> sm(0.0,0.46,t)
            Stage.LAND -> sm(0.015,1.04,t)
            else -> 1.0
        }
        val k=if(reduced && p>0) 1.0 else p
        image(kit.aqua)
        image(kit.mark,24.0,l.cap+47,77.0,36.0)
        val count=sm(0.0,0.31,age)
        listOf("鱼获","鱼种","记录天数").forEachIndexed { i,s ->
            val x=76.5+i*120
            label("0",x,l.cap+130,26.0,navy,1-count)
            label("1",x,l.cap+130,26.0,navy,count)
            label(s,x,l.cap+161,13.2)
        }
        label("我的鱼获",66.0,l.cap+208,19.6)
        label("全部 〉",346.0,l.cap+208,14.1)
        val sc=l.card
        panel(196.5-149*sc,l.top-4,298*sc,401*sc,30*sc,0.76)
        label(names[fish],196.5-96*sc,l.top+365*sc,19.5*sc)
        label(lake.place+" · 示例",196.5+74*sc,l.top+365*sc,13.5*sc)
        button(l.by,1.81,false,true)
        label("拍照识鱼",196.5,l.by+66,16.0)
        label("↺",52.0,l.by,34.0)
        val w=mix(393.0,289*sc,k)
        val h=mix(872.0,344*sc,k)
        val x=(393-w)/2
        val y=k*l.top-22*sin(PI*k)
        val crop=145*k
        val height=min(872-crop,h*393/w)
        save()
        box.set(x.toFloat(),y.toFloat(),(x+w).toFloat(),(y+h).toFloat())
        path.rewind()
        path.addRoundRect(box,(28*k).toFloat(),(28*k).toFloat(),Path.Direction.CW)
        clipPath(path)
        bounds.set(0,(crop*2).toInt(),786,((crop+height)*2).toInt())
        drawBitmap(photo.image,bounds,box,ink(Color.WHITE))
        restore()
        if(!reduced && d.stage==Stage.LAND && age in 0.067..1.448) {
            save()
            translate(x.toFloat(),y.toFloat())
            scale((w/393).toFloat(),(h/height).toFloat())
            translate(0f,-145f)
            highlight(photo,sm(0.464,1.448,age),1+0.052*sin(PI*cl((age-0.067)/0.534)))
            restore()
        }
        if(k==1.0) {
            panel(196.5+83*sc,l.top+13*sc,48*sc,24*sc,12*sc,0.52,navy)
            label("示例",196.5+107*sc,l.top+25*sc,12.3*sc,Color.WHITE)
        }
        if(d.stage==Stage.FULL) {
            label(names[fish],196.5,l.by-37,38.7,gold)
            label(lake.place+" · 示例",196.5,l.by+19,15.2,Color.WHITE)
        }
    }

    fun frame(c: Canvas,d: Demo,lake: World?,photo: Photo?,reduced: Boolean,l: Layout) = with(c) {
        save()
        drawColor(navy)
        translate(l.x.toFloat(),l.y.toFloat())
        scale(l.scale.toFloat(),l.scale.toFloat())
        val t=d.time
        when(d.stage) {
            Stage.INTRO,Stage.PICK,Stage.CHOOSE -> {
                image(kit.aqua)
                sheet(if(reduced) 0.0 else t,1.0)
                image(kit.mark,144.5,116.0+l.cap,104.0,69.54)
                label("拍照识鱼，记录每一条鱼",196.5,211+l.cap,17.2)
                val change=if(d.stage==Stage.CHOOSE) sm(0.0,0.28,t) else sm(d.changed,d.changed+0.2,t)
                if(change<1) image(kit.fish[d.previous],38.5,307.0,316.0,158.0,1-change)
                mesh.pose(pickerPose(if(reduced) 0.0 else if(d.stage==Stage.CHOOSE) d.chosen+t else if(d.stage==Stage.INTRO) 0.0 else t))
                body(c,change)
                label("‹",119.0,l.name,34.0)
                label("›",274.0,l.name,34.0)
                label(names[fish],196.5,l.name,31.8)
                repeat(3) {
                    val x=23.0+118*it
                    panel(x,l.row,110.0,118.0,24.0,if(it==fish) 0.87 else 0.35)
                    image(kit.fish[it],x+6,l.row+16,98.0,49.0)
                    label(names[it],x+55,l.row+87,16.6)
                }
                if(d.stage==Stage.INTRO) intro(t,reduced)
            }
            Stage.SWIM,Stage.JUMP,Stage.ID -> {
                val lift=d.stage==Stage.SWIM
                val e=if(lift) 0.0 else if(d.stage==Stage.JUMP) t else d.exposure
                val h=if(lift) t else d.hit
                if(d.stage==Stage.ID && photo!=null) {
                    image(photo.image)
                    recognition(photo,t,l,reduced)
                } else if(lake!=null) {
                    val sampleH = if(!reduced) h else if(lift && h<4.2) 3.98 else 4.55
                    val sampleE = if(!reduced || lift) e else 1.22
                    render(c,lake,swimming(d.chosen,sampleH,sampleE),sampleE,reduced,d.seed)
                    if(d.stage!=Stage.ID) button(l.by,t,lift,reduced)
                } else {
                    image(kit.aqua)
                    mesh.pose(pickerPose(d.chosen))
                    body(c)
                }
            }
            else -> if(photo!=null && lake!=null) album(d,l,photo,lake,reduced) else image(kit.aqua)
        }
        restore()
    }
}
