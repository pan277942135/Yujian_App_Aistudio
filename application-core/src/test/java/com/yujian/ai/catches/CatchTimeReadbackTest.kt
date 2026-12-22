package com.yujian.ai.catches

import org.junit.Assert.*
import org.junit.Test

class CatchTimeReadbackTest {
    @Test fun comparesInstantsAcrossLeapDaysAndYears() {
        assertTrue(sameTimestamp("2024-02-29T16:01:00.000Z","2024-03-01T00:01:00+08:00"))
        assertTrue(sameTimestamp("2025-12-31T16:00:00Z","2026-01-01T00:00:00+08:00"))
        assertFalse(sameTimestamp("2025-12-31T16:01:00Z","2026-01-01T00:00:00+08:00"))
        assertFalse(sameTimestamp("2026-02-29T16:01:00Z","2026-03-01T00:01:00+08:00"))
        assertFalse(sameTimestamp("", ""))
    }
}
