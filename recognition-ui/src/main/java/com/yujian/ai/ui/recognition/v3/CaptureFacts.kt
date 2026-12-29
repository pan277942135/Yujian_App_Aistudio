package com.yujian.ai.ui.recognition.v3

import com.yujian.ai.ai.FishDetectionQualityGate
import com.yujian.ai.ai.subject.FishMaskQualityGate
import com.yujian.ai.ai.subject.FishSubjectResult

/** Explain the producer's decision using only values it actually returned.
 * No probabilities are reconstructed and nothing in this report admits an image. */
internal object CaptureFacts {
    fun quality(result:FishSubjectResult?,width:Int,height:Int):String {
        val e=result?.productionEvidence ?: return "NOT_AVAILABLE"
        val gate=FishMaskQualityGate
        val failed=mutableListOf<String>()
        val unknown=mutableListOf<String>()
        val bounds=e.detectorBbox
        if (!e.detectorConfidence.isFinite()) unknown+="CONFIDENCE"
        else if (e.detectorConfidence<gate.MIN_DETECTOR_CONFIDENCE) failed+="CONFIDENCE"
        if (!bounds.isValidNormalized() || width<=0 || height<=0) unknown+="DETECTION_SIZE"
        else {
            val px=FishDetectionQualityGate.cropBoxPixels(bounds,width,height)
            if (px[2]-px[0]<gate.MIN_DETECTION_WIDTH_PX) failed+="WIDTH"
            if (px[3]-px[1]<gate.MIN_DETECTION_HEIGHT_PX) failed+="HEIGHT"
        }
        if (result.expectedMaskSize<=0) unknown+="FOREGROUND"
        else if (result.maskSize<gate.MIN_MASK_PIXELS) failed+="PIXELS"
        if (!e.maskCoverage.isFinite()) unknown+="COVERAGE"
        else if (e.maskCoverage !in gate.MIN_COVERAGE..gate.MAX_COVERAGE) failed+="COVERAGE"
        if (!e.maskMajorSpan.isFinite()) unknown+="MAJOR_SPAN"
        else if (e.maskMajorSpan<gate.MIN_MAJOR_SPAN) failed+="MAJOR_SPAN"
        if (result.contourRawPointCount<=0) unknown+="CONTOUR"
        else if (result.contourRawPointCount<gate.MIN_CLOSED_CONTOUR_POINTS) failed+="CONTOUR_POINTS"
        return "producer=${result.errorCode ?: result.status} failed=$failed unavailable=$unknown"
    }
}
