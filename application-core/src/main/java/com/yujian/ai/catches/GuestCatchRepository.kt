package com.yujian.ai.catches

import android.content.Context
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.coroutines.sync.withLock
import org.json.JSONArray
import org.json.JSONObject
import java.io.File
import java.io.IOException
import java.security.MessageDigest
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

internal fun guestMigrationDraft(sourceGuestId: String, finalView: RemoteCatch): CatchSaveDraft {
    require(sourceGuestId.isNotBlank()) { "游客鱼获标识缺失" }
    val metadata = CatchSaveMetadata(
        lengthCm = finalView.lengthCm?.toDouble(),
        weightKg = finalView.weightKg?.toDouble(),
        location = finalView.location,
        story = finalView.story,
    )
    return CatchSaveDraft(
        speciesId = finalView.speciesId,
        speciesName = finalView.speciesName,
        confidence = finalView.confidence,
        modelVersion = finalView.modelVersion,
        metadata = metadata,
        clientRecordId = sourceGuestId,
        capturedAt = finalView.capturedAt,
    )
}

internal fun guestMigrationMatches(source: RemoteCatch, remote: RemoteCatch): Boolean =
    remote.id.isNotBlank() &&
        remote.imageUrl.endsWith("/api/v1/catches/${remote.id}/media") &&
        remote.clientRecordId == source.id &&
        remote.speciesId == source.speciesId &&
        remote.speciesName == source.speciesName &&
        sameMeasurement(remote.lengthCm, source.lengthCm) &&
        sameMeasurement(remote.weightKg, source.weightKg) &&
        remote.location == source.location &&
        remote.story == source.story &&
        remote.modelVersion == source.modelVersion &&
        remote.confidence == source.confidence &&
        sameTimestamp(remote.capturedAt, source.capturedAt)

internal fun guestCatchIdForClientRecord(clientRecordId: String): String {
    require(clientRecordId.isNotBlank() && clientRecordId.length <= 128) { "鱼获记录标识无效" }
    val digest = MessageDigest.getInstance("SHA-256")
        .digest(clientRecordId.toByteArray(Charsets.UTF_8))
        .joinToString("") { "%02x".format(it.toInt() and 0xff) }
    return "guest_${digest.take(32)}"
}

private fun sameMeasurement(remote: Float?, local: Float?): Boolean = when {
    remote == null -> local == null
    local == null -> false
    else -> kotlin.math.abs(remote - local) <= 0.0001f
}

internal fun catchMillis(value: String): Long? {
    val normalized = value.replace(Regex("""[.][0-9]+(?=Z|[+-])"""), "")
    if (!Regex("""[0-9]{4}-[0-9]{2}-[0-9]{2}T[0-9]{2}:[0-9]{2}:[0-9]{2}(Z|[+-][0-9]{2}:[0-9]{2})""").matches(normalized)) return null
    return runCatching {
        SimpleDateFormat("yyyy-MM-dd'T'HH:mm:ssXXX", Locale.US).apply { isLenient = false }.parse(normalized)?.time
    }.getOrNull()
}

internal fun sameTimestamp(remote: String, local: String): Boolean =
    catchMillis(remote)?.let { it == catchMillis(local) } == true

/**
 * App-private archive used while the user is a guest.
 *
 * The server catch API intentionally remains account-scoped.  A guest still
 * needs to be able to complete the core loop, so we persist the photo and the
 * recognition result locally until the user decides to sign in.
 */
