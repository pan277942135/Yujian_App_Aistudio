package com.yujian.ai.ui.screens

import android.content.Context
import android.content.pm.ApplicationInfo
import android.util.Log
import java.io.File

/**
 * V2.3 B10.7 / V12 acceptance switches for the result surface.
 *
 * The diagnostic evidence export bar is an *active collection* tool, not part of the normal
 * result form. A debug build must therefore NOT show it on an ordinary launch just because
 * `BuildConfig.DEBUG` is true: acceptance and manual evidence runs opt in explicitly.
 *
 * Opt-in is file driven (same convention as `v3_force_scene` / `v3_render_time_scale`):
 *   `<external files dir>/v3_evidence_panel` containing `1`
 *
 * Release builds never enable it regardless of the file. Instrumented tests may use
 * [overrideForTest] instead of touching disk.
 */
object ResultAcceptanceSwitches {
    private const val TAG = "YujianResultAcceptance"
    private const val EVIDENCE_PANEL_FILE = "v3_evidence_panel"

    @Volatile
    private var evidencePanelCached: Int = -1

    /** Test seam: when non-null, overrides the file/debug gate. Main source only; tests set it. */
    @Volatile
    var overrideEvidencePanelForTest: Boolean? = null

    fun evidenceExportPanelEnabled(context: Context): Boolean {
        overrideEvidencePanelForTest?.let {
            Log.i(TAG, "EVIDENCE_PANEL enabled=$it source=test_override")
            return it
        }
        val cached = evidencePanelCached
        if (cached >= 0) return cached == 1

        val debuggable =
            (context.applicationInfo.flags and ApplicationInfo.FLAG_DEBUGGABLE) != 0
        var enabled = false
        if (debuggable) {
            runCatching {
                val file = File(context.getExternalFilesDir(null), EVIDENCE_PANEL_FILE)
                if (file.isFile) enabled = file.readText().trim() == "1"
            }.onFailure {
                Log.w(TAG, "EVIDENCE_PANEL read failed: ${it.message}")
            }
        }
        evidencePanelCached = if (enabled) 1 else 0
        Log.i(TAG, "EVIDENCE_PANEL enabled=$enabled debuggable=$debuggable file=$EVIDENCE_PANEL_FILE")
        return enabled
    }

    /** Forget the memoized file value (tests / process restart only). */
    fun resetForTest() {
        evidencePanelCached = -1
        overrideEvidencePanelForTest = null
    }
}
