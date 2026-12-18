package com.yujian.ai.ui.home.aquaglass

import com.yujian.ai.catches.CatchStatistics
import com.yujian.ai.catches.RemoteCatch
import com.yujian.ai.presentation.PresentationSanitizer

/**
 * R3 FINAL FIX2 (P0-01): the home pager is a direct, lossless window over the user's real
 * catches. It must NOT be derived from [HomeAchievementSelector]: achievement curation
 * (heaviest / longest / per-species / latest) merges several records into one winner and drops
 * ordinary catches, which caused "3 real records, 2 cards, 2 dots" on device.
 *
 * Rules:
 *  - one card per unique non-blank [RemoteCatch.id];
 *  - newest catch time first; equal timestamps ordered by stable record id;
 *  - no filtering by species, weight, length, photo or achievement;
 *  - missing weight/length/date are omitted; a missing photo uses the image loading fallback;
 *  - the only cap is the pre-existing frozen album budget [ACHIEVEMENT_MAX_CARDS].
 */
internal data class HomeCardAudit(
    val statisticsTotal: Int,
    val sourceRecordCount: Int,
    val distinctRecordCount: Int,
    val homeCardCount: Int,
    val pagerPageCount: Int,
    val recordIds: List<String>,
    /** machine-readable exclusions, e.g. BLANK_ID=1, DUPLICATE_ID=2, CAPPED=3, UPSTREAM_PARTIAL=1 */
    val excludedReasons: Map<String, Int>,
) {
    fun toLogLine(): String = buildString {
        append("HOME_CARD_AUDIT")
        append(" statisticsTotal=").append(statisticsTotal)
        append(" sourceRecordCount=").append(sourceRecordCount)
        append(" distinctRecordCount=").append(distinctRecordCount)
        append(" homeCardCount=").append(homeCardCount)
        append(" pagerPageCount=").append(pagerPageCount)
        append(" recordHashes=").append(recordIds.joinToString(",", prefix = "[", postfix = "]") { homeAuditHash(it) })
        append(" excludedReasons=")
        if (excludedReasons.isEmpty()) {
            append("none")
        } else {
            append(excludedReasons.entries.joinToString(",") { "${it.key}=${it.value}" })
        }
    }
}

/** Stable within a run, short enough to compare a card with its detail target without logging IDs. */
internal fun homeAuditHash(value: String): String = java.security.MessageDigest.getInstance("SHA-256")
    .digest(value.toByteArray(Charsets.UTF_8))
    .take(6)
    .joinToString("") { "%02x".format(it) }

/** Emitted once for each changed record snapshot by the home screen's LaunchedEffect. */
internal fun homeCardFieldAudit(catches: List<RemoteCatch>, loggedIn: Boolean): String = buildString {
    append("HOME_FIELDS source=").append(if (loggedIn) "account_or_overlay" else "guest_or_overlay")
    catches.forEachIndexed { index, catch ->
        fun status(value: Float?): String = when {
            value == null -> "missing"
            !value.isFinite() -> "nonfinite"
            value <= 0f -> "nonpositive"
            else -> "valid"
        }
        append(" page=").append(index)
        append(" record=").append(homeAuditHash(catch.id))
        append(" image=").append(homeAuditHash(catch.imageUrl))
        append(" version=").append(homeAuditHash(catch.createdAt + "|" + catch.capturedAt + "|" + catch.weightKg + "|" + catch.lengthCm))
        append(" weight=").append(status(catch.weightKg))
        append(" length=").append(status(catch.lengthCm))
        append(" detail=").append(homeAuditHash(catch.id))
    }
}

internal data class HomeCardSequenceResult(
    val selection: HomeAchievementSelection,
    val audit: HomeCardAudit,
)

internal fun buildHomeCardSelection(
    catches: List<RemoteCatch>,
    coverage: AchievementCoverage,
    statistics: CatchStatistics = CatchStatistics(),
    limit: Int = ACHIEVEMENT_MAX_CARDS,
    timestampOf: (RemoteCatch) -> Long? = {
        PresentationSanitizer.resolveTimestamp(it.capturedAt, it.createdAt).millis
    },
): HomeCardSequenceResult {
    val excluded = LinkedHashMap<String, Int>()
    fun countExcluded(reason: String, n: Int = 1) {
        if (n > 0) excluded[reason] = (excluded[reason] ?: 0) + n
    }

    val sourceCount = catches.size

    // Blank ids cannot be pager keys / detail routes; count them instead of silently dropping.
    val identifiable = catches.filter { it.id.isNotBlank() }
    countExcluded("BLANK_ID", sourceCount - identifiable.size)

    // Distinct by record id, keeping the first occurrence (repository order is already newest-first
    // in production; the explicit sort below makes the contract independent of upstream order).
    val byId = LinkedHashMap<String, RemoteCatch>()
    var duplicates = 0
    identifiable.forEach { catch ->
        if (byId.containsKey(catch.id)) duplicates++ else byId[catch.id] = catch
    }
    countExcluded("DUPLICATE_ID", duplicates)

    val timestamps = byId.mapValues { (_, catch) -> timestampOf(catch) }
    val ordered = byId.values.sortedWith(
        compareByDescending<RemoteCatch> { timestamps[it.id] ?: Long.MIN_VALUE }
            .thenBy { it.id },
    )

    val capped = ordered.size > limit
    countExcluded("CAPPED", (ordered.size - limit).coerceAtLeast(0))
    if (coverage == AchievementCoverage.PARTIAL) countExcluded("UPSTREAM_PARTIAL")

    val page = ordered.take(limit.coerceAtLeast(0))
    val items = page.map { catch ->
        val species = PresentationSanitizer.sanitizeOptionalText(catch.speciesName)
            ?.takeIf { it.isNotBlank() }.orEmpty()
        val weight = catch.weightKg?.takeIf { it.isFinite() && it > 0f }?.toDouble()
        val length = catch.lengthCm?.takeIf { it.isFinite() && it > 0f }?.toDouble()
        HomeAchievementItem(
            recordId = catch.id,
            catch = catch,
            // The album is a record stream now, not an achievement podium. LATEST is the neutral
            // kind retained for legacy fields; no achievement title/badge is rendered.
            primaryKind = AchievementKind.LATEST,
            kinds = listOf(AchievementKind.LATEST),
            title = species,
            primaryMetric = weight,
            unit = if (weight != null) "kg" else null,
            secondaryLine = null,
            metadataLine = null,
            locationText = null,
            dateText = PresentationSanitizer.formatDayLabel(catch.capturedAt, catch.createdAt),
            timestampMillis = timestamps[catch.id],
        )
    }

    val selection = HomeAchievementSelection(
        items = items,
        coverage = coverage,
        historyBlocked = coverage != AchievementCoverage.FULL_VERIFIED,
        sampleSize = byId.size,
        cappedAtLimit = capped,
        reason = when (coverage) {
            AchievementCoverage.FULL_VERIFIED -> "DIRECT_RECORDS_FULL"
            AchievementCoverage.PARTIAL -> "DIRECT_RECORDS_PARTIAL"
            AchievementCoverage.UNKNOWN -> "DIRECT_RECORDS_LOADING"
        },
    )
    val audit = HomeCardAudit(
        statisticsTotal = statistics.totalCatches,
        sourceRecordCount = sourceCount,
        distinctRecordCount = byId.size,
        homeCardCount = items.size,
        pagerPageCount = items.size,
        recordIds = items.map { it.recordId },
        excludedReasons = excluded,
    )
    return HomeCardSequenceResult(selection = selection, audit = audit)
}
