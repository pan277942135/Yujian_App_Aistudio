package com.yujian.ai.ui.home

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Avatar Contract V1.1 regression suite.
 *
 * Three independent contracts are tested separately so a future change cannot
 * silently collapse them together:
 * 1. identity state machine (GUEST / DEFAULT / LOADING / IMAGE),
 * 2. visual resource mapping (NH07 for every non-real state, remote photo once),
 * 3. interaction and accessibility semantics per state.
 */
class NormalHomeAvatarContractTest {

    // ---------- 1. identity state machine ----------

    @Test
    fun guestAlwaysUsesGuestStateEvenWithAStaleAvatarUrl() {
        assertEquals(
            NormalHomeAvatarState.GUEST_DEFAULT,
            normalHomeAvatarState(isLoggedIn = false, avatarUrl = null, loadSucceeded = null),
        )
        assertEquals(
            "a stale URL from a previous account must not upgrade a guest",
            NormalHomeAvatarState.GUEST_DEFAULT,
            normalHomeAvatarState(
                isLoggedIn = false,
                avatarUrl = "https://example.test/avatar.png",
                loadSucceeded = true,
            ),
        )
    }

    @Test
    fun loggedInProfileUsesDefaultWhileMissingOrBlank() {
        assertEquals(
            NormalHomeAvatarState.PROFILE_DEFAULT,
            normalHomeAvatarState(isLoggedIn = true, avatarUrl = null, loadSucceeded = null),
        )
        assertEquals(
            NormalHomeAvatarState.PROFILE_DEFAULT,
            normalHomeAvatarState(isLoggedIn = true, avatarUrl = " ", loadSucceeded = null),
        )
        assertEquals(
            NormalHomeAvatarState.PROFILE_DEFAULT,
            normalHomeAvatarState(isLoggedIn = true, avatarUrl = "   ", loadSucceeded = false),
        )
    }

    @Test
    fun loggedInProfileCoversLoadingSuccessAndFailure() {
        assertEquals(
            NormalHomeAvatarState.PROFILE_LOADING,
            normalHomeAvatarState(
                isLoggedIn = true,
                avatarUrl = "https://example.test/avatar.png",
                loadSucceeded = null,
            ),
        )
        assertEquals(
            NormalHomeAvatarState.PROFILE_IMAGE,
            normalHomeAvatarState(
                isLoggedIn = true,
                avatarUrl = "https://example.test/avatar.png",
                loadSucceeded = true,
            ),
        )
        assertEquals(
            "FAILURE falls back to the default state, never to a broken image",
            NormalHomeAvatarState.PROFILE_DEFAULT,
            normalHomeAvatarState(
                isLoggedIn = true,
                avatarUrl = "https://example.test/avatar.png",
                loadSucceeded = false,
            ),
        )
    }

    // ---------- 2. visual resource mapping ----------

    @Test
    fun everyNonRealStateMapsToTheFrozenNh07Artwork() {
        assertEquals(NormalHomeAvatarVisual.NH07, normalHomeAvatarVisual(NormalHomeAvatarState.GUEST_DEFAULT))
        assertEquals(NormalHomeAvatarVisual.NH07, normalHomeAvatarVisual(NormalHomeAvatarState.PROFILE_DEFAULT))

        assertTrue(normalHomeAvatarUsesNh07(normalHomeAvatarVisual(NormalHomeAvatarState.GUEST_DEFAULT)))
        assertTrue(normalHomeAvatarUsesNh07(normalHomeAvatarVisual(NormalHomeAvatarState.PROFILE_DEFAULT)))
        assertTrue(normalHomeAvatarUsesNh07(normalHomeAvatarVisual(NormalHomeAvatarState.PROFILE_LOADING)))
    }

    @Test
    fun loadingKeepsNh07BehindTheLowContrastHint() {
        assertEquals(
            NormalHomeAvatarVisual.NH07_WITH_LOADING_HINT,
            normalHomeAvatarVisual(NormalHomeAvatarState.PROFILE_LOADING),
        )
        assertTrue(
            "the loading state must still draw NH07 underneath the hint",
            normalHomeAvatarUsesNh07(normalHomeAvatarVisual(NormalHomeAvatarState.PROFILE_LOADING)),
        )
    }

    @Test
    fun onlyASuccessfulLoadReplacesNh07WithTheRealPhoto() {
        val visual = normalHomeAvatarVisual(
            normalHomeAvatarState(
                isLoggedIn = true,
                avatarUrl = "https://example.test/avatar.png",
                loadSucceeded = true,
            ),
        )
        assertEquals(NormalHomeAvatarVisual.REMOTE_PROFILE, visual)
        assertFalse("REAL must not draw the NH07 fallback", normalHomeAvatarUsesNh07(visual))
    }

