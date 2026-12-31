package com.yujian.ai.achievements

import org.json.JSONObject
import java.security.MessageDigest

internal fun ByteArray.digest() = MessageDigest.getInstance("SHA-256").digest(this)
    .joinToString("") { (it.toInt() and 255).toString(16).padStart(2, '0') }

data class BadgeFile(val path: String, val size: Int, val bytes: Int, val sha: String) {
    fun verify(data: ByteArray): Boolean = data.size == bytes && data.digest() == sha
}

data class Badge(
    val key: String, val code: String, val purpose: String, val slot: String?, val variant: String?,
    val species: String?, val wearable: Boolean, val card: Boolean, val fallback: Boolean,
    val files: List<BadgeFile>
)

class BadgeCatalog private constructor(val version: String, val badges: Map<String, Badge>) {
    companion object {
        const val RULES = "AC-V1.0-R2.2"
        const val ART = "R2.2"
        const val ROOT = "achievements/r22"
        private val path = Regex("mark(96|512)/[a-zA-Z0-9_-]+\\.png")
        private val sha = Regex("[a-f0-9]{64}")

        // APK index is produced by the pinned generator. Imports must additionally match
        // a trusted digest *before* parsing (including duplicate JSON member attacks).
        internal fun read(bytes: ByteArray, pinned: Set<String>): BadgeCatalog {
            require(bytes.size <= 512_000 && bytes.digest() in pinned)
            val json = JSONObject(String(bytes, Charsets.UTF_8))
            require(json.getString("art_version") == ART)
            val source = json.getJSONObject("assets")
            val slots = hashSetOf<String>()
            val paths = hashSetOf<String>()
            val all = source.keys().asSequence().associateWith { key ->
                val row = source.getJSONObject(key)
                fun optional(field: String) = if (row.isNull(field)) null else row.getString(field)
                require(key == row.getString("asset_key") && row.getString("art_version") == ART)
                val images = row.getJSONObject("files")
                val files = images.keys().asSequence().map { tier ->
                    val size = tier.toInt()
                    val file = images.getJSONObject(tier)
                    val name = file.getString("file")
                    require(path.matchEntire(name)?.groupValues?.get(1) == tier && paths.add(name))
                    require(file.getInt("width") == size && file.getInt("height") == size)
                    BadgeFile(name, size, file.getInt("bytes"), file.getString("sha256")).also {
                        require(it.bytes in 1..2_000_000 && sha.matches(it.sha))
                    }
                }.sortedBy { it.size }.toList()
                require(files.first().size == 96 && files.size == json.getJSONArray("sizes").length())
                Badge(key, row.getString("rule_code"), row.getString("purpose"), optional("slot_key"),
                    optional("variant_key"), optional("species_key"), row.getBoolean("wear_allowed"),
                    row.getBoolean("card_allowed"), row.getBoolean("fallback_only"), files).also {
                    if (it.wearable) slots.add(requireNotNull(it.slot))
                }
            }
            require(all.size == 90 && slots.size == 50 && all.values.count { it.wearable } == 69)
            return BadgeCatalog(ART, all)
        }
    }
}

enum class BadgeUse { JOURNAL, REWARD, WEAR, CARD }

data class BadgeRequest(
    val version: String, val code: String, val key: String, val slot: String?, val variant: String?,
    val use: BadgeUse, val pixels: Int, val claimed: Boolean,
    val unlocked: Set<String>, val sameCatchCodes: Set<String> = emptySet()
)

sealed interface Resolution {
    data class Missing(val reason: String) : Resolution
    data class Ready(val badge: Badge, val choices: List<BadgeFile>, val fallback: Boolean) : Resolution
}

class BadgeResolver(val catalog: BadgeCatalog) {
    fun resolve(q: BadgeRequest): Resolution {
        if (q.version != catalog.version || q.pixels !in 1..4096) return Resolution.Missing("unsupported")
        val b = catalog.badges[q.key] ?: return Resolution.Missing("unknown")
        if (q.code != b.code || q.slot != b.slot || q.variant != b.variant) return Resolution.Missing("identity")
        val pair = b.code == "B03+B04"
        if (pair && !q.sameCatchCodes.containsAll(listOf("B03", "B04"))) return Resolution.Missing("pair")
        if (!q.claimed && q.use != BadgeUse.JOURNAL) return Resolution.Missing("locked")
        if (b.code == "E05" && !b.fallback && b.variant !in q.unlocked) return Resolution.Missing("variant")
        if (q.use == BadgeUse.WEAR && !b.wearable) return Resolution.Missing("wear")
        if (q.use == BadgeUse.CARD && !b.card && !pair) return Resolution.Missing("card")
        val files = if (q.pixels > 96) b.files.asReversed() else b.files
        return Resolution.Ready(b, files, b.fallback || (q.pixels > 96 && files.first().size == 96))
    }
}
