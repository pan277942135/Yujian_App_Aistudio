package com.yujian.ai.ui.screens

import android.content.Context
import com.yujian.ai.knowledge.FishGuideItem
import com.yujian.ai.recognition.result.components.R
import java.text.Normalizer
import java.util.Locale

/** Picker identities are strings. Directory-only species never acquire a classifier index. */
object SpeciesR2 {
    const val MANUAL = "manual_unknown"
    const val UNKNOWN = "未定鱼种"
    private val umlaut = Regex("[üǚǜǖǘ]")
    private val ignored = Regex("""[\u0300-\u036f\s\p{Z}\uFEFF'’·-]""")

    fun norm(text: String): String = Normalizer.normalize(
        text.trim().lowercase(Locale.ROOT).replace(umlaut,"v"), Normalizer.Form.NFKD
    ).replace(ignored,"")

    private class Entry(id: String, name: String, val art: Int, aliases: List<String>, py: List<String>) {
        val fish = FishGuideItem(id = id, nameCn = name, aliases = aliases)
        val full = (listOf(name) + aliases + py).map(::norm)
        val keys = full + py.map { words -> words.split(" ").joinToString("") { it.take(1) } }
    }

    private val entries = listOf(
        Entry("bighead_carp", "鳙鱼", R.drawable.yj_sp2_bighead_carp,
            listOf("胖头鱼", "花鲢"), listOf("yong yu", "pang tou yu", "hua lian")),
        Entry("black_carp", "青鱼", R.drawable.yj_sp2_black_carp,
            listOf("螺蛳青"), listOf("qing yu", "luo si qing")),
        Entry("blunt_snout_bream", "鳊鱼", R.drawable.yj_sp2_blunt_snout_bream,
            listOf("武昌鱼", "团头鲂"), listOf("bian yu", "wu chang yu", "tuan tou fang")),
        Entry("chinese_catfish", "鲶鱼", R.drawable.yj_sp2_chinese_catfish,
            listOf("鲇鱼"), listOf("nian yu", "nian yu")),
        Entry("common_carp", "鲤鱼", R.drawable.yj_sp2_common_carp,
            listOf(), listOf("li yu")),
        Entry("crucian_carp", "鲫鱼", R.drawable.yj_sp2_crucian_carp,
            listOf("鲫瓜子"), listOf("ji yu", "ji gua zi")),
        Entry("grass_carp", "草鱼", R.drawable.yj_sp2_grass_carp,
            listOf("草鲩"), listOf("cao yu", "cao huan")),
        Entry("largemouth_bass", "加州鲈", R.drawable.yj_sp2_largemouth_bass,
            listOf("鲈鱼", "大口黑鲈"), listOf("jia zhou lu", "lu yu", "da kou hei lu")),
        Entry("mandarin_fish", "鳜鱼", R.drawable.yj_sp2_mandarin_fish,
            listOf("桂鱼"), listOf("gui yu", "gui yu")),
        Entry("sharpbelly", "白条", R.drawable.yj_sp2_sharpbelly,
            listOf("白条鱼"), listOf("bai tiao", "bai tiao yu")),
        Entry("silver_carp", "白鲢", R.drawable.yj_sp2_silver_carp,
            listOf("鲢鱼"), listOf("bai lian", "lian yu")),
        Entry("snakehead", "黑鱼", R.drawable.yj_sp2_snakehead,
            listOf("乌鳢"), listOf("hei yu", "wu li")),
        Entry("tilapia", "罗非鱼", R.drawable.yj_sp2_tilapia,
            listOf("非洲鲫鱼"), listOf("luo fei yu", "fei zhou ji yu")),
        Entry("topmouth_culter", "翘嘴鲌", R.drawable.yj_sp2_topmouth_culter,
            listOf("翘嘴"), listOf("qiao zui bo", "qiao zui")),
        Entry("yellow_catfish", "黄骨鱼", R.drawable.yj_sp2_yellow_catfish,
            listOf("黄颡鱼", "嘎鱼"), listOf("huang gu yu", "huang sang yu", "ga yu")),
        Entry("mud_carp", "鲮鱼", R.drawable.yj_sp2_mud_carp,
            listOf("土鲮", "鲮公"), listOf("ling yu", "tu ling", "ling gong")),
        Entry("chinese_hooksnout_carp", "马口鱼", R.drawable.yj_sp2_chinese_hooksnout_carp,
            listOf("马口"), listOf("ma kou yu", "ma kou")),
        Entry("yellowcheek", "鳡鱼", R.drawable.yj_sp2_yellowcheek,
            listOf("黄颊鱼", "水老虎"), listOf("gan yu", "huang jia yu", "shui lao hu")),
        Entry("yellowfin_culter", "黄尾鲴", R.drawable.yj_sp2_yellowfin_culter,
            listOf("黄尾", "黄片"), listOf("huang wei gu", "huang wei", "huang pian")),
        Entry("redfin_culter", "红眼鳟", R.drawable.yj_sp2_redfin_culter,
            listOf("赤眼鳟", "红眼鱼"), listOf("hong yan zun", "chi yan zun", "hong yan yu")),
    )
    private val byId = entries.associateBy { it.fish.id }
    val common = listOf("grass_carp", "crucian_carp", "mandarin_fish", "silver_carp", "largemouth_bass", "topmouth_culter", "snakehead", "yellow_catfish", "blunt_snout_bream", "sharpbelly", "black_carp", "tilapia").map { byId.getValue(it).fish }
    val all = listOf("silver_carp", "sharpbelly", "blunt_snout_bream", "grass_carp", "yellowcheek", "mandarin_fish", "snakehead", "redfin_culter", "yellow_catfish", "yellowfin_culter", "crucian_carp", "largemouth_bass", "common_carp", "mud_carp", "tilapia", "chinese_hooksnout_carp", "chinese_catfish", "topmouth_culter", "black_carp", "bighead_carp").map { byId.getValue(it).fish }

