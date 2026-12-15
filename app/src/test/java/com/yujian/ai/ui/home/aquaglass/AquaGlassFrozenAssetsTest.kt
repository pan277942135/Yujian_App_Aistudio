package com.yujian.ai.ui.home.aquaglass

import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File
import java.security.MessageDigest

/**
 * Frozen resource admission test.
 *
 * Proves, on every CI run, that the 37 admitted runtime candidates in the repository are
 * byte-identical to the frozen pack that was validated with `PACK_INTEGRITY_PASS 239/239`, and that
 * the four AGSL programs still expose the uniforms the bindings contract requires.
 */
class AquaGlassFrozenAssetsTest {

    private val moduleDir = File("src/main")
    private val assetsDir = File(moduleDir, "assets/kf00/ag22")

    private fun sha256(file: File): String {
        val digest = MessageDigest.getInstance("SHA-256")
        file.inputStream().use { input ->
            val buffer = ByteArray(1 shl 16)
            while (true) {
                val read = input.read(buffer)
                if (read <= 0) break
                digest.update(buffer, 0, read)
            }
        }
        return digest.digest().joinToString("") { "%02x".format(it) }
    }

    @Test
    fun `manifest holds the 37 frozen runtime candidates`() {
        val manifest = JSONObject(File(assetsDir, "asset_manifest.json").readText())
        assertEquals(
            "f8d00ca8a894ca233db590308f20e7ecb5f77ccda6f7775ed9903d4eceed57fa",
            manifest.getString("source_pack_sha256"),
        )
        val assets = manifest.getJSONArray("assets")
        assertEquals(37, assets.length())
        var shaders = 0
        for (i in 0 until assets.length()) {
            val entry = assets.getJSONObject(i)
            val dest = File("..", entry.getString("dest"))
            assertTrue("missing ${entry.getString("dest")}", dest.exists())
            assertEquals(entry.getString("source_path"), entry.getString("sha256"), sha256(dest))
            if (entry.getString("kind") == "shader") shaders++
        }
        assertEquals(4, shaders)
    }

    @Test
    fun `agsl programs expose the frozen uniform names`() {
        val expectations = mapOf(
            AquaGlassAssets.SHADER_BACKGROUND to listOf(
                "uField", "uSun", "uFlow", "uNormals", "uViewportPx", "uDensity", "uTime",
            ),
            AquaGlassAssets.SHADER_WAVE to listOf(
                "uUnder", "uWaveMaterial", "uWaveNormal", "uWaveDepth",
                "uPanelOrigin", "uPanelSize", "uRefractPx", "uBlurPx",
            ),
            AquaGlassAssets.SHADER_FRAME to listOf(
                "uUnder", "uFrameMaterial", "uFrameNormal", "uFrameTint", "uSize", "uRefractPx",
            ),
            AquaGlassAssets.SHADER_BUBBLE to listOf(
                "uBackground", "uNormal", "uMaterial", "uTransmissionDark",
                "uCenterPx", "uRadiusPx", "uRefractPx", "uFade",
            ),
        )
        expectations.forEach { (name, uniforms) ->
            val source = File(assetsDir, "shaders/$name").readText()
            uniforms.forEach { uniform ->
                assertTrue("$name missing $uniform", source.contains("uniform ") && source.contains(uniform))
            }
            assertTrue("$name must stay half4 main", source.contains("half4 main("))
        }
    }

    @Test
    fun `bundled font family is the verified Noto Sans CJK SC pair`() {
        val regular = File(moduleDir, "res/font/kf00_noto_sc_regular.otf")
        val bold = File(moduleDir, "res/font/kf00_noto_sc_bold.otf")
        assertTrue(regular.exists() && bold.exists())
        assertEquals(
            "2c76254f6fc379fddfce0a7e84fb5385bb135d3e399294f6eeb6680d0365b74b",
            sha256(regular),
        )
        assertEquals(
            "b5f0d1a190a7f9b43c310a8850630af12553df32c4c050543f9059732d9b4c0a",
            sha256(bold),
        )
        val license = File(assetsDir, "font/OFL_LICENSE.txt")
        assertTrue(license.exists())
        assertTrue(license.readText().contains("SIL OPEN FONT LICENSE", ignoreCase = true))
    }

    @Test
    fun `wave shape path source is present for the panel outline`() {
        val svg = File(assetsDir, "wave_shape.svg").readText()
        assertTrue(svg.contains("viewBox=\"0 0 534 199\""))
        assertTrue(svg.contains("<path"))
    }
}