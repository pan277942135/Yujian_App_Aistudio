package com.yujian.ai.ui.recognition.v3

import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import kotlin.math.*

/** The subject, material, shadow and optical anchors share one deformed UV frame. */
internal class Swim private constructor(
    private val source: Rect, private val axis: Offset, private val ratio: Float,
    val route: String, val handoff: Float, private val path: Array<Pose>, private val cruise:Cruise?=null, private val drift:Float=0f,
    private val driftDecorated:Boolean=true
) {
    private data class Cruise(val turn:Float,val lane:Float,val travel:Float,val sign:Float,val amplitude:Float,
                              val start:Offset, val visible:Rect, val inner:Rect, val decorated:Boolean,
                              val body:Span, val settle:Float, val dive:Float=0f, val target:Float?=null)
    private data class Span(val tail:Float, val head:Float) {
        val size get() = head-tail
    }
    val turnDurationMs = turnDuration(cruise?.turn ?: 0f)
    val stationary get()=route=="IN_PLACE" || route=="DRIFT"
    val holdBend get()=min(.045f*(cruise?.body?.size ?: length),.22f*min(source.width,source.height))
    private val unsigned get()=route=="IN_PLACE" || route=="CURRENT"
    val decorationAllowed get() = cruise?.decorated ?: driftDecorated
    private data class Pose(val center: Offset, val angle: Float)
    private val arcStart=SwimRouteR2.arc(2.10)
    private val arcEnd=SwimRouteR2.arc(6.42)
    private val normal = Offset(-axis.y,axis.x)
    private val length = abs(axis.x)*source.width + abs(axis.y)*source.height
    val columns = if (abs(axis.x) > .3f) 48 else 10
    val rows = if (abs(axis.y) > .3f) 48 else 10

    internal class Frame(
        val center: Offset, val scale: Float, val angle: Float,
        val wave: Float, val phase: Float
    ) {
        fun amplitude(factor:Float) = Frame(center,scale,angle,wave*factor,phase)
        val c = cos(angle)
        val s = sin(angle)
    }

    fun frame(base: Rect, time: Float, register: Float): Frame {
        if (drift>0f) return Frame(base.center,base.width/source.width,0f,
            drift*TailWater.ease(3860f,4550f,time)*(1f-smooth(register/220f)),
            (time-3860f)/165f)
        val pos:Offset
        val angle:Float
        val progress:Float
        if (cruise!=null) {
            // All consumers use S. Only its rate changes during the actual turn.
            progress=((time-3860f)/(handoff-3860f)).coerceIn(0f,1f)
            val u=((time-TURN_END)/(handoff-TURN_END)).coerceIn(0f,1f)
            // Four strokes, two thrusts per stroke. The derivative stays positive.
            val stroke=8f*PI.toFloat()
            val frozen=cruise.target!=null && !unsigned && route!="STRAIGHT"
            val local=2.10+4.32*u
            val arc=if(frozen) SwimRouteR2.arc(local) else null
            val t=if(arc==null) smooth(u-.32f*sin(2f*stroke*u)/(2f*stroke))
                else ((arcStart.first-arc.first)/(arcStart.first-arcEnd.first)).toFloat().coerceIn(0f,1f)
            val bend=if (cruise.lane==0f) .68f else .92f*cruise.lane
            val shrink=smooth((time-3860f)/cruise.settle)
            val along=when (route) {
                "STRAIGHT" -> axis*t
                "CURRENT" -> Offset(cruise.sign*t, .5f*t*(1-t))
                else -> if(arc==null) Offset(cruise.sign*t,bend*t*t*(1-t)*(1-t))
                    else Offset(cruise.sign*t,((arc.second-arcStart.second)/136.0).toFloat()*
                        (if(cruise.lane==0f) 1f else .60f))
            }
            pos=source.center+(cruise.start-source.center)*shrink+along*cruise.travel+
                Offset(0f,if(frozen) 0f else cruise.dive*smooth(t))
            // Follow the curve without pitching the body out of its horizontal envelope.
            val slope=6f*cruise.dive/max(1f,cruise.travel)+2*bend*(1-2*t)
            val tangent=if(frozen) (-.17f*sin(2f*PI.toFloat()*u))
                else atan(t*(1-t)*slope).coerceIn(-.18f,.18f)
            angle=if (unsigned) 0f else cruise.turn*smooth((time-TURN_BEGIN)/TURN_SPAN)+tangent*cruise.sign
            val home=smooth(register/220f)
            val distance=if (unsigned) shrink else .58f*shrink+.42f*smooth(progress)
            val scale=cruise.target?.let { unit ->
                // Scale about the same rig throughout. Each successive cap can only shrink.
                val pickup=min(1f,.68f*unit)
                val tuck=min(pickup,.55f*unit)
                val level=min(tuck,.465f*unit)
                val end=min(ratio,.395f*unit)
                1f+(pickup-1f)*smooth((time-3860f)/220f)+
                    (tuck-pickup)*smooth((time-4080f)/300f)+
                    (level-tuck)*smooth((time-4380f)/340f)+
                    (ratio-level)*smooth(u/.23f)+(end-ratio)*smooth((u-.75f)/.25f)
            } ?: (1f+(ratio-1f)*distance)
            val attack=smooth((time-3860f)/800f)
            val cycle=if(frozen) {
                val omega=if(ratio>.42f*(cruise.target ?: 1f)) 5.53 else 6.30
                val phase=2.10+4.32*(time-TURN_END)/(handoff-TURN_END)
                (omega*phase+.32*sin(4*phase)+.27*sin(7*phase-.6)).toFloat()
            } else stroke*(time-TURN_END)/(handoff-TURN_END)
            val strength=cruise.amplitude*attack*(.90f+.10f*cos(2f*cycle))
            return Frame(pos+(base.center-pos)*home,scale+(base.width/source.width-scale)*home,
                angle*(1-home),strength*(1f-home),cycle)
        } else {
            progress=((time-3920f)/(handoff-4050f)).coerceIn(0f,1f)
            val step=progress*STEPS
            val i=min(step.toInt(),STEPS-1)
            val f=step-i
            val a=path[i]
            val b=path[i+1]
            pos=a.center+(b.center-a.center)*f
            angle=a.angle+(b.angle-a.angle)*f
        }
        val depth=1f+(ratio-1f)*smooth((time-3860f)/620f)
        val home=smooth(register/220f)
        return Frame(pos+(base.center-pos)*home,depth+(base.width/source.width-depth)*home,
            angle*(1-home),.033f*length*sin(PI.toFloat()*progress).coerceAtLeast(0f)*(1-home),
            (time-3860f)/165f+smooth(progress)*3f)
    }

    // UV coordinates, amplitude profile and phase lag never change over
    // one plan. Expand sin(phase-lag) once per frame for both optical layers.
    // A sampled centreline is shared by every grid of the plan. Its local x points
    // towards the head. Integrate the longitudinal contraction out from the pivot
    // so bending does not stretch the spine or move the neutral station.
    private inner class Spine(private val span: Span) {
        private val count = 96
        private val pitch = length / count
        // A short visible spine can carry wide transparent margins. Bound the
        // normal's lever arm there, without shortening travel or damping the tail.
        private val halfWidth = (abs(normal.x)*source.width + abs(normal.y)*source.height)*.5f
        private val normalGain = .43f*min(1f, .42f*span.size/halfWidth.coerceAtLeast(1f))
        private val sine = FloatArray(count+1)
        private val cosine = FloatArray(count+1)
        private val lateral = FloatArray(count+1)
        private val along = FloatArray(count+1)
        private val slope = FloatArray(count+1)
        private val across = FloatArray(count+1)
        private var current: Frame? = null
        init {
            for (i in 0..count) {
                val x = (i-count/2)*pitch
                val station = if (unsigned) {
                    (x / (if (x>=0) span.head else -span.tail)).coerceIn(-1f,1f)
                } else ((span.head-x)/span.size-.12f).div(.88f).coerceIn(0f,1f)
                val lag = if (unsigned) 2.65f*abs(station) else 5.1f*station
                val weight = if (unsigned) station*abs(station) else
                    station*station*(2.15f-1.15f*station)
                sine[i] = weight*sin(lag)
                cosine[i] = weight*cos(lag)
            }
        }
        fun prepare(frame:Frame) {
            if (current===frame) return
            val a=frame.wave*sin(frame.phase)
            val b=frame.wave*cos(frame.phase)
            for (i in 0..count) lateral[i]=a*cosine[i]-b*sine[i]
            for (i in 0..count) {
                val left=max(i-2,0)
                val right=min(i+2,count)
                val gradient=(lateral[right]-lateral[left])/((right-left)*pitch)
                // Limit normal rotation in the transparent corners of oblique crops.
                slope[i]=gradient.coerceIn(-.65f,.65f)*normalGain
                across[i]=sqrt(1f-slope[i]*slope[i])-1f
                if (i==0) continue
                val dy=(lateral[i]-lateral[i-1])/pitch
                along[i]=along[i-1]+pitch*(sqrt(max(.1f,1f-dy*dy))-1f)
            }
            current=frame
        }
        fun deform(x:Float,y:Float):Offset {
            val q=((x*axis.x+y*axis.y)/pitch+count/2).coerceIn(0f,count.toFloat())
            val side=x*normal.x+y*normal.y
            val i=min(q.toInt(),count-1)
            val t=q-i
            fun sample(values:FloatArray) = values[i]+(values[i+1]-values[i])*t
            val du=sample(along)-along[count/2]-side*sample(slope)
            val dv=sample(lateral)+side*sample(across)
            return Offset(x+axis.x*du+normal.x*dv, y+axis.y*du+normal.y*dv)
        }
    }

    private val spine = cruise?.let { Spine(it.body) }

    private fun transform(x:Float, y:Float, frame:Frame):Offset {
        val local=if (spine!=null) spine.deform(x,y) else {
            val u=((.5f-(x*axis.x+y*axis.y)/length-.11f)/.89f).coerceIn(0f,1f)
            val wave=frame.wave*(if (drift>0f) u.pow(2.6f) else u*u)*sin(frame.phase-6.535f*u)
            Offset(x+normal.x*wave,y+normal.y*wave)
        }
        return frame.center+Offset(frame.c*local.x-frame.s*local.y,frame.s*local.x+frame.c*local.y)*frame.scale
    }

    inner class Grid(xPad: Float, yPad: Float) {
        private val x=FloatArray(columns+1) { (it.toFloat()/columns*(1+2*xPad)-xPad-.5f)*source.width }
        private val y=FloatArray(rows+1) { (it.toFloat()/rows*(1+2*yPad)-yPad-.5f)*source.height }
        fun write(frame: Frame, dst: FloatArray) {
            spine?.prepare(frame)
            var k=0
            for (v in y) for (u in x) {
                val p=transform(u,v,frame)
                dst[k++]=p.x
                dst[k++]=p.y
            }
        }
    }

    /** Debug observations from the submitted vertices, independent of the planning check. */
    fun clearance(v:FloatArray, time:Float):String {
        val area=cruise?.let { if (time<TURN_BEGIN) it.visible else it.inner } ?: return "legacy"
        val stride=2*(columns+1)
        var edge=Float.POSITIVE_INFINITY
        var triangle=edge
        for (j in 0..rows) for (i in 0..columns) {
            val k=j*stride+i*2
            val x=v[k]
            val y=v[k+1]
            edge=min(edge,min(min(x-area.left,area.right-x),min(y-area.top,area.bottom-y)))
            if (i<columns && j<rows) {
                fun area2(a:Int,b:Int,c:Int)=(v[b]-v[a])*(v[c+1]-v[a+1])-(v[c]-v[a])*(v[b+1]-v[a+1])
                triangle=min(triangle,min(area2(k,k+2,k+stride),area2(k+stride+2,k+stride,k+2)))
            }
        }
        return "edge=$edge triangle=${triangle*.5f}"
    }

    fun safeMesh(v:FloatArray,width:Float,top:Float,time:Float=TURN_BEGIN):Boolean {
        val area=cruise?.let { if (time<TURN_BEGIN) it.visible else it.inner }
        val left=area?.left ?: (width*.01f)
        val right=area?.right ?: (width*.99f)
        val upper=area?.top ?: (width*.08f)
        val lower=area?.bottom ?: (top-width*.04f)
        val stride=(columns+1)*2
        for (j in 0..rows) for(i in 0..columns) {
            val k=j*stride+i*2
            if (v[k] !in (left-.0005f)..(right+.0005f) || v[k+1] !in (upper-.0005f)..(lower+.0005f)) return false
            if (i<columns && j<rows) {
                fun cross(a:Int,b:Int,c:Int)=(v[b]-v[a])*(v[c+1]-v[a+1])-(v[c]-v[a])*(v[b+1]-v[a+1])
                if (cross(k,k+2,k+stride)<=0f || cross(k+stride+2,k+stride,k+2)<=0f) return false
            }
        }
        return true
    }

    /** Physical displacement at an actual occupied M0 station on the mesh
     * just drawn. Subtract the full rigid transform before measuring the bend. */
    fun measuredBend(frame:Frame,vertices:FloatArray,body:VisibleSupport):Float? {
        val a=body.first ?: return null
        val b=body.last ?: return null
        val uv=if ((b.x-a.x)*source.width*axis.x+(b.y-a.y)*source.height*axis.y>0f) a else b
        val x=(uv.x-.5f)*source.width
        val y=(uv.y-.5f)*source.height
        val rigid=frame.center+Offset(frame.c*x-frame.s*y,frame.s*x+frame.c*y)*frame.scale
        val d=TailWater.project(vertices,columns,rows,uv)-rigid
        return d.x*(frame.c*normal.x-frame.s*normal.y)+d.y*(frame.s*normal.x+frame.c*normal.y)
    }

    fun tailResidual(frame: Frame) = frame.wave*sin(frame.phase-if(unsigned) 2.3f else 6.535f)

    fun point(uv: Offset, base: Rect, time: Float, register: Float) =
        if (register >= 220f) base.topLeft+Offset(uv.x*base.width,uv.y*base.height)
        else point(uv,frame(base,time,register))

    fun point(uv: Offset, frame: Frame): Offset {
        val x = (uv.x-.5f)*source.width
        val y = (uv.y-.5f)*source.height
        spine?.prepare(frame)
        return transform(x,y,frame)
    }

    companion object {
        private const val STEPS = 96
        private const val TURN_BEGIN = 4080f
        private const val TURN_END = 4720f
        private const val TURN_SPAN = TURN_END-TURN_BEGIN
        private const val ANGLE_STEP = .0371f
        // Keep the 90 degree master timing. Longer turns reserve two extra 10ms checks.
        fun turnDuration(turn:Float):Int {
            val minimum=ceil(15*abs(turn)/ANGLE_STEP).toInt()
            return if(minimum<=TURN_SPAN) TURN_SPAN.toInt() else minimum+20
        }
        fun logicalTime(elapsed:Float,duration:Int):Float = when {
            elapsed<=TURN_BEGIN -> elapsed
            elapsed<TURN_BEGIN+duration -> TURN_BEGIN+(elapsed-TURN_BEGIN)*TURN_SPAN/duration
            else -> elapsed-duration+TURN_SPAN
        }
        private fun smooth(x: Float): Float {
            val f = x.coerceIn(0f,1f)
            return f*f*(3-2*f)
        }
        private fun angle(v: Offset) = atan2(v.y,v.x)
        private fun delta(a: Float) = atan2(sin(a),cos(a))

        // For an upward head the target lies behind the subject. A cubic
        // with collinear controls has a cusp there. Join a directed circular
        // arc to its forward tangent instead. A radius that cannot fit or
        // finish at a safe angular speed is never rendered.
        private fun returnArc(start: Offset, finish: Offset, axis: Offset, side: Float,
                              radius: Float, duration: Float, bodyLength: Float): ((Float) -> Offset)? {
            val sign = if (side==0f) (if (start.x<finish.x) 1f else -1f) else side
            val center = start+Offset(-axis.y,axis.x)*(sign*radius)
            val target = finish-center
            val dist = target.getDistance()
            if (dist <= radius) return null
            val initial = angle(axis)
            val tangent = angle(target)+sign*asin(radius/dist)
            var sweep = sign*delta(tangent-initial)
            if (sweep < 0f) sweep += 2*PI.toFloat()
            val length = sweep*radius
            val total = length+sqrt(dist*dist-radius*radius)
            // A uniform speed capped by the tightest radius wastes time on the
            // straight exit. Ease up to cruise, then match position and speed at
            // the tangent with a Hermite stop. Both budgets include the lead-in.
            if (total>bodyLength*duration) return null
            val ramp=.10f
            val rate=min(3.48f,max(2f,sweep/(duration*.55f)))
            val arcTime=sweep/rate+ramp/2
            val coast=duration-arcTime
            val exit=total-length
            val velocity=radius*rate
            if (coast<=0f || velocity*coast>2*exit || exit>bodyLength*coast*1.6f) return null
            val vector = Offset(cos(tangent),sin(tangent))
            return { t ->
                val seconds=t*duration
                if (seconds<arcTime) {
                    val elapsed=if(seconds<ramp) seconds*seconds/(2*ramp) else seconds-ramp/2
                    val a=initial+sign*rate*elapsed
                    if (t==0f) start else center+Offset(sin(a),-cos(a))*(sign*radius)
                } else {
                    val f=((seconds-arcTime)/coast).coerceIn(0f,1f)
                    val remaining=exit*(1-smooth(f))-velocity*coast*f*(1-f)*(1-f)
                    finish-vector*remaining
                }
            }
        }

        fun forward(d:Offset, heading:Offset) = d.x*heading.x+d.y*heading.y > 0f

        fun originalPose(source:Rect,width:Float,top:Float,handoff:Float,axis:Offset,margin:Float): Pair<Swim?,String> {
            val path = drift(source,width,top,handoff,axis,margin)
                ?: if (margin>0f) drift(source,width,top,handoff,axis,0f,decorated=false) else null
            return path to if(path==null) "STATIC_BOUNDS" else "DRIFT"
        }

        fun drift(source:Rect,width:Float,top:Float,handoff:Float,axis:Offset,margin:Float,
                  decorated:Boolean=true):Swim? {
            if(!source.isFinite || source.isEmpty || abs(axis.getDistance()-1f)>.001f) return null
            val room=minOf(source.left-width*.01f,source.top-width*.08f,width*.99f-source.right,top-width*.04f-source.bottom)-margin
            val length=abs(axis.x)*source.width+abs(axis.y)*source.height
            val amplitude=minOf(14*width/694f,.04f*length,room*.9f)
            if(!amplitude.isFinite() || amplitude<1) return null
            val path=Swim(source,axis,1f,"DRIFT",handoff,emptyArray(),drift=amplitude,driftDecorated=decorated)
            val grid=path.Grid(margin/source.width,margin/source.height)
            val mesh=FloatArray((path.rows+1)*(path.columns+1)*2)
            for(i in 0..32) {
                grid.write(Frame(source.center,1f,0f,amplitude,i*PI.toFloat()/16f),mesh)
                if(!path.safeMesh(mesh,width,top)) return null
            }
            return path
        }

        private fun occupied(source:Rect, axis:Offset, support:VisibleSupport?):Span {
            fun project(p:Offset)=(p.x-.5f)*source.width*axis.x+(p.y-.5f)*source.height*axis.y
            val half=(abs(axis.x)*source.width+abs(axis.y)*source.height)*.5f
            if (support?.first!=null && support.last!=null) {
                val a=project(support.first)
                val b=project(support.last)
                if (min(a,b)<-.1f*half && max(a,b)>.1f*half) return Span(min(a,b),max(a,b))
            }
            return Span(-half,half)
        }

        // No signed heading: move with the water, not along an invented nose vector.
        fun current(source:Rect,width:Float,top:Float,handoff:Float,visible:Rect,support:VisibleSupport):Swim? {
            if (!support.independent) return null
            for (fraction in listOf(.16f,.12f,.08f)) {
                val plan=unturned(source,width,top,handoff,support.axis,visible,width*fraction,support,true)
                if (plan!=null) return plan
            }
            return null
        }

        fun inPlace(source:Rect,width:Float,top:Float,handoff:Float,axis:Offset,visible:Rect,support:VisibleSupport?=null):Swim? =
            unturned(source,width,top,handoff,axis,visible,0f,support)

        /** No dorsal vote is necessary for translation in a verified direction.
         * Keep the original attitude and test full travel before the short tiers. */
        fun straight(source:Rect,width:Float,top:Float,handoff:Float,heading:Offset,visible:Rect,support:VisibleSupport?=null):Swim? {
            for (factor in floatArrayOf(1f,.75f,.5f,.35f,.25f)) {
                val plan=unturned(source,width,top,handoff,heading,visible,.22f*width*factor,support)
                if (plan!=null) return plan
            }
            return null
        }

        private fun unturned(source:Rect,width:Float,top:Float,handoff:Float,axis:Offset,
                             visible:Rect,travel:Float,support:VisibleSupport?,current:Boolean=false):Swim? {
            if (!source.isFinite || source.isEmpty || !visible.isFinite || !axis.x.isFinite() ||
                !axis.y.isFinite() || abs(axis.getDistance()-1f)>.001f || handoff<=TURN_END ||
                source.left<visible.left-.001f || source.right>visible.right+.001f ||
                source.top<visible.top-.001f || source.bottom>visible.bottom+.001f) return null
            val area=visible.intersect(Rect(.01f*width,.08f*width,.99f*width,top-.04f*width))
            if (area.isEmpty) return null
            val flowSign=if (source.center.x>area.center.x) -1f else 1f
            val move=if (current) Offset(flowSign*travel,travel*.125f) else axis*travel
            val span=occupied(source,axis,support)
            val length=span.size
            val hold=travel==0f
            val amplitude=if (hold) min(.053f*length,.22f*min(source.width,source.height)) else .061f*length
            val scale=minOf(1f,(if (hold) .67f else if (support!=null) .425f else .57f)*width/length,
                (area.width-abs(move.x)-1)/(source.width+2*amplitude),
                (area.height-abs(move.y)-1)/(source.height+2*amplitude))
            if (scale<=0f || !scale.isFinite() || !hold && amplitude*scale*2<max(3f,.015f*length*scale)) return null
            val rx=scale*(source.width/2+amplitude)
            val ry=scale*(source.height/2+amplitude)
            val center=Offset(source.center.x.coerceIn(area.left+rx-min(0f,move.x),area.right-rx-max(0f,move.x)),
                source.center.y.coerceIn(area.top+ry-min(0f,move.y),area.bottom-ry-max(0f,move.y)))
            for (settle in floatArrayOf(820f,620f,420f,220f)) {
                val trip=Cruise(0f,0f,travel,if(current) flowSign else 0f,amplitude,center,visible,area,false,span,settle,
                    target=if (!hold && support!=null) width/length else null)
                val plan=Swim(source,axis,scale,if (hold) "IN_PLACE" else if (current) "CURRENT" else "STRAIGHT",handoff,emptyArray(),trip)
                val grid=plan.Grid(0f,0f)
                val v=FloatArray((plan.columns+1)*(plan.rows+1)*2)
                var safe=true
                for (ms in 3860..handoff.toInt() step 10) {
                    val s=ms.toFloat()
                    grid.write(plan.frame(source,s,0f),v)
                    if (!plan.safeMesh(v,width,top,s)) { safe=false; break }
                }
                if (safe) return plan
            }
            return null
        }

        fun orient(source:Rect,width:Float,top:Float,route:String,handoff:Float,
                   axis:Offset,margin:Float,turn:Float,
                   visible:Rect=Rect(0f,0f,width,top), support:VisibleSupport?=null,
                   reject:(Float,Int,String)->Unit={_,_,_->}): Pair<Swim?,String> {
            if (!turn.isFinite() || abs(turn)>PI.toFloat()+.001f || handoff<5680f ||
                !handoff.isFinite() || !axis.x.isFinite() || !axis.y.isFinite() ||
                abs(axis.getDistance()-1f)>.001f || margin<0f ||
                source.isEmpty || !source.isFinite || width<=0f || top<=0f) return null to "TURN_SPACE"
            val heading=angle(axis)+turn
            if(abs(sin(heading))>.01f) return null to "DORSAL_CONFLICT"
            val sign=cos(heading).sign
            val lane=when(route) { "left" -> -1f; "center" -> 0f; "right" -> 1f; else -> return null to "ROUTE_UNKNOWN" }
            val inner=visible.intersect(Rect(.01f*width,.08f*width,.99f*width,top-.04f*width))
            if (!visible.isFinite || inner.isEmpty || !margin.isFinite() ||
                source.intersect(visible)!=source) return null to "START_OUTSIDE"
            // First shrink the independent layer from the exact source pose. Reserve the
            // swept radius of the padded grid before picking a start, not after moving the photo.
            val span=occupied(source,axis,support)
            val length=span.size
            val target=support?.let { (.49f-.31f*it.breadth).coerceIn(.39f,.45f) }
            val baseScale=min(1f,width*(target ?: .57f)/length)
            val desired=if (support!=null) width*.308f else (sign*(width*.5f-source.center.x)+width*.19f).coerceIn(width*.12f,width*.23f)
            val lanes=listOf(lane,0f,-1f,1f).distinct()
            val pads=if (margin>0f) listOf(margin,0f) else listOf(0f)
            var tooSmall=false
            // For each travel tier, try the actual decoration first. A body-only plan
            // disables that paint in the renderer too. Solve the turn disc analytically.
            for (factor in floatArrayOf(1f,.75f,.5f,.35f,.25f))
            for (pad in pads) for (laneChoice in lanes) for (gain in floatArrayOf(1f,.8f))
            for (settle in floatArrayOf(820f,620f,420f,220f)) {
                val requested=max(.055f*width,desired*factor)
                val envelope=hypot(source.width*.5f+pad,source.height*.5f+pad)+.061f*length*gain
                // An already level fish needs no run-up. Reserve the padded body
                // at its source before allocating forward space in either direction.
                val forwardRoom=if (sign>0f) inner.right-source.center.x else source.center.x-inner.left
                val available=forwardRoom-envelope*baseScale-1.01f
                val travel=if (support==null && turn==0f && laneChoice==lane && available>=.055f*width)
                    min(requested,available) else requested
                val bend=.92f*travel/16f
                val room=min((inner.width-travel)*.5f,inner.height*.5f-bend)-1.01f
                val scale=min(baseScale,room/envelope)
                if (scale<=0f || scale<baseScale*.25f) continue
                val radius=envelope*scale+1f
                if (length*scale*.066f*gain < max(3f,.015f*length*scale)) {
                    tooSmall=true
                    continue
                }
                val lo=inner.left+radius+if (sign<0f) travel else 0f
                val hi=inner.right-radius-if (sign>0f) travel else 0f
                val departure=if (laneChoice==lane) source.center.x else inner.center.x+laneChoice*inner.width*.25f
                val start=Offset(departure.coerceIn(lo,max(lo,hi)),
                    source.center.y.coerceIn(inner.top+radius+bend,max(inner.top+radius+bend,inner.bottom-radius-bend)))
                val clearance=(inner.bottom-start.y-radius-bend).coerceAtLeast(0f)
                // Short handoffs have less time to pitch into and out of the descent.
                val depthGain=1.4f*smooth((handoff-TURN_END)/2560f)
                val dive=min(clearance*.85f, min((if(support!=null) .052f else .24f)*width,depthGain*travel))
                val cruise=Cruise(turn,laneChoice,travel,sign,.061f*length*gain,start,
                    visible,inner,pad>0f || margin==0f,span,settle,dive,if (support==null) null else width/length)
                val actual=when { laneChoice<0 -> "left"; laneChoice>0 -> "right"; else -> "center" }
                val plan=Swim(source,axis,scale,actual,handoff,emptyArray(),cruise)
                var previous=plan.frame(source,3860f,0f)
                var safe=true
                val grid=plan.Grid(pad/source.width,pad/source.height)
                val vertices=FloatArray((plan.rows+1)*(plan.columns+1)*2)
                val body=plan.Grid(0f,0f)
                val end=handoff.toInt()+plan.turnDurationMs-TURN_SPAN.toInt()
                for(ms in 3860..end+9 step 10) {
                    val t=logicalTime(min(ms,end).toFloat(),plan.turnDurationMs)
                    val frame=plan.frame(source,t,0f)
                    val drift=frame.center-previous.center
                    val direction=Offset(axis.x*frame.c-axis.y*frame.s,axis.x*frame.s+axis.y*frame.c)
                    // Decorations that do not fit during entry are individually withheld
                    // by the renderer. From the turn onwards require the padded envelope.
                    if (t<TURN_BEGIN) body.write(frame,vertices) else grid.write(frame,vertices)
                    val reason=when {
                        t>TURN_END && drift.getDistance()>.0001f && !forward(drift,direction) -> "BACKWARDS"
                        abs(frame.angle-previous.angle)>ANGLE_STEP -> "TURN_RATE"
                        t>=TURN_END && abs(direction.y)>sin(PI/15) -> "PITCH"
                        !plan.safeMesh(vertices,width,top,t) -> "MESH_BOUNDS"
                        else -> null
                    }
                    if(reason!=null) {
                        reject(factor,ms,reason)
                        safe=false
                        break
                    }
                    previous=frame
                }
                if (safe) return plan to "NONE"
            }
            return null to if (tooSmall) "MOTION_TOO_SMALL" else "ROUTE_BOUNDS_OR_TURN"
        }

        fun plan(source:Rect,width:Float,titleTop:Float,route:String,handoff:Float):Swim? =
            evaluate(source,width,titleTop,route,handoff,Offset(0f,1f),0f).first

        fun evaluate(source: Rect, width: Float, titleTop: Float, route: String, handoff: Float,
                     forward: Offset, margin: Float): Pair<Swim?,String> {
            if (source.isEmpty || !source.isFinite || width<=0f || handoff<5680f ||
                !forward.x.isFinite() || !forward.y.isFinite() || abs(forward.getDistance()-1f)>.001f) return null to "POSE_INVALID"
            val axis = forward
            val length = abs(axis.x)*source.width + abs(axis.y)*source.height
            val ratio = min(1f,width*.42f/length)
            val start = source.center
            val finish = Offset(width/2,titleTop-width*.08f-(length/2+margin)*ratio)
            val dy = finish.y-start.y
            if (dy < width*.14f || length < .38f*width) return null to "ROUTE_SPACE"
            val side = when (route) {
                "left" -> -1f
                "center" -> 0f
                "right" -> 1f
                else -> return null to "ROUTE_UNKNOWN"
            }
            val duration = (handoff-4050f)/1000f
            var reason = "ROUTE_BOUNDS"
            var firstUnsafe:String?=null
            // Cubic tangent follows the observed head. A zero-slope lateral lobe
            // separates the banks without changing either terminal tangent.
            val reversing = axis.y < -.55f
            val leads=when {
                !reversing -> floatArrayOf(.35f,.24f,.48f,.16f)
                side==0f -> floatArrayOf(.044f)
                else -> floatArrayOf(.11f,.10f,.094f,.085f,.075f,.066f,.062f)
            }
            for (lead in leads) {
                val arcTurn = if (reversing) returnArc(start,finish,axis,side,
                    width*lead,duration,length*ratio) else null
                if (reversing && arcTurn==null) {
                    reason="ROUTE_TURN_RATE"
                    continue
                }
                val control = start+axis*min(width*.37f,dy*lead)
                val approach = finish-Offset(0f,dy*.32f)
                val bend = side*min(width*.13f,dy*.21f)
                fun position(t: Float): Offset {
                    if (arcTurn != null) return arcTurn(t)
                    val v = 1-t
                    return start*(v*v*v)+control*(3*v*v*t)+approach*(3*v*t*t)+finish*(t*t*t)+
                        Offset(16*bend*t*t*v*v,0f)
                }
                val points=Array(STEPS+1) { position(it.toFloat()/STEPS) }
                val arc = FloatArray(STEPS+1)
                for (i in 1..STEPS) arc[i] = arc[i-1]+(points[i]-points[i-1]).getDistance()
                if (arc.last()>length*ratio*duration) {
                    reason="ROUTE_TIME"
                    continue
                }
                // Give tight bends more clock time. The subsequent independent numerical
                // envelope checks still reject every infeasible turn and every swept bound.
                val effort=FloatArray(STEPS+1)
                var prev=angle(axis)
                if (arcTurn==null) for (j in 1..STEPS) {
                    val deltaPos=points[j]-points[j-1]
                    val tangent=angle(deltaPos)
                    val ds=arc[j]-arc[j-1]
                    val turnCost=abs(delta(tangent-prev))*arc.last()/(3.7f*duration)
                    effort[j]=effort[j-1]+hypot(ds,turnCost)
                    prev=tangent
                }
                var k = 1
                val path = Array(STEPS+1) { i ->
                    if (arcTurn!=null) return@Array Pose(points[i],0f)
                    val t = i.toFloat()/STEPS
                    val d = effort.last()*smooth(t)
                    while (k<STEPS && effort[k]<d) k++
                    val f = ((k-1)+(d-effort[k-1])/(effort[k]-effort[k-1]).coerceAtLeast(.00001f))/STEPS
                    Pose(position(f),0f)
                }
                var turn = 0f
                var safe = true
                for (i in 1..STEPS) {
                    val drift = path[i].center-path[i-1].center
                    val heading = angle(drift)
                    val change = delta(heading-angle(axis)-turn)
                    if (drift.getDistance()<.0001f || abs(change)*STEPS>3.7f*duration || cos(change)<.82f) {
                        safe=false
                        reason="ROUTE_TURN_RATE"
                        if (firstUnsafe==null) firstUnsafe="segment=$i angle=$heading rad_s=${abs(change)*STEPS/duration} d=$drift"
                        break
                    }
                    turn += change
                    path[i] = Pose(path[i].center,turn)
                }
                if (!safe) continue
                val plan = Swim(source,axis,ratio,route,handoff,path)
                // Rotated bounding box plus the full analytic tail envelope and
                // material padding bounds all 539 (or denser) mesh vertices.
                for (i in -1..STEPS*2) {
                    val frame = plan.frame(source,if(i<0) 3860f else 3920f+i*duration*500/STEPS,0f)
                    val w = source.width/2+margin
                    val h = source.height/2+margin
                    val rx = (abs(frame.c)*w+abs(frame.s)*h+frame.wave)*frame.scale
                    val ry = (abs(frame.c)*h+abs(frame.s)*w+frame.wave)*frame.scale
                    if (frame.center.x-rx<width*.025f || frame.center.x+rx>width*.975f ||
                        frame.center.y-ry<width*.08f || frame.center.y+ry>titleTop-width*.04f) {
                        reason="ROUTE_BOUNDS"
                        if (firstUnsafe==null) firstUnsafe="halfStep=$i center=${frame.center} angle=${frame.angle} rx=$rx ry=$ry"
                        safe=false
                        break
                    }
                }
                if (safe) return plan to "NONE"
            }
            return null to (firstUnsafe?.let { "$reason first=$it seconds=$duration" } ?: reason)
        }
    }
}

internal object ReturnField {
    fun extent(size: Float) = (size*.5f+2f)*1.415f
    fun coverage(h: Float): Float {
        val t=((h-220f)/32f).coerceIn(0f,1f)
        return 1f-t*t*(3f-2f*t)
    }
}
