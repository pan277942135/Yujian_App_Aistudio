package com.yujian.ai.ui.recognition.v3

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class PhotoPullTest {
    @Test fun releaseUsesFinalDisplacementAndSignedVelocity() {
        assertFalse(OriginalPhotoViewerMath.dismissPull(36f, 1200f))
        assertFalse(OriginalPhotoViewerMath.dismissPull(120f, 870f))
        assertFalse(OriginalPhotoViewerMath.dismissPull(80f, -1200f))
        assertTrue(OriginalPhotoViewerMath.dismissPull(37f, 871f))
        assertTrue(OriginalPhotoViewerMath.dismissPull(121f, 0f))
    }
}
