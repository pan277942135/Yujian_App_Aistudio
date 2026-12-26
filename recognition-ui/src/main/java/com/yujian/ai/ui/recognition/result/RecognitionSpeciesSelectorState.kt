package com.yujian.ai.ui.recognition.result

import android.content.Context
import com.yujian.ai.knowledge.FishGuideItem
import org.json.JSONArray
import java.text.Normalizer
import java.util.Locale

enum class SpeciesSelectorEntryContext { EDIT_CONFIRMED, MEDIUM_OTHER, LOW_MANUAL }

/** Distinct section roles for the species selector list (each real speciesId appears at most once). */
enum class SpeciesSelectorSectionKind {
    PINNED_SELECTED,
    RECENT,
    COMMON,
    GROUPED_INITIAL,
}

data class SpeciesSelectorSection(
    val kind: SpeciesSelectorSectionKind,
    val title: String,
    val items: List<FishGuideItem>,
)

/**
 * Search, relevance sorting, and strict speciesId-deduplicated section ordering
 * backed by real Fish Knowledge catalog fields.
 */
object RecognitionSpeciesSearch {
    val defaultCommonIds: List<String> = listOf(
        "grass_carp",
        "crucian_carp",
        "common_carp",
        "bighead_carp",
        "silver_carp",
        "largemouth_bass",
    )

    private val localPinyin = mapOf(
        "grass_carp" to "cao yu",
        "crucian_carp" to "ji yu",
        "common_carp" to "li yu",
        "bighead_carp" to "yong yu",
        "silver_carp" to "bai lian",
        "largemouth_bass" to "jia zhou lu",
        "snakehead" to "hei yu",
        "yellow_catfish" to "huang gu yu",
        "black_carp" to "qing yu",
    )

    fun pinyin(item: FishGuideItem): String = item.pinyin?.takeIf(String::isNotBlank)
        ?: localPinyin[item.id].orEmpty()

    fun initials(item: FishGuideItem): String = item.pinyinInitials?.takeIf(String::isNotBlank)
        ?: pinyin(item).split(Regex("\\s+")).mapNotNull { it.firstOrNull()?.toString() }
            .joinToString("")

    fun initial(item: FishGuideItem): String = pinyin(item).trim().firstOrNull()
        ?.uppercaseChar()?.toString() ?: "#"

    fun normalize(value: String): String = Normalizer.normalize(value.lowercase(Locale.ROOT), Normalizer.Form.NFD)
        .replace(Regex("\\p{M}+"), "")
        .filter(Char::isLetterOrDigit)

    /** Strict dedupe by real `speciesId` (never by Chinese name). */
    fun dedupeById(species: List<FishGuideItem>): List<FishGuideItem> {
        val seen = LinkedHashSet<String>()
        return species.filter { item -> item.id.isNotBlank() && seen.add(item.id) }
    }

    /**
     * Relevance-ordered, speciesId-deduplicated search across Chinese name, aliases,
     * full pinyin, and pinyin initials (whitespace, case, and tone insensitive).
     */
    fun search(species: List<FishGuideItem>, query: String): List<FishGuideItem> {
        val needle = normalize(query)
        if (needle.isBlank()) return emptyList()
        return dedupeById(species)
            .mapNotNull { item ->
                val rank = matchRank(item, needle)
                if (rank < 0) null else rank to item
            }
            .sortedWith(
                compareBy<Pair<Int, FishGuideItem>>(
                    { it.first },
                    { pinyin(it.second) },
                    { it.second.nameCn },
                    { it.second.id },
                ),
            )
            .map { it.second }
    }

    private fun matchRank(item: FishGuideItem, needle: String): Int {
        val cn = normalize(item.nameCn)
        val aliases = item.aliases.map(::normalize).filter(String::isNotEmpty)
        val fullPinyin = normalize(pinyin(item))
        val init = normalize(initials(item))
        return when {
            cn == needle -> 0
            aliases.any { it == needle } -> 1
            cn.startsWith(needle) -> 2
            fullPinyin == needle || init == needle -> 3
            aliases.any { it.startsWith(needle) } -> 4
            fullPinyin.startsWith(needle) || init.startsWith(needle) -> 5
            cn.contains(needle) -> 6
            aliases.any { it.contains(needle) } -> 7
            fullPinyin.contains(needle) || init.contains(needle) -> 8
            else -> -1
        }
    }

