package com.aitorgf.threekt.render.vulkan

/**
 * GLSL 4.50 sources of the built-in materials for Vulkan. They follow the chunks of the WebGL renderer's
 * `ShaderLib`, which condenses the Three.js `ShaderChunk`s, with the same `#define` switches and lighting
 * terms, but read their parameters from two std140 uniform blocks instead of loose uniforms, because Vulkan
 * has no default uniform block: [View] holds the camera, lights and fog of a view, and [Draw] the object and
 * material parameters of a draw. The renderer prepends `#version 450` and the defines.
 *
 * Vertex inputs use fixed locations: 0 `position`, 1 `normal`, 2 `uv`, 3 `color`, 4–7 `instanceMatrix` and
 * 8 `instanceColor`. Set 2 holds the material map at binding 0, the prefiltered environment cube at binding 1
 * and the DFG table of standard materials at binding 2.
 */
internal object VulkanShaderLib {
    const val MAX_DIRECTIONAL_LIGHTS = 8
    const val MAX_POINT_LIGHTS = 8
    const val MAX_SPOT_LIGHTS = 8
    const val MAX_HEMISPHERE_LIGHTS = 8
    const val MAX_SHADOW_VIEWS = 32

    const val LOCATION_POSITION = 0
    const val LOCATION_NORMAL = 1
    const val LOCATION_UV = 2
    const val LOCATION_COLOR = 3
    const val LOCATION_INSTANCE_MATRIX = 4
    const val LOCATION_INSTANCE_COLOR = 8

    /** Float offsets of the members of the view block. */
    object View {
        const val PROJECTION_MATRIX = 0
        const val VIEW_MATRIX = 16
        /** Camera position in world space; `w` is 1 for orthographic cameras. */
        const val CAMERA_POSITION = 32
        const val AMBIENT_LIGHT_COLOR = 36
        /** Number of directional, point, spot and hemisphere lights. */
        const val LIGHT_COUNTS = 40
        const val FOG_COLOR = 44
        /** Fog near, far and density. */
        const val FOG_PARAMETERS = 48
        const val DIRECTIONAL_LIGHTS = 52
        const val DIRECTIONAL_LIGHT_SIZE = 8
        const val POINT_LIGHTS = DIRECTIONAL_LIGHTS + MAX_DIRECTIONAL_LIGHTS * DIRECTIONAL_LIGHT_SIZE
        const val POINT_LIGHT_SIZE = 12
        const val SPOT_LIGHTS = POINT_LIGHTS + MAX_POINT_LIGHTS * POINT_LIGHT_SIZE
        const val SPOT_LIGHT_SIZE = 16
        const val HEMISPHERE_LIGHTS = SPOT_LIGHTS + MAX_SPOT_LIGHTS * SPOT_LIGHT_SIZE
        const val HEMISPHERE_LIGHT_SIZE = 12
        /**
         * Sign of the clip-space Y axis along the rows of the image: −1 for the frame, whose first row is its
         * top, and 1 for render targets, whose first row is their bottom.
         */
        const val RENDER_PARAMETERS = HEMISPHERE_LIGHTS + MAX_HEMISPHERE_LIGHTS * HEMISPHERE_LIGHT_SIZE
        /**
         * Shadow views: the matrix from view space to the clip space of the shadow camera, the atlas rectangle in
         * texels from its lower-left corner, and the bias, normal bias, radius and intensity of the shadow.
         */
        const val SHADOW_VIEWS = RENDER_PARAMETERS + 4
        const val SHADOW_VIEW_SIZE = 24
        const val SIZE = SHADOW_VIEWS + MAX_SHADOW_VIEWS * SHADOW_VIEW_SIZE
    }

    /** Float offsets of the members of the draw block. Three-by-three matrices fill the first three columns of a `mat4`. */
    object Draw {
        const val MODEL_MATRIX = 0
        const val MODEL_VIEW_MATRIX = 16
        const val NORMAL_MATRIX = 32
        const val MAP_TRANSFORM = 48
        /** Color and opacity. */
        const val DIFFUSE = 64
        const val EMISSIVE = 68
        /** Specular color and shininess. */
        const val SPECULAR = 72
        /** Alpha test, point size and point scale. */
        const val PARAMETERS = 76
        /** Roughness, metalness, dielectric F0 and dielectric specular intensity of `MeshStandardMaterial`. */
        const val PHYSICAL = 80
        /** Dielectric specular tint of `MeshStandardMaterial`. */
        const val DIELECTRIC_TINT = 84
        /** Inverse rotation of the environment. */
        const val ENV_MAP_ROTATION = 88
        /** Environment intensity, roughest environment level, reflectivity and refraction ratio. */
        const val ENVIRONMENT = 104
        const val SIZE = 108
    }

