package com.aitorgf.threekt.render.gl.shaders

/** Shared GLSL for the optional MeshPhysicalMaterial layers. */
internal object PhysicalMaterialShader {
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

    val layersParsFragment = """
        const float PhysicalPI = 3.141592653589793;
        #ifdef USE_SHEEN
        uniform vec3 sheenColor;
        uniform float sheenRoughness;
        vec3 sheenColorFactor;
        float sheenRoughnessFactor;
        vec3 sheenSpecularDirect = vec3( 0.0 );
        #endif
        #ifdef USE_DIFFUSE_ROUGHNESS
        uniform float diffuseRoughness;
        float diffuseRoughnessFactor;
        #endif
        #ifdef USE_RETROREFLECTION
        uniform float retroreflectivity;
        #endif
        #ifdef USE_DIFFUSE_ROUGHNESS

            // Portsmouth et al. 2025, "EON: A Practical Energy-Preserving Rough Diffuse BRDF"
            // https://jcgt.org/published/0014/01/06/
            const float EON_EPSILON = 1e-7;

            float FON_DirectionalAlbedo( const in float mu, const in float roughness, const in float A ) {

                float muComp = 1.0 - mu;
                float gOverPi = muComp * ( 0.0571085289 + muComp * ( 0.491881867 + muComp * ( - 0.332181442 + muComp * 0.0714429953 ) ) );

                return A * ( 1.0 + roughness * gOverPi );

            }

            vec3 BRDF_EON( const in vec3 lightDir, const in vec3 viewDir, const in vec3 normal, const in vec3 diffuseColor, const in float roughness ) {

                vec3 rho = clamp( diffuseColor, 0.0, 1.0 );

                if ( roughness <= EON_EPSILON ) return BRDF_Lambert( rho );

                float dotNL = saturate( dot( normal, lightDir ) );
                float dotNV = saturate( dot( normal, viewDir ) );
                float s = dot( lightDir, viewDir ) - dotNL * dotNV;
                float sOverT = ( s > 0.0 ) ? s / max( max( dotNL, dotNV ), EON_EPSILON ) : s;

                float A = 1.0 / ( 1.0 + ( 0.5 - 2.0 / ( 3.0 * PhysicalPI ) ) * roughness );
                vec3 singleScatter = rho * RECIPROCAL_PI * A * ( 1.0 + roughness * sOverT );

                float averageAlbedo = A * ( 1.0 + ( 2.0 / 3.0 - 28.0 / ( 15.0 * PhysicalPI ) ) * roughness );
                float albedoV = FON_DirectionalAlbedo( dotNV, roughness, A );
                float albedoL = FON_DirectionalAlbedo( dotNL, roughness, A );

                vec3 rhoMultiScatter = rho * rho * averageAlbedo / max( vec3( EON_EPSILON ), vec3( 1.0 ) - rho * ( 1.0 - averageAlbedo ) );
                vec3 multiScatter = rhoMultiScatter * RECIPROCAL_PI
                    * max( EON_EPSILON, 1.0 - albedoV )
                    * max( EON_EPSILON, 1.0 - albedoL )
                    / max( EON_EPSILON, 1.0 - averageAlbedo );

                return singleScatter + multiScatter;

            }

            vec3 EON_DirectionalAlbedo( const in vec3 diffuseColor, const in float roughness, const in float dotNV ) {

                vec3 rho = clamp( diffuseColor, 0.0, 1.0 );

                if ( roughness <= EON_EPSILON ) return rho;

                float A = 1.0 / ( 1.0 + ( 0.5 - 2.0 / ( 3.0 * PhysicalPI ) ) * roughness );
                float directionalAlbedo = FON_DirectionalAlbedo( dotNV, roughness, A );
                float averageAlbedo = A * ( 1.0 + ( 2.0 / 3.0 - 28.0 / ( 15.0 * PhysicalPI ) ) * roughness );
                vec3 rhoMultiScatter = rho * rho * averageAlbedo / max( vec3( EON_EPSILON ), vec3( 1.0 ) - rho * ( 1.0 - averageAlbedo ) );

                return rho * directionalAlbedo + rhoMultiScatter * ( 1.0 - directionalAlbedo );

            }

        #endif

        #if defined( USE_SHEEN )

        // https://github.com/google/filament/blob/master/shaders/src/brdf.fs
        float D_Charlie( float roughness, float dotNH ) {

            float alpha = pow2( roughness );

            // Estevez and Kulla 2017, "Production Friendly Microfacet Sheen BRDF"
            float invAlpha = 1.0 / alpha;
            float cos2h = dotNH * dotNH;
            float sin2h = max( 1.0 - cos2h, 0.0078125 ); // 2^(-14/2), so sin2h^2 > 0 in fp16

            return ( 2.0 + invAlpha ) * pow( sin2h, invAlpha * 0.5 ) / ( 2.0 * PhysicalPI );

        }

        // https://github.com/google/filament/blob/master/shaders/src/brdf.fs
        float V_Neubelt( float dotNV, float dotNL ) {

            // Neubelt and Pettineo 2013, "Crafting a Next-gen Material Pipeline for The Order: 1886"
            return saturate( 1.0 / ( 4.0 * ( dotNL + dotNV - dotNL * dotNV ) ) );

        }

        vec3 BRDF_Sheen( const in vec3 lightDir, const in vec3 viewDir, const in vec3 normal, vec3 sheenColor, const in float sheenRoughness ) {

            vec3 halfDir = normalize( lightDir + viewDir );

            float dotNL = saturate( dot( normal, lightDir ) );
            float dotNV = saturate( dot( normal, viewDir ) );
            float dotNH = saturate( dot( normal, halfDir ) );

            float D = D_Charlie( sheenRoughness, dotNH );
            float V = V_Neubelt( dotNV, dotNL );

            return sheenColor * ( D * V );

        }

        #endif

        // This is a curve-fit approximation to the "Charlie sheen" BRDF integrated over the hemisphere from
        // Estevez and Kulla 2017, "Production Friendly Microfacet Sheen BRDF".
        float IBLSheenBRDF( const in vec3 normal, const in vec3 viewDir, const in float roughness ) {

            float dotNV = saturate( dot( normal, viewDir ) );

            float r2 = roughness * roughness;
            float rInv = 1.0 / ( roughness + 0.1 );

            float a = -1.9362 + 1.0678 * roughness + 0.4573 * r2 - 0.8469 * rInv;
            float b = -0.6014 + 0.5538 * roughness - 0.4670 * r2 - 0.1255 * rInv;

            float DG = exp( a * dotNV + b );

            return saturate( DG );

        }
    """.trimIndent()