    fun standard(id: String) = byId[id]?.fish
    fun art(id: String) = byId[id]?.art
    fun exact(text: String): FishGuideItem? {
        val key = norm(text)
        return entries.firstOrNull { key in it.full }?.fish
    }

    fun matches(text: String): List<FishGuideItem> {
        val key = norm(text)
        if (key.isEmpty()) return emptyList()
        return all.mapNotNull { item ->
            val rank = byId.getValue(item.id).keys.minOf {
                when {
                    it == key -> 0
                    it.startsWith(key) -> 1
                    key in it -> 2
                    else -> 3
                }
            }
            if (rank == 3) null else item to rank
        }.sortedBy { it.second }.map { it.first }
    }

    fun count(text: String) = text.trim().let { it.codePointCount(0,it.length) }
    fun manual(text: String): FishGuideItem? {
        val name = text.trim()
        if (count(name) > 20 || name.any { it in "\n\r\u2028\u2029" }) return null
        return exact(name) ?: FishGuideItem(id = MANUAL, nameCn = name.ifBlank { UNKNOWN })
    }

    fun leaving(current: String, next: String, recent: String?): String? =
        if (next != current && current in byId) current else recent

    private fun preferences(context: Context) =
        context.applicationContext.getSharedPreferences("species_r2_history", Context.MODE_PRIVATE)

    fun previous(context: Context, owner: String, current: String): String? =
        preferences(context).getString(owner,null)?.split('|')?.firstOrNull { it != current && it in byId }

    /** Called only after the host acknowledges a save. Never persist custom text. */
    fun saved(context: Context, owner: String, id: String) {
        if (owner.isBlank() || id !in byId) return
        val ids = listOfNotNull(id,previous(context,owner,id))
        preferences(context).edit().putString(owner,ids.joinToString("|")).apply()
    }
}
