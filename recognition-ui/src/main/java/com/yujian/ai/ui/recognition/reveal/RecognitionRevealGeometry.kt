package com.yujian.ai.ui.recognition.reveal

import android.graphics.Path
import com.yujian.ai.ui.identify.DisplayPoint
import com.yujian.ai.ui.identify.NormalizedSourceRect
import com.yujian.ai.ui.identify.RecognitionContentScaleMode
import com.yujian.ai.ui.identify.RecognitionImageTransform
import com.yujian.ai.ui.identify.calculateRecognitionImageTransform
import com.yujian.ai.ui.identify.calculateRecognitionImageTransformForSourceRect
import com.yujian.ai.ui.waterlight.core.RecognitionFishPathSnapshot
import com.yujian.ai.ui.waterlight.core.WaterLightPathGeometry
import com.yujian.ai.ui.waterlight.core.WaterLightPathPoint
import kotlin.math.abs

private fun RecognitionRevealWindowRect.localTo(origin: DisplayPoint) = copy(
    left = left - origin.x,
    top = top - origin.y,
    right = right - origin.x,
    bottom = bottom - origin.y,
)

private fun RecognitionRevealCubicPath.localTo(origin: DisplayPoint) = copy(
    start = start.copy(x = start.x - origin.x, y = start.y - origin.y),
    control1 = control1.copy(x = control1.x - origin.x, y = control1.y - origin.y),
    control2 = control2.copy(x = control2.x - origin.x, y = control2.y - origin.y),
    end = end.copy(x = end.x - origin.x, y = end.y - origin.y),
)

data class RecognitionRevealSourceMatrix(
    val scale: Float,
    val translationX: Float,
    val translationY: Float,
) {
    fun map(sourceX: Float, sourceY: Float): DisplayPoint =
        DisplayPoint(translationX + sourceX * scale, translationY + sourceY * scale)
}

data class RecognitionRevealHeroSnapshot(
    val boundsInWindow: RecognitionRevealWindowRect,
    /** Crop selected by FishPhotoCropPlanner; null means the full-source FIT fallback. */
    val cropRect: NormalizedSourceRect?,
    val renderReady: Boolean,
)

data class RecognitionRevealCubicPath(
    val start: DisplayPoint,
    val control1: DisplayPoint,
    val control2: DisplayPoint,
    val end: DisplayPoint,
) {
    fun toPath(): Path = Path().apply {
        moveTo(start.x, start.y)
        cubicTo(control1.x, control1.y, control2.x, control2.y, end.x, end.y)
    }
}

data class RecognitionRevealPhotoGeometry(
    val rootWindowOrigin: DisplayPoint,
    val sourceWidth: Int,
    val sourceHeight: Int,
    val processingStartMatrix: RecognitionRevealSourceMatrix,
    val heroEndMatrix: RecognitionRevealSourceMatrix,
    val processingPhotoClip: RecognitionRevealWindowRect,
    val processingPhotoCornerRadiusPx: Float,
    val heroPhotoClip: RecognitionRevealWindowRect,
    val heroSourceTransform: RecognitionImageTransform,
) {
    fun photoMatrix(progress: Float): RecognitionRevealSourceMatrix {
        val p = progress.coerceIn(0f, 1f)
        return RecognitionRevealSourceMatrix(
            scale = lerp(processingStartMatrix.scale, heroEndMatrix.scale, p),
            translationX = lerp(processingStartMatrix.translationX, heroEndMatrix.translationX, p),
            translationY = lerp(processingStartMatrix.translationY, heroEndMatrix.translationY, p),
        )
    }

    fun photoClip(progress: Float): RecognitionRevealWindowRect =
        lerp(processingPhotoClip.localTo(rootWindowOrigin), heroPhotoClip.localTo(rootWindowOrigin), progress)

    private fun lerp(a: Float, b: Float, progress: Float): Float {
        val p = progress.coerceIn(0f, 1f)
        return a + (b - a) * p
    }

    private fun lerp(
        a: RecognitionRevealWindowRect,
        b: RecognitionRevealWindowRect,
        progress: Float,
    ) = RecognitionRevealWindowRect(
        left = lerp(a.left, b.left, progress),
        top = lerp(a.top, b.top, progress),
        right = lerp(a.right, b.right, progress),
        bottom = lerp(a.bottom, b.bottom, progress),
    )
}

