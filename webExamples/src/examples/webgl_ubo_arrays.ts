import {Color, Mesh, Uniform, UniformsGroup} from 'threekt';
import {PlaneGeometry, SphereGeometry} from 'threekt/geometry';
import {Vector4} from 'threekt/math';
import {GLSLVersion, RawShaderMaterial} from 'threekt/render-gl';
import vertex from './shaders/ubo-arrays.vert.glsl?raw';
import fragment from './shaders/ubo-arrays.frag.glsl?raw';
import {addRange, examplePanel} from './exampleControls';
import {orbitExample} from './orbitExample';

export function createExample(canvas: HTMLCanvasElement) {
    const view = orbitExample(canvas, [0, 50, 50], [0, 0, 0], 45, 0.1, 100);
    view.controls.enablePan = false;

    const count = 300;
    const sources = Array.from({length: count}, () => new Vector4(Math.random() * 50 - 25, 1, Math.random() * 50 - 25, 0));
    const moving = sources.map(source => new Vector4(source.x, source.y, source.z, source.w));
    const activeCount = new Uniform(200);
    const cameraBlock = new UniformsGroup()
        .add(new Uniform(view.camera.projectionMatrix))
        .add(new Uniform(view.camera.matrixWorldInverse));
    cameraBlock.name = 'ViewData';
    const lightBlock = new UniformsGroup().addArray(moving.map(position => new Uniform(position)))
        .addArray(Array.from({length: count}, () => {
            const color = Color.fromHex(Math.floor(Math.random() * 0xffffff));
            return new Uniform(new Vector4(color.r, color.g, color.b, 0));
        })).add(activeCount);
    lightBlock.name = 'LightingData';

    const material = new RawShaderMaterial(vertex, fragment);
    material.glslVersion = GLSLVersion.GLSL3;
    material.uniformsGroups = [cameraBlock, lightBlock];

    const groundGeometry = new PlaneGeometry(100, 100);
    const ground = new Mesh(groundGeometry, material);
    ground.rotation.x = -Math.PI / 2;
    ground.position.y = -1;
    view.scene.add(ground);
    const geometry = new SphereGeometry(1, 32, 16);
    for (let x = 0; x < 10; x++) {
        for (let z = 0; z < 10; z++) {
            const sphere = new Mesh(geometry, material);
            sphere.position.set(x * 6 - 30, 0, z * 6 - 30);
            view.scene.add(sphere);
        }
    }

    const panel = examplePanel(canvas);
    addRange(panel, 'Point lights', 1, count, 200, value => { activeCount.value = value; }, 1);
    return view.frame(seconds => {
        for (let index = 0; index < count; index++) {
            const source = sources[index];
            const angle = seconds * 0.5 + index * 0.5;
            moving[index].set(source.x + Math.sin(angle) * 5, 1, source.z + Math.cos(angle) * 5, 0);
        }
    }, () => {
        panel.remove();
        material.dispose();
        groundGeometry.dispose();
        geometry.dispose();
        lightBlock.dispose();
        cameraBlock.dispose();
    });
}
