import {Mesh, MeshPhysicalMaterial} from 'threekt';
import {SphereGeometry} from 'threekt/geometry';
import {PMREMGenerator, ToneMapping} from 'threekt/render-gl';
import {addHdrSky, loadHdrPisa} from './hdrEnvironments';
import {orbitExample} from './orbitExample';

export async function createExample(canvas: HTMLCanvasElement) {
    const cube = await loadHdrPisa();
    const view = orbitExample(canvas, [0, 0, 8], [0, 0, 0], 45, 0.25, 30);
    view.controls.minDistance = 2;
    view.controls.maxDistance = 10;
    view.renderer.toneMapping = ToneMapping.Neutral;
    const generator = new PMREMGenerator(view.renderer);
    const environment = generator.fromCubemap(cube);
    generator.dispose();
    view.scene.environment = environment.texture;
    addHdrSky(view.scene, cube, 20);
    const geometry = new SphereGeometry(0.4, 64, 64);
    for (let x = 0; x < 6; x++) for (let y = 0; y < 5; y++) {
        const material = new MeshPhysicalMaterial();
        material.roughness = x / 5;
        material.metalness = y / 4;
        const sphere = new Mesh(geometry, material);
        sphere.position.set(x - 2.5, y - 2, 0);
        view.scene.add(sphere);
    }
    return view.frame(undefined, () => environment.dispose());
}
