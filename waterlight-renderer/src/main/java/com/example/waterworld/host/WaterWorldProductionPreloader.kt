package com.example.waterworld.host

import android.content.Context
import com.example.waterworld.WaterWorldAssetStaging
import com.example.waterworld.transition.DemoSpeciesCatalog
import com.example.waterworld.transition.OrbGlyphGlyphMaskPrewarmCache
import com.example.waterworld.transition.OrbGlyphVisualExecutionResources
import org.json.JSONObject
import java.util.concurrent.ExecutionException
import java.util.concurrent.Future
import java.util.concurrent.Executors

/** Process-owned CPU asset prewarm; Orb and Glyph failures stay independent. */
object WaterWorldProductionPreloader {
    private const val MAX_ATTEMPTS = 2
    private val lock = Any()
    private val orbExecutor = Executors.newSingleThreadExecutor { runnable ->
        Thread(runnable, "yujian-tab3-orb-prewarm").apply { isDaemon = true }
    }
    private val glyphExecutor = Executors.newSingleThreadExecutor { runnable ->
        Thread(runnable, "yujian-tab3-glyph-prewarm").apply { isDaemon = true }
    }
    private val glyphMaskExecutor = Executors.newFixedThreadPool(2) { runnable ->
        Thread(runnable, "yujian-tab3-glyph-mask-prewarm").apply { isDaemon = true }
    }

    private var orbAttempts = 0
    private var glyphAttempts = 0
    private var orbFuture: Future<WaterWorldAssetStaging.StagedScene>? = null
    private var glyphFuture: Future<WaterWorldGlyphCpuAssets>? = null

    /**
     * P0-03 test seam: lets a JVM unit test exercise the scheduling/retry state machine without
     * decoding real Android assets. Production never installs a scheduler (default = real work).
     */
    internal fun installSchedulersForTest(
        orb: java.util.concurrent.Callable<Any>,
        glyph: java.util.concurrent.Callable<Any>,
    ) {
        synchronized(lock) {
            orbTask = orb
            glyphTask = glyph
            orbAttempts = 0
            glyphAttempts = 0
            orbFuture = null
            glyphFuture = null
        }
    }

    /** Test-only entry that bypasses the Context type requirement when a test task is installed. */
    internal fun startPreloadUnchecked(context: Context?) {
        schedulePreload(context?.applicationContext)
    }

    internal fun previewStateForTest(): PreloadState = preloadStateSnapshot()

    internal fun awaitOrbSceneForTest(): Any? = awaitStageForTest(orbStage = true)

    internal fun awaitGlyphForTest(): Any? = awaitStageForTest(orbStage = false)

    private fun awaitStageForTest(orbStage: Boolean): Any? {
        repeat(MAX_ATTEMPTS) { attempt ->
            val future = synchronized(lock) { if (orbStage) orbFuture else glyphFuture }
                ?: error(if (orbStage) "WATERWORLD_ORB_PRELOAD_NOT_SCHEDULED" else "WATERWORLD_GLYPH_PRELOAD_NOT_SCHEDULED")
            try {
                return future.get()
            } catch (failure: InterruptedException) {
                Thread.currentThread().interrupt()
                throw failure
            } catch (failure: Throwable) {
                synchronized(lock) {
                    if (orbStage) { if (orbFuture === future) orbFuture = null }
                    else { if (glyphFuture === future) glyphFuture = null }
                }
                if (attempt + 1 >= MAX_ATTEMPTS) {
                    if (orbStage) throw IllegalStateException("WATERWORLD_ORB_PRELOAD_FAILED", unwrap(failure))
                    throw unwrap(failure)
                }
                schedulePreload(null)
            }
        }
        error("WATERWORLD_PRELOAD_ATTEMPTS_EXHAUSTED")
    }

    internal fun resetForTest() {
        synchronized(lock) {
            orbTask = null
            glyphTask = null
            orbAttempts = 0
            glyphAttempts = 0
            orbFuture = null
            glyphFuture = null
        }
    }

