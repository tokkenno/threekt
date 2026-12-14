import {Color, Mesh} from 'threekt';
import {AnimationMixer} from 'threekt/animation';
import {ToneMapping} from 'threekt/render-gl';
import source from './assets/compressed-gltf/facecap.glb?url';
import {addRange, addToggle, examplePanel} from './exampleControls';
import {loadCompressedGltf} from './loadCompressedGltf';
import {orbitExample} from './orbitExample';
import {studioEnvironment} from './studioEnvironment';

export async function createExample(canvas: HTMLCanvasElement) {
    const model = await loadCompressedGltf(source);
    const view = orbitExample(canvas, [-1.8, 0.8, 3], [0, 0.15, -0.2], 45, 1, 20);
    view.controls.enableDamping = true;
    view.controls.minDistance = 2.5;
    view.controls.maxDistance = 5;
    view.controls.minAzimuthAngle = -Math.PI / 2;
    view.controls.maxAzimuthAngle = Math.PI / 2;
    view.controls.maxPolarAngle = Math.PI / 1.8;
    view.renderer.toneMapping = ToneMapping.ACESFilmic;
    view.scene.background = Color.fromHex(0x666666);
    const environment = studioEnvironment(view.renderer);
    view.scene.environment = environment.texture;
    view.scene.add(model.scene);
    const mixer = new AnimationMixer(model.scene);
    const action = mixer.clipAction(model.animations[0]).play();
    const facialMeshes: Mesh[] = [];
    model.scene.traverse(object => {
        if (object instanceof Mesh && object.morphTargetInfluences?.length) facialMeshes.push(object);
    });
    const head = facialMeshes[0];
    if (!head) throw new Error('The model has no facial morph targets.');
    const weights = head.morphTargetInfluences!;
    const targets = head.geometry.getMorphAttribute('position')!;
    const panel = examplePanel(canvas);
    const play = addToggle(panel, 'Play capture', true, state => { action.paused = !state; });
    targets.forEach((target, index) => {
        addRange(panel, target.name.replace('blendShape1.', ''), 0, 1, weights[index], value => {
            action.paused = true;
            play.checked = false;
            weights[index] = value;
        });
    });
    let last: number | undefined;
    return view.frame(seconds => {
        if (!action.paused) mixer.update(seconds - (last ?? seconds));
        last = seconds;
    }, () => { panel.remove(); environment.dispose(); });
}
