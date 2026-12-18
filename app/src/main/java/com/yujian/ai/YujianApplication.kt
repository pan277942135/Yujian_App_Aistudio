package com.yujian.ai

import android.app.Application
import android.content.ComponentCallbacks2
import android.util.Log
import com.yujian.ai.diagnostics.StartupCrashReporter
import com.yujian.ai.ui.designsystem.lakeglass.releaseLakeGlassAssetCache
import com.yujian.ai.network.DebugHttpTrust
import com.yujian.ai.magictouch.runtime.MagicTouchRuntimeManager
import com.yujian.ai.magictouch.runtime.MagicTouchModelReadiness
import com.yujian.ai.ai.FishRecognitionPipeline
import com.yujian.ai.ai.startup.EngineGate
import com.yujian.ai.ai.startup.EngineStartupRegistry
import com.yujian.ai.ai.startup.StartupGatePhase
import com.example.waterworld.host.WaterWorldProductionPreloader
import com.example.waterworld.host.ProductionGpuReadiness
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

class YujianApplication : Application() {
    private val applicationScope = CoroutineScope(SupervisorJob() + Dispatchers.IO)

    /**
     * P0 cold-start readiness single source of truth. GPU/scene gates stay NOT_REQUESTED
     * until their real GL/state owners report completion; object construction never
     * flips a gate to READY.
     */
    val engineStartupRegistry = EngineStartupRegistry()

    lateinit var magicTouchRuntimeManager: MagicTouchRuntimeManager
        private set
    lateinit var recognitionPipeline: FishRecognitionPipeline
        private set

    override fun onCreate() {
        super.onCreate()
        // VisualDiagnostics: auto session for debug/internal builds; no-op in release.
        // Visual diagnostics is a debug/internal capability only; the release build must not
        // reference it at all (BuildConfig.DEBUG is a compile-time constant).
        if (BuildConfig.DEBUG) {
            com.yujian.ai.visualdiagnostics.VisualDiagnostics.init(this)
        }
        DebugHttpTrust.installIfDebug()
        StartupCrashReporter.install(this)

        engineStartupRegistry.begin(
            EngineGate.APP_READY,
            resourceVersion = packageVersionName(),
        )

        magicTouchRuntimeManager = MagicTouchRuntimeManager(this)
        recognitionPipeline = FishRecognitionPipeline(this)

        // P0 supplementary contract §01–02: dispatch every process-owned engine/resource
        // warm-up immediately and in parallel. Each owner keeps its own single-flight
        // lock, so a later real recognition never creates a second model instance.
        beginCpuGate(EngineGate.MAGICTOUCH_READY, "magictouch-runtime")
        magicTouchRuntimeManager.startPreload()
        observeMagicTouchReadiness()

        // Detector + Classifier prewarm has its own single-flight job and model mutex;
        // it must NOT wait for MagicTouch to reach a terminal state (old serial gate).
        beginCpuGate(EngineGate.DETECTOR_READY, "detector-session")
        beginCpuGate(EngineGate.CLASSIFIER_READY, "classifier-session")
        recognitionPipeline.startPrewarm(applicationScope)
        observePipelineReadiness()

        // Orb/WaterLight/Glyph CPU staging runs on the preloader's bounded daemons;
        // observe real slot completion instead of assuming object construction is READY.
        observeWaterWorldCpuReadiness()

        // GPU gates have no EGL context in Application and must be completed by the GL
        // thread after a real presented frame. Queue them now and bridge the production
        // GL lifecycle (context generation / loss / recreate) into the registry.
        listOf(
            EngineGate.ORB_GPU_READY,
            EngineGate.WATERLIGHT_GPU_READY,
            EngineGate.GLYPH_GPU_READY,
        ).forEach { gate ->
            engineStartupRegistry.queue(gate, "waiting-for-production-gl-context")
        }
        observeWaterWorldGpuReadiness()

        // Orb + WaterLight + Glyph CPU staging runs on the preloader's bounded daemons.
        beginCpuGate(EngineGate.ORB_CPU_READY, "waterworld-orb-cpu")
        beginCpuGate(EngineGate.WATERLIGHT_CPU_READY, "waterlight-fixed-cpu")
        beginCpuGate(EngineGate.GLYPH_CPU_READY, "glyph-cpu-assets")
        WaterWorldProductionPreloader.startPreload(this)

        engineStartupRegistry.succeed(
            EngineGate.APP_READY,
            resourceVersion = packageVersionName(),
            proof = mapOf(
                "lifecycle" to "APPLICATION_ON_CREATE_COMPLETED",
                "mainThreadBlockingWork" to "dispatch-only",
            ),
        )
        logStartup("application onCreate dispatched all CPU/model preloads")
    }