    private val uniformBlocks = """
        struct DirectionalLight {
            vec4 direction; // w: first shadow view, or -1
            vec4 color;
        };
        struct PointLight {
            vec4 position;
            vec4 color;
            vec4 parameters; // distance, decay, first shadow view or -1
        };
        struct SpotLight {
            vec4 position; // w: first shadow view, or -1
            vec4 direction;
            vec4 color;
            vec4 parameters; // distance, decay, coneCos, penumbraCos
        };
        struct HemisphereLight {
            vec4 direction;
            vec4 skyColor;
            vec4 groundColor;
        };
        struct ShadowView {
            mat4 matrix;
            vec4 viewport;
            vec4 params; // bias, normalBias, radius, intensity
        };

        layout( std140, set = 0, binding = 0 ) uniform ViewUniforms {
            mat4 projectionMatrix;
            mat4 viewMatrix;
            vec4 cameraPosition;
            vec4 ambientLightColor;
            vec4 lightCounts;
            vec4 fogColor;
            vec4 fogParameters;
            DirectionalLight directionalLights[ $MAX_DIRECTIONAL_LIGHTS ];
            PointLight pointLights[ $MAX_POINT_LIGHTS ];
            SpotLight spotLights[ $MAX_SPOT_LIGHTS ];
            HemisphereLight hemisphereLights[ $MAX_HEMISPHERE_LIGHTS ];
            vec4 renderParameters; // y sign of the image rows
            ShadowView shadowViews[ $MAX_SHADOW_VIEWS ];
        };

        layout( std140, set = 1, binding = 0 ) uniform DrawUniforms {
            mat4 modelMatrix;
            mat4 modelViewMatrix;
            mat4 normalMatrix;
            mat4 mapTransform;
            vec4 diffuse;
            vec4 emissive;
            vec4 specular;
            vec4 parameters; // alphaTest, size, scale
            vec4 physical; // roughness, metalness, dielectricF0, dielectricIntensity
            vec4 dielectricTint;
            mat4 envMapRotation;
            vec4 environment; // envMapIntensity, envMapMaxLod, reflectivity, refractionRatio
        };
    """.trimIndent()

    private val varyings = """
        VARYING vec3 vViewPosition;
        VARYING vec3 vNormal;
        VARYING vec2 vMapUv;
        VARYING vec4 vColor;
        VARYING float vFogDepth;
    """.trimIndent()

    private fun varyings(qualifier: String) = varyings.lineSequence()
        .mapIndexed { index, line -> line.replace("VARYING", "layout( location = $index ) $qualifier") }
        .joinToString("\n")

    /**
     * Vertex shader of every built-in material. Positions are transformed by the instance matrix, then by
     * the model-view and projection matrices; normals by the normal matrix, flipped for back-side materials.
     * Points set their size in pixels, attenuated with distance under a perspective projection when
     * `USE_SIZEATTENUATION` is defined.
     */
    val vertex = """
        |$uniformBlocks
        |
        |layout( location = $LOCATION_POSITION ) in vec3 position;
        |#ifdef USE_NORMAL
        |layout( location = $LOCATION_NORMAL ) in vec3 normal;
        |#endif
        |#ifdef USE_UV
        |layout( location = $LOCATION_UV ) in vec2 uv;
        |#endif
        |#ifdef USE_COLOR
        |// Three-component colors read 1.0 as their alpha.
        |layout( location = $LOCATION_COLOR ) in vec4 color;
        |#endif
        |#ifdef USE_INSTANCING
        |layout( location = $LOCATION_INSTANCE_MATRIX ) in mat4 instanceMatrix;
        |#endif
        |#ifdef USE_INSTANCING_COLOR
        |layout( location = $LOCATION_INSTANCE_COLOR ) in vec3 instanceColor;
        |#endif
        |
        |${varyings("out")}
        |
        |bool isPerspectiveMatrix( mat4 m ) {
        |    return m[ 2 ][ 3 ] == - 1.0;
        |}
        |
        |void main() {
        |    vMapUv = vec2( 0.0 );
        |    #if defined( USE_MAP ) && defined( USE_UV )
        |    vMapUv = ( mat3( mapTransform ) * vec3( uv, 1 ) ).xy;
        |    #endif
        |
        |    vColor = vec4( 1.0 );
        |    #ifdef USE_COLOR
        |    vColor *= color;
        |    #endif
        |    #ifdef USE_INSTANCING_COLOR
        |    vColor.xyz *= instanceColor.xyz;
        |    #endif
        |
        |    vNormal = vec3( 0.0, 0.0, 1.0 );
        |    #ifdef USE_NORMAL
        |    vec3 objectNormal = vec3( normal );
        |    #ifdef USE_INSTANCING
        |    mat3 im = mat3( instanceMatrix );
        |    objectNormal /= vec3( dot( im[ 0 ], im[ 0 ] ), dot( im[ 1 ], im[ 1 ] ), dot( im[ 2 ], im[ 2 ] ) );
        |    objectNormal = im * objectNormal;
        |    #endif
        |    vec3 transformedNormal = mat3( normalMatrix ) * objectNormal;
        |    #ifdef FLIP_SIDED
        |    transformedNormal = - transformedNormal;
        |    #endif
        |    vNormal = normalize( transformedNormal );
        |    #endif
        |
        |    vec3 transformed = vec3( position );
        |    vec4 mvPosition = vec4( transformed, 1.0 );
        |    #ifdef USE_INSTANCING
        |    mvPosition = instanceMatrix * mvPosition;
        |    #endif
        |    mvPosition = modelViewMatrix * mvPosition;
        |    gl_Position = projectionMatrix * mvPosition;
        |    vViewPosition = - mvPosition.xyz;
        |    vFogDepth = - mvPosition.z;
        |
        |    #ifdef USE_POINTS
        |    gl_PointSize = parameters.y;
        |    #ifdef USE_SIZEATTENUATION
        |    if ( isPerspectiveMatrix( projectionMatrix ) ) gl_PointSize *= ( parameters.z / - mvPosition.z );
        |    #endif
        |    #endif
        |}
    """.trimMargin()