class GuestCatchRepository internal constructor(
    private val preferences: android.content.SharedPreferences,
    private val imageDirectory: File,
    private val photos: GuestPhotoStore,
    private val owner: String,
    private val metadataFile: File? = null,
) {
    constructor(context: Context) : this(
        context.getSharedPreferences(PREFERENCES, Context.MODE_PRIVATE),
        File(context.filesDir, "guest_catches").apply { mkdirs() },
        GuestPhotoStore(),
        com.yujian.ai.session.UserSessionManager(context).guestId(),
        File(context.dataDir, "shared_prefs/$PREFERENCES.xml"),
    )

    suspend fun listCatches(): List<RemoteCatch> = withContext(Dispatchers.IO) {
        readCatches()
    }

    fun listCatchesDirect(): List<RemoteCatch> = readCatches()

    suspend fun saveCatch(source: File, draft: CatchSaveDraft): RemoteCatch = withContext(Dispatchers.IO) {
        require(source.exists() && source.length() > 0L) { "待保存的鱼获照片不存在" }
        val clientRecordId = draft.clientRecordId
        val id = guestCatchIdForClientRecord(clientRecordId)
        val extension = source.extension.lowercase(Locale.US).takeIf { it.isNotBlank() } ?: "jpg"
        val destination = File(imageDirectory, "$id.$extension")

        val timestamp = draft.capturedAt ?: nowIso()
        val classifier = draft.classifierResult
        val metadata = draft.metadata
        val record = RemoteCatch(
            id = id,
            imageUrl = destination.absolutePath,
            speciesId = draft.speciesId,
            speciesName = draft.speciesName,
            confidence = draft.confidence,
            modelVersion = draft.modelVersion,
            capturedAt = timestamp,
            createdAt = nowIso(),
            lengthCm = metadata?.lengthCm?.toFloat()
                ?: if (metadata == null) classifier?.takeIf { it.has("length_cm") && !it.isNull("length_cm") }?.optDouble("length_cm")?.toFloat() else null,
            weightKg = metadata?.weightKg?.toFloat()
                ?: if (metadata == null) classifier?.takeIf { it.has("weight_kg") && !it.isNull("weight_kg") }?.optDouble("weight_kg")?.toFloat() else null,
            location = if (metadata != null) metadata.location else classifier?.takeIf { it.has("location") && !it.isNull("location") }
                ?.optString("location")?.takeIf(String::isNotBlank),
            story = if (metadata != null) metadata.story else classifier?.takeIf { it.has("story") && !it.isNull("story") }
                ?.optString("story")?.takeIf(String::isNotBlank),
            clientRecordId = clientRecordId,
            compositionHint = CatchCompositionHintParser.fromDetectorResult(draft.detectorResult),
        )
        synchronized(preferences) {
            require(extension.matches(Regex("[a-z0-9]{1,12}")) && owner.isNotBlank())
            require(source.canonicalFile.parentFile != imageDirectory.canonicalFile)
            val previous = preferences.getString(KEY_RECORDS, "[]") ?: "[]"
            val records = JSONArray(previous)
            val expected = photos.identity(source)
            photos.recover(imageDirectory)
            val matches = (0 until records.length()).map { records.getJSONObject(it) }
                .filter { it.optString("client_record_id") == clientRecordId || it.optString("id") == id }
            if (matches.isNotEmpty()) {
                val item = matches.single()
                val existing = item.toCatch()
                require(existing.clientRecordId == clientRecordId && existing.createdAt.isNotBlank())
                requireSameSaveIntent(existing, draft, record)
                check(File(existing.imageUrl) == destination)
                checkPhoto(item, existing)
                photos.verify(destination, expected)
                verifyMetadata(previous)
                return@synchronized existing
            }
            // Never replace an orphan. Only a retry with matching bytes and owner can adopt it.
            val claim = "pending_$id"
            val intent = record.toJson().apply {
                remove("created_at")
                if (draft.capturedAt == null) remove("captured_at")
            }
            val marker = "$owner:${expected.hash}:$intent"
            val pending = preferences.getString(claim, null)
            require(pending == null || pending == marker)
            if (destination.exists()) require(pending == marker)
            if (pending == null) {
                check(preferences.edit().putString(claim, marker).commit())
            }
            verifyMetadata(marker, claim)
            photos.syncDirectory(requireNotNull(imageDirectory.parentFile))
            if (!destination.exists()) photos.stage(source, destination, expected)
            photos.verify(destination, expected)
            photos.syncDirectory(imageDirectory)
            records.put(record.toJson().put("archive_owner", owner)
                .put("photo_sha256", expected.hash).put("photo_bytes", expected.bytes))
            val serialized = records.toString()
            if (!preferences.edit().putString(KEY_RECORDS, serialized).remove(claim).commit()) {
                preferences.edit().putString(KEY_RECORDS, previous).putString(claim, marker).commit()
                throw IOException("游客鱼获没有持久化成功")
            }
            verifyMetadata(serialized)
            val item = JSONArray(preferences.getString(KEY_RECORDS, "[]")).getJSONObject(records.length()-1)
            val reread = item.toCatch()
            requireSameSaveIntent(reread, draft, record)
            checkPhoto(item, reread)
            reread
        }
    }

    private fun verifyMetadata(expected: String, key: String = KEY_RECORDS) {
        val file = metadataFile ?: return
        java.io.RandomAccessFile(file, "rw").use { it.fd.sync() }
        photos.syncDirectory(requireNotNull(file.parentFile))
        check(!File(file.path + ".bak").exists())
        file.inputStream().use { input ->
            val parser = android.util.Xml.newPullParser()
            parser.setInput(input, "UTF-8")
            while (parser.next() != org.xmlpull.v1.XmlPullParser.END_DOCUMENT) {
                if (parser.eventType == org.xmlpull.v1.XmlPullParser.START_TAG &&
                    parser.name == "string" && parser.getAttributeValue(null, "name") == key) {
                    check(parser.nextText() == expected)
                    return
                }
            }
        }
        throw IOException("游客档案回读失败")
    }

    /** Read-only access for an explicit, single-record local rebuild. No save or upload. */
    suspend fun verifiedPhoto(record: RemoteCatch): File = withContext(Dispatchers.IO) {
        val current = readCatches().single { it.id == record.id }
        require(current.clientRecordId == record.clientRecordId && current.imageUrl == record.imageUrl)
        val rows = JSONArray(preferences.getString(KEY_RECORDS, "[]") ?: "[]")
        val item = (0 until rows.length()).map { rows.getJSONObject(it) }.single { it.getString("id") == current.id }
        checkPhoto(item, current)
        File(current.imageUrl)
    }

    private fun checkPhoto(item: JSONObject, record: RemoteCatch) {
        val file = File(record.imageUrl)
        require(file.absoluteFile.parentFile == imageDirectory.absoluteFile && file.nameWithoutExtension == record.id)
        if (item.has("archive_owner") || item.has("photo_sha256")) {
            require(item.getString("archive_owner") == owner)
            photos.verify(file, PhotoIdentity(item.getLong("photo_bytes"), item.getString("photo_sha256")))
        } else {
            photos.verify(file, photos.identity(file))
        }
    }

    private fun requireSameSaveIntent(existing: RemoteCatch, draft: CatchSaveDraft, candidate: RemoteCatch) {
        require(
            existing.id == candidate.id &&
                existing.speciesId == draft.speciesId &&
                existing.speciesName == draft.speciesName &&
                existing.modelVersion == draft.modelVersion &&
                kotlin.math.abs(existing.confidence - draft.confidence) <= 0.0001f &&
                existing.lengthCm == candidate.lengthCm &&
                existing.weightKg == candidate.weightKg &&
                existing.location == candidate.location &&
                existing.story == candidate.story &&
                (draft.capturedAt == null || sameTimestamp(existing.capturedAt, draft.capturedAt))
        ) { "该 clientRecordId 已用于不同的鱼获草稿" }
    }

    suspend fun migrateToRemote(
        token: String,
        account: String,
        remote: CatchRepository,
        overlays: CatchLocalOverlayStore,
        readOnly: Boolean,
        current: () -> Boolean,
        onVerifiedMigration: (RemoteCatch, RemoteCatch) -> Unit,
    ): GuestSyncResult = reconcile(account, readOnly, current, object : GuestSyncApi {
        override suspend fun capabilities() = remote.requireMetadataMigrationSupport(token)
        override suspend fun lookup(id: String) = remote.findByClientRecordId(token, id)
        override suspend fun upload(record: RemoteCatch) = remote.uploadImage(token, File(record.imageUrl))
        override suspend fun save(record: RemoteCatch, upload: UploadedCatchImage) =
            remote.saveCatch(token, upload, guestMigrationDraft(record.id, record)) {
                if (!current()) throw kotlinx.coroutines.CancellationException()
            }
        override suspend fun detail(id: String) = remote.getCatch(token, id, account)
        override suspend fun media(record: RemoteCatch) = remote.verifyMedia(token, record)
    }, overlays::apply) { old, fresh ->
        overlays.migrateMedia(old.id, fresh.id)
        if (!current()) throw kotlinx.coroutines.CancellationException()
        onVerifiedMigration(old, fresh)
    }

    private fun journal() = JSONObject(preferences.getString(KEY_MIGRATIONS, "{}") ?: "{}")

    internal suspend fun reconcile(
        account: String, readOnly: Boolean, current: () -> Boolean, api: GuestSyncApi,
        overlay: (RemoteCatch) -> RemoteCatch = { it },
        attach: (RemoteCatch, RemoteCatch) -> Unit = { _, _ -> },
    ): GuestSyncResult = syncLock.withLock {
        reconcileLocked(account, readOnly, current, api, overlay, attach)
    }

    private suspend fun reconcileLocked(
        account: String, readOnly: Boolean, current: () -> Boolean, api: GuestSyncApi,
        overlay: (RemoteCatch) -> RemoteCatch, attach: (RemoteCatch, RemoteCatch) -> Unit,
    ): GuestSyncResult = withContext(Dispatchers.IO) {
        val origin = com.yujian.ai.network.MobileOrigin.environment
        fun matchesOrigin(row: JSONObject) = if (row.has("origin")) row.optString("origin") == origin
            else !com.yujian.ai.network.MobileOrigin.enabled
        val job = coroutineContext[kotlinx.coroutines.Job]!!
        fun fence() {
            if (!job.isActive || !current()) throw kotlinx.coroutines.CancellationException()
        }
        fun persist(book: JSONObject) {
            fence()
            val previous = preferences.getString(KEY_MIGRATIONS, "{}")
            val serialized = book.toString()
            try {
                check(preferences.edit().putString(KEY_MIGRATIONS, serialized).commit())
                verifyMetadata(serialized, KEY_MIGRATIONS)
                check(preferences.getString(KEY_MIGRATIONS, null) == serialized)
            } catch (e: Exception) {
                preferences.edit().putString(KEY_MIGRATIONS, previous).commit()
                throw e
            }
        }
        require(account.isNotBlank() && owner.isNotBlank())
        var stage = SyncStage.CLAIM
        var confirmed = 0
        var missing = 0
        var damaged = 0
        try {
            fence()
            // Claim every source before the first network operation, including not-yet-uploaded rows.
            val pending = synchronized(preferences) {
                val book = journal()
                val stored = JSONArray(preferences.getString(KEY_RECORDS, "[]"))
                val records = (0 until stored.length()).map { stored.getJSONObject(it) }.filter {
                    !it.has("archive_owner") || it.getString("archive_owner") == owner
                }
                require(records.map { it.getString("id") }.distinct().size == records.size)
                val rows = records.filter { item ->
                    val id = item.getString("id")
                    val old = book.optJSONObject(id)
                    if (old != null) {
                        if (!matchesOrigin(old) || old.getString("source") != owner || old.getString("account") != account) return@filter false
                        if (old.optString("stage") == SyncStage.DONE.name) {
                            confirmed++
                            return@filter false
                        }
                    } else {
                        if (book.has(id) && com.yujian.ai.network.MobileOrigin.enabled) return@filter false
                        val row = JSONObject().put("origin", origin).put("source", owner).put("account", account)
                            .put("id", id).put("stage", SyncStage.CLAIM.name)
                        if (book.has(id)) row.put("legacy", book.getString(id))
                        book.put(id, row)
                    }
                    true
                }
                if (rows.isNotEmpty()) persist(book)
                rows
            }
            if (pending.isEmpty()) return@withContext GuestSyncResult()
            stage = SyncStage.CAPABILITY
            fence()
            suspend fun <T> retryRead(block: suspend () -> T): T {
                repeat(2) { n ->
                    fence()
                    try {
                        return block()
                    } catch (e: IOException) {
                        val code = (e as? com.yujian.ai.auth.ApiException)?.statusCode
                        if (code != null && code !in setOf(408, 502, 503, 504)) throw e
                        kotlinx.coroutines.delay(350L shl n)
                    }
                }
                fence()
                return block()
            }
            retryRead { api.capabilities() }
            fence()
            for (item in pending) {
                val id = item.getString("id")
                fun mark(next: SyncStage, change: (JSONObject) -> Unit = {}): JSONObject = synchronized(preferences) {
                    stage = next
                    fence()
                    val book = journal()
                    val row = book.getJSONObject(id)
                    check(matchesOrigin(row) && row.getString("source") == owner && row.getString("account") == account)
                    check(row.optString("stage") != SyncStage.DONE.name)
                    change(row)
                    row.put("stage", next.name)
                    persist(book)
                    row
                }
                val row = mark(SyncStage.SOURCE)
                val original = item.toCatch()
                try { checkPhoto(item, original) } catch (e: Exception) {
                    if (e is kotlinx.coroutines.CancellationException) throw e
                    damaged++
                    continue
                }
                val record = overlay(original)
                mark(SyncStage.LOOKUP)
                val known = row.optString("remote").ifBlank { row.optString("legacy") }
                val found = retryRead { api.lookup(id) }
                fence()
                // Legacy mappings have no owner. Confirm both identities or leave them untouched.
                if (known.isNotBlank()) check(found?.id == known)
                val saved = found ?: run {
                    if (readOnly) {
                        missing++
                        null
                    } else {
                        val upload = if (row.has("upload")) UploadedCatchImage(row.getString("upload"), "")
                        else {
                            mark(SyncStage.UPLOAD)
                            fence()
                            api.upload(record)
                        }
                        mark(SyncStage.SAVE) { it.put("upload", upload.uploadId) }
                        fence()
                        api.save(record, upload)
                    }
                } ?: continue
                fence()
                check(guestMigrationMatches(record, saved))
                mark(SyncStage.DETAIL) { it.put("remote", saved.id) }
                val reread = retryRead { api.detail(saved.id) }
                fence()
                check(reread.id == saved.id && guestMigrationMatches(record, reread))
                mark(SyncStage.MEDIA)
                retryRead { api.media(reread) }
                mark(SyncStage.ATTACHMENTS)
                check(overlay(original) == record)
                fence()
                attach(original, reread)
                mark(SyncStage.MAPPING)
                // Retain original bytes for recovery, including when the server transcodes.
                mark(SyncStage.DONE) { it.remove("upload") }
                confirmed++
            }
            GuestSyncResult(confirmed, missing, damaged)
        } catch (e: kotlinx.coroutines.CancellationException) {
            throw e
        } catch (e: Exception) {
            fence()
            GuestSyncResult(confirmed, missing, damaged, stage, (e as? com.yujian.ai.auth.ApiException)?.statusCode)
        }
    }

    fun hasRecords(): Boolean = readCatches().isNotEmpty()

    fun statistics(records: List<RemoteCatch>) = archiveStatistics(records)

    private fun readCatches(): List<RemoteCatch> {
        val records = runCatching { JSONArray(preferences.getString(KEY_RECORDS, "[]") ?: "[]") }
            .getOrDefault(JSONArray())
        val mappings = journal()
        return (0 until records.length()).mapNotNull { index ->
            runCatching { records.getJSONObject(index).takeIf {
                (!it.has("archive_owner") || it.optString("archive_owner") == owner) &&
                    mappings.optJSONObject(it.optString("id"))?.optString("stage") != SyncStage.DONE.name
            }?.toCatch() }.getOrNull()
        }
    }

    private fun JSONObject.toCatch(): RemoteCatch = RemoteCatch(
        id = optString("id"),
        imageUrl = optString("image_url"),
        speciesId = optString("species_id"),
        speciesName = optString("species_name"),
        confidence = optDouble("confidence").toFloat(),
        modelVersion = optString("model_version"),
        capturedAt = optString("captured_at"),
        createdAt = optString("created_at"),
        lengthCm = optionalFloat("length_cm", "length"),
        weightKg = optionalFloat("weight_kg", "weight"),
        location = com.yujian.ai.privacy.DeltaPlace.display(
            has("location"), catchStoryFromWire(optString("location")),
            catchStoryFromWire(optString("location_name")),
        ),
        bsideStatus = BsideStatus.fromWire(optString("bside_status")),
        bsideUri = optString("bside_uri").takeUnless { isNull("bside_uri") || it.isBlank() },
        story = catchStoryFromWire(optString("story")),
        clientRecordId = optString("client_record_id").takeUnless { isNull("client_record_id") || it.isBlank() },
        compositionHint = CatchCompositionHint.fromJson(optJSONObject("composition_hint")),
    )

    private fun JSONObject.optionalFloat(vararg keys: String): Float? {
        keys.forEach { key ->
            if (has(key) && !isNull(key)) {
                val value = optDouble(key, Double.NaN)
                if (value.isFinite()) return value.toFloat()
            }
        }
        return null
    }

    private fun RemoteCatch.toJson(): JSONObject = JSONObject()
        .put("id", id)
        .put("image_url", imageUrl)
        .put("species_id", speciesId)
        .put("species_name", speciesName)
        .put("confidence", confidence.toDouble())
        .put("model_version", modelVersion)
        .put("captured_at", capturedAt)
        .put("created_at", createdAt)
        .put("length_cm", lengthCm ?: JSONObject.NULL)
        .put("weight_kg", weightKg ?: JSONObject.NULL)
        .put("location", location ?: JSONObject.NULL)
        .put("story", story ?: JSONObject.NULL)
        .put("client_record_id", clientRecordId ?: JSONObject.NULL)
        .put("bside_status", bsideStatus.name)
        .put("bside_uri", bsideUri ?: JSONObject.NULL)
        .put("composition_hint", compositionHint?.toJson() ?: JSONObject.NULL)

    private fun nowIso(): String = SimpleDateFormat("yyyy-MM-dd'T'HH:mm:ssXXX", Locale.US).format(Date())

    private companion object {
        val syncLock = kotlinx.coroutines.sync.Mutex()
        const val PREFERENCES = "yujian_guest_archive"
        const val KEY_RECORDS = "records"
        const val KEY_MIGRATIONS = "record_migrations"
    }
}

internal fun archiveStatistics(records: List<RemoteCatch>): CatchStatistics {
        val catches = records.distinctBy { it.clientRecordId?.takeIf(String::isNotBlank) ?: it.id }
            .sortedByDescending { catchMillis(it.capturedAt.ifBlank { it.createdAt }) ?: 0L }
        val species = catches.mapNotNull { it.confirmedSpecies }.groupingBy { it }.eachCount()
        val names = catches.associateBy { it.speciesId.ifBlank { it.speciesName } }
        return CatchStatistics(
            totalCatches = catches.size,
            speciesCount = species.size,
            topSpecies = species.entries
                .sortedByDescending { it.value }
                .map { (id, count) -> SpeciesCatchCount(id, names[id]?.speciesName.orEmpty(), count) },
            recentSpecies = catches.firstOrNull()?.speciesName?.takeIf(String::isNotBlank),
            recordDays = catches.map {
                val value = it.capturedAt.ifBlank { it.createdAt }
                catchMillis(value)?.let { at -> SimpleDateFormat("yyyy-MM-dd", Locale.US).format(java.util.Date(at)) }
                    ?: value.take(10)
            }
                .filter(String::isNotBlank)
                .distinct()
                .size,
        )
    }
