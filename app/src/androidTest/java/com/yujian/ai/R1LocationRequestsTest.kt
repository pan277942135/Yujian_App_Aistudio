package com.yujian.ai

import androidx.test.platform.app.InstrumentationRegistry
import com.yujian.ai.privacy.DraftLocationRequests
import com.yujian.ai.privacy.LocationAutoFillMode
import com.yujian.ai.privacy.LocationPermissionInspector
import com.yujian.ai.privacy.OwnerLocationPreferences
import java.util.UUID
import org.junit.Assert.*
import org.junit.Test

/** Controlled permission snapshots and provider completions. Does not read the device location. */
class R1LocationRequestsTest {
    private val context = InstrumentationRegistry.getInstrumentation().targetContext
    private val settings = OwnerLocationPreferences(context)
    private val result = OwnerLocationPreferences(context)
    private val owner = "guest:r1-fixture-" + UUID.randomUUID()
    private val granted = LocationPermissionInspector.evaluateStatus(true, true, true, true, false)
    private val denied = LocationPermissionInspector.evaluateStatus(false, false, true, true, false)

    @Test fun oneShotDoesNotEnableFutureAccess() {
        val gate = DraftLocationRequests(owner, "first")
        val ticket = requireNotNull(gate.begin(false, result.getAutoFillMode(owner), granted))
        assertTrue(gate.accept(ticket, owner, "first", result.getAutoFillMode(owner), granted, ""))
        assertNotEquals(LocationAutoFillMode.ENABLED, settings.getAutoFillMode(owner))
        assertNull(DraftLocationRequests(owner, "next").begin(true, settings.getAutoFillMode(owner), granted))
    }

    @Test fun preferenceAndGrantAreBothRequiredAtStartAndDelivery() {
        val gate = DraftLocationRequests(owner, "record")
        try {
            result.setAutoFillMode(LocationAutoFillMode.ENABLED, owner)
            assertEquals(LocationAutoFillMode.ENABLED, settings.getAutoFillMode(owner))
            val first = requireNotNull(gate.begin(true, result.getAutoFillMode(owner), granted))
            assertTrue(gate.accept(first, owner, "record", result.getAutoFillMode(owner), granted, ""))
            val pending = requireNotNull(gate.begin(true, result.getAutoFillMode(owner), granted))
            assertFalse(gate.accept(pending, owner, "record", result.getAutoFillMode(owner), denied, ""))
            assertNull(gate.begin(true, result.getAutoFillMode(owner), denied))
            val again = requireNotNull(gate.begin(true, result.getAutoFillMode(owner), granted))
            settings.setAutoFillMode(LocationAutoFillMode.DISABLED, owner)
            assertFalse(gate.accept(again, owner, "record", result.getAutoFillMode(owner), granted, ""))
            assertNull(gate.begin(true, result.getAutoFillMode(owner), granted))
        } finally {
            context.getSharedPreferences(OwnerLocationPreferences.PREFERENCES_NAME, 0).edit()
                .remove("autofill_mode:$owner").apply()
        }
    }

    @Test fun lateProviderCannotOverwriteManualOrOtherRecord() {
        val gate = DraftLocationRequests(owner, "first")
        val mode = LocationAutoFillMode.ENABLED
        var location = ""
        fun controlledProvider(): (String, String) -> Unit {
            val ticket = requireNotNull(gate.begin(true, mode, granted))
            return { draft, value ->
                if (gate.accept(ticket, owner, draft, mode, granted, location)) location = value
            }
        }
        val pending = controlledProvider()
        location = "手动地点"
        gate.cancel()
        pending("first", "迟到位置")
        assertEquals("手动地点", location)
        location = ""
        val next = controlledProvider()
        next("another-record", "前一条地点")
        assertEquals("", location)
    }
}
