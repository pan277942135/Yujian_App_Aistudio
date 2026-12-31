package com.yujian.ai.ui.recognition.v3

import android.graphics.Bitmap
import androidx.compose.ui.geometry.Offset
import java.io.ByteArrayInputStream
import java.io.ByteArrayOutputStream
import java.io.DataInputStream
import java.io.DataOutputStream
import java.security.MessageDigest
import java.util.BitSet
import kotlin.math.abs

/** Versioned part of the authenticated-by-digest archive payload, never a sidecar prerequisite.
 * Coordinates refer to the EXIF-upright, native cutout. A support axis has no head sign. */
internal class RealmBase(
    val line: Offset, val head: Offset?, val turn: Float?, val reason: String,
    private val excluded: BitSet, private val pixels: ByteArray,
) {
    var visibleSpan=1f
        private set

    private fun measure(image:Bitmap):RealmBase {
        val axis=head ?: line
        val grid=FishWorkGrid.choose(image.width,image.height,0f,true) ?: return this
        val pixels=grid.sample(image)
        var lo=Float.POSITIVE_INFINITY
        var hi=-lo
        for(i in pixels.indices) if(pixels[i] ushr 24>=130) {
            val x=grid.sourceX(i%grid.width)*axis.x+grid.sourceY(i/grid.width)*axis.y
            lo=minOf(x,lo)
            hi=maxOf(x,hi)
        }
        if(hi>lo) visibleSpan=(hi-lo)/maxOf(image.width,image.height)
        return this
    }

    init {
        require(line.unitLength() && (head == null || head.unitLength()))
        require(turn == null || head != null && turn.isFinite())
        require(pixels.size == 32 && reason.length in 1..256)
    }

    fun validate(bitmap: Bitmap, spec: RealmSpec, original: Boolean = true) {
        require(!bitmap.isRecycled && bitmap.width.toFloat() == spec.cut.width &&
            bitmap.height.toFloat() == spec.cut.height && bitmap.hasAlpha())
        val now = inspect(bitmap, excluded)
        if (original) {
            require(MessageDigest.isEqual(pixels, now)) { "BASE_PIXELS" }
            measure(bitmap)
        }
    }

    fun layer(image: Bitmap, spec: RealmSpec, enhanced: Boolean): UnderwaterFinish {
        val work = UnderwaterFinish.from(image, spec, complete = enhanced)
        val direction = SwimEvidence.Decision(head, reason, "sealed")
        return UnderwaterFinish(image,work.shadow,null,enhanced,null,direction,turn,
            work.workImage,VisibleSupport(true,"SEALED",line,null),true,enhanced)
    }

    fun encode(): ByteArray {
        val data = ByteArrayOutputStream()
        DataOutputStream(data).use { out ->
            out.writeInt(1)
            out.writeFloat(line.x)
            out.writeFloat(line.y)
            out.writeUTF(reason)
            out.writeBoolean(head != null)
            head?.let { out.writeFloat(it.x); out.writeFloat(it.y) }
            out.writeBoolean(turn != null)
            turn?.let(out::writeFloat)
            out.write(pixels)
            out.write(excluded.toByteArray())
        }
        return data.toByteArray()
    }

    companion object {
        private fun Offset.unitLength() = x.isFinite() && y.isFinite() && abs(getDistance() - 1f) < .01f

        fun decode(data: ByteArray): RealmBase {
            require(data.size in 1..MAX_PROOF)
            return DataInputStream(ByteArrayInputStream(data)).use { input ->
                require(input.readInt() == 1)
                fun vector() = Offset(input.readFloat(), input.readFloat())
                val line = vector()
                val reason = input.readUTF()
                val head = if (input.readBoolean()) vector() else null
                val turn = if (input.readBoolean()) input.readFloat() else null
                val digest = ByteArray(32).also(input::readFully)
                RealmBase(line, head, turn, reason, BitSet.valueOf(input.readBytes()), digest)
            }
        }
        const val MAX_PROOF = 1_004_096

        fun seal(input: MotionInput, spec: RealmSpec): RealmBase {
            require(input.support.independent && input.matches(spec.owner,input.raw,spec.maskSha))
            val image = input.isolated
            require(spec.cardHash.isNotEmpty() && image.width.toFloat() == spec.cut.width &&
                image.height.toFloat() == spec.cut.height && image.hasAlpha())
            val mask = input.fence()
            // Keep v1 pixels and fence validation. The versioned presentation vote is
            // covered by the same archive digest, but never changes rawDirection.
            val pose=input.pose
            return RealmBase(input.support.axis,pose.head,pose.turn,
                pose.reason,mask,inspect(image,mask)).measure(image)
        }

        private fun inspect(image: Bitmap, excluded: BitSet): ByteArray =
            inspectRows(image.width, image.height, excluded) { y, row ->
                image.getPixels(row,0,row.size,0,y,row.size,1)
            }

        // Count native 8-connected components without allocating a second full bitmap.
        internal fun inspectRows(width: Int, height: Int, excluded: BitSet,
                                 read: (Int, IntArray) -> Unit): ByteArray {
            require(width in 2..16384 && height in 2..16384 && width.toLong()*height <= FishWorkGrid.MAX_SOURCE)
            require(excluded.length() <= width*height)
            val rows = SupportRows(width)
            val row = IntArray(width)
            val bytes = java.nio.ByteBuffer.allocate(width*4)
            val colors = bytes.asIntBuffer()
            val digest = MessageDigest.getInstance("SHA-256")
            var foreground = 0
            for (y in 0 until height) {
                read(y,row)
                var i = excluded.nextSetBit(y*width)
                while (i >= 0 && i < (y+1)*width) {
                    require(row[i-y*width] == 0) { "EXCLUDED_PIXEL" }
                    i = excluded.nextSetBit(i+1)
                }
                for (color in row) {
                    require(color == 0 || color ushr 24 != 0) { "HIDDEN_RGB" }
                    if (color < 0) foreground++
                }
                rows.add(row)
                colors.clear()
                colors.put(row)
                digest.update(bytes.array())
            }
            require(foreground >= 4 && rows.components == 1) { "NATIVE_SUPPORT_${rows.components}" }
            return digest.digest()
        }
    }
}
