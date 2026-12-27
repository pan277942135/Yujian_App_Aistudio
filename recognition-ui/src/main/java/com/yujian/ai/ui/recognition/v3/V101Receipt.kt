package com.yujian.ai.ui.recognition.v3

import android.content.Context
import android.graphics.Bitmap
import android.os.SystemClock
import androidx.compose.runtime.*
import com.yujian.ai.recognition.ui.BuildConfig
import com.yujian.ai.ui.recognition.realm.RealmPairs
import java.util.UUID
import java.util.concurrent.Executors
import org.json.JSONObject

/** Raw attempt keys and bitmaps stay in process. Only typed diagnostic fields leave the renderer. */
object V101Receipt {
    data class Options(val scene: Int = 0, val material: String = "C", val route: String = "right",
                       val duration: Int = 6200, val off: Boolean = false) {
        val selected get() = listOf(RealmPairs.scenes[scene].first.id, if (off) "A" else material, route, duration).joinToString(":")
        val request get() = listOf(scene, material, route, duration, off).joinToString("/")
    }
    val scenes get() = RealmPairs.scenes.map { it.first.id }
    private val flags get() = mapOf(
        "R14_REALM" to BuildConfig.R14_REALM, "R161_REVEAL" to BuildConfig.R161_REVEAL,
        "R22" to BuildConfig.R22, "R22_OBSERVE" to BuildConfig.R22_OBSERVE,
        "R22_RIM" to BuildConfig.R22_RIM, "R22_TEXTURE" to BuildConfig.R22_TEXTURE,
        "R22_GLINT" to BuildConfig.R22_GLINT, "R262" to BuildConfig.R262,
        "R262_SCENES" to BuildConfig.R262_SCENES)
    private class Ticket(val config: Options, val id: String = UUID.randomUUID().toString().take(8)) {
        val started = SystemClock.uptimeMillis()
        val values = linkedMapOf("编号" to id, "时间" to System.currentTimeMillis().toString(),
            "版本" to BuildConfig.SOURCE_REVISION.take(10), "开关" to flags.filterValues { it }.keys.joinToString(),
            "请求" to config.selected, "增强" to if (config.off) "OFF" else "ON",
            "结果" to "进行中", "修补" to "NOT_RUN", "判向" to "NOT_RUN",
            "运动" to "NOT_RUN", "屏幕" to "UNOBSERVED", "可编辑" to "UNOBSERVED")
        var terminal = false
    }
    private val writer by lazy { Executors.newSingleThreadExecutor() }
    private var prefs: android.content.SharedPreferences? = null
    private val attempts = linkedMapOf<String,Ticket>()
    private var prior = emptyList<String>()
    var history by mutableStateOf(emptyList<String>())
        private set
    var config by mutableStateOf(Options())
        private set
    var verified by mutableStateOf(false)
        private set
    var overlay by mutableStateOf(false)
    var preview by mutableStateOf<List<Bitmap>>(emptyList())
        private set
    private var latest: String? = null
    fun load(ctx: Context, appSha: String) {
        if (!BuildConfig.V101_QA || verified) return
        val good = runCatching {
            val j = JSONObject(ctx.assets.open("v101/receipt.json").bufferedReader().use { it.readText() })
            val f = j.getJSONObject("flags")
            BuildConfig.DEBUG && BuildConfig.SOURCE_REVISION == appSha && j.getString("source") == appSha &&
                ctx.packageName == "com.yujian.ai.uiv2.v101qa" && j.getString("applicationId") == ctx.packageName &&
                j.getString("abi") in android.os.Build.SUPPORTED_ABIS && j.getBoolean("V101_QA") &&
                j.getInt("defaultMs") == 6200 && j.getString("variant") == "debug" &&
                f.length() == flags.size && flags.all { (k,v) -> v && f.getBoolean(k) }
        }.getOrDefault(false)
        if (!good) return
        val store = ctx.getSharedPreferences("v101_qa",Context.MODE_PRIVATE)
        val rows = store.getString("receipts",null)?.split("\n---\n").orEmpty()
        val saved = store.getString("options",null)
        synchronized(this) {
            if (verified) return
            prefs = store
            prior = rows.filter { it.isNotBlank() }.map { it.replace("结果=进行中","结果=中断") }
            history = prior
            if (saved != null) runCatching {
                val a = saved.split('/')
                val o = Options(a[0].toInt(),a[1],a[2],a[3].toInt(),a[4].toBooleanStrict())
                if (valid(o)) config = o
            }
            verified = true
        }
    }
    private fun valid(o: Options) = o.scene in scenes.indices && o.material in listOf("A","B","C") &&
        o.route in listOf("left","center","right") && o.duration in listOf(6200,7000,7800,8600)
    @Synchronized fun applyNext(o: Options) {
        require(verified && valid(o))
        config = o
        writer.execute { prefs?.edit()?.putString("options",o.request)?.apply() }
    }
    @Synchronized fun clear() {
        latest = null
        attempts.clear()
        prior = emptyList()
        preview = emptyList()
        publish()
    }
    private fun publish() {
        val rows = (attempts.values.toList().asReversed().map { t ->
            t.values.entries.joinToString("\n") { "${it.key}=${it.value}" }
        } + prior).take(10)
        history = rows
        writer.execute { prefs?.edit()?.putString("receipts",rows.joinToString("\n---\n"))?.apply() }
    }
    @Synchronized internal fun begin(key: String) {
        if (!verified || attempts.containsKey(key)) return
        latest?.let { complete(it,"替换") }
        preview = emptyList()
        latest = key
        val t = Ticket(config)
        attempts[key] = t
        while (attempts.size > 10) attempts.remove(attempts.keys.first())
        android.util.Log.i("YJ101","begin=${t.id} request=${t.config.selected} off=${t.config.off}")
        publish()
    }
    @Synchronized internal fun option(key: String) = attempts[key]?.config
    @Synchronized internal fun pictures(key: String, layers: List<Bitmap>) {
        if (key == latest && overlay && attempts[key]?.terminal == false) preview = layers
    }
    @Synchronized internal fun note(key: String, vararg facts: Pair<String,Any?>) {
        val t = attempts[key]?.takeUnless { it.terminal } ?: return
        facts.forEach { (k,v) -> if (v != null) t.values[k] = v.toString().take(800) }
    }
    @Synchronized internal fun complete(key: String, state: String) {
        val t = attempts[key]?.takeUnless { it.terminal } ?: return
        t.values["结果"] = state
        t.values["总耗时ms"] = (SystemClock.uptimeMillis()-t.started).toString()
        t.terminal = true
        android.util.Log.i("YJ101","end=${t.id} result=$state")
        publish()
    }
}
