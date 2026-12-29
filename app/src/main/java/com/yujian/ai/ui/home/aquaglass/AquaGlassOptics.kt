package com.yujian.ai.ui.home.aquaglass

import android.graphics.Bitmap
import android.graphics.BitmapShader
import android.graphics.BlendMode
import android.graphics.Canvas
import android.graphics.ColorSpace
import android.graphics.HardwareRenderer
import android.graphics.Matrix
import android.graphics.Paint
import android.graphics.PixelFormat
import android.graphics.Rect
import android.graphics.RenderNode
import android.graphics.RuntimeShader
import android.graphics.Shader
import android.hardware.HardwareBuffer
import android.media.Image
import android.media.ImageReader
import android.os.Build
import androidx.annotation.RequiresApi
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.asAndroidBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.drawIntoCanvas
import androidx.compose.ui.graphics.nativeCanvas
import java.util.concurrent.Executors
import java.util.concurrent.atomic.AtomicInteger

@RequiresApi(33)
internal object AquaGlassRawBinding {
    fun linearBitmapShader(bitmap: Bitmap): BitmapShader =
        BitmapShader(bitmap, Shader.TileMode.CLAMP, Shader.TileMode.CLAMP).apply {
            filterMode = BitmapShader.FILTER_MODE_LINEAR
        }

    fun bindRaw(shader: RuntimeShader, uniform: String, bitmap: Bitmap): Boolean = runCatching {
        shader.setInputBuffer(uniform, linearBitmapShader(bitmap))
        true
    }.getOrDefault(false)
}

/**
 * Offscreen GPU rasterizer backed by HardwareRenderer + RenderNode + ImageReader.
 * Never attempts RuntimeShader on a software Canvas(Bitmap).
 */
@RequiresApi(33)
internal object HardwareShaderRasterizer {
    data class RenderResult(
        val bitmap: Bitmap?,
        val error: String? = null,
    )

    fun hasNonTransparentPixels(bitmap: Bitmap): Boolean {
        if (bitmap.isRecycled || bitmap.width <= 0 || bitmap.height <= 0) return false
        val stepX = (bitmap.width / 16).coerceAtLeast(1)
        val stepY = (bitmap.height / 16).coerceAtLeast(1)
        for (y in 0 until bitmap.height step stepY) {
            for (x in 0 until bitmap.width step stepX) {
                if ((bitmap.getPixel(x, y) ushr 24) > 0) return true
            }
        }
        return false
    }

    fun render(width: Int, height: Int, paint: Paint, label: String): RenderResult {
        if (width <= 0 || height <= 0) return RenderResult(null, "invalid_size:${width}x$height")
        val gpuAttempt = runCatching {
            renderWithReader(
                width = width,
                height = height,
                paint = paint,
                label = label,
                reader = ImageReader.newInstance(
                    width,
                    height,
                    PixelFormat.RGBA_8888,
                    2,
                    HardwareBuffer.USAGE_GPU_SAMPLED_IMAGE or HardwareBuffer.USAGE_GPU_COLOR_OUTPUT,
                ),
            )
        }
        val first = gpuAttempt.getOrNull()
        if (first?.bitmap != null) return first

        // Driver fallback: 4-arg ImageReader supports Image.planes[0] CPU readback when HardwareBuffer
        // wrapping is restricted on some vendor GPUs / emulators.
        val cpuFallbackAttempt = runCatching {
            renderWithReader(
                width = width,
                height = height,
                paint = paint,
                label = label,
                reader = ImageReader.newInstance(width, height, PixelFormat.RGBA_8888, 2),
            )
        }
        return cpuFallbackAttempt.getOrElse { fallbackErr ->
            RenderResult(
                null,
                "gpu_error=${first?.error ?: gpuAttempt.exceptionOrNull()?.message}; " +
                    "fallback_error=${fallbackErr.javaClass.simpleName}:${fallbackErr.message}",
            )
        }
    }

    private fun renderWithReader(
        width: Int,
        height: Int,
        paint: Paint,
        label: String,
        reader: ImageReader,
    ): RenderResult {
        var renderer: HardwareRenderer? = null
        var node: RenderNode? = null
        var image: Image? = null
        try {
            node = RenderNode(label).apply {
                setPosition(0, 0, width, height)
                val canvas = beginRecording(width, height)
                canvas.drawRect(0f, 0f, width.toFloat(), height.toFloat(), paint)
                endRecording()
            }
            renderer = HardwareRenderer().apply {
                isOpaque = true
                setSurface(reader.surface)
                setContentRoot(node)
                start()
            }
            val syncStatus = renderer.createRenderRequest()
                .setWaitForPresent(true)
                .syncAndDraw()
            if (syncStatus != HardwareRenderer.SYNC_OK &&
                syncStatus != HardwareRenderer.SYNC_REDRAW_REQUESTED
            ) {
                return RenderResult(null, "syncAndDraw_status=$syncStatus")
            }
            image = reader.acquireLatestImage() ?: reader.acquireNextImage()
                ?: return RenderResult(null, "acquireLatestImage_null")

            val hwBmp = runCatching {
                image.hardwareBuffer?.use { hb ->
                    Bitmap.wrapHardwareBuffer(hb, ColorSpace.get(ColorSpace.Named.SRGB))?.let { wrapped ->
                        try {
                            wrapped.copy(Bitmap.Config.ARGB_8888, false)
                        } finally {
                            wrapped.recycle()
                        }
                    }
                }
            }.getOrNull()
            val out = hwBmp ?: readImagePlanesToArgb8888(image, width, height)
                ?: return RenderResult(null, "pixel_extract_null")

            if (!hasNonTransparentPixels(out)) {
                out.recycle()
                return RenderResult(null, "rendered_bitmap_all_transparent")
            }
            return RenderResult(out, null)
        } finally {
            runCatching { image?.close() }
            runCatching { node?.discardDisplayList() }
            runCatching { renderer?.destroy() }
            runCatching { reader.close() }
        }
    }

