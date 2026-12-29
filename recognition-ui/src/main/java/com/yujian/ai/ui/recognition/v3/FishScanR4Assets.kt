package com.yujian.ai.ui.recognition.v3

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.BitmapShader
import android.graphics.Canvas
import android.graphics.Matrix
import android.graphics.Paint
import android.graphics.RectF
import android.graphics.RuntimeShader
import android.graphics.Shader
import android.graphics.Typeface
import android.os.Build
import android.util.Log
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import com.yujian.ai.ui.designsystem.components.YuJianCaptureButtonAssets
import java.util.Arrays
import kotlin.math.PI
import kotlin.math.atan2
import kotlin.math.cos
import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToInt
import kotlin.math.sin
import kotlin.math.sqrt

/** Visual cue only. The catch repository remains the authority for achievements. */
enum class FishScanCelebrationTier(val pieceCount: Int) {
    NORMAL(36),
    FIRST_CATCH(52),
    RECORD(64),
    OFF(0),
}

/**
 * One real pixel sampled from the shared crystal shutter artwork (`HOME_IDLE`).
 * Ratio target: 10% icon / 25% core / 65% bevel ring.
 */
data class ShutterParticleSample(
    /** Normalized offset from shutter center (-1..1). */
    val ux: Float,
    val uy: Float,
    val colorArgb: Int,
    /** 0 = inner icon, 1 = core glass, 2 = bevel ring. */
    val zone: Int,
    val sizeScale: Float,
    val arcSign: Float,
    val phase: Float,
    /** Paired target offset inside ink tight-bounds (-0.5..0.5 of ink W/H). */
    val targetNx: Float,
    val targetNy: Float,
    /** Arrival rank (0..1) of the paired ink point. */
    val targetRank: Float,
    val bend: Float = 0f,
) {
    val landing = FishScanWaveProfile.r4InkLandingMs(targetRank)
    val birth = min(landing - 86f, phase * 108f + sqrt(ux * ux + uy * uy) * 59f * 1.4f)
}

/**
 * Precomputed species-name raster + exact A8 connected-component rank map (verbatim port of
 * R4 `reference/InkRank.java`) for `InkRevealR32.agsl` and API < 33 fallback.
 */
class InkRankAsset(
    val text: String,
    val width: Int,
    val height: Int,
    val inkBitmap: Bitmap,
    val rankBitmap: Bitmap,
    val inkImage: ImageBitmap,
    /** Tight ink points split left/right for 264-sample shutter particle pairing. */
    val leftTargets: List<Triple<Float, Float, Float>>,
    val rightTargets: List<Triple<Float, Float, Float>>,
    /** Pre-bucketed rank masks for crisp API < 33 wet-ink deposition (no horizontal clipRect wipe). */
    val fallbackBuckets: List<Bitmap>,
    val strokes: List<Triple<Float,Float,Float>> = emptyList(),
    val alphaBounds:androidx.compose.ui.geometry.Rect=androidx.compose.ui.geometry.Rect.Zero,
    val baseline:Float=0f,
) {
    val aspect: Float get() = width.toFloat() / height.coerceAtLeast(1).toFloat()
}

/**
 * Builds the real `InkRank` asset off the main thread once per species name.
 */
internal object InkRankBuilder {

    const val FALLBACK_BUCKETS = 12

