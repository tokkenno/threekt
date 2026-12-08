import {Color, InstancedMesh, Object3D, Side, Uniform, Uniforms} from 'threekt';
import {BoxGeometry} from 'threekt/geometry';
import {GLSLVersion, RawShaderMaterial} from 'threekt/render-gl';
import source from './assets/gallery-20/menger.vox?url';
import {orbitExample} from './orbitExample';
import {volumeTexture} from './volumeTexture';
import vertex from './shaders/volume-instancing.vertex.glsl?raw';
import fragment from './shaders/volume-instancing.fragment.glsl?raw';

export async function createExample(canvas: HTMLCanvasElement) {
    const response = await fetch(source);
    if (!response.ok) throw new Error('Could not load the Menger volume.');
    const vox = new DataView(await response.arrayBuffer());
    let width = 0, height = 0, depth = 0;
    let cells: Uint8Array | undefined;
    for (let cursor = 20; cursor + 12 <= vox.byteLength;) {
        const type = vox.getUint32(cursor);
        const length = vox.getUint32(cursor + 4, true);
        cursor += 12;
        if (cursor + length > vox.byteLength) throw new Error('Truncated Menger volume.');
        if (type === 0x53495a45) {
            width = vox.getUint32(cursor, true);
            height = vox.getUint32(cursor + 4, true);
            depth = vox.getUint32(cursor + 8, true);
        } else if (type === 0x58595a49) {
            cells = new Uint8Array(width * height * depth);
            for (let offset = cursor + 4; offset + 4 <= cursor + length; offset += 4) {
                const x = vox.getUint8(offset), y = vox.getUint8(offset + 1), z = vox.getUint8(offset + 2);
                cells[x + width * (y + height * z)] = 255;
            }
            break;
        }
        cursor += length;
    }
    if (!cells) throw new Error('Menger volume has no voxels.');
    const view = orbitExample(canvas, [7, 5, 16], [0, 0, 0], 60, 0.1, 350);
    view.scene.background = Color.fromHex(0x101419);
    const texture = volumeTexture(canvas, width, height, depth, cells);
    const material = new RawShaderMaterial(vertex, fragment, new Uniforms().set('cameraPos', new Uniform(view.camera.position)));
    material.glslVersion = GLSLVersion.GLSL3;
    material.side = Side.Back;
    const mesh = new InstancedMesh(new BoxGeometry(1, 1, 1), material, 50000);
    const transform = new Object3D();
    for (let i = 0; i < mesh.count; i++) {
        transform.position.set((Math.random() - 0.5) * 150, (Math.random() - 0.5) * 150, (Math.random() - 0.5) * 150);
        transform.rotation.set(Math.random() * Math.PI, Math.random() * Math.PI, Math.random() * Math.PI);
        transform.updateMatrix();
        mesh.setMatrixAt(i, transform.matrix);
    }
    mesh.instanceMatrix.markUpdated();
    view.scene.add(mesh);
    return view.frame(undefined, texture.dispose);
}
