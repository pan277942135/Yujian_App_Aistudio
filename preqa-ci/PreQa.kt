package com.yujian.ai.ui.recognition.v3

import android.app.AlertDialog
import android.content.Context
import android.graphics.Color
import android.graphics.drawable.GradientDrawable
import android.widget.ArrayAdapter
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.Spinner
import android.widget.TextView
import android.widget.Toast
import com.yujian.ai.recognition.ui.BuildConfig
import java.io.File

/** Local, anonymous diagnostics. Only installed into the one-off Debug checkout. */
object PreQa {
    private const val preset = "auto:B:center:6200"
    private const val prefs = "preqa_only"
    private val events = linkedMapOf<String,String>()
    private var ids = ""
    private var draws = 0
    private var lastT = -1f
    private var firstX = 0f
    private var firstY = 0f
    private var travel = 0f
    private var store: android.content.SharedPreferences? = null
    private fun target(c:Context) = c.getExternalFilesDir(null)?.resolve("v3_force_scene")
    private fun set(c:Context, s:String): Boolean = runCatching {
        val file = requireNotNull(target(c))
        val temp=File(file.parentFile,"preqa.tmp")
        temp.writeText(s)
        temp.renameTo(file) && file.readText().trim()==s
    }.getOrDefault(false)
    private fun get(c:Context) = runCatching { target(c)?.takeIf { it.isFile }?.readText()?.trim() }.getOrNull()

    @Synchronized fun start(context: Context, id:String) {
        ids=id
        store=context.getSharedPreferences(prefs,Context.MODE_PRIVATE)
        events.clear()
        draws=0
        lastT=-1f
        travel=0f
        events["本轮请求"]=get(context)?:"无配置"
        events["状态"]="已进入识别，等待绘制证据"
        save()
    }
    @Synchronized fun mark(id:String, key:String, v:String) {
        if (id==ids && events[key]!=v) events[key]=v
    }
    @Synchronized fun mesh(id:String,t:Float,x:Float,y:Float) {
        if (id!=ids || t==lastT) return
        if (draws==0) {firstX=x;firstY=y;events["网格首帧"] = t.toInt().toString()+" ms"}
        lastT=t
        draws++
        travel=maxOf(travel,kotlin.math.hypot(x-firstX,y-firstY))
    }
    private fun report(): String = events.entries.joinToString("\n") { it.key+"  "+it.value }+
        "\n网格绘制  "+draws+" 个不同时间点，最大偏移 "+travel.toInt()+" px"
    private fun save() { store?.edit()?.putString("latest",report())?.apply() }
    @Synchronized fun done(id:String, ms:Long) {
        if (id!=ids) return
        events["状态"]="结果交接 "+ms+" ms"
        save()
    }
    @Synchronized private fun summary(c:Context):String =
        if (events.isNotEmpty()) report() else c.getSharedPreferences(prefs,Context.MODE_PRIVATE)
            .getString("latest",null) ?: "暂无识别记录。请选择一张照片重新识别。"
    fun first(c:Context) {
        if (get(c)==null) {
            if (!set(c,preset)) Toast.makeText(c,"配置写入失败，请检查存储",Toast.LENGTH_LONG).show()
            show(c)
        }
    }
    fun show(c: Context) {
        val dp = c.resources.displayMetrics.density
        fun px(v:Int)=(v*dp).toInt()
        val panel=LinearLayout(c).apply {
            orientation=LinearLayout.VERTICAL
            setPadding(px(20),px(14),px(20),px(12))
            setBackgroundColor(Color.rgb(240,250,248))
        }
        fun label(s:String, strong:Boolean=false) {
            panel.addView(TextView(c).apply {
                text=s
                textSize=if (strong) 17f else 14f
                setTextColor(Color.rgb(9,71,74))
                if(strong)setTypeface(typeface,android.graphics.Typeface.BOLD)
                setPadding(0,px(10),0,px(5))
                setLineSpacing(px(3).toFloat(),1f)
            })
        }
        label("渔见 · 全效验收   /   bb61335",true)
        label("新选择只对下次识别生效。再次打开请到「我的 → 关于渔见」，或在应用内连续按两次音量加键。")
        label("上一次识别",true)
        label(summary(c))
        label("缺项表示未观测。网格绘制统计来自画布调用，实际观感以画面为准。")
        val raw=get(c)?.split(':').orEmpty()
        val groups=listOf(
            listOf("auto","r262_valley","r262_alpine","r262_reeds","r262_lotus","r262_moon"),
            listOf("A","B","C"),listOf("left","center","right"),listOf("6200","7000","7800","8600")
        )
        val options=listOf(
            listOf("自动选择","溪谷天光","雪峰蓝湖","芦湾落金","荷塘听雨","月照石潭"),
            listOf("A · 自然水下","B · 水晶边缘","C · 珍藏贴纸"),
            listOf("左岸大回弧","中央缓下潜","右侧跨水湾"),
            listOf("6.2 秒 · 正式","7.0 秒 · 对照","7.8 秒 · 对照","8.6 秒 · 对照")
        )
        val controls=groups.indices.map { i ->
            label(listOf("鱼境","材质","路线","演出时长")[i],true)
            Spinner(c).apply {
                adapter=ArrayAdapter(c,android.R.layout.simple_spinner_dropdown_item,options[i])
                setSelection(groups[i].indexOf(raw.getOrNull(i).orEmpty()).coerceAtLeast(0))
                background=GradientDrawable().apply { cornerRadius=px(12).toFloat();setColor(Color.WHITE) }
                setPadding(px(8),0,px(8),0)
                panel.addView(this,LinearLayout.LayoutParams(-1,px(48)))
            }
        }
        val flags=withFlags()
        label("已开 "+flags.count { it.second }+" / "+flags.size+" 项",true)
        label(flags.joinToString("  ") { it.first+if(it.second)" ✓" else " ×" })
        label("鱼体不完整、方向或时间不足时将保留安全静态画面。选择 B 或 C 不会取消保护。")
        val dialog=AlertDialog.Builder(c).setView(ScrollView(c).apply { addView(panel) })
            .setNeutralButton("原版参数",null).setNegativeButton("关闭",null).setPositiveButton("应用",null).create()
        dialog.show()
        dialog.getButton(AlertDialog.BUTTON_NEUTRAL).setOnClickListener {
            listOf(1,0,1,0).forEachIndexed { i,v -> controls[i].setSelection(v) }
            Toast.makeText(c,"已选择原版参数，点应用保存",Toast.LENGTH_SHORT).show()
        }
        dialog.getButton(AlertDialog.BUTTON_POSITIVE).setOnClickListener {
            val v=groups.indices.joinToString(":") { i -> groups[i][controls[i].selectedItemPosition] }
            if(set(c,v)) {
                Toast.makeText(c,"已保存，下次识别生效",Toast.LENGTH_SHORT).show()
                dialog.dismiss()
            } else Toast.makeText(c,"写入或回读失败",Toast.LENGTH_LONG).show()
        }
    }
    private fun withFlags()=listOf(
        "R14" to BuildConfig.R14_REALM,"R161" to BuildConfig.R161_REVEAL,
        "R22" to BuildConfig.R22,"观察" to BuildConfig.R22_OBSERVE,
        "补偿" to BuildConfig.R22_TEXTURE,"描边" to BuildConfig.R22_RIM,
        "闪光" to BuildConfig.R22_GLINT,"蒙板" to BuildConfig.R262,"五景" to BuildConfig.R262_SCENES)
}
