package com.yujian.ai.ui.recognition.v3

import kotlin.math.roundToInt

internal object R13 {
    fun ease(a: Float,b: Float,t: Float): Float {
        val x = ((t-a)/(b-a)).coerceIn(0f,1f)
        return x*x*(3-2*x)
    }
    fun ring(s: Float) = .69f*(1-ease(3600f,3860f,s))*(1-.8f*ease(0f,200f,s))*(1-.52f*ease(2200f,2450f,s))
    fun shine(s: Float) = 1-.8f*ease(0f,200f,s)+.8f*ease(3650f,3860f,s)
    fun glint(s: Float) = ease(2220f,2290f,s)*(1-ease(2290f,2420f,s))*(1-.7f*ease(2300f,2370f,s))
    fun glow(s: Float) = ease(65f,335f,(s-3860)*360/860)*(1-.88f*ease(4800f,5270f,s))*
        (1-ease(0f,155f,(s-5680)*440/520))
    fun ripple(s: Float) = .76f*ease(265f,360f,(s-3860)*360/860)*(1-ease(5210f,5520f,s))
    const val auxiliary = .46f
    fun tier(disabled: Boolean, record: Boolean, first: Boolean, trusted: Boolean) = when {
        disabled -> FishScanCelebrationTier.OFF
        !trusted -> FishScanCelebrationTier.NORMAL
        record -> FishScanCelebrationTier.RECORD
        first -> FishScanCelebrationTier.FIRST_CATCH
        else -> FishScanCelebrationTier.NORMAL
    }
    class Trace(
        s: Float,
        val head: Float = (if (s >= 1720) (s-1720)/500 else (s-720)/1000).coerceIn(0f,1f),
    ) {
        private val second = s >= 1720
        val fade = if (s < 720) 0f else 1-ease(2175f,2220f,s)
        private val warmth = ease(1720f,1800f,s)
        val coverage = if (second) 1f else head
        val base = mix(.48f,.25f)*fade
        val core = mix(.94f,.42f)*fade
        val tail = mix(108f,160f).roundToInt()
        private val stop = (head*1000).roundToInt()
        fun mix(a: Float,b: Float) = a+(b-a)*warmth
        fun forTail(draw: (Float, Float, Float, Int) -> Unit) {
            fun segment(a:Float,b:Float,z:Float,band:Int) {
                if(second) draw(1f-b,1f-a,z,band) else draw(a,b,z,band)
            }
            val extent = if (second) tail else minOf(stop,tail)
            for (i in 0 until extent step 4) {
                val step = minOf(4,extent-i)
                val hi = if (second) (stop-i+1000)%1000 else stop-i
                val z = 1-i.toFloat()/tail
                val band = i*4/tail
                if (hi < step && second) segment((hi+1000-step)/1000f,1f,z,band)
                if (hi > 0) segment(maxOf(0,hi-step)/1000f,hi/1000f,z,band)
            }
        }
    }
}
