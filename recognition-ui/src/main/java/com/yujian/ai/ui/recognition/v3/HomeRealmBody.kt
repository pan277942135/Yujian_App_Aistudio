package com.yujian.ai.ui.recognition.v3

import android.graphics.*
import com.yujian.ai.ui.recognition.v3.RealmMotion.mix
import com.yujian.ai.ui.recognition.v3.RealmMotion.sm
import kotlin.math.*

/** An independent draw lease. Never advances a recognition session or mutates its pixels. */
class HomeRealmBody private constructor(
    private val skin:Bitmap, private val mid:FloatArray, private val radius:FloatArray,
    val mouthX:Float,val mouthY:Float,val tailX:Float,val tailY:Float
) : AutoCloseable {
    companion object {
        private const val FULL=56
        fun acquire(master:RealmMaster):HomeRealmBody? {
            return rig(master.spec,master.subjectMask(300f),master.proof ?: return null)
        }

        /** A presentation lease can outlive an optional swimming rig. Only a
         * verified, native cutout may be displayed without a rig. */
        class Display internal constructor(val spec:RealmSpec, val body:HomeRealmBody?, val still:Bitmap?)

        fun display(master:RealmMaster):Display? {
            if (!master.canArchive || master.proof == null) return null
            val body=acquire(master)
            return Display(master.spec,body,if(body==null) master.raw else null)
        }

        suspend fun restore(context:android.content.Context,owner:String,id:String,client:String?,url:String,
                            digest:String,small:Boolean=false):Pair<RealmSpec,HomeRealmBody>? {
            val display=restoreDisplay(context,owner,id,client,url,digest,small) ?: return null
            return display.spec to (display.body ?: return null)
        }

        suspend fun restoreDisplay(context:android.content.Context,owner:String,id:String,client:String?,url:String,
                                   digest:String,small:Boolean=false):Display? {
            val archive=RealmMaster.archive(context)
            val entry=archive.resolve(owner,id,client,url) ?: return null
            val spec=entry.spec
            if(!owner.startsWith("guest:") && spec.owner.sha!=digest) return null
            val seal=entry.proof?.let(RealmBase::decode)
            if(seal==null || !spec.scene.startsWith("r262_")){
                val master=RealmMaster.restore(context,owner,id,client,url) ?: return null
                return display(master)
            }
            if(!RealmMaster.enabled || !com.yujian.ai.ui.recognition.realm.RealmPairs.active) return null
            val scene=com.yujian.ai.ui.recognition.realm.RealmPairs.archived.singleOrNull {
                it.first.id==spec.scene && it.first.version==spec.revision && it.first.sha256==spec.sceneSha
            } ?: return null
            if(spec.cardHash.isNotEmpty() && spec.cardHash!=scene.second.sha256) return null
            val raw=BitmapFactory.decodeByteArray(entry.png,0,entry.png.size) ?: return null
            seal.validate(raw,spec)
            // The original passed the owner, scene, digest and seal checks above.
            // An optional enhancement can fail independently of that verified base.
            val edited = try {
                archive.layer(entry,RealmArchive.DISPLAY_VERSION)?.let {
                    BitmapFactory.decodeByteArray(it,0,it.size)?.let { image ->
                        seal.validate(image,spec,false)
                        rig(spec,image,seal,small)
                    }
                }
            } catch (_: IllegalArgumentException) {
                null
            } catch (_: IllegalStateException) {
                null
            }
            val body=edited ?: rig(spec,raw,seal,small)
            if (body==null && com.yujian.ai.recognition.ui.BuildConfig.DEBUG)
                android.util.Log.d("Realm29","verified display only: rig rejected")
            return Display(spec,body,if(body==null) raw else null)
        }

        private fun rig(spec:RealmSpec,image:Bitmap,proof:RealmBase,small:Boolean=false):HomeRealmBody? {
            if(image.isRecycled || !image.hasAlpha() || image.width!=spec.cut.width.toInt() ||
                image.height!=spec.cut.height.toInt()) return null
            val line=proof.line
            val pixels=IntArray(image.width*image.height)
            image.getPixels(pixels,0,image.width,0,0,image.width,image.height)
            var l=Float.MAX_VALUE
            var r=-l
            var top=l
            var bottom=r
            var weight=0.0
            var n=0
            for(i in pixels.indices) if(pixels[i] ushr 24>96) {
                val x=i%image.width+.5f
                val y=i/image.width+.5f
                val u=x*line.x+y*line.y
                val v=y*line.x-x*line.y
                l=min(l,u); r=max(r,u); top=min(top,v); bottom=max(bottom,v)
                weight+=u; n++
            }
            val w=r-l
            val h=bottom-top
            if(w<28 || h<6 || w<1.16f*h || n<.075f*w*h || n>.96f*w*h) return null
            // Prefer the captured heading. Unsigned support requires a clear mass asymmetry.
            val bias=(weight/n-l)/w-.5
            val d=proof.head?.let { -(it.x*line.x+it.y*line.y) }
            val reverse=if(d!=null && abs(d)>.62f) d<0 else {
                // A narrow peduncle followed by a widening fin resolves symmetric bodies
                // without deciding direction from the orientation of the photograph.
                val bins=IntArray(24)
                for(i in pixels.indices) if(pixels[i] ushr 24>96){
                    val u=(i%image.width+.5f)*line.x+(i/image.width+.5f)*line.y
                    bins[((u-l)/w*24).toInt().coerceIn(0,23)]++
                }
                fun hasTail(left:Boolean):Boolean {
                    fun area(i:Int)=bins[if(left)i else 23-i].toFloat()
                    val tip=max(area(1),area(2))
                    val neck=(3..6).minOf { area(it) }
                    val trunk=(8..14).maxOf { area(it) }
                    return neck>0 && neck<.69f*trunk && tip>neck*1.21f
                }
                val startTail=hasTail(true)
                val endTail=hasTail(false)
                when {
                    startTail!=endTail -> startTail
                    abs(bias)>.024 -> bias>0
                    else -> return null
                }
            }
            val forward=if(reverse) -1f else 1f
            // Project the stored dorsal basis into this crop, independently of cruise yaw.
            val vertical=proof.turn?.let { angle ->
                sign(line.x*cos(angle)-line.y*sin(angle)).takeIf { it!=0f }
            } ?: if(abs(line.y)>.83f) -sign(line.y) else if(line.x<0) -1f else 1f
            val scale=min(1f,(if(small)320f else 720f)/w)
            val texture=Bitmap.createBitmap(ceil(w*scale).toInt(),ceil(h*scale).toInt(),Bitmap.Config.ARGB_8888)
            val start=if(reverse) r else l
            val upper=if(vertical<0) bottom else top
            val transform=Matrix().apply {
                setValues(floatArrayOf(line.x*forward,line.y*forward,-start*forward,
                    -line.y*vertical,line.x*vertical,-upper*vertical,0f,0f,1f))
                postScale(texture.width/w,texture.height/h)
            }
            Canvas(texture).drawBitmap(image,transform,Paint(Paint.FILTER_BITMAP_FLAG))
            val N=if(small)28 else FULL
            val mid=FloatArray(N+1)
            val radius=FloatArray(N+1)
            val row=IntArray(texture.width*texture.height)
            texture.getPixels(row,0,texture.width,0,0,texture.width,texture.height)
            for(i in 0..N) {
                var lo=texture.height
                var hi=-1
                val x=(i*texture.width/N).coerceAtMost(texture.width-1)
                for(y in 0 until texture.height) if(row[y*texture.width+x] ushr 24>96){
                    lo=min(lo,y);hi=y
                }
                mid[i]=if(hi<0) mid[max(0,i-1)] else (lo+hi+1)*.5f/texture.height
                radius[i]=max(.025f,(hi-lo+1)*.5f/texture.height)
            }
            mid[0]=mid[1];mid[N]=mid[N-1]
            fun anchor(i:Int):Pair<Float,Float> {
                val u=if(i==0) start else start+w*forward
                val v=upper+mid[i]*h*vertical
                return (spec.cut.left+line.x*u-line.y*v)/spec.uprightWidth to
                    (spec.cut.top+line.y*u+line.x*v)/spec.uprightHeight
            }
            val a=anchor(0)
            val b=anchor(N)
            return HomeRealmBody(texture,mid,radius,a.first,a.second,b.first,b.second)
        }
    }

    // Each lease owns geometry and draw buffers. The VM holds the shared immutable texture
    // until the last lease AND any queued hardware display lists have retired.
    private val N=mid.lastIndex
    private val M=if(N==FULL)30 else 14
    /** Independent draw buffers; only immutable texture and rig samples are shared. */
    fun returnLease(): HomeRealmBody {
        check(active)
        return HomeRealmBody(skin,mid,radius,mouthX,mouthY,tailX,tailY)
    }

    fun companionLease():HomeRealmBody {
        val stride=N/28
        return HomeRealmBody(skin,FloatArray(29){mid[it*stride]},FloatArray(29){radius[it*stride]},
            mouthX,mouthY,tailX,tailY)
    }
    val bounds=RectF()
    val tail=PointF()
    private var active=true
    override fun close(){ active=false } // Allow recorded hardware draw lists to retire the bitmap.
    private val ratio=skin.height.toFloat()/skin.width
    private val spine=FloatArray((N+1)*6)
    private val rollCos=FloatArray(N+1)
    private val rowWave=FloatArray(M+1)
    private val mesh=FloatArray((N+1)*(M+1)*2)
    private val light=IntArray(mesh.size/2)
    private val brush=Paint(Paint.ANTI_ALIAS_FLAG or Paint.FILTER_BITMAP_FLAG)
    private val shadow=PorterDuffColorFilter(0xff002930.toInt(),PorterDuff.Mode.SRC_IN)
    private val ends=FloatArray(4)
    private var style=SwimStyle.Grass
    private var focus=0f

    private fun spine(p:HomePose) {
        var prev=0f
        var x=0f;var y=0f;var z=0f
        for(i in 0..N) {
            val u=i.toFloat()/N
            val a=p.yaw-p.bend*(.12f*u+.72f*sm(.07f,.94f,u))+p.amp*(.029f+.46f*u*u+.35f*sm(.68f,.92f,u))*sin(p.phase-5.7f*u)
            val flex=p.kick*sm(.53f,.96f,u)+p.arch*(u-.43f)*1.8f+p.amp*(.011f+.17f*u*u)*cos(p.phase*.98f-5*u)+.1f*p.amp*sm(.64f,.98f,u)*sin(p.phase*1.06f-4*u)
            if(i>0){
                val a0=(prev+a)*.5f
                x+=cos(a0)*cos(flex)/N;z+=sin(a0)*cos(flex)/N;y+=sin(flex)/N
            }
            prev=a
            val k=i*6
            spine[k]=x;spine[k+1]=y;spine[k+2]=z
            spine[k+3]=sin(a);spine[k+4]=cos(a)
            val roll=p.bank+.105f*p.amp*sin(p.phase-5*u)
            spine[k+5]=sin(roll)
            rollCos[i]=cos(roll)
        }
    }

    // Each draw lease owns one scratch column. Side and fin phases vary along
    // the spine, never across the rows of the same cross-section.
    private val rowFin = FloatArray(M+1)
    private val column = Section()
    private class Section {
        var fin=0f; var cheek=0f; var gillScale=0f; var depthBeat=0f
        var radial=0f; var tip=0f; var tipWave=0f; var twist=0f; var bite=0f
        var swing=0f; var stroke=0f; var lift=0f; var jaw=0f; var gape=0f

        fun solve(p:HomePose,u:Float,side:Float,style:SwimStyle,focus:Float) {
            fin=sm(.13f,.28f,u)*sm(.49f,.3f,u)
            cheek=sm(.07f,.18f,u)*sm(.36f,.22f,u)
            gillScale=1+.09f*(cheek*p.breath*(.5f+.5f*sin(p.t*5)))
            depthBeat=.56f+.44f*sin(p.t*(if(p.finBeat>0)4.6f else 7f)-.75f*side)
            radial=sm(1f,.7f,u)
            tip=sm(.23f,.45f,u)
            tipWave=cos(p.phase-5.8f*u)
            twist=.07f*p.twist*sm(.72f,1f,u)
            bite=.03f*sm(.2f,0f,u)
            if(p.finBeat>0 && focus<1) {
                swing=sin(p.t*3.6f+style.seed)
                stroke=sin(p.phase*.79f+side*.73f)
                lift=cos(p.phase*.79f+.5f*side)
                jaw=sm(.17f,0f,u)
                gape=-.92f+p.breath*(.13f+.1f*sin(4*p.t))+p.bite*1.1f
            }
        }
    }
    private fun project(i:Int,v:Float,p:HomePose,side:Float,out:FloatArray,j:Int,finWave:Float) {
        val k=i*6
        val u=i.toFloat()/N
        val q=(v-mid[i])/radius[i]
        val fin=column.fin*sm(.1f,.65f,q)
        val rad=radius[i]*ratio*.53f*sqrt(max(0f,1-q*q))*column.radial
        var z=side*(rad*column.gillScale+.047f*fin*p.amp*column.depthBeat)*(1-focus)
        val tip=sm(.58f,1f,abs(q))*column.tip
        var local=(v-.5f)*ratio+.018f*fin*p.amp*finWave+
            .012f*tip*p.amp*column.tipWave+column.twist+column.bite*max(q,0f)*p.bite
        if(p.finBeat>0 && focus<1) {
            local+=(.019f*column.cheek*column.swing+.041f*fin*(.42f+p.amp)*column.stroke)*(1-focus)
            z+=(fin*.055f*column.lift+side*rad*.028f*p.breath*column.swing)*(1-focus)
            if(u<.225f) {
                val jaw=column.jaw*sm(0f,.22f,q)
                val gap=if(style==SwimStyle.Mandarin).047f else .015f
                local+=gap*jaw*column.gape*(1-focus)
            }
        }
        val rr=local*rollCos[i]+z*spine[k+5]
        val transverse=z*rollCos[i]-local*spine[k+5]
        val depth=spine[k+2]-spine[N*3+2]+spine[k+4]*transverse
        val scale=p.w/(1-.29f*depth)
        out[j]=(spine[k]-spine[N*3]-spine[k+3]*transverse)*scale
        out[j+1]=(spine[k+1]-spine[N*3+1]+rr+.17f*depth)*scale
    }
    private fun endpoints(p:HomePose) {
        spine(p)
        column.solve(p,0f,0f,style,focus)
        project(0,mid[0],p,0f,ends,0,sin(p.phase*.6f-2*mid[0]))
        column.solve(p,1f,0f,style,focus)
        project(N,mid[N],p,0f,ends,2,sin(p.phase*.6f-2*mid[N]))
    }
    fun anchor(p:HomePose,tail:Boolean):PointF {
        focus=0f; endpoints(p)
        val k=if(tail) 2 else 0
        val a=p.angle*.017453293f
        return PointF(p.x+ends[k]*cos(a)-ends[k+1]*sin(a),p.y+ends[k]*sin(a)+ends[k+1]*cos(a))
    }
    /** Evaluate once, draw multiple depth passes without re-solving the pose. */
    fun pose(base:HomePose,photo:RectF?,progress:Float,shine:Float=-1f,keepVisible:Boolean=false,
             kind:SwimStyle=SwimStyle.Grass,sun:Float=0f,world:Float=base.t,
             departure:PondDeparture?=null, leftPx:Float=0f, topPx:Float=0f, unitPx:Float=1f) {
        style=kind
        focus=sm(.035f,.81f,progress)
        val turn=1-sm(0f,.47f,progress)
        val p=if(progress<=0) base else base.copy(yaw=base.yaw*turn,bend=base.bend*turn,
            amp=base.amp*(1-sm(.15f,.73f,progress)),arch=base.arch*(1-focus),bank=base.bank*turn,
            wet=base.wet*(1-sm(.12f,.76f,progress)),kick=base.kick*(1-focus),twist=base.twist*(1-focus),bite=base.bite*(1-focus))
        endpoints(p)
        var angle=p.angle*.017453293f
        var x=p.x;var y=p.y;var scale=1f
        if(photo!=null && focus>0f) {
            val dx=(tailX-mouthX)*photo.width()
            val dy=(tailY-mouthY)*photo.height()
            val ax=ends[2]-ends[0];val ay=ends[3]-ends[1]
            val delta=atan2(dy,dx)-atan2(ay,ax)-angle
            angle+=atan2(sin(delta),cos(delta))*focus*sm(.2f,.44f,progress)
            val horizontal=abs(dy)<.6f*hypot(dx,dy)
            val swell=if(horizontal) 1-.145f*sm(.14f,.55f,progress)*(1-sm(.68f,.81f,progress)) else 1+.052f*sin(PI.toFloat()*focus)
            scale=mix(1f,hypot(dx,dy)/max(hypot(ax,ay),p.w*.62f),focus)*swell
            val cx=(ends[0]+ends[2])*.5f*scale
            val cy=(ends[1]+ends[3])*.5f*scale
            x=mix(x,photo.left+mouthX*photo.width()+dx*.5f-cx*cos(angle)+cy*sin(angle),if(horizontal) sm(.01f,.56f,progress) else focus)
            y=mix(y,photo.top+mouthY*photo.height()+dy*.5f-cx*sin(angle)-cy*cos(angle),focus)-14*sin(PI.toFloat()*focus)
        }
        val cs=cos(angle)*scale; val sn=sin(angle)*scale
        var left=Float.MAX_VALUE
        var right=-left
        var top=left
        var bottom=right
        for(j in 0..M) {
            val v=j.toFloat()/M
            rowWave[j]=1.2f*sin(8*v+world)
            rowFin[j]=sin(p.phase*.6f-2*v)
        }
        val spot=.45f+.21f*sin(world*1.7f)
        val hold = if (departure == null) 0f else 1f-sm(.36f,.94f,p.t+4.8f)
        tail.set(x+cs*ends[2]-sn*ends[3],y+sn*ends[2]+cs*ends[3])
        for(i in 0..N) {
            val side=sm(-.32f,.32f,spine[i*6+4])*2-1
            val u=i.toFloat()/N
            column.solve(p,u,side,style,focus)
            var shiftX=0f
            var shiftY=0f
            if (hold>0f && departure!=null) {
                val goal=departure.station(u)
                project(i,mid[i],p,side,ends,0,sin(p.phase*.6f-2*mid[i]))
                shiftX=hold*((goal.x+leftPx)/unitPx-(x+cs*ends[0]-sn*ends[1]))
                shiftY=hold*((goal.y+topPx)/unitPx-(y+sn*ends[0]+cs*ends[1]))
                if(i==N) tail.set(x+cs*ends[0]-sn*ends[1]+shiftX,y+sn*ends[0]+cs*ends[1]+shiftY)
            }
            val glint=max(0f,1-abs(shine-u)*6)
            val beam=max(0f,1-abs(spot-u)*6)*.21f
            for(j in 0..M) {
                val v=j.toFloat()/M
                val n=j*(N+1)+i
                val k=n*2
                project(i,v,p,side,mesh,k,rowFin[j])
                val a=mesh[k];val b=mesh[k+1]
                mesh[k]=x+cs*a-sn*b+shiftX
                mesh[k+1]=y+sn*a+cs*b+shiftY
                if(abs(v-mid[i])<=radius[i]+.02f) {
                    top=min(top,mesh[k+1]);bottom=max(bottom,mesh[k+1])
                    left=min(left,mesh[k]);right=max(right,mesh[k])
                }
                val sparkle=max(0f,1-abs(sin(u*18+v*8-p.t*3)+cos(u*12-v*9+p.t*2)))
                val crest=max(0f,1-abs(sin(13*u+3.2f*v+rowWave[j]-world*1.93f+x*.007f)))
                val lightBand=sun*(beam+.16f*crest*crest*crest)*sm(.82f,.18f,v)
                val sparkle2=sparkle*sparkle
                val l=(1-.12f*p.wet-.1f*(v-mid[i])/radius[i]*p.wet+.2f*sparkle2*sparkle2*sparkle+lightBand+glint*.3f).coerceIn(.54f,1f)
                light[n]=Color.rgb((255*l).toInt(),min(255,(258*l).toInt()),min(255,(265*l).toInt()))
            }
        }
        bounds.set(left,top,right,bottom)
        if(keepVisible && right>left) {
            // Correct only the projected silhouette at the edge, never the photographed anchors.
            val fit=min(1f,387/(right-left))
            val shift=(3-left*fit).coerceAtLeast(0f)+min(0f,390-right*fit)
            bounds.set(left*fit+shift,top,right*fit+shift,bottom)
            tail.x=tail.x*fit+shift
            if(shift!=0f || fit!=1f) for(n in mesh.indices step 2) mesh[n]=mesh[n]*fit+shift
        }
    }
    fun draw(c:Canvas,opacity:Float,shade:Boolean=false) {
        if(!active || opacity<=0f) return
        brush.alpha=(opacity*255).toInt().coerceIn(0,255)
        brush.colorFilter=if(shade) shadow else null
        c.drawBitmapMesh(skin,N,M,mesh,0,light,0,brush)
    }
}
