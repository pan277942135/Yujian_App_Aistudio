package com.yujian.ai.ui.components

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * F02 (R3): EXIF orientation coordinate rule.
 *
 * These cases are pure JVM (no Bitmap, no device) and pin the source coordinate system the
 * planner / sampled decoder / executor agree on: 90°/270° (and the transpose mirrors) swap the
 * encoded axes; 180° does not; sampling targets must be expressed in encoded space.
 */
class ExifOrientationMathTest {

    // EXIF TAG_ORIENTATION constants (androidx.exifinterface), literal so the test has no Android jar.
    private val normal = 1
    private val flipHorizontal = 2
    private val rotate180 = 3
    private val flipVertical = 4
    private val transpose = 5
    private val rotate90 = 6
    private val transverse = 7
    private val rotate270 = 8

    @Test fun onlyQuarterTurnsSwapAxes() {
        listOf(transpose, rotate90, transverse, rotate270).forEach {
            assertTrue("orientation $it must swap axes", ExifOrientationMath.swapsAxes(it))
        }
        listOf(normal, flipHorizontal, rotate180, flipVertical).forEach {
            assertFalse("orientation $it must not swap axes", ExifOrientationMath.swapsAxes(it))
        }
    }

    @Test fun orientedDimensionsForLandscapeEncodedPhoto() {
        // Encoded landscape 4000x3000 held with ROTATE_90 -> displayed portrait 3000x4000.
        assertEquals(3000, ExifOrientationMath.orientedWidth(4000, 3000, rotate90))
        assertEquals(4000, ExifOrientationMath.orientedHeight(4000, 3000, rotate90))

        // ROTATE_270 swaps the same way.
        assertEquals(3000, ExifOrientationMath.orientedWidth(4000, 3000, rotate270))
        assertEquals(4000, ExifOrientationMath.orientedHeight(4000, 3000, rotate270))

        // 180 keeps width/height (only the pixels turn upside down).
        assertEquals(4000, ExifOrientationMath.orientedWidth(4000, 3000, rotate180))
        assertEquals(3000, ExifOrientationMath.orientedHeight(4000, 3000, rotate180))

        // Mirror-only orientations do not swap either.
        assertEquals(4000, ExifOrientationMath.orientedWidth(4000, 3000, flipHorizontal))
        assertEquals(3000, ExifOrientationMath.orientedHeight(4000, 3000, flipVertical))

        // Transpose/transverse are quarter-turn + mirror and swap.
        assertEquals(3000, ExifOrientationMath.orientedWidth(4000, 3000, transpose))
        assertEquals(4000, ExifOrientationMath.orientedHeight(4000, 3000, transverse))
    }

    @Test fun rotationDegreesAreReportedForQuarterAndHalfTurns() {
        assertEquals(90, ExifOrientationMath.rotationDegrees(rotate90))
        assertEquals(180, ExifOrientationMath.rotationDegrees(rotate180))
        assertEquals(270, ExifOrientationMath.rotationDegrees(rotate270))
        assertEquals(90, ExifOrientationMath.rotationDegrees(transpose))
        assertEquals(270, ExifOrientationMath.rotationDegrees(transverse))
        assertEquals(0, ExifOrientationMath.rotationDegrees(normal))
        assertEquals(0, ExifOrientationMath.rotationDegrees(flipHorizontal))
    }

    @Test fun sampleTargetsSwapBackToEncodedSpaceForPortraitRequest() {
        // Card media slot is portrait 900x1200; a 90°-held landscape file must sample against
        // encoded width=1200 / height=900, otherwise inSampleSize halves the wrong axis.
        val (rawW, rawH) = ExifOrientationMath.rawSampleTargets(900, 1200, rotate90)
        assertEquals(1200, rawW)
        assertEquals(900, rawH)

        val (w180, h180) = ExifOrientationMath.rawSampleTargets(900, 1200, rotate180)
        assertEquals(900, w180)
        assertEquals(1200, h180)
    }

    @Test fun degenerateDisplayTargetsAreClampedToOne() {
        val (w, h) = ExifOrientationMath.rawSampleTargets(0, -5, rotate90)
        assertEquals(1, w)
        assertEquals(1, h)
    }
}
