package com.yujian.ai.ui.p1

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class P11AccountR3ContractsTest {

    @Test
    fun registerPassword_rejectsWhitespaceOnlyAndBoundsWithoutSilentTrim() {
        assertFalse(isValidRegisterPassword(""))
        assertFalse(isValidRegisterPassword("12345"))
        assertFalse(isValidRegisterPassword("      "))
        assertFalse(isValidRegisterPassword("\t\n    "))
        assertTrue(isValidRegisterPassword("123456"))
        assertTrue(isValidRegisterPassword(" abcd ")) // length 6, preserves raw string
        assertTrue(isValidRegisterPassword("x".repeat(72)))
        assertFalse(isValidRegisterPassword("x".repeat(73)))
    }

    @Test
    fun privacyToggleState_neverDisplaysUnknownAsOffSwitch() {
        val loading = resolvePrivacyToggleState(loading = true, enabledValue = null, readStatusCode = null)
        assertEquals(PrivacyToggleState.LOADING, loading)
        assertFalse(loading.showsInteractiveSwitch())

        val unavailable404 = resolvePrivacyToggleState(loading = false, enabledValue = null, readStatusCode = 404)
        assertEquals(PrivacyToggleState.ERROR, unavailable404)
        assertFalse(unavailable404.showsInteractiveSwitch())

        val unavailable501 = resolvePrivacyToggleState(loading = false, enabledValue = null, readStatusCode = 501, unavailable = true)
        assertEquals(PrivacyToggleState.UNAVAILABLE, unavailable501)
        assertFalse(unavailable501.showsInteractiveSwitch())

        val expired = resolvePrivacyToggleState(loading = false, enabledValue = null, readStatusCode = 401)
        assertEquals(PrivacyToggleState.AUTH_EXPIRED, expired)
        assertFalse(expired.showsInteractiveSwitch())

        val error = resolvePrivacyToggleState(loading = false, enabledValue = null, readStatusCode = 500)
        assertEquals(PrivacyToggleState.ERROR, error)
        assertFalse(error.showsInteractiveSwitch())

        val confirmedOff = resolvePrivacyToggleState(loading = false, enabledValue = false, readStatusCode = null)
        assertEquals(PrivacyToggleState.DISABLED, confirmedOff)
        assertTrue(confirmedOff.showsInteractiveSwitch())

        val confirmedOn = resolvePrivacyToggleState(loading = false, enabledValue = true, readStatusCode = null)
        assertEquals(PrivacyToggleState.ENABLED, confirmedOn)
        assertTrue(confirmedOn.showsInteractiveSwitch())
    }

    @Test
    fun emptyHomeAvatarMode_respectsResolvingAndGuestEntryGate() {
        assertEquals(
            EmptyHomeAvatarMode.MEMBER_PROFILE,
            resolveEmptyHomeAvatarMode(isLoggedIn = true, isResolving = true, allowGuestEntry = false),
        )
        assertEquals(
            EmptyHomeAvatarMode.HIDDEN_RESOLVING,
            resolveEmptyHomeAvatarMode(isLoggedIn = false, isResolving = true, allowGuestEntry = true),
        )
        assertEquals(
            EmptyHomeAvatarMode.GUEST_NH07,
            resolveEmptyHomeAvatarMode(isLoggedIn = false, isResolving = false, allowGuestEntry = true),
        )
        assertEquals(
            EmptyHomeAvatarMode.HIDDEN_RESOLVING,
            resolveEmptyHomeAvatarMode(isLoggedIn = false, isResolving = false, allowGuestEntry = false),
        )
    }

    @Test
    fun r3PortraitAndMotionConstants_matchFrozenKitSpec() {
        assertEquals(120f / 88f, R3PortraitDefaults.NH07_INNER_SCALE, 0.0001f)
        assertEquals(1f, R3PortraitDefaults.USER_PHOTO_SCALE, 0.0001f)
        assertEquals(1490L, R3PortraitDefaults.AUTH_SUCCESS_TOAST_MS)
        assertEquals(415f, R3PortraitDefaults.LOGIN_PLATE_TOP_REF_DP, 0.01f)
        assertEquals(347f, R3PortraitDefaults.REGISTER_PLATE_TOP_REF_DP, 0.01f)
        assertEquals(831f, R3PortraitDefaults.PLATE_BOTTOM_REF_DP, 0.01f)
        assertEquals(480, R3PortraitDefaults.EMPTY_AVATAR_TO_LOGIN_MS)
        assertEquals(330, R3PortraitDefaults.FORM_SWITCH_MS)
        assertEquals(380, R3PortraitDefaults.MINE_TRANSITION_MS)
        assertEquals(480, R3PortraitDefaults.PHOTO_TO_AUTH_MS)
        assertEquals(460, R3PortraitDefaults.PHOTO_RETURN_MS)
    }

    @Test
    fun authSuccessReceipt_separatesLoginFromRegistrationWithUniqueEventId() {
        val login = AuthSuccessReceipt.loggedIn(10L)
        val reg = AuthSuccessReceipt.registered(11L)
        assertEquals("已登录", login.message)
        assertEquals("账号已创建", reg.message)
        assertEquals(1490L, login.durationMs)
        assertEquals(1490L, reg.durationMs)
        assertFalse(login.eventId == reg.eventId)
    }

    @Test
    fun migrationLockToken_blocksStaleOwnerOrGenerationCallbacks() {
        val current = MigrationLockToken(ownerScope = "auth:u1", sessionGeneration = 4L, requestId = 12L)
        assertTrue(current.matches("auth:u1", 4L, 12L))
        assertFalse(current.matches("auth:u2", 4L, 12L))
        assertFalse(current.matches("auth:u1", 5L, 12L))
        assertFalse(current.matches("auth:u1", 4L, 13L))
    }
}
