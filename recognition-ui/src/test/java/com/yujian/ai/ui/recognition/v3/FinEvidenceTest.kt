package com.yujian.ai.ui.recognition.v3

import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import org.junit.Assert.*
import org.junit.Test
import kotlin.math.*

class FinEvidenceTest {
    @Test fun isolatedRayCannotMaskAnIntrusionOrDisconnectedForeground() {
        val w=400
        val h=180
        val raw=IntArray(w*h)
        for (x in 0 until w) for (y in (if(x in 151..209) 46 else 30)..149)
            raw[y*w+x]=0xff908880.toInt()
        val p=BodyProfile(w,h,raw,robust=true)
        val gaps=listOf(BodyProfile.Gap(-1,150,210,16,true))
        val source=IntArray(w*h) { 0xff397878.toInt() }
        fun eligible()=TrunkEvidence.natural(p,raw,source,gaps)
        assertTrue(eligible())
        for (x in 160..163) source[(44-(x-160))*w+x]=0xffeeeeee.toInt()
        assertTrue(eligible())
        source[42*w+177]=0xffc67f60.toInt()
        assertFalse(eligible())
        source[42*w+177]=0xff397878.toInt()
        raw[15*w+184]=0xff454545.toInt()
        assertFalse(eligible())
        raw[15*w+184]=0
        for (x in 170..190) for (y in 32..44) source[y*w+x]=0xffeeeeee.toInt()
        assertFalse(eligible())
    }

    @Test fun recoveryCoversAllSourceCornersUntilRegistration() {
        for (size in listOf(1f,40f,173.3f,752f)) {
            val bound=(size*.5f+2f)/ReturnField.extent(size)
            assertTrue(2f*bound*bound<1f)
        }
        assertEquals(1f,ReturnField.coverage(0f),0f)
        assertEquals(1f,ReturnField.coverage(220f),0f)
        for (h in 220..251) assertTrue(ReturnField.coverage(h.toFloat())>ReturnField.coverage(h+1f))
        assertEquals(0f,ReturnField.coverage(252f),0f)
        assertEquals(0f,ReturnField.coverage(315f),0f)
    }

    @Test fun cachedVerticesMatchDirectMappingIncludingTrimAndReturn() {
        val box=Rect(240f,520f,460f,1020f)
        val head=Offset(.16f,-sqrt(1f-.16f*.16f))
        for (route in listOf("left","center","right")) {
            val path=requireNotNull(Swim.evaluate(box,720f,1220f,route,5680f,head,8f).first)
            val points=FloatArray((path.columns+1)*(path.rows+1)*2)
            for (pad in listOf(0f,.024f)) {
                val grid=path.Grid(pad,pad*.5f)
                for (i in 0..118) {
                    val time=3860f+i*17.8f
                    val frame=path.frame(box,time,((time-5680f)*440f/520f).coerceAtLeast(0f))
                    grid.write(frame,points)
                    var n=0
                    for (y in 0..path.rows) for (x in 0..path.columns) {
                        val uv=Offset(x.toFloat()/path.columns*(1+2*pad)-pad,
                            y.toFloat()/path.rows*(1+pad)-pad*.5f)
                        val exact=path.point(uv,frame)
                        assertEquals(exact.x,points[n++],.0003f)
                        assertEquals(exact.y,points[n++],.0003f)
                    }
                }
            }
        }
    }

    @Test fun colourRampRequiresTwoContinuousShouldersAndAStableInterior() {
        fun ramp(k:Int)=when {
            k<=0 -> 0xffec9050.toInt()
            k==1 -> 0xffbc9167.toInt()
            else -> 0xff8c917c.toInt()
        }
        assertEquals(2,BodyRepair.edgeRamp({ _,k -> ramp(k) },8))
        assertEquals(0,BodyRepair.edgeRamp({ x,k -> ramp(if(x==1) 3 else k) },8))
        assertEquals(0,BodyRepair.edgeRamp({ _,k -> ramp(if(k==12) 0 else k) },8))
        assertEquals(0,BodyRepair.edgeRamp({ _,_ -> ramp(1) },8))
    }

