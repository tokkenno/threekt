package com.aitorgf.threekt.render.vulkan

/**
 * GLSL 4.50 sources of the moment filters of [VulkanVSM], ported from the `VSMShader` of the WebGL renderer,
 * which follows Three.js `VSMShader`. Each pass draws one full-screen triangle into a viewport the size of a
 * shadow view, with taps clamped to that view. Vulkan has no loose uniforms, so the view rectangle, sample
 * count and radius are a uniform block at the draw binding, with the float offsets of [Pass], and the source is
 * the two-dimensional texture of binding 0.
 */
internal object VulkanVSMShader {
    /** Float offsets of the pass block. */
    object Pass {
        /** The view rectangle in texels from the first row of the atlas: x, y, width and height. */
        const val TILE = 0
        /** The number of samples and the radius in texels. */
        const val PARAMETERS = 4
        const val SIZE = 8
    }

    val vertex = """
        #version 450
        void main() {
            vec2 uv = vec2( ( gl_VertexIndex << 1 ) & 2, gl_VertexIndex & 2 );
            gl_Position = vec4( uv * 2.0 - 1.0, 0.0, 1.0 );
        }
    """.trimIndent()

    private val fragment = """
        layout( set = 1, binding = 0 ) uniform PassBlock {
            vec4 tile;
            vec4 parameters; // samples, radius
        };
        layout( set = 2, binding = 0 ) uniform sampler2D shadow_pass;
        layout( location = 0 ) out vec4 outColor;

        void main() {
            int samples = int( parameters.x );
            float radius = parameters.y;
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
            mean /= float( max( samples, 1 ) );
            squaredMean /= float( max( samples, 1 ) );
            float stdDev = sqrt( max( 0.0, squaredMean - mean * mean ) );
            outColor = vec4( mean, stdDev, 0.0, 1.0 );
        }
    """.trimIndent()

    val vertical = "#version 450\n$fragment"
    val horizontal = "#version 450\n#define HORIZONTAL_PASS\n$fragment"
}
