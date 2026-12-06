import {Color, Mesh, MeshPhysicalMaterial} from 'threekt';
import {loadGltf} from './loadGltf';
import {ToneMapping} from 'threekt/render-gl';
import chair from './assets/gltf-physical/SheenChair.glb?url';
import {addRange, examplePanel} from './exampleControls';
import {orbitExample} from './orbitExample';
import {studioEnvironment} from './studioEnvironment';

export async function createExample(canvas: HTMLCanvasElement) {
    const { scene: model } = await loadGltf(chair);
    const view = orbitExample(canvas, [-0.75, 0.7, 1.25], [0, 0.35, 0], 45, 0.1, 20);
    view.controls.enableDamping = true;
    view.controls.minDistance = 1;
    view.controls.maxDistance = 10;
    view.renderer.toneMapping = ToneMapping.Neutral;
    view.scene.background = Color.fromHex(0xbbbbbb);
    const studio = studioEnvironment(view.renderer);
    view.scene.environment = studio.texture;
    view.scene.add(model);
    const fabric = new Set<MeshPhysicalMaterial>();
    model.traverse(object => {
        if (object instanceof Mesh && object.material instanceof MeshPhysicalMaterial && object.material.sheen > 0) {
            fabric.add(object.material);
        }
    });
    const panel = examplePanel(canvas);
    addRange(panel, 'Sheen', 0, 1, 1, value => fabric.forEach(material => { material.sheen = value; }));
    return view.frame(undefined, () => { studio.dispose(); panel.remove(); });
}
