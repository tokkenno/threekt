package com.aitorgf.threekt.render.gl.shaders

/** Shared GLSL for the optional MeshPhysicalMaterial layers. */
internal object PhysicalMaterialShader {
    private val maps = listOf(
        "TRANSMISSIONMAP" to "transmissionMap",
        "THICKNESSMAP" to "thicknessMap",
        "IRIDESCENCEMAP" to "iridescenceMap",
        "IRIDESCENCE_THICKNESSMAP" to "iridescenceThicknessMap",
        "ANISOTROPYMAP" to "anisotropyMap",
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

    val iridescenceParsFragment = """
        #ifdef USE_IRIDESCENCE
        const float PI = 3.141592653589793;
        uniform float iridescence;
        uniform float iridescenceIOR;
        uniform float iridescenceThicknessMinimum;
        uniform float iridescenceThicknessMaximum;
        float filmStrength;
        vec3 filmFresnel;
        vec3 filmF0Dielectric;
        vec3 filmF0Metallic;
        vec3 pow2( vec3 x ) { return x * x; }

        float F_Schlick( float f0, float f90, float cosine ) {
            float fresnel = exp2( ( -5.55473 * cosine - 6.98316 ) * cosine );
            return f0 * ( 1.0 - fresnel ) + f90 * fresnel;
        }

        vec3 Schlick_to_F0( vec3 fresnel, float cosine ) {
            float x = clamp( 1.0 - cosine, 0.0, 0.9999 );
            float x2 = x * x;
            float x5 = x * x2 * x2;
            return ( fresnel - x5 ) / ( 1.0 - x5 );
        }
        #endif

        #ifdef USE_IRIDESCENCE

            // XYZ to linear-sRGB color space
            const mat3 XYZ_TO_REC709 = mat3(
                 3.2404542, -0.9692660,  0.0556434,
                -1.5371385,  1.8760108, -0.2040259,
                -0.4985314,  0.0415560,  1.0572252
            );

            // Assume air interface for top
            // Note: We don't handle the case fresnel0 == 1
            vec3 Fresnel0ToIor( vec3 fresnel0 ) {

                vec3 sqrtF0 = sqrt( fresnel0 );
                return ( vec3( 1.0 ) + sqrtF0 ) / ( vec3( 1.0 ) - sqrtF0 );

            }

            // Conversion FO/IOR
            vec3 IorToFresnel0( vec3 transmittedIor, float incidentIor ) {

                return pow2( ( transmittedIor - vec3( incidentIor ) ) / ( transmittedIor + vec3( incidentIor ) ) );

            }

            // ior is a value between 1.0 and 3.0. 1.0 is air interface
            float IorToFresnel0( float transmittedIor, float incidentIor ) {

                return pow2( ( transmittedIor - incidentIor ) / ( transmittedIor + incidentIor ));

            }

            // Fresnel equations for dielectric/dielectric interfaces.
            // Ref: https://belcour.github.io/blog/research/2017/05/01/brdf-thin-film.html
            // Evaluation XYZ sensitivity curves in Fourier space
            vec3 evalSensitivity( float OPD, vec3 shift ) {

                float phase = 2.0 * PI * OPD * 1.0e-9;
                vec3 val = vec3( 5.4856e-13, 4.4201e-13, 5.2481e-13 );
                vec3 pos = vec3( 1.6810e+06, 1.7953e+06, 2.2084e+06 );
                vec3 var = vec3( 4.3278e+09, 9.3046e+09, 6.6121e+09 );

                vec3 xyz = val * sqrt( 2.0 * PI * var ) * cos( pos * phase + shift ) * exp( - pow2( phase ) * var );
                xyz.x += 9.7470e-14 * sqrt( 2.0 * PI * 4.5282e+09 ) * cos( 2.2399e+06 * phase + shift[ 0 ] ) * exp( - 4.5282e+09 * pow2( phase ) );
                xyz /= 1.0685e-7;

                vec3 rgb = XYZ_TO_REC709 * xyz;
                return rgb;

            }

            vec3 evalIridescence( float outsideIOR, float eta2, float cosTheta1, float thinFilmThickness, vec3 baseF0 ) {

                vec3 I;

                // Force iridescenceIOR -> outsideIOR when thinFilmThickness -> 0.0
                float iridescenceIOR = mix( outsideIOR, eta2, smoothstep( 0.0, 0.03, thinFilmThickness ) );
                // Evaluate the cosTheta on the base layer (Snell law)
                float sinTheta2Sq = pow2( outsideIOR / iridescenceIOR ) * ( 1.0 - pow2( cosTheta1 ) );

                // Handle TIR:
                float cosTheta2Sq = 1.0 - sinTheta2Sq;
                if ( cosTheta2Sq < 0.0 ) {

                    return vec3( 1.0 );

                }

                float cosTheta2 = sqrt( cosTheta2Sq );

                // First interface
                float R0 = IorToFresnel0( iridescenceIOR, outsideIOR );
                float R12 = F_Schlick( R0, 1.0, cosTheta1 );
                float T121 = 1.0 - R12;
                float phi12 = 0.0;
                if ( iridescenceIOR < outsideIOR ) phi12 = PI;
                float phi21 = PI - phi12;

                // Second interface
                vec3 baseIOR = Fresnel0ToIor( clamp( baseF0, 0.0, 0.9999 ) ); // guard against 1.0
                vec3 R1 = IorToFresnel0( baseIOR, iridescenceIOR );
                vec3 R23 = F_Schlick( R1, 1.0, cosTheta2 );
                vec3 phi23 = vec3( 0.0 );
                if ( baseIOR[ 0 ] < iridescenceIOR ) phi23[ 0 ] = PI;
                if ( baseIOR[ 1 ] < iridescenceIOR ) phi23[ 1 ] = PI;
                if ( baseIOR[ 2 ] < iridescenceIOR ) phi23[ 2 ] = PI;

                // Phase shift
                float OPD = 2.0 * iridescenceIOR * thinFilmThickness * cosTheta2;
                vec3 phi = vec3( phi21 ) + phi23;

                // Compound terms
                vec3 R123 = clamp( R12 * R23, 1e-5, 0.9999 );
                vec3 r123 = sqrt( R123 );
                vec3 Rs = pow2( T121 ) * R23 / ( vec3( 1.0 ) - R123 );

                // Reflectance term for m = 0 (DC term amplitude)
                vec3 C0 = R12 + Rs;
                I = C0;

                // Reflectance term for m > 0 (pairs of diracs)
                vec3 Cm = Rs - T121;
                for ( int m = 1; m <= 2; ++ m ) {

                    Cm *= r123;
                    vec3 Sm = 2.0 * evalSensitivity( float( m ) * OPD, float( m ) * phi );
                    I += Cm * Sm;

                }

                // Since out of gamut colors might be produced, negative color values are clamped to 0.
                return max( I, vec3( 0.0 ) );

            }

        #endif
    """.trimIndent()

    val iridescenceFragment = """
        #ifdef USE_IRIDESCENCE
        filmStrength = iridescence;
        #ifdef USE_IRIDESCENCEMAP
        filmStrength *= texture( iridescenceMap, vIridescenceMapUv ).r;
        #endif
        float filmThickness = iridescenceThicknessMaximum;
        #ifdef USE_IRIDESCENCE_THICKNESSMAP
        filmThickness = mix( iridescenceThicknessMinimum, iridescenceThicknessMaximum,
            texture( iridescenceThicknessMap, vIridescenceThicknessMapUv ).g );
        #endif
        float filmCosine = saturate( dot( geometryNormal, geometryViewDir ) );
        if ( filmThickness > 0.0 && filmStrength > 0.0 ) {
            vec3 dielectricFresnel = evalIridescence( 1.0, iridescenceIOR, filmCosine, filmThickness, specularColor );
            vec3 metallicFresnel = evalIridescence( 1.0, iridescenceIOR, filmCosine, filmThickness, diffuseColor.rgb );
            filmFresnel = mix( dielectricFresnel, metallicFresnel, metalnessFactor );
            filmF0Dielectric = Schlick_to_F0( dielectricFresnel, filmCosine );
            filmF0Metallic = Schlick_to_F0( metallicFresnel, filmCosine );
        } else {
            filmStrength = 0.0;
            filmFresnel = vec3( 0.0 );
            filmF0Dielectric = specularColor;
            filmF0Metallic = diffuseColor.rgb;
        }
        #endif
    """.trimIndent()

    val anisotropyParsFragment = """
        #ifdef USE_ANISOTROPY
        uniform vec2 anisotropyVector;
        #ifdef USE_TANGENT
        in vec4 vTangent;
        #else
        in vec2 vAnisotropyUv;
        #endif
        vec3 anisotropyT;
        vec3 anisotropyB;
        float anisotropyStrength;
        float anisotropyAlphaT;

        float V_GGX_SmithCorrelated_Anisotropic( float alphaT, float alphaB, vec3 V, vec3 L ) {
            float gv = L.z * length( vec3( alphaT * V.x, alphaB * V.y, V.z ) );
            float gl = V.z * length( vec3( alphaT * L.x, alphaB * L.y, L.z ) );
            return 0.5 / max( gv + gl, 1e-6 );
        }

        float D_GGX_Anisotropic( float alphaT, float alphaB, vec3 H ) {
            float a2 = alphaT * alphaB;
            vec3 v = vec3( alphaB * H.x, alphaT * H.y, a2 * H.z );
            return RECIPROCAL_PI * a2 * pow2( a2 / dot( v, v ) );
        }
        #endif
    """.trimIndent()

    val anisotropyFragment = """
        #ifdef USE_ANISOTROPY
        vec2 anisotropyDirection = anisotropyVector;
        #ifdef USE_ANISOTROPYMAP
        vec3 polar = texture( anisotropyMap, vAnisotropyMapUv ).rgb;
        vec2 direction = polar.rg * 2.0 - 1.0;
        float directionLength = length( direction );
        if ( directionLength > 0.0 ) direction /= directionLength;
        anisotropyDirection = mat2( anisotropyVector.x, anisotropyVector.y, -anisotropyVector.y, anisotropyVector.x ) *
            direction * polar.b;
        #endif
        anisotropyStrength = length( anisotropyDirection );
        anisotropyDirection = anisotropyStrength > 0.0 ? anisotropyDirection / anisotropyStrength : vec2( 1.0, 0.0 );
        anisotropyStrength = saturate( anisotropyStrength );
        anisotropyAlphaT = mix( pow2( perceptualRoughness ), 1.0, pow2( anisotropyStrength ) );

        #ifdef USE_TANGENT
        vec3 tangent = vTangent.xyz;
        float handedness = vTangent.w;
        #else
        vec3 dpdx = dFdx( geometryPosition );
        vec3 dpdy = dFdy( geometryPosition );
        vec2 duvdx = dFdx( vAnisotropyUv );
        vec2 duvdy = dFdy( vAnisotropyUv );
        float determinant = duvdx.x * duvdy.y - duvdx.y * duvdy.x;
        float handedness = determinant < 0.0 ? -1.0 : 1.0;
        vec3 tangent = ( dpdx * duvdy.y - dpdy * duvdx.y ) * handedness;
        #endif
        tangent -= geometryNormal * dot( geometryNormal, tangent );
        if ( dot( tangent, tangent ) < 1e-16 ) {
            vec3 axis = abs( geometryNormal.z ) < 0.999 ? vec3( 0.0, 0.0, 1.0 ) : vec3( 0.0, 1.0, 0.0 );
            tangent = cross( axis, geometryNormal );
        }
        tangent = normalize( tangent );
        vec3 bitangent = cross( geometryNormal, tangent ) * handedness;
        anisotropyT = tangent * anisotropyDirection.x + bitangent * anisotropyDirection.y;
        anisotropyB = bitangent * anisotropyDirection.x - tangent * anisotropyDirection.y;
        #endif
    """.trimIndent()

    val transmissionParsFragment = """
        #if defined( ENVMAP_TYPE_PMREM ) || defined( USE_TRANSMISSION )
        uniform sampler2D dfgLUT;
        uniform mat4 viewMatrix;
        #endif
        #ifdef USE_TRANSMISSION
        uniform float transmission;
        uniform float thickness;
        uniform float ior;
        uniform float attenuationDistance;
        uniform vec3 attenuationColor;
        uniform mat4 projectionMatrix;
        uniform highp sampler2D transmissionSamplerMap;
        in vec3 vTransmissionScale;

        // Mipped Bicubic Texture Filtering by N8
        // https://www.shadertoy.com/view/Dl2SDW

        float w0( float a ) {

            return ( 1.0 / 6.0 ) * ( a * ( a * ( - a + 3.0 ) - 3.0 ) + 1.0 );

        }

        float w1( float a ) {

            return ( 1.0 / 6.0 ) * ( a *  a * ( 3.0 * a - 6.0 ) + 4.0 );

        }

        float w2( float a ){

            return ( 1.0 / 6.0 ) * ( a * ( a * ( - 3.0 * a + 3.0 ) + 3.0 ) + 1.0 );

        }

        float w3( float a ) {

            return ( 1.0 / 6.0 ) * ( a * a * a );

        }

        // g0 and g1 are the two amplitude functions
        float g0( float a ) {

            return w0( a ) + w1( a );

        }

        float g1( float a ) {

            return w2( a ) + w3( a );

        }

        // h0 and h1 are the two offset functions
        float h0( float a ) {

            return - 1.0 + w1( a ) / ( w0( a ) + w1( a ) );

        }

        float h1( float a ) {

            return 1.0 + w3( a ) / ( w2( a ) + w3( a ) );

        }

        vec4 bicubic( sampler2D tex, vec2 uv, vec4 texelSize, float lod ) {

            uv = uv * texelSize.zw + 0.5;

            vec2 iuv = floor( uv );
            vec2 fuv = fract( uv );

            float g0x = g0( fuv.x );
            float g1x = g1( fuv.x );
            float h0x = h0( fuv.x );
            float h1x = h1( fuv.x );
            float h0y = h0( fuv.y );
            float h1y = h1( fuv.y );

            vec2 p0 = ( vec2( iuv.x + h0x, iuv.y + h0y ) - 0.5 ) * texelSize.xy;
            vec2 p1 = ( vec2( iuv.x + h1x, iuv.y + h0y ) - 0.5 ) * texelSize.xy;
            vec2 p2 = ( vec2( iuv.x + h0x, iuv.y + h1y ) - 0.5 ) * texelSize.xy;
            vec2 p3 = ( vec2( iuv.x + h1x, iuv.y + h1y ) - 0.5 ) * texelSize.xy;

            return g0( fuv.y ) * ( g0x * textureLod( tex, p0, lod ) + g1x * textureLod( tex, p1, lod ) ) +
                g1( fuv.y ) * ( g0x * textureLod( tex, p2, lod ) + g1x * textureLod( tex, p3, lod ) );

        }

        vec4 textureBicubic( sampler2D sampler, vec2 uv, float lod ) {

            vec2 fLodSize = vec2( textureSize( sampler, int( lod ) ) );
            vec2 cLodSize = vec2( textureSize( sampler, int( ceil( lod ) ) ) );
            vec2 fLodSizeInv = 1.0 / fLodSize;
            vec2 cLodSizeInv = 1.0 / cLodSize;
            vec4 fSample = bicubic( sampler, uv, vec4( fLodSizeInv, fLodSize ), floor( lod ) );
            vec4 cSample = bicubic( sampler, uv, vec4( cLodSizeInv, cLodSize ), ceil( lod ) );
            return mix( fSample, cSample, fract( lod ) );

        }

        vec4 getIBLVolumeRefraction( vec3 position, vec3 normal, vec3 viewDir, float roughness,
            vec3 baseColor, float metalnessFactor, float volumeThickness ) {
            vec3 worldRay = refract( -viewDir, normal, 1.0 / ior ) * mat3( viewMatrix );
            float rayLength = length( worldRay );
            if ( rayLength == 0.0 ) return vec4( 0.0, 0.0, 0.0, 1.0 );
            worldRay = worldRay / rayLength * volumeThickness * vTransmissionScale;
            vec4 exitClip = projectionMatrix * vec4( position + mat3( viewMatrix ) * worldRay, 1.0 );
            vec2 uv = exitClip.xy / exitClip.w * 0.5 + 0.5;
            float maxLod = floor( log2( float( max( textureSize( transmissionSamplerMap, 0 ).x,
                textureSize( transmissionSamplerMap, 0 ).y ) ) ) );
            float lod = min( maxLod, log2( float( textureSize( transmissionSamplerMap, 0 ).x ) ) *
                roughness * saturate( ior * 2.0 - 2.0 ) );
            vec4 transmitted = textureBicubic( transmissionSamplerMap, uv, lod );
            vec3 transmittance = vec3( 1.0 );
            if ( !isinf( attenuationDistance ) && volumeThickness > 0.0 ) {
                transmittance = pow( max( attenuationColor, vec3( 1e-6 ) ), vec3( length( worldRay ) / attenuationDistance ) );
            }
            vec2 fab = texture( dfgLUT, vec2( roughness, saturate( dot( normal, viewDir ) ) ) ).rg;
            vec3 f0 = mix( specularColor, baseColor, metalnessFactor );
            float f90 = mix( specularIntensity, 1.0, metalnessFactor );
            vec3 F = f0 * fab.x + f90 * fab.y;
            vec3 diffuse = baseColor * ( 1.0 - metalnessFactor ) * transmittance;
            float alpha = 1.0 - ( 1.0 - transmitted.a ) * dot( diffuse, vec3( 1.0 / 3.0 ) );
            return vec4( ( 1.0 - F ) * diffuse * transmitted.rgb, alpha );
        }
        #endif
    """.trimIndent()

    val transmissionFragment = """
        #ifdef USE_TRANSMISSION
        float transmissionFactor = transmission;
        float volumeThickness = thickness;
        #ifdef USE_TRANSMISSIONMAP
        transmissionFactor *= texture( transmissionMap, vTransmissionMapUv ).r;
        #endif
        #ifdef USE_THICKNESSMAP
        volumeThickness *= texture( thicknessMap, vThicknessMapUv ).g;
        #endif
        vec4 transmitted = getIBLVolumeRefraction( geometryPosition, geometryNormal, geometryViewDir,
            perceptualRoughness, diffuseColor.rgb, metalnessFactor, volumeThickness );
        totalDiffuse = mix( totalDiffuse, transmitted.rgb, transmissionFactor );
        float transmissionAlpha = mix( 1.0, transmitted.a, transmissionFactor );
        #endif
    """.trimIndent()
}
