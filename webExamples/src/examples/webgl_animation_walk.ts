import {AnimationMixer} from 'threekt/animation';
import {Vector3} from 'threekt/math';
import soldier from './assets/gallery-2026-12/Soldier.glb?url';
import {characterStage} from './characterStage';
import {examplePanel} from './exampleControls';
import {loadGltf} from './loadGltf';

export async function createExample(canvas: HTMLCanvasElement) {
    const {scene, animations} = await loadGltf(soldier);
    const view = characterStage(canvas, 5);
    view.camera.position.z = -5;
    view.controls.enablePan = false;
    view.controls.maxPolarAngle = Math.PI / 2 - 0.05;
    view.controls.update();
    view.show(scene);
    const mixer = new AnimationMixer(scene);
    const actions = Object.fromEntries(animations.map(clip => [clip.name, mixer.clipAction(clip)]));
    let active = actions.Idle.play();
    const events = new AbortController();
    const keys = new Set<string>();
    const movementKeys = new Set(['KeyW','KeyA','KeyS','KeyD','ArrowUp','ArrowLeft','ArrowDown','ArrowRight','ShiftLeft','ShiftRight']);
    window.addEventListener('keydown', event => {
        if (!movementKeys.has(event.code)) return;
        keys.add(event.code);
        event.preventDefault();
    }, {signal: events.signal});
    window.addEventListener('keyup', event => keys.delete(event.code), {signal: events.signal});
    window.addEventListener('blur', () => keys.clear(), {signal: events.signal});
    const panel = examplePanel(canvas);
    panel.textContent = 'WASD or arrows to move. Hold Shift to run.';
    const forward = new Vector3(), right = new Vector3(), move = new Vector3();
    const up = new Vector3(0, 1, 0);
    const pressed = (a: string, b: string) => Number(keys.has(a) || keys.has(b));
    let previous: number | undefined;
    return view.frame(seconds => {
        const delta = Math.min(0.1, seconds - (previous ?? seconds));
        previous = seconds;
        view.camera.getWorldDirection(forward);
        forward.y = 0;
        forward.normalize();
        right.crossVectors(forward, up).normalize();
        move.set(0, 0, 0).addScaledVector(forward, pressed('KeyW','ArrowUp') - pressed('KeyS','ArrowDown'))
            .addScaledVector(right, pressed('KeyD','ArrowRight') - pressed('KeyA','ArrowLeft'));
        const moving = move.lengthSq() > 0;
        const run = !!pressed('ShiftLeft','ShiftRight');
        const next = actions[moving ? (run ? 'Run' : 'Walk') : 'Idle'];
        if (next !== active) {
            next.reset().setEffectiveWeight(1).play().crossFadeFrom(active, 0.35, true);
            active = next;
        }
        if (moving) {
            scene.rotation.y = Math.atan2(move.x, move.z);
            move.normalize().multiplyScalar(delta * (run ? 5 : 1.8));
            scene.position.add(move);
            view.camera.position.add(move);
            view.controls.target.add(move);
        }
        mixer.update(delta);
    }, () => { events.abort(); panel.remove(); });
}
