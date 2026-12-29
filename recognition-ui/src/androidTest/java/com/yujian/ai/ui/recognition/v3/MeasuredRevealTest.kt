package com.yujian.ai.ui.recognition.v3

import android.content.Context
import android.content.ContextWrapper
import android.content.res.AssetManager
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.os.SystemClock
import android.util.Log
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.withFrameMillis
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.graphics.asImageBitmap
import androidx.core.view.WindowInsetsCompat
import androidx.test.core.app.ActivityScenario
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.filters.SdkSuppress
import androidx.test.platform.app.InstrumentationRegistry
import com.yujian.ai.ai.subject.ImmutableMaskBytes
import com.yujian.ai.ui.recognition.realm.FishBodyIntegrityClassifier
import com.yujian.ai.ui.recognition.realm.FishRealmRuntime
import com.yujian.ai.ui.recognition.realm.FishRealmSelector
import java.io.File
import java.util.UUID
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicBoolean
import java.util.concurrent.atomic.AtomicInteger
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withContext
import kotlinx.coroutines.Dispatchers
import org.json.JSONObject
import org.junit.Test
import org.junit.runner.RunWith

/**
 * Local renderer regression. Requires an explicitly pinned real, private fixture and the
 * corresponding installed APK's read-only resources. Never reads the app's private directory,
 * supplies an inference, writes a catch or publishes a handoff. No frame is a model result.
 */
@RunWith(AndroidJUnit4::class)
class MeasuredRevealTest {
    private val instrumentation = InstrumentationRegistry.getInstrumentation()
    private val args = InstrumentationRegistry.getArguments()
    private val test = instrumentation.targetContext
    private val application = "com.yujian.ai.uiv2"

    private class Sample(val elapsed: Long, val sequence: Long) {
        val submitted = AtomicBoolean()
        val committed = CountDownLatch(1)
    }

