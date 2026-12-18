package com.yujian.ai

import android.app.Application
import android.content.ComponentCallbacks2
import android.util.Log
import com.example.waterworld.host.ProductionGpuReadiness
import com.example.waterworld.host.SceneEngineReadiness
import com.example.waterworld.host.WaterWorldProductionPreloader
import com.yujian.ai.ai.FishRecognitionPipeline
import com.yujian.ai.ai.ModelPrewarmLedger
import com.yujian.ai.ai.startup.EngineGate
import com.yujian.ai.ai.startup.EngineStartupRegistry
import com.yujian.ai.ai.startup.StartupGatePhase
import com.yujian.ai.diagnostics.StartupCrashReporter
import com.yujian.ai.diagnostics.StartupMemoryDiagnostics
import com.yujian.ai.magictouch.runtime.MagicTouchModelReadiness
import com.yujian.ai.magictouch.runtime.MagicTouchRuntimeManager
import com.yujian.ai.network.DebugHttpTrust
import com.yujian.ai.ui.designsystem.lakeglass.releaseLakeGlassAssetCache
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

class YujianApplication : Application() {
    private val applicationScope = CoroutineScope(SupervisorJob() + Dispatchers.IO)

    /**
     * P0 cold-start readiness single source of truth. GPU/scene gates stay QUEUED until
     * their real GL/state owners report completion; object construction never flips a
     * gate to READY (P0-01 attempt generations are enforced by the registry itself).
     */
    val engineStartupRegistry = EngineStartupRegistry()

    lateinit var magicTouchRuntimeManager: MagicTouchRuntimeManager
        private set
    lateinit var recognitionPipeline: FishRecognitionPipeline
        private set

    override fun onCreate() {
        super.onCreate()
        DebugHttpTrust.installIfDebug()
        StartupCrashReporter.install(this)
        StartupMemoryDiagnostics.record("APP_ON_CREATE_BEGIN", "application", generation = 0L)

        engineStartupRegistry.begin(
            EngineGate.APP_READY,
            resourceVersion = packageVersionName(),
        )

        magicTouchRuntimeManager = MagicTouchRuntimeManager(this)
        recognitionPipeline = FishRecognitionPipeline(this)

        // Dispatch every process-owned engine/resource warm-up immediately. Each owner
        // keeps its own single-flight lock, so a later real recognition never creates a
        // second model instance. Every gate is QUEUED first; the real owner reports the
        // LOADING -> READY (or FAILED) transition with measured proof.
        engineStartupRegistry.queue(EngineGate.MAGICTOUCH_READY, "magictouch-runtime")
        engineStartupRegistry.queue(EngineGate.DETECTOR_READY, "detector-tflite-ort")
        engineStartupRegistry.queue(EngineGate.CLASSIFIER_READY, "classifier-tflite-ort")
        engineStartupRegistry.queue(EngineGate.ORB_CPU_READY, "waterworld-orb-cpu")
        engineStartupRegistry.queue(EngineGate.WATERLIGHT_CPU_READY, "waterlight-fixed-cpu")
        engineStartupRegistry.queue(EngineGate.GLYPH_CPU_READY, "glyph-cpu-assets")
        listOf(
            EngineGate.ORB_GPU_READY,
            EngineGate.WATERLIGHT_GPU_READY,
            EngineGate.GLYPH_GPU_READY,
        ).forEach { gate ->
            engineStartupRegistry.queue(gate, "waiting-for-production-gl-context")
        }
        engineStartupRegistry.queue(EngineGate.SCENE_ENGINE_READY, "waiting-for-production-scene-engine")

        magicTouchRuntimeManager.startPreload()
        observeMagicTouchReadiness()

        recognitionPipeline.startPrewarm(applicationScope)
        observePipelineReadiness()

        // Orb/WaterLight/Glyph CPU staging runs on the preloader's bounded daemons;
        // observe real slot completion instead of assuming object construction is READY.
        observeWaterWorldCpuReadiness()

        WaterWorldProductionPreloader.startPreload(this)

        // GPU gates and the scene engine are completed only by their real GL / scene
        // owners through StateFlow snapshots (P1-03: no permanent 250 ms polling).
        observeWaterWorldGpuReadiness()
        observeSceneEngineReadiness()

        engineStartupRegistry.succeed(
            EngineGate.APP_READY,
            resourceVersion = packageVersionName(),
            proof = mapOf(
                "lifecycle" to "APPLICATION_ON_CREATE_COMPLETED",
                "mainThreadBlockingWork" to "dispatch-only",
            ),
        )
        StartupMemoryDiagnostics.record("APP_ON_CREATE_DISPATCHED", "application", generation = 0L)
        logStartup("application onCreate dispatched all CPU/model preloads")
    }

