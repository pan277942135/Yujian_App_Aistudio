package com.yujian.ai.ui.recognition.v3

import android.graphics.Bitmap
import android.os.SystemClock
import com.yujian.ai.ai.FishDetection
import com.yujian.ai.ai.subject.segmentation.MagicTouchPromptMapper
import com.yujian.ai.recognition.ui.BuildConfig

enum class V131Style(val title: String) {
    ORIGINAL("原色"), GOLD("水金流光"), STICKER("奶白贴纸"), GLASS("水晶折光"),
    PEARL("月白珠光"), SUN("浅滩日光"), FADE("入水渐隐");

    fun opacity(time: Float, strength: Int): Float {
        val t = ((time-3180f)/1060f).coerceIn(0f,1f)
        return strength.coerceIn(0,100)/100f * when (this) {
            ORIGINAL -> 0f
            FADE -> 1f - t*t*(3-2*t)
            else -> 1f
        }
    }
}

data class V131Options(val enabled: Boolean = true, val style: V131Style = V131Style.FADE,
                       val strength: Int = 92, val inspect: Boolean = false) {
    init { require(strength in 0..100) }
    val token get() = "v131.1/${style.name}/$strength"
    companion object {
        fun parse(token:String): V131Options? {
            val parts=token.split('/')
            if (parts.size!=3 || parts[0]!="v131.1") return null
            val style=V131Style.values().find { it.name==parts[1] } ?: return null
            val level=parts[2].toIntOrNull()?.takeIf { it in 0..100 } ?: return null
            return V131Options(true,style,level).takeIf { it.token==token }
        }
    }
}

/** A candidate can be armed only before S. Elapsed queue time is diagnostic only.
 * The screen calls start on the main thread after rechecking the final projection. */
internal class LayerWindow {
    private var pending: (() -> Unit)? = null
    private var best = Int.MAX_VALUE
    private var closed = false
    @Synchronized fun start(valid:Boolean) {
        val action=pending
        close()
        if(valid) action?.invoke()
    }
    @Synchronized fun close() {
        closed=true
        pending=null
    }
    @Synchronized fun stage(elapsedNs:Long, valid:Boolean, priority:Int=4, adopt:()->Unit):Boolean {
        if (closed || priority !in 1..4 || priority>=best || !valid || elapsedNs<0) return false
        best=priority
        pending=adopt
        return true
    }
}

/** Only this process's last explicitly requested diagnostic can retain display bitmaps.
 * No image IDs, paths, user input or photo fingerprints are included in exports. */
object V131 {
    fun allowed(debug:Boolean, legacy:Boolean, realm:Boolean, reveal:Boolean) =
        debug && !legacy && realm && reveal
    val available get() = allowed(BuildConfig.DEBUG, BuildConfig.V101_QA || BuildConfig.R22 || BuildConfig.R262,
        BuildConfig.R14_REALM, BuildConfig.R161_REVEAL)
    internal val production get() = !BuildConfig.DEBUG && BuildConfig.R14_REALM && BuildConfig.R161_REVEAL
    internal val presentation get() = production || available
    private val normalOptions = V131Options()
    @Volatile var next = V131Options()
    private class Run(val key:String, val config:V131Options, val start:Long) {
        val facts = linkedMapOf<String,String>()
        val images = arrayOfNulls<Bitmap>(8)
        var boxes = emptyList<FishDetection>()
        var primary: FishDetection? = null
        var replay: RealmMaster? = null
        var cancelled=false
    }
    private var pending:Pair<String,Long>? = null
    @Volatile private var run:Run? = null
    @Synchronized fun clear() { run=null; pending=null }
    @Synchronized fun input(source:String) {
        if (!available) return
        run=null
        pending=source to SystemClock.uptimeMillis()
    }
    @Synchronized internal fun begin(key:String, photo:Bitmap, exif:Int?, source:String) {
        if (!presentation) return
        val event=pending?.takeIf { it.first==source }
        pending=null
        val r=Run(key,if (production) normalOptions else next,event?.second ?: SystemClock.uptimeMillis())
        run=r
        if (r.config.inspect) r.images[0]=photo
        note(key,"version" to r.config.token,"entry" to (event?.first ?: "retry"),
            "state" to if (r.config.enabled) "NOT_RUN" else "OFF",
            "upright" to "${photo.width}x${photo.height}", "EXIF" to exif,
            "entryUptimeMs" to (event?.second ?: "UNKNOWN"),
            "auxiliary" to "SKIPPED_SERIAL_RUNTIME")
    }
    @Synchronized internal fun options(key:String) = run?.takeIf { !it.cancelled && it.key==key }?.config
    internal fun enabled(key:String) = options(key)?.enabled==true
    @Synchronized internal fun boxes(key:String, all:List<FishDetection>, primary:FishDetection?) {
        val r=run?.takeIf { it.key==key && !it.cancelled } ?: return
        r.primary=primary
        r.boxes=all.toList()
        note(key,"boxes" to all.size,"confidence" to primary?.confidence)
    }
    @Synchronized internal fun primary(key:String)=run?.takeIf { it.key==key }?.primary
    internal fun prompts(key:String,w:Int,h:Int) = primary(key)?.let {
        runCatching { MagicTouchPromptMapper.map(it.box,it.confidence,w,h).points }.getOrNull()
    }.orEmpty()
    @Synchronized internal fun note(key:String,vararg entries:Pair<String,Any?>) {
        val r=run?.takeIf { it.key==key && !it.cancelled } ?: return
        if (production) return
        for ((k,v) in entries) if (v!=null) {
            if (k=="state") {
                // Keep the preceding stages after the terminal state replaces them.
                val time=SystemClock.uptimeMillis()-r.start
                r.facts.putIfAbsent("state.$v.firstMs",time.toString())
            }
            if (k=="firstReject") r.facts.putIfAbsent(k,v.toString().take(600))
            else r.facts[k]=v.toString().take(600)
        }
    }
    @Synchronized fun mark(key:String,label:String,at:Long=SystemClock.uptimeMillis()) {
        val r=run?.takeIf { it.key==key && !it.cancelled } ?: return
        if (production) return
        r.facts.putIfAbsent(label+"Ms",(at-r.start).toString())
    }
    @Synchronized internal fun cancel(key:String) {
        run?.takeIf { it.key==key }?.apply {
            cancelled=true
            facts["exit"]="CANCELLED"
            images.fill(null)
            replay=null
        }
    }
    @Synchronized internal fun layer(key:String, step:Int, image:Bitmap) {
        run?.takeIf { it.config.inspect && !it.cancelled && it.key==key }?.images?.set(step-1,image)
    }
    @Synchronized internal fun replay(master:RealmMaster) {
        run?.takeIf { it.config.inspect && !it.cancelled && it.key==master.spec.owner.attempt }?.replay=master
    }
    @Synchronized internal fun snapshot() = run?.let {
        Snapshot(it.images.copyOf(),it.boxes,it.primary,it.replay,it.facts.toMap())
    }
    internal class Snapshot(val images:Array<Bitmap?>,val boxes:List<FishDetection>,val primary:FishDetection?,
                            val master:RealmMaster?,val facts:Map<String,String>)
}
