package com.yujian.ai.ui.recognition.v3

import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.unit.IntSize
import com.yujian.ai.ui.recognition.realm.RealmPairs
import org.junit.Assert.*
import org.junit.Test

class JointRealmTest {
    @Test fun matteIsMonotoneAndHasTransparentEndpoint() {
        assertEquals(1f, PageMatte.retention(-1f), 0f)
        assertEquals(0f, PageMatte.retention(1f), .000001f)
        for (i in 0 until 120) assertTrue(PageMatte.retention(i/120f) >= PageMatte.retention((i+1)/120f))
        assertEquals(.585f, PageMatte.retention(.5f), .00001f)
    }

    @Test fun rolesAreBoundAndCoverWithoutStretching() {
        val pairs = RealmPairs.scenes
        assertEquals(5, pairs.map { it.first.key }.distinct().size)
        assertEquals(10, pairs.flatMap { listOf(it.first.sha256,it.second.sha256) }.distinct().size)
        for ((a,b) in pairs) {
            assertEquals(b, RealmPairs.back(a))
            assertNull(RealmPairs.back(a.copy(version=2)))
            for (scene in listOf(a,b)) for ((w,h) in listOf(720f to 1592f, 720f to 670f, 1592f to 720f)) {
                val crop = RealmPairs.crop(scene, scene.width, scene.height, w, h)
                assertEquals(w/h,crop.width/crop.height,.00001f)
                assertTrue(crop.left >= 0 && crop.top >= 0)
                assertTrue(crop.right <= scene.width+.001 && crop.bottom <= scene.height+.001)
                assertEquals((scene.width-crop.width)*scene.anchorX,crop.left,.001f)
            }
        }
    }

    @Test fun fringeNeedsBothInteriorAndExteriorEvidence() {
        val skin = 0xffcc7755.toInt()
        val scale = 0xff448872.toInt()
        assertEquals(2,BodyRepair.contaminatedDepth({ if(it < 2) skin else scale },4))
        assertEquals(0,BodyRepair.contaminatedDepth({ skin },4))
        assertEquals(0,BodyRepair.contaminatedDepth({ if(it == 0) skin else scale },4))
    }

    @Test fun exposureChangeAloneDoesNotCreateAnOccluder() {
        val ramp = IntArray(15) { n -> (n * 5 + 50) * 0x010101 }
        assertEquals(0, BodyRepair.contaminatedDepth({ ramp[it+4] }, 6))
        val outer = 0xffcc977d.toInt()
        val inner = 0xffb19551.toInt()
        assertEquals(4, BodyRepair.contaminatedDepth({ if (it < 4) outer else inner },6))
    }

    @Test fun alignedProfilesNeedAgreementAcrossTheOcclusion() {
        val outside = 0xffdd8165.toInt()
        val inside = 0xffb49549.toInt()
        assertEquals(3, BodyRepair.fringeSupport({ _, k -> if (k < 3) outside else inside }, 6))
        assertEquals(0, BodyRepair.fringeSupport({ u, k -> if (u == 0 && k < 3) outside else inside }, 6))
        assertEquals(0, BodyRepair.fringeSupport({ _, k -> if (k < 3) 0xff666666.toInt() else 0xff222222.toInt() }, 6))
        assertEquals(0, BodyRepair.fringeSupport({ _, _ -> outside }, 6))
        assertEquals(0, BodyRepair.fringeSupport({ _, k -> if (k == 0) -1 else inside }, 6))
        assertEquals(0, BodyRepair.fringeSupport({ _, k -> if (k < 8) outside else inside }, 6))
    }

    @Test fun tappedPointDoesNotDriftDuringZoom() {
        val point = Offset(80f,90f)
        val size = IntSize(200,300)
        val shift = OriginalPhotoViewerMath.anchoredOffset(Offset.Zero,point,size,1f,2f)
        assertEquals(Offset(20f,60f),shift)
        assertEquals(Offset.Zero,OriginalPhotoViewerMath.anchoredOffset(shift,point,size,2f,1f))
    }
}
