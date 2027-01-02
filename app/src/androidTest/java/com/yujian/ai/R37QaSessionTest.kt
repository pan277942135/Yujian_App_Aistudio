package com.yujian.ai

import androidx.test.platform.app.InstrumentationRegistry
import com.yujian.ai.auth.AuthRepository
import com.yujian.ai.session.UserSessionManager
import java.io.File
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.runBlocking
import org.junit.Assume.assumeTrue
import org.junit.Test

/** Only on a dedicated QA emulator. Never replace an existing user's session. */
class R37QaSessionTest {
    @Test fun provisionAndRestore() {
        val args = InstrumentationRegistry.getArguments()
        val key = args.getString("synthetic").orEmpty()
        val port = args.getString("privatePort")?.toIntOrNull()
        assumeTrue(BuildConfig.DEBUG && BuildConfig.R37_QA && port != null && port in 1024..65535 &&
            key.matches(Regex("r31_[0-9a-f]{16}")))
        val context = InstrumentationRegistry.getInstrumentation().targetContext
        val manager = UserSessionManager(context)
        check(manager.current() == null)
        withPrivateTransport(File(context.cacheDir, key)) {
            runBlocking(Dispatchers.IO) {
                val auth = AuthRepository("https://127.0.0.1:$port")
                val first = R37Qa.login(context, auth)
                check(first.nickname == "渔见测试账号")
                val next = R37Qa.login(context, auth)
                check(first.userId == next.userId && first.username == next.username)
                check(manager.current() == null)
                manager.saveCommitted(next)
                check(UserSessionManager(context).current() == next)
                android.util.Log.i("R31Proof", "QA_KEYSTORE_RESTORED")
            }
        }
    }
}