    /** Verbatim connected-component BFS rank builder from R4 `reference/InkRank.java`. */
    fun buildRankBytes(
        alpha: ByteArray,
        w: Int,
        h: Int,
        stroke: FloatArray?,
        index: Int,
        count: Int,
    ): ByteArray {
        val n = alpha.size
        require(w > 0 && h > 0 && w.toLong() * h.toLong() == n.toLong() && index in 0 until count)
        require(stroke == null || stroke.size == n)
        val out = ByteArray(n)
        if (stroke != null) {
            for (i in 0 until n) {
                if (alpha[i].toInt() != 0) {
                    val v = stroke[i]
                    require(v.isFinite())
                    out[i] = packRank(v, index, count)
                }
            }
            return out
        }
        val dist = IntArray(n)
        val queue = IntArray(n)
        Arrays.fill(dist, -1)
        for (start in 0 until n) {
            if (alpha[start].toInt() == 0 || dist[start] >= 0) continue
            var size = 1
            queue[0] = start
            dist[start] = 0
            var p = 0
            while (p < size) {
                val i = queue[p++]
                val x = i % w
                val y = i / w
                for (dy in -1..1) {
                    for (dx in -1..1) {
                        val nx = x + dx
                        val ny = y + dy
                        if (nx < 0 || nx >= w || ny < 0 || ny >= h) continue
                        val j = i + dy * w + dx
                        if (alpha[j].toInt() == 0 || dist[j] >= 0) continue
                        dist[j] = dist[i] + 1
                        queue[size++] = j
                    }
                }
            }
            val maxDist = max(1, dist[queue[size - 1]])
            val base = 0.7f * (start / w) / max(1, h - 1) + 0.3f * (start % w) / max(1, w - 1)
            for (k in 0 until size) {
                val i = queue[k]
                out[i] = packRank(0.28f * base + 0.72f * dist[i] / maxDist, index, count)
            }
        }
        return out
    }

    private fun packRank(local: Float, index: Int, count: Int): Byte {
        val v = local.coerceIn(0f, 1f)
        val packed = if (count == 1) v else (0.24f * index / (count - 1) + 0.76f * v)
        return (packed * 255f).roundToInt().coerceIn(0, 255).toByte()
    }

