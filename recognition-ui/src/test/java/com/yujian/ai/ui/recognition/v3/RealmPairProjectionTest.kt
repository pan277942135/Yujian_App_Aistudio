package com.yujian.ai.ui.recognition.v3

import androidx.compose.ui.geometry.Rect
import com.yujian.ai.ui.recognition.realm.RealmPairs
import org.junit.Assert.*
import org.junit.Test

class RealmPairProjectionTest {
    @Test fun allBackFacesKeepTheCompleteCutBelowNavigationAndMatchBothTurnEndpoints() {
        for ((a,b) in RealmPairs.scenes) for (vertical in listOf(true,false)) {
            val cut = if (vertical) Rect(260f,50f,460f,850f) else Rect(10f,400f,710f,630f)
            val spec = RealmSpec(ScanOwner("s","attempt","image","a".repeat(64),2L),
                "e".repeat(64),a.id,a.version,a.sha256,720f,1592f,Rect(0f,0f,720f,1592f),
                Rect(0f,0f,720f,1592f),720,1592,cut,cut,cut.center,1,"B",b.sha256)
            for (h in listOf(520f,671f,1592f)) {
                val target = spec.card(720f,h)
                val rendered = target.map(cut.inflate(17f))
                assertTrue(rendered.top >= minOf(.38f*h,.345f*720f)-.1f)
                assertTrue(rendered.bottom <= h*.925f+.1f)
                assertTrue(rendered.left>0f && rendered.right<720f)
                assertEquals(target,spec.flip(720f,h,620f,0f))
                assertEquals(spec.source(720f,h),spec.flip(720f,h,0f,0f))
            }
        }
    }
}
