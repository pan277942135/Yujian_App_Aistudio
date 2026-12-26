package com.yujian.ai.ui.mycatches.filter

import com.yujian.ai.ui.mycatches.CatchLengthRange
import com.yujian.ai.ui.mycatches.CatchTimeRange
import com.yujian.ai.ui.mycatches.CatchWeightRange
import com.yujian.ai.ui.mycatches.MyCatchesFilterState
import com.yujian.ai.ui.mycatches.SpecialCatchMark
import com.yujian.ai.ui.mycatches.isValidCatchDate
import kotlin.math.max

enum class MeasureDimension(
    val title: String,
    val confirmLabel: String,
    val minLabel: String,
    val maxLabel: String,
    val unit: String,
    val defaultMax: Float,
    val step: Float,
) {
    LENGTH(
        title = "自定义长度",
        confirmLabel = "确定长度",
        minLabel = "最短",
        maxLabel = "最长",
        unit = "cm",
        defaultMax = 100f,
        step = 1f,
    ),
    WEIGHT(
        title = "自定义重量",
        confirmLabel = "确定重量",
        minLabel = "最轻",
        maxLabel = "最重",
        unit = "kg",
        defaultMax = 5f,
        step = 0.1f,
    ),
}

enum class MeasureFieldFocus { MIN, MAX }

enum class DateFieldFocus { START, END }

sealed interface FilterEditorRoute {
    data object Overview : FilterEditorRoute
    data class Species(
        val localSelected: Set<String>,
        val searchQuery: String = "",
    ) : FilterEditorRoute

    data class Dates(
        val startDate: String?,
        val endDate: String?,
        val cursorYear: Int,
        val cursorMonth: Int,
        val focus: DateFieldFocus = DateFieldFocus.START,
    ) : FilterEditorRoute

    data class Measure(
        val dimension: MeasureDimension,
        val minText: String,
        val maxText: String,
        val focus: MeasureFieldFocus = MeasureFieldFocus.MAX,
        val sliderMaxBound: Float = dimension.defaultMax,
    ) : FilterEditorRoute
}

/**
 * Complete 3-tier filter session state.
 * - Main timeline reads ONLY `applied` (owned by `MyScreen`).
 * - Open sheet reads/edits `draft` (never mutates main timeline until explicit apply).
 * - Child editors read/edit `editor` (confirm writes back ONLY to `draft` and pops to Overview).
 */
data class FilterSessionState(
    val isOpen: Boolean = false,
    val draft: MyCatchesFilterState = MyCatchesFilterState(),
    val editor: FilterEditorRoute = FilterEditorRoute.Overview,
    val sizeTab: MeasureDimension = MeasureDimension.LENGTH,
    val quickPickOrder: List<String> = emptyList(),
)

data class ParsedMeasureRange(
    val min: Float?,
    val max: Float?,
    val error: String?,
) {
    val isValid: Boolean get() = error == null
}

/** Validates raw keypad/text input for custom length/weight editors. */
fun validateMeasureInput(minRaw: String, maxRaw: String): ParsedMeasureRange {
    val minParsed = parseSingleDecimal(minRaw)
    val maxParsed = parseSingleDecimal(maxRaw)
    if (minParsed.invalid) {
        return ParsedMeasureRange(null, null, "请输入有效最小值")
    }
    if (maxParsed.invalid) {
        return ParsedMeasureRange(null, null, "请输入有效最大值")
    }
    val minVal = minParsed.value
    val maxVal = maxParsed.value
    if (minVal != null && maxVal != null && minVal > maxVal) {
        return ParsedMeasureRange(null, null, "最小值不能大于最大值")
    }
    return ParsedMeasureRange(minVal, maxVal, error = null)
}

private data class SingleDecimalResult(val value: Float?, val invalid: Boolean)

private fun parseSingleDecimal(raw: String): SingleDecimalResult {
    val trimmed = raw.trim()
    if (trimmed.isEmpty()) return SingleDecimalResult(null, invalid = false)
    if (trimmed.endsWith('.') || trimmed == ".") return SingleDecimalResult(null, invalid = true)
    if (!trimmed.matches(Regex("^\\d+(\\.\\d{1,2})?$"))) {
        return SingleDecimalResult(null, invalid = true)
    }
    val parsed = trimmed.toFloatOrNull()
    if (parsed == null || !parsed.isFinite() || parsed < 0f) {
        return SingleDecimalResult(null, invalid = true)
    }
    return SingleDecimalResult(parsed, invalid = false)
}

/** Handles custom numeric keypad key press (`0..9`, `.`, `BACKSPACE`). */
fun applyKeypadKey(current: String, key: String, maxDecimals: Int = 2): String {
    return when (key) {
        "BACKSPACE" -> if (current.isNotEmpty()) current.dropLast(1) else ""
        "." -> {
            when {
                current.isEmpty() -> "0."
                current.contains('.') -> current // ignore duplicate decimal point
                else -> "$current."
            }
        }
        else -> {
            if (key.length != 1 || !key[0].isDigit()) return current
            val dotIdx = current.indexOf('.')
            if (dotIdx >= 0 && current.length - dotIdx - 1 >= maxDecimals) return current
            val next = if (current == "0") key else current + key
            if (next.length > 7) current else next
        }
    }
}

