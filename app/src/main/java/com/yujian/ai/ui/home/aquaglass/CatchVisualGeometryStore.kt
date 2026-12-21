package com.yujian.ai.ui.home.aquaglass

import android.content.Context
import android.util.Log
import com.yujian.ai.ui.recognition.realm.FishRealmCropRect
import com.yujian.ai.ui.recognition.v3.FishDrawReceiptCollector
import com.yujian.ai.ui.recognition.v3.FishScanBFaceComposer
import com.yujian.ai.ui.recognition.v3.FishVisualGeometrySnapshot
import org.json.JSONObject
import java.io.File
import java.io.FileOutputStream

/**
 * V2.2 read-side eligibility decision (`AIStudio_KF00_V22_FINAL.md` §01.6).
 */
enum class FishFilmDecision {
    OFF,
    HOME_ONLY,
    HOME_AND_FLIP,
}

enum class FishFilmRejectReason {
    NONE,
    NO_RECORD,
    PASS1_MISSING,
    PASS2_MISSING,
    ZERO_ALPHA,
    SOURCE_CHANGED,
    ATTEMPT_MISMATCH,
    BAD_PATH,
    B_POSE_MISSING,
    SCENE_MISMATCH,
    NOT_READY,
    REDUCE_MOTION,
}

/**
 * Persisted sidecar record for one saved catch (`filesDir/visual_geometry_v1/`).
 * Stores identity, upright dims, EXIF, binary Float32 LE path file reference, sealed two-loop
 * draw receipt, and optional standalone B-face pose/scene binding.
 */
