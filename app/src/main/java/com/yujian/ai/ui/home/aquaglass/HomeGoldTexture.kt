package com.yujian.ai.ui.home.aquaglass

import kotlin.math.*

private fun bell(x:Double)=exp(-x*x)
private fun luma(rgb:Int)=.25*(rgb shr 16 and 255)+.65*(rgb shr 8 and 255)+.10*(rgb and 255)
private fun opaque(rgb:Int)=rgb ushr 24 > 180

/** Principal axes of one sealed, upright contour. Positive longitudinal points towards the tail. */
internal class GoldAxis(val cx:Double,val cy:Double,val dx:Double,val dy:Double,
                        val length:Double,val breadth:Double,val directed:Boolean,val evidence:String) {
    fun along(x:Double,y:Double)=((x-cx)*dx+(y-cy)*dy)/length+.5
    fun across(x:Double,y:Double)=((x-cx)*dy-(y-cy)*dx)/breadth

    companion object {
        fun inspect(width:Int,pixels:IntArray):GoldAxis {
            var sx=0.0; var sy=0.0; var xx=0.0; var xy=0.0; var yy=0.0
            var n=0
            for(i in pixels.indices) if(opaque(pixels[i])) {
                val x=i%width+.5; val y=i/width+.5
                sx+=x; sy+=y; xx+=x*x; xy+=x*y; yy+=y*y; n++
            }
            require(n>400) { "EMPTY_MASK" }
            val angle=.5*atan2(2*(xy-sx*sy/n),xx-yy-(sx*sx-sy*sy)/n)
            val dx=cos(angle); val dy=sin(angle)
            var minA=Double.MAX_VALUE; var maxA=-minA
            var minB=minA; var maxB=maxA
            for(i in pixels.indices) if(opaque(pixels[i])) {
                val x=i%width+.5; val y=i/width+.5
                val a=x*dx+y*dy; val b=x*dy-y*dx
                minA=min(minA,a); maxA=max(maxA,a)
                minB=min(minB,b); maxB=max(maxB,b)
            }
            val len=maxA-minA
            val breadth=maxB-minB
            require(len>40 && breadth>10) { "SMALL_MASK" }
            val cross=IntArray(48)
            for(i in pixels.indices) if(opaque(pixels[i])) {
                val a=(i%width+.5)*dx+(i/width+.5)*dy
                cross[((a-minA)*48/len).toInt().coerceIn(0,47)]++
            }
            require(cross.all { it>0 }) { "DISCONNECTED" }
            fun evidence(reverse:Boolean):Double {
                fun section(i:Int)=cross[if(reverse) 47-i else i].toDouble()
                val neck=(5..13).minOf { (section(it-1)+section(it)+section(it+1))/3 }
                val fan=(1..5).maxOf { (section(it)+section(it+1))/2 }
                val shoulder=(27..39).map(::section).sorted()[6]
                return min(fan/neck-1.0,(shoulder/neck-1.0)*.65)
            }
            val first=evidence(false); val last=evidence(true)
            // A rounded caudal fin may not fan out much. Require independent ocular
            // evidence and a taper behind the shoulder. A dark stripe is not an iris.
            val radius=max(3,(len*.028).roundToInt())
            val height=pixels.size/width
            fun closedEye(i:Int):Boolean {
                val x=i%width; val y=i/width
                val pupil=luma(pixels[i])
                if(pupil>42 || x !in radius until width-radius || y !in radius until height-radius) return false
                val inner=max(1,radius/7)
                if(maxOf(luma(pixels[i+inner]),luma(pixels[i-inner]),
                        luma(pixels[i+inner*width]),luma(pixels[i-inner*width]))>70) return false
                fun bright(index:Int)=opaque(pixels[index]) && luma(pixels[index])>pupil+55
                for(r in radius*3/4..radius) {
                    val k=(r*.7071).roundToInt()
                    if(bright(i-r) && bright(i+r) && bright(i-width*r) && bright(i+width*r) &&
                        bright(i-k-width*k) && bright(i+k-width*k) && bright(i-k+width*k) && bright(i+k+width*k))
                        return true
                }
                return false
            }
            var nearEye=false; var farEye=false
            for(i in pixels.indices) if(opaque(pixels[i])) {
                val t=((i%width+.5)*dx+(i/width+.5)*dy-minA)/len
                if(!nearEye && t in .055.. .19) nearEye=closedEye(i)
                if(!farEye && t in .81.. .945) farEye=closedEye(i)
                if(nearEye && farEye) break
            }
            val fin=if(max(first,last)>.23 && abs(first-last)>.15) (if(first>last) -1 else 1) else 0
            val eye=when {
                nearEye && !farEye && last>.025 && cross[1]<cross[12]*.72 && cross[42]<cross[17]*.73 -> 1
                farEye && !nearEye && first>.025 && cross[46]<cross[35]*.72 && cross[5]<cross[30]*.73 -> -1
                else -> 0
            }
            val sign=if(fin!=0) fin else if(eye!=0) eye else 1
            val certain=len>1.35*breadth && (fin!=0 || eye!=0) &&
                !(nearEye && farEye) && !(nearEye && sign<0 || farEye && sign>0)
            val evidence=when {
                !certain -> "UNORIENTED_SHALLOW"
                fin!=0 -> "AXIS_PEDUNCLE"
                else -> "AXIS_IRIS_SHOULDER"
            }
            val a=(minA+maxA)*.5; val b=(minB+maxB)*.5
            return GoldAxis(a*dx+b*dy,a*dy-b*dx,dx*sign,dy*sign,len,breadth,certain,evidence)
        }
    }
}

