package com.aitorgf.threekt.render.gl.shaders

/** Shared declarations for texture slots with independent UV transforms. */
internal object MeshMaterialMaps {
    private val maps = listOf(
        "TRANSMISSIONMAP" to "transmissionMap",
        "THICKNESSMAP" to "thicknessMap",
        "IRIDESCENCEMAP" to "iridescenceMap",
        "IRIDESCENCE_THICKNESSMAP" to "iridescenceThicknessMap",
        "ANISOTROPYMAP" to "anisotropyMap",
        "ALPHAMAP" to "alphaMap",
        "DISPLACEMENTMAP" to "displacementMap",
        "NORMALMAP" to "normalMap",
        "BUMPMAP" to "bumpMap",
        "EMISSIVEMAP" to "emissiveMap",
        "LIGHTMAP" to "lightMap",
        "AOMAP" to "aoMap",
        "SPECULARMAP" to "specularMap",
        "SHEEN_COLORMAP" to "sheenColorMap",
        "SHEEN_ROUGHNESSMAP" to "sheenRoughnessMap",
        "DIFFUSE_ROUGHNESSMAP" to "diffuseRoughnessMap",
        "CLEARCOATMAP" to "clearcoatMap",
        "CLEARCOAT_ROUGHNESSMAP" to "clearcoatRoughnessMap",
        "CLEARCOAT_NORMALMAP" to "clearcoatNormalMap",
        "SPECULAR_INTENSITYMAP" to "specularIntensityMap",
        "SPECULAR_COLORMAP" to "specularColorMap",
    )

    private fun uv(name: String) = "v${name.replaceFirstChar { it.uppercase() }}Uv"

    val uvDefines = maps.joinToString(" || ") { (define, _) -> "defined( USE_$define )" }

    val mapParsVertex = maps.joinToString("\n") { (define, name) ->
        "#ifdef USE_$define\nuniform mat3 ${name}Transform;\nout vec2 ${uv(name)};\n#endif"
    }

    val mapVertex = maps.joinToString("\n") { (define, name) ->
        "#ifdef USE_$define\n${uv(name)} = ( ${name}Transform * vec3( uv, 1 ) ).xy;\n#endif"
    }

    val mapParsFragment = maps.joinToString("\n") { (define, name) ->
        "#ifdef USE_$define\nuniform sampler2D $name;\nin vec2 ${uv(name)};\n#endif"
    }

    val displacementParsVertex = """
        #ifdef USE_DISPLACEMENTMAP
        uniform sampler2D displacementMap;
        uniform float displacementScale;
        uniform float displacementBias;
        #endif
    """.trimIndent()

    val displacementVertex = """
        #ifdef USE_DISPLACEMENTMAP
        transformed += normalize( normal ) *
            ( texture( displacementMap, vDisplacementMapUv ).r * displacementScale + displacementBias );
        #endif
    """.trimIndent()

    val alphaFragment = """
        #ifdef USE_ALPHAMAP
        diffuseColor.a *= texture( alphaMap, vAlphaMapUv ).g;
        #endif
    """.trimIndent()
}
