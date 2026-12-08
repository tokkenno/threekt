import {AnimationMixer, AnimationUtils} from 'threekt/animation';
import xbot from './assets/gallery-2026-12/Xbot.glb?url';
import {characterStage} from './characterStage';
import {addRange, addSelect, examplePanel} from './exampleControls';
import {loadGltf} from './loadGltf';

export async function createExample(canvas: HTMLCanvasElement) {
    const {scene, animations} = await loadGltf(xbot);
    const view = characterStage(canvas);
    view.show(scene);
    const mixer = new AnimationMixer(scene);
    const panel = examplePanel(canvas);
    const baseNames = ['idle', 'walk', 'run'];
    const actions = Object.fromEntries(animations.filter(clip => baseNames.includes(clip.name)).map(clip => [
        clip.name, mixer.clipAction(clip).setEffectiveWeight(clip.name === 'idle' ? 1 : 0).play(),
    ]));
    let active = actions.idle;
    addSelect(panel, 'Base action', {idle:'Idle', walk:'Walk', run:'Run'}, 'idle', name => {
        const next = actions[name];
        if (next === active) return;
        next.reset().setEffectiveWeight(1).play().crossFadeFrom(active, 0.5, true);
        active = next;
    });
    for (const clip of animations.filter(item => !baseNames.includes(item.name))) {
        AnimationUtils.getInstance().makeClipAdditive(clip);
        const overlay = clip.name.endsWith('_pose') ? AnimationUtils.getInstance().subclip(clip, clip.name, 2, 3, 30) : clip;
        const action = mixer.clipAction(overlay).setEffectiveWeight(0).play();
        addRange(panel, clip.name.replaceAll('_', ' '), 0, 1, 0, value => { action.setEffectiveWeight(value); });
    }
    addRange(panel, 'Playback speed', 0, 2, 1, value => { mixer.timeScale = value; });
    let previous: number | undefined;
    return view.frame(seconds => {
        mixer.update(Math.min(0.1, seconds - (previous ?? seconds)));
        previous = seconds;
    }, () => panel.remove());
}
