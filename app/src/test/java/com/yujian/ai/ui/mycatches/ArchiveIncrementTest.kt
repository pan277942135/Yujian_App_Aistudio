package com.yujian.ai.ui.mycatches

import com.yujian.ai.catches.RemoteCatch
import com.yujian.ai.ui.mycatches.filter.*
import org.junit.Assert.*
import org.junit.Test
import java.util.TimeZone

class ArchiveIncrementTest {
    private fun row(i:Int) = RemoteCatch(id="r$i", imageUrl="",speciesId="s${i%3}",speciesName="鱼${i%3}",
        confidence=.9f, modelVersion="test", capturedAt="2024-02-29T20:00:00Z", createdAt="2024-02-29T20:00:00Z",
        lengthCm=if (i%2==0) 60f else 40f,weightKg=3f,location="水库")
    @Test fun b01ArchiveUsesTheRequestedZone() {
        val records=List(1000,::row)
        val now=1709254800000L
        val march=MyCatchesFilterState(timeRange=CatchTimeRange.ThisMonth,speciesIds=setOf("s0","s1"),
            specialMarks=setOf(SpecialCatchMark.Longest,SpecialCatchMark.Heaviest))
        val east=FilterIndex.build(records,now,TimeZone.getTimeZone("Asia/Shanghai"))
        val utc=FilterIndex.build(records,now,TimeZone.getTimeZone("UTC"))
        assertEquals(667,east.previewCount("水库",march))
        assertEquals(0,utc.previewCount("水库",march))
        assertEquals(east.matchingCatches("水库",march).map { it.id }.toSet().size,east.previewCount("水库",march))
        assertEquals(0,east.previewCount("山",march))
    }
    @Test fun b05DismissStrictEdges() {
        fun close(d:Float, v:Float=0f)=shouldDismissFilter(d,1000f,v,950f,36f)
        assertFalse(close(280f))
        assertTrue(close(281f))
        assertFalse(close(37f,950f))
        assertTrue(close(37f,951f))
        assertFalse(close(36f,951f))
        assertFalse(close(-3f,-1000f))
        assertFalse(takesSheetDrag(0f, 0f))
        assertFalse(takesSheetDrag(2f, 4f))
        assertTrue(takesSheetDrag(4f, 0f))
        assertEquals(320,R4Tokens.OpenDurationMs)
        assertEquals(240,R4Tokens.CloseDurationMs)
    }

    @Test fun b02UnavailableAndCustomDates() {
        val utc = TimeZone.getTimeZone("UTC")
        val index = FilterIndex.build(listOf(row(0)), 1709254800000L, utc)
        val leap = MyCatchesFilterState(timeRange = CatchTimeRange.Custom,
            customStartDate = "2024-02-29", customEndDate = "2024-02-29")
        fun count(draft: MyCatchesFilterState) = index.preview("", draft, false, false)
        assertEquals(1, count(leap))
        assertNull(count(leap.copy(customStartDate = null)))
        assertNull(count(leap.copy(customEndDate = "2024-03-02")))
        assertNull(count(leap.copy(customStartDate = "2023-02-29")))
        assertNull(index.preview("", leap, true, false))
        assertNull(index.preview("", leap, false, true))
        assertEquals(0, count(leap.copy(speciesIds = setOf("other"))))
        assertEquals(1, count(leap.cleared()))
        assertEquals(1, count(MyCatchesFilterState(timeRange = CatchTimeRange.Last3Months)))
        val confirm = FilterConfirmation(1)
        assertFalse(confirm.accept(2))
        assertTrue(confirm.accept(1))
        assertFalse(confirm.accept(1))
        assertFalse(FilterConfirmation(0).accept(0))
    }

    @Test fun b03KeepPositionOnlyForSameFilter() {
        val applied = MyCatchesFilterState(speciesIds = setOf("s1"))
        val opened = FilterSessionReducer.openSheet(applied, FilterIndex.build(listOf(row(1))))
        assertNull(restartArchive(applied, opened.draft))
        val cleared = FilterSessionReducer.resetDraft(opened).draft
        assertEquals(3, restartArchive(applied, cleared))
        assertFalse(cleared.isActive)
        val day = groupCatchesByMonthAndDay(List(8, ::row)).single().days.single()
        val changed = day.copy(catches = listOf(row(10)) + day.catches)
        assertEquals(8, restoreRecord(listOf(changed), "r7", day.key)?.second)
        assertEquals(0, restoreRecord(listOf(day), "gone", day.key)?.second)
    }

    @Test fun b04FitOrWrap() {
        assertEquals(4, optionColumns(350f, 1f, 4, 80f))
        for (scale in listOf(1f, 1.3f, 1.5f)) {
            assertTrue(optionColumns(280f, scale, 4, 80f) in 1..3)
            assertEquals(1, optionColumns(350f, scale, 4, 190f))
        }
    }

    @Test fun b06LocalEditorChangesDoNotLeak() {
        val applied = MyCatchesFilterState(speciesIds = setOf("s1"))
        val reducer = FilterSessionReducer
        val open = reducer.openSheet(applied, FilterIndex.build(listOf(row(1))))
        val date = reducer.openDateEditor(open, "2024-03-01")
        val changed = reducer.tapDateInEditor(date.editor as FilterEditorRoute.Dates, "2024-02-29", "2024-03-01")
        assertEquals(open, reducer.navigateBack(date.copy(editor = changed)))
        val length = reducer.openMeasureEditor(open, MeasureDimension.LENGTH)
        val confirmed = reducer.confirmMeasureEditor(length.copy(editor =
            (length.editor as FilterEditorRoute.Measure).copy(minText = "40")))
        assertEquals(40f, confirmed.draft.customLengthMinCm)
        assertFalse(reducer.closeSheet(confirmed).isOpen)
        assertNull(open.draft.customLengthMinCm)
    }

    @Test fun b07EqualDistanceUsesFocus() {
        assertEquals(1, nearestThumb(60f,60f,60f,MeasureFieldFocus.MAX))
        assertEquals(0, nearestThumb(50f,40f,60f,MeasureFieldFocus.MIN))
        assertEquals(1, nearestThumb(51f,40f,60f,MeasureFieldFocus.MIN))
        listOf("1.", "-1", "NaN", "1.999").forEach { assertFalse(validateMeasureInput(it,"").isValid) }
        assertTrue(validateMeasureInput("0","9000").isValid)
        assertTrue(validateMeasureInput("3","3").isValid)
        val index = FilterIndex.build(listOf(row(0)))
        assertEquals(1,index.previewCount("",MyCatchesFilterState(customLengthMinCm=40f,
            customLengthMaxCm=60f,customWeightMaxKg=3f)))
    }
}
