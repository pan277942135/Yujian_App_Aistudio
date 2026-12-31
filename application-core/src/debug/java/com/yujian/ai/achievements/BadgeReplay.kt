package com.yujian.ai.achievements

import org.json.JSONObject

data class VerifiedSave(
    val owner: BadgeOwner, val clientRecordId: String, val catchId: String,
    val confirmed: Boolean, val generation: String,
)

data class BadgeReplay(
    val group: String, val primary: String?, val card: String?, val summary: List<String>,
    val badges: List<Badge>,
)

/** Debug only. The caller supplies the verified read-back, never a pending draft or local overlay. */
class BadgePreview(private val catalog: BadgeCatalog) {
    fun replay(
        session: BadgeSession, expected: VerifiedSave, actual: VerifiedSave, response: String,
    ): BadgeReplay? = runCatching {
        require(expected == actual && actual.confirmed && actual.owner == session.owner)
        require(actual.clientRecordId.isNotBlank() && actual.catchId.isNotBlank() && actual.generation.isNotBlank())
        val msg = JSONObject(response)
        require(msg.getString("rules") == BadgeCatalog.RULES && msg.getString("epoch") == actual.owner.epoch)
        require(msg.getString("generation") == actual.generation && msg.getString("mode") == "LIVE")
        require(msg.getString("state") == "READY" && msg.getString("catch_id") == actual.catchId)
        val group = msg.getString("group_id")
        require(group.isNotBlank())
        val events = msg.getJSONArray("events")
        val ids = mutableSetOf<String>()
        val badges = List(events.length()) { i ->
            val e = events.getJSONObject(i)
            require(e.getString("group_id") == group && e.getString("catch_id") == actual.catchId)
            require(e.getString("state") == "ACTIVE" && e.getLong("revision") > 0)
            require(ids.add(e.getString("event_id")) && "" !in ids)
            val b = catalog.badges.getValue(e.getString("asset_key"))
            require(!b.fallback && b.code == e.getString("code") && b.code != "B03+B04")
            require(b.slot == e.optional("slot") && b.variant == e.optional("variant"))
            require(b.species == null || b.species == e.getString("scope") || b.code == "E05")
            b
        }
        val pair = badges.any { it.code == "B03" } && badges.any { it.code == "B04" }
        fun valid(code: String, card: Boolean) = if (code == "B03+B04") pair else
            badges.any { it.code == code && (if (card) it.card else code !in silent) }
        val primary = msg.optional("primary")
        val card = msg.optional("card")
        require(primary == null || valid(primary, false))
        require(card == null || valid(card, true))
        val brief = msg.optJSONArray("summary")
        val summary = List(brief?.length() ?: 0) { brief!!.getString(it) }
        require(summary.size <= 2 && summary.distinct().size == summary.size)
        require(summary.all { id -> id != primary && badges.any { it.code == id } })
        val seq = msg.getLong("commit_seq")
        require(seq > 0 && msg.getLong("computed_seq") >= seq)
        val old = session.read(actual.owner) ?: BadgeState(0, emptySet(), emptySet(), null, null)
        require(group !in old.groups && session.accept(actual.owner, old.copy(revision = seq, groups = old.groups + group)))
        BadgeReplay(group, primary, card, summary, badges)
    }.getOrNull()

    private fun JSONObject.optional(key: String) = if (isNull(key)) null else getString(key)

    companion object {
        private val silent = setOf("B07", "B08", "T18", "T20", "T21", "C03", "C05", "D05", "E03")
    }
}
