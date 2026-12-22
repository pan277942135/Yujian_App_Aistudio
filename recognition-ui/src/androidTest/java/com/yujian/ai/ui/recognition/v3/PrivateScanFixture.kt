package com.yujian.ai.ui.recognition.v3

import android.graphics.Bitmap
import androidx.test.platform.app.InstrumentationRegistry
import com.yujian.ai.ai.subject.FishContourGeometry
import com.yujian.ai.ai.subject.FishSubjectContourGeometry
import com.yujian.ai.recognition.domain.CanonicalPhotoPixelsV1
import org.json.JSONObject
import org.junit.Assume.assumeTrue
import java.io.File
import java.nio.ByteBuffer
import java.security.MessageDigest

/**
 * Local AndroidTest input only. Never ships in the app. No previous account or attempt is restored.
 * The caller pins an independent private capture by its manifest digest, not by an image name.
 */
internal class PrivateScanFixture private constructor(
    val photo: Bitmap,
    val png: ByteArray,
    val binary: ByteArray,
    val contour: FishSubjectContourGeometry,
    val metadata: JSONObject,
) : AutoCloseable {
    override fun close() {
        binary.fill(0)
        png.fill(0)
        photo.recycle()
    }

    companion object {
        private fun sha(bytes: ByteArray): String =
            MessageDigest.getInstance("SHA-256").digest(bytes).joinToString("") { "%02x".format(it) }

        fun read(): PrivateScanFixture {
            val witness = InstrumentationRegistry.getArguments().getString("fixtureSHA").orEmpty()
            assumeTrue("Supply a private, measured segmentation with -e fixtureSHA", witness.isNotBlank())
            require(witness.matches(Regex("[0-9a-f]{64}")))
            val context = InstrumentationRegistry.getInstrumentation().targetContext
            val root = File(context.noBackupFilesDir, "scan-replay/$witness")
            val manifest = File(root, "fixture.json").readBytes()
            check(sha(manifest) == witness)
            val m = JSONObject(manifest.toString(Charsets.UTF_8))
            check(m.getString("status") == "READY" && m.getBoolean("closed"))
            val width = m.getInt("width")
            val height = m.getInt("height")
            check(width in 2..2048 && height in 2..2048)
            val gridW = m.getInt("gridW")
            val gridH = m.getInt("gridH")
            check(gridW > 1 && gridH > 1 && gridW.toLong() * gridH <= 16_777_216)
            val binary = File(root, "binary.bin").readBytes()
            check(binary.size == gridW * gridH && sha(binary) == m.getString("binarySHA"))
            val png = File(root, "mask.png").readBytes()
            check(sha(png) == m.getString("pngSHA"))
            val lcc = FishContourGeometry.getLargestConnectedComponent(binary, gridW, gridH)
            check(lcc.cleanMask.contentEquals(binary))
            val trace = FishContourGeometry.extractBoundaryTrace(lcc.cleanMask, gridW, gridH, lcc.startX, lcc.startY)
            lcc.cleanMask.fill(0)
            val contour = requireNotNull(FishContourGeometry.buildTrustedContourGeometry(
                gridW, gridH, trace, m.getString("binarySHA"),
            ))
            check(contour.rawPointCount == m.getInt("points"))
            check(contour.contourAlgorithmVersion == m.getString("algorithm"))
            check(contour.contourContentSha256 == m.getString("contourSHA"))
            val saved = m.getJSONArray("segmentsFloatBits")
            check(saved.length() == contour.segments.size)
            contour.segments.forEachIndexed { i, s ->
                val bits = saved.getJSONArray(i)
                listOf(s.startX, s.startY, s.endX, s.endY, s.control1X, s.control1Y,
                    s.control2X, s.control2Y).forEachIndexed { j, x -> check(x.toRawBits() == bits.getInt(j)) }
            }
            val px = IntArray(width * height)
            val raw = File(root, "upright.argb").readBytes()
            check(raw.size == px.size * 4)
            ByteBuffer.wrap(raw).asIntBuffer().get(px)
            raw.fill(0)
            val digest = CanonicalPhotoPixelsV1.sha256(width, height) { y, row ->
                px.copyInto(row, 0, y * width, (y + 1) * width)
            }
            check(digest == m.getString("pixelSHA"))
            val bitmap = Bitmap.createBitmap(px, width, height, Bitmap.Config.ARGB_8888)
            px.fill(0)
            return PrivateScanFixture(bitmap, png, binary, contour, m)
        }
    }
}
