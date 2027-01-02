package com.yujian.ai

import android.content.Context
import android.content.ContextWrapper
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Color
import android.net.Uri
import android.os.SystemClock
import android.system.Os
import android.util.Log
import androidx.test.platform.app.InstrumentationRegistry
import com.yujian.ai.auth.ApiException
import com.yujian.ai.auth.AuthRepository
import com.yujian.ai.catches.CatchLocalOverlayStore
import com.yujian.ai.catches.CatchRepository
import com.yujian.ai.catches.CatchSaveDraft
import com.yujian.ai.catches.CatchSaveMetadata
import com.yujian.ai.catches.GuestCatchRepository
import com.yujian.ai.knowledge.FishKnowledgeRepository
import com.yujian.ai.network.MobileOrigin
import com.yujian.ai.session.UserSessionManager
import com.yujian.ai.ui.fishguide.toKnowledgeCardPresentations
import java.io.File
import java.util.UUID
import kotlinx.coroutines.runBlocking
import org.junit.Assume.assumeTrue
import org.junit.Test

/** Explicit-run only. Separate files, journals, overlays and credentials. Never opens the user's gallery. */
class MobileR31RuntimeTest {
    private class Sandbox(base: Context, val key: String) : ContextWrapper(base) {
        private val root = File(base.filesDir, key).apply { mkdirs() }
        override fun getApplicationContext(): Context = this
        override fun getFilesDir(): File = root
        override fun getDataDir(): File = root
        override fun getSharedPreferences(name: String, mode: Int) =
            baseContext.getSharedPreferences(key + name, mode)
        init {
            val file = "yujian_guest_archive.xml"
            val dir = File(root, "shared_prefs")
            if (dir.mkdir()) Os.symlink(File(base.dataDir, "shared_prefs/$key$file").path, File(dir, file).path)
        }
    }

    @Test fun business() {
        val args = InstrumentationRegistry.getArguments()
        val key = args.getString("synthetic").orEmpty()
        assumeTrue(BuildConfig.DEBUG && key.matches(Regex("r31_[0-9a-f]{16}")))
        val base = InstrumentationRegistry.getInstrumentation().targetContext
        val port = args.getString("privatePort")?.toIntOrNull()
        if (port != null) {
            check(!MobileOrigin.enabled && port in 1024..65535 && android.os.Build.VERSION.SDK_INT == 36)
            withPrivateTransport(File(base.cacheDir, key)) {
                exercise(Sandbox(base, key), key, "https://127.0.0.1:$port")
            }
            return
        }
        assumeTrue(MobileOrigin.enabled)
        val origin = BuildConfig.USER_API_BASE_URL
        check(listOf(BuildConfig.FEEDBACK_BASE_URL, BuildConfig.FISH_KNOWLEDGE_BASE_URL, MobileOrigin.environment,
            com.yujian.ai.core.BuildConfig.FEEDBACK_BASE_URL, com.yujian.ai.core.BuildConfig.FISH_KNOWLEDGE_BASE_URL)
            .all { it == origin })
        check(BuildConfig.FEEDBACK_INGEST_KEY.isEmpty() && com.yujian.ai.core.BuildConfig.FEEDBACK_INGEST_KEY.isEmpty())
        exercise(Sandbox(base, key), key, origin)
    }

