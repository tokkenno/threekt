import {Color, Mesh, MeshBasicMaterial, MeshStandardMaterial, Scene, Side} from 'threekt';
import {BoxGeometry, PlaneGeometry, TorusKnotGeometry} from 'threekt/geometry';
import {PMREMGenerator, ToneMapping} from 'threekt/render-gl';
import {addRange, addSelect, addToggle, examplePanel} from './exampleControls';
import {addHdrSky, loadHdrPisa, loadLdrPisa} from './hdrEnvironments';
import {orbitExample} from './orbitExample';

export async function createExample(canvas: HTMLCanvasElement) {
    const [hdr, ldr] = await Promise.all([loadHdrPisa(), loadLdrPisa()]);
    const view = orbitExample(canvas, [0, 0, 120], [0, 0, 0], 40, 1);
    view.controls.minDistance = 50;
    view.controls.maxDistance = 300;
    view.renderer.toneMapping = ToneMapping.Neutral;
    const generator = new PMREMGenerator(view.renderer);
    const studio = new Scene();
    const room = new MeshBasicMaterial(Color.fromHex(0x444444));
    room.side = Side.Back;
    studio.add(new Mesh(new BoxGeometry(10, 10, 10), room));
    for (const [x, y, z, intensity] of [[-4, 1, 0, 5], [2, 4, -1, 12], [0, 0, 4, 2]]) {
        const box = new Mesh(new BoxGeometry(0.15, 3, 3), new MeshBasicMaterial(new Color(intensity, intensity, intensity)));
        box.position.set(x, y, z);
        studio.add(box);
    }
    const maps = { hdr: generator.fromCubemap(hdr, 128), ldr: generator.fromCubemap(ldr, 128), generated: generator.fromScene(studio, 128) };
    generator.dispose();
    const material = new MeshStandardMaterial();
    material.roughness = 0;
    material.envMap = maps.hdr.texture;
    const knot = new Mesh(new TorusKnotGeometry(18, 8, 150, 20), material);
    view.scene.add(knot);
    const floor = new Mesh(new PlaneGeometry(200, 200), new MeshBasicMaterial(Color.fromHex(0x444444)));
    floor.position.y = -50;
    floor.rotation.x = -Math.PI / 2;
    view.scene.add(floor);
    const hdrSky = addHdrSky(view.scene, hdr, 500);
    const ldrSky = addHdrSky(view.scene, ldr, 500);
    hdrSky.visible = ldrSky.visible = false;
    let selected: keyof typeof maps = 'hdr';
    let debug = false;
    function select() {
        material.envMap = maps[selected].texture;
        hdrSky.visible = debug && selected === 'hdr';
        ldrSky.visible = debug && selected === 'ldr';
        floor.visible = !debug;
    }
    const panel = examplePanel(canvas);
    addSelect(panel, 'Environment', { generated: 'Generated', ldr: 'LDR', hdr: 'HDR' }, selected, value => { selected = value as keyof typeof maps; select(); });
    addRange(panel, 'Roughness', 0, 1, 0, value => { material.roughness = value; });
    addRange(panel, 'Metalness', 0, 1, 0, value => { material.metalness = value; });
    addRange(panel, 'Exposure', 0, 2, 1, value => { view.renderer.toneMappingExposure = value; });
    addToggle(panel, 'Show source map', false, value => { debug = value; select(); });
    return view.frame(seconds => { knot.rotation.y = seconds * 0.25; }, () => {
        panel.remove();
        Object.values(maps).forEach(target => target.dispose());
    });
}
