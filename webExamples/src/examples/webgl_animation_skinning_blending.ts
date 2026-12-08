import {AnimationMixer} from 'threekt/animation';
import {SkeletonHelper} from 'threekt/helpers';
import soldier from './assets/gallery-2026-12/Soldier.glb?url';
import {characterStage} from './characterStage';
import {addRange, addSelect, addToggle, examplePanel} from './exampleControls';
import {loadGltf} from './loadGltf';

export async function createExample(canvas: HTMLCanvasElement) {
    const {scene, animations} = await loadGltf(soldier);
    const view = characterStage(canvas);
    view.show(scene);
    const skeleton = new SkeletonHelper(scene);
    skeleton.visible = false;
    view.scene.add(skeleton);
    const mixer = new AnimationMixer(scene);
    const actions = Object.fromEntries(animations.filter(clip => ['Idle','Walk','Run'].includes(clip.name))
        .map(clip => [clip.name, mixer.clipAction(clip).play()]));
    for (const [name, action] of Object.entries(actions)) action.setEffectiveWeight(name === 'Idle' ? 1 : 0);
    let active = actions.Idle, duration = 0.5;
    const panel = examplePanel(canvas);
    addToggle(panel, 'Model', true, enabled => { scene.visible = enabled; });
    addToggle(panel, 'Skeleton', false, enabled => { skeleton.visible = enabled; });
    addToggle(panel, 'Play', true, enabled => { mixer.timeScale = enabled ? 1 : 0; });
    addRange(panel, 'Crossfade seconds', 0.05, 2, duration, value => { duration = value; });
    addSelect(panel, 'Crossfade to', {Idle:'Idle', Walk:'Walk', Run:'Run'}, 'Idle', name => {
        const next = actions[name];
        if (next === active) return;
        next.reset().setEffectiveWeight(1).play().crossFadeFrom(active, duration, true);
        active = next;
    });
    for (const [name, action] of Object.entries(actions)) {
        addRange(panel, name + ' weight', 0, 1, name === 'Idle' ? 1 : 0, value => { action.setEffectiveWeight(value); });
    }
    let previous: number | undefined;
    return view.frame(seconds => {
        mixer.update(Math.min(0.1, seconds - (previous ?? seconds)));
        previous = seconds;
    }, () => { skeleton.dispose(); panel.remove(); });
}