    private fun packageVersionName(): String = runCatching {
        packageManager.getPackageInfo(packageName, 0).versionName
    }.getOrNull() ?: "unknown"

    private fun beginCpuGate(gate: EngineGate, version: String) {
        // begin is single-flight and returns false if already active/ready.
        engineStartupRegistry.begin(gate, version)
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
                        engineStartupRegistry.degrade(
                            EngineGate.MAGICTOUCH_READY,
                            "RELEASED_UNDER_MEMORY_PRESSURE_OR_SHUTDOWN",
                        )
                    }
                    MagicTouchModelReadiness.LOADING,
                    MagicTouchModelReadiness.MODEL_LOADED,
                    MagicTouchModelReadiness.WARMING,
                    -> beginCpuGate(EngineGate.MAGICTOUCH_READY, snapshot.modelSha256 ?: "magictouch-runtime")
                    MagicTouchModelReadiness.NOT_STARTED,
                    MagicTouchModelReadiness.RELEASING,
                    -> Unit
                }
            }
        }
    }

    private fun observePipelineReadiness() {
        applicationScope.launch {
            // The pipeline exposes per-model state via a snapshot map rather than a
            // StateFlow; poll at a bounded cadence only until a terminal aggregate.
            while (true) {
                val states = runCatching { recognitionPipeline.modelPrewarmStates() }
                    .getOrDefault(emptyMap())
                mapPipelineGate(EngineGate.DETECTOR_READY, states["DETECTOR"])
                mapPipelineGate(EngineGate.CLASSIFIER_READY, states["CLASSIFIER"])

                val aggregate = recognitionPipeline.prewarmState()
                if (aggregate in PIPELINE_TERMINAL) {
                    logStartup("pipeline terminal aggregate=$aggregate")
                    break
                }
                delay(PIPELINE_POLL_MS)
            }
        }
    }

    private fun mapPipelineGate(gate: EngineGate, state: FishRecognitionPipeline.PrewarmState?) {
        val version = gate.name.lowercase() + "-tflite-ort"
        when (state) {
            FishRecognitionPipeline.PrewarmState.WARM_READY ->
                engineStartupRegistry.succeed(
                    gate,
                    resourceVersion = version,
                    proof = mapOf(
                        "prewarmState" to "WARM_READY",
                        "source" to "FishRecognitionPipeline.modelPrewarmStates",
                    ),
                )
            FishRecognitionPipeline.PrewarmState.FAILED ->
                engineStartupRegistry.fail(gate, "MODEL_PREWARM_FAILED", version)
            FishRecognitionPipeline.PrewarmState.RELEASED ->
                engineStartupRegistry.degrade(gate, "RELEASED_UNDER_MEMORY_PRESSURE")
            FishRecognitionPipeline.PrewarmState.LOADING,
            FishRecognitionPipeline.PrewarmState.MODEL_LOADED,
            FishRecognitionPipeline.PrewarmState.WARMING,
            -> beginCpuGate(gate, version)
            FishRecognitionPipeline.PrewarmState.NOT_STARTED,
            FishRecognitionPipeline.PrewarmState.RELEASING,
            null,
            -> Unit
        }
    }

    private fun observeWaterWorldCpuReadiness() {
        applicationScope.launch {
            val mapped = linkedMapOf(
                WaterWorldProductionPreloader.ORB_CPU_STAGE to EngineGate.ORB_CPU_READY,
                WaterWorldProductionPreloader.WATERLIGHT_CPU_STAGE to EngineGate.WATERLIGHT_CPU_READY,
                WaterWorldProductionPreloader.GLYPH_CPU_STAGE to EngineGate.GLYPH_CPU_READY,
            )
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
                        else -> beginCpuGate(gate, version)
                    }
                }

                if (settled.size < mapped.size) delay(WATER_CPU_POLL_MS)
            }
            if (settled.size < mapped.size) {
                logStartup("waterworld CPU observer stopped with unsettled gates=${mapped.values - settled}")
            }
        }
    }

    private fun observeWaterWorldGpuReadiness() {
        applicationScope.launch {
            // GLYPH_GPU is intentionally not mapped from Orb composite frames: glyph
            // atlas/runtime upload needs its own GL completion signal and must stay
            // QUEUED until that owner reports. ORB/WATERLIGHT share the production
            // WaterWorld GL surface and are proven by a swapped 11-pass frame.
            val mapped = linkedMapOf(
                ProductionGpuReadiness.Engine.ORB to EngineGate.ORB_GPU_READY,
                ProductionGpuReadiness.Engine.WATERLIGHT to EngineGate.WATERLIGHT_GPU_READY,
            )
            val lastSignature = HashMap<EngineGate, String>()
            while (true) {
                val snapshot = runCatching { ProductionGpuReadiness.snapshot() }
                    .getOrDefault(emptyMap())

                mapped.forEach { (gpuEngine, gate) ->
                    val receipt = snapshot[gpuEngine] ?: return@forEach
                    val signature = "${receipt.state}:${receipt.contextGeneration}:" +
                        "${receipt.frameSequence}:${receipt.reason}"
                    if (lastSignature[gate] == signature) return@forEach
                    lastSignature[gate] = signature

                    val version = "waterworld-gl-gen-${receipt.contextGeneration}"
                    when (receipt.state) {
                        ProductionGpuReadiness.GpuState.READY -> {
                            val current = engineStartupRegistry.receipt(gate)
                            val alreadyForGeneration = current.phase == StartupGatePhase.READY &&
                                current.proof["gpuContextGeneration"] ==
                                receipt.contextGeneration.toString()
                            if (!alreadyForGeneration) {
                                // begin is single-flight; from QUEUED/DEGRADED it opens a
                                // new attempt, then succeed requires real frame proof.
                                engineStartupRegistry.begin(gate, version)
                                val accepted = engineStartupRegistry.succeed(
                                    gate,
                                    resourceVersion = receipt.glRenderer?.takeIf { it.isNotBlank() }
                                        ?: version,
                                    proof = receipt.proof + mapOf(
                                        "gpuContextGeneration" to receipt.contextGeneration.toString(),
                                        "glThreadConfined" to "true",
                                        "presentationProof" to
                                            "EGL_SWAP_BUFFERS_AFTER_11_PASS_GRAPH",
                                    ),
                                )
                                if (accepted) {
                                    logStartup(
                                        "${gate.contractName} READY " +
                                            "gen=${receipt.contextGeneration} " +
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
                                engineStartupRegistry.invalidate(
                                    gate,
                                    receipt.reason ?: "EGL_CONTEXT_LOST",
                                )
                                logStartup("${gate.contractName} invalidated: ${receipt.reason}")
                            }
                        }

                        ProductionGpuReadiness.GpuState.NO_CONTEXT -> {
                            if (receipt.contextGeneration > 0L) {
                                engineStartupRegistry.begin(gate, version)
                            }
                        }

                        ProductionGpuReadiness.GpuState.REJECTED -> {
                            logStartup(
                                "${gate.contractName} GPU receipt rejected: ${receipt.reason}",
                            )
                        }
                    }
                }

                delay(GPU_POLL_MS)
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
            applicationScope.launch {
                magicTouchRuntimeManager.releaseBestEffort()
                if (::recognitionPipeline.isInitialized) recognitionPipeline.releaseForMemoryPressure()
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
        private const val PIPELINE_POLL_MS = 250L
        private const val WATER_CPU_POLL_MS = 250L
        private const val GPU_POLL_MS = 250L
        // Safety cap only; a genuinely hung loader leaves its gate LOADING rather than
        // being falsely failed. 7200 * 250ms = 30min of one lightweight poll coroutine.
        private const val WATER_CPU_MAX_POLLS = 7200
        private val PIPELINE_TERMINAL = setOf(
            FishRecognitionPipeline.PrewarmState.WARM_READY,
            FishRecognitionPipeline.PrewarmState.FAILED,
            FishRecognitionPipeline.PrewarmState.RELEASED,
        )
    }
}
