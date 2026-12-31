package com.yujian.ai.ui.recognition.v3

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

    fun publish(frame: Frame) {
        this.frame = frame
        frame.attemptId?.takeIf { it.isNotBlank() }?.let { id ->
            synchronized(framesByAttempt) {
                framesByAttempt[id] = frame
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
    private val deliveries = linkedMapOf<ScanOwner, Pair<Any, RealmMaster?>>()

    internal fun register(owner: ScanOwner): Any = synchronized(framesByAttempt) {
        val token = Any()
        deliveries[owner] = token to deliveries[owner]?.second
        while (deliveries.size > 3) deliveries.remove(deliveries.keys.first())
        token
    }

    internal fun isCurrent(owner: ScanOwner, token: Any?): Boolean = synchronized(framesByAttempt) {
        token != null && deliveries[owner]?.first === token
    }

    internal fun offer(token: Any?, master: RealmMaster) = synchronized(framesByAttempt) {
        val owner = master.spec.owner
        if (token != null && isCurrent(owner, token) && master.canArchive && master.proof != null) {
            deliveries[owner] = token to master
            publication.value = publication.value + 1
        }
    }

    fun asset(owner: ScanOwner): RealmMaster? = synchronized(framesByAttempt) {
        deliveries[owner]?.second?.takeIf { it.spec.owner == owner && it.canArchive }
    }

    fun clearAttempt(attemptId: String) {
        synchronized(framesByAttempt) { deliveries.keys.removeAll { it.attempt == attemptId }; framesByAttempt.remove(attemptId); consumed.remove(attemptId) }
        if (frame?.attemptId == attemptId) frame = null
    }

    fun clear() {
        frame = null
        synchronized(framesByAttempt) { deliveries.clear(); framesByAttempt.clear(); consumed.clear() }
    }
}