    private fun packageVersionName(): String = runCatching {
        packageManager.getPackageInfo(packageName, 0).versionName
    }.getOrNull() ?: "unknown"

    /** Called once by the production Compose host after it validated the scene controller. */
    fun onSceneControllerValidated(stageCount: Int, totalMinimumVisibleMs: Long) {
        logStartup("scene controller validated stages=$stageCount totalMinVisibleMs=$totalMinimumVisibleMs")
    }

    private fun observeMagicTouchReadiness() {
        applicationScope.launch {
            magicTouchRuntimeManager.state.collect { snapshot ->
                when (snapshot.readiness) {
                    MagicTouchModelReadiness.WARM_READY -> {
                        engineStartupRegistry.succeed(
                            EngineGate.MAGICTOUCH_READY,
                            resourceVersion = snapshot.modelSha256 ?: "model-sha-unexposed",
                            proof = buildMap {
                                put("warmUpMs", snapshot.warmUpMs?.toString() ?: "unreported")
                                put("runtimeInstancesCreated", snapshot.runtimeInstancesCreated.toString())
                                put("runtimeGeneration", snapshot.runtimeGeneration.toString())
                                put("state", snapshot.state.name)
                            },
                        )
                        StartupMemoryDiagnostics.record(
                            "MAGICTOUCH_READY_AFTER",
                            "magictouch",
                            snapshot.runtimeGeneration.toLong(),
                        )
                        logStartup("MagicTouch warm ready")
                    }
                    MagicTouchModelReadiness.FAILED -> {
                        engineStartupRegistry.fail(
                            EngineGate.MAGICTOUCH_READY,
                            snapshot.error ?: "MAGICTOUCH_PREWARM_FAILED",
                            snapshot.modelSha256,
                        )
                        logStartup("MagicTouch failed: ${snapshot.error}")
                    }
                    MagicTouchModelReadiness.RELEASED -> {
                        // P1-04: READY -> RELEASED must really degrade the gate; the old
                        // degrade() call refused to leave READY and left a stale READY.
                        engineStartupRegistry.release(
                            EngineGate.MAGICTOUCH_READY,
                            "RELEASED_UNDER_MEMORY_PRESSURE_OR_SHUTDOWN",
                        )
                        logStartup("MagicTouch released")
                    }
                    MagicTouchModelReadiness.LOADING,
                    MagicTouchModelReadiness.MODEL_LOADED,
                    MagicTouchModelReadiness.WARMING,
                    -> {
                        if (engineStartupRegistry.begin(
                                EngineGate.MAGICTOUCH_READY,
                                snapshot.modelSha256 ?: "magictouch-runtime",
                            )
                        ) {
                            StartupMemoryDiagnostics.record(
                                "MAGICTOUCH_LOAD_BEGIN",
                                "magictouch",
                                snapshot.runtimeGeneration.toLong(),
                            )
                        }
                    }
                    MagicTouchModelReadiness.NOT_STARTED,
                    MagicTouchModelReadiness.RELEASING,
                    -> Unit
                }
            }
        }
    }

