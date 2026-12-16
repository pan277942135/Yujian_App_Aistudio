package com.example.waterworld.transition

import kotlin.random.Random

/**
 * Frozen 15-species classifier catalog for Tab 3 Orb-dissolve -> Chinese glyph formation.
 */
internal object DemoSpeciesCatalog {

    data class DemoSpecies(
        val classIndex: Int,
        val speciesKey: String,
        val displayNameZh: String,
    )

    val SPECIES: List<DemoSpecies> = listOf(
        DemoSpecies(0, "bighead_carp", "鳙鱼"),
        DemoSpecies(1, "black_carp", "青鱼"),
        DemoSpecies(2, "blunt_snout_bream", "鳊鱼 / 武昌鱼"),
        DemoSpecies(3, "chinese_catfish", "鲶鱼"),
        DemoSpecies(4, "common_carp", "鲤鱼"),
        DemoSpecies(5, "crucian_carp", "鲫鱼"),
        DemoSpecies(6, "grass_carp", "草鱼"),
        DemoSpecies(7, "largemouth_bass", "加州鲈"),
        DemoSpecies(8, "mandarin_fish", "鳜鱼"),
        DemoSpecies(9, "sharpbelly", "白条"),
        DemoSpecies(10, "silver_carp", "白鲢"),
        DemoSpecies(11, "snakehead", "黑鱼"),
        DemoSpecies(12, "tilapia", "罗非鱼"),
        DemoSpecies(13, "topmouth_culter", "翘嘴鲌"),
        DemoSpecies(14, "yellow_catfish", "黄骨鱼"),
    )

    fun byIndex(classIndex: Int): DemoSpecies {
        require(classIndex in SPECIES.indices) { "Invalid species classIndex: $classIndex" }
        return SPECIES[classIndex]
    }

    fun selectNextSpecies(
        previousClassIndex: Int? = null,
        seed: Long,
    ): DemoSpecies = selectNextSpecies(previousClassIndex = previousClassIndex, random = Random(seed))

    fun selectNextSpecies(
        previousClassIndex: Int? = null,
        random: Random = Random.Default,
    ): DemoSpecies {
        val candidates = if (previousClassIndex != null && previousClassIndex in SPECIES.indices) {
            SPECIES.filter { it.classIndex != previousClassIndex }
        } else {
            SPECIES
        }
        return candidates[random.nextInt(candidates.size)]
    }
}
