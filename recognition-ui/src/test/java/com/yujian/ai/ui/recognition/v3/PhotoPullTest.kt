package com.yujian.ai.ui.recognition.v3

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class PhotoPullTest {
    @Test fun releaseUsesFinalDisplacementAndSignedVelocity() {
        assertFalse(OriginalPhotoViewerMath.dismissPull(36f, 1200f))
        assertFalse(OriginalPhotoViewerMath.dismissPull(110f, 1200f))
        assertFalse(OriginalPhotoViewerMath.dismissPull(92f, 800f))
        assertTrue(OriginalPhotoViewerMath.dismissPull(93f, 800f))
        assertTrue(OriginalPhotoViewerMath.dismissPull(111f, 1200f))
        assertTrue(pairedTap(255,33.9f,false))
        assertFalse(pairedTap(256,33f,false))
        assertFalse(pairedTap(255,34f,false))
        assertTrue(pairedTap(260,37f,true))
        assertFalse(pairedTap(260,38f,true))
    }
}
