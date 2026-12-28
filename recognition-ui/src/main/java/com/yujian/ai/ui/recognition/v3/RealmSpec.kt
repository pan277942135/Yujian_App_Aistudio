package com.yujian.ai.ui.recognition.v3

import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import kotlin.math.*

/** Coordinates stay in the original full-window projection, including after a cold read. */
data class RealmSpec(
    val owner: ScanOwner, val maskSha: String, val scene: String, val revision: Int, val sceneSha: String,
    val width: Float, val height: Float, val crop: Rect, val photo: Rect,
    val uprightWidth: Int, val uprightHeight: Int, val cut: Rect, val bounds: Rect,
    val centroid: Offset, val side: Int,
    val material: String = "A", val cardHash: String = "",
) {
    init {
        require(owner.attempt.isNotBlank() && owner.session.isNotBlank() && owner.image.isNotBlank())
        require(listOf(maskSha,owner.sha,sceneSha).all { it.matches(Regex("[a-fA-F0-9]{64}")) })
        require(material in setOf("A","B","C") || V131Options.parse(material)!=null)
        require(cardHash.isEmpty() || cardHash.matches(Regex("[a-f0-9]{64}")))
        require(side==1 || side == -1)
        require(width in 1f..16384f && height in 1f..16384f && uprightWidth>0 && uprightHeight>0)
        require(listOf(crop,photo,cut,bounds).all { it.isFinite && !it.isEmpty })
        require(cut.left>=0 && cut.top>=0 && cut.right<=uprightWidth && cut.bottom<=uprightHeight)
        require(bounds.left>=0 && bounds.top>=0 && bounds.right<=width+.1f && bounds.bottom<=height+.1f)
        require(centroid in bounds && abs(photo.width*uprightHeight/(photo.height*uprightWidth)-1)<.002f)
    }
    val unit get() = min(width/420,height/935)
    val rawScale get() = photo.width/uprightWidth
    val fish get() = Rect(photo.topLeft+cut.topLeft*rawScale,photo.topLeft+cut.bottomRight*rawScale)
    fun source(w:Float,h:Float): RealmPlan {
        val scale=min(w/uprightWidth,h/uprightHeight)
        val s=scale/rawScale
        return RealmPlan(s,Offset((w-uprightWidth*scale)*.5f,(h-uprightHeight*scale)*.5f)-photo.topLeft*s)
    }

    /** Result, detail and shared travel resolve in the same upright photo coordinates.
     * The persisted bounds already use exclusive right and bottom coordinates. */
    fun immersed(w:Float,h:Float):RealmPlan {
        if (w<=0f || h<=0f) return source(w,h)
        val left=(bounds.left-photo.left).coerceIn(0f,photo.width)
        val right=(bounds.right-photo.left).coerceIn(0f,photo.width)
        val top=(bounds.top-photo.top).coerceIn(0f,photo.height)
        val bottom=(bounds.bottom-photo.top).coerceIn(0f,photo.height)
        if (right<=left || bottom<=top) return source(w,h)
        val cover=max(w/photo.width,h/photo.height)
        val k=minOf(cover,.964f*w/(right-left),.94f*h/(bottom-top))
        fun axis(size:Float,dim:Float,start:Float,end:Float,lo:Float,hi:Float,focus:Float):Float {
            if (dim<=size) return (size-dim)/2
            val low=max(size-dim,lo-start*k)
            val high=min(0f,size-hi-end*k)
            val preferred=focus-(start+end)*k/2
            return if (low<=high) preferred.coerceIn(low,high) else preferred.coerceIn(size-dim,0f)
        }
        val x=axis(w,photo.width*k,left,right,.018f*w,.018f*w,.5f*w)
        val y=axis(h,photo.height*k,top,bottom,.03f*h,.03f*h,.5f*h)
        return RealmPlan(k,Offset(x,y)-photo.topLeft*k)
    }

    fun card(w:Float,h:Float,radius:Float=0f): RealmPlan {
        if (cardHash.isNotEmpty() && w > 0f && h > 0f) {
            val plate = com.yujian.ai.ui.recognition.realm.RealmPairs.archived.firstOrNull {
                it.first.id == scene && it.first.version == revision && it.second.sha256 == cardHash
            }?.second
            if (plate != null) {
                val surface = when (scene) {
                    "r262_valley" -> .28f
                    "r262_alpine" -> .27f
                    "r262_moon" -> .295f
                    else -> .30f
                }
                val extent = max(w * plate.height / plate.width, h)
                val water = (h - extent) * plate.anchorY + extent * surface
                // Keep the entire source crop including the optional outside rim below the toolbar.
                val top = maxOf(min(.26f*h,.235f*w),min(.38f*h,.345f*w),water+.022f*w).coerceAtMost(.62f*h)
                val bottom = .075f*h
                val pad = rawScale * (if (material == "A") 1f else 17f)
                val box = fish.inflate(pad)
                val fit = min(w/(1.18f*box.width),(h-top-bottom)/box.height)
                return RealmPlan(fit,Offset(w/2,(h+top-bottom)/2)-box.center*fit)
            }
        }
        val k = min(w/(1.18f*bounds.width),h/(1.18f*bounds.height))
        val center = Offset(w/2,h/2)
        val r = radius.coerceIn(0f,min(w,h)/2)
        fun safe(s:Float):Boolean {
            val dx=max(0f,(s*bounds.width-w)/2+r)
            val dy=max(0f,(s*bounds.height-h)/2+r)
            return dx*dx+dy*dy <= r*r
        }
        var lo=k
        if (!safe(k)) {
            lo=0f
            var hi=k
            repeat(18) { val mid=(lo+hi)/2; if(safe(mid)) lo=mid else hi=mid }
        }
        return RealmPlan(lo,center-bounds.center*lo,lo<k)
    }

    fun flip(w:Float,h:Float,t:Float,radius:Float,from:RealmPlan=source(w,h),hold:Boolean=false):RealmPlan {
        val to=if(hold) from else card(w,h,radius)
        val b=R13.ease(77f,497f,t)
        if (b<=0) return from
        if (b>=1) return to
        val unit=w/334
        val lift=sin(PI.toFloat()*b)
        val origin=from.map(bounds.center)
        val center=origin*(1-b)+to.map(bounds.center)*b
        val base=from.scale*(1-b)+to.scale*b
        val shift=min(22*unit*lift,max(0f,center.y-base*bounds.height/2))
        val y=center.y-shift
        val room=min(min(center.x,w-center.x)*2/bounds.width,min(y,h-y)*2/bounds.height)
        val k=min(room,base+to.scale*lift*if(bounds.width>=bounds.height) .043f else .09f)
        return RealmPlan(k,Offset(center.x,y)-bounds.center*k)
    }

    companion object {
        // Fixed coefficients and projection convention. A change requires a new reader version.
        const val VERSION = "R14.1/P0.1/sRGB/edge.78.12/env.05/wave.06/side7y9r11a08/light04fall027/fit1.18"
        fun wet(s:Float, handoff:Float = 5680f) = if (s<handoff) R13.ease(2500f,3600f,s) else
            1-R13.ease(220f,315f,(s-handoff)*440/520)
        fun worldAlpha(h:Float) = 1-R13.ease(215f,335f,h)
        fun band(position:Float,limit:Float,extent:Float,unit:Float):Float =
            if (position<0) min(8*unit,limit)*(-position/extent).coerceIn(0f,1f)
            else if (position>limit) limit-min(8*unit,limit)*((position-limit)/extent).coerceIn(0f,1f)
            else position
    }
}
data class RealmPlan(val scale:Float,val offset:Offset,val roundedSafety:Boolean=false) {
    fun map(p:Offset)=offset+p*scale
    fun map(r:Rect)=Rect(map(r.topLeft),map(r.bottomRight))
    fun bounce(c:Offset,k:Float)=RealmPlan(scale*k,map(c)-c*(scale*k))
}

