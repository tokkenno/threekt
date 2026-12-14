import {Data3DTexture, Mesh, TextureFormat, Uniform, Uniforms} from 'threekt';
import {PlaneGeometry} from 'threekt/geometry';
import {FullScreenQuad, ShaderMaterial, WebGLArrayRenderTarget} from 'threekt/render-gl';
import {addRange, examplePanel} from './exampleControls';
import {fitPerspective} from './fitPerspective';
import {loadHeadScan} from './loadHeadScan';
import {orbitExample} from './orbitExample';

export async function createExample(canvas: HTMLCanvasElement) {
    const scan = new Data3DTexture(new Int8Array(await loadHeadScan()), 256, 256, 109, TextureFormat.Red);
    const {scene, camera, renderer, controls} = orbitExample(canvas, [0, 0, 70]);
    const target = new WebGLArrayRenderTarget(256, 256, 109, TextureFormat.Red);
    const layer = new Uniform(55);
    const intensity = new Uniform(1);
    const process = new ShaderMaterial(
        'varying vec2 vUv; void main() { vUv = uv; gl_Position = vec4(position.xy, 0.0, 1.0); }',
        `
            uniform highp sampler3D volume;
            uniform int layer;
            uniform float intensity;
            varying vec2 vUv;
            void main() {
                float voxel = texture(volume, vec3(vUv, (float(layer) + 0.5) / 109.0)).r;
                gl_FragColor = vec4(voxel * intensity, 0.0, 0.0, 1.0);
            }
        `,
        new Uniforms().set('volume', new Uniform(scan)).set('layer', layer).set('intensity', intensity),
    );
    process.depthTest = process.depthWrite = false;
    const quad = new FullScreenQuad(process);
    const display = new ShaderMaterial(
        'varying vec2 vUv; void main() { vUv = vec2(uv.x, 1.0 - uv.y); gl_Position = projectionMatrix * modelViewMatrix * vec4(position, 1.0); }',
        `
            uniform highp sampler2DArray slices;
            uniform int layer;
            varying vec2 vUv;
            void main() {
                float voxel = texture(slices, vec3(vUv, float(layer))).r;
                gl_FragColor = vec4(vec3(voxel * 1.5), 1.0);
            }
        `,
        new Uniforms().set('slices', new Uniform(target.texture)).set('layer', layer),
    );
    const geometry = new PlaneGeometry(50, 50);
    scene.add(new Mesh(geometry, display));
    const panel = examplePanel(canvas);
    addRange(panel, 'Intensity', 0, 1, 1, value => { intensity.value = value; });
    return {
        render(seconds: number) {
            if (!fitPerspective(canvas, camera, renderer)) return;
            controls.update();
            const slice = Math.round(108 - Math.abs(108 - (55 + seconds * 24) % 216));
            layer.value = slice;
            renderer.setRenderTarget(target, slice);
            quad.render(renderer);
            renderer.setRenderTarget(null);
            renderer.render(scene, camera);
        },
        dispose() {
            panel.remove();
            controls.dispose();
            quad.dispose();
            process.dispose();
            display.dispose();
            geometry.dispose();
            scan.dispose();
            target.dispose();
            renderer.dispose();
        },
    };
}
