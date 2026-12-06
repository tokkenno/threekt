import {Mesh} from 'threekt';
import {ToneMapping} from 'threekt/render-gl';
import quarry from './assets/hdr/quarry_01_1k.hdr?url';
import {addSelect, examplePanel} from './exampleControls';
import {addHdrSky, equirectangular, loadHdr} from './hdrEnvironments';
import {orbitExample} from './orbitExample';
import {loadGltf} from './loadGltf';

const assets = import.meta.glob('./assets/gltf-variants/*', { eager: true, query: '?url', import: 'default' }) as Record<string, string>;
const asset = (file: string) => assets[`./assets/gltf-variants/${file}`];
export async function createExample(canvas: HTMLCanvasElement) {
    const [gltf, environment] = await Promise.all([loadGltf(asset('MaterialsVariantsShoe.gltf'), asset), loadHdr(quarry)]);
    const model = gltf.scene;
    model.scale.setScalar(10);
    let shoe: Mesh | undefined;
    model.traverse(object => { if (!shoe && object instanceof Mesh) shoe = object; });

    const view = orbitExample(canvas, [2.5, 1.5, 3], [0, 0.5, -0.2], 45, 0.25, 20);
    view.controls.minDistance = 2;
    view.controls.maxDistance = 10;
    view.renderer.toneMapping = ToneMapping.Neutral;
    view.scene.environment = equirectangular(environment);
    addHdrSky(view.scene, environment, 15);
    view.scene.add(model);

    const panel = examplePanel(canvas);
    function select(name: string) {
        shoe!.material = gltf.loadVariantMaterial(0, 0, name);
    }
    select('midnight');
    addSelect(panel, 'Variant', Object.fromEntries(gltf.materialVariants.map(name => [name, name])), 'midnight', select);
    return view.frame(undefined, () => panel.remove());
}