    private val bsdfs = """
        #define RECIPROCAL_PI 0.3183098861837907
        #define saturate( a ) clamp( a, 0.0, 1.0 )
        float pow2( const in float x ) { return x * x; }
        float pow4( const in float x ) { float x2 = x * x; return x2 * x2; }

        vec3 F_Schlick( const in vec3 f0, const in float f90, const in float dotVH ) {
            float fresnel = exp2( ( - 5.55473 * dotVH - 6.98316 ) * dotVH );
            return f0 * ( 1.0 - fresnel ) + ( f90 * fresnel );
        }

        vec3 BRDF_Lambert( const in vec3 diffuseColor ) {
            return RECIPROCAL_PI * diffuseColor;
        }

        float D_BlinnPhong( const in float shininess, const in float dotNH ) {
            return RECIPROCAL_PI * ( shininess * 0.5 + 1.0 ) * pow( dotNH, shininess );
        }

        vec3 BRDF_BlinnPhong( const in vec3 lightDir, const in vec3 viewDir, const in vec3 normal, const in vec3 specularColor, const in float shininess ) {
            vec3 halfDir = normalize( lightDir + viewDir );
            float dotNH = saturate( dot( normal, halfDir ) );
            float dotVH = saturate( dot( viewDir, halfDir ) );
            vec3 F = F_Schlick( specularColor, 1.0, dotVH );
            float G = 0.25;
            float D = D_BlinnPhong( shininess, dotNH );
            return F * ( G * D );
        }

        float getDistanceAttenuation( const in float lightDistance, const in float cutoffDistance, const in float decayExponent ) {
            float distanceFalloff = 1.0 / max( pow( lightDistance, decayExponent ), 0.01 );
            if ( cutoffDistance > 0.0 ) {
                distanceFalloff *= pow2( saturate( 1.0 - pow4( lightDistance / cutoffDistance ) ) );
            }
            return distanceFalloff;
        }

        float getSpotAttenuation( float coneCos, float penumbraCos, float angleCos ) {
            return coneCos == penumbraCos ? step( coneCos, angleCos ) : smoothstep( coneCos, penumbraCos, angleCos );
        }

        #ifdef STANDARD
        vec3 specularColor;
        float specularIntensity;

        float V_GGX_SmithCorrelated( float alpha, float dotNL, float dotNV ) {
            float a2 = pow2( alpha );
            float gv = dotNL * sqrt( a2 + ( 1.0 - a2 ) * pow2( dotNV ) );
            float gl = dotNV * sqrt( a2 + ( 1.0 - a2 ) * pow2( dotNL ) );
            return 0.5 / max( gv + gl, 1e-6 );
        }

        float D_GGX( float alpha, float dotNH ) {
            float a2 = pow2( alpha );
            float denom = pow2( dotNH ) * ( a2 - 1.0 ) + 1.0;
            return RECIPROCAL_PI * a2 / pow2( denom );
        }

        vec3 BRDF_GGX_Physical( vec3 lightDir, vec3 viewDir, vec3 normal, vec3 baseColor, float perceptualRoughness, float metalnessFactor ) {
            vec3 halfDir = normalize( lightDir + viewDir );
            float dotNL = saturate( dot( normal, lightDir ) );
            float dotNV = saturate( dot( normal, viewDir ) );
            float dotNH = saturate( dot( normal, halfDir ) );
            float dotVH = saturate( dot( viewDir, halfDir ) );
            float alpha = pow2( perceptualRoughness );
            float f90 = mix( specularIntensity, 1.0, metalnessFactor );
            vec3 f0 = mix( specularColor, baseColor, metalnessFactor );
            vec3 F = F_Schlick( f0, f90, dotVH );
            float visibility = V_GGX_SmithCorrelated( alpha, dotNL, dotNV );
            float distribution = D_GGX( alpha, dotNH );
            return F * ( visibility * distribution );
        }
        #endif

        /**
         * Adds the light that reaches the surface from one direct light: GGX specular and Fresnel-weighted Lambert
         * diffuse for `STANDARD`, as `RE_Direct_Physical`, and otherwise Lambert diffuse with optional Blinn-Phong.
         */
        void RE_Direct(
            vec3 irradiance, vec3 lightDir, vec3 viewDir, vec3 normal, vec3 baseColor, float specularStrength,
            float perceptualRoughness, float metalnessFactor, inout vec3 directDiffuse, inout vec3 directSpecular
        ) {
            #ifdef STANDARD
            vec3 halfDir = normalize( lightDir + viewDir );
            float dotVH = saturate( dot( viewDir, halfDir ) );
            float f90 = mix( specularIntensity, 1.0, metalnessFactor );
            directSpecular += irradiance * BRDF_GGX_Physical( lightDir, viewDir, normal, baseColor, perceptualRoughness, metalnessFactor );
            vec3 diffuseFresnel = F_Schlick( specularColor, f90, dotVH );
            directDiffuse += irradiance * BRDF_Lambert( baseColor ) * ( 1.0 - metalnessFactor ) * ( 1.0 - diffuseFresnel );
            #else
            directDiffuse += irradiance * BRDF_Lambert( baseColor );
            #ifdef USE_SPECULAR
            directSpecular += irradiance * BRDF_BlinnPhong( lightDir, viewDir, normal, specular.rgb, specular.w ) * specularStrength;
            #endif
            #endif
        }

        vec3 getHemisphereLightIrradiance( const in HemisphereLight light, const in vec3 normal ) {
            float dotNL = dot( normal, light.direction.xyz );
            float hemiDiffuseWeight = 0.5 * dotNL + 0.5;
            return mix( light.groundColor.rgb, light.skyColor.rgb, hemiDiffuseWeight );
        }
    """.trimIndent()

