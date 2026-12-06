import {Color, DirectionalLight, Mesh, MeshStandardMaterial, PerspectiveCamera, Scene} from 'threekt';
import {AnimationMixer} from 'threekt/animation';
import {Vector3} from 'threekt/math';
import {WebGL2Context, WebGLRenderer} from 'threekt/render-gl';
import horseUrl from './assets/horse/Horse.glb?url';
import {loadExampleGlb} from './exampleGlb';
import {fitPerspective} from './fitPerspective';
import {type ExampleGltfWithAnimations, readExampleGltfAnimation, readExampleGltfGeometry} from './readExampleGltf';

type HorseGltf = ExampleGltfWithAnimations & {
    materials: { pbrMetallicRoughness: { metallicFactor?: number; roughnessFactor?: number } }[];
};

const radius = 600;
// degToRad() is not exported to JavaScript.
const degToRad = (degrees: number) => degrees * Math.PI / 180;

export async function createExample(canvas: HTMLCanvasElement) {
    const camera = new PerspectiveCamera(50, 1, 1, 10000);
    camera.position.y = 300;

    const scene = new Scene();
    scene.background = Color.fromHex(0xf0f0f0);

    const light1 = new DirectionalLight(Color.fromHex(0xefefff), 5);
    light1.position.set(1, 1, 1).normalize();
    scene.add(light1);

    const light2 = new DirectionalLight(Color.fromHex(0xffefef), 5);
    light2.position.set(-1, -1, -1).normalize();
    scene.add(light2);

    // Stands in for GLTFLoader: the GLB holds one node with a vertex-colored, morph-targeted mesh and one weights clip.
    const { json, buffer, start } = await loadExampleGlb<HorseGltf>(horseUrl);
    const node = json.nodes[0];
    const pbr = json.materials[json.meshes[node.mesh].primitives[0].material ?? 0].pbrMetallicRoughness;
    const material = new MeshStandardMaterial();
    material.metalness = pbr.metallicFactor ?? 1;
    material.roughness = pbr.roughnessFactor ?? 1;
    material.vertexColors = true;
    const mesh = new Mesh(readExampleGltfGeometry(json, buffer, node.mesh, start), material);
    mesh.scale.set(1.5, 1.5, 1.5);
    scene.add(mesh);

    const mixer = new AnimationMixer(mesh);
    // The node is unnamed, so its track targets the mesh by uuid, as upstream GLTFLoader does.
    const clip = readExampleGltfAnimation(json, buffer, 0, () => mesh.uuid, start);
    mixer.clipAction(clip).setDuration(1).play();

    const renderer = new WebGLRenderer(new WebGL2Context(canvas));
    const target = new Vector3(0, 150, 0);
    let theta = 0;
    let previous: number | undefined;
    return {
        render(seconds: number) {
            if (!fitPerspective(canvas, camera, renderer)) return;
            theta += 0.1;
            camera.position.x = radius * Math.sin(degToRad(theta));
            camera.position.z = radius * Math.cos(degToRad(theta));
            camera.lookAt(target);

            mixer.update(seconds - (previous ?? seconds));
            previous = seconds;

            renderer.render(scene, camera);
        },
        dispose() { renderer.dispose(); },
    };
}
