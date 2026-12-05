import {Color} from 'threekt';
import {ToneMapping} from 'threekt/render-gl';
import test from './assets/gltf-physical/DispersionTest.glb?url';
import {orbitExample} from './orbitExample';
import {loadPhysicalGltf} from './physicalGltf';
import {studioEnvironment} from './studioEnvironment';

export async function createExample(canvas: HTMLCanvasElement) {
    const { model } = await loadPhysicalGltf(test);
    const view = orbitExample(canvas, [0.1, 0.05, 0.15], [0, 0, 0], 45, 0.01, 5);
    view.renderer.toneMapping = ToneMapping.Neutral;
    view.scene.background = Color.fromHex(0x444444);
    const studio = studioEnvironment(view.renderer);
    view.scene.environment = studio.texture;
    view.scene.add(model);
    return view.frame(undefined, () => studio.dispose());
}
