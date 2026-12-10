package com.yujian.ai.ui.recognition.diagnostics

import com.yujian.ai.ui.identify.DisplayRect
import com.yujian.ai.ui.identify.RecognitionImageTransform

/**
 * Field-level decomposition of one geometry fingerprint.
 *
 * `WaterLightGeometryVersion.of(...)` folds eleven numbers into a single Long, so two different
 * hashes cannot tell a real layout change from two components writing their own fingerprints into
 * one shared counter. Keeping the raw fields next to the hash makes both cases auditable, and
 * [changedFields] names exactly what moved.
 *
 * Field values are quantized with the same constants as the fingerprint itself
 * (half-pixel for layout, 1/1024 for ratios) so a sub-quantum jitter never reads as a change.
 */
data class PhotoGeometryFingerprint(
    val version: Long,
    val namespace: String,
    val sourceWidthPx: Int,
    val sourceHeightPx: Int,
    val viewportWidthPx: Int,
    val viewportHeightPx: Int,
    val scaleMilli: Int,
    val translationXPx: Int,
    val translationYPx: Int,
    val drawnWidthPx: Int,
    val drawnHeightPx: Int,
    val contentLeftPx: Int,
    val contentTopPx: Int,
    val contentRightPx: Int,
    val contentBottomPx: Int,
) {
    fun toPayload(): Map<String, Any?> = mapOf(
        "version" to version,
        "namespace" to namespace,
        "source" to listOf(sourceWidthPx, sourceHeightPx),
        "viewport" to listOf(viewportWidthPx, viewportHeightPx),
        "scaleMilli" to scaleMilli,
        "translation" to listOf(translationXPx, translationYPx),
        "drawn" to listOf(drawnWidthPx, drawnHeightPx),
        "contentRect" to listOf(contentLeftPx, contentTopPx, contentRightPx, contentBottomPx),
    )

    companion object {
        private const val PX_QUANTIZATION = 2f
        private const val RATIO_SCALE = 1_000f

        /** Processing host: the transform authored by `planRecognitionPhotoFlow` + its painter. */
        fun ofProcessing(version: Long, transform: RecognitionImageTransform): PhotoGeometryFingerprint =
            build(PROCESSING_NAMESPACE, version, transform)

        /** Result host: the Hero transform resolved by `RecognitionRevealGeometryResolver`. */
        fun ofResult(version: Long, transform: RecognitionImageTransform): PhotoGeometryFingerprint =
            build(RESULT_NAMESPACE, version, transform)

        const val PROCESSING_NAMESPACE = "PROCESSING_PHOTO"
        const val RESULT_NAMESPACE = "RESULT_HERO"

        private fun build(
            namespace: String,
            version: Long,
            transform: RecognitionImageTransform,
        ): PhotoGeometryFingerprint {
            val rect: DisplayRect = transform.photoContentRect
            return PhotoGeometryFingerprint(
                version = version,
                namespace = namespace,
                sourceWidthPx = transform.sourceWidthPx,
                sourceHeightPx = transform.sourceHeightPx,
                viewportWidthPx = q(transform.viewportWidthPx),
                viewportHeightPx = q(transform.viewportHeightPx),
                scaleMilli = if (transform.scale.isFinite()) (transform.scale * RATIO_SCALE).toInt() else 0,
                translationXPx = q(transform.translationX),
                translationYPx = q(transform.translationY),
                drawnWidthPx = q(transform.drawnWidth),
                drawnHeightPx = q(transform.drawnHeight),
                contentLeftPx = q(rect.left),
                contentTopPx = q(rect.top),
                contentRightPx = q(rect.right),
                contentBottomPx = q(rect.bottom),
            )
        }

        private fun q(value: Float): Int =
            if (value.isFinite()) (value * PX_QUANTIZATION).toInt() else 0

        /** Ordered, machine-readable list of the fields that actually moved. */
        fun changedFields(
            previous: PhotoGeometryFingerprint,
            next: PhotoGeometryFingerprint,
        ): List<String> = buildList {
            if (previous.sourceWidthPx != next.sourceWidthPx ||
                previous.sourceHeightPx != next.sourceHeightPx
            ) add("SOURCE_SIZE")
            if (previous.viewportWidthPx != next.viewportWidthPx ||
                previous.viewportHeightPx != next.viewportHeightPx
            ) add("VIEWPORT_SIZE")
            if (previous.scaleMilli != next.scaleMilli) add("SCALE")
            if (previous.translationXPx != next.translationXPx) add("TRANSLATION_X")
            if (previous.translationYPx != next.translationYPx) add("TRANSLATION_Y")
            if (previous.drawnWidthPx != next.drawnWidthPx) add("DRAWN_WIDTH")
            if (previous.drawnHeightPx != next.drawnHeightPx) add("DRAWN_HEIGHT")
            if (previous.contentLeftPx != next.contentLeftPx) add("CONTENT_LEFT")
            if (previous.contentTopPx != next.contentTopPx) add("CONTENT_TOP")
            if (previous.contentRightPx != next.contentRightPx) add("CONTENT_RIGHT")
            if (previous.contentBottomPx != next.contentBottomPx) add("CONTENT_BOTTOM")
        }
    }
}
