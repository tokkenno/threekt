import {Color} from 'threekt';
import {GridHelper} from 'threekt/helpers';
import {ToneMapping} from 'threekt/render-gl';
import source from './assets/compressed-gltf/coffeemat.glb?url';
import {loadCompressedGltf} from './loadCompressedGltf';
import {orbitExample} from './orbitExample';
import {studioEnvironment} from './studioEnvironment';

export async function createExample(canvas: HTMLCanvasElement) {
    const model = await loadCompressedGltf(source);
    const view = orbitExample(canvas, [0, 100, 145], [0, 8, 0], 45, 1, 2000);
    view.controls.autoRotate = true;
    view.renderer.toneMapping = ToneMapping.ACESFilmic;
    view.scene.background = Color.fromHex(0xbbbbbb);
    const environment = studioEnvironment(view.renderer);
    view.scene.environment = environment.texture;
    const grid = new GridHelper(500, 10, Color.fromHex(0xffffff), Color.fromHex(0xffffff));
    grid.material.opacity = 0.5;
    grid.material.depthWrite = false;
    grid.material.transparent = true;
    view.scene.add(grid);
    model.scene.position.y = 8;
    view.scene.add(model.scene);
    return view.frame(undefined, () => { environment.dispose(); grid.geometry.dispose(); grid.material.dispose(); });
}