internal object RealmColor {
    private fun channel(c:Int,shift:Int)=(c ushr shift) and 255
    fun side(sample:(Int,Int)->Int):Int {
        fun luma(x:Int):Double {
            var value=0.0
            for(dy in -20..20 step 5) for(dx in -20..20 step 5) {
                val rgb=sample(x+dx,170+dy)
                value+=.2126*channel(rgb,16)+.7152*channel(rgb,8)+.0722*channel(rgb,0)
            }
            return value/81
        }
        return if(luma(92)>=luma(328)) 1 else -1
    }
    fun wet(raw:IntArray,w:Int,i:Int,x:Float,y:Float,env:Int):Int {
        val rgb=raw[i]
        val a=rgb ushr 24
        if(a==0) return 0
        var edge=255
        var inside=0
        for(j in 0..3) {
            val n=when(j){
                0->if (i%w==0) -1 else i-1
                1->if (i%w==w-1) -1 else i+1
                2->i-w
                else->i+w
            }
            val c=if(n in raw.indices) raw[n] else 0
            edge=min(edge,c ushr 24)
            if(inside==0 && (c ushr 24)==255) inside=c
        }
        val alpha=max(1,(a*(.78+.22*edge/255)).roundToInt())
        val caustic=max(0.0,sin(.051*x+.024*y+1.2*sin(.022*y))).pow(6)*
            (.55+.45*cos(.029*y+.006*x).pow(2))
        fun adjusted(s:Int):Int {
            val c=channel(rgb,s)
            val inner=if(edge<255 && inside!=0) .88*c+.12*channel(inside,s) else c.toDouble()
            val wet=.95*inner+.05*channel(env,s)
            return (wet+(255-wet)*.06*caustic).roundToInt().coerceIn(0,255) shl s
        }
        return (alpha shl 24) or adjusted(16) or adjusted(8) or adjusted(0)
    }
}
