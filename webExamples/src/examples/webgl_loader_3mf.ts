import {AmbientLight, Color, CoreBox3, DirectionalLight, InstancedMesh} from 'threekt';
import {ThreeMFLoader} from 'threekt/loaders-3mf';
import {Box3, Vector3} from 'threekt/math';
import gears from './assets/3mf/cube_gears.3mf?url';
import faceColors from './assets/3mf/facecolors.3mf?url';
import vertexColors from './assets/3mf/vertexcolors.3mf?url';
import pyramid from './assets/3mf/pyramid.3mf?url';
import implant from './assets/3mf/spinal implant.3mf?url';
import voronoi from './assets/3mf/variable voronoi.3mf?url';
import textures from './assets/3mf/multipletextures.3mf?url';
import {addSelect, examplePanel} from './exampleControls';
import {orbitExample} from './orbitExample';

export async function createExample(canvas: HTMLCanvasElement) {
    const models = new Map([['Gears', gears], ['Face colors', faceColors], ['Vertex colors', vertexColors], ['Multiple textures', textures], ['Pyramid', pyramid],
        ['Spinal implant', implant], ['Variable Voronoi', voronoi]]);
    const loader = new ThreeMFLoader();
    async function load(url: string) {
        const response = await fetch(url);
        if (!response.ok) throw new Error(`Could not load 3MF (HTTP ${response.status}).`);
        return loader.parse(new Int8Array(await response.arrayBuffer()));
    }
    const loaded = await load(gears);
    const view = orbitExample(canvas, [-100, 100, 250], [0, 0, 0], 35, 1, 600);
    view.controls.enablePan = false;
    view.scene.background = Color.fromHex(0x333333);
    const light = new DirectionalLight(Color.fromHex(0xffffff), 2);
    light.position.set(-1, 1, 2.5);
    view.scene.add(light);
    view.scene.add(new AmbientLight(Color.fromHex(0xffffff), 0.6));

    let model = loaded;
    function center(object: typeof model) {
        object.rotation.x = -Math.PI / 2;
        const bounds = CoreBox3.setFromObject(new Box3(), object);
        object.traverse(child => {
            if (!(child instanceof InstancedMesh)) return;
            child.computeBoundingBox();
            bounds.union(child.boundingBox!.copy().applyMatrix4(child.matrixWorld));
        });
        object.position.sub(bounds.getCenter(new Vector3()));
        const size = bounds.getSize(new Vector3()).length();
        view.camera.position.set(-0.45 * size, 0.6 * size, 1.65 * size);
        view.camera.far = Math.max(600, size * 6);
        view.camera.updateProjectionMatrix();
        view.controls.update();
    }
    center(model);
    view.scene.add(model);
    const panel = examplePanel(canvas);
    const status = document.createElement('output');
    let revision = 0;
    addSelect(panel, 'Model', Object.fromEntries([...models.keys()].map(name => [name, name])), 'Gears', async name => {
        const pending = ++revision;
        status.value = 'Loading ' + name;
        try {
            const next = await load(models.get(name)!);
            if (pending !== revision) return;
            view.scene.remove(model);
            model = next;
            center(model);
            view.scene.add(model);
            status.value = '';
        } catch (error) {
            if (pending === revision) status.value = String(error);
        }
    });
    panel.append(status);
    return view.frame(undefined, () => { revision++; panel.remove(); });
}