    private fun readImagePlanesToArgb8888(image: Image, width: Int, height: Int): Bitmap? {
        val planes = image.planes
        if (planes.isEmpty()) return null
        val plane = planes[0]
        val buffer = plane.buffer ?: return null
        val pixelStride = plane.pixelStride
        val rowStride = plane.rowStride
        if (pixelStride < 4) return null
        val pixels = IntArray(width * height)
        val rowBytes = ByteArray(rowStride)
        buffer.rewind()
        for (y in 0 until height) {
            val remaining = buffer.remaining()
            val toRead = minOf(rowStride, remaining)
            if (toRead <= 0) break
            buffer.get(rowBytes, 0, toRead)
            for (x in 0 until width) {
                val idx = x * pixelStride
                if (idx + 3 >= toRead) break
                val r = rowBytes[idx].toInt() and 0xFF
                val g = rowBytes[idx + 1].toInt() and 0xFF
                val b = rowBytes[idx + 2].toInt() and 0xFF
                val a = rowBytes[idx + 3].toInt() and 0xFF
                pixels[y * width + x] = (a shl 24) or (r shl 16) or (g shl 8) or b
            }
        }
        return Bitmap.createBitmap(pixels, width, height, Bitmap.Config.ARGB_8888)
    }
}

internal data class OpticsLayerResult(
    val layer: String,
    val drawn: Boolean,
    val reason: String,
)

/**
 * A B0 owner that can drop its cached background snapshot on memory pressure.
 *
 * Extracted as an interface so [AquaGlassB0Registry]'s concurrency contract can be unit tested
 * without constructing the API 33-only RuntimeShader program.
 */
internal fun interface AquaGlassB0Releasable {
    /**
     * Drops references to the currently published B0 bitmap/shader. Implementations must NOT
     * recycle bitmaps that may still be referenced by an in-flight frame, BitmapShader or
     * transition; the last native/GC owner releases the pixels.
     *
     * @return true when a published B0 generation or in-flight materialisation was invalidated;
     *   false when this call was an idempotent no-op for an already-released generation.
     */
    fun releaseB0(): Boolean
}

/** Result of one [AquaGlassB0Registry.releaseAll] pass, for logs and injection tests. */
internal data class AquaGlassB0ReleaseResult(
    val liveTargets: Int,
    val released: Int,
    val noOp: Int,
    val failures: Int,
)

/**
 * R3-01 / KF00 V2.3 B00: weak registry of live background programs, so `releaseForLowMemory` can
 * drop every B0 reference in the process without the store having to know which composition
 * created it.
 *
 * Concurrency contract (regression for the CMS-AL20 crash):
 *  - the backing store is a plain mutable list guarded by [lock]; it is never mutated through a
 *    CopyOnWriteArrayList iterator (whose `remove()` throws UnsupportedOperationException);
 *  - dead weak references are purged and the live strong-reference snapshot is taken UNDER the
 *    lock, then every release callback runs OUTSIDE the lock so a callback that re-registers (or
 *    triggers initialisation) cannot ConcurrentModificationException or deadlock;
 *  - a target registered from inside a release callback is retained for the NEXT pass rather than
 *    released re-entrantly;
 *  - identity dedupe: the same instance is never held twice even if `init`/register runs twice;
 *  - one failing target never aborts the pass: dead refs were already purged and every remaining
 *    live target is still released; failures are counted and reported, never swallowed as a skip
 *    of the cleanup itself.
 */
internal object AquaGlassB0Registry {
    private val lock = Any()
    private val targets = mutableListOf<java.lang.ref.WeakReference<AquaGlassB0Releasable>>()

    fun register(target: AquaGlassB0Releasable) {
        synchronized(lock) {
            if (targets.none { it.get() === target }) {
                targets.add(java.lang.ref.WeakReference(target))
            }
        }
    }

