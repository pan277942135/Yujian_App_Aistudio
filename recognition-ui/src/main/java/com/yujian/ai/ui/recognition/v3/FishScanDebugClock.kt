package com.yujian.ai.ui.recognition.v3

import android.content.Context
import android.content.pm.ApplicationInfo
import android.util.Log
import java.io.File

/**
 * Debug-only render clock dilation used to capture sub-500ms V3.1 beats (sweep 0–440ms, grain
 * cloud 400–1100ms) as still frames on a device whose screen recorder only sustains ~5–8fps.
 *
 * Rules:
 *  - only a debuggable build reads the value, a release build is always 1.0;
 *  - the value comes from a file, never from a hidden UI, and every run logs `V3_DEBUG_CLOCK`;
 *  - the dilated run keeps real S/R/H/O receipts, so it is never used as a performance PASS.
 */
object FishScanDebugClock {
    const val TAG = "YujianV3Reveal"
    private const val FILE_NAME = "v3_render_time_scale"
    private const val ICON_OFF_FILE = "v3_water_icon_off"

    @Volatile
    private var cached: Float = 0f

    fun renderScale(context: Context): Float {
        val hit = cached
        if (hit > 0f) return hit
        var scale = 1f
        val debuggable = (context.applicationInfo.flags and ApplicationInfo.FLAG_DEBUGGABLE) != 0
        if (debuggable) {
            runCatching {
                val file = File(context.getExternalFilesDir(null), FILE_NAME)
                if (file.isFile) {
                    file.readText().trim().toFloatOrNull()?.let { value ->
                        if (value >= 0.1f && value < 1f) scale = value
                    }
                }
            }
        }
        cached = scale
        Log.i(TAG, "V3_DEBUG_CLOCK debuggable=$debuggable scale=$scale dilated=${scale != 1f}")
        return scale
    }

    /** Test seam: forget the memoized value (unit tests only). */
    fun resetForTest() {
        cached = 0f
        iconOffCached = -1
    }

    /**
     * Evidence-only switch (V1.1 §8): with the glass and the icon switched off the water must still
     * displace the scene underneath, which is how the refraction claim is checked. Debuggable builds
     * only, file driven, logged once.
     */
    @Volatile
    private var iconOffCached: Int = -1

    fun waterIconHidden(context: Context): Boolean {
        val hit = iconOffCached
        if (hit >= 0) return hit == 1
        var off = false
        val debuggable = (context.applicationInfo.flags and ApplicationInfo.FLAG_DEBUGGABLE) != 0
        if (debuggable) {
            runCatching {
                val file = File(context.getExternalFilesDir(null), ICON_OFF_FILE)
                if (file.isFile) off = file.readText().trim() == "1"
            }
        }
        iconOffCached = if (off) 1 else 0
        Log.i(TAG, "V32_WATER_ICON hidden=$off")
        return off
    }
}