data class CatchVisualGeometryRecord(
    val schema: Int,
    val ownerScope: String,
    val clientRecordId: String,
    val recordId: String,
    val generation: Long,
    val imageId: String,
    val attemptId: String,
    val sourceVersion: String,
    val sourceSha256: String,
    val uprightWidthPx: Int,
    val uprightHeightPx: Int,
    val exifOrientation: Int,
    val pathFileName: String,
    val segmentCount: Int,
    val pathSha256: String,
    val contourSha256: String,
    val centroidX: Float,
    val centroidY: Float,
    val isVerticalFish: Boolean,
    val trusted: Boolean,
    val complete: Boolean,
    val closed: Boolean,
    val accepted: Boolean,
    val committed: Boolean,
    val pass1Valid: Boolean,
    val pass2Valid: Boolean,
    val pass1EarlyAlpha: Float,
    val pass2EarlyAlpha: Float,
    val pass1Peak: Float,
    val pass2Peak: Float,
    val standaloneOk: Boolean,
    val sceneId: String?,
    val sceneVersion: Int,
    val sceneSha256: String?,
    val sceneCrop: FishRealmCropRect?,
    val bFaceFilePath: String?,
    val bFaceSha256: String?,
    val cutoutFilePath: String?,
    val targetW: Int,
    val targetH: Int,
    val cutoutWidthPx: Int,
    val cutoutHeightPx: Int,
    val cutoutDstLeft: Float,
    val cutoutDstTop: Float,
    val cutoutDstRight: Float,
    val cutoutDstBottom: Float,
    val algorithmVersion: String,
) {
    /** Decoded and validated Float32 LE contour segments loaded only from sidecar binary file. */
    fun loadVerifiedPathBytes(baseDir: File): ByteArray? {
        if (pathFileName.isBlank() || pathFileName.contains("..") || pathFileName.contains('/')) return null
        val file = File(baseDir, pathFileName)
        if (!file.exists() || file.length() <= 0L || file.length() > FishVisualGeometrySnapshot.MAX_PATH_BYTES) {
            return null
        }
        val bytes = runCatching { file.readBytes() }.getOrNull() ?: return null
        if (FishVisualGeometrySnapshot.sha256Hex(bytes) != pathSha256) return null
        if (!FishVisualGeometrySnapshot.validatePathBytes(bytes)) return null
        return bytes
    }

    fun toJson(): JSONObject = JSONObject().apply {
        put("schema", schema)
        put("ownerScope", ownerScope)
        put("clientRecordId", clientRecordId)
        put("recordId", recordId)
        put("generation", generation)
        put("imageId", imageId)
        put("attemptId", attemptId)
        put("sourceVersion", sourceVersion)
        put("sourceSha256", sourceSha256)
        put("uprightWidthPx", uprightWidthPx)
        put("uprightHeightPx", uprightHeightPx)
        put("exifOrientation", exifOrientation)
        put("pathFileName", pathFileName)
        put("segmentCount", segmentCount)
        put("pathSha256", pathSha256)
        put("contourSha256", contourSha256)
        put("centroidX", centroidX.toDouble())
        put("centroidY", centroidY.toDouble())
        put("isVerticalFish", isVerticalFish)
        put("trusted", trusted)
        put("complete", complete)
        put("closed", closed)
        put("accepted", accepted)
        put("committed", committed)
        put("pass1Valid", pass1Valid)
        put("pass2Valid", pass2Valid)
        put("pass1EarlyAlpha", pass1EarlyAlpha.toDouble())
        put("pass2EarlyAlpha", pass2EarlyAlpha.toDouble())
        put("pass1Peak", pass1Peak.toDouble())
        put("pass2Peak", pass2Peak.toDouble())
        put("standaloneOk", standaloneOk)
        put("sceneId", sceneId.orEmpty())
        put("sceneVersion", sceneVersion)
        put("sceneSha256", sceneSha256.orEmpty())
        sceneCrop?.let { c ->
            put("sceneCrop", JSONObject().apply {
                put("left", c.left.toDouble())
                put("top", c.top.toDouble())
                put("width", c.width.toDouble())
                put("height", c.height.toDouble())
            })
        }
        put("bFaceFilePath", bFaceFilePath.orEmpty())
        put("bFaceSha256", bFaceSha256.orEmpty())
        put("cutoutFilePath", cutoutFilePath.orEmpty())
        put("targetW", targetW)
        put("targetH", targetH)
        put("cutoutWidthPx", cutoutWidthPx)
        put("cutoutHeightPx", cutoutHeightPx)
        put("cutoutDstLeft", cutoutDstLeft.toDouble())
        put("cutoutDstTop", cutoutDstTop.toDouble())
        put("cutoutDstRight", cutoutDstRight.toDouble())
        put("cutoutDstBottom", cutoutDstBottom.toDouble())
        put("algorithmVersion", algorithmVersion)
    }

    companion object {
        fun fromJson(json: JSONObject): CatchVisualGeometryRecord? {
            if (json.optInt("schema", -1) != FishVisualGeometrySnapshot.SCHEMA_VERSION) return null
            val owner = json.optString("ownerScope").takeIf { it.isNotBlank() } ?: return null
            val clientId = json.optString("clientRecordId").takeIf { it.isNotBlank() } ?: return null
            val recordId = json.optString("recordId").takeIf { it.isNotBlank() } ?: return null
            val pathSha = json.optString("pathSha256").takeIf { it.isNotBlank() } ?: return null
            val contourSha = json.optString("contourSha256").takeIf { it.isNotBlank() } ?: return null
            val cropObj = json.optJSONObject("sceneCrop")
            val crop = cropObj?.let {
                FishRealmCropRect(
                    left = it.optDouble("left", 0.0).toFloat(),
                    top = it.optDouble("top", 0.0).toFloat(),
                    width = it.optDouble("width", 0.0).toFloat(),
                    height = it.optDouble("height", 0.0).toFloat(),
                )
            }
            return CatchVisualGeometryRecord(
                schema = FishVisualGeometrySnapshot.SCHEMA_VERSION,
                ownerScope = owner,
                clientRecordId = clientId,
                recordId = recordId,
                generation = json.optLong("generation", 0L),
                imageId = json.optString("imageId"),
                attemptId = json.optString("attemptId"),
                sourceVersion = json.optString("sourceVersion"),
                sourceSha256 = json.optString("sourceSha256"),
                uprightWidthPx = json.optInt("uprightWidthPx", 0),
                uprightHeightPx = json.optInt("uprightHeightPx", 0),
                exifOrientation = json.optInt("exifOrientation", 1),
                pathFileName = json.optString("pathFileName"),
                segmentCount = json.optInt("segmentCount", 0),
                pathSha256 = pathSha,
                contourSha256 = contourSha,
                centroidX = json.optDouble("centroidX", 0.5).toFloat(),
                centroidY = json.optDouble("centroidY", 0.5).toFloat(),
                isVerticalFish = json.optBoolean("isVerticalFish", false),
                trusted = json.optBoolean("trusted", false),
                complete = json.optBoolean("complete", false),
                closed = json.optBoolean("closed", false),
                accepted = json.optBoolean("accepted", false),
                committed = json.optBoolean("committed", false),
                pass1Valid = json.optBoolean("pass1Valid", false),
                pass2Valid = json.optBoolean("pass2Valid", false),
                pass1EarlyAlpha = json.optDouble("pass1EarlyAlpha", 0.0).toFloat(),
                pass2EarlyAlpha = json.optDouble("pass2EarlyAlpha", 0.0).toFloat(),
                pass1Peak = json.optDouble("pass1Peak", 0.0).toFloat(),
                pass2Peak = json.optDouble("pass2Peak", 0.0).toFloat(),
                standaloneOk = json.optBoolean("standaloneOk", false),
                sceneId = json.optString("sceneId").takeIf { it.isNotBlank() },
                sceneVersion = json.optInt("sceneVersion", 0),
                sceneSha256 = json.optString("sceneSha256").takeIf { it.isNotBlank() },
                sceneCrop = crop,
                bFaceFilePath = json.optString("bFaceFilePath").takeIf { it.isNotBlank() },
                bFaceSha256 = json.optString("bFaceSha256").takeIf { it.isNotBlank() },
                cutoutFilePath = json.optString("cutoutFilePath").takeIf { it.isNotBlank() },
                targetW = json.optInt("targetW", 0),
                targetH = json.optInt("targetH", 0),
                cutoutWidthPx = json.optInt("cutoutWidthPx", 0),
                cutoutHeightPx = json.optInt("cutoutHeightPx", 0),
                cutoutDstLeft = json.optDouble("cutoutDstLeft", 0.0).toFloat(),
                cutoutDstTop = json.optDouble("cutoutDstTop", 0.0).toFloat(),
                cutoutDstRight = json.optDouble("cutoutDstRight", 0.0).toFloat(),
                cutoutDstBottom = json.optDouble("cutoutDstBottom", 0.0).toFloat(),
                algorithmVersion = json.optString("algorithmVersion"),
            )
        }
    }
}

