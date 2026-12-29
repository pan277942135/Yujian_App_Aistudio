package com.yujian.ai.ui.recognition.v3

import androidx.compose.ui.geometry.Offset
import org.junit.Assert.*
import org.junit.Test
import kotlin.math.abs

class MotionHeadingTest {
    private val w=240
    private val h=90
    private val old=SwimEvidence.Decision(null,"BODY_NARROW_OR_BROKEN","")
    private fun fish(eye:Boolean=true,other:Boolean=false,bridge:Boolean=false,taper:Boolean=false)=IntArray(w*h) { i ->
        val x=i%w
        val y=i/w
        val radius=when {
            bridge && x==100 -> 0
            x<166 -> 30
            taper -> 15-(x-166)/6
            x<210 -> 11
            else -> 23
        }
        when {
            abs(y-45)>radius -> 0
            abs(y-38)<=1 && ((eye && abs(x-24)<=1) || (other && abs(x-222)<=1)) -> 0xff070708.toInt()
            else -> 0xffa0adbb.toInt()
        }
    }
    private fun review(mask:IntArray,prior:SwimEvidence.Decision=old) =
        MotionHeading.review(BodyProfile(w,h,mask,robust=true),mask,Offset(1f,0f),prior)

    @Test fun independentEyeAndOccupiedPosteriorSurviveSilhouetteRejection() {
        val input=fish()
        val original=input.clone()
        assertEquals(-1f,requireNotNull(review(input).axis).x,0f)
        assertArrayEquals(original,input)
        val mirror=IntArray(input.size) { input[it/w*w+w-1-it%w] }
        assertEquals(1f,requireNotNull(review(mirror).axis).x,0f)
        assertEquals(-1f,requireNotNull(review(fish(taper=true)).axis).x,0f)
    }

    @Test fun ambiguityConflictsOrThreadBridgesMustNotGuessAHead() {
        assertSame(old,review(fish(eye=false)))
        assertSame(old,review(fish(other=true)))
        assertSame(old,review(fish(bridge=true)))
        val conflict=old.copy(reason="TAIL_CONFLICT")
        assertSame(conflict,review(fish(),conflict))
    }
}