    /**
     * Visibility of a light from the shadow atlas, as `shadowMapParsFragment` in the WebGL renderer: the first
     * of [viewCount] views (six for point lights) that contains the fragment is compared with the stored depth
     * once, with a 3 × 3 percentage-closer filter for `SHADOWMAP_TYPE_PCF`, with a blocker search and a
     * penumbra-sized filter for `SHADOWMAP_TYPE_PCSS`, or with the Chebyshev bound of the filtered depth moments
     * of the color atlas for `SHADOWMAP_TYPE_VSM`.
     */
    private val shadowMapPars = """
        #ifdef USE_SHADOWMAP
        float getShadow( int firstView, int viewCount, vec3 position, vec3 normal ) {
            if ( firstView < 0 ) return 1.0;
            vec2 atlasSize = vec2( textureSize( shadowAtlas, 0 ) );
            for ( int face = 0; face < viewCount; ++face ) {
                ShadowView shadow = shadowViews[ firstView + face ];
                vec4 projected = shadow.matrix * vec4( position + normal * shadow.params.y, 1.0 );
                if ( projected.w <= 0.0 ) continue;
                vec3 coord = projected.xyz / projected.w * 0.5 + 0.5;
                if ( any( lessThan( coord, vec3( 0.0 ) ) ) || any( greaterThan( coord, vec3( 1.0 ) ) ) ) continue;
                vec2 pixel = shadow.viewport.xy + coord.xy * shadow.viewport.zw;
                vec2 low = shadow.viewport.xy + 0.5;
                vec2 high = shadow.viewport.xy + shadow.viewport.zw - 0.5;
                float depth = coord.z + shadow.params.x;
                #if defined( SHADOWMAP_TYPE_VSM )
                vec2 distribution = texture( shadowAtlas, clamp( pixel, low, high ) / atlasSize ).rg;
                float distanceFromMean = depth - distribution.x;
                float variance = max( pow2( distribution.y ), 0.0000001 );
                float probability = variance / ( variance + distanceFromMean * distanceFromMean );
                float lit = distanceFromMean <= 0.0 ? 1.0 : saturate( ( probability - 0.3 ) / 0.65 );
                #elif defined( SHADOWMAP_TYPE_PCSS )
                // Blocker search followed by a penumbra-sized percentage-closer filter.
                float blockerDepth = 0.0;
                float blockers = 0.0;
                float lightRadius = max( shadow.params.z, 1.0 );
                float searchRadius = lightRadius * 0.5;
                for ( int y = -2; y <= 2; ++y ) {
                    for ( int x = -2; x <= 2; ++x ) {
                        vec2 tap = clamp( pixel + vec2( x, y ) * searchRadius, low, high );
                        float storedDepth = texture( shadowAtlas, tap / atlasSize ).r;
                        if ( storedDepth < depth ) {
                            blockerDepth += storedDepth;
                            blockers += 1.0;
                        }
                    }
                }
                float lit = 1.0;
                if ( blockers > 0.0 ) {
                    float averageBlocker = blockerDepth / blockers;
                    float penumbra = ( depth - averageBlocker ) / max( averageBlocker, 0.001 );
                    float radius = clamp( penumbra * lightRadius * 2.0, 0.5, 48.0 );
                    lit = 0.0;
                    for ( int y = -2; y <= 2; ++y ) {
                        for ( int x = -2; x <= 2; ++x ) {
                            vec2 tap = clamp( pixel + vec2( x, y ) * radius, low, high );
                            lit += step( depth, texture( shadowAtlas, tap / atlasSize ).r );
                        }
                    }
                    lit /= 25.0;
                }
                #elif defined( SHADOWMAP_TYPE_PCF )
                float lit = 0.0;
                for ( int y = -1; y <= 1; ++y ) {
                    for ( int x = -1; x <= 1; ++x ) {
                        vec2 tap = clamp( pixel + vec2( x, y ) * shadow.params.z, low, high );
                        lit += step( depth, texture( shadowAtlas, tap / atlasSize ).r );
                    }
                }
                lit /= 9.0;
                #else
                float lit = step( depth, texture( shadowAtlas, clamp( pixel, low, high ) / atlasSize ).r );
                #endif
                return mix( 1.0, lit, shadow.params.w );
            }
            return 1.0;
        }
        #endif
    """.trimIndent()

