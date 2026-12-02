package com.aitorgf.threekt.render.gl.shaders

/** Cube conversion and GGX convolution from Three.js PMREMGenerator. */
internal object PMREMShader {
    val vertex = """
        #version 300 es
        precision highp float;
        uniform int face;
        out vec3 vWorldDirection;
        out vec2 vFaceUv;

        void main() {
            vec2 uv = vec2( ( gl_VertexID << 1 ) & 2, gl_VertexID & 2 ) * 2.0 - 1.0;
            if ( face == 0 ) vWorldDirection = vec3( 1.0, -uv.y, -uv.x );
            else if ( face == 1 ) vWorldDirection = vec3( -1.0, -uv.y, uv.x );
            else if ( face == 2 ) vWorldDirection = vec3( uv.x, 1.0, uv.y );
            else if ( face == 3 ) vWorldDirection = vec3( uv.x, -1.0, -uv.y );
            else if ( face == 4 ) vWorldDirection = vec3( uv.x, -uv.y, 1.0 );
            else vWorldDirection = vec3( -uv.x, -uv.y, -1.0 );
            gl_Position = vec4( uv, 0.0, 1.0 );
            vFaceUv = uv * 0.5 + 0.5;
        }
    """.trimIndent()

    private val fragmentPrefix = """
        #version 300 es
        precision highp float;
        precision highp int;
        precision highp samplerCube;
        out vec4 outColor;
    """.trimIndent()

    val equirectangular = fragmentPrefix + "\n" + """
        in vec3 vWorldDirection;
        uniform sampler2D envMap;

        void main() {
            vec3 direction = normalize( vWorldDirection );
            vec2 uv = vec2( atan( direction.z, direction.x ) * 0.15915494309189535 + 0.5,
                asin( clamp( direction.y, -1.0, 1.0 ) ) * 0.3183098861837907 + 0.5 );
            outColor = vec4( texture( envMap, uv ).rgb, 1.0 );
        }
    """.trimIndent()

    val cubemap = fragmentPrefix + "\n" + """
        in vec2 vFaceUv;
        uniform sampler2D faceMap;

        void main() {
            outColor = vec4( texture( faceMap, vFaceUv ).rgb, 1.0 );
        }
    """.trimIndent()

    val ggx = fragmentPrefix + "\n" + """
        #define GGX_SAMPLES 256u

        in vec3 vWorldDirection;

        uniform samplerCube envMap;
        uniform float roughness;
        uniform float lodBias;

        const float PI = 3.141592653589793;

        // Van der Corput radical inverse
        float radicalInverse_VdC( uint bits ) {

            bits = ( bits << 16u ) | ( bits >> 16u );
            bits = ( ( bits & 0x55555555u ) << 1u ) | ( ( bits & 0xAAAAAAAAu ) >> 1u );
            bits = ( ( bits & 0x33333333u ) << 2u ) | ( ( bits & 0xCCCCCCCCu ) >> 2u );
            bits = ( ( bits & 0x0F0F0F0Fu ) << 4u ) | ( ( bits & 0xF0F0F0F0u ) >> 4u );
            bits = ( ( bits & 0x00FF00FFu ) << 8u ) | ( ( bits & 0xFF00FF00u ) >> 8u );
            return float( bits ) * 2.3283064365386963e-10; // / 0x100000000

        }

        // Hammersley sequence
        vec2 hammersley( uint i, uint N ) {

            return vec2( float( i ) / float( N ), radicalInverse_VdC( i ) );

        }

        void main() {

            vec3 N = normalize( vWorldDirection );

            // For very low roughness, just sample the environment directly
            if ( roughness < 0.001 ) {

                outColor = vec4( textureLod( envMap, N, 0.0 ).rgb, 1.0 );
                return;

            }

            float alpha = roughness * roughness;
            float alpha2 = alpha * alpha;

            // Tangent space basis for VNDF sampling
            vec3 up = abs( N.z ) < 0.999 ? vec3( 0.0, 0.0, 1.0 ) : vec3( 1.0, 0.0, 0.0 );
            vec3 tangent = normalize( cross( up, N ) );
            vec3 bitangent = cross( N, tangent );

            vec3 prefilteredColor = vec3( 0.0 );
            float totalWeight = 0.0;

            for ( uint i = 0u; i < GGX_SAMPLES; i ++ ) {

                vec2 Xi = hammersley( i, GGX_SAMPLES );

                // With V = N, sample the reflected direction directly.
                float invQ = 1.0 / ( 1.0 - Xi.x + alpha2 * Xi.x );
                float NdotL = ( 1.0 - Xi.x - alpha2 * Xi.x ) * invQ;

                if ( NdotL > 0.0 ) {

                    float phi = 2.0 * PI * Xi.y;
                    float sinTheta = 2.0 * alpha * sqrt( Xi.x * ( 1.0 - Xi.x ) ) * invQ;
                    vec3 L = N * NdotL + ( tangent * cos( phi ) + bitangent * sin( phi ) ) * sinTheta;

                    // Match the source mip to the sample's solid angle. The terms
                    // independent of the sample are precomputed in lodBias.
                    float d = alpha2 * invQ;
                    float lod = max( log2( d ) + lodBias, 0.0 );

                    // Weight by NdotL for the split-sum approximation
                    prefilteredColor += textureLod( envMap, L, lod ).rgb * NdotL;
                    totalWeight += NdotL;

                }

            }

            outColor = vec4( prefilteredColor / totalWeight, 1.0 );

        }
    """.trimIndent()