    /**
     * P1-01 / P1-04: continuous subscription to the per-model prewarm ledger.
     * QUEUED -> LOADING -> WARM_READY or FAILED / RELEASED are all mapped from the real
     * ledger state; the observer never exits on a terminal aggregate, so a later
     * RELEASED -> LOADING retry automatically opens a new registry attempt.
     */
    private fun observePipelineReadiness() {
        applicationScope.launch {
            recognitionPipeline.modelPrewarmFlow.collect { snapshots ->
                snapshots.forEach { (model, snapshot) ->
                    val gate = when (model) {
                        ModelPrewarmLedger.Model.DETECTOR -> EngineGate.DETECTOR_READY
                        ModelPrewarmLedger.Model.CLASSIFIER -> EngineGate.CLASSIFIER_READY
                    }
                    val version = snapshot.resourceVersion ?: (model.name.lowercase() + "-tflite-ort")
                    when (snapshot.state) {
                        FishRecognitionPipeline.PrewarmState.QUEUED -> {
                            engineStartupRegistry.queue(gate, version)
                        }
                        FishRecognitionPipeline.PrewarmState.LOADING -> {
                            if (engineStartupRegistry.begin(gate, version)) {
                                StartupMemoryDiagnostics.record(
                                    "${model.name}_LOAD_BEGIN",
                                    model.name.lowercase() + "-tflite-ort",
                                    snapshot.attemptGeneration,
                                )
                            }
                        }
                        FishRecognitionPipeline.PrewarmState.MODEL_LOADED,
                        FishRecognitionPipeline.PrewarmState.WARMING,
                        -> {
                            engineStartupRegistry.begin(gate, version)
                        }
                        FishRecognitionPipeline.PrewarmState.WARM_READY -> {
                            val accepted = engineStartupRegistry.succeed(
                                gate,
                                resourceVersion = version,
                                proof = buildMap {
                                    put("prewarmState", "WARM_READY")
                                    put("source", "FishRecognitionPipeline.modelPrewarmFlow")
                                    put("attemptGeneration", snapshot.attemptGeneration.toString())
                                    snapshot.loadStartedAtMs?.let { put("loadStartedAtMs", it.toString()) }
                                    snapshot.loadCompletedAtMs?.let { put("loadCompletedAtMs", it.toString()) }
                                    snapshot.warmupStartedAtMs?.let { put("warmupStartedAtMs", it.toString()) }
                                    snapshot.warmupCompletedAtMs?.let { put("warmupCompletedAtMs", it.toString()) }
                                    snapshot.durationMs?.let { put("durationMs", it.toString()) }
                                },
                            )
                            if (accepted) {
                                StartupMemoryDiagnostics.record(
                                    "${model.name}_WARM_READY_AFTER",
                                    model.name.lowercase() + "-tflite-ort",
                                    snapshot.attemptGeneration,
                                )
                            }
                        }
                        FishRecognitionPipeline.PrewarmState.FAILED -> {
                            engineStartupRegistry.fail(
                                gate,
                                snapshot.failureCode ?: "MODEL_PREWARM_FAILED",
                                version,
                            )
                        }
                        FishRecognitionPipeline.PrewarmState.RELEASED -> {
                            engineStartupRegistry.release(
                                gate,
                                "RELEASED_UNDER_MEMORY_PRESSURE",
                            )
                        }
                        FishRecognitionPipeline.PrewarmState.NOT_STARTED,
                        FishRecognitionPipeline.PrewarmState.RELEASING,
                        -> Unit
                    }
                }
            }
        }
    }

    private fun observeWaterWorldCpuReadiness() {
        applicationScope.launch {
            val mapped = linkedMapOf(
                WaterWorldProductionPreloader.ORB_CPU_STAGE to EngineGate.ORB_CPU_READY,
                WaterWorldProductionPreloader.WATERLIGHT_CPU_STAGE to EngineGate.WATERLIGHT_CPU_READY,
                WaterWorldProductionPreloader.GLYPH_CPU_STAGE to EngineGate.GLYPH_CPU_READY,
            )
            val started = HashSet<EngineGate>()
            val settled = HashSet<EngineGate>()
            var polls = 0
            while (settled.size < mapped.size && polls < WATER_CPU_MAX_POLLS) {
                polls++
                val statuses = runCatching {
                    WaterWorldProductionPreloader.cpuStageStatuses()
                }.getOrDefault(emptyMap())

                mapped.forEach { (stage, gate) ->
                    if (gate in settled) return@forEach
                    val status = statuses[stage] ?: return@forEach
                    val version = status.resourceVersion ?: "waterworld-cpu"
                    when {
                        status.ready -> {
                            val accepted = engineStartupRegistry.succeed(
                                gate,
                                resourceVersion = version,
                                proof = buildMap {
                                    put("source", "WaterWorldProductionPreloader.cpuStageStatuses")
                                    put("attempts", status.attempts.toString())
                                    put("cpuOnly", "true")
                                    put("gpuUploadPending", "true")
                                    status.sharedCpuOwner?.let { put("sharedCpuStage", it) }
                                    if (stage == WaterWorldProductionPreloader.GLYPH_CPU_STAGE) {
                                        put("includes", "glyph_resources,species_map_15,mask_prewarm")
                                    } else {
                                        put("includes", "scene_graph,mesh_bindings,optical_config,motion_profile")
                                    }
                                },
                            )
                            if (accepted) {
                                settled.add(gate)
                                StartupMemoryDiagnostics.record(
                                    "${stage}_READY_AFTER",
                                    stage,
                                    status.attempts.toLong(),
                                )
                                logStartup("$stage CPU ready")
                            }
                        }
                        status.failed -> {
                            engineStartupRegistry.fail(
                                gate,
                                status.failure ?: "WATERWORLD_CPU_PRELOAD_FAILED",
                                version,
                            )
                            settled.add(gate)
                            logStartup("$stage CPU failed: ${status.failure}")
                        }
                        else -> {
                            if (gate !in started) {
                                StartupMemoryDiagnostics.record(
                                    "${stage}_LOAD_BEGIN",
                                    stage,
                                    status.attempts.toLong(),
                                )
                                started.add(gate)
                            }
                            engineStartupRegistry.begin(gate, version)
                        }
                    }
                }

                if (settled.size < mapped.size) delay(WATER_CPU_POLL_MS)
            }
            if (settled.size < mapped.size) {
                logStartup("waterworld CPU observer stopped with unsettled gates=${mapped.values - settled}")
            }
        }
    }

