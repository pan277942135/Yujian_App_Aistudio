package com.yujian.ai

import com.yujian.ai.auth.AccountProfile
import com.yujian.ai.auth.apiFailure
import com.yujian.ai.catches.catchPages
import com.yujian.ai.network.MobileOrigin
import com.yujian.ai.session.UserSession
import com.yujian.ai.session.UserSessionManager
import org.junit.Assert.*
import org.junit.Test

class MobileR31Test {
    @Test fun credentialScope() {
        val root = "https://a.run.app"
        val path = "/api/v1/me/avatar/media"
        assertEquals(root + path, MobileOrigin.resolve(root, path))
        assertEquals(root + path + "#avatar-a", MobileOrigin.resolve(root, path + "#avatar-a"))
        for (url in listOf("//b.run.app$path", "https://a.run.app@b.run.app$path", "http://a.run.app$path",
            "https://a.run.app:9999$path", "/api/v1/%2e%2e/me", "/api/v1/../me", "$path?target=alt"))
            assertNull(MobileOrigin.resolve(root, url))
        assertTrue(MobileOrigin.privateMedia(path))
        assertTrue(MobileOrigin.privateMedia("/api/v1/catches/record/bside-media"))
        assertFalse(MobileOrigin.privateMedia("/api/v1/fish/species"))
    }

    @Test fun pageBoundaries() {
        for (n in listOf(0, 1, 99, 100, 101, 200, 205)) {
            val expected = (1..n).toList()
            assertEquals(expected, catchPages<Int>(100, { it.toString() }) { expected.drop(it).take(100) })
        }
    }

    @Test fun compensateForChanges() {
        var scan = 0
        val result = catchPages<Int>(3, { it.toString() }) { offset ->
            if (offset == 0) scan++
            (if (scan == 1 && offset == 0) (1..6) else (0..5)).drop(offset).take(3)
        }
        assertEquals((0..5).toList(), result)
        assertEquals(3, scan)
        assertTrue(runCatching { catchPages<Int>(2, { it.toString() }) { listOf(1, 2) } }.isFailure)
    }

    @Test fun onlyRecordMissAllowsCreation() {
        val body = """{"detail":"鱼获记录不存在"}"""
        assertTrue(apiFailure(404, body).targetMissing)
        assertFalse(apiFailure(410, body).targetMissing)
        assertFalse(apiFailure(404, "{}").targetMissing)
    }

    @Test fun sessionOriginAndVersionFence() {
        val prefs = InMemorySharedPreferences()
        val store = UserSessionManager(prefs)
        val guest = store.guestId()
        val session = UserSession("test", "test", "test", "test", null, 2)
        val generation = store.saveCommitted(session)
        assertEquals(session, UserSessionManager(prefs).current())
        val profile = AccountProfile("test", "test", "new", null, 3)
        val order = store.beginProfileRequest(session, generation)
        assertEquals(3L, store.updateProfile(session, generation, order, profile)?.profileVersion)
        assertNull(store.updateProfile(session, generation, order, profile.copy(profileVersion = 2)))
        prefs.edit().putString("api_origin", "https://different.invalid").commit()
        assertNull(store.current())
        assertEquals(guest, store.guestId())
        assertFalse(store.matches(session, generation))
    }
}