/** Evaluated read decision paired with explicit reject reason and verified path bytes. */
data class FishFilmVerification(
    val decision: FishFilmDecision,
    val reason: FishFilmRejectReason,
    val record: CatchVisualGeometryRecord? = null,
    val pathBytes: ByteArray? = null,
)

/**
 * Pure decision engine matching `AIStudio_KF00_V22_FINAL.md` §01.6 and `dev/FishFilmReference.kt`.
 * Never constructs expected identity from the candidate record itself!
 */
object FishFilmDecisionEngine {
    fun decide(
        expectedOwnerScope: String,
        expectedRecordId: String,
        expectedSourceSha256: String?,
        record: CatchVisualGeometryRecord?,
        pathBytesValid: Boolean,
        bAssetsExistAndMatch: Boolean,
        reduceMotion: Boolean,
    ): Pair<FishFilmDecision, FishFilmRejectReason> {
        if (reduceMotion) return FishFilmDecision.OFF to FishFilmRejectReason.REDUCE_MOTION
        if (record == null) return FishFilmDecision.OFF to FishFilmRejectReason.NO_RECORD
        if (!record.committed) return FishFilmDecision.OFF to FishFilmRejectReason.NOT_READY
        if (record.schema != FishVisualGeometrySnapshot.SCHEMA_VERSION) return FishFilmDecision.OFF to FishFilmRejectReason.BAD_PATH
        if (expectedOwnerScope.isBlank() || record.ownerScope != expectedOwnerScope) {
            return FishFilmDecision.OFF to FishFilmRejectReason.ATTEMPT_MISMATCH
        }
        if (expectedRecordId.isBlank() ||
            (record.recordId != expectedRecordId && record.clientRecordId != expectedRecordId)
        ) {
            return FishFilmDecision.OFF to FishFilmRejectReason.ATTEMPT_MISMATCH
        }
        if (!expectedSourceSha256.isNullOrBlank() && record.sourceSha256 != expectedSourceSha256) {
            return FishFilmDecision.OFF to FishFilmRejectReason.SOURCE_CHANGED
        }
        if (!record.trusted || !record.complete || !record.closed || !record.accepted || !pathBytesValid) {
            return FishFilmDecision.OFF to FishFilmRejectReason.BAD_PATH
        }
        if (!record.pass1Valid) return FishFilmDecision.OFF to FishFilmRejectReason.PASS1_MISSING
        if (!record.pass2Valid) return FishFilmDecision.OFF to FishFilmRejectReason.PASS2_MISSING
        if (record.pass1EarlyAlpha <= FishDrawReceiptCollector.MIN_EFFECTIVE_ALPHA ||
            record.pass2EarlyAlpha <= FishDrawReceiptCollector.MIN_EFFECTIVE_ALPHA
        ) {
            return FishFilmDecision.OFF to FishFilmRejectReason.ZERO_ALPHA
        }
        if (record.attemptId.isBlank() || record.imageId.isBlank() || record.contourSha256.isBlank()) {
            return FishFilmDecision.OFF to FishFilmRejectReason.ATTEMPT_MISMATCH
        }

        // Home glint is unlocked! Now check if Detail's layered B flip is fully verified.
        if (!record.standaloneOk || record.cutoutFilePath.isNullOrBlank() ||
            record.cutoutWidthPx <= 0 || record.cutoutHeightPx <= 0 ||
            record.cutoutDstRight <= record.cutoutDstLeft || record.cutoutDstBottom <= record.cutoutDstTop
        ) {
            return FishFilmDecision.HOME_ONLY to FishFilmRejectReason.B_POSE_MISSING
        }
        if (record.sceneId.isNullOrBlank() || record.sceneSha256.isNullOrBlank() || record.sceneCrop == null ||
            record.sceneCrop.width <= 0f || record.sceneCrop.height <= 0f
        ) {
            return FishFilmDecision.HOME_ONLY to FishFilmRejectReason.SCENE_MISMATCH
        }
        if (!bAssetsExistAndMatch) {
            return FishFilmDecision.HOME_ONLY to FishFilmRejectReason.B_POSE_MISSING
        }
        return FishFilmDecision.HOME_AND_FLIP to FishFilmRejectReason.NONE
    }
}

