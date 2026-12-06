import {loadGltf} from './loadGltf';
import dungeon from './assets/gallery-gltf/dungeon_warkarma.glb?url';
import {ToneMapping} from 'threekt/render-gl';
import {equirectangular} from './hdrEnvironments';
import royal from './assets/hdr/royal_esplanade_2k.hdr.jpg';
import {loadImageTexture} from './loadImageTexture';
import {orbitExample} from './orbitExample';
import {examplePanel} from './exampleControls';

export async function createExample(canvas: HTMLCanvasElement) {
    const [{ scene: model }, environment] = await Promise.all([loadGltf(dungeon), loadImageTexture(royal)]);
    const view = orbitExample(canvas, [35, 35, 35], [0, 0, -0.2], 45, 0.1, 100);
    view.controls.minDistance = 2;
    view.controls.maxDistance = 60;
    view.scene.environment = equirectangular(environment);
    view.scene.add(model);
    view.renderer.toneMapping = ToneMapping.Neutral;
    const panel = examplePanel(canvas);
    const fps = document.createElement('output');
    panel.append(fps);
    let start = 0, frames = 0;
    return view.frame(seconds => {
        frames++;
        if (seconds - start < 0.5) return;
        fps.value = Math.round(frames / (seconds - start)) + ' FPS';
        start = seconds;
        frames = 0;
    }, () => panel.remove());
}
