package com.yujian.ai.ui.mycatches.filter

import androidx.annotation.DrawableRes
import com.yujian.ai.R
import com.yujian.ai.ui.mycatches.GrowthMark
import com.yujian.ai.ui.mycatches.GrowthMarkType
import com.yujian.ai.ui.mycatches.SpecialCatchMark
import java.util.Locale

/**
 * Verified canonical species_key (from `app/src/main/assets/class_map.json`) and normalized
 * display name mapping to R4 transparent WebP assets in `drawable-nodpi/`.
 * Unmapped species return `null` so the UI renders the neutral silhouette instead of substituting
 * an inaccurate fish photo (e.g., grass carp).
 */
object FilterAssets {

    private val canonicalIdToDrawable: Map<String, Int> = mapOf(
        "grass_carp" to R.drawable.mc4_grass_carp,
        "crucian_carp" to R.drawable.mc4_crucian_carp,
        "common_carp" to R.drawable.mc4_common_carp,
        "mandarin_fish" to R.drawable.mc4_mandarin,
        "largemouth_bass" to R.drawable.mc4_bass,
        "snakehead" to R.drawable.mc4_snakehead,
        "black_carp" to R.drawable.mc4_black_carp,
        "yellow_catfish" to R.drawable.mc4_yellow_catfish,
        "topmouth_culter" to R.drawable.mc4_culter,
    )

    // Fallback matching ONLY when server record lacks a canonical class_map speciesId.
    private val displayNameToDrawable: Map<String, Int> = mapOf(
        "草鱼" to R.drawable.mc4_grass_carp,
        "鲫鱼" to R.drawable.mc4_crucian_carp,
        "鲤鱼" to R.drawable.mc4_common_carp,
        "鳜鱼" to R.drawable.mc4_mandarin,
        "加州鲈" to R.drawable.mc4_bass,
        "鲈鱼" to R.drawable.mc4_bass,
        "黑鱼" to R.drawable.mc4_snakehead,
        "乌鳢" to R.drawable.mc4_snakehead,
        "青鱼" to R.drawable.mc4_black_carp,
        "黄骨鱼" to R.drawable.mc4_yellow_catfish,
        "黄颡鱼" to R.drawable.mc4_yellow_catfish,
        "翘嘴鲌" to R.drawable.mc4_culter,
        "翘嘴" to R.drawable.mc4_culter,
    )

    @DrawableRes
    fun speciesDrawableRes(speciesKey: String, speciesName: String): Int? {
        val normKey = speciesKey.trim().lowercase(Locale.ROOT)
        canonicalIdToDrawable[normKey]?.let { return it }
        val cleanName = speciesName.trim()
        return displayNameToDrawable[cleanName]
    }

    @DrawableRes
    fun markDrawableRes(mark: SpecialCatchMark): Int = when (mark) {
        SpecialCatchMark.FirstSpecies -> R.drawable.mc4_first
        SpecialCatchMark.Longest -> R.drawable.mc4_longest
        SpecialCatchMark.Heaviest -> R.drawable.mc4_heaviest
        SpecialCatchMark.Milestone -> R.drawable.mc4_milestone
    }

    /** Display-only label mapping for R4 (`首条` stays unchanged internally for search compat). */
    fun markDisplayLabel(mark: SpecialCatchMark): String = when (mark) {
        SpecialCatchMark.FirstSpecies -> "初获"
        SpecialCatchMark.Longest -> "最长"
        SpecialCatchMark.Heaviest -> "最重"
        SpecialCatchMark.Milestone -> "里程碑"
    }

    /** Maps `GrowthMark` text to R4 copy (`首条X` -> `初获X`) strictly at the UI layer. */
    fun toArchiveR4Badge(mark: GrowthMark): GrowthMark {
        if (mark.type != GrowthMarkType.FirstSpecies) return mark
        return if (mark.text.startsWith("首条")) {
            mark.copy(text = "初获" + mark.text.removePrefix("首条"))
        } else {
            mark
        }
    }
}
