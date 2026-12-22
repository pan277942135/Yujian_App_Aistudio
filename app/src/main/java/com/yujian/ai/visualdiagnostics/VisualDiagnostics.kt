package com.yujian.ai.visualdiagnostics

import android.app.Activity
import android.app.Application
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.Handler
import android.os.Looper
import androidx.core.content.FileProvider
import com.yujian.ai.BuildConfig
import org.json.JSONObject
import java.io.File
import java.lang.ref.WeakReference
import java.util.concurrent.atomic.AtomicBoolean

/**
 * Process entry point for the Visual Diagnostics system.
 *
 * Enabled only for debuggable/internal builds ([BuildConfig.DEBUG] or a debuggable package).
 * Production release builds get [enabled] = false and every call is a cheap no-op.
 *
 * The object owns the current [DiagnosticSession], [EventRecorder], [PerformanceCollector] and
 * the optional read-only [BackgroundDiagnosticProbe]. It never controls production rendering.
 */
object VisualDiagnostics {

    @Volatile
    var enabled: Boolean = false
        private set

    /**
     * Evidence collection is opt-in. [enabled] only marks the debug/internal entry as available;
     * no session, file or probe collection happens until [arm] is called explicitly.
     */
    @Volatile
    var armed: Boolean = false
        private set

    @Volatile
    private var appContext: Context? = null

    @Volatile
    var session: DiagnosticSession? = null
        private set

    @Volatile
    var recorder: EventRecorder? = null
        private set

    @Volatile
    var performanceCollector: PerformanceCollector? = null
        private set

    private val probeRef = java.util.concurrent.atomic.AtomicReference<BackgroundDiagnosticProbe?>()
    private val activityRef = java.util.concurrent.atomic.AtomicReference<WeakReference<Activity>?>()
    private val samplingStarted = AtomicBoolean(false)
    private val exporting = AtomicBoolean(false)
    private val mainHandler = Handler(Looper.getMainLooper())

    val isExporting: Boolean get() = exporting.get()

    fun probe(): BackgroundDiagnosticProbe? = probeRef.get()

    fun applicationContext(): Context? = appContext

    fun registerBackgroundProbe(probe: BackgroundDiagnosticProbe) {
        probeRef.set(probe)
        event(
            DiagnosticChannels.RENDERING_EVENTS, "BACKGROUND_PROBE_REGISTERED",
            DiagnosticStatus.PASS, probe.javaClass.name,
        )
    }

    fun unregisterBackgroundProbe(probe: BackgroundDiagnosticProbe) {
        probeRef.compareAndSet(probe, null)
    }

    fun attachActivity(activity: Activity) {
        activityRef.set(WeakReference(activity))
    }

    fun currentActivity(): Activity? = activityRef.get()?.get()

    /**
     * Marks diagnostics as available in this build. No session is created here: collection stays
     * dormant until [arm] is called from an explicit user action, so a debug run keeps the home
     * exactly as production renders it.
     */
    fun init(context: Context, forceEnabled: Boolean? = null) {
        val app = context.applicationContext
        appContext = app
        val debuggable = forceEnabled
            ?: (BuildConfig.DEBUG || isDebuggableFlag(app))
        enabled = debuggable
        if (!enabled) return
        if (forceEnabled == true) arm(app)
    }

    /** Starts the diagnostic session on explicit user action. Idempotent. */
    @Synchronized
    fun arm(context: Context, reason: String = "USER_ACTION"): Boolean {
        if (!enabled) return false
        val app = context.applicationContext
        appContext = app
        if (session != null) {
            armed = true
            return true
        }

        val active = DiagnosticSession.create(app)
        session = active
        val rec = EventRecorder(active.logsDir, active.id, active.startElapsedMs)
        recorder = rec
        performanceCollector = PerformanceCollector(rec, active.perfDir)

        writeStaticBuildFiles(app, active)
        rec.event(
            DiagnosticChannels.APP_STARTUP, "DIAGNOSTICS_SESSION_CREATED",
            DiagnosticStatus.PASS,
            "session=${active.id} debug=${BuildConfig.DEBUG} source=${BuildConfig.SOURCE_REVISION}",
            mapOf(
                "session_id" to active.id,
                "source_revision" to BuildConfig.SOURCE_REVISION,
                "build_timestamp" to BuildConfig.BUILD_TIMESTAMP_UTC,
                "version_name" to BuildConfig.VERSION_NAME,
                "version_code" to BuildConfig.VERSION_CODE,
                "arm_reason" to reason,
            ),
        )
        armed = true
        installExceptionHook()
        return true
    }

    private fun isDebuggableFlag(context: Context): Boolean =
        runCatching {
            val flags = context.packageManager
                .getApplicationInfo(context.packageName, 0).flags
            flags and android.content.pm.ApplicationInfo.FLAG_DEBUGGABLE != 0
        }.getOrDefault(false)

