package com.aitorgf.threekt.render.gl.shaders

/** Ports the Neutral variant of Three.js's `tonemapping_pars_fragment`. */
internal object ToneMappingShader {
    val neutral = """
        uniform float toneMappingExposure;

        vec3 NeutralToneMapping( vec3 color ) {
            const float StartCompression = 0.8 - 0.04;
            const float Desaturation = 0.15;

            color *= toneMappingExposure;

            float x = min( color.r, min( color.g, color.b ) );
            float offset = x < 0.08 ? x - 6.25 * x * x : 0.04;
            color -= offset;

            float peak = max( color.r, max( color.g, color.b ) );
            if ( peak < StartCompression ) return color;

            float d = 1.0 - StartCompression;
            float newPeak = 1.0 - d * d / ( peak + d - StartCompression );
            color *= newPeak / peak;

            float g = 1.0 - 1.0 / ( Desaturation * ( peak - newPeak ) + 1.0 );
            return mix( color, vec3( newPeak ), g );
        }

        vec3 toneMapping( vec3 color ) { return NeutralToneMapping( color ); }
    """.trimIndent()

    val fragment = """
        #ifdef TONE_MAPPING
            gl_FragColor.rgb = toneMapping( gl_FragColor.rgb );
        #endif
    """.trimIndent()
}
