import {Mesh} from 'threekt';
import {AnimationMixer, LoopMode} from 'threekt/animation';
import robot from './assets/gallery-2026-12/RobotExpressive.glb?url';
import {characterStage} from './characterStage';
import {addRange, addSelect, examplePanel} from './exampleControls';
import {loadGltf} from './loadGltf';

export async function createExample(canvas: HTMLCanvasElement) {
    const {scene, animations} = await loadGltf(robot);
    const view = characterStage(canvas, 11, 2.2);
    view.show(scene);
    const mixer = new AnimationMixer(scene);
    const actions = Object.fromEntries(animations.map(clip => [clip.name, mixer.clipAction(clip)]));
    const states = ['Idle', 'Walking', 'Running', 'Dance', 'Sitting', 'Standing'];
    const gestures = ['Jump', 'No', 'Punch', 'ThumbsUp', 'WalkJump', 'Wave', 'Yes'];
    let state = 'Walking';
    let active = actions[state].play();
    const panel = examplePanel(canvas);
    function transition(name: string) {
        const next = actions[name];
        if (next === active) return;
        next.reset().setEffectiveWeight(1).play().crossFadeFrom(active, 0.25);
        active = next;
    }
    addSelect(panel, 'State', Object.fromEntries(states.map(name => [name, name])), state, name => {
        state = name;
        transition(state);
    });
    for (const gesture of gestures) {
        actions[gesture].setLoop(LoopMode.Once, 1);
        actions[gesture].clampWhenFinished = true;
        const button = document.createElement('button');
        button.textContent = gesture;
        button.onclick = () => transition(gesture);
        panel.append(button);
    }
    mixer.addEventListener('finished', () => transition(state));
    const expressions = new Map<string, {values: Float64Array; index: number}[]>();
    scene.traverse(object => {
        if (!(object instanceof Mesh) || !object.morphTargetInfluences?.length) return;
        const values = object.morphTargetInfluences;
        const targets = object.geometry.getMorphAttribute('position')!;
        targets.forEach((attribute, index) => {
            const name = attribute.name || 'Expression ' + (index + 1);
            const references = expressions.get(name) ?? [];
            references.push({values, index});
            expressions.set(name, references);
        });
    });
    for (const [name, references] of expressions) addRange(panel, name, 0, 1, 0, value => {
        for (const {values, index} of references) values[index] = value;
    });
    let previous: number | undefined;
    return view.frame(seconds => {
        mixer.update(Math.min(0.1, seconds - (previous ?? seconds)));
        previous = seconds;
    }, () => panel.remove());
}