    fun releaseAll(): AquaGlassB0ReleaseResult {
        // Purge + snapshot atomically. Strong refs keep every target alive for this pass even if
        // the only other reference (a composition) is disappearing concurrently.
        val snapshot: List<AquaGlassB0Releasable> = synchronized(lock) {
            val alive = ArrayList<AquaGlassB0Releasable>(targets.size)
            val iterator = targets.iterator()
            while (iterator.hasNext()) {
                val target = iterator.next().get()
                if (target == null) {
                    iterator.remove()
                } else {
                    alive.add(target)
                }
            }
            alive
        }

        var released = 0
        var noOp = 0
        var failures = 0
        for (target in snapshot) {
            try {
                if (target.releaseB0()) released++ else noOp++
            } catch (t: Throwable) {
                // Cleanup of the registry itself already happened above; keep releasing the rest
                // instead of aborting the whole low-memory pass on one bad program.
                failures++
                runCatching {
                    AquaBackgroundDiagnosticHub.onDrawFailure("B0 release failed: ${t.message}")
                }
            }
        }
        return AquaGlassB0ReleaseResult(snapshot.size, released, noOp, failures)
    }

    /** Number of still-reachable registrations (dead refs purged first). Test/diagnostic use. */
    fun liveCount(): Int = synchronized(lock) {
        val iterator = targets.iterator()
        while (iterator.hasNext()) {
            if (iterator.next().get() == null) iterator.remove()
        }
        targets.size
    }

    /** Test-only: drop all registrations. */
    fun clearForTest() = synchronized(lock) { targets.clear() }

    /** Test-only: insert an arbitrary (e.g. already cleared) weak reference deterministically. */
    internal fun registerReferenceForTest(ref: java.lang.ref.WeakReference<AquaGlassB0Releasable>) {
        synchronized(lock) { targets.add(ref) }
    }
}