    private fun writeStaticBuildFiles(context: Context, session: DiagnosticSession) {
        session.manifestDir.mkdirs()
        val buildInfo = JSONObject().apply {
            put("application_id", context.packageName)
            put("version_name", BuildConfig.VERSION_NAME)
            put("version_code", BuildConfig.VERSION_CODE)
            put("debug_build", BuildConfig.DEBUG)
            put("build_timestamp_utc", BuildConfig.BUILD_TIMESTAMP_UTC)
            put("source_revision_field", BuildConfig.SOURCE_REVISION)
        }
        File(session.manifestDir, "app_build_info.json").writeText(buildInfo.toString(2))
        File(session.manifestDir, "source_revision.json").writeText(
            JSONObject().put("source_sha", BuildConfig.SOURCE_REVISION).toString(2),
        )
        File(session.manifestDir, "device_info.json")
            .writeText(DeviceInfoCollector.collect(context, includeGpu = false).toString(2))
    }

    private var exceptionHookInstalled = false
    private fun installExceptionHook() {
        if (exceptionHookInstalled) return
        exceptionHookInstalled = true
        val previous = Thread.getDefaultUncaughtExceptionHandler()
        Thread.setDefaultUncaughtExceptionHandler { thread, throwable ->
            event(
                DiagnosticChannels.EXCEPTIONS, "UNCAUGHT_EXCEPTION",
                DiagnosticStatus.FAIL,
                "${thread.name}: ${throwable.javaClass.name}: ${throwable.message}",
                mapOf("stacktrace" to android.util.Log.getStackTraceString(throwable).take(8000)),
            )
            previous?.uncaughtException(thread, throwable)
        }
    }

    fun event(
        channel: String,
        type: String,
        status: DiagnosticStatus? = null,
        message: String? = null,
        fields: Map<String, Any?> = emptyMap(),
    ) {
        if (!armed) return
        recorder?.event(channel, type, status, message, fields)
    }

    /**
     * Called by the home screen when its first frame is displayed. Marks T_first_display and
     * starts the mandatory >=10s dynamic sampling window once.
     */
    fun onHomeFirstDisplay() {
        if (!armed) return
        event(
            DiagnosticChannels.APP_STARTUP, "HOME_FIRST_DISPLAY",
            DiagnosticStatus.PASS, "T2 sampling window armed",
        )
        if (samplingStarted.compareAndSet(false, true)) {
            mainHandler.post { performanceCollector?.start(PerformanceCollector.DEFAULT_WINDOW_MS) }
        }
    }

    sealed class ExportResult {
        data class Success(val zipFile: File, val uri: Uri, val entryCount: Int, val sha256: String) : ExportResult()
        data class Error(val message: String, val cause: Throwable? = null) : ExportResult()
    }

    /**
     * Builds the Evidence ZIP on a background thread. [onResult] is invoked on the main thread.
     * PixelCopy must happen on the main thread and is dispatched inside the exporter.
     */
    fun export(activity: Activity, onResult: (ExportResult) -> Unit) {
        if (!armed) {
            onResult(ExportResult.Error("diagnostics not armed in this build"))
            return
        }
        if (!exporting.compareAndSet(false, true)) {
            onResult(ExportResult.Error("export already in progress"))
            return
        }
        attachActivity(activity)
        val app = appContext
        val active = session
        if (app == null || active == null) {
            exporting.set(false)
            onResult(ExportResult.Error("diagnostic session not initialised"))
            return
        }
        Thread({
            val result = runCatching {
                val timing = com.yujian.ai.ui.recognition.v3.GalleryLight.current?.snapshot().orEmpty()
                File(active.manifestDir, "gallery_water_uptime_ms.json").writeText(JSONObject(timing).toString(2))
                EvidenceExporter(app, active, recorder!!, performanceCollector).export(activity)
            }.getOrElse {
                event(
                    DiagnosticChannels.EXCEPTIONS, "EXPORT_FAILED",
                    DiagnosticStatus.FAIL, it.message,
                    mapOf("stacktrace" to android.util.Log.getStackTraceString(it).take(8000)),
                )
                ExportResult.Error(it.javaClass.simpleName + ": " + it.message, it)
            }
            exporting.set(false)
            mainHandler.post { onResult(result) }
        }, "visual-diagnostics-export").start()
    }

    fun shareIntent(context: Context, uri: Uri): Intent {
        val intent = Intent(Intent.ACTION_SEND).apply {
            type = "application/zip"
            putExtra(Intent.EXTRA_STREAM, uri)
            putExtra(Intent.EXTRA_SUBJECT, "YUJIAN AGSL Evidence")
            addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
        }
        return Intent.createChooser(intent, "导出诊断 Evidence ZIP")
    }

    fun uriForFile(context: Context, file: File): Uri =
        FileProvider.getUriForFile(context, "${context.packageName}.fileprovider", file)
}
