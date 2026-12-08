import {AnimationMixer} from 'threekt/animation';
import soldier from './assets/gallery-2026-12/Soldier.glb?url';
import {characterStage} from './characterStage';
import {addToggle, examplePanel} from './exampleControls';
import {loadGltf} from './loadGltf';

export async function createExample(canvas: HTMLCanvasElement) {
    const actors = await Promise.all(['Idle','Walk','Run'].map(async name => ({name, gltf: await loadGltf(soldier)})));
    const view = characterStage(canvas, 6);
    const panel = examplePanel(canvas);
    const mixers = actors.map(({name, gltf: {scene, animations}}, index) => {
        const mixer = new AnimationMixer(scene);
        const action = mixer.clipAction(animations.find(clip => clip.name === name)!).play();
        scene.position.x = (index - 1) * 1.5;
        view.show(scene);
        addToggle(panel, name, true, value => { action.paused = !value; });
        return mixer;
    });
    let previous: number | undefined;
    return view.frame(seconds => {
        const delta = Math.min(0.1, seconds - (previous ?? seconds));
        previous = seconds;
        mixers.forEach(mixer => mixer.update(delta));
    }, () => panel.remove());
}