    fun prepare(text: String, typeface: Typeface): InkRankAsset? {
        val clean = text.trim().filterNot(Char::isWhitespace)
        if (clean.isEmpty()) return null
        val textSize = minOf(112f, 680f / clean.length)
        val paint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            this.typeface = typeface
            this.textSize = textSize
            color = 0xFF0B1F1C.toInt()
        }
        val glyphCount = clean.length
        val pad = 8
        val glyphPaths = ArrayList<Pair<android.graphics.Path, RectF>>(glyphCount)
        var totalW = 0f
        var maxH = 0f
        val gap = textSize * (if (glyphCount >= 3) 0.03f else 0.06f)
        for (ch in clean) {
            val path = android.graphics.Path()
            paint.getTextPath(ch.toString(), 0, 1, 0f, 0f, path)
            val b = RectF()
            path.computeBounds(b, true)
            if (b.width() <= 0f || b.height() <= 0f) continue
            glyphPaths += path to b
            totalW += b.width()
            maxH = max(maxH, b.height())
        }
        if (glyphPaths.isEmpty() || totalW <= 1f || maxH <= 1f) return null
        totalW += gap * (glyphPaths.size - 1)
        val w = (totalW + pad * 2).roundToInt().coerceIn(16, 768)
        val h = (maxH + pad * 2).roundToInt().coerceIn(16, 320)
        val inkBitmap = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888)
        val inkCanvas = Canvas(inkBitmap)
        val rankPixels = IntArray(w * h)
        val leftTargets = ArrayList<Triple<Float, Float, Float>>(128)
        val rightTargets = ArrayList<Triple<Float, Float, Float>>(128)
        val inkMidX = w * 0.5f

        var cursorX = pad.toFloat()
        val rawFill = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            style = Paint.Style.FILL
            color = 0xFF082E3B.toInt()
        }
        // Paint deep water-ink vertical gradient into inkBitmap, build exact per-glyph rank bytes.
        val shader = android.graphics.LinearGradient(
            0f, 0f, 0f, h.toFloat(),
            intArrayOf(0xFF082E3B.toInt(), 0xFF07495B.toInt(), 0xFF146778.toInt()),
            floatArrayOf(0f, 0.58f, 1f),
            Shader.TileMode.CLAMP,
        )
        rawFill.shader = shader

        glyphPaths.forEachIndexed { idx, (path, bounds) ->
            val gw = max(1, bounds.width().roundToInt() + 2)
            val gh = max(1, bounds.height().roundToInt() + 2)
            val ox = cursorX
            val oy = pad + (maxH - bounds.height()) * 0.5f

            val placed = android.graphics.Path(path)
            placed.offset(ox - bounds.left, oy - bounds.top)
            inkCanvas.drawPath(placed, rawFill)

            val localBmp = Bitmap.createBitmap(gw, gh, Bitmap.Config.ARGB_8888)
            val localCanvas = Canvas(localBmp)
            val localPath = android.graphics.Path(path)
            localPath.offset(1f - bounds.left, 1f - bounds.top)
            localCanvas.drawPath(localPath, Paint(Paint.ANTI_ALIAS_FLAG).apply { color = 0xFF000000.toInt() })
            val localPx = IntArray(gw * gh)
            localBmp.getPixels(localPx, 0, gw, 0, 0, gw, gh)
            localBmp.recycle()

            val alphaBytes = ByteArray(gw * gh) { i ->
                if (((localPx[i] ushr 24) and 0xFF) > 40) (-1).toByte() else 0
            }
            val ranks = buildRankBytes(alphaBytes, gw, gh, null, idx, glyphPaths.size)
            val dstStartX = (ox - 1f).roundToInt()
            val dstStartY = (oy - 1f).roundToInt()
            for (ly in 0 until gh) {
                val gy = dstStartY + ly
                if (gy !in 0 until h) continue
                for (lx in 0 until gw) {
                    val gx = dstStartX + lx
                    if (gx !in 0 until w) continue
                    val li = ly * gw + lx
                    val rVal = ranks[li].toInt() and 0xFF
                    if (alphaBytes[li].toInt() == 0) continue
                    val gi = gy * w + gx
                    rankPixels[gi] = (0xFF shl 24) or (rVal shl 16) or (rVal shl 8) or rVal
                    if (lx % 4 == 0 && ly % 4 == 0) {
                        val normX = (gx - inkMidX) / w.toFloat()
                        val normY = (gy - h * 0.5f) / h.toFloat()
                        val normRank = rVal / 255f
                        if (gx < inkMidX) {
                            leftTargets += Triple(normX, normY, normRank)
                        } else {
                            rightTargets += Triple(normX, normY, normRank)
                        }
                    }
                }
            }
            cursorX += bounds.width() + gap
        }

        val inkPixels = IntArray(w * h)
        inkBitmap.getPixels(inkPixels, 0, w, 0, 0, w, h)
        val strokes = RevealOptics.lettering(inkPixels, w, h, clean.codePointCount(0,clean.length), rankPixels)
        val rankBitmap = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888)
        rankBitmap.setPixels(rankPixels, 0, w, 0, 0, w, h)
        val fallbackBuckets = ArrayList<Bitmap>(FALLBACK_BUCKETS)
        val step = 256 / FALLBACK_BUCKETS
        for (b in 0 until FALLBACK_BUCKETS) {
            val hi = if (b == FALLBACK_BUCKETS - 1) 255 else (b + 1) * step - 1
            val bPx = IntArray(w * h)
            for (i in 0 until w * h) {
                val a = (inkPixels[i] ushr 24) and 0xFF
                val r = (rankPixels[i] ushr 16) and 0xFF
                if (a > 0 && r <= hi) {
                    bPx[i] = inkPixels[i]
                }
            }
            fallbackBuckets += Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888).apply {
                setPixels(bPx, 0, w, 0, 0, w, h)
            }
        }

        return InkRankAsset(
            text = clean,
            width = w,
            height = h,
            inkBitmap = inkBitmap,
            rankBitmap = rankBitmap,
            inkImage = inkBitmap.asImageBitmap(),
            leftTargets = leftTargets.ifEmpty { listOf(Triple(-0.2f, 0f, 0.3f)) },
            rightTargets = rightTargets.ifEmpty { listOf(Triple(0.2f, 0f, 0.7f)) },
            fallbackBuckets = fallbackBuckets,
            strokes = strokes,
            alphaBounds=inkBounds(inkPixels,w),
            baseline=glyphPaths.first().second.let { pad+(maxH-it.height())*.5f-it.top },
        )
    }
}

/**
 * Exact R4 `reference/dev/InkRevealR32.agsl` wrapper (API 33+) with graceful rank-bucket fallback.
 */
