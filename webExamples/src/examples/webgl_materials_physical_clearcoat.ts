import {
  Color,
  ColorSpace,
  ImageTexture,
  Mesh,
  MeshBasicMaterial,
  MeshPhysicalMaterial,
  PointLight,
  Wrapping
} from 'threekt';
import {SphereGeometry} from 'threekt/geometry';
import {ToneMapping} from 'threekt/render-gl';
import carbon from './assets/physical/Carbon.png?url';
import carbonNormal from './assets/physical/Carbon_Normal.png?url';
import waterNormal from './assets/physical/Water_1_M_Normal.jpg?url';
import golf from './assets/physical/golfball.jpg?url';
import scratches from './assets/physical/Scratched_gold_01_1K_Normal.png?url';
import {loadHdrPisa} from './hdrEnvironments';
import {loadImageTexture} from './loadImageTexture';
import {orbitExample} from './orbitExample';

function flakeTexture() {
    const canvas = document.createElement('canvas');
    canvas.width = canvas.height = 512;
    const context = canvas.getContext('2d')!;
    context.fillStyle = '#8080ff';
    context.fillRect(0, 0, 512, 512);
    for (let i = 0; i < 4000; i++) {
        const x = Math.random() - 0.5;
        const y = Math.random() - 0.5;
        const z = Math.sqrt(1 - x * x - y * y);
        context.fillStyle = `rgb(${(x * 0.5 + 0.5) * 255}, ${(y * 0.5 + 0.5) * 255}, ${(z * 0.5 + 0.5) * 255})`;
        context.beginPath();
        context.arc(Math.random() * 512, Math.random() * 512, 1 + Math.random() * 2, 0, Math.PI * 2);
        context.fill();
    }
    const texture = new ImageTexture(canvas);
    texture.colorSpace = ColorSpace.None;
    texture.wrapS = texture.wrapT = Wrapping.Repeat;
    texture.repeat.set(10, 6);
    texture.anisotropy = 16;
    return texture;
}

export async function createExample(canvas: HTMLCanvasElement) {
    const [environment, [carbonMap, carbonBump, water, golfBall, coat]] = await Promise.all([
        loadHdrPisa(), Promise.all([carbon, carbonNormal, waterNormal, golf, scratches].map(loadImageTexture)),
    ]);
    const view = orbitExample(canvas, [0, 0, 10], [0, 0, 0], 27, 0.25, 50);
    view.controls.minDistance = 3;
    view.controls.maxDistance = 30;
    view.renderer.toneMapping = ToneMapping.Neutral;
    view.renderer.toneMappingExposure = 1.25;
    view.scene.environment = environment;
    for (const texture of [carbonBump, water, golfBall, coat]) texture.colorSpace = ColorSpace.None;
    for (const texture of [carbonMap, carbonBump]) {
        texture.wrapS = texture.wrapT = Wrapping.Repeat;
        texture.repeat.setScalar(10);
    }
    const materials = [0x0000ff, 0xffffff, 0xffffff, 0xff0000].map(hex => {
        const material = new MeshPhysicalMaterial(Color.fromHex(hex));
        material.clearcoat = 1;
        return material;
    });
    const [paint, fibers, ball, lacquer] = materials;
    Object.assign(paint, { metalness: 0.9, roughness: 0.5, clearcoatRoughness: 0.1, normalMap: flakeTexture() });
    paint.normalScale.setScalar(0.15);
    Object.assign(fibers, { roughness: 0.5, clearcoatRoughness: 0.1, map: carbonMap, normalMap: carbonBump });
    Object.assign(ball, { roughness: 0.1, normalMap: golfBall, clearcoatNormalMap: coat });
    Object.assign(lacquer, { metalness: 1, normalMap: water, clearcoatNormalMap: coat });
    lacquer.normalScale.setScalar(0.15);
    ball.clearcoatNormalScale.set(2, -2);
    lacquer.clearcoatNormalScale.set(2, -2);
    const geometry = new SphereGeometry(0.8, 64, 32);
    materials.forEach((material, index) => {
        const mesh = new Mesh(geometry, material);
        mesh.position.set(index % 2 ? 1 : -1, index < 2 ? 1 : -1, 0);
        view.scene.add(mesh);
    });
    const lamp = new Mesh(new SphereGeometry(0.05, 8, 8), new MeshBasicMaterial());
    lamp.add(new PointLight(Color.fromHex(0xffffff), 30));
    view.scene.add(lamp);
    return view.frame(t => lamp.position.set(Math.sin(t * 0.7) * 3, Math.cos(t * 0.5) * 4, Math.cos(t * 0.3) * 3));
}
