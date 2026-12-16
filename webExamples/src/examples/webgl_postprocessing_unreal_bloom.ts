import {loadGltf} from './loadGltf';
import {
  AmbientLight,
  Color,
  CoreBox3,
  DirectionalLight,
  Mesh,
  MeshPhongMaterial,
  MeshStandardMaterial,
  PerspectiveCamera,
  Scene,
} from 'threekt';
import {Box3, Vector3} from 'threekt/math';
import {AnimationMixer} from 'threekt/animation';
import {DomInputSurface} from 'threekt/input';
import {OrbitControls} from 'threekt/controls';
import {WebGL2Context, WebGLRenderer} from 'threekt/render-gl';
import model from './assets/PrimaryIonDrive.glb?url';
import {exampleBloom} from './exampleBloom';
import {fitPerspective} from './fitPerspective';

export async function createExample(canvas: HTMLCanvasElement) {
    const gltf = await loadGltf(model);
    const { scene: root, animations } = gltf;
    const engineGlow = (gltf.loadMaterial(2) as MeshStandardMaterial).emissive;
    root.traverse(object => {
        if (!(object instanceof Mesh) || !(object.material instanceof MeshStandardMaterial)) return;
        const source = object.material;
        const material = new MeshPhongMaterial(source.color);
        material.side = source.side;
        material.opacity = source.opacity;
        material.transparent = source.transparent;
        material.depthWrite = source.depthWrite;
        material.vertexColors = source.vertexColors;
        const tint = source.emissive;
        const isEngineGlow = tint.r === engineGlow.r && tint.g === engineGlow.g && tint.b === engineGlow.b;
        material.emissive.copyFrom(tint).multiplyScalar(isEngineGlow ? 5 : 2.5);
        object.material = material;
    });
    const box = CoreBox3.setFromObject(new Box3(), root);
    const center = box.getCenter(new Vector3());
    const size = box.getSize(new Vector3());
    const scale = 4.6 / Math.max(size.x,size.y,size.z);
    root.scale.setScalar(scale);
    root.position.copyFrom(center).multiplyScalar(-scale);
    const scene = new Scene();
    scene.add(root);
    scene.add(new AmbientLight(Color.fromHex(0xbbc5ef),0.9));
    const light = new DirectionalLight(Color.fromHex(0xffffff),2);
    light.position.set(-3,4,-2);
    scene.add(light);

    const mixer = new AnimationMixer(root);
    mixer.clipAction(animations[0].optimize()).play();

    const camera = new PerspectiveCamera(40,1,0.1,100);
    camera.position.set(-5,2.5,-4.5);
    const controls = new OrbitControls(camera,new DomInputSurface(canvas));
    const renderer = new WebGLRenderer(new WebGL2Context(canvas));
    const bloom = exampleBloom(canvas,renderer,false);
    let previous = 0;
    return {
        render(seconds:number) {
            if (!fitPerspective(canvas,camera,renderer)) return;
            controls.update();
            const delta = seconds - previous;
            previous = seconds;
            mixer.update(delta);
            bloom.render(scene,camera);
        },
        dispose() { bloom.dispose(); controls.dispose(); renderer.dispose(); },
    };
}
