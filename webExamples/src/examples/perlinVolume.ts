import {Color, ImageTexture, Mesh, MeshBasicMaterial, Side, Uniform, Uniforms} from 'threekt';
import {BoxGeometry, SphereGeometry} from 'threekt/geometry';
import {GLSLVersion, RawShaderMaterial} from 'threekt/render-gl';
import {ImprovedNoise} from './ImprovedNoise';
import {addRange, addToggle, examplePanel} from './exampleControls';
import {orbitExample} from './orbitExample';
import {volumeTexture} from './volumeTexture';
import perlinVertex from './shaders/volume-perlin.vertex.glsl?raw';
import perlinFragment from './shaders/volume-perlin.fragment.glsl?raw';
import cloudVertex from './shaders/volume-cloud.vertex.glsl?raw';
import cloudFragment from './shaders/volume-cloud.fragment.glsl?raw';

export function perlinVolume(canvas: HTMLCanvasElement, cloud: boolean) {
    const view = orbitExample(canvas, [0, 0, cloud ? 1.5 : 2], [0, 0, 0], 60);
    view.controls.minDistance = 1;
    view.controls.maxDistance = 5;
    const size = 128;
    const data = new Uint8Array(size ** 3);
    const noise = new ImprovedNoise().noise;
    const scale = 6.5 / size;
    let i = 0;
    for (let z = 0; z < size; z++) for (let y = 0; y < size; y++) for (let x = 0; x < size; x++) {
        const falloff = 1 - Math.hypot(x / size - 0.5, y / size - 0.5, z / size - 0.5);
        data[i++] = cloud ? (128 + 128 * noise(x / 30, y / 20, z / 30)) * falloff ** 2 :
            128 + 128 * noise(x * scale, y * scale, z * scale);
    }
    const texture = volumeTexture(canvas, size, size, size, data);
    const panel = examplePanel(canvas);
    const uniforms = new Uniforms().set('cameraPos', new Uniform(view.camera.position));
    function slider(name: string, value: number, max = 1, step = 0.01) {
        const uniform = new Uniform(value);
        uniforms.set(name, uniform);
        addRange(panel, name, step, max, value, next => { uniform.value = next; }, step);
    }
    slider('threshold', cloud ? 0.25 : 0.6);
    slider('steps', cloud ? 100 : 200, 300, 1);
    const frame = new Uniform(0);
    if (cloud) {
        slider('opacity', 0.25);
        slider('range', 0.1);
        uniforms.set('frame', frame).set('base', new Uniform(Color.fromHex(0x798aa0)));
        const gradient = document.createElement('canvas');
        gradient.width = 1;
        gradient.height = 32;
        const ctx = gradient.getContext('2d')!;
        const skyColor = ctx.createLinearGradient(0, 0, 0, 32);
        skyColor.addColorStop(0, '#014a84');
        skyColor.addColorStop(0.5, '#0561a0');
        skyColor.addColorStop(1, '#437ab6');
        ctx.fillStyle = skyColor;
        ctx.fillRect(0, 0, 1, 32);
        const sky = new MeshBasicMaterial(Color.fromHex(0xffffff), new ImageTexture(gradient));
        sky.side = Side.Back;
        view.scene.add(new Mesh(new SphereGeometry(10, 32, 16), sky));
    } else {
        const refine = new Uniform(true);
        uniforms.set('refine', refine);
        addToggle(panel, 'Refine surface', true, value => { refine.value = value; });
    }
    const material = new RawShaderMaterial(cloud ? cloudVertex : perlinVertex, cloud ? cloudFragment : perlinFragment, uniforms);
    material.glslVersion = GLSLVersion.GLSL3;
    material.side = Side.Back;
    material.transparent = cloud;
    const mesh = new Mesh(new BoxGeometry(1, 1, 1), material);
    view.scene.add(mesh);
    return view.frame(seconds => {
        frame.value = Math.floor(seconds * 60);
        if (cloud) mesh.rotation.y = seconds * 0.12;
    }, () => { panel.remove(); texture.dispose(); });
}