data class RecognitionRevealGeometry(
    val rootWindowOrigin: DisplayPoint,
    val sourceWidth: Int,
    val sourceHeight: Int,
    val processingStartMatrix: RecognitionRevealSourceMatrix,
    val heroEndMatrix: RecognitionRevealSourceMatrix,
    val processingPhotoClip: RecognitionRevealWindowRect,
    val heroPhotoClip: RecognitionRevealWindowRect,
    val sourceContourPath: Path,
    val goldTransferPath: RecognitionRevealCubicPath,
    val titleBounds: RecognitionRevealWindowRect,
    val heroSourceTransform: RecognitionImageTransform,
    val orbReturnPath: RecognitionRevealCubicPath? = null,
    val orbToGlyphPath: RecognitionRevealCubicPath? = null,
    val glyphResiduePath: RecognitionRevealCubicPath? = null,
    val maskVersion: Long = 0L,
    /** Projected from the original Processing PathLedger snapshot into Result-root coordinates. */
    val returnPathSegments: List<RecognitionRevealCubicPath> = emptyList(),
    val returnPathId: String? = null,
    /** Original Processing route version; independent from the current Result projection version. */
    val returnPathGeometryVersion: Long? = null,
) {
    val processingPhotoClipLocal: RecognitionRevealWindowRect
        get() = processingPhotoClip.localTo(rootWindowOrigin)
    val heroPhotoClipLocal: RecognitionRevealWindowRect
        get() = heroPhotoClip.localTo(rootWindowOrigin)
    val titleBoundsLocal: RecognitionRevealWindowRect
        get() = titleBounds.localTo(rootWindowOrigin)
    val goldTransferPathLocal: RecognitionRevealCubicPath
        get() = goldTransferPath.localTo(rootWindowOrigin)
    val orbReturnPathLocal: RecognitionRevealCubicPath?
        get() = orbReturnPath?.localTo(rootWindowOrigin)
    val orbToGlyphPathLocal: RecognitionRevealCubicPath?
        get() = orbToGlyphPath?.localTo(rootWindowOrigin)
    val glyphResiduePathLocal: RecognitionRevealCubicPath?
        get() = glyphResiduePath?.localTo(rootWindowOrigin)
    /** One continuous measured path made from the three original Processing RETURN segments. */
    val fullReturnPathLocal: Path?
        get() = returnPathSegments.takeIf { it.size == 3 }?.let { segments ->
            Path().apply {
                val first = segments.first()
                moveTo(first.start.x, first.start.y)
                segments.forEach { segment ->
                    cubicTo(
                        segment.control1.x, segment.control1.y,
                        segment.control2.x, segment.control2.y,
                        segment.end.x, segment.end.y,
                    )
                }
            }
        }

    fun photoMatrix(progress: Float): RecognitionRevealSourceMatrix {
        val p = progress.coerceIn(0f, 1f)
        return RecognitionRevealSourceMatrix(
            scale = lerp(processingStartMatrix.scale, heroEndMatrix.scale, p),
            translationX = lerp(processingStartMatrix.translationX, heroEndMatrix.translationX, p),
            translationY = lerp(processingStartMatrix.translationY, heroEndMatrix.translationY, p),
        )
    }

    fun photoClip(progress: Float): RecognitionRevealWindowRect =
        lerp(processingPhotoClip.localTo(rootWindowOrigin), heroPhotoClip.localTo(rootWindowOrigin), progress)

    private fun lerp(a: Float, b: Float, progress: Float): Float {
        val p = progress.coerceIn(0f, 1f)
        return a + (b - a) * p
    }

    private fun lerp(
        a: RecognitionRevealWindowRect,
        b: RecognitionRevealWindowRect,
        progress: Float,
    ) = RecognitionRevealWindowRect(
        left = lerp(a.left, b.left, progress),
        top = lerp(a.top, b.top, progress),
        right = lerp(a.right, b.right, progress),
        bottom = lerp(a.bottom, b.bottom, progress),
    )
}

data class RecognitionReturnPathProjection(
    val pathId: String,
    val fishPathId: String,
    val maskSha256: String,
    val maskVersion: Long,
    val geometryVersion: Long,
    val pStarNormalizedSource: WaterLightPathPoint,
    val segments: List<RecognitionRevealCubicPath>,
)

