import {ToneMapping} from 'threekt/render-gl';
import lamp from './assets/gltf-physical/AnisotropyBarnLamp.glb?url';
import palace from './assets/hdr/royal_esplanade_2k.hdr.jpg?url';
import {addHdrSky, equirectangular} from './hdrEnvironments';
import {loadImageTexture} from './loadImageTexture';
import {orbitExample} from './orbitExample';
import {loadPhysicalGltf} from './physicalGltf';

export async function createExample(canvas: HTMLCanvasElement) {
    const [{ model }, panorama] = await Promise.all([loadPhysicalGltf(lamp), loadImageTexture(palace)]);
    const view = orbitExample(canvas, [-0.35, -0.2, 0.35], [0, -0.08, 0.11], 40, 0.01, 10);
    view.renderer.toneMapping = ToneMapping.Neutral;
    view.renderer.toneMappingExposure = 1.35;
    view.scene.environment = equirectangular(panorama);
    addHdrSky(view.scene, panorama, 8);
    view.scene.add(model);
    return view.frame();
}
