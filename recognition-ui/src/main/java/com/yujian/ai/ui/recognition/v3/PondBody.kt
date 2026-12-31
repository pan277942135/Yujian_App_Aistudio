package com.yujian.ai.ui.recognition.v3

import android.content.Context
import android.graphics.Bitmap
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.asAndroidBitmap
import com.yujian.ai.ui.recognition.realm.*
import kotlin.math.*

internal class PondBody(
    val center: Offset, val length: Float, val sign: Int, val rotation: Float, val aspect: Double,
    val vertices: FloatArray, val stations: IntArray, val indices: ShortArray,
) {
    fun mirror(x: Double) = if (sign < 0) 420-x else x
    fun start(s: RealmSpec, plan: RealmPlan, width: Float): PondStart {
        val box = plan.map(s.fish)
        val scale = box.width/s.cut.width
        val xy = box.topLeft + center*scale
        return PondStart(mirror(xy.x*420.0/width),xy.y*420.0/width,length*scale*420.0/width)
    }

    companion object {
        // Both fresh and archived M0 are already upright. Never apply EXIF a second time.
        fun heading(w:Int,h:Int,raw:IntArray, decision:SwimEvidence.Decision?, turn:Float?): Pair<Offset,Int> {
            val profile by lazy { BodyProfile(w,h,raw,robust=true) }
            val original = decision ?: SwimEvidence.inspect(profile,raw)
            // Reopening can recover a valid axial pose only from this record's bound M0.
            val trunk = if (decision==null) {
                val fins = FinEvidence.inspect(profile,raw,raw,profile.gaps())
                TrunkEvidence.inspect(profile,raw,fins.takeIf { it.axis!=null } ?: original)
            } else null
            val evidence = trunk?.decision ?: original
            val head = requireNotNull(evidence.axis) { evidence.reason }
            val angle = requireNotNull(if (decision == null) DorsalVote.check(profile,raw,head).turn ?: trunk?.turn else turn) {
                "DORSAL_CONFLICT"
            }
            val side = if (cos(atan2(head.y,head.x)+angle)>0) -1 else 1
            require(abs(sin(DorsalVote.turn(head,side)-angle))<.01f && abs(head.getDistance()-1)<.01f)
            return head to side
        }

        // Fit cross sections in the actual camera basis, not the axis-aligned crop.
        fun fit(w:Int,h:Int,pixels:IntArray,pad:Int,head:Offset,side:Int): PondBody {
            val axis = -head
            val down = Offset(head.y,-head.x)*side.toFloat()
            var left = Float.MAX_VALUE
            var right = -left
            var top = left
            var bottom = right
            fun scan(visit:(Float,Float)->Unit) {
                for (i in pixels.indices) if (pixels[i] ushr 24 > 8) {
                    val x = (i%w)+.5f-pad
                    val y = (i/w)+.5f-pad
                    visit(axis.x*x+axis.y*y,down.x*x+down.y*y)
                }
            }
            scan { u,v ->
                left=min(left,u); right=max(right,u)
                top=min(top,v); bottom=max(bottom,v)
            }
            require(right-left>60 && bottom-top>8 && bottom-top<right-left) { "DEGENERATE" }
            left-=1; right+=1; top-=1; bottom+=1
            val length=right-left
            val mid=(top+bottom)/2
            val center=axis*((left+right)/2)+down*mid
            val lo=FloatArray(97) { bottom }
            val hi=FloatArray(97) { top }
            scan { x,y ->
                val j=((x-left)*96/length).roundToInt().coerceIn(0,96)
                lo[j]=min(lo[j],y)
                hi[j]=max(hi[j],y)
            }
            fun span(i:Int)=max(0f,hi[i]-lo[i])
            require((4..92).all { span(it)>0 }) { "BROKEN_CONTOUR" }
            // Only detach a paired fin when a local ventral lobe has support on both sides.
            val anchor=(18..35).maxBy { hi[it]-(hi[it-6]+hi[it+6])*.5f }
            val base=max(hi[anchor-6],hi[anchor+6])
            val fin=hi[anchor]-base
            val hasFin=fin>length*.038f && (anchor-2..anchor+2).all { hi[it]>base+fin*.4f }
            val count=97*49*2+if(hasFin) 23*10*2 else 0
            val data=FloatArray(count*8)
            val stations=IntArray(count)
            val indices=ShortArray(96*48*12+if(hasFin)22*9*12 else 0)
            var n=0
            var m=0
            fun point(i:Int,u:Float,v:Float,r:Float,part:Int,x:Float,y:Float,q:Float) {
                val src=axis*x+down*y
                val j=n*8
                stations[n++]=i
                data[j]=u; data[j+1]=v; data[j+2]=r; data[j+3]=part.toFloat()
                data[j+4]=(src.x+pad)/w; data[j+5]=(src.y+pad)/h
                data[j+6]=(y-mid)/length; data[j+7]=q
            }
            fun cell(rows:Int) {
                val a=n-1
                indices[m++]=(a-rows-1).toShort(); indices[m++]=(a-rows).toShort(); indices[m++]=a.toShort()
                indices[m++]=a.toShort(); indices[m++]=(a-1).toShort(); indices[m++]=(a-rows-1).toShort()
            }
            for (face in listOf(1,-1)) for(i in 0..96) {
                val u=i/96f
                val local=max(1f,span(i))
                val radius=min(local*.28f,length*.095f)*(1-.85f*pondEase(.66,.9,u.toDouble()).toFloat())
                for(j in 0..48) {
                    val v=j/48f
                    val y=top+v*(bottom-top)
                    val q=((2*y-lo[i]-hi[i])/local).coerceIn(-1f,1f)
                    val r=face*max(.0001f,radius/length*sqrt(1-q*q))
                    val part=when {
                        i !in 18..75 -> 0
                        q<-.8f && lo[i]+length*.02f<min(lo[i-8],lo[i+8]) -> 1
                        q>.8f && hi[i]-length*.02f>max(hi[i-8],hi[i+8]) -> 2
                        else -> 0
                    }
                    point(i,u,v,r,part,left+u*length,y,q)
                    if(i>0 && j>0) cell(49)
                }
            }
            if(hasFin) for(face in listOf(1,-1)) for(i in 0..22) for(j in 0..9) {
                val u=i/22f
                val v=j/9f
                val a=anchor+(u-.5f)*6
                point(anchor,u,v,face*fin/length,3,left+a*length,base+v*fin,(base-mid)/length)
                if(i>0 && j>0) cell(10)
            }
            return PondBody(center,length,side,atan2(axis.y,axis.x*side),(bottom-top).toDouble()/length,data,stations,indices)
        }
    }
}

