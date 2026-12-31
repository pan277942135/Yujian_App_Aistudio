package com.yujian.ai.ui.recognition.realm

import android.content.Context
import android.content.pm.ApplicationInfo
import android.util.Log
import androidx.compose.ui.graphics.ImageBitmap
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock

/**
 * Process-wide fish-realm selection state (V3.2 R2 §05 "一次随机，全流程锁定").
 *
 * One attempt locks exactly one scene. Everything after that — K06 reveal, K07/K08 stage, K09/K10,
 * K11 A face, K12 B face and the saved detail page — reads [lastLocked] instead of drawing again.
 * Recomposition, page navigation, flips, rotation and process restore therefore cannot re-roll.
 */
object FishRealmRuntime {
    private const val TAG = "YujianV3Reveal"
    private const val MANIFEST = "fish_realm/fish_realm.json"
    private const val FORCE_FILE = "v3_force_scene"

    /** Reference viewport used to freeze the cover-crop window; containers may differ later. */
    const val REFERENCE_W = 1080
    const val REFERENCE_H = 1870

    data class LockedScene(
        val attemptId: String,
        val scene: FishRealmScene,
        val image: ImageBitmap,
        val crop: FishRealmCropRect,
        val sourceWidth: Int,
        val sourceHeight: Int,
        val poolVersion: Int,
        val seedUnit: Float,
        val lockedAtMs: Long,
        val forced: Boolean,
        val back: FishRealmAssetResult.Ready? = null,
        val material: String = "A",
        val route: String = "center",
        val duration: Int = 6200,
    ) {
        val binding: FishRealmBinding
            get() = FishRealmBinding(
                sceneId = scene.id,
                sceneVersion = scene.version,
                poolVersion = poolVersion,
                assetSha256 = scene.sha256,
                anchorX = scene.anchorX,
                anchorY = scene.anchorY,
                cropStrategyVersion = FishRealmCrop.STRATEGY_VERSION,
                crop = crop,
            )
    }

    @Volatile
    var lastLocked: LockedScene? = null
        private set

    /**
     * §07: what this attempt's reveal decided about the real body. The B face must obey it — a clipped
     * or unusable body may never be presented as a standalone fish, it keeps the original photo instead.
     */
    @Volatile
    var lastIntegrity: FishBodyIntegrity? = null
        private set

    private val lockedByAttempt = LinkedHashMap<String, LockedScene>()
    private val integrityByAttempt = LinkedHashMap<String, FishBodyIntegrity>()
    private const val MAX_ATTEMPT_CACHE = 6

    fun recordIntegrity(value: FishBodyIntegrity) {
        lastIntegrity = value
        lastLocked?.attemptId?.takeIf { it.isNotBlank() }?.let { id ->
            synchronized(integrityByAttempt) {
                integrityByAttempt[id] = value
                while (integrityByAttempt.size > MAX_ATTEMPT_CACHE) {
                    val first = integrityByAttempt.keys.firstOrNull() ?: break
                    integrityByAttempt.remove(first)
                }
            }
        }
    }

    fun recordIntegrityForAttempt(attemptId: String, value: FishBodyIntegrity) {
        lastIntegrity = value
        if (attemptId.isBlank()) return
        synchronized(integrityByAttempt) {
            integrityByAttempt[attemptId] = value
            while (integrityByAttempt.size > MAX_ATTEMPT_CACHE) {
                val first = integrityByAttempt.keys.firstOrNull() ?: break
                integrityByAttempt.remove(first)
            }
        }
    }

    fun lockedFor(attemptId: String): LockedScene? {
        if (attemptId.isBlank()) return null
        return synchronized(lockedByAttempt) { lockedByAttempt[attemptId] }
            ?: lastLocked?.takeIf { it.attemptId == attemptId }
    }

    fun integrityFor(attemptId: String): FishBodyIntegrity? {
        if (attemptId.isBlank()) return null
        return synchronized(integrityByAttempt) { integrityByAttempt[attemptId] }
    }

    @Volatile
    private var catalogCache: FishRealmCatalog? = null

    private val mutex = Mutex()
    private var loader: FishRealmAssetLoader? = null
    private var loaderContext: Context? = null

