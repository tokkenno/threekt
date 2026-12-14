import {
  Color,
  DirectionalLight,
  Fog,
  HemisphereLight,
  InstancedMesh,
  Mesh,
  MeshStandardMaterial,
  Object3D,
  OrthographicCamera
} from 'threekt';
import {AnimationMixer} from 'threekt/animation';
import {PlaneGeometry} from 'threekt/geometry';
import horse from './assets/horse/Horse.glb?url';
import {loadGltf} from './loadGltf';
import {orbitExample} from './orbitExample';

export async function createExample(canvas: HTMLCanvasElement) {
    const model = await loadGltf(horse);
    const dummy = model.scene.children.asJsReadonlyArrayView()[0] as Mesh;
    const mixer = new AnimationMixer(model.scene);
    mixer.clipAction(model.animations[0]).play();
    const view = orbitExample(canvas, [0, 2500, 3000], [0, 0, 0], 60, 100, 10000);
    const sky = Color.fromHex(0x99ddff);
    view.scene.background = sky;
    view.scene.fog = new Fog(sky, 5000, 10000);
    view.scene.add(new HemisphereLight(sky, Color.fromHex(0x669933), 0.5));
    const sun = new DirectionalLight(Color.fromHex(0xffffff), 2);
    sun.position.set(2000, 4000, 2000);
    sun.castShadow = true;
    sun.shadow.mapSize.setScalar(2048);
    sun.shadow.bias = -0.0001;
    const shadowCamera = sun.shadow.camera as OrthographicCamera;
    shadowCamera.left = shadowCamera.bottom = -5000;
    shadowCamera.right = shadowCamera.top = 5000;
    shadowCamera.far = 10000;
    shadowCamera.updateProjectionMatrix();
    view.renderer.shadowMap.enabled = true;
    view.scene.add(sun);
    const ground = new Mesh(new PlaneGeometry(1000000, 1000000), new MeshStandardMaterial(Color.fromHex(0x669933)));
    ground.receiveShadow = true;
    ground.rotation.x = -Math.PI / 2;
    view.scene.add(ground);

    const herd = new InstancedMesh(dummy.geometry, dummy.material, 1024);
    herd.castShadow = true;
    const transform = new Object3D();
    const color = Color.fromHex(0xffffff);
    const offsets = Float32Array.from({length: herd.count}, () => Math.random() * 3);
    for (let i = 0; i < herd.count; i++) {
        transform.position.set(4800 - 300 * Math.floor(i / 32) + 200 * Math.random(), 0, 4800 - 300 * (i % 32));
        transform.updateMatrix();
        herd.setMatrixAt(i, transform.matrix);
        herd.setColorAt(i, color.setHSL(Math.random(), 0.5, 0.66));
    }
    herd.instanceMatrix.markUpdated();
    view.scene.add(herd);
    return view.frame(seconds => {
        view.camera.position.set(Math.sin(seconds / 10) * 3000, 1500 + 1000 * Math.cos(seconds / 5), Math.cos(seconds / 10) * 3000);
        for (let i = 0; i < herd.count; i++) {
            mixer.setTime(seconds + offsets[i]);
            herd.setMorphAt(i, dummy);
        }
        herd.morphTexture?.markUpdated();
    }, () => herd.morphTexture?.dispose());
}
