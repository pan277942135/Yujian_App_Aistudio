package com.yujian.ai.ui.home.aquaglass

import android.app.Application
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.ComponentCallbacks2
import android.util.Log

/**
 * Debug-only deterministic trim injection (KF00 V2.3 B00.3).
 *
 * `adb shell am send-trim-memory` is rejected by the API 36 activity manager for a
 * foreground process ("Unable to set a higher trim level than current level"), so the
 * contract permits a debug entry that invokes the SAME production release path.
 *
 * This receiver calls [Application.onTrimMemory] with [ComponentCallbacks2.TRIM_MEMORY_UI_HIDDEN],
 * which is exactly the system callback that reaches
 * `YujianApplication.onTrimMemory -> AquaGlassFrozenStore.releaseForLowMemory()`.
 * It is compiled only into the debug source set and is never present in release artifacts.
 *
 * Trigger:
 *   adb shell am broadcast -a com.yujian.ai.debug.TRIM_UI_HIDDEN \
 *       -n com.yujian.ai.uiv2/com.yujian.ai.ui.home.aquaglass.DebugTrimReceiver
 */
class DebugTrimReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent?) {
        if (intent?.action != ACTION) return
        val app = context.applicationContext as? Application
        if (app == null) {
            Log.e(TAG, "inject skipped: applicationContext is not Application")
            return
        }
        Log.i(TAG, "inject onTrimMemory(TRIM_MEMORY_UI_HIDDEN) begin")
        // Direct production callback; YujianApplication override runs on the main thread,
        // matching the real system dispatch that previously crashed in COW iterator remove().
        app.onTrimMemory(ComponentCallbacks2.TRIM_MEMORY_UI_HIDDEN)
        Log.i(TAG, "inject onTrimMemory(TRIM_MEMORY_UI_HIDDEN) complete")
    }

    companion object {
        const val ACTION = "com.yujian.ai.debug.TRIM_UI_HIDDEN"
        private const val TAG = "AquaGlassLowMem"
    }
}