    fun catalog(context: Context): FishRealmCatalog? {
        catalogCache?.let { return it }
        val parsed = runCatching {
            context.assets.open(MANIFEST).use { it.readBytes() }.decodeToString()
        }.getOrElse {
            Log.w(TAG, "V32_SCENE_CATALOG_MISSING $MANIFEST")
            return null
        }.let { raw -> FishRealmCatalogParser.parse(raw) }
        parsed.onFailure {
            Log.w(TAG, "V32_SCENE_CATALOG_INVALID ${it.message}")
        }
        return parsed.getOrNull()?.also { catalog ->
            catalogCache = catalog
            Log.i(
                TAG,
                "V32_SCENE_CATALOG pool=v${catalog.poolVersion} scenes=" +
                    catalog.scenes.joinToString("|") { "${it.key}w${it.weight}a${it.anchorX}/${it.anchorY}" } +
                    " rejected=${catalog.rejected.size}",
            )
        }
    }

    /**
     * Locks the scene for one attempt. Idempotent: a second call with the same attempt id returns
     * the same object and never decodes again. A different attempt re-rolls (and may land on the
     * same scene, which the contract allows at 1:1 weights).
     */
    suspend fun lockForAttempt(
        context: Context,
        attemptId: String,
        nowMs: Long,
        referenceWidth: Int = REFERENCE_W,
        referenceHeight: Int = REFERENCE_H,
        reduceMotion: Boolean = false,
    ): LockedScene? = selectScene(context, attemptId, nowMs, referenceWidth, referenceHeight, reduceMotion, null)

    // Rebuilding a single existing record must never replace the foreground scan.
    internal suspend fun recoveryScene(context: Context, attemptId: String, nowMs: Long,
                                       width: Int, height: Int): LockedScene? {
        if (!com.yujian.ai.ui.recognition.v3.V131.presentation) return null
        val config = com.yujian.ai.ui.recognition.v3.V131Options()
        return selectScene(context, attemptId, nowMs, width, height, false, config)
    }

    private suspend fun selectScene(context: Context, attemptId: String, nowMs: Long,
        referenceWidth: Int, referenceHeight: Int, reduceMotion: Boolean,
        recovery: com.yujian.ai.ui.recognition.v3.V131Options?
    ): LockedScene? = mutex.withLock {
        if (recovery == null) lockedFor(attemptId)?.let { return@withLock it }

        val catalog = catalog(context) ?: run {
            Log.w(TAG, "V32_SCENE_UNAVAILABLE reason=CATALOG_UNAVAILABLE attempt=$attemptId")
            return@withLock null
        }
        val option = if (com.yujian.ai.recognition.ui.BuildConfig.V101_QA)
            com.yujian.ai.ui.recognition.v3.V101Receipt.option(attemptId)?.selected
        else forcedSceneId(context) ?: if (com.yujian.ai.ui.recognition.v3.V131.presentation) "auto" else null
        val options = option.orEmpty().split(':')
        val request = if (RealmPairs.active) option?.substringBefore(':') else option
        val paired = RealmPairs.active && request !in setOf("shallows", "deep")
        val ordinary = paired && !reduceMotion && (recovery?.enabled ?: com.yujian.ai.ui.recognition.v3.V131.enabled(attemptId))
        val duration = RealmPairs.duration(options.getOrNull(3)?.toIntOrNull(), paired, ordinary)
        val modern = ordinary && duration == 7800
        val brookReady = paired && request == RealmPairs.brook.scene.id
        val pool = if (paired) RealmPairs.eligible(modern, brookReady) else catalog.scenes
        val forcedId = if (paired) (request ?: "r262_valley").takeUnless { it == "auto" } else request
        val candidates = if (forcedId != null) {
            pool.filter { it.id == forcedId }
        } else {
            FishRealmSelector.candidates(pool)
        }
        val seedUnit = if (forcedId != null) 0f else FishRealmSelector.unitFraction(attemptId)
        val scene = FishRealmSelector.pick(candidates, seedUnit) ?: run {
            Log.w(TAG, "V32_SCENE_UNAVAILABLE reason=NO_CANDIDATE attempt=$attemptId")
            return@withLock null
        }
        // A broken first choice retries the remaining valid entries instead of dropping the reveal.
        val ordered = (listOf(scene) + candidates.filter { it.key != scene.key })
        val activeLoader = loaderFor(context)
        var back: FishRealmAssetResult.Ready? = null
        var ready: FishRealmAssetResult.Ready? = null
        var lastReason = "NO_ASSET"
        for (candidate in ordered) {
            when (val asset = activeLoader.load(candidate)) {
                is FishRealmAssetResult.Ready -> {
                    if (paired) {
                        val second = RealmPairs.back(candidate)
                        val card = second?.let { activeLoader.load(it) }
                        if (card !is FishRealmAssetResult.Ready || card.scene != second ||
                            !card.shaVerified || !asset.shaVerified) {
                            activeLoader.forget(candidate)
                            lastReason = "BFACE_" + ((card as? FishRealmAssetResult.Unavailable)?.reason ?: "INVALID")
                            Log.w(TAG, "Rejected pair ${candidate.key} $lastReason")
                            continue
                        }
                        back = card
                    }
                    ready = asset
                    break
                }
                is FishRealmAssetResult.Unavailable -> lastReason = asset.reason
            }
        }
        val resolved = ready ?: run {
            Log.w(TAG, "V32_SCENE_UNAVAILABLE reason=$lastReason attempt=$attemptId")
            return@withLock null
        }
        val drained = FishRealmCrop.keepSurfaceBand(
            FishRealmCrop.cover(
                sourceWidth = resolved.sourceWidth,
                sourceHeight = resolved.sourceHeight,
                targetWidth = referenceWidth.toFloat(),
                targetHeight = referenceHeight.toFloat(),
                anchorX = resolved.scene.anchorX,
                anchorY = resolved.scene.anchorY,
            ),
            sourceHeight = resolved.sourceHeight,
        )
        val locked = LockedScene(
            attemptId = attemptId,
            scene = resolved.scene,
            image = resolved.image,
            crop = if (paired) RealmPairs.crop(resolved.scene, resolved.sourceWidth, resolved.sourceHeight,
                referenceWidth.toFloat(), referenceHeight.toFloat()) else drained,
            back = back,
            route = options.getOrNull(2)?.takeIf { paired && it in setOf("left","center","right") } ?: "center",
            duration = duration,
            material = if (paired) options.getOrNull(1)?.takeIf { it == "B" || it == "C" } ?: "A" else "A",
            sourceWidth = resolved.sourceWidth,
            sourceHeight = resolved.sourceHeight,
            poolVersion = if (paired && resolved.scene.version == 1) 10 else if (modern) 3 else if (paired) 2 else catalog.poolVersion,
            seedUnit = seedUnit,
            lockedAtMs = nowMs,
            forced = forcedId != null,
        )
        if (recovery != null) return@withLock if (modern) locked.copy(material = recovery.token) else null
        lastLocked = locked
        synchronized(lockedByAttempt) {
            lockedByAttempt[attemptId] = locked
            while (lockedByAttempt.size > MAX_ATTEMPT_CACHE) {
                val first = lockedByAttempt.keys.firstOrNull() ?: break
                lockedByAttempt.remove(first)
            }
        }
        Log.i(
            TAG,
            "V32_SCENE_PICK attempt=$attemptId id=${locked.scene.key} pool=v${locked.poolVersion} " +
                "unit=${(seedUnit * 1000f).toInt() / 1000f} forced=${locked.forced} " +
                "crop=${cropReceipt(locked)} decodeMs=${resolved.decodeMs} lockedAt=$nowMs " +
                "sha=${locked.scene.sha256.take(12)}",
        )
        locked
    }

