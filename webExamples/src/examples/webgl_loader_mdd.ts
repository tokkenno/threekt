import {AnimationMixer} from 'threekt/animation';
import {BoxGeometry} from 'threekt/geometry';
import {Mesh, MeshNormalMaterial, PerspectiveCamera, Scene} from 'threekt';
import {Vector3} from 'threekt/math';
import {WebGL2Context, WebGLRenderer} from 'threekt/render-gl';
import {MDDLoader} from 'threekt/loaders-animation';
import mdd from './assets/mdd/cube.mdd?url';
import {fitPerspective} from './fitPerspective';

export async function createExample(canvas: HTMLCanvasElement) {
    const scene = new Scene();

    const camera = new PerspectiveCamera(35, 1, 0.1, 100);
    camera.position.set(8, 8, 8);
    camera.lookAt(new Vector3());

    const response = await fetch(mdd);
    if (!response.ok) throw new Error('Could not load the MDD point cache.');
    const result = new MDDLoader().parse(new Int8Array(await response.arrayBuffer()));

    const morphTargets = result.morphTargets;
    const clip = result.clip;
    // clip.optimize(); // optional

    const geometry = new BoxGeometry();
    geometry.setMorphAttribute('position', morphTargets); // apply morph targets

    const material = new MeshNormalMaterial();

    const mesh = new Mesh(geometry, material);
    scene.add(mesh);

    const mixer = new AnimationMixer(mesh);
    mixer.clipAction(clip).play(); // use clip

    const renderer = new WebGLRenderer(new WebGL2Context(canvas));
    let previous = 0;
    return {
        render(seconds: number) {
            if (!fitPerspective(canvas, camera, renderer)) return;
            const delta = seconds - previous;
            previous = seconds;
            mixer.update(delta);
            renderer.render(scene, camera);
        },
        dispose() { renderer.dispose(); },
    };
}
