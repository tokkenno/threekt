import {
  Color,
  DirectionalLight,
  Fog,
  HemisphereLight,
  Mesh,
  MeshPhongMaterial,
  type Object3D,
  SkinnedMesh
} from 'threekt';
import {PlaneGeometry} from 'threekt/geometry';
import {orbitExample} from './orbitExample';

export function characterStage(canvas: HTMLCanvasElement, distance = 4, targetHeight = 1) {
    const view = orbitExample(canvas, [0, targetHeight + 0.6, distance], [0, targetHeight, 0], 45, 0.1, 100);
    const background = Color.fromHex(0xa0a0a0);
    view.scene.background = background;
    view.scene.fog = new Fog(background, 12, 50);
    view.scene.add(new HemisphereLight(Color.fromHex(0xffffff), Color.fromHex(0x444444), 1.8));
    const key = new DirectionalLight(Color.fromHex(0xffffff), 2.5);
    key.position.set(-3, 5, 3);
    key.castShadow = true;
    key.shadow.mapSize.set(1024, 1024);
    view.scene.add(key);
    view.renderer.shadowMap.enabled = true;
    const floor = new Mesh(new PlaneGeometry(100, 100), new MeshPhongMaterial(Color.fromHex(0x999999)));
    floor.rotation.x = -Math.PI / 2;
    floor.receiveShadow = true;
    view.scene.add(floor);
    return {
        ...view,
        show(model: Object3D) {
            model.traverse(object => {
                if (object instanceof Mesh) object.castShadow = true;
                if (object instanceof SkinnedMesh) object.frustumCulled = false;
            });
            view.scene.add(model);
        },
    };
}
