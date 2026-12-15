import {
    Blending, BufferGeometry, Color, Float32BufferAttribute, FogExp2, Line, LineBasicMaterial, LineSegments, Points,
    PointsMaterial, Usage,
} from 'threekt';
import { CatmullRomCurve3 } from 'threekt/geometry';
import { Vector3 } from 'threekt/math';
import { BenchmarkScene, type BenchmarkGraphics } from './scene';

const pointCount = 200_000;
const segmentCount = 20_000;

/**
 * Dynamic buffers and blending: 200 000 additive points and 20 000 line segments whose positions are computed
 * on the CPU and uploaded every frame, and a 4 000-point spline. Mirrors `ParticlesBenchmark` in jvmExamples.
 */
export class ParticlesBenchmark extends BenchmarkScene {
    private readonly seeds = new Float32Array(pointCount * 3);
    private readonly segmentSeeds = new Float32Array(segmentCount * 2);
    private pointPositions!: Float32BufferAttribute;
    private segmentPositions!: Float32BufferAttribute;
    private spiral!: Line;
    private readonly target = new Vector3(0, 0, 0);

    constructor() { super('benchmark_particles', 'Particles and dynamic lines'); }

    setup(_graphics: BenchmarkGraphics) {
        const random = this.random;
        const { seeds, segmentSeeds } = this;
        this.scene.background = Color.fromHex(0x000000);
        this.scene.fog = new FogExp2(Color.fromHex(0x000000), 0.012);

        const positions = new Float32Array(pointCount * 3);
        const colors = new Float32Array(pointCount * 3);
        const color = new Color(1, 1, 1);
        for (let i = 0; i < pointCount; i++) {
            const radius = 5 + random.next() * 45;
            const angle = random.next() * Math.PI * 2;
            const height = random.range(-1, 1);
            seeds[i * 3] = radius;
            seeds[i * 3 + 1] = angle;
            seeds[i * 3 + 2] = height;
            color.setHSL(0.55 + radius / 50 * 0.4, 0.8, 0.5);
            colors[i * 3] = color.r;
            colors[i * 3 + 1] = color.g;
            colors[i * 3 + 2] = color.b;
        }
        const pointGeometry = new BufferGeometry();
        this.pointPositions = new Float32BufferAttribute(positions, 3);
        this.pointPositions.setUsage(Usage.DynamicDraw);
        pointGeometry.setAttribute('position', this.pointPositions);
        pointGeometry.setAttribute('color', new Float32BufferAttribute(colors, 3));
        const pointMaterial = new PointsMaterial(Color.fromHex(0xffffff));
        pointMaterial.size = 0.25;
        pointMaterial.vertexColors = true;
        pointMaterial.blending = Blending.Additive;
        pointMaterial.transparent = true;
        pointMaterial.depthWrite = false;
        const points = new Points(pointGeometry, pointMaterial);
        points.frustumCulled = false;
        this.scene.add(points);

        const segmentColors = new Float32Array(segmentCount * 6);
        for (let i = 0; i < segmentCount; i++) {
            segmentSeeds[i * 2] = random.next();
            segmentSeeds[i * 2 + 1] = random.next();
            color.setHSL(segmentSeeds[i * 2], 0.9, 0.6);
            for (let k = 0; k < 2; k++) {
                segmentColors[i * 6 + k * 3] = color.r;
                segmentColors[i * 6 + k * 3 + 1] = color.g;
                segmentColors[i * 6 + k * 3 + 2] = color.b;
            }
        }
        const segmentGeometry = new BufferGeometry();
        this.segmentPositions = new Float32BufferAttribute(new Float32Array(segmentCount * 6), 3);
        this.segmentPositions.setUsage(Usage.DynamicDraw);
        segmentGeometry.setAttribute('position', this.segmentPositions);
        segmentGeometry.setAttribute('color', new Float32BufferAttribute(segmentColors, 3));
        const segmentMaterial = new LineBasicMaterial();
        segmentMaterial.vertexColors = true;
        const segments = new LineSegments(segmentGeometry, segmentMaterial);
        segments.frustumCulled = false;
        this.scene.add(segments);

        const controlPoints = Array.from({ length: 24 }, (_, i) => {
            const angle = i / 24 * Math.PI * 8;
            return new Vector3(Math.cos(angle) * (10 + i), (i - 12) * 1.5, Math.sin(angle) * (10 + i));
        });
        const curve = new CatmullRomCurve3(controlPoints);
        this.spiral = new Line(new BufferGeometry().setFromPoints(curve.getPoints(4000)), new LineBasicMaterial(Color.fromHex(0xffcc66)));
        this.scene.add(this.spiral);
    }

    update(time: number) {
        this.camera.position.set(Math.cos(time * 0.1) * 70, 25 + Math.sin(time * 0.2) * 10, Math.sin(time * 0.1) * 70);
        this.camera.lookAt(this.target);

        const { seeds, segmentSeeds } = this;
        const positions = this.pointPositions.array;
        for (let i = 0; i < pointCount; i++) {
            const radius = seeds[i * 3];
            const angle = seeds[i * 3 + 1] + time * (8 / radius);
            const height = seeds[i * 3 + 2];
            positions[i * 3] = Math.cos(angle) * radius;
            positions[i * 3 + 1] = height * 4 + Math.sin(angle * 3 + time) * 2;
            positions[i * 3 + 2] = Math.sin(angle) * radius;
        }
        this.pointPositions.markUpdated();

        const lines = this.segmentPositions.array;
        for (let i = 0; i < segmentCount; i++) {
            const a = segmentSeeds[i * 2] * Math.PI * 2 + time * 0.3;
            const b = segmentSeeds[i * 2 + 1] * Math.PI + Math.sin(time + i * 0.01);
            const radius = 30 + Math.sin(time * 2 + i) * 3;
            const x = Math.cos(a) * Math.sin(b) * radius;
            const y = Math.cos(b) * radius;
            const z = Math.sin(a) * Math.sin(b) * radius;
            lines[i * 6] = x * 0.95;
            lines[i * 6 + 1] = y * 0.95;
            lines[i * 6 + 2] = z * 0.95;
            lines[i * 6 + 3] = x;
            lines[i * 6 + 4] = y;
            lines[i * 6 + 5] = z;
        }
        this.segmentPositions.markUpdated();

        this.spiral.rotation.y = time * 0.5;
    }
}
