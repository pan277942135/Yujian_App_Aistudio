package com.yujian.ai.ai.subject

import android.content.Context
import android.util.Log
import java.io.File
import java.util.Properties

/**
 * Runtime-switchable SlimSAM execution policy.
 *
 * Every flag below changes only *how* the same models are executed. None of them changes the
 * recognition pipeline order, the accepted-mask contract, or any visual stage: mask pixel values
 * are allowed to differ (XNNPACK reorders float accumulation) but mask geometry acceptance is
 * still decided by IoU / area ratio, never by a byte-equal SHA.
 *
 * Defaults are the measured candidate for production. An operator can override any of them
 * without rebuilding by pushing `slimsam_tuning.properties` into the app's external files dir:
 *
 * ```
 * adb shell "mkdir -p /sdcard/Android/data/com.yujian.ai.uiv2/files"
 * adb push slimsam_tuning.properties /sdcard/Android/data/com.yujian.ai.uiv2/files/
 * ```
 *
 * Recognised keys (values `true/false/1/0/on/off`):
 * - `xnnpack`            : register the XnnpackExecutionProvider for the vision encoder.
 * - `cpu_arena`          : keep ORT's CPU arena reservation (default false = release it).
 * - `memory_pattern`     : keep ORT memory-pattern preallocation (default false).
 * - `preprocess_v2`      : bulk-row, band-parallel pixel preprocessing.
 * - `vision_thread_cap`  : upper bound for the vision encoder intra-op thread count (1..8).
 * - `vision_thread_override`: exact vision encoder thread count (1..8) for the 2/4/6 A/B.
 * - `strict_abort_result`: a native run that was terminated/cancelled is never recorded as PASS.
 */
internal data class SlimSamTuning(
    /**
     * Defaults to off: on the 4-vCPU emulator the XNNPACK provider added ~8s of session
     * construction and ~800MB of extra native peak without a proven encoder gain, while the
     * default MLAS kernels are the path every existing mask baseline was produced on.
     * Enable per device class once an arm64 A/B has actually measured an end-to-end win.
     */
    val xnnpack: Boolean = false,
    val cpuArena: Boolean = false,
    val memoryPattern: Boolean = false,
    val preprocessV2: Boolean = true,
    val visionThreadCap: Int = 6,
    val strictAbortResult: Boolean = true,
    /**
     * Exact Vision Encoder intra-op thread count for the P1-04 experiment.
     *
     * [visionThreadCap] is only an upper bound applied to `processors / 2`, so on an 8-core device
     * a cap of 6 still resolves to 4 and "6 threads" is unreachable. An explicit override is the
     * only way to run the 2 / 4 / 6 comparison the experiment requires. `null` keeps the policy
     * calculation, which is what production uses.
     */
    val visionThreadOverride: Int? = null,
) {
    fun describe(): String =
        "xnnpack=$xnnpack cpu_arena=$cpuArena memory_pattern=$memoryPattern " +
            "preprocess_v2=$preprocessV2 vision_thread_cap=$visionThreadCap " +
            "vision_thread_override=${visionThreadOverride ?: "POLICY"} " +
            "strict_abort_result=$strictAbortResult"

    companion object {
        const val TAG = "SlimSamTuning"
        const val OVERRIDE_FILE = "slimsam_tuning.properties"

        fun load(context: Context?): SlimSamTuning {
            val defaults = SlimSamTuning()
            val properties = readOverride(context) ?: run {
                Log.i(TAG, "SLIMSAM_TUNING_SOURCE=defaults tuning=${defaults.describe()}")
                return defaults
            }
            fun bool(key: String, fallback: Boolean): Boolean =
                when (properties.getProperty(key)?.trim()?.lowercase()) {
                    "1", "true", "on", "yes" -> true
                    "0", "false", "off", "no" -> false
                    else -> fallback
                }
            val tuning = SlimSamTuning(
                xnnpack = bool("xnnpack", defaults.xnnpack),
                cpuArena = bool("cpu_arena", defaults.cpuArena),
                memoryPattern = bool("memory_pattern", defaults.memoryPattern),
                preprocessV2 = bool("preprocess_v2", defaults.preprocessV2),
                visionThreadCap = properties.getProperty("vision_thread_cap")
                    ?.trim()?.toIntOrNull()?.coerceIn(1, 8) ?: defaults.visionThreadCap,
                strictAbortResult = bool("strict_abort_result", defaults.strictAbortResult),
                visionThreadOverride = properties.getProperty("vision_thread_override")
                    ?.trim()?.toIntOrNull()?.coerceIn(1, 8),
            )
            Log.i(TAG, "SLIMSAM_TUNING_SOURCE=override_file tuning=${tuning.describe()}")
            return tuning
        }

        private fun readOverride(context: Context?): Properties? = runCatching {
            val directory = context?.getExternalFilesDir(null) ?: return@runCatching null
            val file = File(directory, OVERRIDE_FILE)
            if (!file.isFile) return@runCatching null
            Properties().apply { file.inputStream().use { load(it) } }
        }.getOrNull()
    }
}