package com.yujian.ai.ui.screens

import com.yujian.ai.catches.RemoteCatch
import com.yujian.ai.ui.mycatches.MyCatchesFilterState
import com.yujian.ai.ui.mycatches.displayMonths
import com.yujian.ai.ui.mycatches.filterAndSortCatches
import com.yujian.ai.ui.mycatches.groupCatchesByMonthAndDay
import com.yujian.ai.ui.mycatches.filter.shouldDismissFilter
import org.junit.Assert.assertEquals
import com.yujian.ai.ui.recorddetail.shouldReturnFromDetail
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class AppR2InteractionTest {
    @Test
    fun sameDayReflowRetainsOnlyLiveRowsAndRestoresWithoutDuplicates() {
        val all = (1..17).toList()
        val filtered = listOf(1, 3, 6, 9, 12, 14, 17)
        val exiting = timelineSlots(filtered, all, all.toSet())
        assertEquals(all, exiting)
        assertEquals(all, timelineSlots(all, exiting, all.toSet()))
        assertEquals(filtered, timelineSlots(filtered, filtered, all.toSet()))
        assertEquals(filtered, timelineSlots(filtered, all, filtered.toSet()))
        assertEquals(listOf(3, 2, 1), timelineSlots(listOf(3, 1), listOf(1, 2, 3), setOf(1, 2, 3)))
    }

    @Test
    fun registrationAndProfileCountUnicodeCodePointsAfterTrimming() {
        for (count in listOf(0, 1, 19, 20, 21)) {
            val input = "  ${"🐟".repeat(count)} "
            val expected = count in 1..20
            assertTrue(validateNicknameDraft(input).isValid == expected)
            assertTrue(isValidRegisterForm("angler", "123456", input) == expected)
        }
    }

    @Test
    fun detailReturnRequiresRealTravelEvenForAFastFling() {
        assertFalse(shouldReturnFromDetail(120f, 0f))
        assertTrue(shouldReturnFromDetail(121f, 0f))
        assertFalse(shouldReturnFromDetail(36f, 999f))
        assertFalse(shouldReturnFromDetail(40f, 870f))
        assertTrue(shouldReturnFromDetail(40f, 871f))
        assertFalse(shouldReturnFromDetail(50f, -999f))
    }

    @Test
    fun filterDismissUsesCurrentDisplacementIncludingDragReversals() {
        fun closes(distance: Float, velocity: Float) = shouldDismissFilter(distance, 600f, velocity, 950f, 36f)
        assertFalse(closes(168f, 0f))
        assertTrue(closes(199f, 0f)) // AG_R1 R4: strict 28%, previously one third.
        assertFalse(closes(20f, 1000f))
        assertTrue(closes(201f, 0f))
        assertTrue(closes(42f, 1000f))
        assertFalse(closes(42f, -1000f))
    }

    @Test
    fun dateOrderAndSpeciesFilterNeverReassignIds() {
        val records = (1..17).map { index ->
            val time = "2026-12-${index.toString().padStart(2, '0')}T12:00:00Z"
            val carp = index <= 7
            RemoteCatch(
                id = "r$index", imageUrl = "", speciesId = if (carp) "carp" else "bass",
                speciesName = if (carp) "鲤鱼" else "鲈鱼", confidence = 0.9f, modelVersion = "test",
                capturedAt = time, createdAt = time,
            )
        }
        val selected = MyCatchesFilterState(speciesIds = setOf("carp"))
        fun ids(filter: MyCatchesFilterState, oldest: Boolean = false): List<String> {
            val groups = groupCatchesByMonthAndDay(filterAndSortCatches(records, "", filter))
            return displayMonths(groups, oldest).flatMap { month ->
                month.days.flatMap { day -> day.catches.map { it.id } }
            }
        }
        val original = records.map { it.id }
        assertEquals(original.asReversed(), ids(MyCatchesFilterState()))
        assertEquals(original.take(7), ids(selected, true))
        assertEquals(original.asReversed(), ids(selected.cleared()))
        assertEquals(original, records.map { it.id })
    }
}
