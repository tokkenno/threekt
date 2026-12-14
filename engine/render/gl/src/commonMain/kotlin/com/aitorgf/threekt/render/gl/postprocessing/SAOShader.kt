package com.aitorgf.threekt.render.gl.postprocessing

/** Spiral sampling from Three.js SAOShader and its separable depth-limited Gaussian blur. */
internal object SAOShader {
    const val occlusion = SSAOShader.depthFunctions + """
        uniform sampler2D tNormal;
        uniform vec2 size;
        uniform float kernelRadius;
        uniform float minResolution;
        uniform float scale;
        uniform float bias;
        uniform float intensity;
        const int NUM_SAMPLES = 7;
        const float ANGLE_STEP = 6.28318530718 * 4.0 / float(NUM_SAMPLES);

        float randomAngle(vec2 uv) {
            return fract(sin(mod(dot(uv, vec2(12.9898, 78.233)), 3.14159265359)) * 43758.5453) * 6.28318530718;
        }

        void main() {
            float depth = texture2D(tDepth, vUv).r;
            if (abs(depth - (1.0 - reversedDepth)) < 0.000001) {
                gl_FragColor = vec4(1.0);
                return;
            }

            vec3 center = viewPosition(vUv, depth);
            vec3 normal = normalize(texture2D(tNormal, vUv).rgb * 2.0 - 1.0);
            float angle = randomAngle(vUv);
            vec2 stepRadius = vec2(kernelRadius / float(NUM_SAMPLES)) / size;
            float occlusion = 0.0;
            float samples = 0.0;
            for (int i = 0; i < NUM_SAMPLES; ++i) {
                vec2 uv = vUv + vec2(cos(angle), sin(angle)) * stepRadius * float(i + 1);
                angle += ANGLE_STEP;
                float sampleDepth = texture2D(tDepth, uv).r;
                if (abs(sampleDepth - (1.0 - reversedDepth)) < 0.000001) continue;
                vec3 delta = viewPosition(uv, sampleDepth) - center;
                float distance = max(scale / cameraFar * length(delta), 0.000001);
                occlusion += max(0.0, (dot(normal, delta) - minResolution * cameraFar) / distance - bias)
                    / (1.0 + distance * distance);
                samples += 1.0;
            }
            gl_FragColor = vec4(vec3(1.0 - occlusion * intensity / max(samples, 1.0)), 1.0);
        }
    """

    const val blur = SSAOShader.depthFunctions + """
        uniform sampler2D tDiffuse;
        uniform vec2 filterStep;
        uniform int blurRadius;
        uniform float stdDev;
        uniform float depthCutoff;

        void main() {
            float rawDepth = texture2D(tDepth, vUv).r;
            if (abs(rawDepth - (1.0 - reversedDepth)) < 0.000001) {
                gl_FragColor = vec4(1.0);
                return;
            }
            float center = viewPosition(vUv, rawDepth).z;
            float sum = texture2D(tDiffuse, vUv).r;
            float total = 1.0;
            for (int side = -1; side <= 1; side += 2) {
                for (int i = 1; i <= blurRadius; ++i) {
                    vec2 uv = vUv + filterStep * float(side * i);
                    float sampleDepth = texture2D(tDepth, uv).r;
                    float viewZ = viewPosition(uv, sampleDepth).z;
                    if (abs(viewZ - center) > depthCutoff * (cameraFar - cameraNear)) break;
                    float x = float(i) / stdDev;
                    float weight = exp(-0.5 * x * x);
                    sum += texture2D(tDiffuse, uv).r * weight;
                    total += weight;
                }
            }
            gl_FragColor = vec4(vec3(sum / total), 1.0);
        }
    """
}