    /**
     * Image-based light of standard materials from a prefiltered environment, as `envmap_physical_pars_fragment`
     * in the WebGL renderer without the anisotropy, retroreflection, iridescence, sheen and diffuse roughness
     * terms: diffuse irradiance from the roughest level, and specular radiance from the level of the surface
     * roughness weighted by the DFG table with multiple scattering.
     */
    private val environmentPhysicalPars = """
        #if defined( STANDARD ) && defined( ENVMAP_TYPE_PMREM )
        vec3 getIBLIrradiance( vec3 normal ) {
            vec3 worldNormal = normalize( normal * mat3( viewMatrix ) );
            return textureLod( envMap, mat3( envMapRotation ) * worldNormal, environment.y ).rgb * environment.x;
        }

        vec3 getIBLRadiance( vec3 viewDir, vec3 normal, float roughness ) {
            vec3 reflectVec = reflect( -viewDir, normal );
            reflectVec = normalize( mix( reflectVec, normal, pow4( roughness ) ) );
            reflectVec = normalize( reflectVec * mat3( viewMatrix ) );
            float mip = ( 1.0 - pow2( 1.0 - roughness ) ) * environment.y;
            return textureLod( envMap, mat3( envMapRotation ) * reflectVec, mip ).rgb * environment.x;
        }

        void computeMultiscattering( vec2 fab, vec3 f0, float f90, out vec3 singleScatter, out vec3 multiScatter ) {
            singleScatter = f0 * fab.x + f90 * fab.y;
            float Ems = 1.0 - ( fab.x + fab.y );
            vec3 Favg = f0 + ( 1.0 - f0 ) * 0.047619;
            multiScatter = singleScatter * Favg / ( 1.0 - Ems * Favg ) * Ems;
        }

        void RE_IndirectSpecular_Physical(
            vec3 normal, vec3 viewDir, vec3 baseColor, float roughness, float metalnessFactor,
            inout vec3 indirectDiffuse, inout vec3 indirectSpecular
        ) {
            vec3 irradiance = getIBLIrradiance( normal );
            vec3 radiance = getIBLRadiance( viewDir, normal, roughness );
            float dotNV = saturate( dot( normal, viewDir ) );
            vec2 fab = texture( dfgLUT, vec2( roughness, dotNV ) ).rg;
            float f90 = mix( specularIntensity, 1.0, metalnessFactor );
            vec3 singleDielectric, multiDielectric, singleMetallic, multiMetallic;
            computeMultiscattering( fab, specularColor, f90, singleDielectric, multiDielectric );
            computeMultiscattering( fab, baseColor, f90, singleMetallic, multiMetallic );
            vec3 singleScatter = mix( singleDielectric, singleMetallic, metalnessFactor );
            vec3 multiScatter = mix( multiDielectric, multiMetallic, metalnessFactor );
            vec3 diffuse = baseColor * ( 1.0 - metalnessFactor ) * ( 1.0 - singleDielectric - multiDielectric );
            indirectSpecular += radiance * singleScatter + irradiance * multiScatter;
            indirectDiffuse += irradiance * diffuse;
        }
        #endif
    """.trimIndent()