internal object InkRevealShader {
    private const val AGSL = """
uniform shader ink;
uniform shader rank;
uniform float rMs;
half4 main(float2 xy) {
    half4 src = ink.eval(xy);
    float order = clamp(float(rank.eval(xy).r), 0.0, 1.0);
    float landing = 114.0 + 218.0 * order;
    float fill = smoothstep(landing, landing + 28.0, rMs);
    half3 gold = half3(0.862745, 0.803922, 0.556863) * src.a;
    return half4(mix(gold, src.rgb, half(fill)), src.a) * half(fill);
}
"""

    @Volatile
    private var shader: RuntimeShader? = null

    @Volatile
    private var broken = false

    private val paint = Paint(Paint.ANTI_ALIAS_FLAG or Paint.FILTER_BITMAP_FLAG)

    fun draw(
        canvas: Canvas,
        asset: InkRankAsset,
        dst: RectF,
        rScaledMs: Float,
        alpha: Float,
    ): Boolean {
        if (alpha <= 0.01f || rScaledMs < 100f) return false
        if (!broken && Build.VERSION.SDK_INT >= 33) {
            val rs = shader ?: runCatching { RuntimeShader(AGSL).also { shader = it } }.getOrElse {
                broken = true
                null
            }
            if (rs != null) {
                val ok = runCatching {
                    val m = Matrix().apply {
                        setScale(dst.width() / asset.width, dst.height() / asset.height)
                        postTranslate(dst.left, dst.top)
                    }
                    val inkS = BitmapShader(asset.inkBitmap, Shader.TileMode.CLAMP, Shader.TileMode.CLAMP).apply {
                        setLocalMatrix(m)
                    }
                    val rankS = BitmapShader(asset.rankBitmap, Shader.TileMode.CLAMP, Shader.TileMode.CLAMP).apply {
                        setLocalMatrix(m)
                    }
                    rs.setInputShader("ink", inkS)
                    rs.setInputShader("rank", rankS)
                    rs.setFloatUniform("rMs", rScaledMs.coerceIn(0f, 360f))
                    paint.shader = rs
                    paint.alpha = (alpha.coerceIn(0f, 1f) * 255f).toInt()
                    canvas.drawRect(dst, paint)
                }.isSuccess
                if (ok) return true
                broken = true
            }
        }
        // API < 33 fallback: rank-ordered bucket reveal (no horizontal clipRect wipe).
        val norm = ((rScaledMs - 114f) / (360f - 114f)).coerceIn(0f, 1f)
        if (norm <= 0f) return false
        val idx = (norm * (asset.fallbackBuckets.size - 1)).toInt().coerceIn(0, asset.fallbackBuckets.lastIndex)
        val bmp = if (rScaledMs >= 359f) asset.inkBitmap else asset.fallbackBuckets[idx]
        paint.shader = null
        paint.alpha = (alpha.coerceIn(0f, 1f) * 255f).toInt()
        canvas.drawBitmap(bmp, null, dst, paint)
        return true
    }
}

/**
 * Exact R4 `reference/PhotoReturn.agsl` wrapper (API 33+) ensuring single-pass return:
 * `alpha = M + (1 - M) * smoothstep(lag(v), 1, photoPhase)`.
 */
internal object PhotoReturnShader {
    private const val AGSL = """
uniform shader photo;
uniform shader alphaMask;
uniform float2 screenPivot;
uniform float2 sourcePivot;
uniform float pxPerSource;
uniform float3 clipTopHeight;
uniform float photoPhase;
half4 main(float2 xy) {
    float2 p = sourcePivot + (xy - screenPivot) / max(pxPerSource, 0.0001);
    float unit = clipTopHeight.z;
    float front = mix(-52.0*unit, clipTopHeight.y + 55.0*unit, smoothstep(25.0,315.0,photoPhase*440.0));
    float m = float(alphaMask.eval(p).a);
    float a = m + (1.0 - m) * (1.0 - smoothstep(front-48.0*unit,front+48.0*unit,xy.y-clipTopHeight.x));
    return photo.eval(p) * half(a);
}
"""

