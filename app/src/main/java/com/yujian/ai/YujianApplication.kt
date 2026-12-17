package com.yujian.ai

import android.app.Application
import android.content.ComponentCallbacks2
import com.yujian.ai.diagnostics.StartupCrashReporter
import com.yujian.ai.ui.designsystem.lakeglass.releaseLakeGlassAssetCache
import com.yujian.ai.network.DebugHttpTrust
import com.yujian.ai.magictouch.runtime.MagicTouchRuntimeManager
import com.yujian.ai.magictouch.runtime.MagicTouchModelReadiness
import com.yujian.ai.ai.FishRecognitionPipeline
import com.example.waterworld.host.WaterWorldProductionPreloader
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch

class YujianApplication : Application() {
    private val applicationScope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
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
        magicTouchRuntimeManager = MagicTouchRuntimeManager(this)
        recognitionPipeline = FishRecognitionPipeline(this)
        magicTouchRuntimeManager.startPreload()
        // The Orb/Glyph CPU assets have their own process-owned single-flight slots, so they can
        // stage independently while the existing MagicTouch and Detector/Classifier owners
        // warm. No Result/Attempt Evidence directory is needed during Application startup.
        WaterWorldProductionPreloader.startPreload(this)
        applicationScope.launch {
            magicTouchRuntimeManager.state.first { snapshot ->
                snapshot.readiness in setOf(
                    MagicTouchModelReadiness.WARM_READY,
                    MagicTouchModelReadiness.FAILED,
                    MagicTouchModelReadiness.RELEASED,
                )
            }
            recognitionPipeline.startPrewarm(applicationScope)
            recognitionPipeline.prewarmStateFlow.first { state ->
                state in setOf(
                    FishRecognitionPipeline.PrewarmState.WARM_READY,
                    FishRecognitionPipeline.PrewarmState.FAILED,
                    FishRecognitionPipeline.PrewarmState.RELEASED,
                )
            }
        }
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
}
