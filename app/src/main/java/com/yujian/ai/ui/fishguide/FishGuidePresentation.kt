package com.yujian.ai.ui.fishguide

import com.yujian.ai.catches.RemoteCatch
import com.yujian.ai.knowledge.FishGuideItem
import com.yujian.ai.knowledge.FishKnowledgeDetail

data class FishGuidePresentationItem(
    val source: FishGuideItem,
    val imageUrl: String?,
    val imageStatus: String,
    val imageCacheIdentity: String?,
) {
    val id: String get() = source.id
    val name: String get() = source.nameCn
    val category: String get() = source.category
    val discovered: Boolean get() = source.discovered
    val catches: Int get() = source.catches
}

data class FishGuideKnowledgeCardPresentation(
    val type: String,
    val label: String,
    val title: String,
    val pageLabel: String,
    val imageUrl: String?,
    val imageStatus: String,
    val imageCacheIdentity: String?,
)

fun formatRecordCount(catches: Int): String? =
    if (catches > 0) "${catches}次记录" else null

fun List<FishGuideItem>.litCount(): Int = count { it.discovered || it.catches > 0 }

fun List<FishGuideItem>.progressFraction(): Float =
    if (isEmpty()) 0f else (litCount().toFloat() / size.toFloat()).coerceIn(0f, 1f)

fun selectionIndex(species: List<FishGuideItem>, selectedId: String?): Int {
    if (species.isEmpty()) return 0
    if (selectedId.isNullOrBlank()) return 0
    val idx = species.indexOfFirst { it.id == selectedId }
    return if (idx >= 0) idx else 0
}

fun savedRecordsForSpecies(
    species: FishGuideItem,
    savedCatches: List<RemoteCatch>,
): List<RemoteCatch> {
    val candidateNames = buildSet {
        add(species.nameCn.trim().lowercase())
        species.aliases.forEach { add(it.trim().lowercase()) }
    }
    return savedCatches.filter { catch ->
        catch.speciesId.equals(species.id, ignoreCase = true) ||
            catch.speciesName.trim().lowercase() in candidateNames
    }
}

fun List<FishGuideItem>.toFishGuidePresentation(
    resolveAssetUrl: (String?) -> String?,
): List<FishGuidePresentationItem> = map { item ->
    val rawCandidate = item.coverHeroImage?.takeIf { it.isNotBlank() }
        ?: item.coverImage?.takeIf { it.isNotBlank() }
        ?: item.catalogImage?.takeIf { it.isNotBlank() }
    val resolvedUrl = resolveAssetUrl(rawCandidate)
    val status = when {
        resolvedUrl != null -> "ACTIVE"
        !rawCandidate.isNullOrBlank() -> "URL_UNRESOLVED"
        else -> item.coverHeroStatus.ifBlank { "MISSING" }
    }
    val cacheKey = listOfNotNull(
        item.id,
        item.coverHeroVersionId?.toString(),
        resolvedUrl,
    ).joinToString(":")
    FishGuidePresentationItem(
        source = item,
        imageUrl = resolvedUrl,
        imageStatus = status,
        imageCacheIdentity = cacheKey,
    )
}

private val DefaultCardRoles = listOf(
    Triple("overview", "概览", "鱼种名片"),
    Triple("features", "特征", "外观辨识"),
    Triple("habitat", "习性", "生境分布"),
    Triple("tackle", "装备", "钓具建议"),
    Triple("strategy", "技巧", "实战策略"),
)

fun FishKnowledgeDetail.toKnowledgeCardPresentations(
    resolveAssetUrl: (String?) -> String?,
): List<FishGuideKnowledgeCardPresentation> {
    if (cards.isNotEmpty()) {
        return cards.sortedBy { it.sortOrder }.mapIndexed { idx, card ->
            val resolved = resolveAssetUrl(card.imageUrl.takeIf { it.isNotBlank() })
            val status = when {
                resolved != null -> "ACTIVE"
                card.status.isNotBlank() -> card.status
                else -> "MISSING"
            }
            FishGuideKnowledgeCardPresentation(
                type = card.cardType.ifBlank { "card_$idx" },
                label = card.content.tag.ifBlank { DefaultCardRoles.getOrNull(idx)?.second ?: "知识卡" },
                title = card.title.ifBlank { species.nameCn },
                pageLabel = "${idx + 1} / ${cards.size} · ${card.title.ifBlank { species.nameCn }}",
                imageUrl = resolved,
                imageStatus = status,
                imageCacheIdentity = "${species.id}:${card.id}:${card.versionId ?: card.version ?: resolved.orEmpty()}",
            )
        }
    }

    return DefaultCardRoles.mapIndexed { idx, (roleKey, label, title) ->
        val asset = knowledgeAssets[roleKey]
        val resolved = resolveAssetUrl(asset?.imageUrl?.takeIf { it.isNotBlank() })
        val status = when {
            resolved != null -> "ACTIVE"
            asset?.status?.isNotBlank() == true -> asset.status.orEmpty()
            else -> "MISSING"
        }
        FishGuideKnowledgeCardPresentation(
            type = roleKey,
            label = label,
            title = title,
            pageLabel = "${idx + 1} / ${DefaultCardRoles.size} · $title",
            imageUrl = resolved,
            imageStatus = status,
            imageCacheIdentity = "${species.id}:$roleKey:${asset?.versionId ?: asset?.version ?: resolved.orEmpty()}",
        )
    }
}