@RequiresApi(33)
internal class AquaGlassBackgroundProgram(
    private val source: String,
    focus: Bitmap? = null,
) : AquaGlassB0Releasable {
    private val focusInput = focus?.let {
        BitmapShader(it, Shader.TileMode.REPEAT, Shader.TileMode.REPEAT).apply {
            filterMode = BitmapShader.FILTER_MODE_LINEAR
        }
    }
    private var lift = 0f
    private var landing = 0f
    private var boundMaps: AquaGlassFrozenMaps? = null

    /** A non-null result from draw() can also be a clean plate or the live shader. */
    fun hasViewportSnapshot(viewport: Size): Boolean =
        b0Shader != null && b0W == viewport.width.toInt() && b0H == viewport.height.toInt()

    fun isMaterialised(result: Shader?): Boolean = result != null && result === b0Shader

    private val shader = RuntimeShader(source)
    private val paint = Paint().apply {
        isAntiAlias = false
        shader = this@AquaGlassBackgroundProgram.shader
    }

    init {
        AquaGlassB0Registry.register(this)
        runCatching {
            AquaBackgroundDiagnosticHub.attachProgram(this)
            AquaBackgroundDiagnosticHub.onProgramCreated(source, this)
        }
    }

    /**
     * Renders a fresh full-resolution GPU B0 snapshot on demand (using an isolated RuntimeShader
     * instance so the Compose RenderThread shader is never mutated concurrently), or copies a
     * verified non-transparent B0 bitmap for diagnostics.
     */
    internal fun copyB0ForDiagnostics(): Bitmap? = runCatching {
        val maps = lastMaps
        val w = lastW
        val h = lastH
        if (maps != null && w > 0 && h > 0) {
            val isolated = createConfiguredPaint(maps, w.toFloat(), h.toFloat(), lastDensity, b0TimeSeconds)
            if (isolated != null) {
                val res = HardwareShaderRasterizer.render(w, h, isolated, "AquaGlassB0Export")
                if (res.bitmap != null) {
                    return@runCatching res.bitmap
                } else {
                    AquaBackgroundDiagnosticHub.onDrawFailure("diagnostic B0 GPU render failed: ${res.error}")
                }
            }
        }
        val current = b0
        if (current == null || current.isRecycled || !HardwareShaderRasterizer.hasNonTransparentPixels(current)) {
            null
        } else {
            current.copy(Bitmap.Config.ARGB_8888, false)
        }
    }.getOrNull()

    companion object {
        private val b0Executor = Executors.newSingleThreadExecutor { r ->
            Thread(r, "AquaGlassB0Worker").apply { isDaemon = true }
        }
        /** R3-01: process-level release of every live B0 snapshot (see [AquaGlassB0Registry]). */
        fun releaseAllB0(): AquaGlassB0ReleaseResult = AquaGlassB0Registry.releaseAll()
    }

    private fun bindMapsTo(targetShader: RuntimeShader, maps: AquaGlassFrozenMaps, reportToHub: Boolean): Boolean {
        focusInput?.let { targetShader.setInputBuffer("uFocus", it) }
        val field = maps.fieldRgb ?: return false
        val sun = maps.sunRgb ?: return false
        val normals = maps.flowNormal ?: return false
        val flow = maps.flowResidual ?: return false
        val fieldBound = AquaGlassRawBinding.bindRaw(targetShader, "uField", field)
        val sunBound = AquaGlassRawBinding.bindRaw(targetShader, "uSun", sun)
        val flowBound = AquaGlassRawBinding.bindRaw(targetShader, "uFlow", flow)
        val normalsBound = AquaGlassRawBinding.bindRaw(targetShader, "uNormals", normals)
        if (reportToHub) {
            AquaBackgroundDiagnosticHub.onInputBound("uField", fieldBound)
            AquaBackgroundDiagnosticHub.onInputBound("uSun", sunBound)
            AquaBackgroundDiagnosticHub.onInputBound("uFlow", flowBound)
            AquaBackgroundDiagnosticHub.onInputBound("uNormals", normalsBound)
        }
        return fieldBound && sunBound && flowBound && normalsBound
    }

    private fun createConfiguredPaint(
        maps: AquaGlassFrozenMaps,
        widthPx: Float,
        heightPx: Float,
        density: Float,
        timeSeconds: Float,
        lift: Float = this.lift,
        landing: Float = this.landing,
    ): Paint? = runCatching {
        val offscreenShader = RuntimeShader(source)
        if (!bindMapsTo(offscreenShader, maps, reportToHub = false)) return@runCatching null
        offscreenShader.setFloatUniform("uViewportPx", widthPx, heightPx)
        offscreenShader.setFloatUniform("uDensity", density)
        offscreenShader.setFloatUniform("uTime", timeSeconds)
        if (focusInput != null) offscreenShader.setFloatUniform("uHandoff", lift, landing)
        Paint().apply {
            isAntiAlias = false
            shader = offscreenShader
        }
    }.getOrNull()

    private var refreshSnapshotOnDraw = true

    fun configure(
        maps: AquaGlassFrozenMaps,
        viewportPx: Size,
        density: Float,
        timeSeconds: Float,
        refreshSnapshot: Boolean = true,
        lift: Float = 0f,
        landing: Float = 0f,
    ): Boolean {
        if (boundMaps !== maps || focusInput == null) {
            if (!runCatching { bindMapsTo(shader, maps, reportToHub = true) }.getOrDefault(false)) return false
            boundMaps = maps
        }
        this.lift = lift
        this.landing = landing
        paint.shader = shader
        runCatching {
            shader.setFloatUniform("uViewportPx", viewportPx.width, viewportPx.height)
            shader.setFloatUniform("uDensity", density)
            shader.setFloatUniform("uTime", timeSeconds)
            if (focusInput != null) shader.setFloatUniform("uHandoff", lift, landing)
        }.onFailure { return false }
        val w = viewportPx.width.toInt().coerceAtLeast(1)
        val h = viewportPx.height.toInt().coerceAtLeast(1)
        lastMaps = maps
        refreshSnapshotOnDraw = refreshSnapshot
        lastW = w
        lastH = h
        lastDensity = density
        b0TimeSeconds = timeSeconds
        AquaBackgroundDiagnosticHub.onConfigure(maps, w, h, density, timeSeconds)
        return true
    }

    // ---- R2-03A / V6: hardware draw + offscreen GPU materialised B0 --------
    @Volatile private var b0: Bitmap? = null
    @Volatile private var b0Shader: BitmapShader? = null
    @Volatile private var b0W = 0
    @Volatile private var b0H = 0
    @Volatile private var cleanPlateShader: BitmapShader? = null
    @Volatile private var cleanPlateBitmap: Bitmap? = null
    @Volatile private var cleanPlateW = 0
    @Volatile private var cleanPlateH = 0
    @Volatile private var lastMaps: AquaGlassFrozenMaps? = null
    @Volatile private var lastW: Int = 0
    @Volatile private var lastH: Int = 0
    @Volatile private var lastDensity: Float = 1f
    private val b0Generation = AtomicInteger(0)
    @Volatile private var asyncRefreshInFlight = false
    @Volatile private var lastAsyncRefreshMs = 0L
    private var lastRequestedW = 0
    private var lastRequestedH = 0
    private var lastRequestedTime = Float.NaN

    /** Frame identity / timestamp / version of the most recently materialised B0. */
    var b0FrameId: Long = -1L; private set
    var b0TimeSeconds: Float = 0f; private set
    var b0RenderPasses: Long = 0L; private set
    val b0Version: String = "agv6-b0-v1"

    internal fun ensureB0(width: Int, height: Int): Bitmap? {
        if (width <= 0 || height <= 0) return null
        val cur = b0
        if (cur != null && b0W == width && b0H == height && !cur.isRecycled) return cur
        // A BitmapShader or an in-flight Compose frame may still hold the previous snapshot.
        // Replace our references and let the last reader release it; never recycle shared pixels.
        val created = runCatching { Bitmap.createBitmap(width, height, Bitmap.Config.ARGB_8888) }.getOrNull() ?: return null
        b0 = created
        b0Shader = AquaGlassRawBinding.linearBitmapShader(created)
        b0W = width; b0H = height
        return created
    }

    private fun scheduleGpuB0Materialisation(width: Int, height: Int, maps: AquaGlassFrozenMaps, density: Float, timeSeconds: Float) {
        val nowMs = android.os.SystemClock.elapsedRealtime()
        if (asyncRefreshInFlight) return
        val sameViewport = lastRequestedW == width && lastRequestedH == height
        if (sameViewport && nowMs - lastAsyncRefreshMs < 450L) return
        if (focusInput != null && sameViewport && b0Shader != null &&
            b0W == width && b0H == height && timeSeconds == lastRequestedTime) return
        lastRequestedW = width
        lastRequestedH = height
        lastRequestedTime = timeSeconds
        val gen = b0Generation.get()
        val liftAtDraw = lift
        val landingAtDraw = landing
        asyncRefreshInFlight = true
        lastAsyncRefreshMs = nowMs
        b0Executor.execute {
            try {
                if (gen != b0Generation.get()) return@execute
                val offscreenPaint = createConfiguredPaint(maps, width.toFloat(), height.toFloat(), density, timeSeconds, liftAtDraw, landingAtDraw)
                    ?: return@execute
                val rendered = HardwareShaderRasterizer.render(width, height, offscreenPaint, "AquaGlassB0Async")
                val bmp = rendered.bitmap ?: return@execute
                if (gen != b0Generation.get()) {
                    bmp.recycle()
                    return@execute
                }
                b0 = bmp
                b0Shader = AquaGlassRawBinding.linearBitmapShader(bmp)
                b0W = width
                b0H = height
            } finally {
                if (focusInput != null) lastAsyncRefreshMs = android.os.SystemClock.elapsedRealtime()
                asyncRefreshInFlight = false
            }
        }
    }

    /**
     * R3-01 / B00: drop this pass's B0 references without recycling them.
     *
     * Generation is advanced so a GPU materialisation that was in flight under the old generation
     * cannot commit afterwards (it recycles its own never-published bitmap). A repeated release
     * for the same already-dropped generation is an idempotent no-op; a B0 published after this
     * call belongs to the new generation and can be released by a later trim.
     *
     * @return true when a published/in-flight B0 generation was actually invalidated.
     */
    override fun releaseB0(): Boolean {
        // Only a published snapshot or an in-flight materialisation owns releasable work. Nulling
        // is idempotent and we never recycle, so a repeated trim after the worker has observed the
        // generation fence is a reported no-op rather than a second release of the same B0 version.
        val hasWork = b0 != null || b0FrameId >= 0L || asyncRefreshInFlight
        if (!hasWork) return false
        b0Generation.incrementAndGet()
        b0 = null
        b0Shader = null
        b0W = 0
        b0H = 0
        b0FrameId = -1L
        return true
    }

    /**
     * Draws the viewport background ONCE per frame directly onto a hardware-accelerated Compose
     * canvas (zero software Canvas(Bitmap) RuntimeShader crash), schedules GPU-materialised B0
     * caching for bubbles, and returns B0's linear BitmapShader (or the active RuntimeShader on
     * frame 0 while async GPU materialisation completes).
     */
    fun draw(scope: DrawScope, viewportPx: Size): Shader? {
        val activeShader = paint.shader ?: return null
        val w = viewportPx.width.toInt().coerceAtLeast(1)
        val h = viewportPx.height.toInt().coerceAtLeast(1)
        var drawn = false
        var hardwareAccelerated = false
        var failureReason: String? = null
        var offscreenBitmap: Bitmap? = null

        scope.drawIntoCanvas { canvas ->
            val native = canvas.nativeCanvas
            hardwareAccelerated = native.isHardwareAccelerated
            if (hardwareAccelerated) {
                runCatching {
                    native.drawRect(0f, 0f, viewportPx.width, viewportPx.height, paint)
                    drawn = true
                }.onFailure {
                    failureReason = "hardware drawRect failed: ${it.message}"
                }
            }
        }

        if (hardwareAccelerated) {
            if (!drawn) {
                AquaBackgroundDiagnosticHub.onDrawFailure(failureReason ?: "hardware drawRect failed")
                return null
            }
            // Readback also occupies RenderThread. Keep the live background and use the
            // existing snapshot/clean plate for bubble refraction during a photo handoff.
            if (refreshSnapshotOnDraw) lastMaps?.let { maps ->
                scheduleGpuB0Materialisation(w, h, maps, lastDensity, b0TimeSeconds)
            }
        } else {
            // Software Canvas (e.g. headless screenshot harness): render via GPU HardwareRenderer;
            // never call Canvas(Bitmap).drawRect with RuntimeShader.
            val offscreen = HardwareShaderRasterizer.render(w, h, paint, "AquaGlassSoftwareHostB0")
            val rendered = offscreen.bitmap
            if (rendered == null) {
                AquaBackgroundDiagnosticHub.onDrawFailure(
                    "software Canvas cannot execute RuntimeShader and offscreen GPU render failed: ${offscreen.error}",
                )
                return null
            }
            offscreenBitmap = rendered
            b0 = rendered
            b0Shader = AquaGlassRawBinding.linearBitmapShader(rendered)
            b0W = w
            b0H = h
            scope.drawIntoCanvas { canvas ->
                canvas.nativeCanvas.drawBitmap(rendered, 0f, 0f, null)
            }
        }

        b0RenderPasses++
        b0FrameId = b0RenderPasses
        AquaBackgroundDiagnosticHub.onDrawSuccess(w, h)
        if (offscreenBitmap != null) return b0Shader
        b0Shader?.takeIf { b0W == w && b0H == h }?.let { return it }
        // R3 must not reuse the shared camera plate, which contains baked-in bubbles.
        if (focusInput != null) return activeShader
        return ensureCleanPlateCoverShader(lastMaps?.cleanPlate, w, h) ?: activeShader
    }

    private fun ensureCleanPlateCoverShader(cleanPlate: Bitmap?, w: Int, h: Int): BitmapShader? {
        if (cleanPlate == null || cleanPlate.isRecycled || cleanPlate.width <= 0 || cleanPlate.height <= 0) {
            return null
        }
        val existing = cleanPlateShader
        if (existing != null && cleanPlateBitmap === cleanPlate && cleanPlateW == w && cleanPlateH == h) {
            return existing
        }
        val shader = AquaGlassRawBinding.linearBitmapShader(cleanPlate)
        val scale = maxOf(w.toFloat() / cleanPlate.width.toFloat(), h.toFloat() / cleanPlate.height.toFloat())
        val dx = (w - cleanPlate.width * scale) * 0.5f
        val dy = (h - cleanPlate.height * scale) * 0.5f
        shader.setLocalMatrix(Matrix().apply {
            setScale(scale, scale)
            postTranslate(dx, dy)
        })
        cleanPlateShader = shader
        cleanPlateBitmap = cleanPlate
        cleanPlateW = w
        cleanPlateH = h
        return shader
    }

    val inputShader: Shader? get() = paint.shader
}

