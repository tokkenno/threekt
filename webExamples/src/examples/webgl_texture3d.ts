import {Mesh, Side, Uniform, Uniforms} from 'threekt';
import {BoxGeometry} from 'threekt/geometry';
import {GLSLVersion, RawShaderMaterial} from 'threekt/render-gl';
import stent from './assets/gallery-20/stent.nrrd?url';
import {addRange, addSelect, examplePanel} from './exampleControls';
import {orbitExample} from './orbitExample';
import vertex from './shaders/volume-perlin.vertex.glsl?raw';
import {volumeTexture} from './volumeTexture';

export async function createExample(canvas: HTMLCanvasElement) {
    const response = await fetch(stent);
    if (!response.ok) throw new Error('Could not load the stent scan.');
    const file = new Uint8Array(await response.arrayBuffer());
    const header = file.findIndex((byte, i) => byte === 10 && file[i + 1] === 10);
    if (header < 0) throw new Error('Invalid stent NRRD header.');
    const stream = new Blob([file.subarray(header + 2)]).stream().pipeThrough(new DecompressionStream('gzip'));
    const voxels = new Float32Array(await new Response(stream).arrayBuffer());
    if (voxels.length !== 128 * 128 * 256) throw new Error('Unexpected stent scan dimensions.');
    const view = orbitExample(canvas, [1.5, 0.6, 1.5], [0, 0, 0], 38);
    const texture = volumeTexture(canvas, 128, 128, 256, voxels);
    const threshold = new Uniform(0.15), mode = new Uniform(1), colormap = new Uniform(1);
    const low = new Uniform(0), high = new Uniform(1);
    const camera = new Uniform(view.camera.position);
    const material = new RawShaderMaterial(vertex, `
        precision highp float;
        precision highp sampler3D;
        uniform sampler3D map;
        uniform float threshold, mode, colormap, low, high;
        in vec3 vOrigin, vDirection;
        out vec4 color;
        float density(vec3 p) { return texture(map, p).r; }
        void main() {
            vec3 dir = normalize(vDirection);
            vec3 a = (-0.5 - vOrigin) / dir, b = (0.5 - vOrigin) / dir;
            vec3 near = min(a, b), far = max(a, b);
            float start = max(0.0, max(near.x, max(near.y, near.z)));
            float end = min(far.x, min(far.y, far.z));
            if (start >= end) discard;
            float peak = 0.0;
            float shade = 1.0;
            for (int i = 0; i < 250; i++) {
                vec3 p = vOrigin + dir * mix(start, end, float(i) / 249.0) + 0.5;
                float sampleValue = density(p);
                peak = max(peak, sampleValue);
                if (mode > 0.5 && sampleValue > threshold) {
                    const float h = 0.006;
                    vec3 gradient = vec3(
                        density(p-vec3(h,0,0))-density(p+vec3(h,0,0)),
                        density(p-vec3(0,h,0))-density(p+vec3(0,h,0)),
                        density(p-vec3(0,0,h))-density(p+vec3(0,0,h)));
                    shade = 0.35 + 0.65 * abs(dot(normalize(gradient + 1e-6), dir));
                    break;
                }
            }
            if (peak < (mode > 0.5 ? threshold : 0.01)) discard;
            float t = clamp((peak-low)/max(0.001,high-low),0.0,1.0);
            vec3 viridis = mix(mix(vec3(.267,.005,.329),vec3(.128,.567,.551),min(1.0,t*2.0)),
                vec3(.993,.906,.144),max(0.0,t*2.0-1.0));
            color = vec4(mix(vec3(t),viridis,colormap) * shade,1.0);
        }
    `, new Uniforms().set('cameraPos', camera).set('threshold', threshold).set('mode', mode)
        .set('colormap', colormap).set('low', low).set('high', high));
    material.glslVersion = GLSLVersion.GLSL3;
    material.side = Side.Back;
    const mesh = new Mesh(new BoxGeometry(1, 1, 1), material);
    mesh.scale.set(0.5, 0.5, 1);
    view.scene.add(mesh);
    const panel = examplePanel(canvas);
    addSelect(panel, 'Rendering', {1: 'Isosurface', 0: 'Maximum intensity'}, '1', value => { mode.value = Number(value); });
    addSelect(panel, 'Color map', {1: 'Viridis', 0: 'Grayscale'}, '1', value => { colormap.value = Number(value); });
    addRange(panel, 'Threshold', 0, 1, 0.15, value => { threshold.value = value; });
    addRange(panel, 'Window low', 0, 1, 0, value => { low.value = value; });
    addRange(panel, 'Window high', 0, 1, 1, value => { high.value = value; });
    return view.frame(undefined, () => { panel.remove(); texture.dispose(); });
}