    /**
     * Reflection or refraction of the environment for `MeshBasicMaterial`, `MeshLambertMaterial` and
     * `MeshPhongMaterial`, as the legacy environment of the WebGL renderer, which samples the sharpest level of
     * the prefiltered cube. `ENVMAP_COMBINE` is the ordinal of the material's `CombineOperation`.
     */
    private val legacyEnvironmentPars = """
        #ifdef USE_LEGACY_ENVMAP
        vec3 applyLegacyEnvironment( vec3 color, vec3 normal, vec3 viewPosition, float weight ) {
            vec3 incident = ( cameraPosition.w == 1.0 ) ? vec3( 0.0, 0.0, -1.0 ) : normalize( -viewPosition );
            #ifdef ENVMAP_REFRACTION
            vec3 direction = refract( incident, normal, environment.w );
            #else
            vec3 direction = reflect( incident, normal );
            #endif
            direction = direction * mat3( viewMatrix );
            vec3 env = textureLod( envMap, mat3( envMapRotation ) * direction, 0.0 ).rgb * environment.x;
            float strength = weight * environment.z;
            #if ENVMAP_COMBINE == 0
            return mix( color, color * env, strength );
            #elif ENVMAP_COMBINE == 1
            return mix( color, env, strength );
            #else
            return color + env * strength;
            #endif
        }
        #endif
    """.trimIndent()

    /**
     * Direct and indirect light, as `lights_fragment` in the WebGL renderer: Lambert diffuse with Blinn-Phong
     * specular for `USE_SPECULAR`, or the metallic-roughness model of `MeshStandardMaterial` for `STANDARD`, whose
     * roughness is widened by the screen-space variation of the normal. Expects `normal`, `diffuseColor` and
     * `specularStrength`.
     */
    private val lightsFragment = """
        vec3 geometryPosition = - vViewPosition;
        vec3 geometryNormal = normal;
        vec3 geometryViewDir = ( cameraPosition.w == 1.0 ) ? vec3( 0, 0, 1 ) : normalize( vViewPosition );
        float perceptualRoughness = 1.0;
        float metalnessFactor = 0.0;
        #ifdef STANDARD
        vec3 dxy = max( abs( dFdx( normal ) ), abs( dFdy( normal ) ) );
        float geometryRoughness = max( max( dxy.x, dxy.y ), dxy.z );
        metalnessFactor = physical.y;
        perceptualRoughness = min( max( physical.x, 0.045 ) + geometryRoughness, 1.0 );
        specularIntensity = physical.w;
        specularColor = min( physical.z * dielectricTint.rgb, vec3( 1.0 ) ) * specularIntensity;
        #endif

        vec3 directDiffuse = vec3( 0.0 );
        vec3 directSpecular = vec3( 0.0 );
        vec3 indirectDiffuse = vec3( 0.0 );

        for ( int i = 0; i < int( lightCounts.y ); i ++ ) {
            vec3 lVector = pointLights[ i ].position.xyz - geometryPosition;
            vec3 lightDirection = normalize( lVector );
            vec3 lightColor = pointLights[ i ].color.rgb * getDistanceAttenuation( length( lVector ), pointLights[ i ].parameters.x, pointLights[ i ].parameters.y );
            float dotNL = saturate( dot( geometryNormal, lightDirection ) );
            vec3 irradiance = dotNL * lightColor;
            #ifdef USE_SHADOWMAP
            irradiance *= getShadow( int( pointLights[ i ].parameters.z ), 6, geometryPosition, geometryNormal );
            #endif
            RE_Direct( irradiance, lightDirection, geometryViewDir, geometryNormal, diffuseColor.rgb, specularStrength, perceptualRoughness, metalnessFactor, directDiffuse, directSpecular );
        }

        for ( int i = 0; i < int( lightCounts.z ); i ++ ) {
            SpotLight light = spotLights[ i ];
            vec3 lVector = light.position.xyz - geometryPosition;
            vec3 lightDirection = normalize( lVector );
            float angleCos = dot( lightDirection, light.direction.xyz );
            float spotAttenuation = getSpotAttenuation( light.parameters.z, light.parameters.w, angleCos );
            vec3 lightColor = light.color.rgb * spotAttenuation * getDistanceAttenuation( length( lVector ), light.parameters.x, light.parameters.y );
            float dotNL = saturate( dot( geometryNormal, lightDirection ) );
            vec3 irradiance = dotNL * lightColor;
            #ifdef USE_SHADOWMAP
            irradiance *= getShadow( int( light.position.w ), 1, geometryPosition, geometryNormal );
            #endif
            RE_Direct( irradiance, lightDirection, geometryViewDir, geometryNormal, diffuseColor.rgb, specularStrength, perceptualRoughness, metalnessFactor, directDiffuse, directSpecular );
        }

        for ( int i = 0; i < int( lightCounts.x ); i ++ ) {
            vec3 lightDirection = directionalLights[ i ].direction.xyz;
            float dotNL = saturate( dot( geometryNormal, lightDirection ) );
            vec3 irradiance = dotNL * directionalLights[ i ].color.rgb;
            #ifdef USE_SHADOWMAP
            irradiance *= getShadow( int( directionalLights[ i ].direction.w ), 1, geometryPosition, geometryNormal );
            #endif
            RE_Direct( irradiance, lightDirection, geometryViewDir, geometryNormal, diffuseColor.rgb, specularStrength, perceptualRoughness, metalnessFactor, directDiffuse, directSpecular );
        }

        vec3 irradiance = ambientLightColor.rgb;
        for ( int i = 0; i < int( lightCounts.w ); i ++ ) {
            irradiance += getHemisphereLightIrradiance( hemisphereLights[ i ], geometryNormal );
        }
        #ifdef STANDARD
        indirectDiffuse += irradiance * BRDF_Lambert( diffuseColor.rgb * ( 1.0 - metalnessFactor ) ) * ( 1.0 - specularColor );
        #else
        indirectDiffuse += irradiance * BRDF_Lambert( diffuseColor.rgb );
        #endif
    """.trimIndent()

