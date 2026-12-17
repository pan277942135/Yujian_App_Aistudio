package com.yujian.ai.visualdiagnostics

import android.app.ActivityManager
import android.content.Context
import android.opengl.EGL14
import android.opengl.GLES20
import android.os.Build
import android.os.Debug
import android.util.DisplayMetrics
import android.view.WindowManager
import org.json.JSONObject

data class GpuInfo(
    val status: DiagnosticStatus,
    val vendor: String? = null,
    val renderer: String? = null,
    val version: String? = null,
    val shadingLanguageVersion: String? = null,
    val error: String? = null,
)

object DeviceInfoCollector {

    fun collect(context: Context, includeGpu: Boolean = true): JSONObject {
        val metrics = currentMetrics(context)
        // EGL setup is intentionally skipped on the main-thread auto session path; the exporter
        // calls includeGpu=true from its background thread at T3.
        val gpu = if (includeGpu) queryGpu() else GpuInfo(
            DiagnosticStatus.NOT_EXECUTED,
            error = "deferred to export-time background collection",
        )
        val am = context.getSystemService(Context.ACTIVITY_SERVICE) as? ActivityManager
        val memInfo = ActivityManager.MemoryInfo().also { am?.getMemoryInfo(it) }
        val runtime = Runtime.getRuntime()
        return JSONObject().apply {
            put("manufacturer", Build.MANUFACTURER)
            put("brand", Build.BRAND)
            put("model", Build.MODEL)
            put("device", Build.DEVICE)
            put("android_api", Build.VERSION.SDK_INT)
            put("android_release", Build.VERSION.RELEASE)
            put("supported_abis", Build.SUPPORTED_ABIS.joinToString(","))
            put("display_width_px", metrics.widthPixels)
            put("display_height_px", metrics.heightPixels)
            put("density_dpi", metrics.densityDpi)
            put("density", metrics.density)
            put("gpu", JSONObject().apply {
                put("status", gpu.status.wire)
                put("vendor", gpu.vendor ?: JSONObject.NULL)
                put("renderer", gpu.renderer ?: JSONObject.NULL)
                put("gl_version", gpu.version ?: JSONObject.NULL)
                put("shading_language_version", gpu.shadingLanguageVersion ?: JSONObject.NULL)
                put("error", gpu.error ?: JSONObject.NULL)
            })
            put("memory", JSONObject().apply {
                put("total_mem_mb", memInfo?.totalMem?.div(1048576L) ?: JSONObject.NULL)
                put("available_mem_mb", memInfo?.availMem?.div(1048576L) ?: JSONObject.NULL)
                put("low_memory", memInfo?.lowMemory ?: JSONObject.NULL)
                put("runtime_max_heap_mb", runtime.maxMemory() / 1048576L)
                put("runtime_total_heap_mb", runtime.totalMemory() / 1048576L)
                put("runtime_free_heap_mb", runtime.freeMemory() / 1048576L)
                put("native_heap_allocated_mb", Debug.getNativeHeapAllocatedSize() / 1048576L)
            })
        }
    }

    fun collectMemorySnapshot(): JSONObject {
        val pss = Debug.MemoryInfo()
        Debug.getMemoryInfo(pss)
        return JSONObject().apply {
            put("total_pss_kb", pss.totalPss)
            put("dalvik_pss_kb", pss.dalvikPss)
            put("native_pss_kb", pss.nativePss)
            put("graphics_pss_kb", pss.getMemoryStat("graphics"))
        }
    }

    @Suppress("DEPRECATION")
    private fun currentMetrics(context: Context): DisplayMetrics {
        val metrics = DisplayMetrics()
        val wm = context.getSystemService(Context.WINDOW_SERVICE) as? WindowManager
        wm?.defaultDisplay?.getRealMetrics(metrics)
        return metrics
    }

    /**
     * Creates a throwaway EGL context solely to read GL_VENDOR/GL_RENDERER. Failure is reported,
     * never thrown, and does not touch the production EGL context.
     */
    private fun queryGpu(): GpuInfo {
        var display = EGL14.EGL_NO_DISPLAY
        var context = EGL14.EGL_NO_CONTEXT
        var surface = EGL14.EGL_NO_SURFACE
        return runCatching {
            display = EGL14.eglGetDisplay(EGL14.EGL_DEFAULT_DISPLAY)
            if (display == EGL14.EGL_NO_DISPLAY) {
                return GpuInfo(DiagnosticStatus.FAIL, error = "eglGetDisplay returned EGL_NO_DISPLAY")
            }
            val version = IntArray(2)
            if (!EGL14.eglInitialize(display, version, 0, version, 1)) {
                return GpuInfo(DiagnosticStatus.FAIL, error = "eglInitialize failed")
            }
            val configAttrs = intArrayOf(
                EGL14.EGL_RENDERABLE_TYPE, EGL14.EGL_OPENGL_ES2_BIT,
                EGL14.EGL_SURFACE_TYPE, EGL14.EGL_PBUFFER_BIT,
                EGL14.EGL_RED_SIZE, 8, EGL14.EGL_GREEN_SIZE, 8,
                EGL14.EGL_BLUE_SIZE, 8, EGL14.EGL_ALPHA_SIZE, 8,
                EGL14.EGL_NONE,
            )
            val configs = arrayOfNulls<android.opengl.EGLConfig>(1)
            val numConfig = IntArray(1)
            if (!EGL14.eglChooseConfig(display, configAttrs, 0, configs, 0, 1, numConfig, 0) ||
                numConfig[0] == 0
            ) {
                return GpuInfo(DiagnosticStatus.FAIL, error = "eglChooseConfig found no config")
            }
            val ctxAttrs = intArrayOf(EGL14.EGL_CONTEXT_CLIENT_VERSION, 3, EGL14.EGL_NONE)
            context = EGL14.eglCreateContext(display, configs[0], EGL14.EGL_NO_CONTEXT, ctxAttrs, 0)
            if (context == EGL14.EGL_NO_CONTEXT) {
                return GpuInfo(DiagnosticStatus.FAIL, error = "eglCreateContext failed")
            }
            val surfaceAttrs = intArrayOf(EGL14.EGL_WIDTH, 1, EGL14.EGL_HEIGHT, 1, EGL14.EGL_NONE)
            surface = EGL14.eglCreatePbufferSurface(display, configs[0], surfaceAttrs, 0)
            if (!EGL14.eglMakeCurrent(display, surface, surface, context)) {
                return GpuInfo(DiagnosticStatus.FAIL, error = "eglMakeCurrent failed")
            }
            val vendor = queryGlString(GLES20.GL_VENDOR)
            val renderer = queryGlString(GLES20.GL_RENDERER)
            val glVersion = queryGlString(GLES20.GL_VERSION)
            val glsl = queryGlString(GLES20.GL_SHADING_LANGUAGE_VERSION)
            GpuInfo(DiagnosticStatus.PASS, vendor, renderer, glVersion, glsl)
        }.getOrElse {
            GpuInfo(DiagnosticStatus.FAIL, error = it.javaClass.simpleName + ": " + it.message)
        }.also {
            runCatching {
                if (surface != EGL14.EGL_NO_SURFACE) EGL14.eglDestroySurface(display, surface)
                if (context != EGL14.EGL_NO_CONTEXT) EGL14.eglDestroyContext(display, context)
                if (display != EGL14.EGL_NO_DISPLAY) EGL14.eglTerminate(display)
            }
        }
    }

    private fun queryGlString(name: Int): String? =
        runCatching { GLES20.glGetString(name) }.getOrNull()
}
