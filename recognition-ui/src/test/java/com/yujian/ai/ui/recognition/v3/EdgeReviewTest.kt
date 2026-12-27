package com.yujian.ai.ui.recognition.v3

import com.yujian.ai.ui.recognition.realm.FishBodyIntegrityClassifier
import org.junit.Assert.*
import org.junit.Test

class EdgeReviewTest {
    @Test fun fourEdgesAndReflectionKeepRawVerdict() {
        for (case in 0..3) for (turn in 0..3) for (mirror in listOf(false,true)) {
            val px=IntArray(1000000)
            for (x in 588..999) for (y in 400..600) {
                val body=(x-787)*(x-787)*10000L+(y-500)*(y-500)*39601L<=396010000L
                if (!body && !(case==1 && x==987 && y==500 || case==2 && x>=987 && y==500 ||
                            case==3 && x>=965 && y in 460..540)) continue
                var a=if (mirror) 999-x else x
                var b=y
                repeat(turn) { val old=a; a=999-b; b=old }
                px[b*1000+a]=-1
            }
            val m=requireNotNull(MaskGuard.measure(px,1000,1000))
            val raw=FishBodyIntegrityClassifier.classify(m.bounds,m.coverage,1f,m.edgeCut)
            assertEquals(listOf("FULL","PARTIAL","PARTIAL","CLIPPED")[case],raw.status.name)
            assertEquals(case==1,EdgeReview.inspect(m,px).separated)
        }
    }
}
