import {
    Color, ColorSpace, DirectionalLight, Float32DataTexture, Mesh, MeshBasicMaterial, MeshPhysicalMaterial,
    MeshStandardMaterial, PerspectiveCamera, PointLight, TextureMapping, Uint8DataTexture, Wrapping,
} from 'threekt';
import { BoxGeometry, PlaneGeometry, SphereGeometry, TorusGeometry } from 'threekt/geometry';
import { Vector3 } from 'threekt/math';
import { BenchmarkScene, type BenchmarkGraphics, type OffscreenTarget } from './scene';

/**
 * Physically based shading: a procedural HDR environment prefiltered for 48 metallic-roughness spheres and
 * six physical tori, sorted transparent boxes, a textured floor, and a second camera that draws the scene
 * into a render target shown on a screen every frame. Mirrors `PbrBenchmark` in jvmExamples.
 */
export class PbrBenchmark extends BenchmarkScene {
    private readonly spheres: Mesh[] = [];
    private readonly tori: Mesh[] = [];
    private readonly boxes: Mesh[] = [];
    private readonly screenCamera = new PerspectiveCamera(50, 1, 0.1, 100);
    private screen!: Mesh;
    private offscreen!: OffscreenTarget;
    private readonly target = new Vector3(0, 1.5, 0);

    constructor() { super('benchmark_pbr', 'PBR, environment and render to texture'); }

    setup(graphics: BenchmarkGraphics) {
        const random = this.random;
        this.scene.background = Color.fromHex(0x10141c);
        this.scene.environment = this.track(createEnvironment());

        const sun = new DirectionalLight(Color.fromHex(0xffffff), 1.5);
        sun.position.set(5, 10, 7);
        this.scene.add(sun);
        const lamp = new PointLight(Color.fromHex(0xff9944), 30, 0, 2);
        lamp.position.set(0, 4, 4);
        this.scene.add(lamp);

        const floorMaterial = new MeshStandardMaterial(Color.fromHex(0xffffff));
        floorMaterial.map = this.track(createChecker());
        floorMaterial.roughness = 0.8;
        this.scene.add(new Mesh(new PlaneGeometry(40, 40).rotateX(-Math.PI / 2), floorMaterial));

        const sphere = new SphereGeometry(0.8, 48, 32);
        for (let row = 0; row < 6; row++) {
            for (let column = 0; column < 8; column++) {
                const material = new MeshStandardMaterial(new Color(1, 1, 1).setHSL(random.next(), 0.6, 0.55));
                material.metalness = column / 7;
                material.roughness = row / 5;
                const mesh = new Mesh(sphere, material);
                mesh.position.set((column - 3.5) * 2, 1 + row * 1.9, -4);
                this.spheres.push(mesh);
                this.scene.add(mesh);
            }
        }

        const torus = new TorusGeometry(0.7, 0.28, 32, 96);
        for (let i = 0; i < 6; i++) {
            const material = new MeshPhysicalMaterial(new Color(1, 1, 1).setHSL(i / 6, 0.7, 0.5));
            material.roughness = 0.15;
            material.metalness = 0;
            material.ior = 1.3 + i * 0.1;
            material.specularIntensity = 1;
            const mesh = new Mesh(torus, material);
            mesh.position.set((i - 2.5) * 2.5, 1, 2);
            this.tori.push(mesh);
            this.scene.add(mesh);
        }

        const box = new BoxGeometry(1, 1, 1);
        for (let i = 0; i < 12; i++) {
            const material = new MeshStandardMaterial(new Color(1, 1, 1).setHSL(random.next(), 0.8, 0.6));
            material.transparent = true;
            material.opacity = 0.4;
            material.roughness = 0.1;
            const mesh = new Mesh(box, material);
            mesh.position.set(random.range(-8, 8), random.range(0.5, 3), random.range(4, 8));
            this.boxes.push(mesh);
            this.scene.add(mesh);
        }

        this.offscreen = graphics.createTarget(512, 512);
        const screenMaterial = new MeshBasicMaterial();
        screenMaterial.map = this.offscreen.texture;
        this.screen = new Mesh(new PlaneGeometry(6, 6), screenMaterial);
        this.screen.position.set(-11, 3.5, 0);
        this.screen.rotation.y = Math.PI / 3;
        this.scene.add(this.screen);
        this.screenCamera.position.set(0, 6, 12);
    }

