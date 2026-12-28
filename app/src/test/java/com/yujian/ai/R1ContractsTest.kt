package com.yujian.ai

import com.yujian.ai.privacy.DraftLocationRequests
import com.yujian.ai.privacy.LocationAutoFillMode
import com.yujian.ai.privacy.LocationPermissionInspector
import com.yujian.ai.session.FirstSavePromptState
import com.yujian.ai.ui.p1.*
import com.yujian.ai.ui.recognition.v3.resultInkWidth
import org.junit.Assert.*
import org.junit.Test

class R1ContractsTest {
    private val prompt = FirstSavePromptRequest(
        guestId = "isolated", isLoggedIn = false, promptState = FirstSavePromptState.PENDING,
        destination = SaveLandingDestination.HOME, isForeground = true, homePhotoLanded = true,
        hasVerifiedHomeCard = true, localCatchCount = 1, correctionPromptVisible = false, otherModalVisible = false,
    )
    private val enabled = LocationAutoFillMode.ENABLED
    private val granted = LocationPermissionInspector.evaluateStatus(false, true, true, true, false, 34)

    @Test fun promptDefersUntilCardIsLandedInForeground() {
        listOf(prompt.copy(homePhotoLanded = false), prompt.copy(isForeground = false),
            prompt.copy(correctionPromptVisible = true), prompt.copy(otherModalVisible = true),
            prompt.copy(hasVerifiedHomeCard = false), prompt.copy(localCatchCount = 0)).forEach {
            assertEquals(FirstSavePromptDecision.DEFER, FirstSavePromptCoordinator.evaluate(it))
        }
        assertEquals(FirstSavePromptDecision.SHOW_INLINE, FirstSavePromptCoordinator.evaluate(prompt))
    }

    @Test fun noPromptForMemoryLoginOrConsumed() {
        listOf(prompt.copy(destination = SaveLandingDestination.MEMORY), prompt.copy(isLoggedIn = true),
            prompt.copy(promptState = FirstSavePromptState.CONSUMED)).forEach {
            assertEquals(FirstSavePromptDecision.SUPPRESS, FirstSavePromptCoordinator.evaluate(it))
        }
    }

    @Test fun onlyCurrentUneditedDraftCanReceiveAnAutomaticFix() {
        val gate = DraftLocationRequests("a", "one")
        fun start() = requireNotNull(gate.begin(true, enabled, granted))
        val first = start()
        val second = start()
        assertFalse(gate.accept(first, "a", "one", enabled, granted, ""))
        assertFalse(gate.accept(second, "b", "one", enabled, granted, ""))
        assertFalse(gate.accept(start(), "a", "two", enabled, granted, ""))
        assertFalse(gate.accept(start(), "a", "one", enabled, granted, "manual"))
        val last = start()
        assertTrue(gate.accept(last, "a", "one", enabled, granted, ""))
        assertFalse(gate.accept(last, "a", "one", enabled, granted, ""))
    }

    @Test fun preferenceDoesNotConferPermissionAndManualDoesNotEnableAutomaticAccess() {
        val gate = DraftLocationRequests("a", "one")
        assertNull(gate.begin(true, enabled, granted.copy(fineGranted = false, coarseGranted = false)))
        assertNull(gate.begin(true, enabled, granted.copy(servicesEnabled = false)))
        assertNull(gate.begin(true, LocationAutoFillMode.DISABLED, granted))
        assertNotNull(gate.begin(false, LocationAutoFillMode.DISABLED, granted))
    }

    @Test fun inscriptionFitsNarrowAndLongTitlesWithoutVerticalOverflow() {
        assertEquals(84f, resultInkWidth(2f, 180f, 42f), 0.01f)
        assertEquals(128f, resultInkWidth(5.3f, 128f, 42f), 0.01f)
        assertEquals(0f, resultInkWidth(Float.NaN, 160f, 42f), 0f)
    }
}
