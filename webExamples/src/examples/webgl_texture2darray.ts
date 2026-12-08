import {Mesh, Uniform} from 'threekt';
import {PlaneGeometry} from 'threekt/geometry';
import head from './assets/gallery-20/head256x256x109.zip?url';
import {arraySliceMaterial} from './arraySliceMaterial';
import {orbitExample} from './orbitExample';
import {volumeTexture} from './volumeTexture';

export async function createExample(canvas: HTMLCanvasElement) {
    const response = await fetch(head);
    if (!response.ok) throw new Error('Could not load the head scan.');
    const zip = new DataView(await response.arrayBuffer());
    const start = 30 + zip.getUint16(26, true) + zip.getUint16(28, true);
    const compressed = new Uint8Array(zip.buffer, start, zip.getUint32(18, true));
    const stream = new Blob([compressed]).stream().pipeThrough(new DecompressionStream('deflate-raw'));
    const bytes = new Uint8Array(await new Response(stream).arrayBuffer());
    if (bytes.length !== 256 * 256 * 109) throw new Error('Invalid head scan dimensions.');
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
