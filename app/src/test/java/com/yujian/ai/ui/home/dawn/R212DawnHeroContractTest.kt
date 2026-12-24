package com.yujian.ai.ui.home.dawn

import java.io.File
import java.nio.ByteBuffer
import java.security.MessageDigest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Contract regression guard for the V8 R21.2 canonical Empty Home Hero resource.
 *
 * Documents and verifies Case B replacement of V2.2 `empty_home_title_v2.png`
 * with frozen V8 `app/src/main/assets/r212_dawn/r212_title.png` rendered with
 * `ContentScale.Fit`.
 */
class R212DawnHeroContractTest {

    private val expectedTitleSha256 =
        "f4d40c269e4e3712388c815ffed91b19aca8ea31a0e37b80c95cda82a84034f7"

    @Test
    fun homeScreenRoutesEmptyStateToR212DawnEmptyHome() {
        val source = File("src/main/java/com/yujian/ai/ui/screens/HomeScreen.kt").readText()
        assertTrue(
            "HomeScreen must route showEmptyState to R212DawnEmptyHome",
            Regex("""if\s*\(\s*showEmptyState\s*\)\s*\{[\s\S]*?R212DawnEmptyHome\(""")
                .containsMatchIn(source),
        )
    }

    @Test
    fun r212DawnEmptyHomeRendersCanonicalTitleWithContentScaleFit() {
        val source = File("src/main/java/com/yujian/ai/ui/home/dawn/R212DawnEmptyHome.kt").readText()
        assertTrue(
            "R212DawnEmptyHome must bind loaded.title with ContentScale.Fit",
            Regex("""Image\([\s\S]*?loaded\.title\.asImageBitmap\(\)[\s\S]*?contentScale\s*=\s*ContentScale\.Fit[\s\S]*?testTag\("r212-dawn-title"\)""")
                .containsMatchIn(source),
        )
        val aspectDelta = kotlin.math.abs((R212DawnMath.TITLE_W / R212DawnMath.TITLE_H) - 2.0f)
        assertTrue("Canonical title slot must preserve exact 2:1 aspect ratio", aspectDelta < 1e-4f)
    }

    @Test
    fun r212DawnAssetsDecodesCanonicalTitleUnscaled() {
        val source = File("src/main/java/com/yujian/ai/ui/home/dawn/R212DawnAssets.kt").readText()
        assertTrue("R212DawnAssets must disable density scaling", source.contains("inScaled = false"))
        assertTrue("R212DawnAssets must decode r212_title.png", source.contains("decode(\"r212_title.png\")"))
    }

    @Test
    fun r212TitleAssetMatchesFrozenSha256AndDimensions() {
        val titleFile = File("src/main/assets/r212_dawn/r212_title.png")
        assertTrue("Canonical V8 title asset must exist at ${titleFile.path}", titleFile.isFile)
        val bytes = titleFile.readBytes()
        val digest = MessageDigest.getInstance("SHA-256")
            .digest(bytes)
            .joinToString("") { "%02x".format(it) }
        assertEquals(expectedTitleSha256, digest)

        // PNG IHDR width/height at offsets 16..24 (big-endian)
        val width = ByteBuffer.wrap(bytes, 16, 4).int
        val height = ByteBuffer.wrap(bytes, 20, 4).int
        assertEquals(1774, width)
        assertEquals(887, height)
    }

    @Test
    fun yujianAppGuardsFirstCatchNoticeAndResetsOnLogout() {
        val source = File("src/main/java/com/yujian/ai/YujianApp.kt").readText()
        assertTrue(
            "wasEmptyBeforeSave must verify resolved non-loading matching owner archive",
            source.contains("catchesState.resolved &&") &&
                source.contains("catchesState.ownerKey == expectedArchiveOwner"),
        )
        assertTrue(
            "logoutToHome must clear stale collectionNotice and fromEmptyHome flags",
            Regex("""fun logoutToHome\(\)[\s\S]*?collectionNotice = null[\s\S]*?collectionNoticeIsFirst = false[\s\S]*?fromEmptyHome\.value = false""")
                .containsMatchIn(source),
        )
    }
}