@RequiresApi(33)
internal class AquaGlassBubbleProgram(source: String) {
    private val shader = RuntimeShader(source)
    private val paint = Paint().apply { isAntiAlias = true }

    // The material, transmission and normal maps are invariant for each depth.
    private var boundMaps: AquaGlassFrozenMaps? = null
    private var boundDepth: BubbleDepth? = null

    init {
        paint.shader = shader
    }

    fun bind(
        maps: AquaGlassFrozenMaps,
        depth: BubbleDepth,
        background: Shader?,
        centerPx: Offset,
        radiusPx: Float,
        refractPx: Float,
        fade: Float,
    ): Boolean {
        val normal = maps.bubbleNormal[depth] ?: return false
        val material = maps.bubbleMaterial[depth] ?: return false
        val transmission = maps.bubbleTransmission[depth] ?: return false
        val bg = background ?: return false
        return runCatching {
            shader.setInputShader("uBackground", bg)
            if (boundMaps !== maps || boundDepth != depth) {
                if (!AquaGlassRawBinding.bindRaw(shader, "uMaterial", material)) return false
                if (!AquaGlassRawBinding.bindRaw(shader, "uNormal", normal)) return false
                if (!AquaGlassRawBinding.bindRaw(shader, "uTransmissionDark", transmission)) return false
                boundMaps = maps
                boundDepth = depth
            }
            shader.setFloatUniform("uCenterPx", centerPx.x, centerPx.y)
            shader.setFloatUniform("uRadiusPx", radiusPx)
            shader.setFloatUniform("uRefractPx", refractPx)
            shader.setFloatUniform("uFade", fade)
            true
        }.getOrDefault(false)
    }

