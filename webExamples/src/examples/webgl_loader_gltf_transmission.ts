import {loadGltf} from './loadGltf';
import {AnimationMixer} from 'threekt/animation';
import {ToneMapping} from 'threekt/render-gl';
import dish from './assets/gallery-gltf/IridescentDishWithOlives.glb?url';
import sky from './assets/hdr/royal_esplanade_2k.hdr.jpg';
import {addHdrSky, equirectangular} from './hdrEnvironments';
import {loadImageTexture} from './loadImageTexture';
import {orbitExample} from './orbitExample';

export async function createExample(canvas: HTMLCanvasElement) {
    const [{ scene: model, animations }, environment] = await Promise.all([loadGltf(dish), loadImageTexture(sky)]);
    const view = orbitExample(canvas, [0, 0.4, 0.7], [0, 0.1, 0], 45, 0.25, 20);
    view.controls.autoRotate = true;
    view.controls.autoRotateSpeed = -0.75;
    view.controls.enableDamping = true;
    view.controls.minDistance = 0.5;
    view.controls.maxDistance = 1;
    view.renderer.toneMapping = ToneMapping.Neutral;
    view.scene.environment = equirectangular(environment);
    addHdrSky(view.scene, environment, 10);
    view.scene.add(model);
    const mixer = new AnimationMixer(model);
    mixer.clipAction(animations[0]).play();
    let previous: number | undefined;
    return view.frame(seconds => {
        mixer.update(seconds - (previous ?? seconds));
        previous = seconds;
    });
}