/**
 * Atomic file-backed store for `CatchVisualGeometryV1` sidecar records.
 *
 * Guarantees:
 * - Temp file write + fsync + SHA256 verify + atomic rename.
 * - Never writes un-sealed or failed two-loop draw receipts as playable records.
 * - Monotonic `generation` prevents stale async saves from overwriting newer versions.
 * - Supports guest→account migration, deletion, orphan cleanup, and safe read failure degradation.
 */
object CatchVisualGeometryStore {
    private const val TAG = "KF00V22Geom"
    private const val DIR = "visual_geometry_v1"
    private const val INDEX_FILE = "record_index.json"
    private val lock = Any()

    private fun rootDir(context: Context): File =
        File(context.applicationContext.filesDir, DIR).apply { mkdirs() }

    private fun sanitize(value: String): String = buildString {
        for (ch in value.take(96)) append(if (ch.isLetterOrDigit() || ch == '-' || ch == '_') ch else '_')
    }.ifEmpty { "anon" }

    private fun recordJsonFile(dir: File, ownerScope: String, clientRecordId: String): File =
        File(dir, "rec_${sanitize(ownerScope)}_${sanitize(clientRecordId)}.json")

    private fun pathBinFile(dir: File, ownerScope: String, clientRecordId: String, generation: Long): File =
        File(dir, "path_${sanitize(ownerScope)}_${sanitize(clientRecordId)}_g$generation.bin")

