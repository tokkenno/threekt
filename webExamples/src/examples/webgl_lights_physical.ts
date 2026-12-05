import {Color, ColorSpace, HemisphereLight, Mesh, MeshStandardMaterial, PointLight, Wrapping} from 'threekt';
import {BoxGeometry, PlaneGeometry, SphereGeometry} from 'threekt/geometry';
import {ToneMapping} from 'threekt/render-gl';
import wood from './assets/hardwood2_diffuse.jpg?url';
import brick from './assets/brick_diffuse.jpg?url';
import earth from './assets/earth_atmos_2048.jpg?url';
import woodBump from './assets/physical/hardwood2_bump.jpg?url';
import woodRoughness from './assets/physical/hardwood2_roughness.jpg?url';
import brickBump from './assets/physical/brick_bump.jpg?url';
import earthMask from './assets/physical/earth_specular_2048.jpg?url';
import {addRange, addSelect, addToggle, examplePanel} from './exampleControls';
import {loadImageTexture} from './loadImageTexture';
import {orbitExample} from './orbitExample';

export async function createExample(canvas: HTMLCanvasElement) {
    const [floorMap, floorBump, floorRoughness, brickMap, brickHeight, globeMap, globeMetal] =
        await Promise.all([wood, woodBump, woodRoughness, brick, brickBump, earth, earthMask].map(loadImageTexture));
    const view = orbitExample(canvas, [-4, 2, 4], [0, 0.6, 0], 50, 0.1, 100);
    view.renderer.shadowMap.enabled = true;
    view.renderer.toneMapping = ToneMapping.Neutral;
    view.renderer.toneMappingExposure = 0.68 ** 5;
    for (const texture of [floorBump, floorRoughness, brickHeight, globeMetal]) texture.colorSpace = ColorSpace.None;
    for (const texture of [floorMap, floorBump, floorRoughness, brickMap, brickHeight]) {
        texture.wrapS = texture.wrapT = Wrapping.Repeat;
        texture.repeat.setScalar(texture === brickMap || texture === brickHeight ? 1 : 10);
    }

    const floorMaterial = new MeshStandardMaterial();
    floorMaterial.roughness = 0.8;
    floorMaterial.map = floorMap;
    floorMaterial.bumpMap = floorBump;
    floorMaterial.bumpScale = 0.02;
    floorMaterial.roughnessMap = floorRoughness;
    const floor = new Mesh(new PlaneGeometry(20, 20), floorMaterial);
    floor.receiveShadow = true;
    floor.rotation.x = -Math.PI / 2;
    view.scene.add(floor);
    const brickMaterial = new MeshStandardMaterial();
    brickMaterial.map = brickMap;
    brickMaterial.bumpMap = brickHeight;
    brickMaterial.bumpScale = 0.02;
    const boxGeometry = new BoxGeometry(0.5, 0.5, 0.5);
    for (const [x, z] of [[-0.5, -1], [0, -5], [7, 0]]) {
        const box = new Mesh(boxGeometry, brickMaterial);
        box.position.set(x, 0.25, z);
        box.castShadow = true;
        view.scene.add(box);
    }
    const ballMaterial = new MeshStandardMaterial();
    ballMaterial.map = globeMap;
    ballMaterial.metalnessMap = globeMetal;
    ballMaterial.metalness = 0.6;
    ballMaterial.roughness = 0.5;
    const ball = new Mesh(new SphereGeometry(0.25, 32, 32), ballMaterial);
    ball.position.set(1, 0.25, 1);
    ball.rotation.y = Math.PI;
    ball.castShadow = true;
    view.scene.add(ball);

    const ambient = new HemisphereLight(Color.fromHex(0xddeeff), Color.fromHex(0x0f0e0d), 0.0001);
    const bulb = new PointLight(Color.fromHex(0xffee88), 1, 100, 2);
    bulb.power = 400;
    bulb.castShadow = true;
    bulb.shadow.mapSize.setScalar(256);
    const bulbMaterial = new MeshStandardMaterial();
    bulbMaterial.emissive.setHex(0xffffee);
    bulb.add(new Mesh(new SphereGeometry(0.02, 16, 8), bulbMaterial));
    view.scene.add(ambient);
    view.scene.add(bulb);

    const panel = examplePanel(canvas);
    addSelect(panel, 'Bulb power', { 110000: '110,000 lm', 3500: '3,500 lm', 1700: '1,700 lm', 800: '800 lm', 400: '400 lm', 180: '180 lm', 20: '20 lm', 0: 'Off' }, '400', value => { bulb.power = Number(value); });
    addSelect(panel, 'Ambient light', { 0.0001: 'Moonless night', 0.5: 'Full moon', 50: 'Living room', 350: 'Office', 1000: 'Overcast', 18000: 'Daylight', 50000: 'Direct sun' }, '0.0001', value => { ambient.intensity = Number(value); });
    addRange(panel, 'Exposure', 0, 1, 0.68, n => { view.renderer.toneMappingExposure = n ** 5; });
    addToggle(panel, 'Shadows', true, enabled => { view.renderer.shadowMap.enabled = bulb.castShadow = enabled; });
    return view.frame(seconds => {
        bulb.position.set(0, Math.cos(seconds * 0.5) * 0.75 + 1.25, 0);
        bulbMaterial.emissiveIntensity = bulb.intensity / 0.0004;
    }, () => panel.remove());
}
