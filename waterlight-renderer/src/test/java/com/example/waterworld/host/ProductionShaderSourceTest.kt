package com.example.waterworld.host

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Test

class ProductionShaderSourceTest {
    @Test
    fun productionCompositeShadersStartAtByteZeroWithEs3Version() {
        listOf(
            ProductionShaderSource.compositeVertex(),
            ProductionShaderSource.compositeFragment(),
        ).forEach { raw ->
            val finalSource = ProductionShaderSource.prepare("composite", raw)
            assertTrue(finalSource.startsWith("#version 300 es\n"))
            assertEquals(0, finalSource.indexOf("#version"))
            assertEquals(1, finalSource.lineSequence().count { it.trimStart().startsWith("#version") })
        }
    }

    @Test
    fun productionCompositeVertexUsesTheWholeTextureForItsOversizedTriangle() {
        val vertex = ProductionShaderSource.compositeVertex()

        // The generated triangle has NDC vertices (-1,-1), (3,-1), and (-1,3).
        // With vUv = p, clipping that triangle to the visible viewport maps all four
        // visible corners to the complete [0,1] texture rectangle.
        assertTrue(vertex.contains("vUv = p;"))
        assertTrue(vertex.contains("gl_Position = vec4(p * 2.0 - 1.0, 0.0, 1.0);"))
        assertFalse(vertex.contains("vUv = p * 0.5;"))

        val visibleNdcCorners = listOf(
            -1f to -1f,
            1f to -1f,
            -1f to 1f,
            1f to 1f,
        )
        val visibleUvs = visibleNdcCorners.map { (x, y) ->
            ((x + 1f) / 2f) to ((y + 1f) / 2f)
        }
        assertEquals(listOf(0f, 1f), visibleUvs.map { it.first }.distinct().sorted())
        assertEquals(listOf(0f, 1f), visibleUvs.map { it.second }.distinct().sorted())
    }

    @Test
    fun removesLeadingBomBlankLinesAndCommonIndentWithoutChangingEs2Version() {
        val finalSource = ProductionShaderSource.prepare(
            "legacy-es2",
            "\uFEFF\n    #version 100\n    precision mediump float;\n",
        )
        assertTrue(finalSource.startsWith("#version 100\n"))
        assertTrue(finalSource.contains("precision mediump float;"))
    }

    @Test
    fun rejectsDuplicateOrLateVersionDirective() {
        assertThrows(IllegalArgumentException::class.java) {
            ProductionShaderSource.prepare("duplicate", "#version 300 es\n#version 300 es\nvoid main(){}")
        }
        assertThrows(IllegalArgumentException::class.java) {
            ProductionShaderSource.prepare("late", "precision highp float;\n#version 300 es\nvoid main(){}")
        }
    }

    @Test
    fun reportsHashAndEscapedFinalPrefixForDiagnostics() {
        val finalSource = ProductionShaderSource.compositeVertex()
        assertEquals(64, ProductionShaderSource.sha256(finalSource).length)
        assertTrue(ProductionShaderSource.firstLinesEscaped(finalSource).startsWith("#version 300 es\\n"))
    }
}
