package com.aitorgf.threekt.render.gl.shaders

/** Three.js VSM moment filters, with taps clamped to the current atlas tile. */
internal object VSMShader {
    val vertex = """
        #version 300 es
        precision highp float;
        void main() {
            vec2 uv = vec2( ( gl_VertexID << 1 ) & 2, gl_VertexID & 2 );
            gl_Position = vec4( uv * 2.0 - 1.0, 0.0, 1.0 );
        }
    """.trimIndent()

    private val fragment = """
        precision highp float;
        precision highp int;
        uniform highp sampler2D shadow_pass;
        uniform vec4 tile;
        uniform int samples;
        uniform float radius;
        out vec4 outColor;

        void main() {
            vec2 resolution = vec2( textureSize( shadow_pass, 0 ) );
            vec2 low = tile.xy + 0.5;
            vec2 high = tile.xy + tile.zw - 0.5;
            float mean = 0.0;
            float squaredMean = 0.0;
            float stride = samples <= 1 ? 0.0 : 2.0 / float( samples - 1 );
            float start = samples <= 1 ? 0.0 : -1.0;
            for ( int i = 0; i < samples; ++i ) {
                float offset = ( start + float( i ) * stride ) * radius;
                #ifdef HORIZONTAL_PASS
                vec2 uv = clamp( gl_FragCoord.xy + vec2( offset, 0.0 ), low, high ) / resolution;
                vec2 distribution = texture( shadow_pass, uv ).rg;
                mean += distribution.x;
                squaredMean += dot( distribution, distribution );
                #else
                vec2 uv = clamp( gl_FragCoord.xy + vec2( 0.0, offset ), low, high ) / resolution;
                float depth = texture( shadow_pass, uv ).r;
                mean += depth;
                squaredMean += depth * depth;
                #endif
            }
            mean /= float( samples );
            squaredMean /= float( samples );
            float stdDev = sqrt( max( 0.0, squaredMean - mean * mean ) );
            outColor = vec4( mean, stdDev, 0.0, 1.0 );
        }
    """.trimIndent()

    val vertical = "#version 300 es\n" + fragment
    val horizontal = "#version 300 es\n#define HORIZONTAL_PASS\n" + fragment
}