    /**
     * Builds the default catalog sections where every real `speciesId` appears at most ONCE:
     * 1. Currently selected/recognized species pinned with "已选择"
     * 2. Recent real selections in usage order
     * 3. Common species using existing directory/config order
     * 4. Remaining catalog grouped by pinyin initial
     */
    fun buildDefaultSections(
        species: List<FishGuideItem>,
        selectedSpeciesId: String,
        recentIds: List<String>,
        commonIds: List<String> = defaultCommonIds,
        recentLimit: Int = 3,
        commonLimit: Int = 6,
    ): List<SpeciesSelectorSection> {
        val unique = dedupeById(species)
        val byId = unique.associateBy { it.id }
        val placed = HashSet<String>()
        val sections = mutableListOf<SpeciesSelectorSection>()

        val pinned = selectedSpeciesId.takeIf(String::isNotBlank)?.let(byId::get)
        if (pinned != null && placed.add(pinned.id)) {
            sections += SpeciesSelectorSection(
                kind = SpeciesSelectorSectionKind.PINNED_SELECTED,
                title = "已选择",
                items = listOf(pinned),
            )
        }

        val recent = recentIds.asSequence()
            .distinct()
            .filter { it !in placed }
            .mapNotNull(byId::get)
            .take(recentLimit.coerceAtLeast(0))
            .toList()
        if (recent.isNotEmpty()) {
            recent.forEach { placed.add(it.id) }
            sections += SpeciesSelectorSection(
                kind = SpeciesSelectorSectionKind.RECENT,
                title = "最近选择",
                items = recent,
            )
        }

        val common = commonIds.asSequence()
            .distinct()
            .filter { it !in placed }
            .mapNotNull(byId::get)
            .take(commonLimit.coerceAtLeast(0))
            .toList()
        if (common.isNotEmpty()) {
            common.forEach { placed.add(it.id) }
            sections += SpeciesSelectorSection(
                kind = SpeciesSelectorSectionKind.COMMON,
                title = "常见鱼种",
                items = common,
            )
        }

        val remaining = unique.filter { it.id !in placed }
            .sortedWith(compareBy<FishGuideItem>({ initial(it) }, { pinyin(it) }, { it.nameCn }, { it.id }))
            .groupBy(::initial)
        remaining.forEach { (init, items) ->
            if (items.isNotEmpty()) {
                sections += SpeciesSelectorSection(
                    kind = SpeciesSelectorSectionKind.GROUPED_INITIAL,
                    title = init,
                    items = items,
                )
            }
        }
        return sections
    }
}

fun updateSpeciesRecents(current: List<String>, committedId: String, limit: Int = 3): List<String> {
    if (committedId.isBlank() || limit <= 0) return current.distinct().take(limit.coerceAtLeast(0))
    return (listOf(committedId) + current).distinct().take(limit)
}

class SpeciesSelectorRecentStore(context: Context) {
    private val owner = com.yujian.ai.session.UserSessionManager(context.applicationContext).state().let {
        if (it.isLogin) "account:${it.userId}" else "guest:${it.guestId}"
    }
    private val preferences = context.applicationContext.getSharedPreferences(PREFERENCES, Context.MODE_PRIVATE)
    private val historyKey = "$KEY_RECENT:$owner"

    fun read(): List<String> = runCatching {
        val stored = JSONArray(preferences.getString(historyKey, "[]"))
        (0 until stored.length()).mapNotNull { stored.optString(it).takeIf(String::isNotBlank) }.distinct().take(3)
    }.getOrDefault(emptyList())

    fun commit(speciesId: String): List<String> {
        val updated = updateSpeciesRecents(read(), speciesId)
        val json = JSONArray().apply { updated.forEach(::put) }.toString()
        preferences.edit().putString(historyKey, json).apply()
        return updated
    }

    companion object {
        private const val PREFERENCES = "recognition_result_species_selector_v1"
        private const val KEY_RECENT = "recent_species_ids"
    }
}
