package com.example.waterworld.host

import android.content.Context
import com.example.waterworld.WaterWorldAssetStaging
import com.example.waterworld.transition.DemoSpeciesCatalog
import com.example.waterworld.transition.OrbGlyphGlyphMaskPrewarmCache
import com.example.waterworld.transition.OrbGlyphVisualExecutionResources
import com.yujian.ai.waterlight.BuildConfig
import org.json.JSONObject
import java.io.File
import java.util.concurrent.Callable
import java.util.LinkedHashMap
import java.util.concurrent.LinkedBlockingQueue
import java.util.concurrent.ThreadPoolExecutor
import java.util.concurrent.TimeUnit
import java.util.concurrent.Executors

/** Process-owned CPU asset prewarm; Orb and Glyph failures stay independent. */
object WaterWorldProductionPreloader {
    private const val MAX_ATTEMPTS = 2
    private const val APPLICATION_PRELOAD_CYCLE = "application-start"
    private const val TEST_RESOURCE_VERSION = "water-world-preload-test-v1"
    private const val TEST_CYCLE = "preloader-test-cycle"
    private const val CRUCIAN_SPECIES_KEY = "crucian_carp"

    private val orbExecutor = Executors.newSingleThreadExecutor { runnable ->
        Thread(runnable, "yujian-tab3-orb-prewarm").apply { isDaemon = true }
    }
    private val glyphExecutor = Executors.newSingleThreadExecutor { runnable ->
        Thread(runnable, "yujian-tab3-glyph-prewarm").apply { isDaemon = true }
    }
    private val glyphMaskExecutor = Executors.newFixedThreadPool(2) { runnable ->
        Thread(runnable, "yujian-tab3-glyph-mask-prewarm").apply { isDaemon = true }
    }
    private val evidenceCopyExecutor = ThreadPoolExecutor(
        1,
        1,
        0L,
        TimeUnit.MILLISECONDS,
        LinkedBlockingQueue(8),
        { runnable -> Thread(runnable, "yujian-tab3-evidence-copy").apply { isDaemon = true } },
        ThreadPoolExecutor.AbortPolicy(),
    )

    @Volatile private var orbTestTask: Callable<Any>? = null
    @Volatile private var glyphTestTask: Callable<Any>? = null
    @Volatile private var orbSlot = newOrbSlot()
    @Volatile private var glyphSlot = newGlyphSlot()

    /** Starts both CPU asset preloads from Application.onCreate without blocking the caller. */
    @JvmStatic
    fun startPreload(context: Context) {
        schedulePreload(context.applicationContext, APPLICATION_PRELOAD_CYCLE)
    }

    private fun schedulePreload(context: Context?, cycleId: String) {
        val version = context?.let(::resourceVersion) ?: TEST_RESOURCE_VERSION
        val currentOrbSlot = orbSlot
        currentOrbSlot.request(version, cycleId, orbExecutor) {
            val fake = orbTestTask
            if (fake != null) {
                @Suppress("UNCHECKED_CAST")
                fake.call() as WaterWorldAssetStaging.StagedScene
            } else {
                WaterWorldAssetStaging.stageAndLoad(requireNotNull(context))
            }
        }
        val currentGlyphSlot = glyphSlot
        currentGlyphSlot.request(version, cycleId, glyphExecutor) {
            val fake = glyphTestTask
            if (fake != null) {
                @Suppress("UNCHECKED_CAST")
                fake.call() as WaterWorldGlyphCpuAssets
            } else {
                loadGlyphCpuAssets(requireNotNull(context))
            }
        }
    }

    /** P0-03 test seam; test tasks still pass through the production single-flight slots. */
    internal fun installSchedulersForTest(
        orb: Callable<Any>,
        glyph: Callable<Any>,
    ) {
        orbTestTask = orb
        glyphTestTask = glyph
        orbSlot = newOrbSlot()
        glyphSlot = newGlyphSlot()
    }

    internal fun startPreloadUnchecked(context: Context?) {
        schedulePreload(context?.applicationContext, TEST_CYCLE)
    }

    internal fun previewStateForTest(): PreloadState {
        val orb = orbSlot.snapshot()
        val glyph = glyphSlot.snapshot()
        return PreloadState(
            orbAttempts = orb.attemptsInCycle,
            glyphAttempts = glyph.attemptsInCycle,
            orbFutureScheduled = orb.loading || orb.ready || orb.attemptsInCycle > 0,
            glyphFutureScheduled = glyph.loading || glyph.ready || glyph.attemptsInCycle > 0,
            orbFutureIdentity = orb.futureIdentity,
            glyphFutureIdentity = glyph.futureIdentity,
        )
    }

    internal fun awaitOrbSceneForTest(): Any? = awaitTestStage(orbStage = true)

    internal fun awaitGlyphForTest(): Any? = awaitTestStage(orbStage = false)

