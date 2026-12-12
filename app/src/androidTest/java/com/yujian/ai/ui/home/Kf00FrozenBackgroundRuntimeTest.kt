package com.yujian.ai.ui.home

import android.graphics.BitmapFactory
import androidx.test.platform.app.InstrumentationRegistry
import com.yujian.ai.R
import java.security.MessageDigest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Test

/** Verifies that the production APK contains the frozen, unmodified background variants. */
class Kf00FrozenBackgroundRuntimeTest {
    @Test
    fun packagedBackgroundVariantsMatchTheFrozenSourceBytesAndDimensions() {
        val context = InstrumentationRegistry.getInstrumentation().targetContext
        val variants = listOf(
            Triple(R.drawable.kf00_kf01_global_water_background_v2_1_9x16,
                "152d93ffa83f1c46d0ce97d87f9b86c3cb3be22f988d5ddf0a7ed589dc806c69", 1080 to 1920),
            Triple(R.drawable.kf00_kf01_global_water_background_v2_1_9x18,
                "c48a69a30621a814ca65c8a5b01e91eebd960a9898a894b01341a0d9c03ee455", 1080 to 2160),
            Triple(R.drawable.kf00_kf01_global_water_background_v2_1_9x19_5,
                "af751e594e1a6ec9e0cbb884665c968e02f6eeb4254896a14c9916cf086fe94e", 1080 to 2340),
            Triple(R.drawable.kf00_kf01_global_water_background_v2_1_9x20,
                "d249ba5be781394e357446191b5ff96fe9b22200d86cd26d9904ef6eaa0cd6cb", 1080 to 2400),
            Triple(R.drawable.kf00_kf01_global_water_background_v2_1_9x21,
                "26c5ad7dc1aa77ea83807c2ce296a822ffde2eb29ed3174129f1280566e91646", 1080 to 2520),
        )

        variants.forEach { (resource, expectedHash, expectedSize) ->
            val bytes = context.resources.openRawResource(resource).use { it.readBytes() }
            val hash = MessageDigest.getInstance("SHA-256").digest(bytes)
                .joinToString("") { "%02x".format(it) }
            assertEquals("frozen background source bytes", expectedHash, hash)
            val bitmap = BitmapFactory.decodeByteArray(bytes, 0, bytes.size)
            assertNotNull("Android cannot decode background resource $resource", bitmap)
            requireNotNull(bitmap)
            assertEquals(expectedSize.first, bitmap.width)
            assertEquals(expectedSize.second, bitmap.height)
            bitmap.recycle()
        }
    }
}
