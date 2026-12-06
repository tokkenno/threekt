import {loadGltf} from './loadGltf';
import {Color, DirectionalLight, PerspectiveCamera, Scene} from 'threekt';
import {AnimationMixer} from 'threekt/animation';
import {Vector3} from 'threekt/math';
import {WebGL2Context, WebGLRenderer} from 'threekt/render-gl';
import horseUrl from './assets/horse/Horse.glb?url';
import {fitPerspective} from './fitPerspective';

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

    const gltf = await loadGltf(horseUrl);
    const [clip] = gltf.animations;
    const mesh = gltf.scene.children.asJsReadonlyArrayView()[0];
    mesh.scale.setScalar(1.5);
    scene.add(mesh);

    const mixer = new AnimationMixer(mesh);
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