    private fun awaitTestStage(orbStage: Boolean): Any? = if (orbStage) {
        awaitTestSlot(orbSlot, orbExecutor) {
            val fake = orbTestTask ?: error("WATERWORLD_ORB_PRELOAD_NOT_SCHEDULED")
            @Suppress("UNCHECKED_CAST")
            fake.call() as WaterWorldAssetStaging.StagedScene
        }
    } else {
        awaitTestSlot(glyphSlot, glyphExecutor) {
            val fake = glyphTestTask ?: error("WATERWORLD_GLYPH_PRELOAD_NOT_SCHEDULED")
            @Suppress("UNCHECKED_CAST")
            fake.call() as WaterWorldGlyphCpuAssets
        }
    }

    private fun <T> awaitTestSlot(
        slot: ProcessPreloadSlot<T>,
        executor: java.util.concurrent.ExecutorService,
        loader: () -> T,
    ): T {
        repeat(MAX_ATTEMPTS) { attempt ->
            val future = slot.request(TEST_RESOURCE_VERSION, TEST_CYCLE, executor, loader)
            try {
                return future.get()
            } catch (failure: InterruptedException) {
                Thread.currentThread().interrupt()
                throw failure
            } catch (failure: Throwable) {
                if (attempt + 1 >= MAX_ATTEMPTS) {
                    throw unwrapPreloadFailure(failure)
                }
            }
        }
        error("WATERWORLD_PRELOAD_ATTEMPTS_EXHAUSTED")
    }

    internal fun resetForTest() {
        orbTestTask = null
        glyphTestTask = null
        orbSlot = newOrbSlot()
        glyphSlot = newGlyphSlot()
    }

    internal fun preloadSnapshots(): Map<String, ProcessPreloadSlot.Snapshot> = mapOf(
        "orb" to orbSlot.snapshot(),
        "glyph" to glyphSlot.snapshot(),
    )

    /**
     * Public read-only CPU completion status for the P0 startup registry.
     *
     * The Water World scene stage ([orbSlot]) performs all CPU-side staging for both the
     * Orb runtime and the fixed WaterLight resources (meshes, draw bindings, optical
     * config and motion profile). GPU upload is intentionally NOT represented here:
     * shaders/textures/FBOs are only ready after work on the GL thread.
     */
    @JvmStatic
    fun cpuStageStatuses(): Map<String, CpuStageStatus> {
        val orb = orbSlot.snapshot().toCpuStatus(
            stage = ORB_CPU_STAGE,
            sharedCpuOwner = null,
        )
        val waterlight = orbSlot.snapshot().toCpuStatus(
            stage = WATERLIGHT_CPU_STAGE,
            sharedCpuOwner = ORB_CPU_STAGE,
        )
        val glyph = glyphSlot.snapshot().toCpuStatus(
            stage = GLYPH_CPU_STAGE,
            sharedCpuOwner = null,
        )
        return linkedMapOf(
            ORB_CPU_STAGE to orb,
            WATERLIGHT_CPU_STAGE to waterlight,
            GLYPH_CPU_STAGE to glyph,
        )
    }

    private fun ProcessPreloadSlot.Snapshot.toCpuStatus(
        stage: String,
        sharedCpuOwner: String?,
    ): CpuStageStatus {
        // A terminal failure is only reported once the slot is neither loading nor cached.
        val terminalFailure = !ready && !loading && failure != null
        return CpuStageStatus(
            stage = stage,
            ready = ready,
            loading = loading,
            failed = terminalFailure,
            resourceVersion = resourceVersion,
            attempts = attemptsInCycle,
            failure = failure,
            sharedCpuOwner = sharedCpuOwner,
        )
    }

    const val ORB_CPU_STAGE = "ORB_CPU"
    const val WATERLIGHT_CPU_STAGE = "WATERLIGHT_CPU"
    const val GLYPH_CPU_STAGE = "GLYPH_CPU"

    internal data class PreloadState(
        val orbAttempts: Int,
        val glyphAttempts: Int,
        val orbFutureScheduled: Boolean,
        val glyphFutureScheduled: Boolean,
        val orbFutureIdentity: Int,
        val glyphFutureIdentity: Int,
    )

    internal fun awaitOrbScene(
        context: Context,
        attemptCycleId: String = "unscoped-recognition",
        isCancelled: () -> Boolean,
    ): WaterWorldAssetStaging.StagedScene {
        val appContext = context.applicationContext
        startPreload(appContext)
        val version = resourceVersion(appContext)
        val slot = orbSlot
        val scene = awaitSlot(slot, version, attemptCycleId, orbExecutor) {
            WaterWorldAssetStaging.stageAndLoad(appContext)
        }
        check(!isCancelled()) { "WATERWORLD_ORB_PRELOAD_CONSUMER_CANCELLED" }
        return scene
    }

    internal fun awaitGlyphCpuAssets(
        context: Context,
        attemptCycleId: String = "unscoped-recognition",
    ): WaterWorldGlyphCpuAssets {
        val appContext = context.applicationContext
        startPreload(appContext)
        val version = resourceVersion(appContext)
        return awaitSlot(glyphSlot, version, attemptCycleId, glyphExecutor) {
            loadGlyphCpuAssets(appContext)
        }
    }