    @Test fun projectedFinsNeedAnIntactTrunkRealIrisAndASeparateFan() {
        fun inspect(reverse: Boolean, fault: String): SwimEvidence.Decision {
            val w=500
            val h=200
            val raw=IntArray(w*h)
            val photo=IntArray(w*h) { 0xff292629.toInt() }
            for (i in raw.indices) {
                val x=if (reverse) 499-i%w else i%w
                val y=i/w-100
                val half=when {
                    x<35 -> 10+x
                    x<310 -> 45
                    x<360 -> 45-(x-310)/2
                    x<385 || fault=="fan" -> 20
                    x<420 -> 20+(x-385)/2
                    else -> 37-(x-420)*35/80
                }
                val fin=x in 100..119 || x in 170..190
                if (fault=="intrusion" && x in 135..160 && y< -45) photo[i]=0xffa57756.toInt()
                if (abs(y)>half && !(fin && y in -88..0)) continue
                if (fault=="broken" && x==152 && y==0 || fault=="cut" && x in 130..150 && y< -10) continue
                val r=(x-42).toDouble().pow(2)+(y-9).toDouble().pow(2)
                val tail=(x-433).toDouble().pow(2)+(y-7).toDouble().pow(2)
                val c=when {
                    fault=="stripe" && x in 40..44 -> 0xff404040.toInt()
                    fault in listOf("stripe","blank") -> 0xffc68831.toInt()
                    r<7 || fault=="both" && tail<7 -> 0xff404055.toInt()
                    r<35 || fault=="both" && tail<35 -> 0xffe9dcba.toInt()
                    else -> 0xffc68831.toInt()
                }
                photo[i]=c
                raw[i]=c
            }
            val p=BodyProfile(w,h,raw)
            val gaps=listOf(if(reverse) BodyProfile.Gap(-1,329,380,43,false) else BodyProfile.Gap(-1,119,170,43,false))
            return FinEvidence.inspect(p,raw,photo,gaps)
        }
        for (reverse in listOf(false,true)) {
            val clean=inspect(reverse,"")
            assertEquals(clean.toString(),if(reverse) 1f else -1f,requireNotNull(clean.axis) { clean.toString() }.x,.01f)
            for (fault in listOf("broken","cut","stripe","blank","both","intrusion","fan"))
                assertNull(fault,inspect(reverse,fault).axis)
        }
    }

    @Test fun compactReturnPreservesHeadingSpeedAndRealTailResidual() {
        val source=Rect(240f,520f,460f,1020f)
        val head=Offset(.16f,-sqrt(1f-.16f*.16f))
        val result=Swim.evaluate(source,720f,1220f,"right",5680f,head,8f)
        val path=requireNotNull(result.first) { result.second }
        var last=path.frame(source,3920f,0f)
        var maxTail=0f
        for (i in 1..192) {
            val pose=path.frame(source,3920f+1630f*i/192,0f)
            val d=pose.center-last.center
            val vx=pose.c*head.x-pose.s*head.y
            val vy=pose.s*head.x+pose.c*head.y
            assertTrue(d.x*vx+d.y*vy>.82f*d.getDistance())
            assertTrue(abs(pose.angle-last.angle)*192/1.63f<=3.701f)
            maxTail=max(maxTail,abs(path.tailResidual(pose)))
            last=pose
        }
        assertTrue(maxTail>4f)
        assertEquals(360f,last.center.x,.01f)
    }

    @Test fun repairedFlankNeedsOriginalEyeBeforePlanning() {
        for (withEye in listOf(true,false)) {
            val raw=IntArray(400*100) { i ->
                val x=i%400
                val y=i/400-50
                val half=when {
                    x<54 -> 32-x/3
                    x<70 -> 14
                    x<123 -> 14+(x-70)/2
                    x<365 -> 40
                    else -> 405-x
                }
                when {
                    abs(y)>half || x in 186..210 && y>26 -> 0
                    withEye && (x-356)*(x-356)+(y+11)*(y+11)<10 -> -0x1000000
                    else -> 0xff968348.toInt()
                }
            }
            val photo=IntArray(raw.size) { i ->
                if (raw[i]!=0) raw[i] else if (i%400 in 186..210) 0xffc33a21.toInt() else 0xff152638.toInt()
            }
            val p=BodyProfile(400,100,raw)
            val display=raw.clone()
            val changes=BodyRepair.correct(p,photo,display,true)
            val review=RepairReview.check(p,raw,photo,display,changes)
            assertTrue(review.toString(),review.safe && review.texture>0)
            val heading=SwimEvidence.inspect(p,raw)
            assertEquals(heading.toString(),withEye,heading.axis!=null)
            heading.axis?.let {
                val route=Swim.evaluate(Rect(170f,420f,550f,530f),720f,1150f,"center",7280f,it,0f)
                assertNotNull(route.second,route.first)
            }
        }
    }
}