    /**
     * Atomically commits one attempt's visual geometry record. Returns `true` ONLY when the sealed
     * two-loop receipt was valid and persisted cleanly. Write failure never throws or blocks save.
     */
    fun commit(
        context: Context,
        ownerScope: String,
        clientRecordId: String,
        recordId: String,
        sourceFile: File?,
        snapshot: FishVisualGeometrySnapshot?,
        bFaceReceipt: FishScanBFaceComposer.CompositionReceipt?,
        accepted: Boolean,
    ): Boolean {
        if (ownerScope.isBlank() || clientRecordId.isBlank() || recordId.isBlank()) return false
        if (snapshot == null || !accepted) return false
        val receipt = snapshot.receipt ?: run {
            Log.i(TAG, "GEOMETRY_COMMIT skipped reason=NO_SEALED_RECEIPT")
            return false
        }
        if (!receipt.isValid()) {
            Log.i(TAG, "GEOMETRY_COMMIT skipped reason=INVALID_RECEIPT")
            return false
        }
        if (!FishVisualGeometrySnapshot.validatePathBytes(snapshot.pathBytes)) {
            Log.i(TAG, "GEOMETRY_COMMIT skipped reason=BAD_PATH")
            return false
        }

        val sourceSha = sourceFile?.takeIf { it.exists() }?.let { file ->
            runCatching { FishVisualGeometrySnapshot.sha256Hex(file.readBytes()) }.getOrNull()
        } ?: snapshot.sourceVersion
        if (sourceSha.isBlank()) return false

        return synchronized(lock) {
            runCatching {
                val dir = rootDir(context)
                val existing = readJsonByClientLocked(dir, ownerScope, clientRecordId)
                val nextGen = (existing?.generation ?: 0L) + 1L
                val binFile = pathBinFile(dir, ownerScope, clientRecordId, nextGen)
                writeBytesAtomically(snapshot.pathBytes, binFile)

                val validB = bFaceReceipt != null &&
                    bFaceReceipt.attemptId == snapshot.attemptId &&
                    bFaceReceipt.standaloneOk &&
                    !bFaceReceipt.cutoutFilePath.isNullOrBlank() &&
                    File(bFaceReceipt.cutoutFilePath!!).exists()

                val rec = CatchVisualGeometryRecord(
                    schema = FishVisualGeometrySnapshot.SCHEMA_VERSION,
                    ownerScope = ownerScope,
                    clientRecordId = clientRecordId,
                    recordId = recordId,
                    generation = nextGen,
                    imageId = snapshot.imageId,
                    attemptId = snapshot.attemptId,
                    sourceVersion = snapshot.sourceVersion,
                    sourceSha256 = sourceSha,
                    uprightWidthPx = snapshot.uprightWidthPx,
                    uprightHeightPx = snapshot.uprightHeightPx,
                    exifOrientation = snapshot.exifOrientation,
                    pathFileName = binFile.name,
                    segmentCount = snapshot.segmentCount,
                    pathSha256 = snapshot.pathSha256,
                    contourSha256 = snapshot.contourSha256,
                    centroidX = snapshot.centroidX,
                    centroidY = snapshot.centroidY,
                    isVerticalFish = snapshot.isVerticalFish,
                    trusted = true,
                    complete = true,
                    closed = snapshot.closed,
                    accepted = true,
                    committed = true,
                    pass1Valid = receipt.pass1.isValid(),
                    pass2Valid = receipt.pass2.isValid(),
                    pass1EarlyAlpha = receipt.pass1.earlyAlpha,
                    pass2EarlyAlpha = receipt.pass2.earlyAlpha,
                    pass1Peak = receipt.pass1.peakProgress,
                    pass2Peak = receipt.pass2.peakProgress,
                    standaloneOk = validB,
                    sceneId = if (validB) bFaceReceipt?.sceneId else null,
                    sceneVersion = if (validB) bFaceReceipt?.sceneVersion ?: 0 else 0,
                    sceneSha256 = if (validB) bFaceReceipt?.sceneSha256 else null,
                    sceneCrop = if (validB) bFaceReceipt?.sceneCrop else null,
                    bFaceFilePath = if (validB) bFaceReceipt?.bFaceFilePath else null,
                    bFaceSha256 = if (validB) bFaceReceipt?.bFaceSha256 else null,
                    cutoutFilePath = if (validB) bFaceReceipt?.cutoutFilePath else null,
                    targetW = if (validB) bFaceReceipt?.targetW ?: 0 else 0,
                    targetH = if (validB) bFaceReceipt?.targetH ?: 0 else 0,
                    cutoutWidthPx = if (validB) bFaceReceipt?.cutoutWidthPx ?: 0 else 0,
                    cutoutHeightPx = if (validB) bFaceReceipt?.cutoutHeightPx ?: 0 else 0,
                    cutoutDstLeft = if (validB) bFaceReceipt?.cutoutDstLeft ?: 0f else 0f,
                    cutoutDstTop = if (validB) bFaceReceipt?.cutoutDstTop ?: 0f else 0f,
                    cutoutDstRight = if (validB) bFaceReceipt?.cutoutDstRight ?: 0f else 0f,
                    cutoutDstBottom = if (validB) bFaceReceipt?.cutoutDstBottom ?: 0f else 0f,
                    algorithmVersion = snapshot.algorithmVersion,
                )

                val jsonFile = recordJsonFile(dir, ownerScope, clientRecordId)
                writeBytesAtomically(rec.toJson().toString().toByteArray(Charsets.UTF_8), jsonFile)
                updateIndexLocked(dir, ownerScope, recordId, clientRecordId)

                // Remove obsolete previous generation path file once new metadata is safely committed.
                if (existing != null && existing.pathFileName != binFile.name) {
                    runCatching { File(dir, existing.pathFileName).delete() }
                }
                Log.i(
                    TAG,
                    "GEOMETRY_COMMIT ok gen=$nextGen segs=${rec.segmentCount} " +
                        "bFlip=$validB decision=${if (validB) "HOME_AND_FLIP" else "HOME_ONLY"}",
                )
                true
            }.getOrElse { err ->
                Log.w(TAG, "GEOMETRY_COMMIT failed: ${err.javaClass.simpleName}")
                false
            }
        }
    }

