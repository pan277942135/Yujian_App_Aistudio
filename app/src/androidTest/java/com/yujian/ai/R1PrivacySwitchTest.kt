package com.yujian.ai

import android.content.Context
import androidx.activity.ComponentActivity
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsOff
import androidx.compose.ui.test.assertIsOn
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.test.platform.app.InstrumentationRegistry
import com.yujian.ai.auth.AuthRepository
import com.yujian.ai.privacy.*
import com.yujian.ai.ui.screens.DataPrivacyScreen
import org.junit.Assert.*
import org.junit.Rule
import org.junit.Test

/** Shipped P12 switch for the isolated guest. This test never requests system permissions. */
class R1PrivacySwitchTest {
    @get:Rule val compose = createAndroidComposeRule<ComponentActivity>()

    @Test fun disablingAutoFillInPrivacyRejectsPendingAndSubsequentFixes() {
        val context = InstrumentationRegistry.getInstrumentation().targetContext
        val prefs = OwnerLocationPreferences(context)
        val owner = prefs.currentOwnerKey()
        check(owner.startsWith("guest:")) { "Requires an isolated guest install" }
        val store = context.getSharedPreferences(OwnerLocationPreferences.PREFERENCES_NAME, Context.MODE_PRIVATE)
        val key = "autofill_mode:$owner"
        val original = store.getString(key, null)
        val before = LocationPermissionInspector.resolve(context)
        val grant = LocationPermissionInspector.evaluateStatus(true, false, true, true, false)
        val requests = DraftLocationRequests(owner, "r1-privacy")
        try {
            prefs.setAutoFillMode(LocationAutoFillMode.ENABLED)
            val pending = requireNotNull(requests.begin(true, prefs.getAutoFillMode(), grant))
            compose.setContent {
                DataPrivacyScreen(
                    authRepository = AuthRepository(), accessToken = null,
                    onAuthenticationExpired = { error("Guest must stay signed out") },
                    onPrivacyPolicy = {}, onComingSoon = {}, onBack = {},
                )
            }
            compose.onNodeWithText("自动填写当前位置", useUnmergedTree = true).assertIsDisplayed()
            val control = compose.onNodeWithTag("privacy_location_autofill_switch", useUnmergedTree = true)
            control.assertIsOn().performClick()
            control.assertIsOff()
            compose.runOnIdle {
                val setting = prefs.getAutoFillMode()
                assertEquals(LocationAutoFillMode.DISABLED, setting)
                assertFalse(requests.accept(pending, owner, "r1-privacy", setting, grant, ""))
                assertNull(requests.begin(true, setting, grant))
                val after = LocationPermissionInspector.resolve(context)
                assertEquals(before.fineGranted, after.fineGranted)
                assertEquals(before.coarseGranted, after.coarseGranted)
                assertEquals(before.askedBefore, after.askedBefore)
            }
        } finally {
            if (original == null) store.edit().remove(key).apply()
            else store.edit().putString(key, original).apply()
        }
    }
}