/** Keeps the source PathLedger identity while translating its measured Processing viewport to Result root. */
object RecognitionRevealReturnPathProjector {
    fun project(
        handoff: RecognitionRevealHandoff,
        snapshot: RecognitionFishPathSnapshot,
        resultRootBoundsInWindow: RecognitionRevealWindowRect,
    ): RecognitionReturnPathProjection? {
        val processingViewport = handoff.processingPhotoViewportBounds ?: return null
        val transform = handoff.processingPhotoTransform ?: return null
        val anchor = handoff.subjectAnchorNormalizedSource ?: return null
        if (!snapshot.isValid() || handoff.eligibility != RecognitionRevealEligibility.FULL_REVEAL ||
            snapshot.sessionId != handoff.key.recognitionSessionId ||
            snapshot.attemptId != handoff.key.recognitionAttemptId ||
            snapshot.imageId != handoff.imageId || snapshot.photoSha256 != handoff.photoSourceIdentity.substringAfter("sha256=") ||
            snapshot.photoContentVersion != handoff.photoContentVersion ||
            snapshot.maskSha256 != handoff.maskSha256 || snapshot.maskVersion != handoff.maskVersion ||
            snapshot.geometryVersion <= 0L || snapshot.geometryVersion != handoff.contactPointGeometryVersion ||
            snapshot.pStarNormalizedSource != WaterLightPathPoint(anchor.x, anchor.y) ||
            handoff.processingPhotoTransform.sourceWidthPx != handoff.normalizedSourceWidth ||
            handoff.processingPhotoTransform.sourceHeightPx != handoff.normalizedSourceHeight ||
            !processingViewport.isValid() || !resultRootBoundsInWindow.isValid() ||
            transform.viewportWidthPx <= 0f || transform.viewportHeightPx <= 0f
        ) return null
        val dx = processingViewport.left - resultRootBoundsInWindow.left
        val dy = processingViewport.top - resultRootBoundsInWindow.top
        fun WaterLightPathPoint.project() = DisplayPoint(x + dx, y + dy)
        val projected = snapshot.returnPathSegments.map { segment ->
            RecognitionRevealCubicPath(
                start = segment.start.project(),
                control1 = segment.control1.project(),
                control2 = segment.control2.project(),
                end = segment.end.project(),
            )
        }
        if (projected.size != 3 || projected.zipWithNext().any { (a, b) -> a.end != b.start }) return null
        return RecognitionReturnPathProjection(
            pathId = snapshot.returnPathId,
            fishPathId = snapshot.fishPathId,
            maskSha256 = snapshot.maskSha256,
            maskVersion = snapshot.maskVersion,
            geometryVersion = snapshot.geometryVersion,
            pStarNormalizedSource = snapshot.pStarNormalizedSource,
            segments = projected,
        )
    }

    fun projectOrbOnly(
        handoff: RecognitionRevealHandoff,
        snapshot: com.yujian.ai.ui.waterlight.core.RecognitionOrbOnlyReturnPathSnapshot,
        resultRootBoundsInWindow: RecognitionRevealWindowRect,
    ): RecognitionRevealCubicPath? {
        val processingViewport = handoff.processingPhotoViewportBounds ?: return null
        if (!snapshot.isValid() || handoff.eligibility != RecognitionRevealEligibility.TITLE_FADE_ONLY ||
            handoff.revealDecision != RecognitionRevealDecisionState.ORB_ONLY_READY ||
            handoff.fishPathSnapshot != null || snapshot.sessionId != handoff.key.recognitionSessionId ||
            snapshot.attemptId != handoff.key.recognitionAttemptId || snapshot.imageId != handoff.imageId ||
            snapshot.photoSha256 != handoff.photoSourceIdentity.substringAfter("sha256=") ||
            snapshot.photoContentVersion != handoff.photoContentVersion ||
            !processingViewport.isValid() || !resultRootBoundsInWindow.isValid()
        ) return null
        val dx = processingViewport.left - resultRootBoundsInWindow.left
        val dy = processingViewport.top - resultRootBoundsInWindow.top
        fun WaterLightPathPoint.project() = DisplayPoint(x + dx, y + dy)
        val route = snapshot.segment
        return RecognitionRevealCubicPath(
            start = route.start.project(),
            control1 = route.control1.project(),
            control2 = route.control2.project(),
            end = route.end.project(),
        )
    }
}

/** Result of resolving the live Result layout into source-space reveal geometry. */
data class RecognitionRevealGeometryResolution(
    val geometry: RecognitionRevealGeometry?,
    val failureReason: String?,
)

data class RecognitionRevealPhotoGeometryResolution(
    val geometry: RecognitionRevealPhotoGeometry?,
    val failureReason: String?,
    val failureDetails: String? = null,
)