    /**
     * Surface normal in view space. Flat shading derives it from screen-space derivatives; the rows of the frame
     * run against the clip-space Y axis, so the vertical derivative takes the sign in `renderParameters.x` to
     * match the OpenGL result.
     */
    private val normalFragment = """
        float faceDirection = gl_FrontFacing ? 1.0 : - 1.0;
        #ifdef FLAT_SHADED
        vec3 fdx = dFdx( vViewPosition );
        vec3 fdy = dFdy( vViewPosition ) * renderParameters.x;
        vec3 normal = normalize( cross( fdx, fdy ) );
        #else
        vec3 normal = normalize( vNormal );
        #ifdef DOUBLE_SIDED
        normal *= faceDirection;
        #endif
        #endif
    """.trimIndent()

    /**
     * Writes the color with full alpha for opaque materials, encodes it as sRGB, blends in the fog, and
     * premultiplies the alpha when requested, in the order Three.js uses.
     */
    private val outputFragment = """
        #ifdef USE_ALPHATEST
        if ( diffuseColor.a < parameters.x ) discard;
        #endif
        #ifdef OPAQUE
        diffuseColor.a = 1.0;
        #endif

        pc_fragColor = vec4( outgoingLight, diffuseColor.a );
        #ifndef LINEAR_OUTPUT
        pc_fragColor = sRGBTransferOETF( pc_fragColor );
        #endif

        #ifdef USE_FOG
        #ifdef FOG_EXP2
        float fogDensity = fogParameters.z;
        float fogFactor = 1.0 - exp( - fogDensity * fogDensity * vFogDepth * vFogDepth );
        #else
        float fogFactor = smoothstep( fogParameters.x, fogParameters.y, vFogDepth );
        #endif
        pc_fragColor.rgb = mix( pc_fragColor.rgb, fogColor.rgb, fogFactor );
        #endif

        #ifdef PREMULTIPLIED_ALPHA
        pc_fragColor.rgb *= pc_fragColor.a;
        #endif
    """.trimIndent()