internal object GoldDepth {
    fun zoom(p:GoldPose,u:Double,depth:Double):Double {
        val z=(p.head+(p.tail-p.head)*u)*depth*(1-.55*u)
        return 815/(815-z)
    }

    fun project(out:FloatArray,i:Int,x:Double,y:Double,axis:GoldAxis,p:GoldPose,
                depth:Double,unit:Double,lateral:Double) {
        val u=if(axis.directed) goldSmooth((axis.along(x,y)-.095)/.81) else 0.0
        val k=zoom(p,u,depth)
        val push=if(axis.directed) 10*unit*p.head*(1-u) else 0.0
        val drift=if(axis.directed) unit*(lateral*p.head*(1-u)+sin(3.14*u)*7*(p.head-p.tail)) else 0.0
        out[i]=(axis.cx+(x-axis.cx)*k-push*axis.dx+drift*axis.dy).toFloat()
        out[i+1]=(axis.cy+(y-axis.cy)*k-push*axis.dy-drift*axis.dx).toFloat()
    }
}

internal class GoldTexture(val width:Int,val height:Int,val base:IntArray,val axis:GoldAxis) {
    private class Spark(val index:Int,val phase:Double,val size:Double,val star:Boolean)
    private val phase=ShortArray(base.size)
    private val weight=FloatArray(base.size)
    private val hue=ByteArray(base.size)
    private val sparks=ArrayList<Spark>()
    val surface=base.copyOf()
    val deep=axis.breadth/axis.length>.458
    private val green=if(deep)184 else 153
    private val blue=if(deep)117 else 60
    private val unit=axis.length/710.0
    private val spans=IntArray(height*2)
    val count get()=sparks.size

    init {
        val luminance=FloatArray(base.size) { luma(base[it]).toFloat() }
        // Manhattan distance to the exterior. Keep light away from the background,
        // fins and mask edges even when thin structures cross a highlight.
        val distance=IntArray(base.size)
        for(y in 1 until height-1) for(x in 1 until width-1) {
            val i=y*width+x
            if(opaque(base[i])) distance[i]=min(distance[i-1],distance[i-width])+1
        }
        for(i in base.size-width-2 downTo width+1) {
            distance[i]=min(distance[i],min(distance[i+1],distance[i+width])+1)
        }
        val scores=DoubleArray(8)
        val stars=arrayOfNulls<Spark>(8)
        var seed=42
        fun random():Double {
            seed=1664525*seed+1013904223
            return (seed.toLong() and 0xffffffffL)/4294967296.0
        }
        val d=max(1,(unit*3).roundToInt())
        val margin=max(3,2*d)
        for(y in margin until height-margin) {
            spans[y*2]=width
            for(x in margin until width-margin) {
                val i=y*width+x
                if(distance[i]<=margin) continue
                val a=axis.along(x+.5,y+.5)
                val b=axis.across(x+.5,y+.5)
                if(abs(b)>.43 || a !in .065.. .9) continue
                val color=base[i]
                val red=color shr 16 and 255; val g=color shr 8 and 255; val blue=color and 255
                if(red>100 && red-g>27 && g-blue>10 && red-blue>62 || g>red*1.34 && g>blue*1.25) continue
                val l=luminance[i]
                val dx=luminance[i+d]-luminance[i-d]
                val dy=luminance[i+d*width]-luminance[i-d*width]
                val near=(luminance[i-d]+luminance[i+d]+luminance[i-width*d]+luminance[i+width*d])*.25
                val step=d*width*2+min(d,2)
                val slope=maxOf(0.0,(l-luminance[i+width*d+1]).toDouble(),(l-luminance[i-width-1]).toDouble(),
                    l-2*near+(luminance[i-step]+luminance[i+step])*.5)
                val facet=((slope+1.8*max(0.0,l-near))/(if(deep)54 else 74)).coerceIn(0.0,1.0)
                val texture=random()
                val ridge=(abs(dx*axis.dy-dy*axis.dx)/70).coerceAtMost(1.0)
                val m=goldSmooth((distance[i]-margin)/max(2.0,unit*13))*goldSmooth((.43-abs(b))/.11)
                val body=if(!axis.directed) .67*bell((a-.5)/.31) else if(deep)
                    .88*bell((a-.28)/.16)+.35*bell((a-.52)/.21)
                    else .85*bell((a-.29)/.24)+.34*bell((a-.58)/.23)
                val power=body*m*(.35+.65*goldSmooth((l-30)/96.0))
                val curve=if(deep) .77*(a-.32)-2.9*(a-.32).pow(2) else
                    -.36+.44*(a-.24)+.12*sin(8*a-1.9)-1.64*(a-.32).pow(2)
                val u=b*2.62+curve+.045*sin(a*91+b*38)+.16*(ridge-.5)+.22*(texture-.5)
                phase[i]=(256*u).roundToInt().toShort()
                weight[i]=(power*(.035+facet*facet*(.27+texture*.88)+.11*ridge*ridge+.024*texture*facet)).toFloat()
                hue[i]=(texture*100).toInt().toByte()
                spans[2*y]=min(spans[2*y],x)
                spans[2*y+1]=x+1
                if(facet<.52 || power<.39 || abs(u)>1.24 || !axis.directed) continue
                if(texture>.984 && sparks.size<400) sparks.add(Spark(i,u,random().pow(2),false))
                if(a<.185 || a>.75 || l<80 || distance[i]<unit*14) continue
                val group=if(a<.33 && abs(u)<.23) 0 else 1+((a-.16)*10).toInt()
                val shoulder=if(group==0) bell((a-(if(deep) .28 else .215))/.065) else 1.0
                val score=facet*power*(.6+.4*texture)*bell(u*.68)*shoulder
                if(score>scores[group]) {
                    scores[group]=score
                    stars[group]=Spark(i,u,if(group==0) 1.0 else .34+.28*texture,true)
                }
            }
        }
        val accepted=mutableListOf<Spark>()
        for(s in stars.filterNotNull()) {
            if(accepted.none { hypot((it.index%width-s.index%width).toDouble(),(it.index/width-s.index/width).toDouble())<unit*52 })
                accepted.add(s)
        }
        sparks.addAll(accepted)
    }

