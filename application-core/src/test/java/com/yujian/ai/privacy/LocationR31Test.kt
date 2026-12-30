package com.yujian.ai.privacy

import com.yujian.ai.InMemorySharedPreferences
import org.junit.Assert.*
import org.junit.Test

class LocationR31Test {
    private val legacy = LocationPermissionInspector.evaluateStatus(false,true,true,true,false,29)
    private val ambiguous = LocationPermissionInspector.evaluateStatus(true,true,true,true,false,36)
    private val enabled = LocationAutoFillMode.ENABLED

    @Test fun promptOnlyForExplicitCurrentOnFirstPersistentGrant() {
        for (intent in LocationIntent.entries) for (mode in LocationAutoFillMode.entries) {
            assertEquals(intent == LocationIntent.COMMIT_CURRENT && mode == LocationAutoFillMode.UNASKED,
                LocationConsent.canAsk(intent, mode, legacy))
            assertFalse(LocationConsent.canAsk(intent, mode, ambiguous))
            assertFalse(LocationConsent.canAsk(intent, mode, legacy.copy(servicesEnabled = false)))
        }
        assertEquals(LocationAutoFillMode.DISABLED, LocationConsent.choice(false))
        assertEquals(enabled, LocationConsent.choice(true))
    }

    @Test fun galleryManualAndUnknownNeverClaimCaptureLocation() {
        assertTrue(LocationConsent.autoEligible("camera",enabled,"",false))
        for (source in listOf("gallery", null, "history"))
            assertFalse(LocationConsent.autoEligible(source,enabled,"",false))
        assertFalse(LocationConsent.autoEligible("camera",enabled,"",true))
        assertFalse(LocationConsent.autoEligible("camera",enabled,"saved",false))
        assertFalse(LocationConsent.autoEligible("camera",LocationAutoFillMode.UNASKED,"",false))
    }

    @Test fun coarseIsUsableButModeOwnerAndDraftAreRechecked() {
        val scope = DraftLocationRequests("a","one")
        fun next() = requireNotNull(scope.begin(true, enabled, legacy))
        val old = next()
        val latest = next()
        assertFalse(scope.current(old))
        assertTrue(scope.accept(latest,"a","one",enabled,legacy,""))
        assertFalse(scope.accept(latest,"a","one",enabled,legacy,""))
        assertFalse(scope.accept(next(),"b","one",enabled,legacy,""))
        assertFalse(scope.accept(next(),"a","two",enabled,legacy,""))
        assertFalse(scope.accept(next(),"a","one",enabled,legacy,"manual"))
        assertFalse(scope.accept(next(),"a","one",LocationAutoFillMode.DISABLED,legacy,""))
        assertFalse(scope.accept(next(),"a","one",enabled,legacy.copy(servicesEnabled = false),""))
        val cancel = next()
        scope.cancel()
        assertFalse(scope.accept(cancel,"a","one",enabled,legacy,""))
    }

    @Test fun staleOwnerAndLongNamesNeverWriteOrLeakRecents() {
        var owner = "guest:a"
        val prefs = OwnerLocationPreferences(InMemorySharedPreferences()) { owner }
        repeat(6) { prefs.commitRecentOnSave(SavedPlaceEntry("Lake $it","private address")) }
        prefs.commitRecentOnSave(SavedPlaceEntry("  lake 5  "))
        assertEquals(5,prefs.readAllRecents().size)
        assertTrue(prefs.readAllRecents().all { it.secondaryAddress.isEmpty() })
        assertEquals(listOf("Lake 4","Lake 3"),prefs.visibleRecents("Lake 5",2).map { it.name })
        val before = prefs.readAllRecents()
        prefs.commitRecentOnSave(SavedPlaceEntry("鱼".repeat(41)))
        owner = "account:b"
        prefs.commitRecentOnSave(SavedPlaceEntry("late"),"guest:a")
        prefs.clearRecents("guest:a")
        assertTrue(prefs.readAllRecents().isEmpty())
        owner = "guest:a"
        assertEquals(before,prefs.readAllRecents())
    }
}
