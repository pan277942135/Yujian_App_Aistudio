package com.yujian.ai.ui.recognition.v3

import com.yujian.ai.ai.FishDetection
import com.yujian.ai.ai.RecognitionAttemptDeadline
import kotlin.math.max
import kotlin.math.min

/** Classification has already selected one primary. Only plausible, distinct overlapping fish
 * can veto extraction. Other detections never veto the reveal or the real local silhouette. */
internal object NaturalCapture {
    fun overlap(primary: FishDetection, boxes: List<FishDetection>,
                supports: ((com.yujian.ai.ai.NormalizedFishBox) -> Boolean)? = null): Boolean {
        val a = primary.box.normalized()
        return boxes.any { other ->
            if (other === primary || other.confidence < .35f) return@any false
            val b = other.box.normalized()
            val intersection = (min(a.x2,b.x2) - max(a.x1,b.x1)).coerceAtLeast(0f) *
                (min(a.y2,b.y2) - max(a.y1,b.y1)).coerceAtLeast(0f)
            val union = a.areaRatio + b.areaRatio - intersection
            // Duplicate proposals should normally already have been suppressed by NMS.
            when {
                !b.isValidNormalized() -> true
                a==b -> false
                supports==null -> intersection>0f && intersection < .85f*union
                // Similar proposals are duplicates only if their supported M0 pixels agree.
                intersection>=.85f*union -> supports(b) && !sameSupport(a,b,supports)
                else -> supports(b)
            }
        }
    }

    private fun sameSupport(a:com.yujian.ai.ai.NormalizedFishBox,b:com.yujian.ai.ai.NormalizedFishBox,
                            hit:(com.yujian.ai.ai.NormalizedFishBox)->Boolean):Boolean {
        val l=max(a.x1,b.x1)
        val r=min(a.x2,b.x2)
        val t=max(a.y1,b.y1)
        val d=min(a.y2,b.y2)
        return listOf(a,b).none { box ->
            box.x1<l && hit(box.copy(x2=l)) || box.x2>r && hit(box.copy(x1=r)) ||
                box.y1<t && hit(box.copy(y2=t)) || box.y2>d && hit(box.copy(y1=d))
        }
    }

    internal data class Ownership(val blocked:Boolean,val detail:String,val bound:Boolean=true)

    fun ownership(primary:FishDetection, boxes:List<FishDetection>, bytes:ByteArray,
                  w:Int,h:Int):Ownership {
        val main=primary.box.normalized()
        if (!main.isValidNormalized() || w<2 || h<2 || w.toLong()*h!=bytes.size.toLong())
            return Ownership(true,"UNKNOWN_OWNER",false)
        var total=0
        var inside=0
        var sumX=0L
        var sumY=0L
        for (i in bytes.indices) if (bytes[i].toInt()!=0) {
            total++
            sumX+=i%w
            sumY+=i/w
            if ((i%w+.5f)/w in main.x1..main.x2 && (i/w+.5f)/h in main.y1..main.y2) inside++
        }
        val detail="primaryPixels=$inside/$total detectionFraction=${inside/(main.areaRatio*w*h)}"
        if (total==0 || inside*2L<=total) return Ownership(true,"UNSUPPORTED $detail",false)
        // Project the actual component, including fins extending past the proposal.
        // The selected detection must own both its mass and centre of gravity.
        val centerX=(sumX.toDouble()/total+.5)/w
        val centerY=(sumY.toDouble()/total+.5)/h
        if (centerX<main.x1 || centerX>main.x2 || centerY<main.y1 || centerY>main.y2)
            return Ownership(true,"OUTSIDE_PRIMARY $detail",false)
        fun hit(box:com.yujian.ai.ai.NormalizedFishBox):Boolean {
            // Include any intersecting pixel footprint, even if its centre sits outside.
            val x0=(w*box.x1).toInt()
            val x1=kotlin.math.ceil(w*box.x2).toInt()
            val y0=(h*box.y1).toInt()
            val y1=kotlin.math.ceil(h*box.y2).toInt()
            for (y in y0 until y1) for (x in x0 until x1)
                if (bytes[y*w+x].toInt()!=0) return true
            return false
        }
        return Ownership(overlap(primary,boxes,::hit),detail)
    }

    internal data class Decision(val owner:Ownership,
        val integrity:com.yujian.ai.ui.recognition.realm.FishBodyIntegrity,val reason:String,val archiveAllowed:Boolean)

    /** Shared by the default presentation and controlled same-input replay.
     * The producer binding and canonical plane are inputs, never guessed from M0. */
    fun evaluate(a:FishScanRenderAssets,primary:FishDetection,boxes:List<FishDetection>,
                 producer:com.yujian.ai.ai.NormalizedFishBox?,bytes:ByteArray?):Decision {
        val owner=if (bytes==null || producer==null || !producer.isValidNormalized() ||
            producer!=primary.box.normalized()) Ownership(true,"PRIMARY_UNBOUND",false)
        else ownership(primary,boxes,bytes,a.contour.maskGridWidth,a.contour.maskGridHeight)
        val raw=com.yujian.ai.ui.recognition.realm.FishBodyIntegrityClassifier.classify(
            a.fishBounds,a.maskCoverage,a.aspect,a.edgeCut)
        val reason=when {
            !owner.bound -> "PRIMARY_UNBOUND"
            owner.blocked -> "OVERLAPPING_SUBJECTS"
            a.roi!=androidx.compose.ui.geometry.Rect(0f,0f,1f,1f) -> "ROI"
            else -> "PREPARING"
        }
        return Decision(owner,raw,reason,archiveReason(a,raw,owner.blocked)=="PREPARING")
    }

    // Historical B-face eligibility only. Animation never consults this result.
    fun archiveReason(a:FishScanRenderAssets, integrity:com.yujian.ai.ui.recognition.realm.FishBodyIntegrity,
                      blocked:Boolean):String {
        if (blocked) return "OVERLAPPING_SUBJECTS"
        if (!a.archiveReviewReady) return "ARCHIVE_REVIEW_UNAVAILABLE"
        if (a.roi!=androidx.compose.ui.geometry.Rect(0f,0f,1f,1f)) return "ROI"
        val status=integrity.status
        if (a.displayCut || status==com.yujian.ai.ui.recognition.realm.FishBodyIntegrityStatus.UNUSABLE)
            return "BODY_$status"
        if (status==com.yujian.ai.ui.recognition.realm.FishBodyIntegrityStatus.FULL) return "PREPARING"
        val b=a.fishBounds
        val touches=b.left<=.012f || b.top<=.012f || b.right>=.988f || b.bottom>=.988f
        if (touches && !a.separated || a.maskCoverage<.26f && !a.axialSupport ||
            a.edgeCut && !a.axialSupport) return "BODY_$status"
        return "PREPARING"
    }

    fun transferRemaining(armed:Long,now:Long) = (1500L-(now-armed)).coerceIn(0L,1500L)

    fun onTime(deadline: RecognitionAttemptDeadline?, at: Long) =
        at >= 0 && (deadline == null || !deadline.isExpired(at))
}
