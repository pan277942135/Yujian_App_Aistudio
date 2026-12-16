package com.example.waterworld.host

import org.junit.Assert.assertEquals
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
