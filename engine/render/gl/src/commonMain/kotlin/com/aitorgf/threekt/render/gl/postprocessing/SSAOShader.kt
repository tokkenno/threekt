package com.aitorgf.threekt.render.gl.postprocessing

/** View-space hemisphere sampling and box blur used by [SSAOPass]. */
internal object SSAOShader {
    const val vertex = """
        varying vec2 vUv;
        void main() {
            vUv = uv;
            gl_Position = vec4(position.xy, 0.0, 1.0);
        }
    """

    const val depthFunctions = """
        uniform highp sampler2D tDepth;
        uniform mat4 cameraInverseProjectionMatrix;
        uniform float cameraNear;
        uniform float cameraFar;
        uniform float reversedDepth;
        varying vec2 vUv;

        vec3 viewPosition(vec2 uv, float depth) {
            float clipDepth = reversedDepth > 0.0 ? depth : depth * 2.0 - 1.0;
            vec4 view = cameraInverseProjectionMatrix * vec4(uv * 2.0 - 1.0, clipDepth, 1.0);
            return view.xyz / view.w;
        }

        float linearDepth(float viewZ) {
            return (-viewZ - cameraNear) / (cameraFar - cameraNear);
        }
    """

    const val occlusion = depthFunctions + """
        uniform highp sampler2D tNormal;
        uniform sampler2D tNoise;
        uniform vec3 kernel[KERNEL_SIZE];
        uniform vec2 resolution;
        uniform mat4 cameraProjectionMatrix;
        uniform float kernelRadius;
        uniform float minDistance;
        uniform float maxDistance;

        void main() {
            float depth = texture2D(tDepth, vUv).r;
            if (depth == 1.0 - reversedDepth) {
                gl_FragColor = vec4(1.0);
                return;
            }

            vec3 position = viewPosition(vUv, depth);
            vec3 normal = normalize(texture2D(tNormal, vUv).rgb * 2.0 - 1.0);
            vec3 random = vec3(texture2D(tNoise, vUv * resolution / 4.0).r);
            vec3 tangent = normalize(random - normal * dot(random, normal));
            mat3 basis = mat3(tangent, cross(normal, tangent), normal);

            float occlusion = 0.0;
            for (int i = 0; i < KERNEL_SIZE; ++i) {
                vec3 samplePoint = position + basis * kernel[i] * kernelRadius;
                vec4 projected = cameraProjectionMatrix * vec4(samplePoint, 1.0);
                vec2 uv = projected.xy / projected.w * 0.5 + 0.5;
                float otherDepth = texture2D(tDepth, uv).r;
                float delta = linearDepth(samplePoint.z) - linearDepth(viewPosition(uv, otherDepth).z);
                if (delta > minDistance && delta < maxDistance) occlusion += 1.0;
            }

            gl_FragColor = vec4(vec3(1.0 - occlusion / float(KERNEL_SIZE)), 1.0);
        }
    """

    const val depth = depthFunctions + """
        void main() {
            float depth = texture2D(tDepth, vUv).r;
            gl_FragColor = vec4(vec3(1.0 - linearDepth(viewPosition(vUv, depth).z)), 1.0);
        }
    """

    const val blur = """
        uniform sampler2D tDiffuse;
        uniform vec2 resolution;
        varying vec2 vUv;

        void main() {
            float sum = 0.0;
            for (int i = -2; i <= 2; ++i) {
                for (int j = -2; j <= 2; ++j) {
                    vec2 offset = vec2(float(i), float(j)) / resolution;
                    sum += texture2D(tDiffuse, vUv + offset).r;
                }
            }
            gl_FragColor = vec4(vec3(sum / 25.0), 1.0);
        }
    """

    const val copy = """
        uniform sampler2D tDiffuse;
        uniform sampler2D tOcclusion;
        uniform float composite;
        uniform float outputSRGB;
        varying vec2 vUv;

        void main() {
            vec4 color = texture2D(tDiffuse, vUv);
            if (composite > 0.0) color.rgb *= texture2D(tOcclusion, vUv).r;
            if (outputSRGB > 0.0) {
                vec3 linear = max(color.rgb, vec3(0.0));
                color.rgb = mix(12.92 * linear, 1.055 * pow(linear, vec3(1.0 / 2.4)) - 0.055,
                    step(vec3(0.0031308), linear));
            }
            gl_FragColor = color;
        }
    """
}