    fun draw(scope: DrawScope, rect: androidx.compose.ui.geometry.Rect): Boolean = runCatching {
        scope.drawIntoCanvas { canvas ->
            canvas.nativeCanvas.drawRect(rect.left, rect.top, rect.right, rect.bottom, paint)
        }
        true
    }.getOrDefault(false)
}

/** Result of composing the card's optical layers offscreen (before text). */
internal data class CardLayerResult(
    /** C1: C0 + wave (shader or frozen fallback). Null only when there is no C0 at all. */
    val c1: Bitmap?,
    val wave: OpticsLayerResult,
    val frameShaderReady: Boolean,
)

@RequiresApi(33)
internal class AquaGlassCardPrograms(waveSource: String, frameSource: String) {
    private val waveShader = RuntimeShader(waveSource)
    private val frameShader = RuntimeShader(frameSource)
    private val wavePaint = Paint().apply { shader = waveShader; isAntiAlias = true }

    /** R3-13c: strength (0..255) of the program wave panel mixed over the frozen panel. */
    private val waveOverlayAlpha = 140

    private val framePaint = Paint().apply { shader = frameShader; isAntiAlias = true }

    /**
     * C0 -> C1. The wave shader reads C0 as `uUnder` and only writes inside its own panel rect.
     * If the wave shader cannot bind/draw, the frozen RGBA wave map is composited into C1 instead,
     * so the frame layer always receives a C1 that contains the panel (shader or fallback).
     */
    fun composeWave(
        c0: Bitmap,
        maps: AquaGlassFrozenMaps,
        panelOriginPx: Offset,
        panelSizePx: Size,
        refractPx: Float,
        blurPx: Float,
    ): CardLayerResult {
        val c1 = runCatching { c0.copy(Bitmap.Config.ARGB_8888, true) }.getOrNull()
            ?: return CardLayerResult(null, OpticsLayerResult("wave", false, "C1_ALLOC_FAILED"), false)
        val canvas = Canvas(c1)
        val result = runCatching {
            val material = maps.waveMaterial
            val normal = maps.waveNormal
            val depth = maps.waveDepth
            if (material == null || normal == null || depth == null) {
                OpticsLayerResult("wave", false, "WAVE_MAP_MISSING")
            } else if (!canvas.isHardwareAccelerated) {
                // R3-12 (measured root cause): RuntimeShader is a HardwareRenderer feature. C0 -> C1 is a
                // software Bitmap canvas, so every attempt threw
                // "Software rendering doesn't support RuntimeShader" once per frame and the panel only ever
                // showed the frozen map. Detect the platform limit up front: no per-frame exception, and the
                // evidence line states the real reason instead of a generic EXCEPTION.
                OpticsLayerResult("wave", false, "SOFTWARE_CANVAS_NO_RUNTIME_SHADER")
            } else {
                // R3-11: BitmapShader rejects a HARDWARE bitmap with IllegalArgumentException, which
                // silently killed the whole wave panel (log: wave=false/EXCEPTION:IllegalArgumentException)
                // while the frame stage still bound, so the hero shipped without its glass panel.
                // The shader input must be a software bitmap; fall back to the C0 snapshot itself
                // when it already is one.
                val under = if (c0.config == Bitmap.Config.HARDWARE) {
                    runCatching { c0.copy(Bitmap.Config.ARGB_8888, false) }.getOrNull()
                } else {
                    c0
                }
                if (under == null) {
                    OpticsLayerResult("wave", false, "UUNDER_SOFTWARE_COPY_FAILED")
                } else {
                    waveShader.setInputShader("uUnder", BitmapShader(under, Shader.TileMode.CLAMP, Shader.TileMode.CLAMP))
                    if (!AquaGlassRawBinding.bindRaw(waveShader, "uWaveMaterial", material)) {
                        return@runCatching OpticsLayerResult("wave", false, "RAW_BIND_FAILED:uWaveMaterial")
                    }
                    if (!AquaGlassRawBinding.bindRaw(waveShader, "uWaveNormal", normal)) {
                        return@runCatching OpticsLayerResult("wave", false, "RAW_BIND_FAILED:uWaveNormal")
                    }
                    if (!AquaGlassRawBinding.bindRaw(waveShader, "uWaveDepth", depth)) {
                        return@runCatching OpticsLayerResult("wave", false, "RAW_BIND_FAILED:uWaveDepth")
                    }
                    waveShader.setFloatUniform("uPanelOrigin", panelOriginPx.x, panelOriginPx.y)
                    waveShader.setFloatUniform("uPanelSize", panelSizePx.width, panelSizePx.height)
                    waveShader.setFloatUniform("uRefractPx", refractPx)
                    waveShader.setFloatUniform("uBlurPx", blurPx)
                    canvas.drawRect(
                        panelOriginPx.x,
                        panelOriginPx.y,
                        panelOriginPx.x + panelSizePx.width,
                        panelOriginPx.y + panelSizePx.height,
                        wavePaint,
                    )
                    OpticsLayerResult("wave", true, "SHADER:c0=${c0.config}")
                }
            }
        }.getOrElse { OpticsLayerResult("wave", false, "EXCEPTION:${it.javaClass.simpleName}:${it.message}") }

        if (!result.drawn) {
            // Single fallback draw into C1 — the shader path did not draw anything this frame.
            maps.waveFallback?.let { fallback ->
                runCatching {
                    val dst = Rect(
                        panelOriginPx.x.toInt(),
                        panelOriginPx.y.toInt(),
                        (panelOriginPx.x + panelSizePx.width).toInt(),
                        (panelOriginPx.y + panelSizePx.height).toInt(),
                    )
                    canvas.drawBitmap(fallback, null, dst, null)
                }
            }
        }
        return CardLayerResult(c1, result, frameShaderReady = true)
    }

