package com.yujian.ai.ui.recognition.v3

import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.Deferred
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.graphics.ImageBitmap

/**
 * V3.2 R4 + V2.2 contract — Result Hero continuous delivery & per-attempt handoff.
 *
 * Carries the exact real fish cutout, locked fish-realm sceneId, shared EXIF-upright crop rect,
 * attempt identity, and immutable [FishVisualGeometrySnapshot] so concurrent or interleaved saves
 * never read another attempt's cutout, scene, or draw receipt.
 */
object FishScanResultHandoff {

    data class Frame(
        val imageId: String,
        val speciesName: String,
        val cutout: ImageBitmap?,
        val cutoutWidthPx: Int,
        val cutoutHeightPx: Int,
        val tintArgb: Int,
        val nameInkArgb: Int,
        val photoAspect: Float,
        val handedOffAtMs: Long,
        val sceneId: String? = null,
        /** Source crop rectangle in EXIF-upright photo pixels shared by Reveal & Result Face A. */
        val sharedCropRect: Rect? = null,
        val layoutVersion: Int = 1,
        val inkCenterNormX: Float = 0.5f,
        val inkCenterNormY: Float = 0.845f,
        val celebrationTier: String = "NORMAL",
        val safeBouncePeak: Float = 1.06f,
        /** V2.2: immutable attempt binding preventing cross-attempt reads during interleaved saves. */
        val attemptId: String? = null,
        /** V2.2: immutable side-channel contour + sealed two-loop draw receipt. */
        val visualSnapshot: FishVisualGeometrySnapshot? = null,
        val exifOrientation: Int = 1,
        val session: String? = null,
        val photoSha: String? = null,
        val version: Long = 0L,
        val ink: ImageBitmap? = null,
        val soft: ImageBitmap? = null,
        val realm: ImageBitmap? = null,
        val master: RealmMaster? = null,
        val verifiedMaskSha: String? = null,
        val captureTime: Long = 0L,
        val displayPlan: PhotoDisplayPlan? = null,
        val protectedSubject: ProtectedSubjectGeometry? = null,
        val visual:FlowR2VisualFrame?=null,
        val water:com.yujian.ai.ui.screens.FlowR2VisualWater?=null,
        val viewportHeightPx:Float=0f,
        val inkGeometry: ResultInkGeometry? = null,
    )

    private const val MAX_ATTEMPT_FRAMES = 2

    @Volatile
    private var frame: Frame? = null

    private val consumed = mutableSetOf<String>()
    private val framesByAttempt = LinkedHashMap<String, Frame>()
    // A precomposed result may have attempted to claim its frame before the reveal published it.
    private val publication = androidx.compose.runtime.mutableStateOf(0L)
    val publicationEpoch: Long get() = publication.value

    internal fun publish(frame: Frame, owner: ScanOwner?, token: Any?, selection: Selection?) {
        synchronized(framesByAttempt) {
            if (owner != null) {
                if (!isCurrent(owner, token) || owner.attempt != frame.attemptId ||
                    owner.session != frame.session || owner.image != frame.imageId ||
                    owner.sha != frame.photoSha || owner.version != frame.version) return
                val slot = deliveries.getValue(owner)
                val locked = selection?.takeIf {
                    it.owner == owner && it.mask == frame.verifiedMaskSha
                }
                if (slot.saveOnly) {
                    if (locked != null && (slot.selection == null || slot.selection == locked)) {
                        slot.selection = locked
                        frame.master?.let { offer(token,it) }
                        slot.notifySave(owner)
                    }
                    return
                }
                slot.selection = locked
            }
            this.frame = frame
            frame.attemptId?.takeIf { it.isNotBlank() }?.let { id ->
                framesByAttempt[id] = frame
                if (owner != null) deliveries[owner]?.notifySave(owner)
                publication.value = publication.value + 1L
                while (framesByAttempt.size > MAX_ATTEMPT_FRAMES) {
                    val first = framesByAttempt.keys.firstOrNull() ?: break
                    framesByAttempt.remove(first)
                    consumed.remove(first)
                }
            }
        }
    }

    /** The last published frame, kept for backward compatibility. Prefer [peekForAttempt]. */
    fun peek(): Frame? = frame

    /** Attempt-scoped lookup so interleaved saves never borrow another attempt's frame. */
    fun peekForAttempt(attemptId: String?): Frame? {
        if (attemptId.isNullOrBlank()) return null
        return synchronized(framesByAttempt) { framesByAttempt[attemptId] }
            ?: frame?.takeIf { it.attemptId == attemptId }
    }

    /** Consumption is one-shot. Subsequent compositions and saves only read
     * the immutable, identity-checked frame without consuming another event. */
    fun claim(session:String,attempt:String,image:String,sha:String,version:Long):Frame? =
        synchronized(framesByAttempt) {
            lookup(session,attempt,image,sha,version)?.takeIf { consumed.add(attempt) }
        }

    fun lookup(session: String, attempt: String, image: String, sha: String, version: Long) =
        peekForAttempt(attempt)?.takeIf {
            it.session == session && it.imageId == image && it.photoSha == sha && it.version == version
        }

