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
internal class FlowDraws(private val watch:RevealWatch?=null) {
    var serial=0L
        private set
    var submittedView:ScanViewport?=null
        private set
    var submitted=-1L
        private set
    private var current:ScanViewport?=null
    private var epoch=0
    private var at=0L
    private var area=androidx.compose.ui.geometry.Rect.Zero
    private val marks=Array(19) { arrayOfNulls<Mark>(3) }
    private val observations=IntArray(19)
    private val history=Array(19) { ArrayList<Mark>(16) }
    private data class Mark(val s:Long,val wall:Long,val epoch:Int,
        val bounds:androidx.compose.ui.geometry.Rect,val alpha:Float?,val clip:Boolean)
    fun begin(view:ScanViewport,visible:androidx.compose.ui.geometry.Rect) {
        if (view!=current) {
            epoch++
            current=view
        }
        at=android.os.SystemClock.uptimeMillis()
        area=visible
    }
    fun submit(s:Long,view:ScanViewport) {
        submittedView=view
        submitted=s
        serial++
        watch?.draw()
    }
    fun report(key:String) {
        if (!com.yujian.ai.recognition.ui.BuildConfig.DEBUG) return
        for (i in marks.indices) if (observations[i]>0)
            V131.note(key,"draw.$i" to marks[i].joinToString(),"samples.$i" to observations[i])
        V131.note(key,"occlusion" to "UNKNOWN","screen" to "UNKNOWN","drawUnits" to "logicalMs uptimeMs px alpha")
    }
    var prelude=-1L
    private val first=LongArray(19){-1L}
    private val last=LongArray(19)
    private val count=IntArray(19)
    fun record(index:Int,ms:Long,bounds:androidx.compose.ui.geometry.Rect=area,alpha:Float?=null) {
        if(first[index]>=0 && last[index]==ms) return
        if (com.yujian.ai.recognition.ui.BuildConfig.DEBUG && !bounds.isEmpty && alpha!=0f) {
            val window=current?.window ?: area
            val exposed=bounds.intersect(window)
            if (!exposed.isEmpty) {
                val m=Mark(ms,at,epoch,exposed,alpha,exposed!=bounds)
                val slots=marks[index]
                if (slots[0]==null) slots[0]=m
                // Keep at most 16 actual interior observations per action. Thin
                // the past evenly, without ever synthesizing a middle pose.
                val samples=history[index]
                val n=observations[index]
                val prior=slots[2]
                if (prior!=null && n>1) {
                    if (samples.size==16) for (j in 15 downTo 1 step 2) samples.removeAt(j)
                    if (n<=16 || n%Integer.highestOneBit(n/8)==0) samples.add(prior)
                    val goal=(requireNotNull(slots[0]).s+ms)/2
                    slots[1]=samples.minByOrNull { kotlin.math.abs(it.s-goal) }
                }
                slots[2]=m
                observations[index]++
            }
        }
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
