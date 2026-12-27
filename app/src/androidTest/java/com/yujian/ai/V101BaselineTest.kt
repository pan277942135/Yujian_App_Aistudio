package com.yujian.ai

import android.content.pm.ApplicationInfo
import androidx.test.platform.app.InstrumentationRegistry
import org.junit.Assert.assertEquals
import org.junit.Assume.assumeTrue
import org.junit.Test

/** Existing Debug selector only. Never seeds an inference result or modifies a catch. */
class V101BaselineTest {
    @Test fun selectReference() {
        val request = InstrumentationRegistry.getArguments().getString("v101_reference")
        assumeTrue(request in setOf("r262_valley:C:right:7800", "r262_valley:C:right:6200", "shallows", "deep"))
        val app = InstrumentationRegistry.getInstrumentation().targetContext
        check(app.applicationInfo.flags and ApplicationInfo.FLAG_DEBUGGABLE != 0)
        check(app.packageName == "com.yujian.ai.uiv2")
        val file = checkNotNull(app.getExternalFilesDir(null)).resolve("v3_force_scene")
        file.writeText(checkNotNull(request))
        assertEquals(request, file.readText())
    }
}