    private fun exercise(context: Sandbox, key: String, origin: String) {
        val args = InstrumentationRegistry.getArguments()
        val guest = GuestCatchRepository(context)
        val manager = UserSessionManager(context)
        val auth = AuthRepository(origin)
        val catches = CatchRepository(origin)
        val guide = FishKnowledgeRepository(origin)
        var clock = SystemClock.elapsedRealtime()
        fun event(label: String) {
            val now = SystemClock.elapsedRealtime()
            Log.i("R31Proof", "$label ms=${now-clock}")
            clock = now
        }
        fun photo(color: Int): File {
            val file = File(context.filesDir, "generated.jpg")
            val bitmap = Bitmap.createBitmap(128, 96, Bitmap.Config.ARGB_8888)
            bitmap.eraseColor(color)
            file.outputStream().use { check(bitmap.compress(Bitmap.CompressFormat.JPEG, 94, it)) }
            bitmap.recycle()
            return file
        }
        fun read(path: String, token: String, status: Int = 200): Int {
            val connection = MobileOrigin.image(checkNotNull(catches.resolveUrl(path)), token)
            if (!MobileOrigin.enabled) {
                check(connection.url.host == "127.0.0.1" && connection.url.protocol == "https")
                connection.setRequestProperty("Authorization", "Bearer $token")
            }
            connection.connectTimeout = 12_000
            connection.readTimeout = 30_000
            try {
                check(connection.responseCode == status)
                if (status != 200) return 0
                val bmp = checkNotNull(connection.inputStream.use { BitmapFactory.decodeStream(it) })
                return bmp.getPixel(3, 3).also { bmp.recycle() }
            } finally { connection.disconnect() }
        }
        runBlocking(kotlinx.coroutines.Dispatchers.IO) {
            if (args.getString("phase") == "restore") {
                check(args.getString("privatePort") != null && !MobileOrigin.enabled)
                check(manager.current() == null && guest.listCatches().isEmpty())
                val pipe = File(InstrumentationRegistry.getInstrumentation().targetContext.cacheDir, "$key/login")
                check(android.system.OsConstants.S_ISFIFO(Os.lstat(pipe.path).st_mode))
                val credentials = pipe.bufferedReader().use { org.json.JSONArray(it.readLine()) }
                suspend fun login(index: Int): com.yujian.ai.session.UserSession {
                    val account = credentials.getJSONObject(index)
                    check(account.getString("username").matches(Regex("r31_[0-9a-f]{16}")))
                    val result = auth.login(account.getString("username"), account.getString("password"))
                    check(result.userId == account.getString("id"))
                    manager.saveCommitted(result)
                    return result
                }
                val fresh = login(0)
                check(fresh.nickname == "联调复验")
                val token = fresh.accessToken
                val avatar = read(checkNotNull(fresh.avatarUrl), token)
                check(Color.red(avatar) > 200 && Color.blue(avatar) < 50)
                val restored = catches.listCatches(token)
                check(restored.size == 2 && restored.map { it.clientRecordId }.toSet() == setOf("one", "two"))
                restored.forEach {
                    check(it.story == "验收" && it.location == "上海")
                    check(it.lengthCm == 15f && it.weightKg == 0.1f)
                    read(it.imageUrl, token)
                }
                check(catches.statistics(token).recordDays == 2)
                manager.clearCommitted()
                val other = login(1)
                check(catches.listCatches(other.accessToken).isEmpty())
                read(restored.first().imageUrl, other.accessToken, 404)
                read(checkNotNull(fresh.avatarUrl), other.accessToken, 404)
                manager.clearCommitted()
                event("RESTORE_TWO_ISOLATED")
                return@runBlocking
            }
            if (args.getString("phase") == "cold") {
                val current = checkNotNull(manager.current())
                val token = current.accessToken
                val profile = auth.getProfile(token)
                check(profile.id == current.userId && profile.profileVersion == current.profileVersion)
                check(Color.blue(read(checkNotNull(profile.avatarUrl), token)) > 200)
                val records = catches.listCatches(token)
                check(records.size == 2 && guest.listCatches().isEmpty())
                records.forEach { read(it.imageUrl, token) }
                check(catches.statistics(token).recordDays == 2)
                manager.clearCommitted()
                check(manager.current() == null)
                event("COLD_LOGOUT")
                return@runBlocking
            }
            check(manager.current() == null && guest.listCatches().isEmpty())
            listOf("15:59", "16:00").forEachIndexed { i, time ->
                guest.saveCatch(photo(if (i == 0) Color.RED else Color.BLUE),
                    CatchSaveDraft("sharpbelly", "白条", 0.9f, "synthetic-contract",
                        metadata = CatchSaveMetadata(12.5, 0.25, "上海", "验收"),
                        capturedAt = "2026-01-01T${time}:00Z"))
            }
            check(guest.listCatches().size == 2)
            event("LOCAL_TWO")
            val pw = UUID.randomUUID().toString()
            auth.register(key, pw, "移动验收")
            val account = auth.login(key, pw)
            check(catches.listCatches(account.accessToken).isEmpty())
            event("LOGIN")
            val old = account.accessToken
            val version = checkNotNull(account.profileVersion)
            val updated = auth.updateProfile(old, "联调验收", version)
            check(updated.profileVersion == version + 1)
            val stale = runCatching { auth.updateProfile(old, "过期更新", version) }.exceptionOrNull()
            check((stale as? ApiException)?.statusCode == 409 && auth.getProfile(old).nickname == "联调验收")
            event("CONFLICT")
            var last: String? = null
            for (color in listOf(Color.RED, Color.BLUE)) {
                val avatar = auth.updateAvatar(context, old, Uri.fromFile(photo(color)))
                val path = checkNotNull(avatar.avatarUrl)
                check(last == null || last == path)
                last = path
                val seen = read(path, old)
                check(if (color == Color.RED) Color.red(seen) > 200 else Color.blue(seen) > 200)
            }
            val invalid = File(context.filesDir, "invalid.jpg").apply { writeText("invalid") }
            check(runCatching { auth.updateAvatar(context, old, Uri.fromFile(invalid)) }.isFailure)
            check(Color.blue(read(checkNotNull(last), old)) > 200)
            event("AVATARS")
            for (enabled in listOf(true, false)) {
                check(auth.setAiModelImprovementConsent(old, enabled, "settings").enabled == enabled)
                check(auth.getPrivacySettings(old).enabled == enabled)
            }
            val next = UUID.randomUUID().toString()
            auth.changePassword(old, pw, next)
            check((runCatching { auth.getProfile(old) }.exceptionOrNull() as? ApiException)?.statusCode == 401)
            val active = auth.login(key, next)
            check(active.nickname == "联调验收")
            val generation = manager.saveCommitted(active)
            event("PRIVACY_PASSWORD")
            val token = active.accessToken
            suspend fun sync() = guest.migrateToRemote(token, active.userId, catches,
                CatchLocalOverlayStore(context), false, { manager.matches(active, generation) }) { _, _ -> }
            val result = sync()
            check(result.confirmed == 2) { "stage=${result.failure} code=${result.status}" }
            check(sync().failure == null && guest.listCatches().isEmpty())
            event("SYNC_TWO")
            val records = catches.listCatches(token)
            check(records.size == 2 && records.map { it.clientRecordId }.distinct().size == 2)
            records.forEach {
                check(it.story == "验收" && it.location == "上海")
                read(it.imageUrl, token)
            }
            val stats = catches.statistics(token)
            check(stats.totalCatches == 2 && stats.recordDays == 2)
            event("MEDIA_DAYS")
            auth.register(key + "b", pw, "隔离验收")
            val other = auth.login(key + "b", pw)
            check(catches.listCatches(other.accessToken).isEmpty())
            read(records.first().imageUrl, other.accessToken, 404)
            read(checkNotNull(last), other.accessToken, 404)
            event("ISOLATION")
            val catalog = guide.listSpecies()
            check(catalog.isNotEmpty())
            event("CATALOG")
            var missing = 0
            var decoded = 0
            var unavailable = 0
            var rejected = 0
            for (item in catalog) {
                val detail = guide.getDetail(item.id)
                check(detail.species.id == item.id && detail.coverHeroVersionId == item.coverHeroVersionId &&
                    detail.coverHeroStatus == item.coverHeroStatus && detail.coverHeroImage == item.coverHeroImage)
                val cards = detail.toKnowledgeCardPresentations(guide::resolveAssetUrl)
                check(cards.map { it.type } == listOf("HERO", "IDENTIFICATION", "ECO", "GEAR", "SKILL"))
                val slots = listOf(guide.resolveAssetUrl(item.coverHeroImage)) + cards.map { it.imageUrl }
                for (asset in slots) {
                    if (asset == null) { missing++; continue }
                    if (!asset.startsWith("$origin/api/v1/fish/") ||
                        (asset.contains("/knowledge-media/") && !asset.contains("/knowledge-media/${item.id}/"))) {
                        rejected++
                        continue
                    }
                    val conn = MobileOrigin.image(asset)
                    conn.connectTimeout = 10_000
                    conn.readTimeout = 15_000
                    try {
                        val options = BitmapFactory.Options().apply { inSampleSize = 8 }
                        val bmp = if (conn.responseCode == 200) conn.inputStream.use {
                            BitmapFactory.decodeStream(it, null, options)
                        } else null
                        if (bmp != null) {
                            decoded++
                            bmp.recycle()
                        } else unavailable++
                    } catch (_: java.io.IOException) { unavailable++ }
                    finally { conn.disconnect() }
                }
            }
            event("DETAILS count=${catalog.size} decoded=$decoded missing=$missing unavailable=$unavailable rejected=$rejected")
            check(rejected == 0 && decoded + missing + unavailable == catalog.size * 6)
        }
    }
}
