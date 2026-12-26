package com.yujian.ai.ui.recorddate

import android.content.ContextWrapper
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.test.platform.app.InstrumentationRegistry
import com.yujian.ai.catches.RemoteCatch
import com.yujian.ai.ui.recognition.realm.FishRealmCropRect
import com.yujian.ai.ui.recognition.realm.FishRealmPersistence
import com.yujian.ai.ui.home.aquaglass.CatchVisualGeometryStore
import com.yujian.ai.ui.recorddate.journal.*
import com.yujian.ai.ui.recognition.v3.FishDrawReceiptCollector
import com.yujian.ai.ui.recognition.v3.FishScanBFaceComposer
import com.yujian.ai.ui.recognition.v3.FishVisualGeometrySnapshot
import com.yujian.ai.ui.recognition.v3.RealmMaster
import com.yujian.ai.ui.recognition.v3.RealmSpec
import com.yujian.ai.ui.recognition.v3.ScanOwner
import org.junit.Assert.*
import org.junit.Test
import java.io.ByteArrayOutputStream
import java.io.File
import java.util.UUID

class JournalArchiveTest {
    private fun shape() = Bitmap.createBitmap(144,92,Bitmap.Config.ARGB_8888).apply {
        val p = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = Color.DKGRAY }
        Canvas(this).apply {
            drawOval(11f,14f,128f,74f,p)
            drawLine(4f,4f,42f,36f,p)
        }
    }

    @Test fun alphaOutlinePreservesThinPixelsAndRejectsFlatPhoto() {
        val image = shape()
        val framed = requireNotNull(stickerBitmap(image,2f,144))
        var white = 0
        var dark = 0
        for (y in 0 until framed.height) for (x in 0 until framed.width) {
            val pixel = framed.getPixel(x,y)
            if (Color.alpha(pixel) > 180) {
                if (Color.red(pixel) > 240) white++ else dark++
            }
        }
        assertTrue(white > 100)
        assertTrue(dark > 5000)
        image.eraseColor(Color.BLACK)
        assertNull(stickerBitmap(image,2f,144))
    }

    @Test fun pendingStaysPendingAndOnlyMatchingBoundCutIsReadable() {
        val base = InstrumentationRegistry.getInstrumentation().targetContext
        val tmp = File(base.cacheDir,UUID.randomUUID().toString()).apply { mkdirs() }
        val context = object : ContextWrapper(base) {
            override fun getNoBackupFilesDir() = tmp
        }
        val owner = "guest:private"
        val photo = File(tmp,"photo.png")
        val png = ByteArrayOutputStream().apply { shape().compress(Bitmap.CompressFormat.PNG,100,this) }.toByteArray()
        photo.writeBytes(png)
        val row = RemoteCatch("only",photo.path,"sample","sample",1f,"","","",clientRecordId="client")
        val archive = RealmMaster.archive(context)
        val sha = java.security.MessageDigest.getInstance("SHA-256").digest(png).joinToString("") { "%02x".format(it) }
        val source = ScanOwner("session","attempt","original",sha,1)
        val rect = Rect(0f,0f,144f,92f)
        val spec = RealmSpec(source,sha,"test",1,sha,144f,92f,rect,rect,144,92,rect,rect,Offset(60f,50f),1)
        fun read(account: String = owner, r: RemoteCatch = row) = ArchiveReader.read(context,account,r,
            MediaKey("test",r.id,r.clientRecordId,r.imageUrl,256,true,false),2f)
        archive.prepare(owner,"client",source,spec,png)
        val staged = tmp.walk().single { it.name.startsWith("pending-") }
        val original = staged.readBytes()
        assertNull(read())
        assertArrayEquals(original,staged.readBytes())
        assertTrue(tmp.walk().none { it.name.startsWith("record-") })
        // The save path alone performs promotion.
        archive.resolve(owner,row.id,"client",photo.path)
        if (!RealmMaster.enabled) {
            assertNull(read())
            return
        }
        val bound = tmp.walk().single { it.name.startsWith("record-") }
        val bytes = bound.readBytes()
        assertNotNull(read())
        assertNull(read("guest:other"))
        assertNull(read(r=row.copy(clientRecordId="wrong")))
        assertArrayEquals(bytes,bound.readBytes())
        photo.appendText("changed")
        assertNull(runCatching { read() }.getOrNull())
        photo.writeBytes(png)
        bound.writeBytes(bytes.copyOf(48))
        assertNull(runCatching { read() }.getOrNull())
        assertEquals(48L,bound.length())
    }

    // Exercise the old store with an isolated synthetic contour and two synthetic
    // draw receipts. No cutout is ever written to the actual owner's directory.
    @Test fun legacyArchiveEligibility() {
        val base = InstrumentationRegistry.getInstrumentation().targetContext
        val tmp = File(base.cacheDir,UUID.randomUUID().toString()).apply { mkdirs() }
        val context = object : ContextWrapper(base) {
            override fun getApplicationContext() = this
            override fun getFilesDir() = tmp
            override fun getNoBackupFilesDir() = tmp
        }
        val png = ByteArrayOutputStream().apply { shape().compress(Bitmap.CompressFormat.PNG,100,this) }.toByteArray()
        val owner = "guest:archivetest"
        val photo = File(tmp,"image.png").apply { writeBytes(png) }
        val cutout = FishRealmPersistence.cutoutFile(context,"legacy").apply { writeBytes(png) }
        val sha = FishVisualGeometrySnapshot.sha256Hex(png)
        val buffer = java.nio.ByteBuffer.allocate(128).order(java.nio.ByteOrder.LITTLE_ENDIAN)
        val corners = listOf(.1f to .1f, .9f to .1f, .9f to .9f, .1f to .9f)
        corners.forEachIndexed { i, a ->
            val b = corners[(i+1)%4]
            for (p in listOf(a,a,b,b)) buffer.putFloat(p.first).putFloat(p.second)
        }
        val path = buffer.array()
        val hash = FishVisualGeometrySnapshot.sha256Hex(path)
        fun pass(i: Long) = FishDrawReceiptCollector.PassReceipt(i,i+1,i+2,i+3,i+4,5,1f,1f,1f,1f)
        val receipt = FishDrawReceiptCollector.TwoLoopReceipt("sample",pass(0),pass(5),12)
        val snapshot = FishVisualGeometrySnapshot(1,"attempt","sample",sha,144,92,1,
            0f,0f,1f,1f,path,4,hash,hash,true,.64f,.5f,.5f,false,receipt)
        val b = FishScanBFaceComposer.CompositionReceipt(photo.path,cutout.path,sha,true,
            "test",1,sha,FishRealmCropRect(0f,0f,144f,92f),144,92,144,92,0f,0f,144f,92f,"attempt")
        assertTrue(CatchVisualGeometryStore.commit(context,owner,"client","legacy",photo,snapshot,b,true))
        val row = RemoteCatch("legacy",photo.path,"test","test",1f,"","","",clientRecordId="client")
        fun read(user: String) = ArchiveReader.read(context,user,row,
            MediaKey("legacy",row.id,"client",row.imageUrl,256,true,false),2f)
        assertNull(read("guest:other"))
        if (RealmMaster.enabled) {
            assertNull(read(owner))
        } else {
            assertNotNull(read(owner))
            val moved = File(tmp, "substitute.png")
            check(cutout.renameTo(moved))
            try {
                android.system.Os.symlink(moved.path, cutout.path)
                assertNull(read(owner))
            } finally {
                if (cutout.exists()) check(cutout.delete())
                check(moved.renameTo(cutout))
            }
            assertNotNull(read(owner))
        }
        photo.appendText("new")
        assertNull(read(owner))
        assertArrayEquals(png,cutout.readBytes())
    }
}
