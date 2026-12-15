import {
    Color, DirectionalLight, Fog, HemisphereLight, InstancedMesh, Mesh, MeshBasicMaterial, MeshLambertMaterial,
    MeshPhongMaterial, MeshStandardMaterial, Object3D, Usage, type Material,
} from 'threekt';
import {
    BoxGeometry, ConeGeometry, CylinderGeometry, IcosahedronGeometry, PlaneGeometry, SphereGeometry, TorusGeometry,
} from 'threekt/geometry';
import { Vector3 } from 'threekt/math';
import { BenchmarkScene, type BenchmarkGraphics } from './scene';

const columns = 120;
const rows = 100;
const carCount = 3000;
const propCount = 600;

/**
 * Draw call and instancing throughput: 12 000 instanced buildings, 3 000 instanced cars whose matrices are
 * uploaded every frame, and 600 individual props with six geometries and four lit materials, under fog.
 * Mirrors `CityBenchmark` in jvmExamples.
 */
export class CityBenchmark extends BenchmarkScene {
    private cars!: InstancedMesh;
    private readonly carLanes = new Float64Array(carCount);
    private readonly carOffsets = new Float64Array(carCount);
    private readonly carSpeeds = new Float64Array(carCount);
    private readonly props: Mesh[] = [];
    private readonly dummy = new Object3D();
    private readonly target = new Vector3(0, 0, 0);

    constructor() { super('benchmark_city', 'Instanced city'); }

    setup(_graphics: BenchmarkGraphics) {
        const random = this.random;
        const sky = Color.fromHex(0x9fb8d0);
        this.scene.background = sky;
        this.scene.fog = new Fog(sky, 80, 260);
        this.scene.add(new HemisphereLight(Color.fromHex(0xdfefff), Color.fromHex(0x404040), 1.5));
        const sun = new DirectionalLight(Color.fromHex(0xffffff), 2);
        sun.position.set(50, 100, 30);
        this.scene.add(sun);

        this.scene.add(new Mesh(new PlaneGeometry(400, 400).rotateX(-Math.PI / 2), new MeshLambertMaterial(Color.fromHex(0x556655))));

        const buildingGeometry = new BoxGeometry(1, 1, 1).translate(0, 0.5, 0);
        const buildings = new InstancedMesh(buildingGeometry, new MeshPhongMaterial(Color.fromHex(0xffffff)), columns * rows);
        const color = new Color(1, 1, 1);
        const dummy = this.dummy;
        for (let i = 0; i < columns * rows; i++) {
            const x = (i % columns - columns / 2) * 3;
            const z = (Math.floor(i / columns) - rows / 2) * 3;
            const height = random.range(2, 20);
            dummy.position.set(x, 0, z);
            dummy.scale.set(2, height, 2);
            dummy.updateMatrix();
            buildings.setMatrixAt(i, dummy.matrix);
            buildings.setColorAt(i, color.setHSL(0.55 + random.next() * 0.1, 0.2, 0.4 + random.next() * 0.3));
        }
        this.scene.add(buildings);

        const carMaterial = new MeshStandardMaterial(Color.fromHex(0xffffff));
        carMaterial.roughness = 0.4;
        carMaterial.metalness = 0.3;
        this.cars = new InstancedMesh(new BoxGeometry(0.8, 0.5, 1.6), carMaterial, carCount);
        this.cars.instanceMatrix.setUsage(Usage.DynamicDraw);
        for (let i = 0; i < carCount; i++) {
            this.carLanes[i] = (random.int(columns) - columns / 2) * 3 + 1.5;
            this.carOffsets[i] = random.next() * 360;
            this.carSpeeds[i] = random.range(4, 14);
            this.cars.setColorAt(i, color.setHSL(random.next(), 0.7, 0.5));
        }
        this.scene.add(this.cars);

        const geometries = [
            new SphereGeometry(1, 12, 8), new ConeGeometry(1, 2, 10), new CylinderGeometry(0.6, 0.6, 2, 12),
            new TorusGeometry(0.8, 0.3, 8, 16), new IcosahedronGeometry(1, 1), new BoxGeometry(1.2, 1.2, 1.2),
        ];
        for (let i = 0; i < propCount; i++) {
            const hue = random.next();
            const tint = () => new Color(1, 1, 1).setHSL(hue, 0.6, 0.5);
            let material: Material;
            switch (i % 4) {
                case 0: material = new MeshLambertMaterial(tint()); break;
                case 1: { const phong = new MeshPhongMaterial(tint()); phong.shininess = 60; material = phong; break; }
                case 2: { const standard = new MeshStandardMaterial(tint()); standard.roughness = 0.5; standard.metalness = 0.5; material = standard; break; }
                default: material = new MeshBasicMaterial(tint());
            }
            const prop = new Mesh(geometries[i % geometries.length], material);
            prop.position.set(random.range(-170, 170), random.range(22, 40), random.range(-140, 140));
            prop.scale.setScalar(random.range(1, 3));
            this.props.push(prop);
            this.scene.add(prop);
        }
    }

    update(time: number) {
        this.camera.position.set(Math.cos(time * 0.2) * 120, 45 + Math.sin(time * 0.5) * 10, Math.sin(time * 0.2) * 120);
        this.camera.lookAt(this.target);
        const dummy = this.dummy;
        for (let i = 0; i < carCount; i++) {
            const z = (this.carOffsets[i] + time * this.carSpeeds[i]) % 300 - 150;
            dummy.position.set(this.carLanes[i], 0.25, z);
            dummy.scale.set(1, 1, 1);
            dummy.updateMatrix();
            this.cars.setMatrixAt(i, dummy.matrix);
        }
        this.cars.instanceMatrix.markUpdated();
        this.props.forEach((prop, i) => prop.rotation.set(time + i, time * 0.5, 0));
    }
}