    /** Snapshot of the process-owned prewarm state for P0-03 evidence (no side effects). */
    internal fun preloadStateSnapshot(): PreloadState = synchronized(lock) {
        PreloadState(
            orbAttempts = orbAttempts,
            glyphAttempts = glyphAttempts,
            orbFutureScheduled = orbFuture != null,
            glyphFutureScheduled = glyphFuture != null,
            orbFutureIdentity = orbFuture?.let { System.identityHashCode(it) } ?: 0,
            glyphFutureIdentity = glyphFuture?.let { System.identityHashCode(it) } ?: 0,
        )
    }

    internal data class PreloadState(
        val orbAttempts: Int,
        val glyphAttempts: Int,
        val orbFutureScheduled: Boolean,
        val glyphFutureScheduled: Boolean,
        val orbFutureIdentity: Int,
        val glyphFutureIdentity: Int,
    )

    private var orbTask: java.util.concurrent.Callable<Any>? = null
    private var glyphTask: java.util.concurrent.Callable<Any>? = null

    /** Starts background asset staging from Application.onCreate; never waits on the caller. */
    @JvmStatic
    fun startPreload(context: Context) {
        schedulePreload(context.applicationContext)
    }

    private fun schedulePreload(appContext: Context?) {
        synchronized(lock) {
            if (orbFuture == null && orbAttempts < MAX_ATTEMPTS) {
                orbAttempts++
                val task = orbTask
                orbFuture = orbExecutor.submit<WaterWorldAssetStaging.StagedScene> {
                    if (task != null) task.call() as WaterWorldAssetStaging.StagedScene else WaterWorldAssetStaging.stageAndLoad(requireNotNull(appContext))
                }
            }
            if (glyphFuture == null && glyphAttempts < MAX_ATTEMPTS) {
                glyphAttempts++
                val task = glyphTask
                glyphFuture = glyphExecutor.submit<WaterWorldGlyphCpuAssets> {
                    if (task != null) {
                        task.call() as WaterWorldGlyphCpuAssets
                    } else {
                    val realContext = requireNotNull(appContext)
                    val startedNs = System.nanoTime()
                    val resources = try {
                        OrbGlyphVisualExecutionResources.load(realContext.assets)
                    } catch (failure: Throwable) {
                        throw WaterWorldPreloadStageFailure("GLYPH_RESOURCE_LOAD", failure)
                    }
                    val species = try {
                        loadProductionSpeciesMap(realContext).also { result ->
                            check(result.size == 15 && result.keys == (0 until 15).toSet()) {
                                "PRODUCTION_CLASS_MAP_15_IDENTITY_CONTRACT"
                            }
                        }
                    } catch (failure: Throwable) {
                        throw WaterWorldPreloadStageFailure("PRODUCTION_SPECIES_MAP_LOAD", failure)
                    }
                    val productionSpecies = species.values.sortedBy(WaterWorldGlyphSpeciesIdentity::classIndex).map {
                        DemoSpeciesCatalog.DemoSpecies(it.classIndex, it.speciesKey, it.displayNameZh)
                    }
                    val glyphMaskCache = OrbGlyphGlyphMaskPrewarmCache(
                        species = productionSpecies,
                        maxCachedMasks = productionSpecies.size,
                    )
                    glyphMaskCache.prewarmAll(
                        assets = realContext.assets,
                        authoredStrokes = resources.requireForCrucian(),
                        executor = glyphMaskExecutor,
                    )
                    WaterWorldGlyphCpuAssets(
                        resources = resources,
                        speciesByIndex = species,
                        maskPrewarmCache = glyphMaskCache,
                        loadDurationMs = ((System.nanoTime() - startedNs) / 1_000_000L).coerceAtLeast(0L),
                    )
                    }
                }
            }
        }
    }