    @Volatile
    private var shader: RuntimeShader? = null

    @Volatile
    private var broken = false

    private val paint = Paint(Paint.ANTI_ALIAS_FLAG or Paint.FILTER_BITMAP_FLAG)

    fun draw(
        canvas: Canvas,
        photo: Bitmap,
        dstLeft: Float,
        dstTop: Float,
        dstW: Float,
        dstH: Float,
        photoPhase: Float,
        alphaMask: Bitmap? = null,
        alphaMaskSrcRect: Rect? = null,
        clipTop: Float = dstTop,
        clipH: Float = dstH,
        unit: Float = 1f,
    ): Boolean {
        if (broken || Build.VERSION.SDK_INT < 33 || alphaMask == null || alphaMask.isRecycled) return false
        val rs = shader ?: runCatching { RuntimeShader(AGSL).also { shader = it } }.getOrElse {
            broken = true
            null
        } ?: return false
        val ok = runCatching {
            val photoShader = BitmapShader(photo, Shader.TileMode.CLAMP, Shader.TileMode.CLAMP)
            val maskShader = BitmapShader(alphaMask, Shader.TileMode.DECAL, Shader.TileMode.DECAL)
            if (alphaMaskSrcRect != null && alphaMaskSrcRect.width > 1f && alphaMaskSrcRect.height > 1f) {
                val maskMatrix = Matrix().apply {
                    setScale(
                        alphaMaskSrcRect.width / alphaMask.width.coerceAtLeast(1).toFloat(),
                        alphaMaskSrcRect.height / alphaMask.height.coerceAtLeast(1).toFloat(),
                    )
                    postTranslate(alphaMaskSrcRect.left, alphaMaskSrcRect.top)
                }
                maskShader.setLocalMatrix(maskMatrix)
            } else if (alphaMask.width != photo.width || alphaMask.height != photo.height) {
                val maskMatrix = Matrix().apply {
                    setScale(
                        photo.width.toFloat() / alphaMask.width.coerceAtLeast(1).toFloat(),
                        photo.height.toFloat() / alphaMask.height.coerceAtLeast(1).toFloat(),
                    )
                }
                maskShader.setLocalMatrix(maskMatrix)
            }
            val sx = dstW / photo.width.coerceAtLeast(1).toFloat()
            val sy = dstH / photo.height.coerceAtLeast(1).toFloat()
            val pxPerSource = min(sx, sy).coerceAtLeast(0.0001f)
            rs.setInputShader("photo", photoShader)
            rs.setInputShader("alphaMask", maskShader)
            rs.setFloatUniform("screenPivot", dstLeft + dstW * 0.5f, dstTop + dstH * 0.5f)
            rs.setFloatUniform("sourcePivot", photo.width * 0.5f, photo.height * 0.5f)
            rs.setFloatUniform("pxPerSource", pxPerSource)
            rs.setFloatUniform("clipTopHeight", clipTop, clipH.coerceAtLeast(1f), unit)
            rs.setFloatUniform("photoPhase", photoPhase.coerceIn(0f, 1f))
            paint.shader = rs
            paint.alpha = 255
            canvas.drawRect(dstLeft, dstTop, dstLeft + dstW, dstTop + dstH, paint)
        }.isSuccess
        if (!ok) broken = true
        return ok
    }
}

/**
 * Loads the EXACT shared crystal shutter artwork (`HOME_IDLE` = `r212_crystal`, 240x240 RGBA) once
 * and extracts 264/160/96 non-transparent pixels split 10% icon / 25% core / 65% bevel ring.
 */
internal object SharedShutterAsset {
    @Volatile
    private var cachedBitmap: Bitmap? = null

    @Volatile
    private var cachedImage: ImageBitmap? = null

    @Volatile
    private var cachedSamples: List<ShutterParticleSample>? = null

    fun current() = cachedImage