object RecognitionRevealGeometryResolver {
    /** The direct form has a measured photo and title, even when it has no legacy return path. */
    fun resolveDirectHero(
        width: Int,
        height: Int,
        hero: RecognitionRevealHeroSnapshot?,
        title: RecognitionRevealWindowRect?,
        root: RecognitionRevealWindowRect?,
    ): RecognitionImageTransform? {
        if (width <= 0 || height <= 0 || root == null || !root.isValid() ||
            hero == null || !hero.renderReady || title == null) return null
        fun visible(rect: RecognitionRevealWindowRect) = rect.isValid() &&
            minOf(root.right, rect.right) > maxOf(root.left, rect.left) &&
            minOf(root.bottom, rect.bottom) > maxOf(root.top, rect.top)
        if (!visible(title) || !visible(hero.boundsInWindow)) return null
        if (hero.cropRect != null && !isValidSourceBox(hero.cropRect)) return null
        return heroTransform(hero, width, height).takeIf {
            it.scale.isFinite() && it.scale > 0f && it.translationX.isFinite() && it.translationY.isFinite()
        }
    }

    private fun heroTransform(hero: RecognitionRevealHeroSnapshot, width: Int, height: Int) =
        hero.cropRect?.let { crop ->
            calculateRecognitionImageTransformForSourceRect(
                containerWidth = hero.boundsInWindow.width,
                containerHeight = hero.boundsInWindow.height,
                imageWidth = width,
                imageHeight = height,
                sourceRect = crop,
            )
        } ?: calculateRecognitionImageTransform(
            containerWidth = hero.boundsInWindow.width,
            containerHeight = hero.boundsInWindow.height,
            imageWidth = width,
            imageHeight = height,
            contentScaleMode = RecognitionContentScaleMode.FIT,
        )

    /**
     * Processing-host fallback used while Result Hero/title geometry is still measuring. It pins
     * both endpoints to the real Processing viewport, allowing Stage10 RETURN to finish without
     * waiting for Result layout or a GlyphPath. The later Hero geometry may take over independently.
     */
    fun resolveProcessingOnly(
        handoff: RecognitionRevealHandoff,
        rootBoundsInWindow: RecognitionRevealWindowRect,
    ): RecognitionRevealPhotoGeometry? {
        val processingBounds = handoff.processingPhotoViewportBounds ?: return null
        val processingTransform = handoff.processingPhotoTransform ?: return null
        if (!rootBoundsInWindow.isValid() || !processingBounds.isValid() || handoff.imageId.isBlank() ||
            handoff.normalizedSourceWidth <= 0 || handoff.normalizedSourceHeight <= 0 ||
            processingTransform.sourceWidthPx != handoff.normalizedSourceWidth ||
            processingTransform.sourceHeightPx != handoff.normalizedSourceHeight ||
            processingTransform.viewportWidthPx <= 0f || processingTransform.viewportHeightPx <= 0f
        ) return null
        val matrix = sourceMatrix(processingTransform, processingBounds, rootBoundsInWindow)
        val clip = handoff.processingPhotoClipBoundsInWindow
            ?.takeIf(RecognitionRevealWindowRect::isValid) ?: processingBounds
        return RecognitionRevealPhotoGeometry(
            rootWindowOrigin = DisplayPoint(rootBoundsInWindow.left, rootBoundsInWindow.top),
            sourceWidth = handoff.normalizedSourceWidth,
            sourceHeight = handoff.normalizedSourceHeight,
            processingStartMatrix = matrix,
            heroEndMatrix = matrix,
            processingPhotoClip = clip,
            processingPhotoCornerRadiusPx = handoff.processingPhotoCornerRadiusPx
                .takeIf { it.isFinite() && it >= 0f } ?: 0f,
            heroPhotoClip = processingBounds,
            heroSourceTransform = processingTransform,
        )
    }

    fun resolvePhoto(
        handoff: RecognitionRevealHandoff,
        hero: RecognitionRevealHeroSnapshot,
        rootBoundsInWindow: RecognitionRevealWindowRect,
    ): RecognitionRevealPhotoGeometry? = resolvePhotoDetailed(handoff, hero, rootBoundsInWindow).geometry

