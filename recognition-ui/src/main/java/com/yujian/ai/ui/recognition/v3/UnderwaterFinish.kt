package com.yujian.ai.ui.recognition.v3

import android.graphics.*
import android.util.Log
import com.yujian.ai.recognition.ui.BuildConfig
import kotlin.math.*

/** A single immutable wet endpoint. The scan, the photo and the stored R14 cutout stay raw. */
internal class UnderwaterFinish(val image: Bitmap, val shadow: Bitmap, val glint: Bitmap?, val complete: Boolean) {
    companion object {
        val variant: Int get() = BodyRepair.VERSION*4 +
            (if (BuildConfig.R22_TEXTURE) 2 else 0) + (if (BuildConfig.R22_RIM) 1 else 0)

        fun from(image: Bitmap, spec: RealmSpec, light: Bitmap? = null, complete: Boolean = true): UnderwaterFinish {
            require(image.width == spec.cut.width.toInt() && image.height == spec.cut.height.toInt())
            val blur = Paint().apply {
                maskFilter = BlurMaskFilter(11*spec.unit/spec.rawScale, BlurMaskFilter.Blur.NORMAL)
            }
            return UnderwaterFinish(image, image.extractAlpha(blur,IntArray(2)), light, complete)
        }

        fun build(raw: Bitmap, wet: Bitmap, photo: Bitmap, background: Bitmap,
                  spec: RealmSpec, expired: () -> Boolean, reject: (String) -> Unit = {}): UnderwaterFinish? {
            val w=raw.width
            val h=raw.height
            fun rejected(reason: String): UnderwaterFinish? {
                reject(reason)
                Log.i("FishV9","attempt=${spec.owner.attempt} size=${w}x$h reason=$reason")
                return null
            }
            // Bound JVM buffers, native bitmap payloads, shadow and upload staging.
            if (w.toLong()*h > 380000) return rejected("RESOURCE_PIXEL_CAP")
            if (min(w,h)<24) return rejected("POSE_TOO_SMALL")
            if (photo.width!=spec.uprightWidth ||
                photo.height!=spec.uprightHeight ||
                (android.os.Build.VERSION.SDK_INT >= 26 && photo.config == Bitmap.Config.HARDWARE)) return rejected("PHOTO_INACCESSIBLE")
            val blur=ceil(24*spec.unit/spec.rawScale).toInt()
            if ((w+blur.toLong())*(h+blur.toLong()) > 600000) return rejected("RESOURCE_BLUR_CAP")
            val pixels=IntArray(w*h)
            raw.getPixels(pixels,0,w,0,0,w,h)
            val shape=BodyProfile(w,h,pixels)
            if (shape.thickness<16 || shape.length<shape.thickness*1.6) return rejected("POSE_ASPECT")
            if (expired()) return null
            val source=IntArray(w*h)
            photo.getPixels(source,0,w,spec.cut.left.toInt(),spec.cut.top.toInt(),w,h)
            val changes=BodyRepair.correct(shape,source,pixels,BuildConfig.R22_TEXTURE) { x,y ->
                val px = spec.cut.left.toInt()+x
                val py = spec.cut.top.toInt()+y
                if (px in 0 until photo.width && py in 0 until photo.height) photo.getPixel(px,py) else null
            }
            Log.i("FishV9","v=${BodyRepair.VERSION} source=${changes.source} removed=${changes.removed} " +
                "cleaned=${changes.cleaned} unknown=${changes.unknown} texture=${changes.texture} donors=${changes.donors} " +
                "decisions=${changes.regions.map { listOf(it.action,it.crossing,it.donorShift,it.donorInset) }}")
            if (expired()) return null
            val out=IntArray(w*h)
            wet.getPixels(out,0,w,0,0,w,h)
            val profile = if (changes.source+changes.texture+changes.removed==0) shape else BodyProfile(w,h,pixels)
            val fish = spec.fish
            val highlights = if (BuildConfig.R22_GLINT && BuildConfig.R22_RIM) IntArray(w*h) else null
            val footprint = (1f/spec.rawScale).coerceIn(.6f,3f)
            val rim = (spec.unit/spec.rawScale).coerceIn(.6f,profile.thickness*.15f)
            val band = ceil(max(footprint,rim)+2f).toInt()
            val blocked = Array(2) { BooleanArray(profile.length) }
            for (region in changes.regions) {
                val gap = region.gap
                if (!gap.safe || region.action == BodyRepair.Action.UNCERTAIN ||
                    (region.action == BodyRepair.Action.OCCLUSION && region.donorShift==0))
                    blocked[if (gap.side < 0) 0 else 1].fill(true,
                        max(0,gap.left-band), min(profile.length,gap.right+band+1))
            }
            var edges = 0
            for (side in intArrayOf(-1,1)) for (x in 2 until profile.length-2) {
                if (x%64==0 && expired()) return null
                val y=profile.edge(side,x)
                val old=shape.edge(side,x)
                // Reuse the original wet colours for all unmodified pixels. New pixels pass
                // through the same environment sampler exactly once.
                if (y!=old) {
                    // Include decontaminated samples just inside the former seam.
                    val innerEdge = if (changes.cleaned > 0) (old-side*BodyRepair.MAX_FRINGE).coerceIn(0,profile.cross-1) else old
                    for (k in minOf(y,old,innerEdge)..maxOf(y,old,innerEdge)) {
                        val i=profile.index(x,k)
                        if (pixels[i] ushr 24==0) { out[i]=0; continue }
                        val u=(fish.left+(i%w+.5f)*spec.rawScale)*420/spec.width
                        val v=(fish.top+(i/w+.5f)*spec.rawScale)*935/spec.height
                        val ex=((u+12*spec.side)*background.width/420).toInt().coerceIn(0,background.width-1)
                        val ey=((v-8)*background.height/935).toInt().coerceIn(0,background.height-1)
                        out[i]=RealmColor.wet(pixels,w,i,u,v,background.getPixel(ex,ey))
                    }
                }
                if (blocked[if (side < 0) 0 else 1][x] || profile.protected(x) || y !in band until profile.cross-band) continue
                val prev=profile.edge(side,x-1)
                val next=profile.edge(side,x+1)
                if (abs(prev-next)>4 || abs(prev+next-2*y)>2) continue
                val slope=(next-prev)*.5f
                val norm=sqrt(1+slope*slope)
                val light=if (profile.vertical) side*(slope-spec.side*.4f)/norm else side*(slope*spec.side*.4f-1)/norm
                val inner=out[profile.index(x,y-side*band)]
                if (inner ushr 24 != 255) continue
                // Local linear iso-contour, signed distance negative inside. Retain
                // subpixel edge position from the original alpha and limit curvature.
                val phase=((pixels[profile.index(x,y)] ushr 24)/255f-.5f +
                    side*(prev+next-2*y)*.15f).coerceIn(.05f,.5f)
                for (j in 0..band) {
                    val i=profile.index(x,y-side*j)
                    val rgb=out[i]
                    if (rgb ushr 24 == 0) break
                    val sdf=-(j+phase)/norm
                    if (-sdf > max(rim,footprint)) break
                    val coverage=(.5f-sdf/(1.5f*footprint)).coerceIn(0f,1f)
                    val alpha=min(pixels[i] ushr 24,(255*coverage).roundToInt())
                    var color=rgb
                    if (j==0 && BodyRepair.distance(rgb,inner)>70)
                        color=BodyRepair.mix(rgb,inner,.34f)
                    if (BuildConfig.R22_RIM && -sdf < rim) {
                        val weight=(1+sdf/rim)*abs(light).coerceAtMost(1f)
                        color=BodyRepair.mix(color,if(light>0) 0xffffedc8.toInt() else 0xff093747.toInt(),
                            weight*(if(light>0) .05f else .03f))
                        if (highlights!=null && light>.45f && (color shr 8 and 255)<210) {
                            val peak=max(0f,1f-abs(x.toFloat()/profile.length-.46f)/.14f)
                            highlights[i]=((alpha*.03f*weight*peak).roundToInt() shl 24) or 0x00fff4cf
                        }
                    }
                    out[i]=(alpha shl 24) or (color and 0xffffff)
                    edges++
                }
            }
            if (expired() || edges+changes.source+changes.texture+changes.removed==0) return null
            val image=Bitmap.createBitmap(out,w,h,Bitmap.Config.ARGB_8888)
            val glint=highlights?.let { Bitmap.createBitmap(it,w,h,Bitmap.Config.ARGB_8888) }
            image.prepareToDraw()
            glint?.prepareToDraw()
            val complete = changes.regions.none {
                it.action == BodyRepair.Action.UNCERTAIN || it.action == BodyRepair.Action.PROTECT ||
                    (it.action == BodyRepair.Action.OCCLUSION && it.donorShift == 0)
            }
            return from(image,spec,glint,complete)
        }
    }
}