    /** Builds and binds the frame shader against C1. Returns null when binding fails. */
    fun prepareFrame(maps: AquaGlassFrozenMaps, c1: Bitmap, sizePx: Size, refractPx: Float): Boolean = runCatching {
        val material = maps.frameMaterial ?: return false
        val normal = maps.frameNormal ?: return false
        val tint = maps.frameTint ?: return false
        frameShader.setInputShader("uUnder", BitmapShader(c1, Shader.TileMode.CLAMP, Shader.TileMode.CLAMP))
        if (!AquaGlassRawBinding.bindRaw(frameShader, "uFrameMaterial", material)) return false
        if (!AquaGlassRawBinding.bindRaw(frameShader, "uFrameNormal", normal)) return false
        if (!AquaGlassRawBinding.bindRaw(frameShader, "uFrameTint", tint)) return false
        frameShader.setFloatUniform("uSize", sizePx.width, sizePx.height)
        frameShader.setFloatUniform("uRefractPx", refractPx)
        true
    }.getOrDefault(false)

    /**
     * R3-13: binds the wave program for the *hardware* Compose canvas.
     *
     * `RuntimeShader` is a HardwareRenderer feature. C0 -> C1 is a software Bitmap canvas, so the wave
     * program can never draw there (measured: "Software rendering doesn't support RuntimeShader"). The
     * frame program already draws on the Compose canvas, which is hardware accelerated; drawing the wave
     * the same way is what actually produces the frozen curved panel with photo refraction underneath.
     */
    fun prepareWaveHardware(
        maps: AquaGlassFrozenMaps,
        under: Bitmap,
        panelOriginPx: Offset,
        panelSizePx: Size,
        refractPx: Float,
        blurPx: Float,
    ): Boolean = runCatching {
        val material = maps.waveMaterial ?: return false
        val normal = maps.waveNormal ?: return false
        val depth = maps.waveDepth ?: return false
        val input = if (under.config == Bitmap.Config.HARDWARE) {
            runCatching { under.copy(Bitmap.Config.ARGB_8888, false) }.getOrNull()
        } else {
            under
        } ?: return false
        // R3-13b: measured regression — drawing the panel with BlendMode.SRC replaced the frozen map,
        // which also removed its highlight layer (hero_panel SSIM 0.586 -> 0.539, luma 202.7 -> 186.6).
        // Compositing the program *over* the frozen base keeps the master highlight and adds the real
        // curved refraction on top, so the panel gains structure without losing the frozen look.
        wavePaint.blendMode = BlendMode.SRC_OVER
        // R3-13c: full-strength compositing pushed hero_panel away from the master (SSIM 0.586 -> 0.571).
        // The refraction structure is what must be visible, not the shader's own tone, so the program
        // layer is mixed at about half strength on top of the frozen panel.
        wavePaint.alpha = waveOverlayAlpha
        waveShader.setInputShader("uUnder", BitmapShader(input, Shader.TileMode.CLAMP, Shader.TileMode.CLAMP))
        if (!AquaGlassRawBinding.bindRaw(waveShader, "uWaveMaterial", material)) return false
        if (!AquaGlassRawBinding.bindRaw(waveShader, "uWaveNormal", normal)) return false
        if (!AquaGlassRawBinding.bindRaw(waveShader, "uWaveDepth", depth)) return false
        waveShader.setFloatUniform("uPanelOrigin", panelOriginPx.x, panelOriginPx.y)
        waveShader.setFloatUniform("uPanelSize", panelSizePx.width, panelSizePx.height)
        waveShader.setFloatUniform("uRefractPx", refractPx)
        waveShader.setFloatUniform("uBlurPx", blurPx)
        true
    }.getOrDefault(false)

