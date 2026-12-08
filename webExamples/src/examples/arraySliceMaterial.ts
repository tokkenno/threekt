import {Side, type Texture, Uniform, Uniforms} from 'threekt';
import {GLSLVersion, RawShaderMaterial} from 'threekt/render-gl';

export function arraySliceMaterial(layer: Uniform, grayscale: boolean, texture?: Texture) {
    const uniforms = new Uniforms().set("layer", layer);
    if (texture) uniforms.set("layers", new Uniform(texture));
    const material = new RawShaderMaterial(`
        in vec3 position;
        in vec2 uv;
        uniform mat4 projectionMatrix, modelViewMatrix;
        out vec2 coordinates;
        void main() {
            coordinates = uv;
            gl_Position = projectionMatrix * modelViewMatrix * vec4(position, 1.0);
        }
    `, `
        precision highp float;
        precision highp sampler2DArray;
        uniform sampler2DArray layers;
        uniform float layer;
        in vec2 coordinates;
        out vec4 color;
        void main() {
            vec4 value = texture(layers, vec3(coordinates, layer));
            color = ${grayscale ? 'vec4(value.rrr * 1.5, 1.0)' : 'value'};
        }
    `, uniforms);
    material.glslVersion = GLSLVersion.GLSL3;
    material.side = Side.Double;
    return material;
}