    update(time: number) {
        this.camera.position.set(Math.cos(time * 0.25) * 14, 6 + Math.sin(time * 0.3) * 2, 10 + Math.sin(time * 0.25) * 4);
        this.camera.lookAt(this.target);
        this.screenCamera.position.set(Math.sin(time * 0.6) * 10, 4, 10);
        this.screenCamera.lookAt(this.target);
        this.spheres.forEach((mesh, i) => { mesh.rotation.y = time + i * 0.1; });
        this.tori.forEach((mesh, i) => mesh.rotation.set(time + i, time * 0.5, 0));
        this.boxes.forEach((mesh, i) => mesh.rotation.set(time * 0.3, time * 0.6 + i, 0));
    }

    render(graphics: BenchmarkGraphics) {
        this.screen.visible = false;
        this.offscreen.render(this.scene, this.screenCamera);
        this.screen.visible = true;
        super.render(graphics);
    }

    dispose() {
        this.offscreen.dispose();
        super.dispose();
    }
}

/** A 2:1 sky panorama in linear HDR: a gradient from horizon to zenith, a dark ground and a bright sun. */
function createEnvironment() {
    const width = 256;
    const height = 128;
    const data = new Float32Array(width * height * 4);
    const sun = new Vector3(Math.cos(0.6) * Math.cos(Math.PI / 2), Math.sin(0.6), Math.cos(0.6) * Math.sin(Math.PI / 2));
    const direction = new Vector3();
    const sunSize = Math.cos(0.08);
    for (let y = 0; y < height; y++) {
        const elevation = ((y + 0.5) / height - 0.5) * Math.PI;
        for (let x = 0; x < width; x++) {
            const azimuth = (x + 0.5) / width * Math.PI * 2;
            direction.set(Math.cos(elevation) * Math.cos(azimuth), Math.sin(elevation), Math.cos(elevation) * Math.sin(azimuth));
            let r: number, g: number, b: number;
            if (elevation > 0) {
                const k = elevation / (Math.PI / 2);
                r = 0.9 + (0.2 - 0.9) * k;
                g = 0.85 + (0.4 - 0.85) * k;
                b = 0.8 + (0.9 - 0.8) * k;
            } else {
                r = 0.25; g = 0.2; b = 0.15;
            }
            if (direction.dot(sun) > sunSize) {
                r += 40; g += 38; b += 32;
            }
            const index = (y * width + x) * 4;
            data[index] = r;
            data[index + 1] = g;
            data[index + 2] = b;
            data[index + 3] = 1;
        }
    }
    const texture = new Float32DataTexture(data, width, height);
    texture.mapping = TextureMapping.EquirectangularReflection;
    texture.colorSpace = ColorSpace.LinearSRGB;
    return texture;
}

/** A 256 × 256 checkerboard of 32-pixel squares, repeated eight times on the floor. */
function createChecker() {
    const size = 256;
    const data = new Int8Array(size * size * 4);
    for (let y = 0; y < size; y++) {
        for (let x = 0; x < size; x++) {
            const value = (Math.floor(x / 32) + Math.floor(y / 32)) % 2 === 0 ? 0xdd : 0x44;
            const index = (y * size + x) * 4;
            data[index] = value;
            data[index + 1] = value;
            data[index + 2] = value;
            data[index + 3] = 0xff;
        }
    }
    const texture = new Uint8DataTexture(data, size, size);
    texture.wrapS = Wrapping.Repeat;
    texture.wrapT = Wrapping.Repeat;
    texture.repeat.set(8, 8);
    texture.anisotropy = 4;
    texture.colorSpace = ColorSpace.SRGB;
    return texture;
}
