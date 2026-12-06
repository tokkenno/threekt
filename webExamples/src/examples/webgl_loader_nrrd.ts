import {Color, ImageTexture, LineBasicMaterial, LineSegments, Mesh, MeshBasicMaterial, Side} from 'threekt';
import {BoxGeometry, PlaneGeometry, WireframeGeometry} from 'threekt/geometry';
import dataUrl from './assets/nrrd/I.nrrd?url';
import {addRange, examplePanel} from './exampleControls';
import {orbitExample} from './orbitExample';

async function readVolume() {
    const response = await fetch(dataUrl);
    const bytes = new Uint8Array(await response.arrayBuffer());
    const end = bytes.findIndex((byte, i) => byte === 10 && bytes[i + 1] === 10);
    if (!response.ok || end < 0) throw new Error('Invalid NRRD volume');
    const header = new TextDecoder().decode(bytes.subarray(0, end));
    const sizes = header.match(/^sizes: (.+)$/m)![1].split(' ').map(Number);
    const directions = [...header.match(/^space directions: (.+)$/m)![1].matchAll(/\(([^)]+)\)/g)]
        .map(match => Math.hypot(...match[1].split(',').map(Number)));
    if (!/^type: short$/m.test(header) || !/^encoding: gzip$/m.test(header) || !/^endian: little$/m.test(header)) {
        throw new Error('Expected the signed-short gzip NRRD sample');
    }
    const stream = new Blob([bytes.subarray(end + 2)]).stream().pipeThrough(new DecompressionStream('gzip'));
    const data = new DataView(await new Response(stream).arrayBuffer());
    if (data.byteLength !== sizes.reduce((a, b) => a * b, 2)) throw new Error('Incomplete NRRD voxel data');
    return { sizes, directions, data };
}

export async function createExample(canvas: HTMLCanvasElement) {
    const { sizes, directions, data } = await readVolume();
    const [nx, ny] = sizes;
    const extent = sizes.map((size, i) => size * directions[i]);
    let min = Infinity, max = -Infinity;
    for (let i = 0; i < data.byteLength; i += 2) {
        const value = data.getInt16(i, true);
        min = Math.min(min, value);
        max = Math.max(max, value);
    }
    let lower = min, upper = max, black = min, white = max;
    const view = orbitExample(canvas, [270, 230, 290], [0, 0, 0], 45, 1, 1500);
    view.scene.background = Color.fromHex(0x191919);
    view.scene.add(new LineSegments(new WireframeGeometry(new BoxGeometry(extent[0], extent[1], extent[2])),
        new LineBasicMaterial(Color.fromHex(0x00ff00))));
    const slices = sizes.map((size, axis) => {
        const [u, v] = [[2, 1], [0, 2], [0, 1]][axis];
        const drawing = document.createElement('canvas');
        drawing.width = sizes[u];
        drawing.height = sizes[v];
        const context = drawing.getContext('2d')!;
        const pixels = context.createImageData(drawing.width, drawing.height);
        const texture = new ImageTexture(drawing);
        const material = new MeshBasicMaterial(Color.fromHex(0xffffff), texture);
        material.side = Side.Double;
        material.transparent = true;
        const mesh = new Mesh(new PlaneGeometry(extent[u], extent[v]), material);
        if (axis === 0) mesh.rotation.y = Math.PI / 2;
        if (axis === 1) mesh.rotation.x = -Math.PI / 2;
        view.scene.add(mesh);
        let index = Math.floor(size / (axis === 2 ? 4 : 2));
        const coordinates = [0, 0, 0];
        const repaint = () => {
            coordinates[axis] = index;
            for (let y = 0; y < drawing.height; y++) {
                coordinates[v] = drawing.height - y - 1;
                for (let x = 0; x < drawing.width; x++) {
                    coordinates[u] = x;
                    const [i, j, k] = coordinates;
                    const value = data.getInt16(2 * (i + nx * (j + ny * k)), true);
                    const offset = (y * drawing.width + x) * 4;
                    const gray = 255 * (value - black) / Math.max(1, white - black);
                    pixels.data[offset] = pixels.data[offset + 1] = pixels.data[offset + 2] = gray;
                    pixels.data[offset + 3] = value >= lower && value <= upper ? 255 : 0;
                }
            }
            mesh.position.setComponent(axis, (index + 0.5) * directions[axis] - extent[axis] / 2);
            context.putImageData(pixels, 0, 0);
            texture.markUpdated();
        };
        repaint();
        return { index, repaint, change(value: number) { index = value; repaint(); } };
    });
    const panel = examplePanel(canvas);
    slices.forEach((slice, axis) => addRange(panel, 'Slice ' + 'XYZ'[axis], 0, sizes[axis] - 1, slice.index, slice.change, 1));
    const update = () => slices.forEach(slice => slice.repaint());
    addRange(panel, 'Lower threshold', min, max, lower, value => { lower = value; update(); }, 1);
    addRange(panel, 'Upper threshold', min, max, upper, value => { upper = value; update(); }, 1);
    addRange(panel, 'Window low', min, max, black, value => { black = value; update(); }, 1);
    addRange(panel, 'Window high', min, max, white, value => { white = value; update(); }, 1);
    return view.frame(undefined, () => panel.remove());
}
