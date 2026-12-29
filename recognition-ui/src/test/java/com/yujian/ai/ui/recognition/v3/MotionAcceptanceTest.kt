package com.yujian.ai.ui.recognition.v3

import androidx.compose.ui.geometry.Offset
import kotlin.math.*
import org.junit.Assert.*
import org.junit.Test

/** Evaluator for aligned video points, never invoked by recognition. The expected
 * class must be fixed before inspection. Lights and shutter fish are not samples. */
internal object MotionAcceptance {
    data class Observation(
        val s:Int, val pts:Long, val visible:Boolean, val trunk:Offset, val submitted:Offset,
        val actual:Offset, val rigid:Offset, val normal:Offset, val background:Offset,
        val forbiddenDrift:Float, val angle:Float, val heading:Offset?, val genuine:Boolean=true,
    )
    data class Report(val status:String,val range:Float,val reversals:Int,val freeze:Long,
                      val centerDrift:Float,val forward:Float,val net:Float)
    fun assess(expected:CaptureMotion, adopted:CaptureMotion, frames:List<Observation>,
               width:Float,length:Float,error:Float):Report {
        require(width>0 && length>0 && error.isFinite() && error>=0)
        val samples=frames.filter { it.s in 4720 until 7280 }
        val start=samples.firstOrNull()
        if (start==null || samples.any { !it.visible || !it.genuine } ||
            samples.map { (it.s-4720)/512 }.distinct().size<5 ||
            samples.zipWithNext().any { (a,b) -> b.pts<=a.pts || b.s<a.s })
            return Report("MISSING_EVIDENCE",Float.NaN,0,-1,Float.NaN,Float.NaN,Float.NaN)
        var sign=0
        var turns=0
        var prior=0f
        var change=start.pts
        var longest=0L
        var forward=0f
        var drift=0f
        var trunk=start.trunk-start.background
        var failure:String?=if (expected!=adopted) "WRONG_ROUTE" else null
        val bends=samples.map { f ->
            val p=f.trunk-f.background
            val d=p-trunk
            trunk=p
            val v=f.actual-f.rigid
            val bend=v.x*f.normal.x+v.y*f.normal.y
            drift=max(drift,(p-(start.trunk-start.background)).getDistance())
            if (!bend.isFinite() || !drift.isFinite() || !f.angle.isFinite() ||
                !f.forbiddenDrift.isFinite() || f.normal.getDistance() !in .999f..1.001f)
                failure="MISSING_EVIDENCE"
            if ((f.trunk-f.submitted).getDistance()>2f) failure="TRAJECTORY"
            if ((f.background-start.background).getDistance()>1f) failure="FRAMING"
            if (expected==CaptureMotion.SWIM) {
                val axis=f.heading
                if (axis==null || axis.getDistance() !in .999f..1.001f) failure="NO_HEADING"
                else {
                    val step=d.x*axis.x+d.y*axis.y
                    if (d.getDistance()>error && step<=0f) failure="BACKWARDS"
                    forward+=max(0f,step)
                }
            } else if (expected==CaptureMotion.PHOTO_FLEX) {
                if (f.forbiddenDrift>error) failure="FORBIDDEN_MOTION"
            } else if (drift>error || abs(f.angle-start.angle)*length/2>error) failure="RIGID_MOTION"
            longest=max(longest,f.pts-change)
            if (abs(bend-prior)>error) { prior=bend; change=f.pts }
            if (abs(bend)>error) {
                val next=if (bend>0f) 1 else -1
                if (sign!=0 && sign!=next) turns++
                sign=next
            }
            bend
        }
        val net=(trunk-(start.trunk-start.background)).getDistance()
        val span=bends.max()-bends.min()
        val status=failure ?: when {
            span<=2*error -> "NO_MEASURABLE_BEND"
            turns<2 -> "NO_RETURN"
            expected==CaptureMotion.SWIM && (min(net,forward)<.05f*width ||
                span<max(3f,.015f*length)) -> "SHORT_SWIM"
            else -> "TRACE_ONLY"
        }
        return Report(status,span,turns,longest,drift,forward,net)
    }
}

class MotionAcceptanceTest {
    private val origin=Offset(120f,210f)
    private val cruise=List(128) { i ->
        val base=origin+Offset(i*.5f,0f)
        MotionAcceptance.Observation(4720+i*20,i*20L,true,base,base,
            base+Offset(0f,6f*sin(i*.13f)),base,Offset(0f,1f),Offset.Zero,0f,0f,Offset(1f,0f))
    }
    private val local=cruise.map { it.copy(trunk=origin,submitted=origin,rigid=origin,
        actual=origin+(it.actual-it.rigid),heading=null) }
    private fun status(frames:List<MotionAcceptance.Observation>,expected:CaptureMotion=CaptureMotion.SWIM,
                       adopted:CaptureMotion=expected) =
        MotionAcceptance.assess(expected,adopted,frames,694f,300f,.25f).status

    @Test fun requireTheRequestedClassAndAnActualReturn() {
        assertEquals("TRACE_ONLY",status(cruise))
        for (kind in listOf(CaptureMotion.IN_PLACE,CaptureMotion.PHOTO_FLEX)) {
            assertEquals("TRACE_ONLY",status(local,kind))
            assertEquals("WRONG_ROUTE",status(local,kind,CaptureMotion.STILL))
            assertEquals("NO_MEASURABLE_BEND",status(local.map { it.copy(actual=it.rigid) },kind))
            assertEquals("NO_RETURN",status(local.map { it.copy(actual=it.rigid+Offset(0f,abs(it.actual.y-origin.y))) },kind))
        }
        assertEquals("FORBIDDEN_MOTION",status(local.map { it.copy(forbiddenDrift=2f) },CaptureMotion.PHOTO_FLEX))
        assertEquals("RIGID_MOTION",status(cruise,CaptureMotion.IN_PLACE))
        assertEquals("NO_HEADING",status(local))
    }
    @Test fun rejectFlaresFixedMeshesOcclusionNoiseAndCameraMotion() {
        assertEquals("MISSING_EVIDENCE",status(cruise.take(80)))
        assertEquals("MISSING_EVIDENCE",status(cruise.map { it.copy(visible=it.s!=5040) }))
        assertEquals("MISSING_EVIDENCE",status(cruise.map { it.copy(genuine=false) }))
        assertEquals("NO_MEASURABLE_BEND",status(cruise.map { it.copy(actual=it.rigid) }))
        assertEquals("FRAMING",status(local.map { it.copy(background=Offset((it.s-4720)*.02f,0f)) },CaptureMotion.PHOTO_FLEX))
        assertEquals("BACKWARDS",status(cruise.map { it.copy(heading=Offset(-1f,0f)) }))
    }
}
