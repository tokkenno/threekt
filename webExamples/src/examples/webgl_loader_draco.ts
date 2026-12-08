import {Color, Fog, HemisphereLight, Mesh, MeshLambertMaterial, MeshStandardMaterial, SpotLight} from 'threekt';
import {PlaneGeometry} from 'threekt/geometry';
import {DRACOLoader} from 'threekt/loaders-gltf';
import bunny from './assets/gallery-20/bunny.drc?url';
import {orbitExample} from './orbitExample';

export async function createExample(canvas: HTMLCanvasElement) {
    const loader = new DRACOLoader();
    const response = await fetch(bunny);
    if (!response.ok) throw new Error('Could not load the Draco bunny.');
    const bytes = new Int8Array(await response.arrayBuffer());
    await new Promise<void>((ready, reject) => loader.preload(ready, message => reject(new Error(message))));
    const geometry = loader.parse(bytes);
    geometry.computeVertexNormals();
    const view = orbitExample(canvas, [0.85, 0.25, 0.85], [0, 0.13, 0], 35, 0.1, 15);
    view.controls.autoRotate = true;
    const background = Color.fromHex(0x443333);
    view.scene.background = background;
    view.scene.fog = new Fog(background, 1, 4);
    view.renderer.shadowMap.enabled = true;
    const floor = new Mesh(new PlaneGeometry(8, 8), new MeshLambertMaterial(Color.fromHex(0xcbcbcb)));
    floor.rotation.x = -Math.PI / 2;
    floor.position.y = 0.03;
    floor.receiveShadow = true;
    view.scene.add(floor);
    view.scene.add(new HemisphereLight(Color.fromHex(0x8d7c7c), Color.fromHex(0x494966), 3));
    const light = new SpotLight(Color.fromHex(0xffffff), 7);
    light.angle = Math.PI / 16;
    light.penumbra = 0.5;
    light.castShadow = true;
    light.position.set(-1, 1, 1);
    view.scene.add(light);
    const mesh = new Mesh(geometry, new MeshStandardMaterial(Color.fromHex(0xa5a5a5)));
    mesh.castShadow = mesh.receiveShadow = true;
    view.scene.add(mesh);
    return view.frame(undefined, () => geometry.dispose());
}