/** Computes initial slider upper bound without ever clamping valid large fish measurements. */
fun resolveInitialSliderMax(dimension: MeasureDimension, minVal: Float?, maxVal: Float?): Float {
    val largest = max(minVal ?: 0f, maxVal ?: 0f)
    if (largest <= dimension.defaultMax) return dimension.defaultMax
    return if (dimension == MeasureDimension.LENGTH) {
        (((largest / 20f).toInt() + 1) * 20f)
    } else {
        (((largest / 1f).toInt() + 1) * 1f)
    }
}

fun formatMeasureInputText(value: Float?): String =
    value?.takeIf { it.isFinite() && it >= 0f }?.let(::formatDecimalTrim).orEmpty()

/** Pure session transitions (zero Android dependencies). */
object FilterSessionReducer {

    fun openSheet(
        applied: MyCatchesFilterState,
        index: FilterIndex,
        initialFocus: FilterDimension? = null,
    ): FilterSessionState {
        val hasOnlyWeight = (applied.weightRange != CatchWeightRange.All ||
            applied.customWeightMinKg != null || applied.customWeightMaxKg != null) &&
            (applied.lengthRange == CatchLengthRange.All &&
                applied.customLengthMinCm == null && applied.customLengthMaxCm == null)
        val tab = when (initialFocus) {
            FilterDimension.WEIGHT -> MeasureDimension.WEIGHT
            FilterDimension.LENGTH -> MeasureDimension.LENGTH
            else -> if (hasOnlyWeight) MeasureDimension.WEIGHT else MeasureDimension.LENGTH
        }
        val order = index.quickPickSpecies(applied.speciesIds, maxItems = 3).map { it.key }
        return FilterSessionState(
            isOpen = true,
            draft = applied,
            editor = FilterEditorRoute.Overview,
            sizeTab = tab,
            quickPickOrder = order,
        )
    }

    fun closeSheet(state: FilterSessionState): FilterSessionState =
        state.copy(isOpen = false, editor = FilterEditorRoute.Overview)

    fun resetDraft(state: FilterSessionState): FilterSessionState =
        state.copy(draft = MyCatchesFilterState())

    fun toggleQuickSpecies(state: FilterSessionState, key: String): FilterSessionState {
        val next = if (key in state.draft.speciesIds) state.draft.speciesIds - key else state.draft.speciesIds + key
        return state.copy(draft = state.draft.copy(speciesIds = next))
    }

    fun clearSpeciesInDraft(state: FilterSessionState): FilterSessionState =
        state.copy(draft = state.draft.copy(speciesIds = emptySet()))

    fun selectTimePreset(state: FilterSessionState, range: CatchTimeRange): FilterSessionState =
        state.copy(
            draft = state.draft.copy(
                timeRange = range,
                customStartDate = null,
                customEndDate = null,
            ),
        )

    fun selectSizeTab(state: FilterSessionState, tab: MeasureDimension): FilterSessionState =
        state.copy(sizeTab = tab)

    fun selectLengthPreset(state: FilterSessionState, range: CatchLengthRange): FilterSessionState =
        state.copy(
            draft = state.draft.copy(
                lengthRange = range,
                customLengthMinCm = null,
                customLengthMaxCm = null,
            ),
        )

    fun selectWeightPreset(state: FilterSessionState, range: CatchWeightRange): FilterSessionState =
        state.copy(
            draft = state.draft.copy(
                weightRange = range,
                customWeightMinKg = null,
                customWeightMaxKg = null,
            ),
        )

    fun toggleMark(state: FilterSessionState, mark: SpecialCatchMark): FilterSessionState {
        val next = if (mark in state.draft.specialMarks) state.draft.specialMarks - mark else state.draft.specialMarks + mark
        return state.copy(draft = state.draft.copy(specialMarks = next))
    }

    fun clearMarksInDraft(state: FilterSessionState): FilterSessionState =
        state.copy(draft = state.draft.copy(specialMarks = emptySet()))

    fun openSpeciesEditor(state: FilterSessionState): FilterSessionState =
        state.copy(editor = FilterEditorRoute.Species(localSelected = state.draft.speciesIds))

    fun confirmSpeciesEditor(state: FilterSessionState, index: FilterIndex): FilterSessionState {
        val ed = state.editor as? FilterEditorRoute.Species ?: return state
        val nextDraft = state.draft.copy(speciesIds = ed.localSelected)
        val refreshedOrder = index.quickPickSpecies(nextDraft.speciesIds, maxItems = 3).map { it.key }
        return state.copy(
            draft = nextDraft,
            editor = FilterEditorRoute.Overview,
            quickPickOrder = refreshedOrder,
        )
    }

