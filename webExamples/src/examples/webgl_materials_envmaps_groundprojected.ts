import {ShaderMaterial, ToneMapping} from 'threekt/render-gl';
import {BufferGeometry, Float32BufferAttribute} from 'threekt';
import sky from './assets/gallery-gltf/blouberg_sunrise_2_1k.hdr?url';
import {addToggle, examplePanel} from './exampleControls';
import {exampleFerrari} from './exampleFerrari';
import {addHdrSky, equirectangular, loadHdr} from './hdrEnvironments';
import {orbitExample} from './orbitExample';

export async function createExample(canvas: HTMLCanvasElement) {
    const [{ model }, panorama] = await Promise.all([exampleFerrari(0x000000, 0.8, 0.2), loadHdr(sky)]);
    const view = orbitExample(canvas, [-20, 7, 20], [0, 2, 0], 40, 1, 1000);
    view.controls.minDistance = 20;
    view.controls.maxDistance = 80;
    view.controls.maxPolarAngle = Math.PI / 2;
    view.controls.enablePan = false;
    view.renderer.toneMapping = ToneMapping.Neutral;
    view.scene.environment = equirectangular(panorama);
    const radius = 100, height = 15;
    const grounded = addHdrSky(view.scene, panorama, radius);
    const geometry: BufferGeometry = grounded.geometry;
    const positions = geometry.getAttribute('position')!;
    // Smooth the transition between the distant hemisphere and the projected ground.
    const unprojected = new Float32Array(positions.count * 3);
    const projected = new Float32Array(positions.count * 3);
    for (let i = 0; i < positions.count; i++) {
        const x = positions.getX(i), y = positions.getY(i), z = positions.getZ(i);
        unprojected.set([x, y, z], i * 3);
        const horizon = -1.5 * height;
        const scale = y < horizon ? -height / y : y < 0 ? 1 - y * y / (3 * horizon * horizon) : 1;
        projected.set([x * scale, y * scale, z * scale], i * 3);
    }
    // Sample the original spherical direction. Its interpolation remains attached to the deformed dome.
    geometry.setAttribute('skyDirection', new Float32BufferAttribute(unprojected, 3));
    const material = grounded.material as ShaderMaterial;
    material.vertexShader = material.vertexShader
        .replace('varying vec3 vWorld;', 'attribute vec3 skyDirection; varying vec3 vWorld;')
        .replace('vWorld = world.xyz;', 'vWorld = skyDirection;');
    material.fragmentShader = material.fragmentShader
        .replace('transpose(mat3(modelMatrix)) * (vWorld - cameraPosition)', 'vWorld');
    grounded.position.y = height - 0.01;
    geometry.setAttribute('position', new Float32BufferAttribute(projected, 3));
    const distant = addHdrSky(view.scene, panorama, radius);
    distant.visible = false;
    model.scale.setScalar(4);
    model.rotation.y = Math.PI;
    view.scene.add(model);
    const panel = examplePanel(canvas);
    addToggle(panel, 'Grounded', true, value => {
        grounded.visible = value;
        distant.visible = !value;
    });
    return view.frame(undefined, () => panel.remove());
}