    fun resolvePhotoDetailed(
        handoff: RecognitionRevealHandoff,
        hero: RecognitionRevealHeroSnapshot,
        rootBoundsInWindow: RecognitionRevealWindowRect,
    ): RecognitionRevealPhotoGeometryResolution {
        val processingBounds = handoff.processingPhotoViewportBounds
            ?: return photoRejected("PROCESSING_BOUNDS_INVALID", "Processing viewport is missing")
        val processingTransform = handoff.processingPhotoTransform
            ?: return photoRejected("PROCESSING_BOUNDS_INVALID", "Processing image transform is missing")
        if (handoff.imageId.isBlank()) return photoRejected("SOURCE_DIMENSION_MISMATCH", "Image identity is blank")
        if (handoff.normalizedSourceWidth <= 0 || handoff.normalizedSourceHeight <= 0) {
            return photoRejected("SOURCE_DIMENSION_MISMATCH", "Source dimensions are ${handoff.normalizedSourceWidth}x${handoff.normalizedSourceHeight}")
        }
        if (!processingBounds.isValid()) return photoRejected("PROCESSING_BOUNDS_INVALID", "Processing bounds are invalid")
        if (!hero.boundsInWindow.isValid()) return photoRejected("HERO_BOUNDS_INVALID", "Hero bounds are invalid")
        if (!rootBoundsInWindow.isValid()) return photoRejected("ROOT_BOUNDS_INVALID", "Result root bounds are invalid")
        if (processingTransform.sourceWidthPx != handoff.normalizedSourceWidth ||
            processingTransform.sourceHeightPx != handoff.normalizedSourceHeight
        ) return photoRejected(
            "SOURCE_DIMENSION_MISMATCH",
            "Handoff=${handoff.normalizedSourceWidth}x${handoff.normalizedSourceHeight} " +
                "Processing=${processingTransform.sourceWidthPx}x${processingTransform.sourceHeightPx}",
        )
        if (hero.cropRect != null && !isValidSourceBox(hero.cropRect)) {
            return photoRejected("CROP_OUT_OF_RANGE", "Normalized crop is ${hero.cropRect}")
        }
        val heroTransform = try {
            heroTransform(hero, handoff.normalizedSourceWidth, handoff.normalizedSourceHeight)
        } catch (error: Throwable) {
            return photoRejected(
                "IMAGE_TRANSFORM_FAILED",
                "${error::class.java.simpleName}: ${error.message.orEmpty()}",
            )
        }
        if (!heroTransform.scale.isFinite() || heroTransform.scale <= 0f ||
            !heroTransform.translationX.isFinite() || !heroTransform.translationY.isFinite() ||
            heroTransform.viewportWidthPx <= 0f || heroTransform.viewportHeightPx <= 0f
        ) return photoRejected("IMAGE_TRANSFORM_FAILED", "Resolved Hero transform is invalid: $heroTransform")
        val geometry = RecognitionRevealPhotoGeometry(
            rootWindowOrigin = DisplayPoint(rootBoundsInWindow.left, rootBoundsInWindow.top),
            sourceWidth = handoff.normalizedSourceWidth,
            sourceHeight = handoff.normalizedSourceHeight,
            processingStartMatrix = sourceMatrix(processingTransform, processingBounds, rootBoundsInWindow),
            heroEndMatrix = sourceMatrix(heroTransform, hero.boundsInWindow, rootBoundsInWindow),
            processingPhotoClip = handoff.processingPhotoClipBoundsInWindow
                ?.takeIf(RecognitionRevealWindowRect::isValid)
                ?: processingBounds,
            processingPhotoCornerRadiusPx = handoff.processingPhotoCornerRadiusPx
                .takeIf { it.isFinite() && it >= 0f } ?: 0f,
            heroPhotoClip = hero.boundsInWindow,
            heroSourceTransform = heroTransform,
        )
        return RecognitionRevealPhotoGeometryResolution(geometry, failureReason = null)
    }

    private fun photoRejected(reason: String, details: String) =
        RecognitionRevealPhotoGeometryResolution(null, reason, details)

    fun resolve(
        handoff: RecognitionRevealHandoff,
        hero: RecognitionRevealHeroSnapshot,
        titleBoundsInWindow: RecognitionRevealWindowRect,
        rootBoundsInWindow: RecognitionRevealWindowRect,
    ): RecognitionRevealGeometry? = resolveDetailed(
        handoff = handoff,
        hero = hero,
        titleBoundsInWindow = titleBoundsInWindow,
        rootBoundsInWindow = rootBoundsInWindow,
    ).geometry