    internal fun awaitOrbScene(context: Context, isCancelled: () -> Boolean): WaterWorldAssetStaging.StagedScene {
        startPreload(context)
        repeat(MAX_ATTEMPTS) { attempt ->
            val future = synchronized(lock) { orbFuture }
                ?: error("WATERWORLD_ORB_PRELOAD_NOT_SCHEDULED")
            try {
                val scene = future.get()
                check(!isCancelled()) { "WATERWORLD_ORB_PRELOAD_CONSUMER_CANCELLED" }
                return scene
            } catch (failure: InterruptedException) {
                Thread.currentThread().interrupt()
                throw failure
            } catch (failure: Throwable) {
                synchronized(lock) {
                    if (orbFuture === future) orbFuture = null
                }
                if (attempt + 1 >= MAX_ATTEMPTS) {
                    throw IllegalStateException("WATERWORLD_ORB_PRELOAD_FAILED", unwrap(failure))
                }
                startPreload(context)
            }
        }
        error("WATERWORLD_ORB_PRELOAD_ATTEMPTS_EXHAUSTED")
    }

    internal fun awaitGlyphCpuAssets(context: Context): WaterWorldGlyphCpuAssets {
        startPreload(context)
        repeat(MAX_ATTEMPTS) { attempt ->
            val future = synchronized(lock) { glyphFuture }
                ?: error("WATERWORLD_GLYPH_PRELOAD_NOT_SCHEDULED")
            try {
                return future.get()
            } catch (failure: InterruptedException) {
                Thread.currentThread().interrupt()
                throw failure
            } catch (failure: Throwable) {
                synchronized(lock) {
                    if (glyphFuture === future) glyphFuture = null
                }
                if (attempt + 1 >= MAX_ATTEMPTS) {
                    throw unwrap(failure)
                }
                startPreload(context)
            }
        }
        error("WATERWORLD_GLYPH_PRELOAD_ATTEMPTS_EXHAUSTED")
    }

    internal fun requestGlyphMaskRefill(
        cache: OrbGlyphGlyphMaskPrewarmCache,
        context: Context,
        resources: OrbGlyphVisualExecutionResources,
        speciesKey: String,
    ): Boolean = cache.requestRefill(
        speciesKey = speciesKey,
        assets = context.assets,
        authoredStrokes = if (speciesKey == CRUCIAN_SPECIES_KEY) resources.requireForCrucian() else null,
        executor = glyphMaskExecutor,
    )

    private fun loadProductionSpeciesMap(context: Context): Map<Int, WaterWorldGlyphSpeciesIdentity> {
        val root = JSONObject(context.assets.open("class_map.json").bufferedReader().use { it.readText() })
        val classes = root.getJSONArray("classes")
        val result = LinkedHashMap<Int, WaterWorldGlyphSpeciesIdentity>(classes.length())
        for (index in 0 until classes.length()) {
            val row = classes.getJSONObject(index)
            val classIndex = row.getInt("class_index")
            val item = WaterWorldGlyphSpeciesIdentity(
                classIndex = classIndex,
                speciesKey = row.getString("species_key"),
                displayNameZh = row.getString("common_name_zh"),
            )
            check(item.classIndex == index && item.speciesKey.isNotBlank() && item.displayNameZh.isNotBlank()) {
                "PRODUCTION_CLASS_MAP_ORDER_OR_IDENTITY_INVALID:$index"
            }
            check(result.put(classIndex, item) == null) { "PRODUCTION_CLASS_MAP_DUPLICATE_INDEX:$classIndex" }
        }
        check(result.values.map(WaterWorldGlyphSpeciesIdentity::speciesKey).distinct().size == result.size) {
            "PRODUCTION_CLASS_MAP_DUPLICATE_SPECIES_KEY"
        }
        return result
    }

    private fun unwrap(failure: Throwable): Throwable =
        if (failure is ExecutionException) failure.cause ?: failure else failure

    private const val CRUCIAN_SPECIES_KEY = "crucian_carp"
}

internal class WaterWorldPreloadStageFailure(
    val stage: String,
    cause: Throwable,
) : IllegalStateException("$stage:${cause.message ?: cause.javaClass.simpleName}", cause)

internal data class WaterWorldGlyphCpuAssets(
    val resources: OrbGlyphVisualExecutionResources,
    val speciesByIndex: Map<Int, WaterWorldGlyphSpeciesIdentity>,
    val maskPrewarmCache: OrbGlyphGlyphMaskPrewarmCache,
    val loadDurationMs: Long,
)
