package com.yujian.ai

import android.app.Application
import android.content.ComponentCallbacks2
import com.yujian.ai.diagnostics.StartupCrashReporter
import com.yujian.ai.ui.designsystem.lakeglass.releaseLakeGlassAssetCache
import com.yujian.ai.network.DebugHttpTrust
import com.yujian.ai.magictouch.runtime.MagicTouchRuntimeManager

class YujianApplication : Application() {
    lateinit var magicTouchRuntimeManager: MagicTouchRuntimeManager
        private set

    override fun onCreate() {
        super.onCreate()
        DebugHttpTrust.installIfDebug()
        StartupCrashReporter.install(this)
        magicTouchRuntimeManager = MagicTouchRuntimeManager(this)
        magicTouchRuntimeManager.startPreload()
    }

    override fun onTrimMemory(level: Int) {
        super.onTrimMemory(level)
        if (level >= ComponentCallbacks2.TRIM_MEMORY_UI_HIDDEN) {
            releaseLakeGlassAssetCache()
        }
        if (level >= ComponentCallbacks2.TRIM_MEMORY_COMPLETE && ::magicTouchRuntimeManager.isInitialized) {
            magicTouchRuntimeManager.releaseBestEffort()
        }
    }

    override fun onTerminate() {
        if (::magicTouchRuntimeManager.isInitialized) magicTouchRuntimeManager.releaseBestEffort()
        super.onTerminate()
    }
}