    fun resolveDetailed(
        handoff: RecognitionRevealHandoff,
        hero: RecognitionRevealHeroSnapshot,
        titleBoundsInWindow: RecognitionRevealWindowRect,
        rootBoundsInWindow: RecognitionRevealWindowRect,
    ): RecognitionRevealGeometryResolution {
        val photoResolution = resolvePhotoDetailed(handoff, hero, rootBoundsInWindow)
        val photoGeometry = photoResolution.geometry
            ?: return rejected(requireNotNull(photoResolution.failureReason))
        if (handoff.eligibility == RecognitionRevealEligibility.TITLE_FADE_ONLY) {
            return resolveDegradedOrbToGlyph(handoff, photoGeometry, titleBoundsInWindow, rootBoundsInWindow)
        }
        val subjectBox = handoff.subjectRoiInSource ?: return rejected("SUBJECT_BOX_MISSING")
        val anchor = handoff.subjectAnchorNormalizedSource ?: return rejected("SUBJECT_ANCHOR_MISSING")
        val contour = handoff.subjectMaskOrContour
        if (handoff.key.recognitionSessionId.isBlank() || handoff.imageId.isBlank()) return rejected("IDENTITY_INVALID")
        if (handoff.eligibility != RecognitionRevealEligibility.FULL_REVEAL) return rejected("NOT_FULL_REVEAL")
        if (handoff.geometryTrustState != RecognitionGeometryTrustState.TRUSTED_MASK) return rejected("GEOMETRY_UNTRUSTED")
        if (handoff.normalizedSourceWidth <= 0 || handoff.normalizedSourceHeight <= 0 || contour.isEmpty()) {
            return rejected("MASK_EMPTY_OR_SOURCE_SIZE_INVALID")
        }
        if (!titleBoundsInWindow.isValid() || !rootBoundsInWindow.isValid()) return rejected("LAYOUT_BOUNDS_INVALID")
        if (titleBoundsInWindow.top <= hero.boundsInWindow.bottom) return rejected("TITLE_OVERLAPS_HERO")
        if (titleBoundsInWindow.bottom > rootBoundsInWindow.bottom + 1f) return rejected("TITLE_OUTSIDE_ROOT")
        if (!isValidSourceBox(subjectBox) || !isValidSourcePoint(anchor)) return rejected("SUBJECT_SOURCE_GEOMETRY_INVALID")
        if (contour.any { segment ->
                listOf(
                    segment.startX, segment.startY, segment.endX, segment.endY,
                    segment.control1X, segment.control1Y, segment.control2X, segment.control2Y,
                ).any { !it.isFinite() || it !in 0f..1f }
            }
        ) return rejected("CONTOUR_COORDINATES_INVALID")

        val fishPathSnapshot = handoff.fishPathSnapshot
            ?: return rejected("RETURN_PATH_SNAPSHOT_MISSING")
        val returnProjection = RecognitionRevealReturnPathProjector.project(
            handoff = handoff,
            snapshot = fishPathSnapshot,
            resultRootBoundsInWindow = rootBoundsInWindow,
        ) ?: return rejected("RETURN_PATH_IDENTITY_OR_PROJECTION_INVALID")

        val processingMatrix = photoGeometry.processingStartMatrix
        val sourceAnchorX = anchor.x * handoff.normalizedSourceWidth
        val sourceAnchorY = anchor.y * handoff.normalizedSourceHeight
        val mappedStartAnchor = processingMatrix.map(sourceAnchorX, sourceAnchorY)
        val reportedAnchor = handoff.processingSubjectAnchor ?: return rejected("PROCESSING_ANCHOR_MISSING")
        if (abs(mappedStartAnchor.x + rootBoundsInWindow.left - reportedAnchor.x) > 2f ||
            abs(mappedStartAnchor.y + rootBoundsInWindow.top - reportedAnchor.y) > 2f
        ) return rejected("PROCESSING_ANCHOR_TRANSFORM_MISMATCH")

        val targetLocalTransform = photoGeometry.heroSourceTransform
        val targetMatrix = photoGeometry.heroEndMatrix
        val targetAnchorLocal = targetMatrix.map(sourceAnchorX, sourceAnchorY)
        val targetAnchorWindow = DisplayPoint(
            targetAnchorLocal.x + rootBoundsInWindow.left,
            targetAnchorLocal.y + rootBoundsInWindow.top,
        )
        val targetTitle = DisplayPoint(
            x = titleBoundsInWindow.left + titleBoundsInWindow.width * .5f,
            y = titleBoundsInWindow.top + titleBoundsInWindow.height * .32f,
        )
        // Keep the V3 path as inert compatibility geometry; V4 renderers use the two Orb paths below.
        val path = transferCurve(targetAnchorWindow, targetTitle) ?: opticalCurve(targetAnchorWindow, targetTitle)
            ?: return rejected("TRANSFER_PATH_DOES_NOT_REACH_TITLE")
        val originalOrb = handoff.processingOrbCenterInWindow
            ?.takeIf { it.x.isFinite() && it.y.isFinite() }
            ?: return rejected("ORIGINAL_ORB_ANCHOR_MISSING")
        // FULL_REVEAL consumes the Processing-owned route after measured viewport projection.
        // It must never synthesize a replacement curve from P* to the Orb.
        val orbReturnPath = returnProjection.segments.first()
        val orbToGlyphPath = opticalCurve(originalOrb, targetTitle)
            ?: return rejected("ORB_TO_GLYPH_PATH_INVALID")
        val residueAnchor = DisplayPoint(
            titleBoundsInWindow.right - titleBoundsInWindow.width * .08f,
            titleBoundsInWindow.bottom - titleBoundsInWindow.height * .12f,
        )
        val glyphResiduePath = opticalCurve(targetTitle, residueAnchor)
            ?: return rejected("GLYPH_RESIDUE_PATH_INVALID")
        return RecognitionRevealGeometryResolution(
            geometry = RecognitionRevealGeometry(
                rootWindowOrigin = DisplayPoint(rootBoundsInWindow.left, rootBoundsInWindow.top),
                sourceWidth = photoGeometry.sourceWidth,
                sourceHeight = photoGeometry.sourceHeight,
                processingStartMatrix = photoGeometry.processingStartMatrix,
                heroEndMatrix = photoGeometry.heroEndMatrix,
                processingPhotoClip = photoGeometry.processingPhotoClip,
                heroPhotoClip = photoGeometry.heroPhotoClip,
                sourceContourPath = sourceContourPath(contour,
                    if (handoff.contourSourceSpace == "CANONICAL_PHOTO_NORMALIZED")
                        NormalizedSourceRect(0f, 0f, 1f, 1f) else subjectBox,
                    handoff.normalizedSourceWidth, handoff.normalizedSourceHeight),
                goldTransferPath = path,
                titleBounds = titleBoundsInWindow,
                heroSourceTransform = targetLocalTransform,
                orbReturnPath = orbReturnPath,
                orbToGlyphPath = orbToGlyphPath,
                glyphResiduePath = glyphResiduePath,
                maskVersion = handoff.maskVersion,
                returnPathSegments = returnProjection.segments,
                returnPathId = returnProjection.pathId,
            returnPathGeometryVersion = returnProjection.geometryVersion,
            ),
            failureReason = null,
        )
    }

