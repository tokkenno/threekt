import {AnimationMixer} from 'threekt/animation';
import {Color, PerspectiveCamera, Scene} from 'threekt';
import {DomInputSurface} from 'threekt/input';
import {OrbitControls} from 'threekt/controls';
import {GridHelper, SkeletonHelper} from 'threekt/helpers';
import {BVHLoader} from 'threekt/loaders-animation';
import {WebGL2Context, WebGLRenderer} from 'threekt/render-gl';
import bvh from './assets/bvh/pirouette.bvh?url';
import {fitPerspective} from './fitPerspective';

export async function createExample(canvas: HTMLCanvasElement) {
    const camera = new PerspectiveCamera(60, 1, 1, 1000);
    camera.position.set(0, 200, 300);

    const scene = new Scene();
    scene.background = Color.fromHex(0xeeeeee);

    scene.add(new GridHelper(400, 10));

    const response = await fetch(bvh);
    if (!response.ok) throw new Error('Could not load the BVH motion capture.');
    const result = new BVHLoader().parse(await response.text());

    const skeletonHelper = new SkeletonHelper(result.skeleton.bones[0]);

    scene.add(result.skeleton.bones[0]);
    scene.add(skeletonHelper);

    // play animation
    const mixer = new AnimationMixer(result.skeleton.bones[0]);
    mixer.clipAction(result.clip).play();

    const renderer = new WebGLRenderer(new WebGL2Context(canvas));

    const controls = new OrbitControls(camera, new DomInputSurface(canvas));
    controls.minDistance = 300;
    controls.maxDistance = 700;
    controls.update();

    let previous: number | undefined;
    return {
        render(seconds: number) {
            if (!fitPerspective(canvas, camera, renderer)) return;
            const delta = previous === undefined ? 0 : seconds - previous;
            previous = seconds;
            mixer.update(delta);
            renderer.render(scene, camera);
        },
        dispose() {
            controls.dispose();
            skeletonHelper.dispose();
            renderer.dispose();
        },
    };
}
