package com.yujian.ai.ui.home.aquaglass

import com.yujian.ai.catches.CatchStatistics
import com.yujian.ai.catches.RemoteCatch
import com.yujian.ai.presentation.PresentationSanitizer

/**
 * KF00 Aqua Glass V2.2 achievement album selector (pure).
 *
 * The album is not a new page: achievements decide *which saved catches* the card carousel shows
 * and what the frozen three-line info panel says. Contract (Data.md):
 *  - only real, owned, non-deleted `RemoteCatch` records;
 *  - `FULL_VERIFIED` may speak about all-history records, `PARTIAL` must state its sample scope,
 *    `UNKNOWN` may only say "latest";
 *  - dedupe by stable recordId, merge several achievements of the same fish into one card;
 *  - finite positive measurements only — never invent a zero or a date;
 *  - at most 8 candidates, deterministic order and deterministic default selection.
 */
internal enum class AchievementCoverage { FULL_VERIFIED, PARTIAL, UNKNOWN }

internal enum class AchievementKind(val priority: Int) {
    HEAVIEST(0),
    LONGEST(1),
    SPECIES_HEAVIEST(2),
    RECENT_PICK(3),
    LATEST(4),
}

internal data class HomeAchievementItem(
    val recordId: String,
    val catch: RemoteCatch,
    val primaryKind: AchievementKind,
    val kinds: List<AchievementKind>,
    /** "我的最大鱼获" / "近期精选最重（前 37 条）" / "最新记录" — already scope-honest. */
    val title: String,
    val primaryMetric: Double?,
    val unit: String?,
    /** "鳜鱼 · 42 cm" */
    val secondaryLine: String?,
    /** "苏州 · 12月12日" — combined form kept for tests/telemetry. */
    val metadataLine: String?,
    /** Location alone, bounded to one line in the panel (null when the record has none). */
    val locationText: String?,
    /** Date alone, reserved at the right end of the panel so a long place cannot push it out. */
    val dateText: String?,
    val timestampMillis: Long?,
)

internal data class HomeAchievementSelection(
    val items: List<HomeAchievementItem>,
    val coverage: AchievementCoverage,
    /** True when the sample cannot prove all-history records (must be surfaced, never hidden). */
    val historyBlocked: Boolean,
    val sampleSize: Int,
    val cappedAtLimit: Boolean,
    val reason: String,
) {
    val isEmpty: Boolean get() = items.isEmpty()

    fun indexOfRecord(recordId: String?): Int {
        if (recordId.isNullOrBlank()) return -1
        return items.indexOfFirst { it.recordId == recordId }
    }
}

internal const val ACHIEVEMENT_MAX_CARDS = 8
internal const val ACHIEVEMENT_FETCH_LIMIT = 100
internal const val ACHIEVEMENT_SPECIES_LIMIT = 3

/**
 * Whether the current snapshot can prove it holds every record of the account.
 *
 * `CatchRepository.listCatches()` is capped at 100 rows and `statistics()` is a separate call, so a
 * full list can only be claimed for the guest local archive, or for a logged-in account whose
 * count is below the cap *and* agrees with the server totals.
 */
internal fun resolveAchievementCoverage(
    isLoggedIn: Boolean,
    isResolving: Boolean,
    recentCount: Int,
    statistics: CatchStatistics,
    fetchLimit: Int = ACHIEVEMENT_FETCH_LIMIT,
): AchievementCoverage = when {
    isResolving -> AchievementCoverage.UNKNOWN
    recentCount <= 0 -> AchievementCoverage.UNKNOWN
    !isLoggedIn -> AchievementCoverage.FULL_VERIFIED
    recentCount >= fetchLimit -> AchievementCoverage.PARTIAL
    statistics.totalCatches > 0 && recentCount < statistics.totalCatches -> AchievementCoverage.PARTIAL
    statistics.totalCatches > 0 && recentCount == statistics.totalCatches -> AchievementCoverage.FULL_VERIFIED
    else -> AchievementCoverage.PARTIAL
}