    /** Real-name fallback geometry: keeps the original Orb-to-glyph path and contains no fish contour. */
    private fun resolveDegradedOrbToGlyph(
        handoff: RecognitionRevealHandoff,
        photo: RecognitionRevealPhotoGeometry,
        title: RecognitionRevealWindowRect,
        root: RecognitionRevealWindowRect,
    ): RecognitionRevealGeometryResolution {
        if (handoff.key.recognitionSessionId.isBlank() || handoff.imageId.isBlank()) return rejected("IDENTITY_INVALID")
        if (!title.isValid() || !root.isValid() || title.top <= photo.heroPhotoClip.bottom ||
            title.bottom > root.bottom + 1f) return rejected("LAYOUT_BOUNDS_INVALID")
        val originalOrb = handoff.processingOrbCenterInWindow?.takeIf { point ->
            point.x.isFinite() && point.y.isFinite() && point.x in root.left..root.right && point.y in root.top..root.bottom
        } ?: return rejected("ORIGINAL_ORB_ANCHOR_MISSING")
        // When MagicTouch has no trusted contour, the perimeter is the only valid
        // energy source. Return from its measured photo edge; never substitute a
        // detector box or a fabricated fish anchor for the missing Mask.
        val orbPathSnapshot = handoff.orbOnlyReturnPathSnapshot
            ?: return rejected("ORB_ONLY_RETURN_PATH_MISSING")
        val orbReturn = RecognitionRevealReturnPathProjector.projectOrbOnly(
            handoff = handoff,
            snapshot = orbPathSnapshot,
            resultRootBoundsInWindow = root,
        ) ?: return rejected("ORB_ONLY_RETURN_PATH_IDENTITY_OR_PROJECTION_INVALID")
        val glyphAnchor = DisplayPoint(title.left + title.width * .5f, title.top + title.height * .38f)
        val orbToGlyph = opticalCurve(originalOrb, glyphAnchor) ?: return rejected("ORB_TO_GLYPH_PATH_INVALID")
        val residueAnchor = DisplayPoint(title.right - title.width * .08f, title.bottom - title.height * .12f)
        val residue = opticalCurve(glyphAnchor, residueAnchor) ?: return rejected("GLYPH_RESIDUE_PATH_INVALID")
        return RecognitionRevealGeometryResolution(
            geometry = RecognitionRevealGeometry(
                rootWindowOrigin = photo.rootWindowOrigin,
                sourceWidth = photo.sourceWidth,
                sourceHeight = photo.sourceHeight,
                processingStartMatrix = photo.processingStartMatrix,
                heroEndMatrix = photo.heroEndMatrix,
                processingPhotoClip = photo.processingPhotoClip,
                heroPhotoClip = photo.heroPhotoClip,
                sourceContourPath = Path(),
                goldTransferPath = orbReturn,
                titleBounds = title,
                heroSourceTransform = photo.heroSourceTransform,
                orbReturnPath = orbReturn,
                orbToGlyphPath = orbToGlyph,
                glyphResiduePath = residue,
                returnPathSegments = listOf(orbReturn),
                returnPathId = orbPathSnapshot.pathId,
                returnPathGeometryVersion = orbPathSnapshot.geometryVersion,
            ),
            failureReason = null,
        )
    }