    val integrate = fragmentPrefix + "\n" + """
        in vec3 vWorldDirection;

        uniform samplerCube envMap;
        uniform float roughness;
        uniform float sourceLod;
        uniform int sourceSize;

        void main() {

            vec3 N = normalize( vWorldDirection );

            float alpha = roughness * roughness;
            float alpha2 = alpha * alpha;

            float texelSize = 2.0 / float( sourceSize );

            vec3 prefilteredColor = vec3( 0.0 );
            float totalWeight = 0.0;

            // Pair opposite texels: only the one in N's hemisphere contributes.
            for ( int face = 0; face < 3; face ++ ) {

                for ( int y = 0; y < sourceSize; y ++ ) {

                    for ( int x = 0; x < sourceSize; x ++ ) {

                        vec2 uv = ( vec2( x, y ) + 0.5 ) * texelSize - 1.0;
                        vec3 texelDirection = face == 0 ? vec3( 1.0, uv ) : ( face == 1 ? vec3( uv.x, 1.0, uv.y ) : vec3( uv, 1.0 ) );

                        float invDistance = inversesqrt( 1.0 + dot( uv, uv ) );
                        float NdotL = dot( N, texelDirection );
                        texelDirection *= NdotL < 0.0 ? - 1.0 : 1.0;
                        NdotL = abs( NdotL ) * invDistance;

                        // With V = N, NdotH squared is ( 1 + NdotL ) / 2. Common factors
                        // in the GGX distribution and texel solid angle cancel when normalized.
                        float d = 1.0 + alpha2 + ( alpha2 - 1.0 ) * NdotL;
                        float weight = NdotL * invDistance * invDistance * invDistance / ( d * d );

                        prefilteredColor += textureLod( envMap, texelDirection, sourceLod ).rgb * weight;
                        totalWeight += weight;

                    }

                }

            }

            outColor = vec4( prefilteredColor / totalWeight, 1.0 );

        }
    """.trimIndent()

    val blur = fragmentPrefix + "\n" + """
        #define SAMPLES 20
        #define GOLDEN_ANGLE 2.39996322973

        in vec3 vWorldDirection;

        uniform samplerCube envMap;
        uniform float sigma;

        const float PI = 3.141592653589793;

        void main() {

            vec3 outputDirection = normalize( vWorldDirection );

            vec3 up = abs( outputDirection.z ) < 0.999 ? vec3( 0.0, 0.0, 1.0 ) : vec3( 1.0, 0.0, 0.0 );
            vec3 tangent = normalize( cross( up, outputDirection ) );
            vec3 bitangent = cross( outputDirection, tangent );

            // Truncate the kernel at three standard deviations or at the antipode.
            float thetaMaxOverSigma = min( 3.0, PI / max( sigma, 1e-20 ) );
            float truncation = 1.0 - exp( - 0.5 * thetaMaxOverSigma * thetaMaxOverSigma );

            vec3 accumColor = vec3( 0.0 );
            float accumWeight = 0.0;

            for ( int i = 0; i < SAMPLES; i ++ ) {

                // Stratified inverse-CDF sampling of the Gaussian, placed on a golden-angle spiral.
                float stratum = ( float( i ) + 0.5 ) / float( SAMPLES );
                float theta = sigma * sqrt( - 2.0 * log( 1.0 - stratum * truncation ) );
                float phi = float( i ) * GOLDEN_ANGLE;

                vec3 offset = cos( phi ) * tangent + sin( phi ) * bitangent;
                vec3 sampleDirection = cos( theta ) * outputDirection + sin( theta ) * offset;

                // Correct the planar sample density to solid angle.
                float weight = theta > 1e-4 ? sin( theta ) / theta : 1.0;

                accumColor += weight * textureLod( envMap, sampleDirection, 0.0 ).rgb;
                accumWeight += weight;

            }

            outColor = vec4( accumColor / accumWeight, 1.0 );

        }
    """.trimIndent()
}
