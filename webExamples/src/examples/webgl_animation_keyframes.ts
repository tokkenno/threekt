import {Color, DirectionalLight, HemisphereLight} from 'threekt';
import {AnimationMixer} from 'threekt/animation';
import {ToneMapping} from 'threekt/render-gl';
import tokyo from './assets/gallery-20/LittlestTokyo.glb?url';
import {addToggle, examplePanel} from './exampleControls';
import {loadGltf} from './loadGltf';
import {orbitExample} from './orbitExample';

export async function createExample(canvas: HTMLCanvasElement) {
    const {scene, animations} = await loadGltf(tokyo);
    const view = orbitExample(canvas, [5, 2, 8], [0, 0.7, 0], 40, 1, 100);
    view.controls.enableDamping = true;
    view.renderer.toneMapping = ToneMapping.Neutral;
    view.scene.background = Color.fromHex(0x9eb4cc);
    view.scene.add(new HemisphereLight(Color.fromHex(0xffe6cc), Color.fromHex(0x7f9dcf), 2));
    const sun = new DirectionalLight(Color.fromHex(0xffe0bc), 2);
    sun.position.set(-0.8, 0.19, 0.56);
    view.scene.add(sun);
    scene.position.set(1, 1, 0);
    scene.scale.setScalar(0.01);
    view.scene.add(scene);

    const mixer = new AnimationMixer(scene);
    const action = mixer.clipAction(animations[0]).play();
    const panel = examplePanel(canvas);
    const credit = document.createElement('a');
    credit.href = 'https://artstation.com/artwork/1AGwX';
    credit.textContent = 'Littlest Tokyo · Glen Fox (CC BY)';
    panel.append(credit);
    addToggle(panel, 'Play animation', true, value => { action.paused = !value; });
    let previous: number | undefined;
    return view.frame(seconds => {
        mixer.update(seconds - (previous ?? seconds));
        previous = seconds;
    }, () => panel.remove());
}
