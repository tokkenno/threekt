import {
    AmbientLight,
    Color,
    DirectionalLight,
    Fog,
    Group,
    Mesh,
    MeshPhongMaterial,
    OrthographicCamera,
    PerspectiveCamera,
    SpotLight
} from 'threekt';
import {CylinderGeometry, PlaneGeometry, TorusKnotGeometry} from 'threekt/geometry';
import {ShadowMapType} from 'threekt/render-gl';
import {addRange, examplePanel} from './exampleControls';
import {orbitExample} from './orbitExample';

export function createExample(canvas: HTMLCanvasElement) {
    const view = orbitExample(canvas, [0, 10, 30], [0, 2, 0], 45, 1);
    view.scene.background = Color.fromHex(0x222244);
    view.scene.fog = new Fog(Color.fromHex(0x222244), 50, 100);
    view.renderer.shadowMap.enabled = true;
    view.renderer.shadowMap.type = ShadowMapType.VSM;
    view.scene.add(new AmbientLight(Color.fromHex(0x444444)));
    const spot = new SpotLight(Color.fromHex(0xff8888), 400, 0, Math.PI / 5, 0.3);
    spot.position.set(8, 10, 5);
    spot.castShadow = true;
    const spotCamera = spot.shadow.camera as PerspectiveCamera;
    spotCamera.near = 8;
    spotCamera.far = 200;
    spot.shadow.mapSize.setScalar(256);
    spot.shadow.bias = -0.002;
    spot.shadow.radius = 4;
    view.scene.add(spot);
    const directional = new DirectionalLight(Color.fromHex(0x8888ff), 3);
    directional.position.set(3, 12, 17);
    directional.castShadow = true;
    const camera = directional.shadow.camera as OrthographicCamera;
    camera.near = 0.1; camera.far = 500;
    camera.left = camera.bottom = -17;
    camera.right = camera.top = 17;
    directional.shadow.radius = 4;
    directional.shadow.bias = -0.0005;
    const group = new Group();
    group.add(directional);
    view.scene.add(group);
    const material = new MeshPhongMaterial(Color.fromHex(0x999999));
    material.shininess = 0;
    material.specular.setHex(0x222222);
    const knot = new Mesh(new TorusKnotGeometry(25, 8, 75, 20), material);
    knot.scale.setScalar(1 / 18);
    knot.position.y = 3;
    knot.castShadow = knot.receiveShadow = true;
    view.scene.add(knot);
    const pillarGeometry = new CylinderGeometry(0.75, 0.75, 7, 32);
    for (const x of [-8, 8]) for (const z of [-8, 8]) {
        const pillar = new Mesh(pillarGeometry, material);
        pillar.position.set(x, 3.5, z);
        pillar.castShadow = pillar.receiveShadow = true;
        view.scene.add(pillar);
    }
    const ground = new Mesh(new PlaneGeometry(200, 200), material);
    ground.rotation.x = -Math.PI / 2;
    ground.scale.setScalar(3);
    ground.castShadow = ground.receiveShadow = true;
    view.scene.add(ground);
    const panel = examplePanel(canvas);
    for (const [name, shadow] of [['Spot', spot.shadow], ['Directional', directional.shadow]] as const) {
        addRange(panel, `${name} radius`, 0, 25, 4, n => { shadow.radius = n; }, 1);
        addRange(panel, `${name} samples`, 1, 25, 8, n => { shadow.blurSamples = n; }, 1);
    }
    return view.frame(seconds => {
        knot.rotation.set(seconds * 0.25, seconds * 0.5, 0);
        group.rotation.y = seconds * 0.7;
    }, () => panel.remove());
}
