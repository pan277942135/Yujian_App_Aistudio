package com.example.waterworld.host

import java.security.MessageDigest

/** Normalizes exactly the bytes passed to GLES and keeps the shader's authored version directive. */
internal object ProductionShaderSource {
    fun compositeVertex(): String = prepare("water_world_composite_vertex", COMPOSITE_VERTEX_RAW)

    fun compositeFragment(): String = prepare(
        "water_world_composite_fragment",
        """
            #version 300 es
            precision highp float;
            in vec2 vUv;
            uniform sampler2D uScene;
            uniform vec2 uCenter;
            uniform float uSphereRadius;
            uniform float uCanvasSize;
            out vec4 fragColor;
            void main() {
                vec3 scene = texture(uScene, vUv).rgb;
                vec2 topLeftPx = vec2(vUv.x, 1.0 - vUv.y) * uCanvasSize;
                float radial = length(topLeftPx - uCenter);
                float sphere = 1.0 - smoothstep(uSphereRadius - ${WaterWorldCompositeAlpha.SPHERE_ALPHA_EDGE_PX}, uSphereRadius + ${WaterWorldCompositeAlpha.SPHERE_ALPHA_EDGE_PX}, radial);
                float luminance = dot(scene, vec3(0.2126, 0.7152, 0.0722));
                float residentAndParticle = smoothstep(${WaterWorldCompositeAlpha.RESIDENT_LUMA_START}, ${WaterWorldCompositeAlpha.RESIDENT_LUMA_FULL}, luminance) *
                    (1.0 - smoothstep(uSphereRadius + ${WaterWorldCompositeAlpha.RESIDENT_OUTER_START_PX}, ${WaterWorldCompositeAlpha.MAX_RADIUS_PX}, radial));
                float alpha = max(sphere, residentAndParticle);
                fragColor = vec4(scene * alpha, alpha);
            }
        """.trimIndent(),
    )

    fun prepare(shaderId: String, source: String): String {
        require(shaderId.isNotBlank()) { "SHADER_ID_EMPTY" }
        val withoutBom = source.removePrefix("\uFEFF")
            .replace("\r\n", "\n")
            .replace('\r', '\n')
        val normalized = withoutBom.trimIndent().trimStart('\n', '\r', ' ', '\t')
        require(normalized.isNotBlank()) { "SHADER_SOURCE_EMPTY:$shaderId" }

        val versionLines = normalized.lineSequence().withIndex()
            .filter { (_, line) -> VERSION_DIRECTIVE.containsMatchIn(line) }
            .toList()
        require(versionLines.size <= 1) { "SHADER_VERSION_DECLARATION_DUPLICATE:$shaderId" }
        versionLines.singleOrNull()?.let { (index, line) ->
            require(index == 0 && line.trimStart() == line) {
                "SHADER_VERSION_DIRECTIVE_NOT_FIRST:$shaderId"
            }
        }
        return normalized
    }

    fun sha256(source: String): String = MessageDigest.getInstance("SHA-256")
        .digest(source.toByteArray(Charsets.UTF_8))
        .joinToString("") { "%02x".format(it.toInt() and 0xff) }

    fun firstLinesEscaped(source: String, count: Int = 2): String =
        source.lineSequence().take(count).joinToString("\\n") { it.replace("\t", "\\t") }

    private val VERSION_DIRECTIVE = Regex("^\\s*#\\s*version\\b")

    private const val COMPOSITE_VERTEX_RAW = """
            #version 300 es
            precision highp float;
            out vec2 vUv;
            void main() {
                vec2 p = vec2((gl_VertexID << 1) & 2, gl_VertexID & 2);
                vUv = p * 0.5;
                gl_Position = vec4(p * 2.0 - 1.0, 0.0, 1.0);
            }
        """
}
