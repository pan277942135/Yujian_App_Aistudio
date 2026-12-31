package com.yujian.ai.ui.recognition.result

import kotlinx.coroutines.runBlocking
import org.junit.Assert.*
import org.junit.Test

class Location07ReverseTest {
    @Test fun coarseCanUseAnEnabledSystemFusionSourceWithoutChangingPreciseRequests() {
        assertEquals(listOf("network", "gps"), fixProviders(30, false))
        assertEquals(listOf("network", "gps"), fixProviders(36, true))
        assertEquals(listOf("network", "gps", "fused"), fixProviders(31, false))
    }

    private val point = PlacePoint(20.0, 100.0, PointSource.DEVICE, PlaceCrs.WGS84)

    @Test fun lateWrongOrEmptyNeverCompletesAnotherPoint() = runBlocking {
        val service = object : PlaceProvider {
            var reply: suspend () -> RecognitionPlace? = { null }
            override suspend fun search(query: String) = null
            override suspend fun reverse(point: PlacePoint) = reply()
        }
        assertEquals(LocationOutcome(FixStage.REVERSE_EMPTY, point), reverseFreshPoint(point, service, 500))
        service.reply = { RecognitionPlace("旧", point = point.copy(latitude = 30.0)) }
        assertNull(reverseFreshPoint(point, service, 500).place)
        service.reply = { kotlinx.coroutines.delay(1000); RecognitionPlace("迟到", point = point) }
        assertEquals(LocationOutcome(FixStage.REVERSE_TIMEOUT, point), reverseFreshPoint(point, service, 50))
        service.reply = { throw MapServiceFailure(FixStage.AUTH_ERROR) }
        assertEquals(FixStage.AUTH_ERROR, reverseFreshPoint(point, service, 500).stage)
        service.reply = { RecognitionPlace("测试", point = point) }
        assertEquals("测试", reverseFreshPoint(point, service, 500).place?.name)
    }
}
