package com.yujian.ai.ui.recognition.v3

/** One display clock. Time spent waiting for an actual Canvas submission never buys a skipped beat. */
internal class FlowClock(start:Long, private val duration:Int, turnMs:Int=640) {
    private val stretch = maxOf(640,turnMs)/640.0
    private val stops = (listOf(360,720,915,1220,1690,1720,1820,1970,2205,2220,2290,2300,
        2420,2900,3022,3420,3600,3860,4080,4120,4170,4450,4720,4810) +
        listOf(3448,3850,4013,4090,4250,4410,4460,4490,4690,4850,5120,5330,5430,5540,
            5680,5828,5928,6025,6045,6099,6145,6200).map { duration-6200+it })
        .distinct().sorted()
    private var last=start
    private var debt=0.0
    // Estimate actual foreground cadence. A single late callback cannot shift the estimate.
    private var period=16.6667
    private var intervals=0
    private var slow=0
    private var pending=false
    private var stop=0
    var position=0L
        private set
    fun advance(now:Long, submitted:Boolean):Long {
        val dt=(now-last).coerceAtLeast(0).toDouble()
        last=maxOf(now,last)
        if(position>=duration) return position
        if(!submitted) {
            // A repeated wait must not accumulate elapsed time. A submit recorded at the
            // same timestamp still represents one frame, including on software renderers.
            pending=true
            debt=0.0
            if(dt>100) slow++
            return position
        }
        if(dt>0) {
            if(dt>maxOf(100.0,period*3)) slow++ else {
                slow=0
                period=if(intervals++==0) dt.coerceIn(4.0,48.0)
                    else (period*.875+dt.coerceIn(4.0,48.0)*.125)
            }
        }
        val step=when {
            slow>=3 -> 48.0
            dt>maxOf(100.0,period*3) || pending && dt==0.0 -> period
            else -> minOf(dt,48.0)
        }
        pending=false
        debt+=step
        val ratio=if(position in 4080L until 4720L) stretch else 1.0
        val advance=minOf((debt/ratio).toLong(),48L,stops[stop]-position)
        position+=advance
        debt=(debt-advance*ratio).coerceIn(0.0,period)
        if(position==stops[stop].toLong()) stop++
        return position
    }
}

/** Canvas observations, scoped to this composition. No image, account or file identifiers. */
internal class FlowDraws {
    var submitted=-1L
    var prelude=-1L
    private val first=LongArray(19){-1L}
    private val last=LongArray(19)
    private val count=IntArray(19)
    fun record(index:Int,ms:Long) {
        if(first[index]>=0 && last[index]==ms) return
        if(first[index]<0) first[index]=ms
        last[index]=ms
        count[index]++
    }
    fun summary()=listOf("photo","edge","converge","scan","slow","fast","scale","wave","rebound","body",
        "cyan","ink","full","handoff","photoReturn","final","gold","charge","dissolve").mapIndexed { i,name ->
            "$name=${first[i]}..${last[i]}/${count[i]}"
        }.joinToString(" ")
}

/** Only foreground time counts against the layout watchdog. Preparation has its own cancellation. */
internal class FlowLaunch(private val began: Long) {
    enum class Wait { PHOTO, MASK, TAIL, NAME, FORM, PAUSED }
    fun missing(photo: Boolean, mask: Boolean, tailResolved: Boolean, name: Boolean,
                form: Boolean, resumed: Boolean): Wait? = when {
        !resumed -> Wait.PAUSED
        !photo -> Wait.PHOTO
        !mask -> Wait.MASK
        !tailResolved -> Wait.TAIL
        !name -> Wait.NAME
        !form -> Wait.FORM
        else -> null
    }
    fun remaining(now:Long)=(30_000L-(now-began)).coerceIn(0L,30_000L)
    fun stalled(now: Long, reason: Wait) = reason != Wait.PAUSED && now - began >= 30_000L
}