    fun openDateEditor(state: FilterSessionState, todayIso: String): FilterSessionState {
        val parts = (state.draft.customEndDate ?: state.draft.customStartDate ?: todayIso).split('-')
        val y = parts.getOrNull(0)?.toIntOrNull() ?: 2026
        val m = parts.getOrNull(1)?.toIntOrNull() ?: 12
        val start = state.draft.customStartDate
        val end = state.draft.customEndDate
        val focus = if (start != null && end == null) DateFieldFocus.END else DateFieldFocus.START
        return state.copy(
            editor = FilterEditorRoute.Dates(
                startDate = start,
                endDate = end,
                cursorYear = y,
                cursorMonth = m,
                focus = focus,
            ),
        )
    }

    fun tapDateInEditor(ed: FilterEditorRoute.Dates, isoDate: String, todayIso: String): FilterEditorRoute.Dates {
        if (!isValidCatchDate(isoDate) || isoDate > todayIso) return ed
        return when {
            ed.startDate == null && ed.endDate == null -> {
                ed.copy(startDate = isoDate, endDate = null, focus = DateFieldFocus.END)
            }
            ed.startDate != null && ed.endDate == null -> {
                if (isoDate < ed.startDate) {
                    ed.copy(startDate = isoDate, endDate = ed.startDate, focus = DateFieldFocus.START)
                } else {
                    ed.copy(startDate = ed.startDate, endDate = isoDate, focus = DateFieldFocus.END)
                }
            }
            ed.startDate != null && ed.endDate != null -> {
                if (ed.focus == DateFieldFocus.END && ed.endDate != ed.startDate) {
                    // Explicit edit of end date keeps endpoints ordered
                    if (isoDate < ed.startDate) {
                        ed.copy(startDate = isoDate, endDate = ed.startDate, focus = DateFieldFocus.START)
                    } else {
                        ed.copy(startDate = ed.startDate, endDate = isoDate, focus = DateFieldFocus.END)
                    }
                } else {
                    // Full range tapped again starts fresh from new start date
                    ed.copy(startDate = isoDate, endDate = null, focus = DateFieldFocus.END)
                }
            }
            else -> ed.copy(startDate = isoDate, endDate = null, focus = DateFieldFocus.END)
        }
    }

    fun confirmDateEditor(state: FilterSessionState): FilterSessionState {
        val ed = state.editor as? FilterEditorRoute.Dates ?: return state
        val nextDraft = when {
            ed.startDate == null && ed.endDate == null -> {
                state.draft.copy(timeRange = CatchTimeRange.All, customStartDate = null, customEndDate = null)
            }
            ed.startDate != null && ed.endDate != null &&
                isValidCatchDate(ed.startDate) && isValidCatchDate(ed.endDate) &&
                ed.startDate <= ed.endDate -> {
                state.draft.copy(
                    timeRange = CatchTimeRange.Custom,
                    customStartDate = ed.startDate,
                    customEndDate = ed.endDate,
                )
            }
            else -> return state // single incomplete endpoint blocked
        }
        return state.copy(draft = nextDraft, editor = FilterEditorRoute.Overview)
    }

    fun openMeasureEditor(state: FilterSessionState, dimension: MeasureDimension): FilterSessionState {
        val (minV, maxV) = if (dimension == MeasureDimension.LENGTH) {
            state.draft.customLengthMinCm to state.draft.customLengthMaxCm
        } else {
            state.draft.customWeightMinKg to state.draft.customWeightMaxKg
        }
        val focus = if (maxV != null || minV == null) MeasureFieldFocus.MAX else MeasureFieldFocus.MIN
        return state.copy(
            sizeTab = dimension,
            editor = FilterEditorRoute.Measure(
                dimension = dimension,
                minText = formatMeasureInputText(minV),
                maxText = formatMeasureInputText(maxV),
                focus = focus,
                sliderMaxBound = resolveInitialSliderMax(dimension, minV, maxV),
            ),
        )
    }

    fun confirmMeasureEditor(state: FilterSessionState): FilterSessionState {
        val ed = state.editor as? FilterEditorRoute.Measure ?: return state
        val parsed = validateMeasureInput(ed.minText, ed.maxText)
        if (!parsed.isValid) return state
        val hasBounds = parsed.min != null || parsed.max != null
        val nextDraft = if (ed.dimension == MeasureDimension.LENGTH) {
            if (hasBounds) {
                state.draft.copy(
                    lengthRange = CatchLengthRange.All,
                    customLengthMinCm = parsed.min,
                    customLengthMaxCm = parsed.max,
                )
            } else {
                state.draft.copy(
                    lengthRange = CatchLengthRange.All,
                    customLengthMinCm = null,
                    customLengthMaxCm = null,
                )
            }
        } else {
            if (hasBounds) {
                state.draft.copy(
                    weightRange = CatchWeightRange.All,
                    customWeightMinKg = parsed.min,
                    customWeightMaxKg = parsed.max,
                )
            } else {
                state.draft.copy(
                    weightRange = CatchWeightRange.All,
                    customWeightMinKg = null,
                    customWeightMaxKg = null,
                )
            }
        }
        return state.copy(draft = nextDraft, editor = FilterEditorRoute.Overview)
    }

    fun navigateBack(state: FilterSessionState): FilterSessionState =
        if (state.editor is FilterEditorRoute.Overview) {
            closeSheet(state)
        } else {
            state.copy(editor = FilterEditorRoute.Overview)
        }
}
