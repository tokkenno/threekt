import {
  AmbientLight,
  Color,
  DirectionalLight,
  Fog,
  Mesh,
  MeshPhongMaterial,
  MeshStandardMaterial,
  OrthographicCamera
} from 'threekt';
import {AnimationMixer} from 'threekt/animation';
import {BoxGeometry, PlaneGeometry} from 'threekt/geometry';
import {FontLoader, TextGeometry} from 'threekt/loaders-fonts';
import {ShadowMapType} from 'threekt/render-gl';
import horse from './assets/horse/Horse.glb?url';
import font from './assets/fonts/helvetiker_bold.typeface.json?raw';
import {addRange, addToggle, examplePanel} from './exampleControls';
import {loadGltf} from './loadGltf';
import {orbitExample} from './orbitExample';

export async function createExample(canvas: HTMLCanvasElement) {
    const model = await loadGltf(horse);
    const view = orbitExample(canvas, [700, 50, 1900], [0, -75, 25], 29, 1, 10000);
    const background = Color.fromHex(0x59472b);
    view.scene.background = background;
    view.scene.fog = new Fog(background, 1000, 10000);
    view.scene.add(new AmbientLight(Color.fromHex(0xffffff)));
    const light = new DirectionalLight(Color.fromHex(0xffffff), 3);
    light.position.set(0, 1500, 1000);
    light.castShadow = true;
    light.shadow.bias = 0.0001;
    light.shadow.mapSize.setScalar(1024);
    const camera = light.shadow.camera as OrthographicCamera;
    camera.top = camera.right = 2000;
    camera.bottom = camera.left = -2000;
    camera.near = 1200;
    camera.far = 2500;
    camera.updateProjectionMatrix();
    view.scene.add(light);
    view.renderer.shadowMap.enabled = true;
    view.renderer.shadowMap.type = ShadowMapType.PCF;
    const floor = -250;
    const sand = new MeshPhongMaterial(Color.fromHex(0xffdd99));
    const ground = new Mesh(new PlaneGeometry(10000, 10000), sand);
    ground.position.y = floor;
    ground.rotation.x = -Math.PI / 2;
    ground.receiveShadow = true;
    view.scene.add(ground);
    for (const [width, height, depth] of [[1500, 220, 150], [1600, 170, 250]]) {
        const base = new Mesh(new BoxGeometry(width, height, depth), sand);
        base.position.set(0, floor - 50, 20);
        base.castShadow = base.receiveShadow = true;
        view.scene.add(base);
    }
    const letters = new TextGeometry('THREE.JS', Object.assign(new TextGeometry.Parameters(), {
        font: new FontLoader().parse(font), size: 200, depth: 50, bevelEnabled: true, bevelSize: 5, bevelThickness: 2,
    }));
    letters.computeBoundingBox();
    const text = new Mesh(letters, new MeshPhongMaterial(Color.fromHex(0xff0000)));
    text.position.set(-(letters.boundingBox!.min.x + letters.boundingBox!.max.x) / 2, floor + 67, 0);
    text.castShadow = text.receiveShadow = true;
    view.scene.add(text);
    const mixer = new AnimationMixer(view.scene);
    const geometry = model.loadGeometry(0);
    const material = new MeshStandardMaterial();
    material.vertexColors = true;
    const herds = Array.from({length: 601}, (_, i) => {
        const mesh = new Mesh(geometry, material);
        mesh.position.set(100 - Math.random() * 3000, floor, -600 + i * 2);
        mesh.rotation.y = Math.PI / 2;
        mesh.castShadow = mesh.receiveShadow = true;
        const clip = model.loadAnimation(0, () => mesh.uuid);
        view.scene.add(mesh);
        mixer.clipAction(clip).setDuration(1).play();
        return mesh;
    });
    const panel = examplePanel(canvas);
    const stats = document.createElement('output');
    panel.append(stats);
    let count = herds.length;
    addRange(panel, 'Horses', 1, herds.length, count, value => {
        count = value;
        herds.forEach((mesh, i) => { mesh.visible = i < count; });
    }, 1);
    addToggle(panel, 'Shadows', true, value => { view.renderer.shadowMap.enabled = value; });
    let last = 0, sampled = 0, frames = 0;
    return view.frame(seconds => {
        const delta = Math.min(0.1, seconds - last);
        last = seconds;
        mixer.update(delta);
        for (const mesh of herds) {
            mesh.position.x += 550 * delta;
            if (mesh.position.x > 2000) mesh.position.x = -1000 - Math.random() * 500;
        }
        frames++;
        if (seconds - sampled >= 0.5) {
            stats.value = Math.round(frames / (seconds - sampled)) + ' FPS';
            frames = 0;
            sampled = seconds;
        }
    }, () => panel.remove());
}
