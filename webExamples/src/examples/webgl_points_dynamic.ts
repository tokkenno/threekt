import {BufferGeometry, Color, Float32BufferAttribute, FogExp2, Group, Points, PointsMaterial, Usage} from 'threekt';
import {PlaneGeometry} from 'threekt/geometry';
import male from './assets/dynamic-points/male02.obj?url';
import female from './assets/dynamic-points/female02.obj?url';
import {orbitExample} from './orbitExample';

async function positions(url: string) {
    const response = await fetch(url);
    if (!response.ok) throw new Error('Unable to fetch point cloud source');
    const data = await response.text();
    return Float32Array.from([...data.matchAll(/^v ([^\r\n]+)/gm)].flatMap(match => match[1].trim().split(/\s+/).map(Number)));
}

export async function createExample(canvas: HTMLCanvasElement) {
    const [man, woman] = await Promise.all([positions(male), positions(female)]);
    const view = orbitExample(canvas, [0, 700, 7000], [0, 100, 0], 24, 1, 50000);
    view.scene.background = Color.fromHex(0x000104);
    view.scene.fog = new FogExp2(Color.fromHex(0x000104), 0.0000675);
    const parent = new Group();
    view.scene.add(parent);
    const gridMaterial = new PointsMaterial(Color.fromHex(0x661111));
    gridMaterial.size = 10;
    const grid = new Points(new PlaneGeometry(15000, 15000, 64, 64), gridMaterial);
    grid.rotation.x = -Math.PI / 2;
    grid.position.y = -400;
    parent.add(grid);
    const figures = [
        [man, -500, 600, 0xff7744], [man, 500, 0, 0xff5522], [man, -250, 1500, 0xff9922],
        [man, -250, -1500, 0xff99ff], [woman, -1000, 0, 0xffdd44], [woman, 0, 0, 0xffffff],
        [woman, 1000, 400, 0xff4422], [woman, 250, 1500, 0xff9955], [woman, 250, 2500, 0xff77dd],
    ] as const;
    const clouds = figures.map(([initial, x, z, tint], index) => {
        const mutable = new Float32BufferAttribute(initial.slice(), 3);
        mutable.setUsage(Usage.DynamicDraw);
        const geometry = new BufferGeometry().setAttribute('position', mutable);
        const copies = [[6000, -4000], [5000, 0], [1000, 5000], [1000, -5000], [4000, 2000], [-4000, 1000], [-5000, -5000], [0, 0]]
            .map(([dx, dz], copy) => {
                const material = new PointsMaterial(Color.fromHex(copy === 7 ? tint : 0x252525));
                material.size = 30;
                const points = new Points(geometry, material);
                points.position.set(x + dx, -350, z + dz);
                points.scale.setScalar(4.05);
                points.frustumCulled = false;
                parent.add(points);
                return points;
            });
        const drift = Float32Array.from(initial, () => (Math.random() - 0.5) * 130);
        return { initial, mutable, copies, drift, delay: index * 0.24 };
    });

    return view.frame(seconds => {
        parent.rotation.y = -seconds * 0.13;
        for (const { initial, mutable, copies, drift, delay } of clouds) {
            const time = Math.max(0, seconds - delay) % 12;
            const reassemble = Math.max(0, Math.min(1, (time - 7) / 3));
            const elapsed = Math.max(0, time - 2);
            for (let i = 0; i < initial.length; i += 3) {
                const fallen = Math.min(1, elapsed * elapsed / (1.1 + Math.max(0, initial[i + 1]) / 55));
                const displacement = fallen * (1 - reassemble);
                mutable.setXYZ(i / 3, initial[i] + drift[i] * displacement,
                    initial[i + 1] * (1 - displacement), initial[i + 2] + drift[i + 2] * displacement);
            }
            mutable.markUpdated();
            copies.forEach((copy, i) => { copy.rotation.y = -seconds * (0.18 + i * 0.025); });
        }
    });
}
