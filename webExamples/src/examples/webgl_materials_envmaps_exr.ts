import {ColorSpace, Mesh, MeshStandardMaterial, type Texture} from 'threekt';
import {TorusKnotGeometry} from 'threekt/geometry';
import {ToneMapping} from 'threekt/render-gl';
import exrUrl from './assets/exr/piz_compressed.exr?url';
import pngUrl from './assets/exr/equirectangular.png';
import {addRange, addSelect, addToggle, examplePanel} from './exampleControls';
import {addHdrSky, equirectangular} from './hdrEnvironments';
import {loadExr} from './loadExr';
import {loadImageTexture} from './loadImageTexture';
import {orbitExample} from './orbitExample';

export async function createExample(canvas: HTMLCanvasElement) {
    const [exr, png] = await Promise.all([loadExr(exrUrl), loadImageTexture(pngUrl)]);
    png.colorSpace = ColorSpace.SRGB;
    const view = orbitExample(canvas, [0, 0, 120], [0, 0, 0], 40, 1, 1000);
    view.renderer.toneMapping = ToneMapping.ACESFilmic;
    const material = new MeshStandardMaterial();
    material.metalness = 1;
    material.roughness = 0.05;
    const knot = new Mesh(new TorusKnotGeometry(18, 8, 150, 20), material);
    view.scene.add(knot);
    const skies = [exr, png].map(texture => addHdrSky(view.scene, texture, 500));
    let background = true, current = 0, rotating = true;
    function select(texture: Texture, index: number) {
        current = index;
        view.scene.environment = equirectangular(texture);
        skies.forEach((sky, i) => { sky.visible = background && i === current; });
    }
    select(exr, 0);
    const panel = examplePanel(canvas);
    addSelect(panel, 'Environment', {EXR: 'EXR (PIZ)', PNG: 'PNG'}, 'EXR', source => {
        if (source === 'PNG') select(png, 1);
        else select(exr, 0);
    });
    addToggle(panel, 'Background', true, enabled => { background = enabled; skies[current].visible = enabled; });
    addToggle(panel, 'Rotate', true, enabled => { rotating = enabled; });
    addRange(panel, 'Roughness', 0, 1, material.roughness, value => { material.roughness = value; });
    addRange(panel, 'Metalness', 0, 1, material.metalness, value => { material.metalness = value; });
    addRange(panel, 'Exposure', 0, 4, 1, value => { view.renderer.toneMappingExposure = value; });
    return view.frame(seconds => {
        if (rotating) knot.rotation.set(seconds * 0.2, seconds * 0.3, 0);
    }, () => { panel.remove(); exr.dispose(); png.dispose(); });
}
