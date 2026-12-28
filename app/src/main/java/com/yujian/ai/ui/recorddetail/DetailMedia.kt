package com.yujian.ai.ui.recorddetail

internal sealed interface DetailMedia {
    data object Master : DetailMedia
    data class Url(val value: String) : DetailMedia
    data object Preview : DetailMedia
    data object Missing : DetailMedia
}

internal fun detailMedia(
    back: Boolean,
    hasMaster: Boolean,
    bsideUrl: String?,
    resolvedSourceUrl: String?,
    hasLivePreview: Boolean,
    failed: Set<String> = emptySet(),
): DetailMedia = when {
    back && hasMaster -> DetailMedia.Master
    back && !bsideUrl.isNullOrBlank() && bsideUrl !in failed -> DetailMedia.Url(bsideUrl)
    !resolvedSourceUrl.isNullOrBlank() && resolvedSourceUrl !in failed -> DetailMedia.Url(resolvedSourceUrl)
    hasLivePreview -> DetailMedia.Preview
    else -> DetailMedia.Missing
}