    fun load(context: Context): ImageBitmap? {
        cachedImage?.let { return it }
        return runCatching {
            val opts = BitmapFactory.Options().apply {
                inScaled = false
                inPreferredConfig = Bitmap.Config.ARGB_8888
            }
            val bmp = BitmapFactory.decodeResource(context.resources, YuJianCaptureButtonAssets.HOME_IDLE, opts)
                ?: return null
            cachedBitmap = bmp
            bmp.asImageBitmap().also { cachedImage = it }
        }.getOrNull()
    }

    fun samples(inkAsset: InkRankAsset?, targetCount: Int = 264): List<ShutterParticleSample> {
        val existing = cachedSamples
        if (existing != null && existing.size == targetCount && inkAsset == null) return existing
        if (com.yujian.ai.recognition.ui.BuildConfig.R161_REVEAL && inkAsset != null) {
            // Equal area samples on the optical disc. One seed owns both
            // the aperture in the shell and the trajectory to real glyph ink.
            val rng = java.util.Random(172923L)
            return List(targetCount) {
                val angle = rng.nextFloat() * 2f * PI.toFloat()
                val radius = sqrt(rng.nextFloat())
                val x = cos(angle) * radius
                val y = sin(angle) * radius
                val pool = if (x > 0f) inkAsset.rightTargets else inkAsset.leftTargets
                val target = pool[rng.nextInt(pool.size)]
                val phase = rng.nextFloat()
                val bend = rng.nextFloat() - .5f
                val color = when {
                    bend > .36f -> 0xffffdc8a.toInt()
                    bend < 0f -> 0xff28b5bf.toInt()
                    else -> 0xffedffff.toInt()
                }
                ShutterParticleSample(x, y, color, 0, 1.5f + rng.nextFloat() * 4f,
                    1f, phase, target.first, target.second, target.third, bend)
            }
        }
        val bmp = cachedBitmap ?: return fallbackSamples(inkAsset, targetCount)
        val w = bmp.width
        val h = bmp.height
        val cx = w * 0.5f
        val cy = h * 0.5f
        // Particle origins use the same visible disc radius as r212_crystal (238/240 of 240px = 119px).
        val maxR = min(w, h) * 0.5f * YuJianCaptureButtonAssets.VisibleDiameterRatio
        val iconPool = ArrayList<Triple<Float, Float, Int>>()
        val corePool = ArrayList<Triple<Float, Float, Int>>()
        val ringPool = ArrayList<Triple<Float, Float, Int>>()
        val step = max(2, min(w, h) / 72)
        var y = 0
        while (y < h) {
            var x = 0
            while (x < w) {
                val px = bmp.getPixel(x, y)
                val a = (px ushr 24) and 0xFF
                if (a > 64) {
                    val ux = (x - cx) / maxR
                    val uy = (y - cy) / maxR
                    val r = sqrt(ux * ux + uy * uy)
                    when {
                        r < 0.32f -> iconPool += Triple(ux, uy, px)
                        r < 0.68f -> corePool += Triple(ux, uy, px)
                        r <= 1.05f -> ringPool += Triple(ux, uy, px)
                    }
                }
                x += step
            }
            y += step
        }
        val iconN = (targetCount * 0.10f).roundToInt()
        val coreN = (targetCount * 0.25f).roundToInt()
        val ringN = (targetCount - iconN - coreN).coerceAtLeast(0)
        val rng = java.util.Random(172923L)
        val leftTargets = inkAsset?.leftTargets ?: listOf(Triple(-0.22f, 0f, 0.3f))
        val rightTargets = inkAsset?.rightTargets ?: listOf(Triple(0.22f, 0f, 0.7f))
        val out = ArrayList<ShutterParticleSample>(targetCount)
        fun emit(pool: List<Triple<Float, Float, Int>>, count: Int, zone: Int) {
            if (pool.isEmpty() || count <= 0) return
            for (i in 0 until count) {
                val pick = pool[(i.toLong() * pool.size / count).toInt().coerceIn(0, pool.lastIndex)]
                val poolT = if (pick.first < 0f) leftTargets else rightTargets
                val target = poolT[rng.nextInt(poolT.size)]
                out += ShutterParticleSample(
                    ux = pick.first,
                    uy = pick.second,
                    colorArgb = pick.third,
                    zone = zone,
                    sizeScale = when (zone) {
                        0 -> 0.85f + rng.nextFloat() * 0.45f
                        1 -> 1.0f + rng.nextFloat() * 0.65f
                        else -> 0.9f + rng.nextFloat() * 0.85f
                    },
                    arcSign = if (rng.nextBoolean()) 1f else -1f,
                    phase = rng.nextFloat(),
                    targetNx = target.first,
                    targetNy = target.second,
                    targetRank = target.third,
                )
            }
        }
        emit(iconPool.ifEmpty { corePool }, iconN, 0)
        emit(corePool.ifEmpty { ringPool }, coreN, 1)
        emit(ringPool.ifEmpty { corePool }, ringN, 2)
        if (inkAsset == null && out.size == targetCount) cachedSamples = out
        return out.ifEmpty { fallbackSamples(inkAsset, targetCount) }
    }