    private fun <T> awaitSlot(
        slot: ProcessPreloadSlot<T>,
        version: String,
        cycleId: String,
        executor: java.util.concurrent.ExecutorService,
        loader: () -> T,
    ): T {
        var future = slot.request(version, cycleId, executor, loader)
        repeat(MAX_ATTEMPTS) { attempt ->
            try {
                return future.get()
            } catch (failure: InterruptedException) {
                Thread.currentThread().interrupt()
                throw failure
            } catch (failure: Throwable) {
                val cause = unwrapPreloadFailure(failure)
                if (isKnownDeterministicPreloadFailure(cause) || attempt + 1 >= MAX_ATTEMPTS) throw cause
                future = slot.request(version, cycleId, executor, loader)
            }
        }
        error("WATERWORLD_PRELOAD_ATTEMPTS_EXHAUSTED:${slot.snapshot().resourceVersion}")
    }

    internal fun copyEvidenceTreeAsync(
        source: File,
        destination: File,
        onComplete: (String?) -> Unit,
    ) {
        try {
            evidenceCopyExecutor.execute {
                val failure = runCatching {
                    check(source.isDirectory) { "GLYPH_RUNTIME_EVIDENCE_SOURCE_MISSING" }
                    val canonicalSource = source.canonicalFile
                    val canonicalDestination = destination.canonicalFile
                    check(canonicalDestination != canonicalSource) { "GLYPH_RUNTIME_EVIDENCE_SOURCE_EQUALS_DESTINATION" }
                    source.walkTopDown().forEach { from ->
                        val relative = from.relativeTo(source)
                        val target = File(destination, relative.path)
                        check(target.canonicalFile.path.startsWith(canonicalDestination.path + File.separator) || target.canonicalFile == canonicalDestination) {
                            "GLYPH_RUNTIME_EVIDENCE_PATH_ESCAPE"
                        }
                        if (from.isDirectory) {
                            check(target.isDirectory || target.mkdirs()) { "GLYPH_RUNTIME_EVIDENCE_DIRECTORY_CREATE_FAILED" }
                        } else {
                            check(target.parentFile?.isDirectory == true || target.parentFile?.mkdirs() == true) {
                                "GLYPH_RUNTIME_EVIDENCE_PARENT_CREATE_FAILED"
                            }
                            from.inputStream().use { input -> target.outputStream().use { output -> input.copyTo(output) } }
                        }
                    }
                }.exceptionOrNull()
                runCatching { onComplete(failure?.message ?: failure?.javaClass?.simpleName) }
            }
        } catch (failure: Throwable) {
            runCatching { onComplete("GLYPH_RUNTIME_EVIDENCE_QUEUE:${failure.javaClass.simpleName}:${failure.message.orEmpty()}") }
        }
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

    private fun loadGlyphCpuAssets(context: Context): WaterWorldGlyphCpuAssets {
        val startedNs = System.nanoTime()
        val resources = try {
            OrbGlyphVisualExecutionResources.load(context.assets)
        } catch (failure: Throwable) {
            throw WaterWorldPreloadStageFailure("GLYPH_RESOURCE_LOAD", failure)
        }
        val species = try {
            loadProductionSpeciesMap(context).also { result ->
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
        val maskCache = OrbGlyphGlyphMaskPrewarmCache(
            species = productionSpecies,
            maxCachedMasks = productionSpecies.size,
            diskCacheDirectory = File(context.cacheDir, "orb-glyph-mask-cache/v1"),
        )
        maskCache.prewarmAll(
            assets = context.assets,
            authoredStrokes = resources.requireForCrucian(),
            executor = glyphMaskExecutor,
        )
        return WaterWorldGlyphCpuAssets(
            resources = resources,
            speciesByIndex = species,
            maskPrewarmCache = maskCache,
            loadDurationMs = ((System.nanoTime() - startedNs) / 1_000_000L).coerceAtLeast(0L),
        )
    }

    private fun resourceVersion(context: Context): String = "${context.packageName}:${BuildConfig.SOURCE_REVISION}"

    private fun newOrbSlot() = ProcessPreloadSlot<WaterWorldAssetStaging.StagedScene>("water-world-orb", MAX_ATTEMPTS)
    private fun newGlyphSlot() = ProcessPreloadSlot<WaterWorldGlyphCpuAssets>("water-world-glyph", MAX_ATTEMPTS)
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

/** Cross-module read-only receipt for a CPU preload stage; never represents GPU upload. */
data class CpuStageStatus(
    val stage: String,
    val ready: Boolean,
    val loading: Boolean,
    val failed: Boolean,
    val resourceVersion: String?,
    val attempts: Int,
    val failure: String?,
    /** When non-null, this CPU gate is fulfilled by the same loader stage as another gate. */
    val sharedCpuOwner: String?,
)
