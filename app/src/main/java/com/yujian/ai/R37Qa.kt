package com.yujian.ai

import android.content.Context
import android.security.keystore.KeyGenParameterSpec
import android.security.keystore.KeyProperties
import android.util.AtomicFile
import com.yujian.ai.auth.AuthRepository
import com.yujian.ai.session.UserSession
import java.io.File
import java.security.KeyStore
import java.util.UUID
import javax.crypto.Cipher
import javax.crypto.KeyGenerator
import javax.crypto.SecretKey
import javax.crypto.spec.GCMParameterSpec
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext

/** A dedicated, stable synthetic login per QA installation and origin. */
internal object R37Qa {
    private const val alias = "yj.r37.qa"
    private val lock = Mutex()
    private fun key(): SecretKey {
        val store = KeyStore.getInstance("AndroidKeyStore").apply { load(null) }
        return store.getKey(alias, null) as? SecretKey ?: KeyGenerator.getInstance("AES", "AndroidKeyStore").run {
            init(KeyGenParameterSpec.Builder(alias, KeyProperties.PURPOSE_ENCRYPT or KeyProperties.PURPOSE_DECRYPT)
                .setBlockModes(KeyProperties.BLOCK_MODE_GCM)
                .setEncryptionPaddings(KeyProperties.ENCRYPTION_PADDING_NONE).build())
            generateKey()
        }
    }

    suspend fun login(context: Context, auth: AuthRepository): UserSession = withContext(Dispatchers.IO) {
        check(BuildConfig.DEBUG && BuildConfig.R37_QA)
        val origin = BuildConfig.USER_API_BASE_URL
        check(origin in setOf("https://yujian-r32-web-675975160410.asia-east1.run.app",
            "https://yujian-r31-mobile-g5jwioga4q-de.a.run.app"))
        lock.withLock {
            val file = AtomicFile(File(context.noBackupFilesDir, "r37-${android.net.Uri.parse(origin).host}"))
            val aes = Cipher.getInstance("AES/GCM/NoPadding")
            val secret = key()
            val existing = try { file.readFully() } catch (_: java.io.FileNotFoundException) { null }
            val name: String
            val password: String
            var registeredId: String? = null
            if (existing == null) {
                name = "r31_" + UUID.randomUUID().toString().replace("-", "").take(16)
                password = UUID.randomUUID().toString()
                aes.init(Cipher.ENCRYPT_MODE, secret)
                aes.updateAAD(origin.toByteArray())
                val encrypted = aes.iv + aes.doFinal("$name\n$password".toByteArray())
                val stream = file.startWrite()
                try {
                    stream.write(encrypted)
                    file.finishWrite(stream)
                } catch (error: Exception) {
                    file.failWrite(stream)
                    throw error
                }
                try {
                    registeredId = auth.register(name, password, "渔见测试账号").getString("user_id")
                } catch (error: com.yujian.ai.auth.ApiException) {
                    if (error.statusCode in setOf(403, 422, 429)) file.delete()
                    throw error
                }
            } else {
                aes.init(Cipher.DECRYPT_MODE, secret, GCMParameterSpec(128, existing, 0, 12))
                aes.updateAAD(origin.toByteArray())
                val lines = String(aes.doFinal(existing, 12, existing.size - 12)).lines()
                name = lines[0]
                password = lines[1]
            }
            auth.login(name, password).also {
                check(it.username == name && (registeredId == null || it.userId == registeredId))
            }
        }
    }
}
