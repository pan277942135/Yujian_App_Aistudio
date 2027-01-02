package com.yujian.ai.ui.home.aquaglass

import android.graphics.Canvas
import android.graphics.RectF
import com.yujian.ai.ui.recognition.v3.HomePose
import com.yujian.ai.ui.recognition.v3.HomeRealmBody
import com.yujian.ai.ui.recognition.v3.RealmMotion
import com.yujian.ai.ui.recognition.v3.RealmSchool
import com.yujian.ai.ui.recognition.v3.RealmWave
import com.yujian.ai.ui.recognition.v3.RealmMotion.sm
import kotlin.math.*

internal class SchoolHit {
    lateinit var id:String
    lateinit var version:String
    lateinit var pose:HomePose
    val rim=RectF()
    var leader=false
    fun contains(x:Float,y:Float)=x>=rim.left-8 && x<=rim.right+8 && y>=rim.top-7 && y<=rim.bottom+7
}

internal class RealmWorld(val h:Float) {
    private val hits=Array(5){SchoolHit()}
    private var count=0
    private val previous=mutableMapOf<String,HomePose>()
    private var focus=-2f
    private val order=IntArray(4)
    private val poses=arrayOfNulls<HomePose>(4)
    var leaderId:String?=null
    var leaderVersion:String?=null
    var held:RealmArt?=null
    var school:List<SchoolFish> = emptyList()
    var mix=0f
    var now=0f
    var age=0f
    var slideAge=0f
    var wave:RealmWave?=null
    var landing=false
    // Only the just-landed record may continue on the reflected lane.
    var rightwardLanding: Pair<String,String>? = null
    val touches=ArrayDeque<RealmWave>(4)
    private var initialized=false
    fun tick(dt:Float,run:Boolean,drag:Boolean,target:Boolean,reduced:Boolean) {
        now+=dt
        if(run) age+=dt
        if(drag) slideAge+=dt else slideAge=0f
        if(now-focus>1.12f && previous.isNotEmpty()) previous.clear()
        while(touches.isNotEmpty() && now-touches.first().time>1.26f) touches.removeFirst()
        if(now-(wave?.time ?: now)>4.2f) wave=null
        val goal=if(target && school.isNotEmpty())1f else 0f
        if(!initialized && school.isNotEmpty() || reduced) mix=goal
        else mix+=(goal-mix).coerceIn(-1.64f*dt,1.64f*dt)
        if(school.isNotEmpty()) initialized=true
    }
    fun startFrame(){ count=0 }
    fun hit(x:Float,y:Float):SchoolHit? {
        if(y !in h*.35f..h*.676f) return null
        for(i in count-1 downTo 0) if(hits[i].contains(x,y)) return hits[i]
        return null
    }
    fun mark(id:String,version:String,p:HomePose,body:HomeRealmBody,leader:Boolean){
        if(count>=hits.size) return
        val hit=hits[count++]
        hit.id=id;hit.version=version;hit.pose=p;hit.rim.set(body.bounds);hit.leader=leader
    }
    fun clearInteraction(){
        count=0;previous.clear();held=null;wave=null;touches.clear();landing=false;rightwardLanding=null
    }
    fun promote(id:String,version:String,art:RealmArt):Boolean {
        if((0 until count).none { hits[it].id==id && hits[it].version==version && !hits[it].leader }) return false
        previous.clear()
        for(i in 0 until count) previous[hits[i].id]=hits[i].pose
        focus=now;age=0f;held=held ?: art;count=0;rightwardLanding=null
        return true
    }
    fun touch(x:Float,y:Float,scatter:Boolean){
        val touch=RealmWave(now,x,y)
        if(touches.size==4) touches.removeFirst()
        touches.addLast(touch)
        if(scatter) wave=touch
    }
    fun hero(page:RealmPage,t:Float):HomePose {
        val lane=rightwardLanding
        val pose=RealmMotion.lane(RealmSchool.hero(h,page.style,t,mix,landing && t<1.37f),
            lane != null && lane.first == page.record.id && lane.second == page.version)
        return previous[page.record.id]?.let { RealmSchool.blend(it,pose,sm(0f,.91f,now-focus)) } ?: pose
    }
    fun crowd(c:Canvas,water:RealmWater,page:RealmPage,alpha:Float,free:Boolean) {
        if(mix*alpha<.01f || school.isEmpty()) return
        val lead=if(free && previous.isEmpty()) hero(page,age) else null
        val gap=sm(0f,1f,mix)
        var n=0
        for(j in school.indices) {
            val fish=school[j]
            if(fish.record.id==page.record.id || fish.changes.value!=fish.revision) continue
            var p=RealmSchool.companion(h,fish.style,j,now,wave)
            previous[fish.record.id]?.let { p=RealmSchool.blend(it,p,sm(0f,.96f,now-focus)) }
            if(lead!=null) {
                val near=sm(lead.w*.55f+58,20f,abs(lead.x-p.x))
                val avoid=(lead.w*.22f+p.w*.23f+8-abs(lead.y-p.y)).coerceIn(0f,14f)
                p=p.copy(y=p.y+sign(p.y-lead.y)*avoid*near)
            }
            poses[j]=p
            var k=n++
            while(k>0 && poses[order[k-1]]!!.w>p.w) { order[k]=order[k-1];k-- }
            order[k]=j
        }
        for(k in 0 until n) {
            val j=order[k]
            val fish=school[j]
            val raw=poses[j]!!
            val p=raw.copy(w=raw.w*(.68f+.32f*gap))
            val fade=alpha*gap*(.54f+.35f*sm(54f,146f,raw.w))
            val body=fish.body
            body.pose(p,null,0f,kind=fish.style,sun=water.sun(p.x,p.y,now),world=now)
            water.shadow(c,p,fade)
            body.draw(c,fade)
            water.wake(c,body,p,now,fish.style.seed,fade*.64f)
            if(free) mark(fish.record.id,fish.version,p,body,false)
        }
    }
}
