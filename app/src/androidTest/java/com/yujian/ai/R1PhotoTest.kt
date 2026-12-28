package com.yujian.ai

import android.graphics.BitmapFactory
import android.os.SystemClock
import android.util.Log
import androidx.test.platform.app.InstrumentationRegistry
import com.yujian.ai.catches.CatchSaveDraft
import com.yujian.ai.catches.GuestCatchRepository
import java.io.File
import java.security.MessageDigest
import kotlinx.coroutines.runBlocking
import org.junit.Assume.assumeTrue
import org.junit.Test

/** Explicit isolated-device probe. The host interrupts the device only after ACK. */
class R1PhotoTest {
    @Test fun archive() {
        val args = InstrumentationRegistry.getArguments()
        val mode = args.getString("r1Photo")
        assumeTrue(mode in listOf("save", "verify", "conflict"))
        val count = requireNotNull(args.getString("count")).toInt()
        val inst = InstrumentationRegistry.getInstrumentation()
        val context = inst.targetContext
        val repo = GuestCatchRepository(context)
        val input = File(context.cacheDir, "r1-input.jpg")
        fun bytes(i: Int) = inst.context.assets.open(
            if (i % 2 == 0) "recognition_real_catch_fixture.jpg" else "detector_case_b_night_flash.jpg"
        ).use { it.readBytes() }
        fun draft(i: Int) = CatchSaveDraft("grass_carp", "草鱼", .91f, "test",
            clientRecordId = "r1-isolated-$i", capturedAt = "2026-10-15T08:00:00+08:00")
        runBlocking {
            if (mode == "save") {
                input.writeBytes(bytes(count))
                val start = SystemClock.elapsedRealtime()
                repo.saveCatch(input, draft(count))
                Log.i("R1PHOTO", "ACK $count start=$start end=${SystemClock.elapsedRealtime()}")
            }
            if (mode == "conflict") {
                input.writeBytes(bytes(count).apply { this[lastIndex-10] = (this[lastIndex-10]+1).toByte() })
                check(runCatching { repo.saveCatch(input, draft(count)) }.isFailure)
            }
            val records = GuestCatchRepository(context).listCatches()
            check(records.size == count)
            for (i in 1..count) {
                val item = records.single { it.clientRecordId == draft(i).clientRecordId }
                val file = File(item.imageUrl)
                val data = file.readBytes()
                check(data.contentEquals(bytes(i)))
                val hash = MessageDigest.getInstance("SHA-256").digest(data).joinToString("") { "%02x".format(it) }
                val bitmap = checkNotNull(BitmapFactory.decodeFile(file.path))
                Log.i("R1PHOTO", "READ $i ${item.id.take(14)} ${data.size} $hash ${bitmap.width}x${bitmap.height} ${item.capturedAt}")
                bitmap.recycle()
            }
        }
    }
}