    private fun fallbackSamples(inkAsset: InkRankAsset?, targetCount: Int): List<ShutterParticleSample> {
        val rng = java.util.Random(172923L)
        val leftTargets = inkAsset?.leftTargets ?: listOf(Triple(-0.22f, 0f, 0.3f))
        val rightTargets = inkAsset?.rightTargets ?: listOf(Triple(0.22f, 0f, 0.7f))
        return List(targetCount) { i ->
            val zone = when {
                i < targetCount * 0.10f -> 0
                i < targetCount * 0.35f -> 1
                else -> 2
            }
            val angle = rng.nextFloat() * 2f * PI.toFloat()
            val rad = when (zone) {
                0 -> rng.nextFloat() * 0.30f
                1 -> 0.30f + rng.nextFloat() * 0.36f
                else -> 0.66f + rng.nextFloat() * 0.34f
            }
            val ux = cos(angle) * rad
            val uy = sin(angle) * rad
            val poolT = if (ux < 0f) leftTargets else rightTargets
            val target = poolT[rng.nextInt(poolT.size)]
            val col = when (zone) {
                0 -> 0xFFFFE6BE.toInt()
                1 -> 0xFF9FE3D6.toInt()
                else -> 0xFFF4FFFC.toInt()
            }
            ShutterParticleSample(
                ux = ux,
                uy = uy,
                colorArgb = col,
                zone = zone,
                sizeScale = 0.9f + rng.nextFloat() * 0.7f,
                arcSign = if (rng.nextBoolean()) 1f else -1f,
                phase = rng.nextFloat(),
                targetNx = target.first,
                targetNy = target.second,
                targetRank = target.third,
            )
        }
    }
}

/**
 * Baked old-scene granular fleck used by the K06 belly-pivot wave dissolve (seed 172923).
 * Every fleck originates strictly outside the fish mask and carries a real photo pixel color.
 */
data class WaveFleck(
    /** Normalized viewport coordinates (0..1). */
    val nx: Float,
    val ny: Float,
    /** Normalized arrival distance in field units. */
    val arrival: Float,
    val dirX: Float,
    val dirY: Float,
    val radiusDp: Float,
    val travelDp: Float,
    val bias: Float,
    val colorArgb: Int,
)

data class BounceLimit(val peak: Float, val edge: String)

internal object R4WaveMath {
    /** R4 safe bounce peak (matches engine.js:21): clamped <= 1.06 so fish never clips viewport. */
    fun safeBouncePeak(
        fishBoundsInCanvas: Rect,
        centroidInCanvas: Offset,
        viewportWidth: Float,
        viewportHeight: Float,
        marginPx: Float = 8f,
    ): Float {
        return bounceLimit(fishBoundsInCanvas, centroidInCanvas, viewportWidth, viewportHeight, marginPx).peak
    }