    @SdkSuppress(minSdkVersion = 30)
    @Test fun drawVerifiedPhoto() {
        PrivateScanFixture.read().use { f ->
            require(f.metadata.getString("quality") == "GOOD")
            val source = test.createPackageContext(application, 0)
            // Keep test storage and preferences isolated. Resolve only public packaged assets.
            val packaged = object : ContextWrapper(test) {
                override fun getAssets(): AssetManager = source.assets
                override fun getApplicationContext(): Context = this
            }
            val classes = packaged.assets.open("class_map.json").bufferedReader().use {
                JSONObject(it.readText()).getJSONArray("classes")
            }
            val key = f.metadata.getString("species")
            val name = (0 until classes.length()).map { classes.getJSONObject(it) }
                .single { it.getString("species_key") == key }.getString("common_name_zh")
            val background = source.resources.getIdentifier("kf00_agv6_clean_plate", "drawable", application)
            val bitmap = checkNotNull(BitmapFactory.decodeResource(source.resources, background,
                BitmapFactory.Options().apply { inScaled = false }))
            SharedAquaGlassPlate.register(bitmap.asImageBitmap())
            val catalog = checkNotNull(FishRealmRuntime.catalog(packaged))
            val candidates = FishRealmSelector.candidates(catalog.scenes)
            val requested = args.getString("scene") ?: f.metadata.getString("scene").substringBefore('@')
            require(candidates.any { it.id == requested })
            val id = UUID.randomUUID().toString()
            val attempt = (0..256).map { "replay-$id-$it" }
                .first { FishRealmSelector.pickForAttempt(candidates, it)?.id == requested }
            val owner = ScanOwner(id, attempt, UUID.randomUUID().toString(),
                f.metadata.getString("pixelSHA"), f.metadata.getLong("version"))
            val assets = checkNotNull(FishScanRenderAssetFactory.prepare(
                f.photo, f.png, f.contour, Rect(0f, 0f, 1f, 1f), ImmutableMaskBytes(f.binary),
                diagnostic = { Log.i("ScanReplay", "REPLAY $it") },
            ))
            val integrity = FishBodyIntegrityClassifier.classify(
                bounds = assets.fishBounds, coverage = assets.maskCoverage,
                photoAspect = assets.aspect, edgeCut = assets.edgeCut,
            )
            Log.i("ScanReplay","legacyArchive=${integrity.allowsStandaloneBFace} raw=${integrity.reason}")
            val face = InkGlyphFactory.typeface(test.assets)
            val ink = checkNotNull(InkRankBuilder.prepare(name, face))
            val shutter = checkNotNull(SharedShutterAsset.load(test))
            val shards = SharedShutterAsset.samples(ink, 264)
            check(shards.isNotEmpty())
            val tier = FishScanCelebrationTier.valueOf(args.getString("tier") ?: "FIRST_CATCH")
            val realm = runBlocking {
                withContext(Dispatchers.IO) {
                    checkNotNull(FishRealmRuntime.lockForAttempt(packaged, attempt, SystemClock.uptimeMillis()))
                }
            }
            check(realm.scene.id == requested && realm.attemptId == attempt)
            val step = mutableStateOf(Sample(-1, 0))
            val pen = AtomicInteger()
            val final = AtomicInteger()
            val collector = FishDrawReceiptCollector(attempt)
            val live = args.getString("mode") == "live"
            val end = CountDownLatch(1)
            val draws = AtomicInteger()
            try {
                ActivityScenario.launch(ComponentActivity::class.java).use { scenario ->
                    lateinit var screenHost: ComponentActivity
                    lateinit var view: ScanViewport
                    scenario.onActivity { host ->
                        screenHost = host
                        host.enableEdgeToEdge()
                        val metrics = host.windowManager.currentWindowMetrics
                        val box = metrics.bounds
                        val safe = WindowInsetsCompat.toWindowInsetsCompat(metrics.windowInsets)
                            .getInsets(WindowInsetsCompat.Type.systemBars() or WindowInsetsCompat.Type.displayCutout())
                        val base = ScanViewport(box.width().toFloat(), box.height().toFloat())
                        view = base.copy(safeTop = safe.top.toFloat(), safeLeft = safe.left.toFloat(),
                            safeRight = safe.right.toFloat())
                    }
                    val stage = ScanProjection.flow(owner, view, f.photo.width, f.photo.height)
                    val original = ScanPlate.prepare(stage, f.photo)
                    val locked = realm.forViewport(view)
                    val wave = checkNotNull(makeWave(original, assets, locked, f.metadata.getString("pngSHA")))
                    check(!RealmMaster.enabled || wave.master != null)
                    val photo = f.photo.asImageBitmap()
                    val clock = FishScanRevealController().apply {
                        start(0L)
                        onClassifierReady(1400L)
                        onMaskReady(1400L)
                        onResultPrepared(1400L)
                        setSafeScalePeak(stage.bounce(assets.fishBounds, assets.centroid).peak)
                    }
                    check(clock.sAtMs == 1400L)
                    Log.i("ScanReplay", "REPLAY_READY view=$view master=${wave.master != null} " +
                        "scene=${realm.scene.id} tier=$tier content=${f.contour.rawPointCount} live=$live")
                    scenario.onActivity { host ->
                        host.setContent {
                            val sample = step.value
                            val frame = clock.frame(clock.sAtMs + sample.elapsed)
                            if (live) LaunchedEffect(Unit) {
                                withFrameMillis { }
                                val at = SystemClock.uptimeMillis()
                                Log.i("ScanReplay", "REPLAY_S up=$at")
                                while (true) {
                                    withFrameMillis { }
                                    val t = SystemClock.uptimeMillis() - at
                                    step.value = Sample(t, step.value.sequence + 1)
                                    if (t >= 6200L) break
                                }
                            }
                            FishScanRevealOverlay(
                                photo, locked.image, assets, frame, name, face,
                                modifier = Modifier.drawWithContent {
                                    drawContent()
                                    if (sample.submitted.compareAndSet(false, true)) {
                                        draws.incrementAndGet()
                                        host.window.decorView.viewTreeObserver.registerFrameCommitCallback {
                                            sample.committed.countDown()
                                            if (sample.elapsed >= 6200L) end.countDown()
                                        }
                                    }
                                },
                                sceneCrop = locked.crop, shutterImage = shutter, shardSamples = shards,
                                inkAsset = ink, wave = wave, celebrationTier = tier,
                                drawReceiptKey = attempt, drawReceiptCollector = collector,
                                drawFrameSeq = sample.sequence, original = original,
                                onInkDrawn = { pen.incrementAndGet() }, onFinalDrawn = { final.incrementAndGet() },
                            )
                        }
                    }
                    try {
                        if (live) {
                            check(end.await(45, TimeUnit.SECONDS))
                        } else {
                            val times = (args.getString("times") ?: "0.76.340.670.780.1220.1700.1780.2020.2200.2290.2850.3580.3880.4250.4600.4720.4910.5040.5250.5510.5680.6060.6200")
                                .split('.').map(String::toLong)
                            require(times.size in 1..65 && times.first() >= 0 && times.last() <= 6200 &&
                                times.zipWithNext().all { it.first < it.second })
                            val output = args.getString("capture")?.let { folder ->
                                require(folder.matches(Regex("[a-zA-Z0-9_-]{1,64}")))
                                File(test.noBackupFilesDir, "scan-frames/$folder").also { check(it.mkdirs()) }
                            }
                            for ((i, ms) in times.withIndex()) {
                                val sample = Sample(ms, i + 1L)
                                Log.i("ScanReplay", "REPLAY_REQUEST s=$ms")
                                instrumentation.runOnMainSync { step.value = sample }
                                check(sample.committed.await(15, TimeUnit.SECONDS)) { "No real submission at $ms" }
                                Log.i("ScanReplay", "REPLAY_COMMITTED s=$ms up=${SystemClock.uptimeMillis()}")
                                if (output != null) {
                                    val screen = Bitmap.createBitmap(view.width.toInt(), view.height.toInt(),
                                        Bitmap.Config.ARGB_8888)
                                    try {
                                        val copy = CountDownLatch(1)
                                        val result = AtomicInteger(-1)
                                        instrumentation.runOnMainSync {
                                            android.view.PixelCopy.request(screenHost.window, screen, {
                                                result.set(it)
                                                copy.countDown()
                                            }, android.os.Handler(android.os.Looper.getMainLooper()))
                                        }
                                        check(copy.await(10, TimeUnit.SECONDS) && result.get() == android.view.PixelCopy.SUCCESS)
                                        check((screen.getPixel(screen.width / 2, screen.height / 2) and 0xffffff) != 0)
                                        File(output, "clock-$ms.png").outputStream().use {
                                            check(screen.compress(Bitmap.CompressFormat.PNG, 100, it))
                                        }
                                    } finally {
                                        screen.recycle()
                                    }
                                }
                            }
                        }
                        val receipt = collector.seal(attempt, SystemClock.uptimeMillis())
                        Log.i("ScanReplay", "REPLAY_END frames=${draws.get()} pen=${pen.get()} final=${final.get()} " +
                            "receipt=${receipt != null} reject=${collector.lastRejectReason}")
                        if (live || args.getString("times") == null) {
                            check(final.get() > 0 && pen.get() > 0 && receipt != null)
                        }
                        if (!live && args.getString("blend") == "true") {
                            val folder = requireNotNull(args.getString("capture"))
                            checkSubjectBlend(requireNotNull(wave.master), File(test.noBackupFilesDir,"scan-frames/$folder")) { ms ->
                                clock.frame(clock.sAtMs + ms).fishScale
                            }
                        }
                    } finally {
                        // Stop the continuous shutter clock before ActivityScenario waits for idle.
                        instrumentation.runOnMainSync { screenHost.finish() }
                    }
                }
            } finally {
                SharedAquaGlassPlate.clearForTest()
                FishRealmRuntime.resetForTest()
            }
        }
    }
}
