package com.yujian.ai.ui.recognition.result

import com.yujian.ai.catches.CatchSaveMetadataParser
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Test

/** Result-only contract. UI editing may temporarily contain an incomplete decimal. */
class ResultMetricParityTest {
    private fun validate(length: Boolean, text: String) =
        if (length) RecognitionResultInputValidation.length(text)
        else RecognitionResultInputValidation.weight(text)

    private fun read(length: Boolean, text: String): Double? {
        val data = if (length) CatchSaveMetadataParser.parse(text, "", "", "")
                   else CatchSaveMetadataParser.parse("", text, "", "")
        return if (length) data.lengthCm else data.weightKg
    }

    @Test fun acceptedResultTextReachesParserWithSameValue() {
        val common = listOf("1", "16", "81", ".1", " 18 ", "1.6", "001.2", "999.9")
        for (length in listOf(true, false)) {
            for (s in listOf("", "  ")) {
                assertNull(validate(length, s))
                assertNull(read(length, s))
            }
            val more = if (length) listOf("0.1", "18.5")
                       else listOf(".01", "0.01", "1.60", "999.99", "2")
            for (s in common + more) {
                assertNull("fieldLength=$length text=$s", validate(length, s))
                assertEquals(s.trim().toDouble(), requireNotNull(read(length, s)), 0.0)
            }
        }
    }

    @Test fun incompleteOrInvalidNeverPassResultSubmission() {
        val common = listOf(".", "1.", "16.", " 16. ", "0", "0.0", "-1", "+1", "1e2",
            "1,6", "1..2", "1.2.3", "1.234", "1000", "NaN", "Infinity", "1 6")
        for (length in listOf(true, false)) {
            val more = if (length) listOf("0.09", "1.25", "18.50")
                       else listOf("0.001", "999.999", "1.600")
            for (s in common + more) {
                assertNotNull("fieldLength=$length text=$s", validate(length, s))
            }
        }
    }

    @Test fun otherCoreCallersRetainBroaderHistoricalGrammar() {
        val result = CatchSaveMetadataParser.parse("36.125", "1,287", "", "")
        assertEquals(36.125, requireNotNull(result.lengthCm), 0.0)
        assertEquals(1.287, requireNotNull(result.weightKg), 0.0)
        assertEquals(1000.0, requireNotNull(read(true, "1000.000")), 0.0)
    }

    @Test fun errorIdentityAndReasonFollowTheFirstInvalidField() {
        val check = RecognitionResultInputValidation::firstIssue
        assertEquals(MetricIssue(ResultMetric.LENGTH, MetricProblem.INCOMPLETE), check("18.", "16."))
        assertEquals(MetricIssue(ResultMetric.WEIGHT, MetricProblem.INCOMPLETE), check("18.5", "16."))
        assertEquals(MetricIssue(ResultMetric.WEIGHT, MetricProblem.PRECISION), check("", "1.600"))
        assertEquals(MetricIssue(ResultMetric.LENGTH, MetricProblem.RANGE), check("1000", "1"))
        for (raw in listOf("１", "1e2", "+1", "1,2", "1..6")) {
            assertEquals(MetricIssue(ResultMetric.LENGTH, MetricProblem.FORMAT), check(raw, ""))
        }
        assertNull(check("18.5", "1.60"))
    }
}