    /** Loads and verifies the record strictly against independent expected owner/record/photo SHA. */
    fun verifyAndLoad(
        context: Context,
        ownerScope: String,
        recordId: String,
        clientRecordId: String? = null,
        localPhotoFile: File? = null,
        reduceMotion: Boolean = false,
    ): FishFilmVerification {
        if (reduceMotion) return FishFilmVerification(FishFilmDecision.OFF, FishFilmRejectReason.REDUCE_MOTION)
        val dir = rootDir(context)
        val record = synchronized(lock) {
            val mappedClient = clientRecordId?.takeIf { it.isNotBlank() }
                ?: lookupClientIdLocked(dir, ownerScope, recordId)
                ?: recordId
            readJsonByClientLocked(dir, ownerScope, mappedClient)
                ?: readJsonByClientLocked(dir, ownerScope, recordId)
        } ?: return FishFilmVerification(FishFilmDecision.OFF, FishFilmRejectReason.NO_RECORD)

        val expectedPhotoSha = localPhotoFile?.takeIf { it.exists() }?.let { file ->
            runCatching { FishVisualGeometrySnapshot.sha256Hex(file.readBytes()) }.getOrNull()
        }
        val pathBytes = record.loadVerifiedPathBytes(dir)
        val bExists = !record.cutoutFilePath.isNullOrBlank() &&
            File(record.cutoutFilePath!!).exists() &&
            !record.bFaceFilePath.isNullOrBlank() &&
            File(record.bFaceFilePath!!).exists()

        val (decision, reason) = FishFilmDecisionEngine.decide(
            expectedOwnerScope = ownerScope,
            expectedRecordId = recordId,
            expectedSourceSha256 = expectedPhotoSha,
            record = record,
            pathBytesValid = pathBytes != null,
            bAssetsExistAndMatch = bExists,
            reduceMotion = reduceMotion,
        )
        return FishFilmVerification(
            decision = decision,
            reason = reason,
            record = if (decision != FishFilmDecision.OFF) record else null,
            pathBytes = if (decision != FishFilmDecision.OFF) pathBytes else null,
        )
    }