    fun bounceLimit(fishBoundsInCanvas: Rect, centroidInCanvas: Offset,
                    viewportWidth: Float, viewportHeight: Float, marginPx: Float): BounceLimit {
        val cx = centroidInCanvas.x
        val cy = centroidInCanvas.y
        if (!cx.isFinite() || !cy.isFinite() || !fishBoundsInCanvas.isFinite ||
            fishBoundsInCanvas.isEmpty || !fishBoundsInCanvas.contains(centroidInCanvas) ||
            !viewportWidth.isFinite() || !viewportHeight.isFinite() ||
            viewportWidth <= 2 * marginPx || viewportHeight <= 2 * marginPx) return BounceLimit(1f, "INVALID")
        val dxL = (cx - fishBoundsInCanvas.left).coerceAtLeast(1e-6f)
        val dxR = (fishBoundsInCanvas.right - cx).coerceAtLeast(1e-6f)
        val dyT = (cy - fishBoundsInCanvas.top).coerceAtLeast(1e-6f)
        val dyB = (fishBoundsInCanvas.bottom - cy).coerceAtLeast(1e-6f)
        val ratios = floatArrayOf(
            1.06f,
            (cx - marginPx) / dxL,
            (viewportWidth - marginPx - cx) / dxR,
            (cy - marginPx) / dyT,
            (viewportHeight - marginPx - cy) / dyB,
        )
        val limiting = ratios.indices.minBy { ratios[it] }
        return BounceLimit(ratios[limiting].coerceIn(1.0f, 1.06f),
            listOf("CAP", "LEFT", "RIGHT", "TOP", "BOTTOM")[limiting])
    }

    /** Bake deterministic real-color flecks outside the fish bounds (seed 172923). */
    fun bakeFlecks(
        photo: Bitmap,
        fishBounds: Rect,
        pivotNorm: Offset,
        count: Int = 220,
    ): List<WaveFleck> {
        val rng = java.util.Random(172923L)
        val out = ArrayList<WaveFleck>(count)
        var tries = 0
        while (out.size < count && tries < count * 8) {
            tries++
            val nx = rng.nextFloat()
            val ny = rng.nextFloat()
            if (fishBounds.contains(Offset(nx, ny))) continue
            val dx = nx - pivotNorm.x
            val dy = ny - pivotNorm.y
            val h = sqrt(dx * dx + (dy * 1.85f) * (dy * 1.85f))
            val a = atan2(dy * 1.85f, dx)
            val wobble = 0.015f * sin(a * 5f + h * 18f) +
                0.006f * sin(a * 11f - h * 27f) +
                0.012f * sin(36f * nx + 24f * ny)
            val arrival = (h * (1f + wobble)).coerceIn(0f, 1.6f)
            val dn = sqrt(dx * dx + (dy * 3.42f) * (dy * 3.42f)).coerceAtLeast(0.001f)
            val px = (nx * (photo.width - 1)).toInt().coerceIn(0, photo.width - 1)
            val py = (ny * (photo.height - 1)).toInt().coerceIn(0, photo.height - 1)
            val color = runCatching { photo.getPixel(px, py) }.getOrDefault(0xFFD8F3EF.toInt())
            val rRand = rng.nextFloat()
            out += WaveFleck(
                nx = nx,
                ny = ny,
                arrival = arrival,
                dirX = dx / dn,
                dirY = (dy * 3.42f) / dn,
                radiusDp = 0.7f + 2.0f * rRand * rRand,
                travelDp = 13f + rng.nextFloat() * 34f,
                bias = rng.nextFloat() - 0.5f,
                colorArgb = color or (0xFF shl 24),
            )
        }
        return out
    }
}

/** Structured R4 event logger matching `qa/events.schema.json`. */
internal object R4EventLogger {
    private const val TAG = "YujianR4Event"

    fun log(
        attemptId: String,
        sourceId: String,
        event: String,
        timeMs: Long,
        owner: String,
        layoutVersion: Int = 1,
        extra: String = "",
    ) {
        val safeAttempt = attemptId.ifBlank { "unknown" }
        val safeSource = sourceId.ifBlank { "unknown" }
        val tail = if (extra.isNotBlank()) ",$extra" else ""
        Log.i(
            TAG,
            """R4_EVENT {"attemptId":"$safeAttempt","sourceId":"$safeSource","layoutVersion":$layoutVersion,"event":"$event","timeMs":$timeMs,"owner":"$owner"$tail}""",
        )
    }
}
