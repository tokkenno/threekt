import {Color, DirectionalLight} from 'threekt';
import {ToneMapping} from 'threekt/render-gl';
import mask from './assets/gallery-2026-12/venice_mask.glb?url';
import sunset from './assets/hdr/venice_sunset_1k.hdr?url';
import {addRange, addSelect, examplePanel} from './exampleControls';
import {addHdrSky, equirectangular, loadHdr} from './hdrEnvironments';
import {loadGltf} from './loadGltf';
import {orbitExample} from './orbitExample';

export async function createExample(canvas: HTMLCanvasElement) {
    const [{scene}, environment] = await Promise.all([loadGltf(mask), loadHdr(sunset)]);
    const view = orbitExample(canvas, [-0.02, 0.03, 0.05], [0, 0.03, 0], 45, 0.01, 10);
    view.controls.enablePan = false;
    view.controls.minDistance = 0.03;
    view.controls.maxDistance = 0.2;
    view.renderer.toneMapping = ToneMapping.Neutral;
    view.scene.environment = equirectangular(environment);
    addHdrSky(view.scene, environment, 6);
    view.scene.add(scene);
    const sun = new DirectionalLight(Color.fromHex(0xfff3ee), 3);
    sun.position.set(1, 0.05, 0.7);
    view.scene.add(sun);
    const panel = examplePanel(canvas);
    const credit = document.createElement('a');
    credit.href = 'https://creativecommons.org/licenses/by-nc/4.0/';
    credit.textContent = 'Venice Mask · DailyArt (CC BY-NC 4.0)';
    panel.append(credit);
    addSelect(panel, 'Tone mapping', Object.fromEntries(ToneMapping.values().map(mode => [mode.name, mode.name])),
        'Neutral', value => { view.renderer.toneMapping = ToneMapping.valueOf(value); });
    addRange(panel, 'Exposure', 0, 2, 1, value => { view.renderer.toneMappingExposure = value; });
    addRange(panel, 'Environment intensity', 0, 2, 1, value => { view.scene.environmentIntensity = value; });
    return view.frame(undefined, () => { panel.remove(); environment.dispose(); });
}