    /**
     * P1-03: event-driven GPU gate mapping. ProductionGpuReadiness publishes a StateFlow
     * snapshot on every EGL context / frame / glyph-upload transition; no timer polling.
     * ORB and WATERLIGHT are proven only by a swapped 11-pass composite frame.
     * GLYPH is proven only by its own prewarm GPU upload receipt (never by an Orb frame).
     */
    private fun observeWaterWorldGpuReadiness() {
        applicationScope.launch {
            ProductionGpuReadiness.snapshots.collect { snapshot ->
                snapshot.forEach { (gpuEngine, receipt) ->
                    val gate = when (gpuEngine) {
                        ProductionGpuReadiness.Engine.ORB -> EngineGate.ORB_GPU_READY
                        ProductionGpuReadiness.Engine.WATERLIGHT -> EngineGate.WATERLIGHT_GPU_READY
                        ProductionGpuReadiness.Engine.GLYPH -> EngineGate.GLYPH_GPU_READY
                    }
                    val version = "waterworld-gl-gen-${receipt.contextGeneration}"
                    when (receipt.state) {
                        ProductionGpuReadiness.GpuState.READY -> {
                            val current = engineStartupRegistry.receipt(gate)
                            val expectedVersion = receipt.resourceVersion ?: version
                            val alreadyForGeneration = current.phase == StartupGatePhase.READY &&
                                current.resourceVersion == expectedVersion &&
                                current.proof["gpuContextGeneration"] == receipt.contextGeneration.toString()
                            if (!alreadyForGeneration) {
                                engineStartupRegistry.queue(gate, expectedVersion)
                                engineStartupRegistry.begin(gate, expectedVersion)
                                val accepted = engineStartupRegistry.succeed(
                                    gate,
                                    resourceVersion = expectedVersion,
                                    proof = receipt.proof + mapOf(
                                        "gpuContextGeneration" to receipt.contextGeneration.toString(),
                                        "glThreadId" to receipt.glThreadId.toString(),
                                        "glThreadConfined" to "true",
                                        "eglLifecycleEvent" to (receipt.lifecycleEvent ?: "unreported"),
                                        "engine" to gpuEngine.name,
                                    ),
                                )
                                if (accepted) {
                                    StartupMemoryDiagnostics.record(
                                        "${gate.contractName}_READY",
                                        gpuEngine.name,
                                        receipt.contextGeneration,
                                    )
                                    logStartup(
                                        "${gate.contractName} READY gen=${receipt.contextGeneration} " +
                                            "frame=${receipt.frameSequence}",
                                    )
                                }
                            }
                        }
                        ProductionGpuReadiness.GpuState.LOST -> {
                            val current = engineStartupRegistry.receipt(gate)
                            if (current.phase == StartupGatePhase.READY ||
                                current.phase == StartupGatePhase.LOADING ||
                                current.phase == StartupGatePhase.QUEUED
                            ) {
                                engineStartupRegistry.release(
                                    gate,
                                    receipt.reason ?: "EGL_CONTEXT_LOST",
                                )
                                logStartup("${gate.contractName} invalidated: ${receipt.reason}")
                            }
                        }
                        ProductionGpuReadiness.GpuState.NO_CONTEXT -> {
                            // A new EGL generation resets the receipt; the gate must go back
                            // to QUEUED until the new context uploads/presents its proof.
                            val current = engineStartupRegistry.receipt(gate)
                            if (current.phase == StartupGatePhase.READY || current.phase == StartupGatePhase.LOADING) {
                                engineStartupRegistry.release(gate, "EGL_CONTEXT_RECREATED_AWAITING_PROOF")
                            }
                        }
                        ProductionGpuReadiness.GpuState.REJECTED -> {
                            logStartup("${gate.contractName} GPU receipt rejected: ${receipt.reason}")
                        }
                    }
                }
            }
        }
    }

