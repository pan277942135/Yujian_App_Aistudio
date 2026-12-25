package com.yujian.ai.ui.recognition.v3

import android.graphics.Canvas
import android.graphics.LinearGradient
import android.graphics.Paint
import android.graphics.PorterDuff
import android.graphics.PorterDuffXfermode
import android.graphics.RectF
import android.graphics.Shader
import kotlin.math.roundToInt

/**
 * Pure-Kotlin subject-protected bottom edge blend contract for Result A and Detail A (RC-01).
 *
 * Dissolves the lower environmental edge of the Hero photograph smoothly into the single static
 * `r205_raised` water-fold backdrop directly behind it while guaranteeing that trusted fish
 * subject pixels (head, tail, dorsal/pelvic fins, body) stay strictly opaque (alpha = 1.0).
 */
data class HeroEdgeBlendBand(
    /** Normalized `[0, 1]` Y where alpha starts tapering downward from `1.0`. */
    val fadeStartNorm: Float,
    /** Normalized `[0, 1]` Y where alpha reaches `0.0` at the bottom Hero edge. */
    val fadeEndNorm: Float,
    /** True when the protected fish envelope forced the fade band to stay lower/narrower. */
    val subjectClamped: Boolean,
) {
    val spanNorm: Float get() = (fadeEndNorm - fadeStartNorm).coerceAtLeast(0f)

    /** Smooth cubic fade alpha at normalized Hero Y coordinate `yNorm ∈ [0, 1]`. */
    fun alphaAt(yNorm: Float): Float {
        if (fadeEndNorm <= fadeStartNorm) return if (yNorm < fadeStartNorm) 1f else 0f
        if (yNorm <= fadeStartNorm) return 1f
        if (yNorm >= fadeEndNorm) return 0f
        val t = ((yNorm - fadeStartNorm) / (fadeEndNorm - fadeStartNorm)).coerceIn(0f, 1f)
        val smooth = t * t * (3f - 2f * t)
        return (1f - smooth).coerceIn(0f, 1f)
    }

    /** Multi-stop ARGB alpha-mask array compatible with `LinearGradient` + `DST_IN`. */
    fun dstInMaskColors(stops: Int = 17): IntArray {
        val count = stops.coerceAtLeast(2)
        return IntArray(count) { i ->
            val t = i.toFloat() / (count - 1).toFloat()
            val smooth = t * t * (3f - 2f * t)
            val a = ((1f - smooth) * 255f).roundToInt().coerceIn(0, 255)
            a shl 24
        }
    }

    companion object {
        const val DEFAULT_FADE_FRACTION = 0.14f
        const val SUBJECT_SAFETY_PAD_NORM = 0.025f
        const val MIN_FEATHER_FRACTION = 0.025f

        /**
         * Resolves the bottom edge blend band inside a Hero frame of height [heroHeightPx].
         *
         * When [subjectBottomNorm] is provided from a trusted real Mask or BBox (normalized to
         * the Hero frame `[0, 1]`), `fadeStartNorm` is strictly pushed below
         * `subjectBottomNorm + SUBJECT_SAFETY_PAD_NORM` so zero fish pixels ever fade out.
         */
        fun resolve(
            heroHeightPx: Float,
            subjectBottomNorm: Float? = null,
            desiredFadeFraction: Float = DEFAULT_FADE_FRACTION,
        ): HeroEdgeBlendBand {
            if (!heroHeightPx.isFinite() || heroHeightPx <= 1f) {
                return HeroEdgeBlendBand(1f, 1f, false)
            }
            val baseStart = (1f - desiredFadeFraction.coerceIn(MIN_FEATHER_FRACTION, 0.28f)).coerceIn(0.65f, 0.975f)
            val protectedBottom = subjectBottomNorm
                ?.takeIf { it.isFinite() && it > 0f && it <= 1f }
                ?.let { (it + SUBJECT_SAFETY_PAD_NORM).coerceIn(0f, 1f - MIN_FEATHER_FRACTION) }
            val start = if (protectedBottom != null && protectedBottom > baseStart) {
                protectedBottom
            } else {
                baseStart
            }
            val clamped = protectedBottom != null && protectedBottom > baseStart
            return HeroEdgeBlendBand(
                fadeStartNorm = start.coerceIn(0.65f, 0.995f),
                fadeEndNorm = 1f,
                subjectClamped = clamped,
            )
        }

        /** Maps a normalized image-space subject bottom Y through `PhotoDisplayPlan` into Hero-local `[0, 1]`. */
        fun mapSubjectBottomToHeroNorm(
            subject: ProtectedSubjectGeometry?,
            plan: PhotoDisplayPlan?,
        ): Float? {
            if (subject == null || !subject.isTrusted || plan == null) return null
            val env = subject.normalizedEnvelope ?: return null
            val heroH = plan.heroRect.height
            if (heroH <= 1f) return null
            val imgBottomPx = plan.imageDrawRect.top + env.bottom * plan.imageDrawRect.height
            return ((imgBottomPx - plan.heroRect.top) / heroH).coerceIn(0f, 1f)
        }

        /**
         * Renders [drawPhoto] into an isolated layer and applies the continuous `DST_IN` smoothstep
         * bottom alpha feather directly into the underlying static `r205_raised` backdrop.
         */
        fun drawWithBottomFade(
            canvas: Canvas,
            width: Float,
            height: Float,
            band: HeroEdgeBlendBand,
            drawPhoto: (Canvas) -> Unit,
        ) {
            if (width <= 0f || height <= 0f) return
            if (band.fadeStartNorm >= 0.999f) {
                drawPhoto(canvas)
                return
            }
            val rect = RectF(0f, 0f, width, height)
            val fadeTop = (band.fadeStartNorm * height).coerceIn(0f, height)
            val save = canvas.saveLayer(rect, null)
            try {
                drawPhoto(canvas)
                if (height > fadeTop + 0.5f) {
                    val maskPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                        shader = LinearGradient(
                            0f, fadeTop, 0f, height,
                            band.dstInMaskColors(17),
                            null,
                            Shader.TileMode.CLAMP,
                        )
                        xfermode = PorterDuffXfermode(PorterDuff.Mode.DST_IN)
                    }
                    canvas.drawRect(0f, fadeTop, width, height, maskPaint)
                }
            } finally {
                canvas.restoreToCount(save)
            }
        }
    }
}