internal class PondScene(val body:PondBody,val texture:Bitmap,val front:Bitmap,val tall:Bitmap,
                         val water:RealmPairs.Water,val crop:Float) {
    val brook = water == RealmPairs.brook
    val night = water.scene.id=="r262_moon"
    companion object {
        suspend fun prepare(context:Context, master:RealmMaster, onRig: suspend (SwimRig) -> Unit): PondScene {
            val s=master.spec
            val original=RealmPairs.archived.single { (a,b) ->
                a.id==s.scene && a.version==s.revision && a.sha256==s.sceneSha && b.sha256==s.cardHash
            }
            val water=requireNotNull(RealmPairs.lighting(s.scene,s.revision,s.sceneSha))
            val layer=requireNotNull(master.pondFinish?.takeIf { it.complete || (master.canArchive && it.animationReady) }) { "NO_SAFE_DISPLAY" }
            require(master.raw.width==s.cut.width.toInt() && master.raw.height==s.cut.height.toInt())
            val raw=master.workRaw
            require(raw.width==layer.workImage.width && raw.height==layer.workImage.height)
            require(raw.width.toLong()*raw.height<=FishWorkGrid.PIXELS)
            val m0=IntArray(raw.width*raw.height)
            raw.getPixels(m0,0,raw.width,0,0,raw.width,raw.height)
            val (head,side)=PondBody.heading(raw.width,raw.height,m0,layer.direction,layer.turn)
            val (image,pad)=master.pondTexture(layer)
            // Decorative trim must never stretch the measured axis or change body class.
            val fitted=PondBody.fit(raw.width,raw.height,m0,0,head,side)
            if(pad!=0) for(i in fitted.vertices.indices step 8) {
                fitted.vertices[i+4]=(fitted.vertices[i+4]*raw.width+pad)/image.width
                fitted.vertices[i+5]=(fitted.vertices[i+5]*raw.height+pad)/image.height
            }
            val sx=s.cut.width/raw.width
            val sy=s.cut.height/raw.height
            val body=if(sx==1f && sy==1f) fitted else PondBody(
                Offset(fitted.center.x*sx,fitted.center.y*sy),
                fitted.length*hypot(head.x*sx,head.y*sy),fitted.sign,fitted.rotation,
                fitted.aspect,fitted.vertices,fitted.stations,fitted.indices)
            val axis = -head
            val down = Offset(head.y,-head.x)
            val spans = IntArray(33)
            val a = FloatArray(33) { Float.MAX_VALUE }
            val b = FloatArray(33) { -Float.MAX_VALUE }
            var minU = Float.MAX_VALUE
            var maxU = -Float.MAX_VALUE
            for(i in m0.indices) if(m0[i] ushr 24 >= 130) {
                val x=i%raw.width+.5f-fitted.center.x
                val y=i/raw.width+.5f-fitted.center.y
                val u=x*axis.x+y*axis.y
                minU=min(minU,u)
                maxU=max(maxU,u)
                val j=((u/fitted.length+.5f)*64).roundToInt()-14
                if(j in spans.indices) {
                    val h=x*down.x+y*down.y
                    a[j]=min(a[j],h)
                    b[j]=max(b[j],h)
                }
            }
            for(i in spans.indices) spans[i]=max(0f,b[i]-a[i]).toInt()
            spans.sort()
            val span=(maxU-minU).coerceIn(.7f*fitted.length,fitted.length)
            onRig(SwimRig(body,image,spans[16]/span < .296f,(span/fitted.length).toDouble()))
            val pair=original
            val loader=FishRealmAssetLoader(context)
            suspend fun decode(scene:FishRealmScene):Bitmap {
                val a=loader.load(scene) as FishRealmAssetResult.Ready
                require(a.shaVerified && a.sourceWidth==scene.width && a.sourceHeight==scene.height)
                return a.image.asAndroidBitmap()
            }
            val tall=decode(pair.first)
            val front=if (pair.second.file==pair.first.file) tall else decode(pair.second)
            val crop=when(s.scene) {
                "r262_valley","r262_reeds" -> .22f
                "r262_alpine" -> .18f
                "r262_lotus" -> .215f
                "r262_moon" -> .20f
                else -> 0f
            }
            return PondScene(body,image,front,tall,water,crop)
        }
    }
}
