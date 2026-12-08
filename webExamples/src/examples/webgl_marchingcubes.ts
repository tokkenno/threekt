import {
  BufferGeometry,
  Color,
  DirectionalLight,
  Float32BufferAttribute,
  HemisphereLight,
  Mesh,
  MeshPhongMaterial,
  Side,
  Usage
} from 'threekt';
import {addRange, addSelect, addToggle, examplePanel} from './exampleControls';
import {triTable} from './marchingCubesTable';
import {orbitExample} from './orbitExample';

const corners = [[0,0,0],[1,0,0],[1,1,0],[0,1,0],[0,0,1],[1,0,1],[1,1,1],[0,1,1]];
const edges = [[0,1],[1,2],[2,3],[3,0],[4,5],[5,6],[6,7],[7,4],[0,4],[1,5],[2,6],[3,7]];

export function createExample(canvas: HTMLCanvasElement) {
    const view = orbitExample(canvas, [-3, 2, 4], [0, 0, 0], 45);
    view.scene.background = Color.fromHex(0x161b23);
    view.scene.add(new HemisphereLight(Color.fromHex(0xc8d4ff), Color.fromHex(0x49332c), 1.8));
    const light = new DirectionalLight(Color.fromHex(0xffffff), 2);
    light.position.set(1, 3, 2);
    view.scene.add(light);
    const panel = examplePanel(canvas);
    let size = 28, isolation = 80, blobs = 10, speed = 1, time = 0, previous = 0;
    const planes = [false, true, false];
    addRange(panel, 'Resolution', 14, 45, size, value => { size = value; }, 1);
    addRange(panel, 'Isolation', 10, 160, isolation, value => { isolation = value; }, 1);
    addRange(panel, 'Metaballs', 1, 24, blobs, value => { blobs = value; }, 1);
    addRange(panel, 'Speed', 0, 4, speed, value => { speed = value; });
    ['X wall', 'Floor', 'Z wall'].forEach((label, axis) => addToggle(panel, label, planes[axis], value => { planes[axis] = value; }));
    const material = new MeshPhongMaterial(Color.fromHex(0x9c2020));
    material.side = Side.Double;
    material.shininess = 70;
    addSelect(panel, 'Material', {red: 'Shiny', blue: 'Matte', wireframe: 'Wireframe'}, 'red', value => {
        material.color.setHex(value === 'blue' ? 0x4294bf : 0x9c2020);
        material.shininess = value === 'blue' ? 1 : 70;
        material.wireframe = value === 'wireframe';
    });
    const capacity = 150000;
    const positions = new Float32BufferAttribute(new Float32Array(capacity * 3), 3);
    const normals = new Float32BufferAttribute(new Float32Array(capacity * 3), 3);
    positions.setUsage(Usage.DynamicDraw);
    normals.setUsage(Usage.DynamicDraw);
    const geometry = new BufferGeometry().setAttribute('position', positions).setAttribute('normal', normals);
    const mesh = new Mesh(geometry, material);
    mesh.frustumCulled = false;
    view.scene.add(mesh);
    const values = new Float32Array(8);
    const offsets = new Int32Array(8);
    return view.frame(seconds => {
        time += Math.min(0.1, seconds - previous) * speed * 0.5;
        previous = seconds;
        const grid = new Float32Array(size ** 3);
        const strength = 1.2 / ((Math.sqrt(blobs) - 1) / 4 + 1);
        const balls = Array.from({length: blobs}, (_, i) => [
            Math.sin(i + 1.26 * time * (1.03 + 0.5 * Math.cos(0.21 * i))) * 0.27 + 0.5,
            Math.abs(Math.cos(i + 1.12 * time * Math.cos(1.22 + 0.1424 * i))) * 0.77,
            Math.cos(i + 1.32 * time * 0.1 * Math.sin(0.92 + 0.53 * i)) * 0.27 + 0.5,
        ]);
        const stride = size ** 2;
        for (let z = 1; z < size - 1; z++) for (let y = 1; y < size - 1; y++) for (let x = 1; x < size - 1; x++) {
            const u = x / size, v = y / size, w = z / size;
            let density = 0;
            for (const [a,b,c] of balls) density += Math.max(0, strength / (1e-6 + (u-a)**2 + (v-b)**2 + (w-c)**2) - 12);
            if (planes[0]) density += Math.max(0, 2 / (1e-6 + u*u) - 12);
            if (planes[1]) density += Math.max(0, 2 / (1e-6 + v*v) - 12);
            if (planes[2]) density += Math.max(0, 2 / (1e-6 + w*w) - 12);
            grid[x + y * size + z * stride] = density;
        }
        let count = 0;
        for (let z = 1; z < size - 2; z++) for (let y = 1; y < size - 2; y++) for (let x = 1; x < size - 2; x++) {
            let code = 0;
            corners.forEach(([a,b,c], i) => {
                const index = x+a + (y+b)*size + (z+c)*stride;
                offsets[i] = index;
                values[i] = grid[index];
                if (values[i] < isolation) code |= 1 << i;
            });
            for (let i = code * 16; triTable[i] >= 0 && count < capacity; i++) {
                const [a,b] = edges[triTable[i]];
                const t = (isolation - values[a]) / (values[b] - values[a]);
                const ca = corners[a], cb = corners[b];
                positions.setXYZ(count, (x + ca[0] + (cb[0]-ca[0])*t)/size*2-1,
                    (y + ca[1] + (cb[1]-ca[1])*t)/size*2-1, (z + ca[2] + (cb[2]-ca[2])*t)/size*2-1);
                const normal = (step: number) => {
                    const p = offsets[a], q = offsets[b];
                    return (grid[p-step]-grid[p+step])*(1-t) + (grid[q-step]-grid[q+step])*t;
                };
                const nx = normal(1), ny = normal(size), nz = normal(stride);
                const length = Math.hypot(nx,ny,nz) || 1;
                normals.setXYZ(count++, nx/length, ny/length, nz/length);
            }
        }
        positions.markUpdated();
        normals.markUpdated();
        geometry.setDrawRange(0, count);
    }, () => panel.remove());
}
