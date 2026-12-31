package com.yujian.ai.privacy

import org.junit.Assert.*
import org.junit.Test

class Location07Test {
    @Test fun activePermissionIsNotConsent() {
        for (api in listOf(29, 30, 36)) for (fine in listOf(true, false)) {
            val state = LocationPermissionInspector.evaluateStatus(fine, true, true, true, false, api)
            assertTrue(state.canLocateNow)
            for (action in LocationIntent.entries) {
                assertEquals(api < 30 && action == LocationIntent.COMMIT_CURRENT,
                    LocationConsent.canAsk(action, LocationAutoFillMode.UNASKED, state))
            }
        }
    }
}
