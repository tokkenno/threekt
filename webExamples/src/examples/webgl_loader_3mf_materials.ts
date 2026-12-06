import {Color, DirectionalLight, HemisphereLight, Mesh, MeshPhongMaterial, OrthographicCamera} from 'threekt';
import {PlaneGeometry} from 'threekt/geometry';
import {ThreeMFLoader} from 'threekt/loaders-3mf';
import {ShadowMapType} from 'threekt/render-gl';
import truck from './assets/3mf/truck.3mf?url';
import {orbitExample} from './orbitExample';

export async function createExample(canvas: HTMLCanvasElement) {
    const response = await fetch(truck);
    if (!response.ok) throw new Error(`Could not load 3MF (HTTP ${response.status}).`);
    const model = new ThreeMFLoader().parse(new Int8Array(await response.arrayBuffer()));
    model.traverse(object => { if (object instanceof Mesh) object.castShadow = true; });
    const view = orbitExample(canvas, [-50, 50, 100], [0, 20, 0], 45, 1, 1000);
    view.scene.background = Color.fromHex(0xa0a0a0);
    view.controls.enablePan = false;
    view.controls.minDistance = 50;
    view.controls.maxDistance = 200;
    view.renderer.shadowMap.enabled = true;
    view.renderer.shadowMap.type = ShadowMapType.PCF;
    model.rotation.x = -Math.PI / 2;
    view.scene.add(model);
    view.scene.add(new HemisphereLight(Color.fromHex(0xffffff), Color.fromHex(0x8d8d8d), 3));
    const light = new DirectionalLight(Color.fromHex(0xffffff), 3);
    light.position.set(0, 40, 50);
    light.castShadow = true;
    const shadow = light.shadow.camera as OrthographicCamera;
    shadow.top = 50;
    shadow.bottom = shadow.left = -25;
    shadow.right = 25;
    shadow.far = 200;
    light.shadow.mapSize.setScalar(1024);
    view.scene.add(light);
    const ground = new Mesh(new PlaneGeometry(1000, 1000), new MeshPhongMaterial(Color.fromHex(0xcbcbcb)));
    ground.position.y = 11;
    ground.rotation.x = -Math.PI / 2;
    ground.receiveShadow = true;
    view.scene.add(ground);
    return view.frame();
}
