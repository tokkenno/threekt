import {Mesh, Uniform} from 'threekt';
import {PlaneGeometry} from 'threekt/geometry';
import {loadHeadScan} from './loadHeadScan';
import {arraySliceMaterial} from './arraySliceMaterial';
import {orbitExample} from './orbitExample';
import {volumeTexture} from './volumeTexture';

export async function createExample(canvas: HTMLCanvasElement) {
    const bytes = new Uint8Array(await loadHeadScan());
    const view = orbitExample(canvas, [0, 0, 70]);
    const texture = volumeTexture(canvas, 256, 256, 109, bytes, true);
    const layer = new Uniform(0);
    const mesh = new Mesh(new PlaneGeometry(50, 50), arraySliceMaterial(layer, true));
    view.scene.add(mesh);
    return view.frame(seconds => {
        layer.value = Math.round(108 - Math.abs(108 - (seconds * 30) % 216));
        mesh.rotation.y = Math.sin(seconds) * 0.25;
    }, texture.dispose);
}