    /** Migrates guest-scoped visual geometry records when a guest archive is adopted into an account. */
    fun migrateOwnerScope(
        context: Context,
        fromOwnerScope: String,
        toOwnerScope: String,
        recordIdMap: Map<String, String> = emptyMap(),
    ) {
        if (fromOwnerScope.isBlank() || toOwnerScope.isBlank() || fromOwnerScope == toOwnerScope) return
        synchronized(lock) {
            runCatching {
                val dir = rootDir(context)
                val prefix = "rec_${sanitize(fromOwnerScope)}_"
                val candidates = dir.listFiles { _, name -> name.startsWith(prefix) && name.endsWith(".json") } ?: return
                for (file in candidates) {
                    val json = runCatching { JSONObject(file.readText(Charsets.UTF_8)) }.getOrNull() ?: continue
                    val oldRec = CatchVisualGeometryRecord.fromJson(json) ?: continue
                    val oldBin = File(dir, oldRec.pathFileName)
                    if (!oldBin.exists()) continue
                    val newRecordId = recordIdMap[oldRec.recordId] ?: oldRec.recordId
                    val newBin = pathBinFile(dir, toOwnerScope, oldRec.clientRecordId, oldRec.generation)
                    writeBytesAtomically(oldBin.readBytes(), newBin)
                    val migrated = oldRec.copy(
                        ownerScope = toOwnerScope,
                        recordId = newRecordId,
                        pathFileName = newBin.name,
                    )
                    writeBytesAtomically(
                        migrated.toJson().toString().toByteArray(Charsets.UTF_8),
                        recordJsonFile(dir, toOwnerScope, oldRec.clientRecordId),
                    )
                    updateIndexLocked(dir, toOwnerScope, newRecordId, oldRec.clientRecordId)
                    oldBin.delete()
                    file.delete()
                }
            }
        }
    }

    /** Deletes visual geometry files for a removed catch record. */
    fun deleteForRecord(context: Context, ownerScope: String, recordId: String, clientRecordId: String? = null) {
        synchronized(lock) {
            runCatching {
                val dir = rootDir(context)
                val resolvedClient = clientRecordId ?: lookupClientIdLocked(dir, ownerScope, recordId) ?: recordId
                val existing = readJsonByClientLocked(dir, ownerScope, resolvedClient)
                if (existing != null) {
                    File(dir, existing.pathFileName).delete()
                }
                recordJsonFile(dir, ownerScope, resolvedClient).delete()
            }
        }
    }

    /** Cleans up abandoned `.tmp` files and orphaned `.bin` path payloads at startup. */
    fun cleanupOrphans(context: Context) {
        synchronized(lock) {
            runCatching {
                val dir = rootDir(context)
                val all = dir.listFiles() ?: return
                val referencedBins = mutableSetOf<String>()
                for (f in all) {
                    if (f.name.endsWith(".tmp")) {
                        f.delete()
                    } else if (f.name.startsWith("rec_") && f.name.endsWith(".json")) {
                        val rec = runCatching {
                            CatchVisualGeometryRecord.fromJson(JSONObject(f.readText(Charsets.UTF_8)))
                        }.getOrNull()
                        if (rec != null) referencedBins.add(rec.pathFileName)
                    }
                }
                for (f in all) {
                    if (f.name.startsWith("path_") && f.name.endsWith(".bin") && f.name !in referencedBins) {
                        f.delete()
                    }
                }
            }
        }
    }

    private fun readJsonByClientLocked(dir: File, ownerScope: String, clientRecordId: String): CatchVisualGeometryRecord? {
        val file = recordJsonFile(dir, ownerScope, clientRecordId)
        if (!file.exists()) return null
        return runCatching {
            CatchVisualGeometryRecord.fromJson(JSONObject(file.readText(Charsets.UTF_8)))
        }.getOrNull()
    }

    private fun updateIndexLocked(dir: File, ownerScope: String, recordId: String, clientRecordId: String) {
        val indexFile = File(dir, INDEX_FILE)
        val obj = if (indexFile.exists()) {
            runCatching { JSONObject(indexFile.readText(Charsets.UTF_8)) }.getOrDefault(JSONObject())
        } else JSONObject()
        obj.put("$ownerScope|$recordId", clientRecordId)
        writeBytesAtomically(obj.toString().toByteArray(Charsets.UTF_8), indexFile)
    }

    private fun lookupClientIdLocked(dir: File, ownerScope: String, recordId: String): String? {
        val indexFile = File(dir, INDEX_FILE)
        if (!indexFile.exists()) return null
        return runCatching {
            JSONObject(indexFile.readText(Charsets.UTF_8))
                .optString("$ownerScope|$recordId")
                .takeIf { it.isNotBlank() }
        }.getOrNull()
    }

    private fun writeBytesAtomically(bytes: ByteArray, dest: File) {
        val tmp = File(dest.parentFile, "${dest.name}.tmp")
        FileOutputStream(tmp).use { stream ->
            stream.write(bytes)
            stream.flush()
            stream.fd.sync()
        }
        if (dest.exists()) dest.delete()
        check(tmp.renameTo(dest)) { "Atomic rename failed: ${dest.name}" }
    }
}