    @Test
    fun failureReturnsToNh07NotToThePreviousPhoto() {
        val failed = normalHomeAvatarState(
            isLoggedIn = true,
            avatarUrl = "https://example.test/broken.png",
            loadSucceeded = false,
        )
        assertEquals(NormalHomeAvatarState.PROFILE_DEFAULT, failed)
        assertTrue(normalHomeAvatarUsesNh07(normalHomeAvatarVisual(failed)))
    }

    @Test
    fun fiveStateMatrixIsFullyCoveredByTheFrozenContract() {
        // GUEST / DEFAULT / LOADING / FAILURE -> NH07 ; REAL -> remote profile photo
        val matrix = linkedMapOf(
            "GUEST" to normalHomeAvatarState(false, null, null),
            "DEFAULT" to normalHomeAvatarState(true, null, null),
            "LOADING" to normalHomeAvatarState(true, "https://example.test/a.png", null),
            "FAILURE" to normalHomeAvatarState(true, "https://example.test/a.png", false),
            "REAL" to normalHomeAvatarState(true, "https://example.test/a.png", true),
        )
        val nh07States = matrix.filterValues { normalHomeAvatarUsesNh07(normalHomeAvatarVisual(it)) }.keys
        assertEquals(setOf("GUEST", "DEFAULT", "LOADING", "FAILURE"), nh07States)
        assertEquals(
            NormalHomeAvatarVisual.REMOTE_PROFILE,
            normalHomeAvatarVisual(matrix.getValue("REAL")),
        )
    }

    @Test
    fun fallbackContractPointsAtTheFrozenNh07RuntimeAsset() {
        assertEquals("nh07_default_avatar_3x_192", NormalHomeAvatarFallbackResourceName)
        assertEquals(
            "b79dc7eaa6da78722cedb240b35985871c422531b3d452efaa5fba9aa3eeb7c2",
            NormalHomeAvatarFallbackSha256,
        )
    }

    // ---------- 3. interaction + accessibility semantics ----------

    @Test
    fun guestAndSignedInKeepSeparateTapDestinations() {
        // Derived from isLoggedIn only: unifying the artwork must never route a
        // guest into the profile destination.
        assertEquals("登录或注册", normalHomeAvatarContentDescription(isLoggedIn = false))
        assertEquals("个人中心", normalHomeAvatarContentDescription(isLoggedIn = true))
        assertEquals(NormalHomeAvatarAction.LOGIN, normalHomeAvatarAction(isLoggedIn = false))
        assertEquals(NormalHomeAvatarAction.PROFILE, normalHomeAvatarAction(isLoggedIn = true))
    }

    @Test
    fun accessibilityLabelsStayPerIdentityState() {
        assertEquals("访客头像", normalHomeAvatarStateDescription(NormalHomeAvatarState.GUEST_DEFAULT))
        assertEquals("默认头像", normalHomeAvatarStateDescription(NormalHomeAvatarState.PROFILE_DEFAULT))
        assertEquals("头像加载中", normalHomeAvatarStateDescription(NormalHomeAvatarState.PROFILE_LOADING))
        assertEquals("用户头像", normalHomeAvatarStateDescription(NormalHomeAvatarState.PROFILE_IMAGE))
    }

    @Test
    fun previousAccountAvatarCannotSurviveLogout() {
        // Some flows keep the previous URL in memory across logout; the state
        // machine must still resolve to GUEST and therefore to NH07.
        val loggedIn = AvatarContractProbe(
            isLoggedIn = true,
            avatarUrl = "https://example.test/a.png",
            loadSucceeded = true,
        )
        assertEquals(NormalHomeAvatarVisual.REMOTE_PROFILE, loggedIn.visual())

        val loggedOut = loggedIn.copy(isLoggedIn = false)
        assertEquals(NormalHomeAvatarState.GUEST_DEFAULT, loggedOut.state())
        assertEquals(NormalHomeAvatarVisual.NH07, loggedOut.visual())

        val nextAccount = AvatarContractProbe(isLoggedIn = true, avatarUrl = null, loadSucceeded = null)
        assertEquals(NormalHomeAvatarVisual.NH07, nextAccount.visual())
    }

    private data class AvatarContractProbe(
        val isLoggedIn: Boolean,
        val avatarUrl: String?,
        val loadSucceeded: Boolean?,
    ) {
        fun state() = normalHomeAvatarState(isLoggedIn, avatarUrl, loadSucceeded)
        fun visual() = normalHomeAvatarVisual(state())
    }
}