    fun cropReceipt(locked: LockedScene): String =
        "[%.0f,%.0f,%.0fx%.0f]".format(locked.crop.left, locked.crop.top, locked.crop.width, locked.crop.height)

    /** Debug-only forced scene (the "same fish, both scenes" evidence run). Never set in production. */
    private fun forcedSceneId(context: Context): String? {
        if (!isDebuggable(context)) return null
        return runCatching {
            val file = context.getExternalFilesDir(null)?.resolve(FORCE_FILE)
            if (file != null && file.exists()) file.readText().trim().takeIf { it.isNotEmpty() } else null
        }.getOrNull()
    }

    private fun isDebuggable(context: Context): Boolean =
        (context.applicationInfo.flags and ApplicationInfo.FLAG_DEBUGGABLE) != 0

    // Share the bounded, SHA-verified packaged artwork only. Restoring a catch must
    // neither select a new scene nor change the current recognition attempt.
    internal suspend fun archivedArt(context: Context, scene: FishRealmScene): FishRealmAssetResult =
        loaderFor(context).load(scene)

    @Synchronized
    private fun loaderFor(context: Context): FishRealmAssetLoader {
        val app = context.applicationContext
        loader?.takeIf { loaderContext === app }?.let { return it }
        return FishRealmAssetLoader(app).also {
            loader = it
            loaderContext = app
        }
    }

    /** Test seam: forget everything (new attempt ids still re-roll on their own). */
    fun resetForTest() {
        lastLocked = null
        lastIntegrity = null
        synchronized(lockedByAttempt) { lockedByAttempt.clear() }
        synchronized(integrityByAttempt) { integrityByAttempt.clear() }
        catalogCache = null
        loader = null
        loaderContext = null
    }
}
