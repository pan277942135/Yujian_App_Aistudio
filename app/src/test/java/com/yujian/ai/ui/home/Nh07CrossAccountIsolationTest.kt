package com.yujian.ai.ui.home

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * KF00 R2-07 — NH07 cross-account isolation.
 *
 * The avatar contract must be a pure function of the CURRENT identity: no state from account A
 * (URL, decoded bitmap, load success/failure) may leak into account B, into the guest state, or
 * into the loading/failed states of another account. Every non-remote state must resolve to the
 * unified NH07 default — never to a wrongly remembered default.
 */
class Nh07CrossAccountIsolationTest {

    private data class Account(val id: String, val avatarUrl: String?)

    private fun visual(isLoggedIn: Boolean, avatarUrl: String?, loadSucceeded: Boolean?) =
        normalHomeAvatarVisual(normalHomeAvatarState(isLoggedIn, avatarUrl, loadSucceeded))

    @Test fun accountASuccessNeverLeaksIntoAccountB() {
        val a = Account("acct-A", "https://cdn.test/a.png")
        assertEquals(NormalHomeAvatarVisual.REMOTE_PROFILE, visual(true, a.avatarUrl, true))
        // account B has its own URL but its load has NOT succeeded yet -> loading, never A's image
        assertEquals(
            NormalHomeAvatarVisual.NH07_WITH_LOADING_HINT,
            visual(true, "https://cdn.test/b.png", null),
        )
        // account B with no URL -> NH07 default
        assertEquals(NormalHomeAvatarVisual.NH07, visual(true, null, null))
    }

    @Test fun accountAFailureNeverBecomesAccountBSuccess() {
        // A failed to load -> NH07
        assertEquals(NormalHomeAvatarVisual.NH07, visual(true, "https://cdn.test/a.png", false))
        // B's own load result is what decides; A's outcome is not an input at all
        assertEquals(NormalHomeAvatarVisual.REMOTE_PROFILE, visual(true, "https://cdn.test/b.png", true))
    }

    @Test fun logoutAlwaysReturnsToNh07GuestRegardlessOfWhichAccountWasActive() {
        listOf("https://cdn.test/a.png", "https://cdn.test/b.png", null).forEach { url ->
            val loggedOut = visual(false, url, true)
            assertEquals("logout must land on NH07 GUEST", NormalHomeAvatarVisual.NH07, loggedOut)
            assertEquals(
                NormalHomeAvatarState.GUEST_DEFAULT,
                normalHomeAvatarState(false, url, true),
            )
        }
    }

    @Test fun loginAgainStartsInNh07UntilTheNewAccountsLoadSucceeds() {
        // The moment of login has no load result yet for the new account.
        assertEquals(NormalHomeAvatarState.PROFILE_LOADING, normalHomeAvatarState(true, "https://cdn.test/c.png", null))
        assertEquals(NormalHomeAvatarVisual.NH07_WITH_LOADING_HINT, visual(true, "https://cdn.test/c.png", null))
        // Only the new account's success yields a remote profile.
        assertEquals(NormalHomeAvatarVisual.REMOTE_PROFILE, visual(true, "https://cdn.test/c.png", true))
    }

    @Test fun allNonRemoteStatesResolveToTheSameNh07ResourceAndNeverAnOldDefault() {
        val states = listOf(
            NormalHomeAvatarState.GUEST_DEFAULT,
            NormalHomeAvatarState.PROFILE_DEFAULT,
            NormalHomeAvatarState.PROFILE_LOADING,
        )
        states.forEach { state ->
            assertTrue("$state must draw the NH07 artwork", normalHomeAvatarUsesNh07(normalHomeAvatarVisual(state)))
        }
        assertEquals("nh07_default_avatar_3x_192", NormalHomeAvatarFallbackResourceName)
        assertEquals(
            "b79dc7eaa6da78722cedb240b35985871c422531b3d452efaa5fba9aa3eeb7c2",
            NormalHomeAvatarFallbackSha256,
        )
        assertFalse(normalHomeAvatarUsesNh07(normalHomeAvatarVisual(NormalHomeAvatarState.PROFILE_IMAGE)))
    }

    @Test fun differentAccountsAreDistinctStatesAndThePreviousUrlIsNotReused() {
        val a = normalHomeAvatarState(true, "https://cdn.test/a.png", true)
        val b = normalHomeAvatarState(true, "https://cdn.test/b.png", null)
        assertNotEquals(a, b)
        // The state function is pure: swapping the URL changes the result with no hidden memory.
        assertEquals(
            NormalHomeAvatarState.PROFILE_DEFAULT,
            normalHomeAvatarState(true, "https://cdn.test/b.png", false),
        )
        assertEquals(
            NormalHomeAvatarVisual.NH07,
            visual(true, "https://cdn.test/b.png", false),
        )
    }
}