    fun shine(p:GoldPose):IntArray {
        if(p.gain<=0) return base
        val center=p.slide*256
        for(y in 0 until height) for(x in spans[2*y] until spans[2*y+1]) {
            val i=y*width+x
            val c=base[i]
            val dist=abs(phase[i]-center).toInt()
            val f=if(dist<352) lut[dist]*weight[i]*p.gain else 0.0
            if(f==0.0) { surface[i]=c; continue }
            val r=screen(c shr 16 and 255,232*f)
            val g=screen(c shr 8 and 255,green*f)
            val b=screen(c and 255,blue*f*(.6+hue[i]*.004)+max(0.0,f-.39)*175)
            surface[i]=(c and -0x1000000) or (r shl 16) or (g shl 8) or b
        }
        for(s in sparks) {
            val strength=bell((s.phase-p.slide)/(if(s.star).21 else .22))
            val v=if(s.star) min(1.0,1.35*strength*p.gain)*s.size else strength*p.gain*(.52+s.size)
            if(v<.03) continue
            val radius=max(1.0,unit*if(s.star) (15+39*s.size)*(.7+.3*strength) else 1.1+2.7*s.size)
            val d=ceil(radius*1.04).toInt()
            val cx=s.index%width; val cy=s.index/width
            for(y in max(0,cy-d)..min(height-1,cy+d)) for(x in max(0,cx-d)..min(width-1,cx+d)) {
                val i=y*width+x
                if(weight[i]<=0f) continue
                val dx=(x-cx).toDouble(); val dy=(y-cy).toDouble()
                val r=hypot(dx,dy)/radius
                if(r>1.04) continue
                val ray=if(s.star) {
                    val angle=(atan2(dy,dx)-.28-axisAngle)*4/PI
                    val j=angle.roundToInt()
                    val size=if(j%2==0) 1.04 else .57
                    max(0.0,1-r/size-abs(angle-j)*r*radius/max(1.0,unit*2.5))
                } else 0.0
                val core=if(s.star) bell(r/.14)+ray else bell(r*1.32)
                val halo=if(s.star) .54*bell(r/.41) else 0.0
                val old=surface[i]
                val red=add(old shr 16 and 255,v*(core*255+halo*255))
                val g=add(old shr 8 and 255,v*(core*248+halo*167))
                val b=add(old and 255,v*(core*218+halo*48))
                surface[i]=(old and -0x1000000) or (red shl 16) or (g shl 8) or b
            }
        }
        return surface
    }

    private val axisAngle=atan2(-axis.dx,axis.dy)
    private fun screen(c:Int,v:Double)=c+((255-c)*min(1.0,v/255)).roundToInt()
    private fun add(c:Int,v:Double)=min(255,c+v.roundToInt())
    private companion object {
        val lut=DoubleArray(352) { bell(it/66.0)+.14*bell(it/149.0) }
    }
}
