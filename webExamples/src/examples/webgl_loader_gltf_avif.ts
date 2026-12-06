import {loadGltf} from './loadGltf';
import {Color} from 'threekt';
import house from './assets/gallery-gltf/forest_house.glb?url';
import {orbitExample} from './orbitExample';

export async function createExample(canvas: HTMLCanvasElement) {
    const { scene: model } = await loadGltf(house);
    const view = orbitExample(canvas, [1.5, 4, 9], [0, 2, 0], 45, 0.1, 100);
    view.scene.background = Color.fromHex(0xf6eedc);
    view.scene.add(model);
    return view.frame();
}
