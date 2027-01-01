package com.yujian.ai.ui.recognition.v3

import kotlin.math.*

/** Pose R1 on one upright, straight-alpha instance. Axes are in photo space, turns in radians. */
internal object InstancePose {
    data class Vote(
        val reason:String, val hx:Double=0.0, val hy:Double=0.0, val side:Int=0,
        val eye:Double=0.0, val tail:Double=0.0, val skin:Int=0, val fan:Int=0,
        val conflict:Boolean=false
    ) {
        val known get() = hx!=0.0 || hy!=0.0
        val turn get() = if (side==0) null else atan2(-side*hy,side*hx)
    }
    private data class End(val tail:Double,val tip:Double,val waist:Double,val eye:Double,
                           val offset:Double,val expansion:Double,val tapered:Boolean)
    private fun mid(a:DoubleArray):Double {
        if (a.isEmpty()) return 0.0
        a.sort()
        return a[a.size/2]
    }

    fun solve(p:IntArray,n:Int,expired:()->Boolean={false}):Vote {
        require(n in 1..1024 && p.size==n*n)
        val lum=FloatArray(p.size){-1f}
        val pts=IntArray(p.size)
        var count=0
        var x0=0.0
        var y0=0.0
        var xx=0.0
        var yy=0.0
        var xy=0.0
        for (i in p.indices) {
            val rgb=p[i]
            if (rgb ushr 24 < 130) continue
            val x=i%n
            val y=i/n
            pts[count++]=i
            x0+=x
            y0+=y
            xx+=x*x
            yy+=y*y
            xy+=x*y
            lum[i]=((rgb ushr 16 and 255)*.30+(rgb ushr 8 and 255)*.58+(rgb and 255)*.12).toFloat()
        }
        if (count<600) return Vote("SPARSE")
        x0/=count
        y0/=count
        xx=xx/count-x0*x0
        yy=yy/count-y0*y0
        xy=xy/count-x0*y0
        if (hypot(xx-yy,2*xy)<.34*(xx+yy)) return Vote("UNSTABLE_AXIS")
        val angle=atan2(2*xy,xx-yy)/2
        val c=cos(angle)
        val s=sin(angle)
        val us=DoubleArray(count){(pts[it]%n-x0)*c+(pts[it]/n-y0)*s}
        val vs=DoubleArray(count){-(pts[it]%n-x0)*s+(pts[it]/n-y0)*c}
        val sorted=us.copyOf().apply { sort() }
        val l=sorted[(count*.003).toInt()]
        val r=sorted[(count*.997).toInt()]
        val length=r-l
        if (length<74) return Vote("SHORT")
        fun project(u:Double,v:Double):Double {
            val x=(x0+c*u-s*v).roundToInt()
            val y=(y0+s*u+c*v).roundToInt()
            return if(x in 0 until n && y in 0 until n) lum[y*n+x].toDouble() else -1.0
        }
        fun assess(len:Int):Vote {
            fun slot(k:Int)=((us[k]-l)*len/length).toInt().coerceIn(0,len-1)
            val sizes=IntArray(len)
            for(k in us.indices) sizes[slot(k)]++
            if((3 until len-3).any { sizes[it]==0 }) return Vote("BREAK")
            val bins=Array(len){DoubleArray(sizes[it])}
            for(k in us.indices) {
                val j=slot(k)
                bins[j][--sizes[j]]=vs[k]
            }
            val widths=DoubleArray(len)
            val center=DoubleArray(len)
            for((j,b) in bins.withIndex()){
                b.sort()
                val lo=b.getOrElse((.025*b.size).toInt()){0.0}
                val hi=b.getOrElse((.975*b.size).toInt()){0.0}
                widths[j]=hi-lo+1
                center[j]=(lo+hi)/2
            }
            val trunk=mid(widths.copyOfRange((len*.325).roundToInt(),(len*.675).roundToInt()))
            if(trunk<12 || length/trunk<1.55) return Vote("SECTION")
            val bands=mutableMapOf<Int,Double>()
            for(j in (len*.25).roundToInt() until (len*.75).roundToInt()){
                fun light(dir:Int)=mid(doubleArrayOf(.24,.28,.32,.36,.4).map {
                    project(l+(j+.5)*length/len,center[j]+dir*widths[j]*it)
                }.filter{it>=0}.toDoubleArray())
                val x=light(-1)
                val y=light(1)
                if(x!=0.0 && y!=0.0) bands[j]=(x-y)/(x+y+15)
            }
            val shade=mid(bands.values.toDoubleArray())
            val consistency=bands.values.count{it*shade>0}.toDouble()/max(1,bands.size)
            val rings=generateSequence(max(1.6,trunk*.034)){it*1.25}.takeWhile{it<=trunk*.145}.map { d ->
                fun offsets(t:Double)=IntArray(16){
                    (t*d*sin(it*PI/8)).roundToInt()*n+(t*d*cos(it*PI/8)).roundToInt()
                }
                d to arrayOf(offsets(.56),offsets(1.35),offsets(1.95))
            }.toList()
            fun end(sign:Int):End? {
                val w=if(sign>0) widths.reversedArray() else widths
                fun band(i:Int,m:Int=5)=mid(w.copyOfRange((i*len/80.0).roundToInt(),((i+m)*len/80.0).roundToInt()))
                val neck=(6..21).minBy { band(it) }
                val waist=band(neck)/trunk
                val tip=(1..max(2,neck-4)).maxOf {band(it,4)}/trunk
                val expansion=tip/max(waist,.04)
                val tail=((.93-waist)/.53).coerceIn(0.0,1.0)*.24+
                    ((expansion-.96)/.285).coerceIn(0.0,1.0)*.57+
                    ((band(23,9)/trunk-waist)/.45).coerceIn(0.0,1.0)*.19
                var eye=0.0
                var eyeV=0.0
                val edge=if(sign>0) r else l
                for(k in us.indices) {
                    if(k%1024==0 && expired()) return null
                    val i=pts[k]
                    val z=(edge-us[k])*sign/length
                    if(z<.026 || z>.265 || lum[i]>120) continue
                    val x=i%n
                    val y=i/n
                    val base=max(lum[i].toDouble(),8.0)
                    for ((d,ring) in rings) {
                        if(min(min(x,y),min(n-1-x,n-1-y))<2*d) continue
                        var total=0.0
                        var good=0
                        var ok=0
                        var dark=0
                        var quiet=0
                        for(b in 0..15) {
                            val q=lum[i+ring[0][b]].toDouble()
                            val m=lum[i+ring[1][b]].toDouble()
                            val o=lum[i+ring[2][b]].toDouble()
                            val bg=max(m,o)
                            if(q<0 || bg<0) continue
                            val contrast=(bg-q)/(bg+q+15)
                            ok++
                            if(q<base*1.45+12) dark++
                            if(contrast>.19 && bg-base>13) good++
                            total+=(contrast/.61).coerceIn(0.0,1.0)
                            if(min(m,o)>base+11) quiet++
                        }
                        if(ok<9 || good<7 || dark<7) continue
                        val score=(.55*total/ok+.29*good/ok+.16*quiet/ok)*(.6+.4*ok/16)*(.65+.35*dark/ok)
                        val rank=score*(.74+.26*((.27-z)/.116).coerceIn(0.0,1.0))
                        if(rank>eye){
                            eye=rank
                            eyeV=(vs[k]-center[slot(k)])/max(1.0,widths[slot(k)])
                        }
                    }
                }
                val tapered=waist<.54 && band(1,6)<.48*trunk && band(7,6)<.62*trunk &&
                    band(18,8)>band(7,6)*1.26 && band(25,9)>band(18,8)*1.03
                return End(tail,tip,waist,eye,eyeV,expansion,tapered)
            }
            val pos=end(1) ?: return Vote("CANCEL")
            val neg=end(-1) ?: return Vote("CANCEL")
            val e=pos.eye-neg.eye
            val t=neg.tail-pos.tail
            val rear=if(t>0) neg else pos
            val front=if(t>0) pos else neg
            val strong=rear.waist<.76 && rear.expansion>1.10 && front.expansion<1.05 && abs(t)>.22
            val short=rear.waist<.55 && rear.expansion>1 && front.expansion<.90 && abs(t)>.12 && rear.tip>.30
            val fan=if(strong || short) t.sign.toInt() else 0
            val pupil=if(e>0) pos else neg
            val eye=if(max(pos.eye,neg.eye)>.67 && abs(e)>.13 &&
                !(pupil.expansion>1.15 && pupil.waist<.67)) e.sign.toInt() else 0
            if(eye*fan<0) return Vote("CONFLICT",eye=e,tail=t,conflict=true)
            if(fan==0 && eye!=0 && (!(if(eye>0) neg else pos).tapered || pupil.tapered || max(pos.eye,neg.eye)<.8))
                return Vote("EYE_ONLY",eye=e,tail=t)
            val h=if(eye!=0) eye else fan
            if(h==0) return Vote("TIE",eye=e,tail=t)
            val face=if(h>0) pos else neg
            val iris=if(eye!=0 && abs(face.offset)>.075) face.offset.sign.toInt() else 0
            val shoulder=bands.filterKeys{ (if(h>0) len-1-it else it).toDouble()/len<.45 }.values
            val light=mid(shoulder.toDoubleArray())
            val supported=light.sign==shade.sign && consistency>=.62 && abs(light)>.085 &&
                shoulder.size>=10 && shoulder.count{it*shade>0}>=.8*shoulder.size
            val skin=if(abs(shade)>.068 && consistency>=.73 || supported) shade.sign.toInt() else 0
            val up=when { iris*skin<0 -> 0; iris!=0 -> iris; else -> skin }
            return Vote(if(iris*skin<0) "BACK_CONFLICT" else "R1",c*h,s*h,-h*up,e,t,skin,fan)
        }
        val first=assess(80)
        if(first.reason=="R1" && first.known && first.side==0) {
            val votes=listOf(60,96,112).map(::assess)
            if(votes.any{it.conflict || it.reason=="CANCEL"}) return first
            val sameHead=votes.filter { it.known && it.hx*first.hx+it.hy*first.hy>.9 }
            val full=sameHead.filter { it.side!=0 && it.skin!=0 }
            return if(sameHead.size>=2 && full.size>=2 &&
                full.all { it.side==full.first().side } &&
                sameHead.all { it.side==0 || it.side==full.first().side })
                full.first().copy(reason="REBIN_DORSAL")
            else first
        }
        if(first.reason!="TIE" && first.reason!="EYE_ONLY") return first
        val votes=listOf(60,96,112).map(::assess)
        if(votes.any{it.conflict || it.reason=="CANCEL"}) return first
        val heads=votes.filter{it.fan!=0}
        if(heads.size<2 || heads.any{it.fan!=heads.first().fan}) return first
        val full=heads.filter{it.side!=0 && it.skin!=0}
        return if(full.size>=2 && heads.all{it.side==0 || it.side==full.first().side})
            full.first().copy(reason="REBIN")
        else heads.first().copy(reason="REBIN_HEAD",side=0)
    }
}
