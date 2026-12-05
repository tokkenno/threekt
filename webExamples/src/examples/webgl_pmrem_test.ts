import {Color, DirectionalLight, Mesh, MeshPhysicalMaterial} from 'threekt';
import {SphereGeometry} from 'threekt/geometry';
import {PMREMGenerator, ToneMapping} from 'threekt/render-gl';
import spotUrl from './assets/hdr/spot1Lux.hdr?url';
import {addToggle, examplePanel} from './exampleControls';
import {equirectangular, loadHdr} from './hdrEnvironments';
import {orbitExample} from './orbitExample';

export async function createExample(canvas: HTMLCanvasElement) {
    const texture = equirectangular(await loadHdr(spotUrl));
    const view = orbitExample(canvas, [0, 0, 16], [0, 0, 0], 40, 1, 30);
    view.controls.minDistance = 4;
    view.controls.maxDistance = 20;
    view.renderer.toneMapping = ToneMapping.Neutral;
    const sun = new DirectionalLight(Color.fromHex(0xffffff), 0);
    sun.position.setFromSphericalCoords(100, -(213.5 * Math.PI / 512), Math.PI / 2 - 597.5 * Math.PI / 512);
    view.scene.add(sun);
    const generator = new PMREMGenerator(view.renderer);
    const environment = generator.fromEquirectangular(texture);
    generator.dispose();
    view.scene.environment = environment.texture;

    const geometry = new SphereGeometry(0.4, 32, 32);
    for (let x = 0; x <= 10; x++) for (let y = 0; y <= 2; y++) {
        const material = new MeshPhysicalMaterial(Color.fromHex(y === 2 ? 0x000000 : 0xffffff));
        material.roughness = x / 10;
        material.metalness = y === 0 ? 1 : 0;
        const mesh = new Mesh(geometry, material);
        mesh.position.set(x - 5, 1 - y, 0);
        view.scene.add(mesh);
    }
    const panel = examplePanel(canvas);
    addToggle(panel, 'PMREM', true, enabled => {
        sun.intensity = enabled ? 0 : 1;
        view.scene.environmentIntensity = enabled ? 1 : 0;
    });
    return view.frame(undefined, () => { environment.dispose(); panel.remove(); });
}
