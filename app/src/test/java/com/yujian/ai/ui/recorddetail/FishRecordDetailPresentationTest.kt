package com.yujian.ai.ui.recorddetail

import com.yujian.ai.catches.BsideStatus
import com.yujian.ai.catches.RemoteCatch
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.text.SimpleDateFormat
import java.util.Calendar
import java.util.Locale
import java.util.TimeZone

class FishRecordDetailPresentationTest {
    private val record = RemoteCatch(
        id = "catch-42",
        imageUrl = "https://example.test/catch.jpg",
        speciesId = "grass_carp",
        speciesName = "草鱼",
        confidence = .96f,
        modelVersion = "test",
        capturedAt = "2026-09-25T08:30:00Z",
        createdAt = "2026-09-25T08:30:00Z",
        lengthCm = 42.6f,
        weightKg = 1.28f,
        location = "浙江·千岛湖",
        bsideStatus = BsideStatus.NONE,
    )

    @Test
    fun loading_is_selected_for_requested_catch_id() {
        assertEquals(
            FishRecordDetailUiState.Loading,
            FishRecordDetailPresentation.resolve("catch-42", emptyList(), loading = true, error = null),
        )
    }

    @Test
    fun matching_record_is_success() {
        val state = FishRecordDetailPresentation.resolve("catch-42", listOf(record), loading = false, error = null)
        assertEquals(FishRecordDetailUiState.Success(record), state)
    }

    @Test
    fun cached_record_wins_over_refresh_error() {
        val state = FishRecordDetailPresentation.resolve(
            "catch-42",
            listOf(record),
            loading = false,
            error = "private server detail",
        )
        assertEquals(FishRecordDetailUiState.Success(record), state)
    }

    @Test
    fun missing_record_is_empty_and_request_error_is_error() {
        assertEquals(
            FishRecordDetailUiState.Empty,
            FishRecordDetailPresentation.resolve("missing", listOf(record), loading = false, error = null),
        )
        assertEquals(
            FishRecordDetailUiState.Error("暂时无法打开这条鱼获"),
            FishRecordDetailPresentation.resolve("missing", emptyList(), loading = false, error = "网络不可用"),
        )
    }

    @Test
    fun hero_metadata_keeps_long_location_separate_from_measurements() {
        val longLocation = "上海市青浦区华新镇淀山湖沿岸靠近北侧木栈道入口"
        val metadata = FishRecordDetailPresentation.heroMetadata(
            record.copy(location = longLocation, speciesName = "鲤鱼"),
        )

        assertEquals("鲤鱼", metadata.speciesName)
        assertEquals("42.6 cm · 1.28 kg", metadata.measurement)
        assertEquals(longLocation, metadata.location)
    }

    @Test
    fun hero_metadata_omits_each_missing_optional_field() {
        val metadata = FishRecordDetailPresentation.heroMetadata(
            record.copy(lengthCm = null, weightKg = null, location = "null"),
        )

        assertEquals(null, metadata.measurement)
        assertEquals(null, metadata.location)
    }

    @Test
    fun fields_render_measurement_combinations_without_placeholders() {
        assertEquals("42.6 cm · 1.28 kg", FishRecordDetailPresentation.measurement(record))
        assertEquals("42.6 cm", FishRecordDetailPresentation.measurement(record.copy(weightKg = null)))
        assertEquals("1.28 kg", FishRecordDetailPresentation.measurement(record.copy(lengthCm = null)))
        assertEquals(null, FishRecordDetailPresentation.measurement(record.copy(lengthCm = null, weightKg = null)))
    }

    @Test
    fun saved_story_is_preserved_and_sentinel_values_are_hidden() {
        assertEquals("第一条黑鱼。", FishRecordDetailPresentation.story(record.copy(story = "第一条黑鱼。")))
        assertEquals(null, FishRecordDetailPresentation.story(record.copy(story = "null")))
        assertEquals(null, FishRecordDetailPresentation.story(record.copy(story = "undefined")))
        assertEquals(null, FishRecordDetailPresentation.story(record.copy(story = "   ")))
    }

    @Test
    fun nonFinite_measurements_are_omitted() {
        assertEquals(
            "1.28 kg",
            FishRecordDetailPresentation.measurement(record.copy(lengthCm = Float.NaN)),
        )
        assertEquals(
            "42.6 cm",
            FishRecordDetailPresentation.measurement(record.copy(weightKg = Float.POSITIVE_INFINITY)),
        )
    }

    @Test
    fun first_bside_reveal_requires_ready_asset_and_unconsumed_flag() {
        assertTrue(
            FishRecordDetailPresentation.shouldAutoRevealBside(
                BsideStatus.READY,
                hasAsset = true,
                firstRevealDone = false,
            ),
        )
        assertFalse(
            FishRecordDetailPresentation.shouldAutoRevealBside(
                BsideStatus.READY,
                hasAsset = false,
                firstRevealDone = false,
            ),
        )
        assertFalse(
            FishRecordDetailPresentation.shouldAutoRevealBside(
                BsideStatus.GENERATING,
                hasAsset = true,
                firstRevealDone = false,
            ),
        )
        assertFalse(
            FishRecordDetailPresentation.shouldAutoRevealBside(
                BsideStatus.READY,
                hasAsset = true,
                firstRevealDone = true,
            ),
        )
    }

    @Test
    fun sentinelLocationIsMissingAndTimestampIsHumanReadable() {
        val zone = TimeZone.getTimeZone("GMT+08:00")
        val todayAt2007 = Calendar.getInstance(zone).apply {
            set(Calendar.HOUR_OF_DAY, 20)
            set(Calendar.MINUTE, 7)
            set(Calendar.SECOND, 19)
            set(Calendar.MILLISECOND, 0)
        }
        val createdAt = SimpleDateFormat("yyyy-MM-dd'T'HH:mm:ssXXX", Locale.US).apply {
            timeZone = zone
        }.format(todayAt2007.time)
        val missingLocation = record.copy(
            location = "null",
            capturedAt = "invalid",
            createdAt = createdAt,
        )

        assertEquals(null, FishRecordDetailPresentation.location(missingLocation))
        assertEquals("浙江 · 千岛湖", FishRecordDetailPresentation.location(record))
        assertEquals(SimpleDateFormat("yyyy-MM-dd HH:mm", Locale.CHINA).format(todayAt2007.time), FishRecordDetailPresentation.capturedAt(missingLocation))
        assertFalse(FishRecordDetailPresentation.capturedAt(missingLocation)!!.contains("T20:07"))
    }

    @Test
    fun invalidBothTimestampsNeverBecome1970() {
        val missing = record.copy(capturedAt = "invalid", createdAt = "undefined")

        assertEquals(null, FishRecordDetailPresentation.capturedAt(missing))
        assertFalse(FishRecordDetailPresentation.capturedAt(missing).orEmpty().contains("1970"))
    }

    @Test
    fun navigation_contract_targets_catch_id_route() {
        assertEquals("catch/{catchId}?section={section}", FishRecordDetailRoute)
    }
}