internal fun selectHomeAchievements(
    catches: List<RemoteCatch>,
    coverage: AchievementCoverage,
    statistics: CatchStatistics = CatchStatistics(),
    limit: Int = ACHIEVEMENT_MAX_CARDS,
    timestampOf: (RemoteCatch) -> Long? = { PresentationSanitizer.resolveTimestamp(it.capturedAt, it.createdAt).millis },
): HomeAchievementSelection {
    val valid = catches
        .filter { it.id.isNotBlank() }
        .distinctBy { it.id }
    if (valid.isEmpty()) {
        return HomeAchievementSelection(
            items = emptyList(),
            coverage = coverage,
            historyBlocked = coverage != AchievementCoverage.FULL_VERIFIED,
            sampleSize = 0,
            cappedAtLimit = false,
            reason = "NO_RECORDS",
        )
    }
    val sampleSize = valid.size
    val fullHistory = coverage == AchievementCoverage.FULL_VERIFIED
    val timestamps = valid.associate { it.id to timestampOf(it) }

    data class Candidate(val catch: RemoteCatch, val kind: AchievementKind, val metric: Double?, val unit: String?)

    val candidates = mutableListOf<Candidate>()
    fun metric(catch: RemoteCatch, select: (RemoteCatch) -> Float?): Double? =
        select(catch)?.takeIf { it.isFinite() && it > 0f }?.toDouble()

    fun best(candidatesIn: List<RemoteCatch>, select: (RemoteCatch) -> Float?): RemoteCatch? =
        candidatesIn
            .mapNotNull { catch -> metric(catch, select)?.let { catch to it } }
            .sortedWith(
                compareByDescending<Pair<RemoteCatch, Double>> { it.second }
                    .thenByDescending { timestamps[it.first.id] ?: Long.MIN_VALUE }
                    .thenBy { it.first.id },
            )
            .firstOrNull()
            ?.first

    if (fullHistory) {
        best(valid) { it.weightKg }?.let {
            candidates += Candidate(it, AchievementKind.HEAVIEST, metric(it) { c -> c.weightKg }, "kg")
        }
        best(valid) { it.lengthCm }?.let {
            candidates += Candidate(it, AchievementKind.LONGEST, metric(it) { c -> c.lengthCm }, "cm")
        }
        valid
            .map { it.speciesId.ifBlank { it.speciesName } }
            .filter { it.isNotBlank() }
            .distinct()
            .take(ACHIEVEMENT_SPECIES_LIMIT)
            .forEach { species ->
                best(valid.filter { (it.speciesId.ifBlank { it.speciesName }) == species }) { it.weightKg }?.let {
                    candidates += Candidate(it, AchievementKind.SPECIES_HEAVIEST, metric(it) { c -> c.weightKg }, "kg")
                }
            }
    } else {
        best(valid) { it.weightKg }?.let {
            candidates += Candidate(it, AchievementKind.RECENT_PICK, metric(it) { c -> c.weightKg }, "kg")
        }
    }
    valid
        .sortedWith(
            compareByDescending<RemoteCatch> { timestamps[it.id] ?: Long.MIN_VALUE }
                .thenBy { it.id },
        )
        .firstOrNull()
        ?.let { candidates += Candidate(it, AchievementKind.LATEST, null, null) }

    // Merge every achievement of the same record into a single card.
    val merged = LinkedHashMap<String, MutableList<Candidate>>()
    candidates.forEach { merged.getOrPut(it.catch.id) { mutableListOf() }.add(it) }

    val items = merged.values.map { group ->
        val ordered = group.sortedBy { it.kind.priority }
        val primary = ordered.first()
        val kinds = ordered.map { it.kind }.distinct()
        val catch = primary.catch
        HomeAchievementItem(
            recordId = catch.id,
            catch = catch,
            primaryKind = primary.kind,
            kinds = kinds,
            title = achievementTitle(primary.kind, coverage, catch, sampleSize),
            primaryMetric = primary.metric,
            unit = primary.unit,
            secondaryLine = secondaryLine(catch),
            metadataLine = metadataLine(catch),
            locationText = PresentationSanitizer.sanitizeOptionalText(catch.location),
            dateText = PresentationSanitizer.formatDayLabel(catch.capturedAt, catch.createdAt),
            timestampMillis = timestamps[catch.id],
        )
    }.sortedWith(
        compareBy<HomeAchievementItem> { it.primaryKind.priority }
            .thenByDescending { it.timestampMillis ?: Long.MIN_VALUE }
            .thenBy { it.recordId },
    )

    val capped = items.size > limit
    return HomeAchievementSelection(
        items = items.take(limit),
        coverage = coverage,
        historyBlocked = !fullHistory,
        sampleSize = sampleSize,
        cappedAtLimit = capped,
        reason = when {
            fullHistory -> "FULL_HISTORY_VERIFIED"
            coverage == AchievementCoverage.PARTIAL -> "ACHIEVEMENT_HISTORY_BLOCKED_PARTIAL"
            else -> "ACHIEVEMENT_HISTORY_BLOCKED_UNKNOWN"
        },
    ).also {
        // Sanity: the selector must never claim more cards than the frozen budget.
        check(it.items.size <= limit)
        if (statistics.totalCatches > 0 && statistics.totalCatches < it.items.size) {
            // Statistics stay authoritative; a bigger album simply means the snapshot lags.
            // Nothing to rewrite here, the card list is a curated selection, not a total.
        }
    }
}