    /**
     * Draws the wave panel on the hardware canvas with `BlendMode.SRC`, so it replaces the frozen wave
     * map already composited into C1 instead of blending on top of it (one panel output, not two).
     */
    fun drawWaveHardware(scope: DrawScope, panelOriginPx: Offset, panelSizePx: Size): Boolean = runCatching {
        scope.drawIntoCanvas { canvas ->
            canvas.nativeCanvas.drawRect(
                panelOriginPx.x,
                panelOriginPx.y,
                panelOriginPx.x + panelSizePx.width,
                panelOriginPx.y + panelSizePx.height,
                wavePaint,
            )
        }
        true
    }.getOrDefault(false)

    /** Draws the frame over C1 once; returns false on any failure so the caller can fall back. */
    fun drawFrame(scope: DrawScope, sizePx: Size): Boolean = runCatching {
        scope.drawIntoCanvas { canvas ->
            canvas.nativeCanvas.drawRect(0f, 0f, sizePx.width, sizePx.height, framePaint)        }
        true
    }.getOrDefault(false)
}

/** Reference refraction values from `Android.md` / shader bindings, in reference px. */
internal const val WAVE_REFRACT_REF_PX = 3.2f
internal const val WAVE_BLUR_REF_PX = 5.0f
internal const val FRAME_REFRACT_REF_PX = 2.4f

/** Frozen RGBA fallbacks, drawn when a program is unavailable. */
internal fun DrawScope.drawFrozenMap(bitmap: Bitmap?, widthPx: Float, heightPx: Float, left: Float = 0f, top: Float = 0f) {
    if (bitmap == null || widthPx <= 0f || heightPx <= 0f) return
    drawImage(
        image = bitmap.asImageBitmap(),
        srcOffset = androidx.compose.ui.unit.IntOffset.Zero,
        srcSize = androidx.compose.ui.unit.IntSize(bitmap.width, bitmap.height),
        dstOffset = androidx.compose.ui.unit.IntOffset(left.toInt(), top.toInt()),
        dstSize = androidx.compose.ui.unit.IntSize(widthPx.toInt().coerceAtLeast(1), heightPx.toInt().coerceAtLeast(1)),
    )
}

/** Snapshot bitmap for the card under-layer; `null` means "shader path not ready". */
internal fun androidx.compose.ui.graphics.ImageBitmap.toAndroidBitmapOrNull(): Bitmap? =
    runCatching { asAndroidBitmap() }.getOrNull()
