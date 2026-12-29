package com.yujian.ai.ui.welcome

import android.content.Context
import android.content.Intent
import android.os.Bundle
import androidx.compose.foundation.Image
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.res.painterResource
import androidx.core.view.WindowCompat
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.repeatOnLifecycle
import com.yujian.ai.MainActivity
import com.yujian.ai.R
import com.yujian.ai.YujianApp
import com.yujian.ai.session.UserSessionManager
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File

internal enum class Install { UNSEEN, IN_PROGRESS, EXISTING, SKIPPED, COMPLETED }
internal enum class Entry { CHECK, HOME, DAWN, DEMO }

internal fun eligible(state: Install, fresh: Boolean, history: Boolean) = when {
    state != Install.UNSEEN -> state
    fresh && !history -> Install.IN_PROGRESS
    else -> Install.EXISTING
}

// Only configuration recreation can keep a completed, still visible album alive.
internal fun resumeDemo(state: Install,sameProcess: Boolean,visible: Boolean,ownerUnchanged: Boolean) =
    ownerUnchanged && (state==Install.IN_PROGRESS || state==Install.COMPLETED && sameProcess && visible)

internal class Welcome(private val host: MainActivity, saved: Bundle?) {
    private val resume = saved?.getString("welcome.entry")
    private val restored = saved != null
    private val sameProcess = saved?.getLong("welcome.process")==process
    private companion object {
        val process = android.os.SystemClock.elapsedRealtimeNanos()
    }
    private val prefs by lazy { host.getSharedPreferences("welcome_v1", Context.MODE_PRIVATE) }
    private var generation = 0L
    private val sessions by lazy { UserSessionManager(host) }
    var entry by mutableStateOf(Entry.CHECK)
        private set
    var camera by mutableStateOf(false)
    var dawnTime by mutableDoubleStateOf(saved?.getDouble("welcome.time") ?: 0.0)
    var demo by mutableStateOf(saved?.getDoubleArray("welcome.demo")?.let { Demo.restore(it) } ?: Demo())

    fun save(out: Bundle) {
        out.putString("welcome.entry", if (entry==Entry.CHECK) resume else entry.name)
        out.putLong("welcome.process",process)
        out.putDouble("welcome.time",dawnTime)
        out.putDoubleArray("welcome.demo",demo.save())
    }

    suspend fun open() {
        entry = withContext(Dispatchers.IO) {
            runCatching {
                if (host.intent.action != Intent.ACTION_MAIN || !host.intent.hasCategory(Intent.CATEGORY_LAUNCHER) ||
                    restored && (resume == null || resume == Entry.HOME.name)) return@runCatching Entry.HOME
                val state = Install.valueOf(prefs.getString("state","UNSEEN")!!)
                generation = sessions.currentGeneration()
                @Suppress("DEPRECATION")
                val info = host.packageManager.getPackageInfo(host.packageName,0)
                val history = listOf("yujian_user_session","yujian_guest_archive").any {
                    host.getSharedPreferences(it,Context.MODE_PRIVATE).all.isNotEmpty()
                } || !File(host.filesDir,"guest_catches").list().isNullOrEmpty()
                val next = eligible(state,info.firstInstallTime==info.lastUpdateTime,history)
                if (state != next && !prefs.edit().putString("state",next.name).putLong("generation",generation).commit()) Entry.HOME
                else if (resumeDemo(next,sameProcess,resume==Entry.DEMO.name,
                    sessions.current()==null && generation==prefs.getLong("generation",0L))) {
                    if (state==Install.IN_PROGRESS && resume==null) demo = Demo(stage=Stage.PICK)
                    Entry.DEMO
                } else if (restored && resume!=Entry.DAWN.name) Entry.HOME else Entry.DAWN
            }.getOrDefault(Entry.HOME)
        }
    }

    fun current() = sessions.isGenerationCurrent(generation)
    fun record(value: Install) {
        if (prefs.getString("state",null)==Install.IN_PROGRESS.name)
            prefs.edit().putString("state",value.name).apply()
    }
    fun exit(capture: Boolean = false) {
        if (entry!=Entry.DEMO) return
        record(Install.SKIPPED)
        camera = capture && current()
        entry = Entry.HOME
    }
    fun release() { entry = Entry.HOME }

    @Composable
    fun Content(playback: Boolean) {
        val night by remember { derivedStateOf { entry==Entry.CHECK || entry==Entry.DAWN && dawnTime<480 ||
            entry==Entry.DEMO && (demo.stage==Stage.INTRO || demo.stage in Stage.SWIM..Stage.ID) } }
        DisposableEffect(night) {
            WindowCompat.getInsetsController(host.window,host.window.decorView).apply {
                isAppearanceLightStatusBars = !night
                isAppearanceLightNavigationBars = false
            }
            onDispose {}
        }
        when (entry) {
            Entry.CHECK -> FirstFrame()
            Entry.DEMO -> FirstCatch(this)
            else -> YujianApp(playback,this)
        }
    }
}

@Composable
internal fun FirstFrame() = Image(painterResource(R.drawable.startup_lake),null,
    Modifier.fillMaxSize(),contentScale=ContentScale.FillBounds)

internal suspend fun Lifecycle.frames(tick: (Double)->Boolean) {
    repeatOnLifecycle(Lifecycle.State.RESUMED) {
        var previous = withFrameNanos { it }
        while (true) {
            val now = withFrameNanos { it }
            if (!tick((now-previous)/1e9)) break
            previous = now
        }
    }
}