    /**
     * P0-02: SCENE_ENGINE_READY is mapped only from the production SceneEngineReadiness
     * snapshot (validated 13-stage controller + renderer scene binding in the same EGL
     * context generation). A lost context invalidates the gate; recovery needs a new
     * renderer binding on the new generation.
     */
    private fun observeSceneEngineReadiness() {
        applicationScope.launch {
            SceneEngineReadiness.snapshots.collect { snapshot ->
                val gate = EngineGate.SCENE_ENGINE_READY
                val version = "scene-engine-gl-gen-${snapshot.glContextGeneration}"
                if (snapshot.ready) {
                    val current = engineStartupRegistry.receipt(gate)
                    val alreadyReady = current.phase == StartupGatePhase.READY &&
                        current.proof["glContextGeneration"] == snapshot.glContextGeneration.toString() &&
                        current.proof["sceneGeneration"] == snapshot.sceneGeneration.toString()
                    if (!alreadyReady) {
                        engineStartupRegistry.queue(gate, version)
                        engineStartupRegistry.begin(gate, version)
                        val accepted = engineStartupRegistry.succeed(
                            gate,
                            resourceVersion = version,
                            proof = mapOf(
                                "stageCount" to snapshot.stageCount.toString(),
                                "totalMinimumVisibleMs" to snapshot.totalMinimumVisibleMs.toString(),
                                "gatePolicyStageCount" to snapshot.gatePolicyStageCount.toString(),
                                "stageOutcomeEntries" to snapshot.stageOutcomeEntries.toString(),
                                "controllerClass" to (snapshot.controllerClass ?: "unreported"),
                                "controllerGeneration" to snapshot.controllerGeneration.toString(),
                                "renderPassCount" to snapshot.renderPassCount.toString(),
                                "fishObjectCount" to snapshot.fishObjectCount.toString(),
                                "residentGroupCount" to snapshot.residentGroupCount.toString(),
                                "sceneBindingCount" to snapshot.sceneBindingCount.toString(),
                                "sceneGeneration" to snapshot.sceneGeneration.toString(),
                                "glContextGeneration" to snapshot.glContextGeneration.toString(),
                                "glThreadId" to snapshot.glThreadId.toString(),
                                "glyphResourceVersion" to (snapshot.glyphResourceVersion ?: "unreported"),
                                "source" to "SceneEngineReadiness",
                            ),
                        )
                        if (accepted) logStartup("SCENE_ENGINE_READY gen=${snapshot.glContextGeneration}")
                    }
                } else {
                    val current = engineStartupRegistry.receipt(gate)
                    if (current.phase == StartupGatePhase.READY || current.phase == StartupGatePhase.LOADING) {
                        engineStartupRegistry.release(
                            gate,
                            snapshot.lastRejection ?: "SCENE_ENGINE_NOT_READY",
                        )
                        logStartup("SCENE_ENGINE_READY released: ${snapshot.lastRejection}")
                    }
                }
            }
        }
    }

    private fun logStartup(reason: String) {
        Log.i(TAG, "ENGINE_STARTUP $reason")
        engineStartupRegistry.toLogLines().forEach { Log.i(TAG, it) }
    }

    override fun onTrimMemory(level: Int) {
        super.onTrimMemory(level)
        if (level >= ComponentCallbacks2.TRIM_MEMORY_UI_HIDDEN) {
            releaseLakeGlassAssetCache()
            com.yujian.ai.ui.home.aquaglass.AquaGlassFrozenStore.releaseForLowMemory()
        }
        if (level >= ComponentCallbacks2.TRIM_MEMORY_COMPLETE && ::magicTouchRuntimeManager.isInitialized) {
            StartupMemoryDiagnostics.record("LOW_MEMORY_RELEASE_BEGIN", "trim_level_$level", level.toLong())
            applicationScope.launch {
                magicTouchRuntimeManager.releaseBestEffort()
                if (::recognitionPipeline.isInitialized) recognitionPipeline.releaseForMemoryPressure()
                StartupMemoryDiagnostics.record("LOW_MEMORY_RELEASE_END", "trim_level_$level", level.toLong())
            }
        }
    }

    override fun onTerminate() {
        if (::magicTouchRuntimeManager.isInitialized) magicTouchRuntimeManager.releaseBestEffort()
        if (::recognitionPipeline.isInitialized) recognitionPipeline.close()
        applicationScope.cancel()
        super.onTerminate()
    }

    companion object {
        private const val TAG = "YujianEngineStartup"
        private const val WATER_CPU_POLL_MS = 250L
        // Safety cap only for the bounded CPU staging observer (GPU/scene use StateFlow).
        private const val WATER_CPU_MAX_POLLS = 7200
    }
}