    private fun rejected(reason: String) = RecognitionRevealGeometryResolution(
        geometry = null,
        failureReason = reason,
    )

    private fun sourceMatrix(
        transform: RecognitionImageTransform,
        viewport: RecognitionRevealWindowRect,
        root: RecognitionRevealWindowRect,
    ) = RecognitionRevealSourceMatrix(
        scale = transform.scale,
        translationX = viewport.left - root.left + transform.translationX,
        translationY = viewport.top - root.top + transform.translationY,
    )

    private fun sourceContourPath(
        contour: List<com.yujian.ai.ui.recognition.RecognitionContourSegment>,
        roi: NormalizedSourceRect,
        sourceWidth: Int,
        sourceHeight: Int,
    ): Path = Path().apply {
        contour.forEach { segment ->
            val startX = (roi.left + segment.startX * roi.width) * sourceWidth
            val startY = (roi.top + segment.startY * roi.height) * sourceHeight
            val endX = (roi.left + segment.endX * roi.width) * sourceWidth
            val endY = (roi.top + segment.endY * roi.height) * sourceHeight
            val control1X = (roi.left + segment.control1X * roi.width) * sourceWidth
            val control1Y = (roi.top + segment.control1Y * roi.height) * sourceHeight
            val control2X = (roi.left + segment.control2X * roi.width) * sourceWidth
            val control2Y = (roi.top + segment.control2Y * roi.height) * sourceHeight
            if (segment.beginsContour) moveTo(startX, startY) else lineTo(startX, startY)
            cubicTo(control1X, control1Y, control2X, control2Y, endX, endY)
            if (segment.closesContour) close()
        }
    }

    private fun transferCurve(start: DisplayPoint, end: DisplayPoint): RecognitionRevealCubicPath? {
        val dy = end.y - start.y
        if (!dy.isFinite() || dy <= 1f) return null
        val dx = end.x - start.x
        return RecognitionRevealCubicPath(
            start = start,
            control1 = DisplayPoint(start.x + dx * .12f, start.y + dy * .56f),
            control2 = DisplayPoint(end.x - dx * .08f, end.y - dy * .34f),
            end = end,
        )
    }

    private fun opticalCurve(start: DisplayPoint, end: DisplayPoint): RecognitionRevealCubicPath? {
        val dx = end.x - start.x
        val dy = end.y - start.y
        val length = kotlin.math.hypot(dx, dy)
        if (!length.isFinite() || length < 1f) return null
        val bend = (length * .12f).coerceAtMost(40f)
        val sign = if (((dx.toInt() xor dy.toInt()) and 1) == 0) 1f else -1f
        val nx = -dy / length * bend * sign
        val ny = dx / length * bend * sign
        return RecognitionRevealCubicPath(
            start = start,
            control1 = DisplayPoint(start.x + dx * .28f + nx, start.y + dy * .28f + ny),
            control2 = DisplayPoint(start.x + dx * .72f + nx, start.y + dy * .72f + ny),
            end = end,
        )
    }

    private fun isValidSourceBox(rect: NormalizedSourceRect) =
        listOf(rect.left, rect.top, rect.right, rect.bottom).all(Float::isFinite) &&
            rect.left >= 0f && rect.top >= 0f && rect.right <= 1f && rect.bottom <= 1f &&
            rect.left < rect.right && rect.top < rect.bottom

    private fun isValidSourcePoint(point: DisplayPoint) =
        point.x.isFinite() && point.y.isFinite() && point.x in 0f..1f && point.y in 0f..1f

    private fun lerp(a: Float, b: Float, progress: Float): Float {
        val p = progress.coerceIn(0f, 1f)
        return a + (b - a) * p
    }

    private fun lerp(
        a: RecognitionRevealWindowRect,
        b: RecognitionRevealWindowRect,
        progress: Float,
    ) = RecognitionRevealWindowRect(
        left = lerp(a.left, b.left, progress),
        top = lerp(a.top, b.top, progress),
        right = lerp(a.right, b.right, progress),
        bottom = lerp(a.bottom, b.bottom, progress),
    )
}
