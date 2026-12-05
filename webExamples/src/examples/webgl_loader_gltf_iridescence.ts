import {ToneMapping} from 'threekt/render-gl';
import sunset from './assets/hdr/venice_sunset_1k.hdr?url';
import lamp from './assets/gltf-physical/IridescenceLamp.glb?url';
import {addHdrSky, equirectangular, loadHdr} from './hdrEnvironments';
import {orbitExample} from './orbitExample';
import {loadPhysicalGltf} from './physicalGltf';

export async function createExample(canvas: HTMLCanvasElement) {
    const [{ model }, panorama] = await Promise.all([loadPhysicalGltf(lamp), loadHdr(sunset)]);
    const view = orbitExample(canvas, [0.35, 0.05, 0.35], [0, 0.2, 0], 50, 0.05, 20);
    view.renderer.toneMapping = ToneMapping.Neutral;
    view.scene.environment = equirectangular(panorama);
    addHdrSky(view.scene, panorama, 10);
    view.scene.add(model);
    return view.frame();
}
