import {Box3, Vector3} from 'threekt/math';
import {Color, CoreBox3, DirectionalLight, HemisphereLight, Object3D} from 'threekt';
import {ToneMapping} from 'threekt/render-gl';
import helmet from './assets/damaged-helmet/DamagedHelmet.gltf?url';
import house from './assets/gallery-gltf/forest_house.glb?url';
import dish from './assets/gallery-gltf/IridescentDishWithOlives.glb?url';
import hdr from './assets/gallery-gltf/blouberg_sunrise_2_1k.hdr?url';
import {addSelect, examplePanel} from './exampleControls';
import {addHdrSky, equirectangular, loadHdr} from './hdrEnvironments';
import {loadGltf} from './loadGltf';
import {orbitExample} from './orbitExample';

export async function createExample(canvas: HTMLCanvasElement) {
    const urls = {helmet, house, dish};
    const resources = import.meta.glob('./assets/damaged-helmet/glTF/*', {eager: true, query: '?url', import: 'default'}) as Record<string, string>;
    async function read(name: keyof typeof urls) {
        return (await loadGltf(urls[name], name === 'helmet' ?
            uri => resources['./assets/damaged-helmet/glTF/' + uri] : undefined)).scene;
    }
    const [first, environment] = await Promise.all([read('helmet'), loadHdr(hdr)]);
    const view = orbitExample(canvas, [3, 1.5, 3]);
    view.renderer.toneMapping = ToneMapping.Neutral;
    view.scene.environment = equirectangular(environment);
    addHdrSky(view.scene, environment, 40);
    view.scene.add(new HemisphereLight(Color.fromHex(0xfaf0e8), Color.fromHex(0x606b80), 1));
    const light = new DirectionalLight(Color.fromHex(0xffffff), 1);
    light.position.set(1, 2, 1);
    view.scene.add(light);
    let active: Object3D | undefined;
    function show(model: Object3D) {
        if (active) view.scene.remove(active);
        const box = CoreBox3.setFromObject(new Box3(), model);
        const center = box.getCenter(new Vector3());
        const extent = box.getSize(new Vector3());
        const scale = 2.5 / Math.max(extent.x, extent.y, extent.z);
        const group = new Object3D();
        group.scale.setScalar(scale);
        group.position.set(-center.x * scale, -center.y * scale, -center.z * scale);
        group.add(model);
        active = group;
        view.scene.add(group);
    }
    show(first);
    const panel = examplePanel(canvas);
    const status = document.createElement('span');
    let revision = 0;
    addSelect(panel, 'glTF model', {helmet: 'Damaged Helmet (glTF)', house: 'Forest House (Draco GLB)', dish: 'Iridescent Dish (GLB)'},
        'helmet', async value => {
            const request = ++revision;
            status.textContent = 'Loading model';
            try {
                const model = await read(value as keyof typeof urls);
                if (request === revision) { show(model); status.textContent = ''; }
            } catch {
                if (request === revision) status.textContent = 'Could not load the model';
            }
        });
    panel.append(status);
    return view.frame(undefined, () => { revision++; panel.remove(); });
}
