package com.yujian.ai.ui.recognition.v3

import android.util.Log
import com.yujian.ai.ai.subject.ImmutableMaskBytes
import androidx.compose.ui.geometry.Rect
import androidx.test.ext.junit.runners.AndroidJUnit4
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class TrustedScanReplayTest {
    private val whole = Rect(0f, 0f, 1f, 1f)

    @Test fun verifiedForegroundSurvivesPreparationAndCrop() {
        PrivateScanFixture.read().use { f ->
            val assets = checkNotNull(FishScanRenderAssetFactory.prepare(f.photo, f.png, f.contour, whole, ImmutableMaskBytes(f.binary))) {
                "A measured connected component with the exact producer contour was rejected"
            }
            val w = f.contour.maskGridWidth
            val h = f.contour.maskGridHeight
            var seen = 0
            val crop = assets.cutoutSrcPx
            f.binary.forEachIndexed { i, value ->
                if (value.toInt() != 0) {
                    val x = i % w
                    val y = i / w
                    check(x.toLong() * f.photo.width >= crop.left.toLong() * w)
                    check(y.toLong() * f.photo.height >= crop.top.toLong() * h)
                    check((x + 1L) * f.photo.width <= crop.right.toLong() * w)
                    check((y + 1L) * f.photo.height <= crop.bottom.toLong() * h)
                    seen++
                }
            }
            assertTrue(seen > 0)
            Log.i("ScanReplay", "REPLAY_FOREGROUND count=$seen crop=$crop coverage=${assets.maskCoverage}")
        }
    }

    @Test fun damagedAndMisalignedEncodingsFailClosed() {
        PrivateScanFixture.read().use { f ->
            fun reject(png: ByteArray?, roi: Rect = whole) =
                assertNull(FishScanRenderAssetFactory.prepare(f.photo, png, f.contour, roi, ImmutableMaskBytes(f.binary)))
            val altered = f.binary.copyOf().apply { this[indexOfFirst { it.toInt() != 0 }] = 0 }
            assertNull(FishScanRenderAssetFactory.prepare(f.photo, f.png, f.contour, whole, ImmutableMaskBytes(altered)))
            val wrongCurve = f.contour.copy(segments = f.contour.segments.mapIndexed { i, segment ->
                if (i != 1) segment else segment.copy(control1X = segment.control1X * .9f)
            })
            assertTrue(wrongCurve.isComplete())
            assertNull(FishScanRenderAssetFactory.prepare(f.photo, f.png, wrongCurve, whole, ImmutableMaskBytes(f.binary)))
            reject(null)
            reject(f.png.take(20).toByteArray())
            reject(f.png.copyOf().also { it[0] = 0 })
            reject(f.png.copyOf().also { it[19] = (it[19].toInt() xor 1).toByte() })
            reject(f.png, Rect(0f, 0f, .98f, 1f))
            assertNull(FishScanRenderAssetFactory.prepare(
                f.photo, f.png, f.contour.copy(contourClosed = false), whole, ImmutableMaskBytes(f.binary),
            ))
        }
    }
}