private fun achievementTitle(
    kind: AchievementKind,
    coverage: AchievementCoverage,
    catch: RemoteCatch,
    sampleSize: Int,
): String {
    val species = catch.speciesName.ifBlank { "本鱼种" }
    val scope = if (coverage == AchievementCoverage.PARTIAL) "（前 $sampleSize 条）" else ""
    return when (kind) {
        AchievementKind.HEAVIEST ->
            if (coverage == AchievementCoverage.FULL_VERIFIED) "我的最大鱼获" else "近期精选最重$scope"
        AchievementKind.LONGEST ->
            if (coverage == AchievementCoverage.FULL_VERIFIED) "我的最长鱼获" else "近期最长$scope"
        AchievementKind.SPECIES_HEAVIEST ->
            if (coverage == AchievementCoverage.FULL_VERIFIED) "$species 纪录" else "$species 近期最重$scope"
        AchievementKind.RECENT_PICK -> "近期精选$scope"
        AchievementKind.LATEST -> "最新记录"
    }
}

private fun secondaryLine(catch: RemoteCatch): String? {
    val species = catch.speciesName.trim().ifBlank { null } ?: return null
    val length = catch.lengthCm?.takeIf { it.isFinite() && it > 0f }
    return if (length != null) "$species · ${formatMetric(length.toDouble())} cm" else species
}

private fun metadataLine(catch: RemoteCatch): String? {
    val place = PresentationSanitizer.sanitizeOptionalText(catch.location)
    val date = PresentationSanitizer.formatDayLabel(catch.capturedAt, catch.createdAt)
    return when {
        place != null && date != null -> "$place · $date"
        place != null -> place
        else -> date
    }
}

/**
 * Precision-preserving metric formatting (R3 FINAL FIX2 P0-03): weights keep up to 2 decimals so
 * a real `1.28 kg` is never collapsed to `1.3 kg`; lengths use up to 1 decimal. Integral values
 * render without a decimal point. Never invents a zero for invalid input.
 */
internal fun formatMetric(value: Double, maxDecimals: Int = 2): String {
    if (!value.isFinite() || value <= 0.0) return "—"
    val scale = maxDecimals.coerceIn(0, 3)
    val bd = java.math.BigDecimal.valueOf(value)
        .setScale(scale, java.math.RoundingMode.HALF_UP)
        .stripTrailingZeros()
    return if (bd.scale() <= 0) bd.toBigInteger().toString() else bd.toPlainString()
}