    /**
     * Fragment shader of every built-in material. `MATERIAL_NORMAL` shows the normal, `USE_LIGHTS` lights the
     * surface like `MeshLambertMaterial`, adding Blinn-Phong highlights with `USE_SPECULAR` like
     * `MeshPhongMaterial` or using the metallic-roughness model with `STANDARD` like `MeshStandardMaterial`, and
     * otherwise the color is unlit like `MeshBasicMaterial`, `LineBasicMaterial` and `PointsMaterial`. Standard
     * materials add image-based light with `ENVMAP_TYPE_PMREM`, and the other mesh materials reflect or refract
     * the environment with `USE_LEGACY_ENVMAP`. Points sample the map across each point through `gl_PointCoord`.
     * With `USE_SHADOWMAP`, lights are attenuated by the shadow atlas of binding 3. `DEPTH_ONLY` writes the depth
     * of `MeshDepthMaterial` and of shadow casters, and `SHADOW_MATERIAL` shows only the shadows received, as
     * `ShadowMaterial`.
     */
    val fragment = """
        |$uniformBlocks
        |
        |layout( set = 2, binding = 0 ) uniform sampler2D map;
        |layout( set = 2, binding = 1 ) uniform samplerCube envMap;
        |layout( set = 2, binding = 2 ) uniform sampler2D dfgLUT;
        |layout( set = 2, binding = 3 ) uniform sampler2D shadowAtlas;
        |
        |${varyings("in")}
        |
        |layout( location = 0 ) out vec4 pc_fragColor;
        |
        |vec4 sRGBTransferOETF( in vec4 value ) {
        |    return vec4( mix( pow( value.rgb, vec3( 0.41666 ) ) * 1.055 - vec3( 0.055 ), value.rgb * 12.92, vec3( lessThanEqual( value.rgb, vec3( 0.0031308 ) ) ) ), value.a );
        |}
        |
        |$bsdfs
        |
        |$shadowMapPars
        |
        |$environmentPhysicalPars
        |
        |$legacyEnvironmentPars
        |
        |void main() {
        |    #if defined( DEPTH_ONLY )
        |    // MeshDepthMaterial with basic packing, and the depth of shadow casters.
        |    vec4 diffuseColor = vec4( 1.0, 1.0, 1.0, diffuse.a );
        |    #ifdef USE_MAP
        |    diffuseColor *= texture( map, vMapUv );
        |    #endif
        |    #ifdef USE_ALPHATEST
        |    if ( diffuseColor.a < parameters.x ) discard;
        |    #endif
        |    pc_fragColor = vec4( vec3( 1.0 - gl_FragCoord.z ), diffuseColor.a );
        |    #elif defined( SHADOW_MATERIAL )
        |    $normalFragment
        |    float shadow = 1.0;
        |    #ifdef USE_SHADOWMAP
        |    vec3 shadowPosition = - vViewPosition;
        |    for ( int i = 0; i < int( lightCounts.x ); i ++ ) {
        |        shadow *= getShadow( int( directionalLights[ i ].direction.w ), 1, shadowPosition, normal );
        |    }
        |    for ( int i = 0; i < int( lightCounts.z ); i ++ ) {
        |        shadow *= getShadow( int( spotLights[ i ].position.w ), 1, shadowPosition, normal );
        |    }
        |    for ( int i = 0; i < int( lightCounts.y ); i ++ ) {
        |        shadow *= getShadow( int( pointLights[ i ].parameters.z ), 6, shadowPosition, normal );
        |    }
        |    #endif
        |    vec4 diffuseColor = vec4( diffuse.rgb, diffuse.a * ( 1.0 - shadow ) );
        |    vec3 outgoingLight = diffuse.rgb;
        |    $outputFragment
        |    #elif defined( MATERIAL_NORMAL )
        |    vec4 diffuseColor = vec4( 0.0, 0.0, 0.0, diffuse.a );
        |    $normalFragment
        |    pc_fragColor = vec4( normalize( normal ) * 0.5 + 0.5, diffuseColor.a );
        |    #ifdef OPAQUE
        |    pc_fragColor.a = 1.0;
        |    #endif
        |    #else
        |    vec4 diffuseColor = diffuse;
        |
        |    #ifdef USE_MAP
        |    #ifdef USE_POINTS
        |    // gl_PointCoord.y grows along the image rows; turn it into the texture V of the WebGL renderer.
        |    float pointV = 0.5 + renderParameters.x * ( gl_PointCoord.y - 0.5 );
        |    vec2 uv = ( mat3( mapTransform ) * vec3( gl_PointCoord.x, pointV, 1 ) ).xy;
        |    diffuseColor *= texture( map, uv );
        |    #else
        |    diffuseColor *= texture( map, vMapUv );
        |    #endif
        |    #endif
        |
        |    #if defined( USE_COLOR ) || defined( USE_INSTANCING_COLOR )
        |    diffuseColor *= vColor;
        |    #endif
        |
        |    #ifdef USE_LIGHTS
        |    vec3 totalEmissiveRadiance = emissive.rgb;
        |    float specularStrength = 1.0;
        |    $normalFragment
        |    $lightsFragment
        |    vec3 indirectSpecular = vec3( 0.0 );
        |    #if defined( STANDARD ) && defined( ENVMAP_TYPE_PMREM )
        |    RE_IndirectSpecular_Physical(
        |        geometryNormal, geometryViewDir, diffuseColor.rgb, perceptualRoughness, metalnessFactor,
        |        indirectDiffuse, indirectSpecular
        |    );
        |    #endif
        |    vec3 outgoingLight = directDiffuse + indirectDiffuse + directSpecular + indirectSpecular + totalEmissiveRadiance;
        |    #ifdef USE_LEGACY_ENVMAP
        |    outgoingLight = applyLegacyEnvironment( outgoingLight, normal, vViewPosition, specularStrength );
        |    #endif
        |    #else
        |    vec3 outgoingLight = diffuseColor.rgb;
        |    #ifdef USE_LEGACY_ENVMAP
        |    vec3 envNormal = normalize( vNormal );
        |    #ifdef DOUBLE_SIDED
        |    envNormal *= gl_FrontFacing ? 1.0 : -1.0;
        |    #endif
        |    outgoingLight = applyLegacyEnvironment( outgoingLight, envNormal, vViewPosition, 1.0 );
        |    #endif
        |    #endif
        |
        |    $outputFragment
        |    #endif
        |}
    """.trimMargin()

    /** Prepends the GLSL version and one `#define` per entry of [defines] to [body]. */
    fun assemble(body: String, defines: Collection<String>): String = buildString {
        append("#version 450\n")
        for (define in defines) append("#define ").append(define).append('\n')
        append(body)
    }
}
