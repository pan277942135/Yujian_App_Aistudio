package com.yujian.ai.ui.waterlight.renderer

import com.example.graphics.gl.isSoftwareGlRenderer

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class SoftwareGlRendererDetectionTest {

    @Test
    fun detectsSoftwareAndEmulatorRenderers() {
        assertTrue(isSoftwareGlRenderer("Android Emulator OpenGL ES Translator (SwiftShader Device)"))
        assertTrue(isSoftwareGlRenderer("Google SwiftShader"))
        assertTrue(isSoftwareGlRenderer("llvmpipe (LLVM 15.0.7, 256 bits)"))
        assertTrue(isSoftwareGlRenderer("ANGLE (Google, Vulkan 1.3.0 (SwiftShader Device (Subzero)), SwiftShader driver)"))
        assertTrue(isSoftwareGlRenderer("Mesa lavapipe"))
        assertTrue(isSoftwareGlRenderer("Software Renderer"))
    }

    @Test
    fun doesNotFlagHardwareMobileGpus() {
        assertFalse(isSoftwareGlRenderer(null))
        assertFalse(isSoftwareGlRenderer(""))
        assertFalse(isSoftwareGlRenderer("Adreno (TM) 740"))
        assertFalse(isSoftwareGlRenderer("Mali-G715-Immortalis MC11"))
        assertFalse(isSoftwareGlRenderer("PowerVR Rogue GE8320"))
        assertFalse(isSoftwareGlRenderer("Apple GPU"))
    }
}