    /** Only a still-fresh presentation is adopted; a replayed or stale frame falls back to photo. */
    fun adopt(imageId: String, speciesName: String, nowMs: Long, maxAgeMs: Long = 12_000L): Frame? {
        val candidate = frame ?: return null
        if (candidate.imageId != imageId) return null
        if (speciesName.isNotBlank() && candidate.speciesName != speciesName) return null
        if (nowMs - candidate.handedOffAtMs > maxAgeMs) return null
        return candidate
    }

    // Independent delivery. A claim remains an actual canvas receipt, never an asset notification.
    internal data class Selection(
        val owner: ScanOwner, val mask: String, val scene: String, val revision: Int, val sceneSha: String,
    ) {
        fun accepts(spec: RealmSpec) = owner == spec.owner && mask == spec.maskSha &&
            scene == spec.scene && revision == spec.revision && sceneSha == spec.sceneSha

        fun <T : Any> choose(early: T?, latest: T?, spec: (T) -> RealmSpec, valid: (T) -> Boolean): T? {
            fun usable(value: T) = accepts(spec(value)) && valid(value)
            return latest?.takeIf(::usable) ?: early?.takeIf(::usable)
        }
    }

    private class Delivery(val token: Any) {
        var selection: Selection? = null
        var latest: RealmMaster? = null
        var pending: CompletableDeferred<RealmMaster?>? = null
        var saveOnly = false

        fun notifySave(owner: ScanOwner) {
            val waiter = pending ?: return
            val verified = if (saveOnly) {
                latest?.takeIf { selection?.accepts(it.spec) == true && it.spec.owner == owner &&
                    it.proof != null && it.canArchive && !it.raw.isRecycled } ?: return
            } else asset(owner) ?: return
            pending = null
            if (saveOnly) deliveries.remove(owner)
            waiter.complete(verified)
        }

        fun retire() { pending?.complete(null) }
    }
    private val deliveries = linkedMapOf<ScanOwner, Delivery>()

    internal fun register(owner: ScanOwner): Any = synchronized(framesByAttempt) {
        val token = Any()
        deliveries.put(owner, Delivery(token))?.retire()
        while (deliveries.size > 3) deliveries.remove(deliveries.keys.first())?.retire()
        token
    }

    internal fun isCurrent(owner: ScanOwner, token: Any?): Boolean = synchronized(framesByAttempt) {
        token != null && deliveries[owner]?.token === token
    }

    internal fun offer(token: Any?, master: RealmMaster) = synchronized(framesByAttempt) {
        val slot = deliveries[master.spec.owner] ?: return@synchronized
        if (slot.token !== token || slot.selection?.accepts(master.spec) == false ||
            !master.canArchive || master.proof == null || slot.latest === master) return@synchronized
        slot.latest = master
        slot.notifySave(master.spec.owner)
        if (slot.saveOnly) return@synchronized
        publication.value = publication.value + 1
    }

    // A reduced-motion or confirmation path has no canvas frame. The same
    // independently selected mask and locked scene are still mandatory.
    internal fun offerVerified(token: Any?, selection: Selection, master: RealmMaster) {
        synchronized(framesByAttempt) {
            val slot = deliveries[selection.owner] ?: return
            if (slot.token !== token || !selection.accepts(master.spec) ||
                !master.canArchive || master.proof == null ||
                slot.selection?.let { it != selection } == true) return
            slot.selection = selection
            offer(token, master)
            slot.notifySave(selection.owner)
        }
    }

    /** Subscribe atomically, without extending navigation or the lifetime of an attempt. */
    fun pendingSave(owner: ScanOwner): Deferred<RealmMaster?>? = synchronized(framesByAttempt) {
        val slot = deliveries[owner] ?: return@synchronized null
        if (slot.saveOnly) return@synchronized null
        slot.pending ?: CompletableDeferred<RealmMaster?>().also {
            slot.pending = it
            slot.notifySave(owner)
        }
    }

    /** Bind at reveal, even when its canvas could not detach yet. A late seal may complete it. */
    fun asset(owner: ScanOwner): RealmMaster? = synchronized(framesByAttempt) {
        val slot = deliveries[owner] ?: return@synchronized null
        if (slot.saveOnly) return@synchronized null
        val selection = slot.selection ?: return@synchronized null
        val early = framesByAttempt[owner.attempt]?.master
        selection.choose(early, slot.latest, { it.spec }) {
            !it.raw.isRecycled && it.canArchive && (!it.derivedOnly || it.proof != null)
        }
    }

    fun clearAttempt(attemptId: String, saved: Boolean = false) {
        synchronized(framesByAttempt) {
            // The saved destination can outlive its composition. Drop all presentation
            // frames, but keep the bounded, exact-token receiver for the committed row.
            // Cancellation, account teardown and token replacement still retire it.
            for (owner in deliveries.keys.filter { it.attempt == attemptId }) {
                val slot = deliveries.getValue(owner)
                if (saved && slot.pending?.isActive == true) {
                    slot.saveOnly = true
                    slot.notifySave(owner)
                } else deliveries.remove(owner)?.retire()
            }
            framesByAttempt.remove(attemptId)
            consumed.remove(attemptId)
            if (frame?.attemptId == attemptId) frame = null
        }
    }

    fun clear() {
        frame = null
        synchronized(framesByAttempt) { deliveries.values.forEach { it.retire() }; deliveries.clear(); framesByAttempt.clear(); consumed.clear() }
    }
}
