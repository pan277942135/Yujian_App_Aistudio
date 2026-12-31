package com.yujian.ai.ui.recognition.v3

import android.content.res.AssetManager
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.util.Log
import android.util.LruCache
import com.yujian.ai.recognition.ui.BuildConfig
import java.security.MessageDigest
import java.util.concurrent.atomic.AtomicLong
import kotlin.random.Random

internal enum class WaterLight(val file:String,val width:Int,val height:Int,val digest:String) {
    A("A_deep_teal.png",724,2172,"73b3ba59d63dbda1aa355c9c5ba1dc995291f796353d427000233dacd26e3896"),
    B("B_emerald.png",843,1866,"54367f96ab83adc287036257c83197918fba6f7fe2721bd4e1a9ab8c44287767"),
    C("C_blue_bay.png",724,2172,"199e03e79dd539644f0807eee8c12666d48e0cd5e6ea5003351be2cd82d7bd97")
}

/** A receipt belongs to one accepted exposure, independently of the realm and model. */
internal class CaptureBackdrop(
    val requested:WaterLight=WaterLight.entries[Random.nextInt(3)],
    val token:Long=ids.incrementAndGet(),
    initial:Int=UNSET,
) {
    @Volatile private var choice=initial
    val effective get()=WaterLight.entries.getOrNull(choice)
    val frozen get()=choice!=UNSET
    fun save()=longArrayOf(token,requested.ordinal.toLong(),choice.toLong())

    @Synchronized fun <T:Any> resolve(decode:(WaterLight)->T?):T? {
        if (frozen) return effective?.let(decode)
        for (i in WaterLight.entries.indices) {
            val key=WaterLight.entries[(requested.ordinal+i)%WaterLight.entries.size]
            val result=decode(key)
            if (result!=null) {
                choice=key.ordinal
                return result
            }
        }
        choice=NONE
        return null
    }

    fun prepare(assets:AssetManager?, frame:Boolean):Bitmap? {
        if (!frame) return null
        val result=resolve { key -> assets?.let { decode(it,key) } }
        if (BuildConfig.DEBUG) Log.d("Capture03","token=$token requested=$requested effective=$effective " +
            "bitmap=${result?.width}x${result?.height} fallback=${if (result==null) "WATER" else "NONE"}")
        return result
    }
    companion object {
        private const val UNSET=-2
        private const val NONE=-1
        private val ids=AtomicLong()
        fun restore(data:LongArray)=CaptureBackdrop(WaterLight.entries[data[1].toInt()],data[0],data[2].toInt())
        // Isolate Android objects from the pure token/selection logic.
        private object Images: LruCache<WaterLight,Bitmap>(16*1024*1024) {
            override fun sizeOf(key:WaterLight,value:Bitmap)=value.allocationByteCount
        }
        private fun decode(assets:AssetManager,key:WaterLight):Bitmap? {
            Images.get(key)?.let { return it }
            for (sample in intArrayOf(1,2,4)) {
                try {
                    val bytes=assets.open("capture_light_03/"+key.file).use { it.readBytes() }
                    val sha=MessageDigest.getInstance("SHA-256").digest(bytes)
                    require(sha.indices.all { (sha[it].toInt() and 255)==key.digest.substring(2*it,2*it+2).toInt(16) })
                    val options=BitmapFactory.Options().apply { inSampleSize=sample;inScaled=false }
                    val image=BitmapFactory.decodeByteArray(bytes,0,bytes.size,options) ?: return null
                    require(options.outWidth>0 && options.outHeight>0 &&
                        kotlin.math.abs(image.width*sample-key.width)<sample &&
                        kotlin.math.abs(image.height*sample-key.height)<sample)
                    image.prepareToDraw()
                    Images.put(key,image)
                    return image
                } catch (_:OutOfMemoryError) {
                    Images.evictAll()
                } catch (e:Exception) {
                    if (BuildConfig.DEBUG) Log.w("Capture03","unavailable=$key reason=${e.javaClass.simpleName}")
                    return null
                }
            }
            return null
        }
    }
}
