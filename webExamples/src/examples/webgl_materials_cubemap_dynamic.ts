import {Color, Mesh, MeshStandardMaterial, Scene} from 'threekt';
import {BoxGeometry, IcosahedronGeometry, TorusKnotGeometry} from 'threekt/geometry';
import {PMREMGenerator, type PMREMRenderTarget, ToneMapping} from 'threekt/render-gl';
import quarry from './assets/hdr/quarry_01_1k.hdr?url';
import {addRange, examplePanel} from './exampleControls';
import {addHdrSky, equirectangular, loadHdr} from './hdrEnvironments';
import {orbitExample} from './orbitExample';

export async function createExample(canvas: HTMLCanvasElement) {
    const hdr = equirectangular(await loadHdr(quarry));
    const view = orbitExample(canvas, [0, 0, 100], [0, 0, 0], 60, 1);
    view.renderer.toneMapping = ToneMapping.Neutral;
    view.scene.environment = hdr;
    addHdrSky(view.scene, hdr, 300);

    const material = new MeshStandardMaterial();
    material.roughness = 0.05;
    material.metalness = 1;
    const sphere = new Mesh(new IcosahedronGeometry(15, 8), material);
    view.scene.add(sphere);
    const surface = new MeshStandardMaterial(Color.fromHex(0xeeeeee));
    surface.roughness = 0.1;
    surface.metalness = 1;
    const cube = new Mesh(new BoxGeometry(15, 15, 15), surface);
    const knot = new Mesh(new TorusKnotGeometry(8, 3, 128, 16), surface);
    view.scene.add(cube);
    view.scene.add(knot);

    const capture = new Scene();
    capture.environment = hdr;
    addHdrSky(capture, hdr, 300);
    const captureCube = new Mesh(cube.geometry, surface);
    const captureKnot = new Mesh(knot.geometry, surface);
    capture.add(captureCube);
    capture.add(captureKnot);

    const generator = new PMREMGenerator(view.renderer);
    let environment: PMREMRenderTarget | undefined;
    let lastCapture = -Infinity;
    const panel = examplePanel(canvas);
    addRange(panel, 'Roughness', 0, 1, material.roughness, value => { material.roughness = value; });
    addRange(panel, 'Metalness', 0, 1, material.metalness, value => { material.metalness = value; });
    addRange(panel, 'Exposure', 0, 2, 1, value => { view.renderer.toneMappingExposure = value; });

    return view.frame(seconds => {
        const t = seconds * 0.7;
        cube.position.set(Math.cos(t) * 30, Math.sin(t) * 30, Math.sin(t) * 30);
        knot.position.copyFrom(cube.position).negate();
        cube.rotation.set(t, t, 0);
        knot.rotation.set(t, 0, t);
        if (seconds - lastCapture >= 0.12) {
            captureCube.position.copyFrom(cube.position);
            captureCube.rotation.copyFrom(cube.rotation);
            captureKnot.position.copyFrom(knot.position);
            captureKnot.rotation.copyFrom(knot.rotation);
            const next = generator.fromScene(capture, 64, sphere.position, 0.1, 500);
            environment?.dispose();
            environment = next;
            material.envMap = next.texture;
            lastCapture = seconds;
        }
    }, () => { panel.remove(); environment?.dispose(); generator.dispose(); });
}
