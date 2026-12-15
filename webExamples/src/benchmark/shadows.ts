import {
    AmbientLight, Color, DirectionalLight, Mesh, MeshStandardMaterial, OrthographicCamera, PointLight, SpotLight,
} from 'threekt';
import { BoxGeometry, CylinderGeometry, PlaneGeometry, SphereGeometry, TorusKnotGeometry } from 'threekt/geometry';
import { Vector3 } from 'threekt/math';
import { BenchmarkScene, type BenchmarkGraphics } from './scene';

/**
 * Shadow mapping: 48 lit physical objects that cast and receive shadows from a directional light, two spot
 * lights and two point lights, which render the scene into the shadow atlas nine more times each frame.
 * Mirrors `ShadowsBenchmark` in jvmExamples.
 */
export class ShadowsBenchmark extends BenchmarkScene {
    private readonly objects: Mesh[] = [];
    private readonly baseHeights: number[] = [];
    private readonly spots: SpotLight[] = [];
    private readonly points: PointLight[] = [];
    private readonly target = new Vector3(0, 1, 0);

    constructor() { super('benchmark_shadows', 'Shadows and lights'); }

    setup(graphics: BenchmarkGraphics) {
        const random = this.random;
        graphics.setShadows(true);
        this.scene.background = Color.fromHex(0x202028);
        this.scene.add(new AmbientLight(Color.fromHex(0x404050), 0.5));

        const floorMaterial = new MeshStandardMaterial(Color.fromHex(0x808080));
        floorMaterial.roughness = 0.9;
        const floor = new Mesh(new PlaneGeometry(80, 80).rotateX(-Math.PI / 2), floorMaterial);
        floor.receiveShadow = true;
        this.scene.add(floor);

        const sun = new DirectionalLight(Color.fromHex(0xfff4e0), 1.5);
        sun.position.set(20, 30, 10);
        sun.castShadow = true;
        sun.shadow.mapSize.set(2048, 2048);
        const shadowCamera = sun.shadow.camera as OrthographicCamera;
        shadowCamera.left = -30;
        shadowCamera.right = 30;
        shadowCamera.top = 30;
        shadowCamera.bottom = -30;
        shadowCamera.near = 1;
        shadowCamera.far = 100;
        shadowCamera.updateProjectionMatrix();
        this.scene.add(sun);

        for (let i = 0; i < 2; i++) {
            const spot = new SpotLight(new Color(1, 1, 1).setHSL(i * 0.5, 0.8, 0.6), 300, 0, Math.PI / 6, 0.3);
            spot.castShadow = true;
            spot.shadow.mapSize.set(1024, 1024);
            this.scene.add(spot);
            this.scene.add(spot.target);
            this.spots.push(spot);
        }
        for (let i = 0; i < 2; i++) {
            const point = new PointLight(new Color(1, 1, 1).setHSL(0.25 + i * 0.5, 0.8, 0.6), 80, 0, 2);
            point.castShadow = true;
            point.shadow.mapSize.set(512, 512);
            this.scene.add(point);
            this.points.push(point);
        }

        const geometries = [
            new TorusKnotGeometry(1, 0.35, 128, 16), new SphereGeometry(1, 32, 16),
            new BoxGeometry(1.5, 1.5, 1.5), new CylinderGeometry(0.7, 0.7, 2, 24),
        ];
        for (let i = 0; i < 48; i++) {
            const material = new MeshStandardMaterial(new Color(1, 1, 1).setHSL(random.next(), 0.5, 0.5));
            material.roughness = random.range(0.2, 0.9);
            material.metalness = random.range(0, 0.6);
            const mesh = new Mesh(geometries[i % geometries.length], material);
            const ring = 6 + (i % 3) * 6;
            const angle = i / 48 * Math.PI * 2;
            const height = random.range(1.5, 4);
            mesh.position.set(Math.cos(angle) * ring, height, Math.sin(angle) * ring);
            mesh.castShadow = true;
            mesh.receiveShadow = true;
            this.objects.push(mesh);
            this.baseHeights.push(height);
            this.scene.add(mesh);
        }
    }

    update(time: number) {
        this.camera.position.set(Math.cos(time * 0.15) * 30, 18, Math.sin(time * 0.15) * 30);
        this.camera.lookAt(this.target);
        this.spots.forEach((spot, i) => {
            const angle = time * 0.4 + i * Math.PI;
            spot.position.set(Math.cos(angle) * 15, 20, Math.sin(angle) * 15);
            spot.target.position.set(Math.cos(angle + 1) * 5, 0, Math.sin(angle + 1) * 5);
        });
        this.points.forEach((point, i) => {
            const angle = -time * 0.7 + i * Math.PI;
            point.position.set(Math.cos(angle) * 9, 4 + Math.sin(time + i) * 1.5, Math.sin(angle) * 9);
        });
        this.objects.forEach((mesh, i) => {
            mesh.rotation.set(time * 0.7 + i, time * 0.4, 0);
            mesh.position.y = this.baseHeights[i] + Math.sin(time * 1.5 + i) * 0.5;
        });
    }
}