    val layersFragment = """
        #ifdef USE_SHEEN
        sheenColorFactor = sheenColor;
        sheenRoughnessFactor = sheenRoughness;
        #ifdef USE_SHEEN_COLORMAP
        sheenColorFactor *= texture( sheenColorMap, vSheenColorMapUv ).rgb;
        #endif
        #ifdef USE_SHEEN_ROUGHNESSMAP
        sheenRoughnessFactor *= texture( sheenRoughnessMap, vSheenRoughnessMapUv ).a;
        #endif
        sheenRoughnessFactor = clamp( sheenRoughnessFactor, 0.0001, 1.0 );
        #endif
        #ifdef USE_DIFFUSE_ROUGHNESS
        diffuseRoughnessFactor = diffuseRoughness;
        #ifdef USE_DIFFUSE_ROUGHNESSMAP
        diffuseRoughnessFactor *= texture( diffuseRoughnessMap, vDiffuseRoughnessMapUv ).r;
        #endif
        diffuseRoughnessFactor = saturate( diffuseRoughnessFactor );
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
        uniform float transmissionIor;
        #ifdef USE_DISPERSION
        uniform float dispersion;
        #endif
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

        vec4 sampleVolume( vec3 position, vec3 normal, vec3 viewDir, float roughness, float volumeThickness, float ior,
            out vec3 transmittance ) {
            transmittance = vec3( 1.0 );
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

            if ( !isinf( attenuationDistance ) && volumeThickness > 0.0 ) {
                transmittance = pow( max( attenuationColor, vec3( 1e-6 ) ), vec3( length( worldRay ) / attenuationDistance ) );
            }
            return transmitted;
        }

        vec4 getIBLVolumeRefraction( vec3 position, vec3 normal, vec3 viewDir, float roughness,
            vec3 baseColor, float metalnessFactor, float volumeThickness ) {
            vec3 transmittance;
            #ifdef USE_DISPERSION
            float halfSpread = ( transmissionIor - 1.0 ) * 0.025 * dispersion;
            vec3 iors = vec3( transmissionIor - halfSpread, transmissionIor, transmissionIor + halfSpread );
            vec4 transmitted = vec4( 0.0 );
            for ( int channel = 0; channel < 3; ++channel ) {
                vec3 channelTransmittance;
                vec4 sampleColor = sampleVolume( position, normal, viewDir, roughness, volumeThickness,
                    iors[channel], channelTransmittance );
                transmitted[channel] = sampleColor[channel];
                transmitted.a += sampleColor.a / 3.0;
                transmittance[channel] = channelTransmittance[channel];
            }
            #else
            vec4 transmitted = sampleVolume( position, normal, viewDir, roughness, volumeThickness,
                transmissionIor, transmittance );
            #endif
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
