package com.yujian.ai.ui.home.aquaglass

import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import com.yujian.ai.ui.recognition.v3.FishBox
import com.yujian.ai.ui.recognition.v3.ImmersiveWindow
import org.junit.Assert.*
import org.junit.Test

class DetailImmersive05Test {
    @Test fun sameInputs() {
        fun check(name:String,w:Int,h:Int,box:FishBox) {
            for (mode in listOf("o","noBox")) {
                val a = ImmersiveWindow.auto(w,h,box.takeIf { mode=="o" })
                assertTrue(a.valid())
                assertEquals(if (mode=="o") "L3" else "L4",a.level)
                println("""VECTOR05 {"sample":"$name","mode":"$mode","level":"${a.level}","p":${a.p},"s":${a.s},"x":${a.x},"y":${a.y},"cover":${a.cover}}""")
            }
        }
        check("grass",941,1672,FishBox(0.017126417596422094,0.4640268062173576,1.0,0.6622699135523277))
        check("mandarin",1440,1920,FishBox(0.1489114992229312,0.15282935222452096,0.6778631881763092,0.9167080208273298))
    }

    @Test fun clippedPortraitReversesWithoutStretch() {
        val a = PhotoEndpoint(Rect(54f,180f,320f,470f),Rect(54f,80f,324f,560f),20f,20f)
        val b = PhotoEndpoint(Rect(0f,0f,393f,520f),Rect(8f,-70f,386f,602f),0f,0f)
        val landmark = Offset(.6f,.7f)
        for (i in 0..100) {
            val t = i/100f
            val x = detailPose05(a,b,t,landmark)
            val y = detailPose05(b,a,1-t,landmark)
            assertEquals(x.image.height*9/16,x.image.width,.001f)
            assertEquals(x.image.left,y.image.left,.001f)
            assertEquals(x.image.bottom,y.image.bottom,.001f)
            assertTrue(x.image.overlaps(x.box))
        }
        assertEquals(a,detailPose05(a,b,0f,landmark))
        assertEquals(b,detailPose05(a,b,1f,landmark))
    }

    @Test fun foregroundWaitsForPhoto() {
        with(CatchDetailTransitionTimings) {
            assertEquals(0f,panelBlend(.39f))
            assertEquals(0f,metaReveal(.59f))
            assertEquals(1f,photoMove(.66f))
            assertEquals(1f,noteReveal(1f))
            assertEquals(1f,galleryReveal(1f))
        }
    }
}
